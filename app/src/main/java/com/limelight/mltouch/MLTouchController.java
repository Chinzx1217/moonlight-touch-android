package com.limelight.mltouch;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * ML Touch: puts the touch mod's layers on top of the stream and keeps them in order:
 * key layer (key modes only), custom keys, right-edge strip, edge panel, custom-key editor.
 * Each piece is a direct child of the game layout, so Android's split touch dispatch sends
 * every finger to exactly one of them, or to the stream when none of them is under it.
 */
public class MLTouchController implements MLEdgePanel.Actions, MLCustomKeyView.Listener {
    private final Activity activity;
    private final FrameLayout parent;
    private final int mode;
    private final MLInput input;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private MLKeyOverlay keyOverlay;
    private final List<MLCustomKeyView> customViews = new ArrayList<>();
    private final MLEdgePanel panel;
    private final View strip;
    private MLCustomKeysEditor editor;
    private TextView banner;
    private boolean hidden;

    // Held custom gamepad keys
    private final List<MLCustomKey> heldPad = new ArrayList<>();

    public MLTouchController(Activity activity, FrameLayout parent, int mode, MLInput input) {
        this.activity = activity;
        this.parent = parent;
        this.mode = mode;
        this.input = input;

        if (MLSettings.isKeyLayer(mode)) {
            int layout = mode == MLSettings.MODE_KEYS_SHOOTER ? MLKeyOverlay.LAYOUT_SHOOTER : MLKeyOverlay.LAYOUT_ACTION;
            keyOverlay = new MLKeyOverlay(activity, layout, input);
            parent.addView(keyOverlay, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }

        buildCustomKeys();

        panel = new MLEdgePanel(activity, input, this);
        strip = panel.getStrip();
        parent.addView(strip, new FrameLayout.LayoutParams(
                MLEdgePanel.stripWidthPx(activity), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END));
        parent.addView(panel, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Custom keys are placed as fractions of the screen: follow size changes
        parent.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) {
                handler.post(this::placeCustomKeys);
            }
        });
    }

    public int getMode() {
        return mode;
    }

    // ---- Custom keys ----

    private void buildCustomKeys() {
        for (MLCustomKeyView v : customViews) {
            v.release();
            parent.removeView(v);
        }
        customViews.clear();
        if (!MLSettings.customKeysEnabled(activity)) {
            return;
        }
        float alpha = MLSettings.keyAlpha(activity);
        for (MLCustomKey k : MLCustomKey.load(activity)) {
            MLCustomKeyView v = new MLCustomKeyView(activity, k, this);
            v.setAlpha(alpha);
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
        else if (key.code == MLKeyOverlay.CODE_MOUSE_LEFT) {
            input.mouseButton(MLInput.MOUSE_LEFT, down);
        }
        else if (key.code == MLKeyOverlay.CODE_MOUSE_RIGHT) {
            input.mouseButton(MLInput.MOUSE_RIGHT, down);
        }
        else if (key.code == MLKeyOverlay.CODE_MOUSE_MIDDLE) {
            input.mouseButton(MLInput.MOUSE_MIDDLE, down);
        }
        else if (key.code > 0) {
            input.key(key.code, down, (byte) 0);
        }
    }

    // ---- Edge panel actions ----

    @Override
    public void onKeyboard() {
        input.toggleKeyboard();
    }

    @Override
    public void onEditCustomKeys() {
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

    // ---- Life cycle ----

    /** Re-stacks our layers above anything the game screen added later (on-screen controller) */
    public void bringToFront() {
        if (keyOverlay != null) {
            keyOverlay.bringToFront();
        }
        for (MLCustomKeyView v : customViews) {
            v.bringToFront();
        }
        strip.bringToFront();
        panel.bringToFront();
        if (editor != null) {
            editor.bringToFront();
        }
        if (banner != null) {
            banner.bringToFront();
        }
    }

    /** Lets go of everything held on the PC (pause, focus loss, PiP) */
    public void releaseAll() {
        if (keyOverlay != null) {
            keyOverlay.releaseAll();
        }
        for (MLCustomKeyView v : customViews) {
            v.release();
        }
        if (!heldPad.isEmpty()) {
            heldPad.clear();
            input.pad(0, (byte) 0, (byte) 0);
        }
    }

    public void setHidden(boolean hide) {
        if (hide == hidden) {
            return;
        }
        hidden = hide;
        if (hide) {
            releaseAll();
            panel.close();
        }
        int vis = hide ? View.GONE : View.VISIBLE;
        if (keyOverlay != null) {
            keyOverlay.setVisibility(vis);
        }
        for (MLCustomKeyView v : customViews) {
            v.setVisibility(vis);
        }
        strip.setVisibility(vis);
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
