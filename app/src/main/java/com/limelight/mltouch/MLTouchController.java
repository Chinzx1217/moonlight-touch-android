package com.limelight.mltouch;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * ML Touch: puts the touch mod's layers on top of the stream and keeps them in order:
 * key layer (key modes only), custom keys, side-bar handle, side bar, keyboards, editor.
 * Each piece is a direct child of the game layout, so Android's split touch dispatch sends
 * every finger to exactly one of them, or to the stream when none of them is under it.
 * Nothing here runs per video frame.
 */
public class MLTouchController implements MLSideBar.Host, MLCustomKeyView.Listener, MLKeyRow.Host,
        MLKeyboardTracker.Listener {
    private final Activity activity;
    private final FrameLayout parent;
    private final View streamView;
    private int mode;
    private final MLInput input;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private MLKeyOverlay keyOverlay;
    private final List<MLCustomKeyView> customViews = new ArrayList<>();
    private final MLSideBar sideBar;
    private final MLEdgeHandle handle;
    private final MLEdgeHandle kbHandle;
    private MLCustomKeysEditor editor;
    private TextView banner;
    private boolean hidden;

    // Keyboards
    private MLGlassKeyboard glass;
    private final MLKeyRow keyRow;
    private final MLKeyboardTracker tracker;
    private int imeHeight;
    private boolean imeWanted;
    private final Runnable imeCheck = this::checkImeShown;

    // Time and battery at the top left
    private final MLStatusLine statusLine;

    // The PC's own screen (helper on the PC)
    private MLPcStatus pcStatus;
    private boolean pcAsked, pcFetching, pcAskAgain, destroyed;

    // Gyro aim
    private final MLGyroAim gyroAim;

    // Held custom gamepad keys
    private final List<MLCustomKey> heldPad = new ArrayList<>();

    public MLTouchController(Activity activity, FrameLayout parent, View streamView, int mode, MLInput input) {
        this.activity = activity;
        this.parent = parent;
        this.streamView = streamView;
        this.mode = mode;
        this.input = input;

        statusLine = new MLStatusLine(activity);
        parent.addView(statusLine, MLStatusLine.place(activity));
        statusLineChanged();

        buildKeyOverlay();

        buildCustomKeys();

        sideBar = new MLSideBar(activity, input, this);
        handle = (MLEdgeHandle) sideBar.getHandle();
        parent.addView(handle, new FrameLayout.LayoutParams(1, 1, Gravity.TOP | Gravity.START));
        // The orange keyboard handle: swipe inward = show / hide the see-through keyboard
        kbHandle = new MLEdgeHandle(activity, MLEdgeHandle.KIND_KEYBOARD, MLEdgeHandle.ORANGE, () -> {
            if (glass != null) {
                hideGlass();
            }
            else {
                showGlass();
            }
        });
        kbHandle.setVisibility(MLSettings.kbHandleOn(activity) ? View.VISIBLE : View.GONE);
        parent.addView(kbHandle, new FrameLayout.LayoutParams(1, 1, Gravity.TOP | Gravity.START));
        parent.addView(sideBar, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        keyRow = new MLKeyRow(activity, input, this);
        keyRow.setVisibility(View.GONE);
        if (streamView instanceof com.limelight.ui.StreamView) {
            // A character typed on the soft keyboard while a row modifier is lit = that shortcut
            ((com.limelight.ui.StreamView) streamView).setModifierSource(keyRow);
        }
        parent.addView(keyRow, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, MLKeyRow.heightPx(activity), Gravity.BOTTOM));

        tracker = new MLKeyboardTracker(activity, parent, this);
        tracker.start();

        gyroAim = new MLGyroAim(activity, input);
        if (MLSettings.gyroMode(activity) == MLSettings.GYRO_AIM) {
            gyroAim.start();
        }

        // Custom keys and the handle are placed as fractions of the screen: follow size changes
        parent.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) {
                handler.post(() -> {
                    placeCustomKeys();
                    sideBar.placeHandle();
                    kbHandle.place();
                    if (glass != null) {
                        placeGlass();
                    }
                    updateLift();
                });
            }
        });
        handler.post(() -> {
            sideBar.placeHandle();
            kbHandle.place();
        });
    }

    public int getMode() {
        return mode;
    }

    private void buildKeyOverlay() {
        if (MLSettings.isKeyLayer(mode)) {
            int layout = mode == MLSettings.MODE_KEYS_SHOOTER ? MLKeyOverlay.LAYOUT_SHOOTER : MLKeyOverlay.LAYOUT_ACTION;
            keyOverlay = new MLKeyOverlay(activity, layout, input);
            if (hidden) {
                keyOverlay.setVisibility(View.GONE);
            }
            parent.addView(keyOverlay, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
    }

    /** Live mode switch (side bar): the key layer comes or goes; the caller already let go of everything */
    public void setMode(int newMode) {
        if (keyOverlay != null) {
            keyOverlay.releaseAll();
            parent.removeView(keyOverlay);
            keyOverlay = null;
        }
        mode = newMode;
        buildKeyOverlay();
        if (keyOverlay != null) {
            // Under the custom keys and handles, like at stream start
            parent.removeView(keyOverlay);
            int index = parent.indexOfChild(customViews.isEmpty() ? handle : customViews.get(0));
            parent.addView(keyOverlay, Math.max(0, index), new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
    }

    public static String modeName(int mode) {
        switch (mode) {
            case MLSettings.MODE_NATIVE: return "多点触控";
            case MLSettings.MODE_ABSOLUTE: return "鼠标·点击";
            case MLSettings.MODE_TRACKPAD: return "触控板";
            case MLSettings.MODE_TRACKPAD_PAD: return "触控板＋手柄";
            case MLSettings.MODE_KEYS_ACTION: return "按键层（动作）";
            case MLSettings.MODE_KEYS_SHOOTER: return "按键层（射击）";
            default: return "跟随设置页";
        }
    }

    /** A short note after a live switch (native touch has its own banner) */
    public void showModeStatus(int newMode) {
        String extra;
        switch (newMode) {
            case MLSettings.MODE_ABSOLUTE:
                extra = "点一下 = 左键，按住拖动 = 选择文字，两指点 = 右键";
                break;
            case MLSettings.MODE_TRACKPAD:
            case MLSettings.MODE_TRACKPAD_PAD:
                extra = "单指移动鼠标，点一下 = 左键，两指点 = 右键";
                break;
            default:
                extra = MLSettings.directTap(activity) ? "点空白处 = 左键，按住拖动 = 选择，两指点 = 右键"
                        : "拖动空白处转视角，点一下 = 左键";
                break;
        }
        Toast.makeText(activity, "操作方式：" + modeName(newMode) + "\n" + extra, Toast.LENGTH_SHORT).show();
    }

    // ---- Custom keys ----

    private void buildCustomKeys() {
        for (MLCustomKeyView v : customViews) {
            v.release();
            parent.removeView(v);
        }
        customViews.clear();
        heldPad.clear();
        if (!MLSettings.customKeysEnabled(activity)) {
            return;
        }
        float alpha = MLSettings.keyAlpha(activity);
        for (MLCustomKey k : MLCustomKey.load(activity)) {
            MLCustomKeyView v = new MLCustomKeyView(activity, k, this);
            v.setAlpha(alpha);
            if (hidden) {
                v.setVisibility(View.GONE);
            }
            customViews.add(v);
            parent.addView(v, new FrameLayout.LayoutParams(1, 1));
        }
        placeCustomKeys();
    }

    private void placeCustomKeys() {
        int w = parent.getWidth();
        int h = parent.getHeight();
        if (w == 0 || h == 0) {
            return;
        }
        for (MLCustomKeyView v : customViews) {
            int r = Math.max(8, (int) (v.key.nr * h));
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(r * 2, r * 2, Gravity.TOP | Gravity.START);
            lp.leftMargin = (int) (v.key.nx * w) - r;
            lp.topMargin = (int) (v.key.ny * h) - r;
            v.setLayoutParams(lp);
        }
    }

    @Override
    public void onKeyChanged(MLCustomKey key, boolean down) {
        if (key.type == MLCustomKey.TYPE_PAD) {
            if (down) {
                heldPad.add(key);
            }
            else {
                heldPad.remove(key);
            }
            int buttons = 0;
            byte lt = 0, rt = 0;
            for (MLCustomKey k : heldPad) {
                if (k.code == MLCustomKey.PAD_LT) {
                    lt = (byte) 0xFF;
                }
                else if (k.code == MLCustomKey.PAD_RT) {
                    rt = (byte) 0xFF;
                }
                else {
                    buttons |= k.code;
                }
            }
            input.pad(buttons, lt, rt);
        }
        else {
            MLKeys.send(input, key.code, down, (byte) 0);
        }
    }

    // ---- Side bar host ----

    @Override
    public int[] streamInfo() {
        return input.streamInfo();
    }

    @Override
    public void systemKeyboard() {
        showSystemKeyboard();
    }

    @Override
    public void glassKeyboard() {
        showGlass();
    }

    @Override
    public boolean customKeysOn() {
        return MLSettings.customKeysEnabled(activity);
    }

    @Override
    public void setCustomKeysOn(boolean on) {
        MLSettings.setCustomKeysEnabled(activity, on);
        releaseCustomKeys();
        buildCustomKeys();
        bringToFront();
    }

    @Override
    public void editCustomKeys() {
        if (!MLSettings.customKeysEnabled(activity)) {
            MLSettings.setCustomKeysEnabled(activity, true);
            Toast.makeText(activity, "已开启「自定义屏幕按键」", Toast.LENGTH_SHORT).show();
        }
        releaseAll();
        editor = new MLCustomKeysEditor(activity, Color.argb(110, 0, 0, 0), () -> {
            parent.removeView(editor);
            editor = null;
            buildCustomKeys();
            bringToFront();
        });
        parent.addView(editor, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        editor.bringToFront();
    }

    @Override
    public boolean gyroAimOn() {
        return gyroAim.isRunning();
    }

    @Override
    public void setGyroAimOn(boolean on) {
        if (on && !gyroAim.available()) {
            Toast.makeText(activity, "这台设备没有陀螺仪", Toast.LENGTH_SHORT).show();
            return;
        }
        if (on) {
            gyroAim.start();
            MLSettings.setGyroMode(activity, MLSettings.GYRO_AIM);
        }
        else {
            gyroAim.stop();
            if (MLSettings.gyroMode(activity) == MLSettings.GYRO_AIM) {
                MLSettings.setGyroMode(activity, MLSettings.GYRO_OFF);
            }
        }
    }

    @Override
    public void perfChanged() {
        input.showPerf(MLSettings.perfMask(activity));
    }

    @Override
    public int touchMode() {
        return input.touchMode();
    }

    @Override
    public void setTouchMode(int newMode) {
        input.switchTouchMode(newMode);
    }

    // ---- Time and battery ----

    @Override
    public void statusLineChanged() {
        statusLine.refresh(hidden);
        input.statusLineShown(MLStatusLine.on(activity));
    }

    // ---- The PC's own screen ----

    @Override
    public int pcState() {
        if (pcStatus == null) {
            return pcAsked ? PC_NO_HELPER : PC_LOADING;
        }
        return !pcStatus.helper ? PC_NO_HELPER : pcStatus.screens <= 0 ? PC_NO_SCREEN : PC_READY;
    }

    @Override
    public int[] pcSize() {
        return input.pcSize();
    }

    private final Runnable pcRefresh = this::refreshPcStatus;

    @Override
    public void refreshPcStatus() {
        if (destroyed) {
            return;
        }
        if (pcFetching) {
            pcAskAgain = true; // one request at a time; the newest state is still wanted
            return;
        }
        pcFetching = true;
        pcAskAgain = false;
        input.fetchPcStatus(status -> {
            pcFetching = false;
            if (destroyed) {
                return;
            }
            pcAsked = true;
            if (status != null) {
                pcStatus = status; // a failed request keeps what we knew
            }
            sideBar.pcStatusChanged();
            if (pcAskAgain) {
                refreshPcStatus();
            }
        });
    }

    /** Tells the helper on the PC what to do with the PC's screen, and looks what came of it */
    private void sendPcScreen(boolean on) {
        int key = !on ? MLPcStatus.KEY_SCREEN_OFF
                : MLSettings.resFollow(activity) == 2 ? MLPcStatus.KEY_SCREEN_NATIVE : MLPcStatus.KEY_SCREEN_CLIENT;
        MLKeys.combo(input, 0xA2, 0xA4, 0xA0, key);
        handler.removeCallbacks(pcRefresh);
        handler.postDelayed(pcRefresh, 3000);
    }

    @Override
    public void setPcScreen(boolean on) {
        MLSettings.setPcScreenOn(activity, on);
        sendPcScreen(on);
    }

    /** Once, when the stream is up. The PC's screen is off by default, so only "on" is sent. */
    public void onStreamConnected() {
        handler.postDelayed(() -> {
            if (MLSettings.pcScreenOn(activity)) {
                sendPcScreen(true);
            }
        }, 2000);
    }

    @Override
    public void handlesChanged() {
        handle.place();
        kbHandle.place();
        kbHandle.setVisibility(!hidden && MLSettings.kbHandleOn(activity) ? View.VISIBLE : View.GONE);
    }

    @Override
    public void endStream() {
        releaseAll();
        input.endStream();
    }

    @Override
    public void reconnect(int width, int height, int fps, int kbps) {
        releaseAll();
        hideAllKeyboards();
        input.reconnect(width, height, fps, kbps);
    }

    // ---- Keyboards ----

    private static boolean hardwareKeyboard(Context c) {
        Configuration cfg = c.getResources().getConfiguration();
        return cfg.keyboard == Configuration.KEYBOARD_QWERTY
                && cfg.hardKeyboardHidden == Configuration.HARDKEYBOARDHIDDEN_NO;
    }

    /** Three-finger tap, four-finger tap, five fingers on the key layer */
    public void toggleKeyboard() {
        if (glass != null) {
            hideGlass();
        }
        else if (imeWanted || imeHeight > 0) {
            hideSystemKeyboard();
        }
        else {
            showSystemKeyboard();
        }
    }

    public void showSystemKeyboard() {
        if (glass != null) {
            hideGlass();
        }
        if (hardwareKeyboard(activity)) {
            // The system keeps its soft keyboard away while a keyboard is plugged in
            showGlass();
            return;
        }
        InputMethodManager imm = (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
        streamView.requestFocus();
        imm.restartInput(streamView);
        imm.showSoftInput(streamView, 0);
        imeWanted = true;
        tracker.start();
        handler.removeCallbacks(imeCheck);
        handler.postDelayed(imeCheck, 1000);
    }

    private void checkImeShown() {
        int h = Math.max(imeHeight, tracker.currentHeight());
        if (imeWanted && h == 0) {
            // No soft keyboard came up: use our own
            hideSystemKeyboard();
            Toast.makeText(activity, "系统键盘没有出现，已改用透明键盘", Toast.LENGTH_SHORT).show();
            showGlass();
        }
        else if (h != imeHeight) {
            onKeyboardHeight(h);
        }
    }

    public void hideSystemKeyboard() {
        imeWanted = false;
        handler.removeCallbacks(imeCheck);
        InputMethodManager imm = (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
        imm.hideSoftInputFromWindow(streamView.getWindowToken(), 0);
        releaseAll(); // a keyboard closing never leaves anything held on the PC
        keyRow.setVisibility(View.GONE);
        imeHeight = 0;
        updateLift();
    }

    private void hideAllKeyboards() {
        hideGlass();
        if (imeWanted || imeHeight > 0) {
            hideSystemKeyboard();
        }
    }

    @Override
    public void onKeyboardHeight(int heightPx) {
        imeHeight = heightPx;
        if (heightPx > 0 && !hidden) {
            imeWanted = true;
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) keyRow.getLayoutParams();
            lp.bottomMargin = heightPx;
            keyRow.setLayoutParams(lp);
            keyRow.setVisibility(View.VISIBLE);
            keyRow.bringToFront();
        }
        else {
            if (keyRow.getVisibility() == View.VISIBLE) {
                releaseAll(); // the soft keyboard closed (any way)
                keyRow.setVisibility(View.GONE);
            }
            imeWanted = false;
        }
        updateLift();
    }

    @Override
    public void hideKeyboard() {
        hideSystemKeyboard();
    }

    @Override
    public void editRow() {
        final List<Integer> codes = new ArrayList<>();
        for (int c : MLSettings.keyRow(activity)) {
            codes.add(c);
        }
        Set<Integer> chosen = new HashSet<>(codes);
        keyRow.releaseAll();
        MLUi.showKeyPicker(parent, "键盘上方这一排放哪些键（点选 / 取消）", MLKeys.keyboardList(), chosen, true,
                (item, on) -> {
                    if (on) {
                        if (!codes.contains(item.code)) {
                            codes.add(item.code);
                        }
                    }
                    else {
                        codes.remove(Integer.valueOf(item.code));
                    }
                    MLSettings.setKeyRow(activity, codes);
                },
                keyRow::rebuild);
    }

    private int glassHeight() {
        int h = parent.getHeight();
        boolean landscape = parent.getWidth() > h;
        return Math.max(1, (int) (h * (landscape ? 0.42f : 0.30f)) + MLGlassKeyboard.barHeightPx(activity));
    }

    private int floatingWidth() {
        int w = parent.getWidth();
        float[] size = MLSettings.kbSize(activity);
        if (size != null) {
            return clampWidth(size[0] * w);
        }
        return w > parent.getHeight() ? (int) (w * 0.8f) : w;
    }

    private int floatingHeight() {
        float[] size = MLSettings.kbSize(activity);
        if (size != null) {
            return clampHeight(size[1] * parent.getHeight());
        }
        return Math.min(parent.getHeight(), glassHeight() + MLGlassKeyboard.gripHeightPx(activity));
    }

    /** At least 300 dp wide and 170 dp high, at most the screen */
    private int clampWidth(float w) {
        return (int) Math.min(parent.getWidth(), Math.max(MLUi.dp(activity, 300), w));
    }

    private int clampHeight(float h) {
        return (int) Math.min(parent.getHeight(), Math.max(MLUi.dp(activity, 170), h));
    }

    /** Docked at the bottom (default), or floating where it was left */
    private void placeGlass() {
        float[] pos = MLSettings.kbPosition(activity);
        glass.setFloating(pos != null);
        if (pos == null) {
            int gh = glassHeight();
            glass.setTranslationX(0);
            glass.setTranslationY(0);
            glass.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, gh, Gravity.BOTTOM));
        }
        else {
            int gw = floatingWidth(), gh = floatingHeight();
            glass.setLayoutParams(new FrameLayout.LayoutParams(gw, gh, Gravity.TOP | Gravity.START));
            moveGlass(pos[0] * parent.getWidth(), pos[1] * parent.getHeight(), gw, gh);
        }
    }

    private void moveGlass(float x, float y, int gw, int gh) {
        x = Math.max(0, Math.min(parent.getWidth() - gw, x));
        y = Math.max(0, Math.min(parent.getHeight() - gh, y));
        glass.setTranslationX(x);
        glass.setTranslationY(y);
    }

    private final MLGlassKeyboard.BarListener glassBar = new MLGlassKeyboard.BarListener() {
        @Override
        public void onMove(float x, float y) {
            if (glass == null) {
                return;
            }
            int gh = floatingHeight(), gw = floatingWidth();
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) glass.getLayoutParams();
            if (lp.gravity != (Gravity.TOP | Gravity.START)) {
                glass.setFloating(true);
                // Leaving the bottom dock: float at the top-left corner + translation,
                // laid out at once so the next finger positions are already right
                glass.setLayoutParams(new FrameLayout.LayoutParams(gw, gh, Gravity.TOP | Gravity.START));
                glass.layout(0, 0, gw, gh);
                updateLift(); // a floating keyboard never moves the video
            }
            moveGlass(x, y, gw, gh);
        }

        @Override
        public void onMoveEnd() {
            if (glass == null || parent.getWidth() == 0) {
                return;
            }
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) glass.getLayoutParams();
            if (lp.gravity == (Gravity.TOP | Gravity.START)) {
                MLSettings.setKbPosition(activity, new float[] {
                        glass.getTranslationX() / parent.getWidth(), glass.getTranslationY() / parent.getHeight()});
            }
        }

        @Override
        public void onResize(boolean leftCorner, float x, float y) {
            if (glass == null) {
                return;
            }
            float left = glass.getTranslationX(), top = glass.getTranslationY();
            float right = left + glass.getWidth();
            // The top and the other side stay where they are, and nothing leaves the screen
            int gw = clampWidth(leftCorner ? right - Math.max(0, x) : Math.min(parent.getWidth(), x) - left);
            int gh = clampHeight(Math.min(parent.getHeight(), y) - top);
            glass.setLayoutParams(new FrameLayout.LayoutParams(gw, gh, Gravity.TOP | Gravity.START));
            glass.layout(0, 0, gw, gh);
            moveGlass(leftCorner ? right - gw : left, top, gw, gh);
        }

        @Override
        public void onResizeEnd() {
            if (glass == null || parent.getWidth() == 0 || parent.getHeight() == 0) {
                return;
            }
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) glass.getLayoutParams();
            MLSettings.setKbSize(activity, lp.width / (float) parent.getWidth(), lp.height / (float) parent.getHeight());
            onMoveEnd();
        }

        @Override
        public void onDock() {
            MLSettings.setKbPosition(activity, null);
            if (glass != null) {
                placeGlass();
                updateLift();
            }
        }
    };

    public void showGlass() {
        if (glass != null) {
            return;
        }
        if (imeWanted || imeHeight > 0) {
            hideSystemKeyboard();
        }
        glass = new MLGlassKeyboard(activity, input, this::hideGlass);
        glass.setBarListener(glassBar);
        parent.addView(glass, new FrameLayout.LayoutParams(1, 1));
        placeGlass();
        glass.bringToFront();
        updateLift();
    }

    public void hideGlass() {
        if (glass == null) {
            return;
        }
        glass.releaseAll();
        parent.removeView(glass);
        glass = null;
        releaseAll(); // keyboard hidden (收起, handle, back): nothing stays held
        updateLift();
    }

    /**
     * When a keyboard covers the bottom of the video, move the video up into the black space
     * above it (never further, so nothing is cut off at the top), and back when it closes.
     */
    private void updateLift() {
        int cover = 0;
        if (glass != null) {
            // Only a keyboard docked at the bottom covers the video's bottom edge
            if (((FrameLayout.LayoutParams) glass.getLayoutParams()).gravity == Gravity.BOTTOM) {
                cover = glass.getLayoutParams().height;
            }
        }
        else if (imeHeight > 0) {
            cover = imeHeight + MLKeyRow.heightPx(activity);
        }
        int shift = 0;
        if (cover > 0 && !hidden) {
            int below = parent.getHeight() - streamView.getBottom();
            int overlap = Math.max(0, cover - below);
            shift = Math.max(0, Math.min(overlap, streamView.getTop()));
        }
        if (streamView.getTranslationY() != -shift) {
            streamView.animate().translationY(-shift).setDuration(200).start();
        }
    }

    // ---- Life cycle ----

    /** Back key: closes our things first. True if it did something. */
    public boolean handleBack() {
        if (editor != null) {
            return true; // the editor is closed with 完成
        }
        if (sideBar.isOpen()) {
            sideBar.close();
            return true;
        }
        if (glass != null) {
            hideGlass();
            return true;
        }
        if (imeWanted || imeHeight > 0) {
            hideSystemKeyboard();
            return true;
        }
        return false;
    }

    /** Re-stacks our layers above anything the game screen added later (on-screen controller) */
    public void bringToFront() {
        if (keyOverlay != null) {
            keyOverlay.bringToFront();
        }
        for (MLCustomKeyView v : customViews) {
            v.bringToFront();
        }
        handle.bringToFront();
        kbHandle.bringToFront();
        if (keyRow.getVisibility() == View.VISIBLE) {
            keyRow.bringToFront();
        }
        if (glass != null) {
            glass.bringToFront();
        }
        sideBar.bringToFront();
        if (editor != null) {
            editor.bringToFront();
        }
        if (banner != null) {
            banner.bringToFront();
        }
    }

    private void releaseCustomKeys() {
        for (MLCustomKeyView v : customViews) {
            v.release();
        }
        if (!heldPad.isEmpty()) {
            heldPad.clear();
            input.pad(0, (byte) 0, (byte) 0);
        }
    }

    /** Lets go of everything held on the PC (pause, focus loss, PiP) */
    public void releaseAll() {
        if (keyOverlay != null) {
            keyOverlay.releaseAll();
        }
        releaseCustomKeys();
        if (glass != null) {
            glass.releaseAll();
        }
        keyRow.releaseAll();
        sideBar.releaseAll();
    }

    public void setHidden(boolean hide) {
        if (hide == hidden) {
            return;
        }
        hidden = hide;
        if (hide) {
            releaseAll();
            sideBar.closeNow();
            hideAllKeyboards();
            gyroAim.stop();
        }
        else if (MLSettings.gyroMode(activity) == MLSettings.GYRO_AIM) {
            gyroAim.start();
        }
        int vis = hide ? View.GONE : View.VISIBLE;
        if (keyOverlay != null) {
            keyOverlay.setVisibility(vis);
        }
        for (MLCustomKeyView v : customViews) {
            v.setVisibility(vis);
        }
        statusLine.refresh(hide);
        handle.setVisibility(vis);
        kbHandle.setVisibility(!hide && MLSettings.kbHandleOn(activity) ? View.VISIBLE : View.GONE);
    }

    /** Pause / resume of the game screen: sensors off while it is not in front */
    public void onPause() {
        gyroAim.stop();
    }

    public void onResume() {
        if (!hidden && MLSettings.gyroMode(activity) == MLSettings.GYRO_AIM) {
            gyroAim.start();
        }
    }

    public void destroy() {
        destroyed = true;
        statusLine.stop();
        gyroAim.stop();
        tracker.stop();
        handler.removeCallbacksAndMessages(null);
    }

    /**
     * Says plainly, once the stream is up, whether the fingers really go to the PC as touches.
     * Only in the native multi-touch mode.
     */
    public void showNativeTouchStatus(boolean hostTouch) {
        if (mode != MLSettings.MODE_NATIVE) {
            return;
        }
        float density = activity.getResources().getDisplayMetrics().density;
        final TextView label = new TextView(activity);
        label.setText(hostTouch
                ? "多点触控直传：已开启（每根手指都会传到电脑）"
                : "电脑的 Sunshine 没有提供触控，这次只能当鼠标用。\n请在电脑上更新 Sunshine，并在设置里打开「原生笔/触控」。");
        label.setTextColor(Color.WHITE);
        label.setTextSize(16);
        label.setGravity(Gravity.CENTER);
        label.getPaint().setFakeBoldText(true);
        int pad = (int) (14 * density);
        label.setPadding(pad, (int) (10 * density), pad, (int) (10 * density));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(hostTouch ? Color.argb(217, 26, 115, 51) : Color.argb(230, 166, 31, 26));
        bg.setCornerRadius(10 * density);
        label.setBackground(bg);
        label.setClickable(false);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        lp.topMargin = (int) (24 * density);
        label.setMaxWidth((int) (620 * density));
        if (banner != null) {
            parent.removeView(banner);
        }
        banner = label;
        parent.addView(label, lp);
        label.animate().alpha(0f).setStartDelay(hostTouch ? 3000 : 8000).setDuration(600)
                .withEndAction(() -> {
                    parent.removeView(label);
                    if (banner == label) {
                        banner = null;
                    }
                }).start();
    }
}
