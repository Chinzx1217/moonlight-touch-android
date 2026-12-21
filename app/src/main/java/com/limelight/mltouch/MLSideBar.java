package com.limelight.mltouch;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import com.limelight.nvstream.jni.MoonBridge;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * ML Touch: the game-assistant side bar.
 * A small handle on the screen edge: swipe inward from it to open the bar (a tap does nothing,
 * so a game tap near the edge never opens it by accident). Hold it 0.45 s to pick it up and move
 * it; it snaps to the nearer side and remembers the place.
 * The bar is a dark rounded panel that slides in from that side; nothing else on the screen
 * changes (no dimming). A tap outside or a swipe outward closes it; these touches never reach the PC.
 */
@SuppressLint("ViewConstructor")
public class MLSideBar extends FrameLayout {
    public interface Host {
        int[] streamInfo(); // width, height, fps, bitrate kbps
        void systemKeyboard();
        void glassKeyboard();
        boolean customKeysOn();
        void setCustomKeysOn(boolean on);
        void editCustomKeys();
        boolean gyroAimOn();
        void setGyroAimOn(boolean on);
        void perfChanged();
        void endStream();
        void reconnect(int width, int height, int fps, int kbps);
        /** Handle length / thickness / opacity or the keyboard handle switch changed */
        void handlesChanged();
        /** The control mode in use, MLSettings.MODE_* */
        int touchMode();
        /** Switch the control mode live, no reconnect */
        void setTouchMode(int mode);

        // The PC's own screen, as its helper reports it
        int PC_LOADING = 0;
        int PC_NO_HELPER = 1;
        int PC_NO_SCREEN = 2;
        int PC_READY = 3;
        int pcState();
        /** Ask the PC again; pcStatusChanged() follows */
        void refreshPcStatus();
        void setPcScreen(boolean on);
        /** The PC's own resolution (last known, else 1920x1080) */
        int[] pcSize();
        /** Time / battery at the top left switched */
        void statusLineChanged();
    }

    private static final int GREEN = Color.rgb(46, 184, 92);
    private static final int YELLOW = Color.rgb(230, 170, 30);

    private final Host host;
    private final MLInput input;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final float density;
    private final MLEdgeHandle handle;
    private final FrameLayout card;
    private final LinearLayout content;
    private boolean open;
    private boolean left;

    // Main page pieces that refresh
    private TextView latency;
    private TextView info;
    private MLUi.Tile clockChip, batteryChip;
    private MLUi.Tile pcScreen;
    private long pcSwitchedAt;
    private MLUi.Tile endTile;
    private boolean endArmed;

    // Sticky Alt+Tab
    private boolean altHeld;
    private final Runnable releaseAlt = () -> {
        if (altHeld) {
            altHeld = false;
            MLSideBar.this.input.key(0xA4, false, (byte) 0);
        }
    };

    private final Runnable refresh = new Runnable() {
        @Override
        public void run() {
            updateStatus();
            if (open) {
                handler.postDelayed(this, 1000);
            }
        }
    };

    public MLSideBar(Context c, MLInput input, Host host) {
        super(c);
        this.input = input;
        this.host = host;
        density = c.getResources().getDisplayMetrics().density;
        setVisibility(GONE);
        // Transparent on purpose: the video stays exactly as it is

        card = new FrameLayout(c);
        card.setBackground(MLUi.rounded(MLUi.PANEL, dp(20)));
        card.setClickable(true); // empty parts of the card are not "outside"
        ScrollView scroll = new ScrollView(c);
        scroll.setVerticalScrollBarEnabled(false);
        content = new LinearLayout(c);
        content.setOrientation(LinearLayout.VERTICAL);
        int p = dp(14);
        content.setPadding(p, dp(16), p, p);
        scroll.addView(content, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        card.addView(scroll, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        addView(card, new LayoutParams(dp(310), ViewGroup.LayoutParams.MATCH_PARENT));

        handle = new MLEdgeHandle(c, MLEdgeHandle.KIND_SIDEBAR, Color.WHITE, () -> {
            if (!open) {
                open();
            }
        });
    }

    private int dp(float v) {
        return (int) (v * density + 0.5f);
    }

    /** The handle is added to the game layout on its own (a small touch area of its own) */
    public View getHandle() {
        return handle;
    }

    /** Puts the handle at its saved side and height; call after the layout size changes */
    public void placeHandle() {
        handle.place();
    }

    public boolean isOpen() {
        return open;
    }

    // ---- Open / close ----

    public void open() {
        if (open) {
            return;
        }
        open = true;
        left = handle.isLeft();
        int w = getWidth() > 0 ? getWidth() : ((View) handle.getParent()).getWidth();
        int h = getHeight() > 0 ? getHeight() : ((View) handle.getParent()).getHeight();
        int cw = Math.min(dp(310), w - dp(70));
        int ch = Math.min(h - dp(24), dp(700));
        LayoutParams lp = new LayoutParams(cw, ch, (left ? Gravity.START : Gravity.END) | Gravity.CENTER_VERTICAL);
        lp.leftMargin = lp.rightMargin = dp(12);
        card.setLayoutParams(lp);
        showMain();
        setVisibility(VISIBLE);
        bringToFront();
        handle.setAlpha(0f);
        float off = (cw + dp(12)) * (left ? -1 : 1);
        card.animate().cancel();
        card.setTranslationX(off);
        card.animate().translationX(0).setDuration(220).start();
        handler.removeCallbacks(refresh);
        handler.post(refresh);
        host.refreshPcStatus();
    }

    public void close() {
        if (!open) {
            return;
        }
        open = false;
        handler.removeCallbacks(refresh);
        disarmEnd();
        float off = (card.getWidth() + dp(12)) * (left ? -1 : 1);
        card.animate().cancel();
        card.animate().translationX(off).setDuration(220).withEndAction(() -> {
            if (!open) {
                setVisibility(GONE);
            }
        }).start();
        handle.setAlpha(1f);
    }

    /** Closes at once without animation (stream hidden, PiP) */
    public void closeNow() {
        open = false;
        handler.removeCallbacks(refresh);
        disarmEnd();
        card.animate().cancel();
        setVisibility(GONE);
        handle.setAlpha(1f);
    }

    public void releaseAll() {
        handler.removeCallbacks(releaseAlt);
        releaseAlt.run();
    }

    private float downX, downY;
    private boolean swipeClosing;

    private boolean outward(float dx) {
        return left ? dx < -dp(40) : dx > dp(40);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                swipeClosing = false;
                return false;
            case MotionEvent.ACTION_MOVE: {
                float dx = e.getX() - downX;
                if (outward(dx) && Math.abs(e.getY() - downY) < Math.abs(dx)) {
                    swipeClosing = true;
                    return true;
                }
                return false;
            }
            default:
                return false;
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        // Only touches outside the card get here: they never reach the PC
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                break;
            case MotionEvent.ACTION_MOVE:
                if (swipeClosing || outward(e.getX() - downX)) {
                    swipeClosing = false;
                    close();
                }
                break;
            case MotionEvent.ACTION_UP:
                if (swipeClosing || Math.hypot(e.getX() - downX, e.getY() - downY) < dp(12)) {
                    close();
                }
                swipeClosing = false;
                break;
            default:
                break;
        }
        return true;
    }

    // ---- Building blocks ----

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(getContext());
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.getPaint().setFakeBoldText(bold);
        return t;
    }

    private void addSection(String s) {
        TextView t = text(s, 13, Color.argb(170, 255, 255, 255), true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        lp.bottomMargin = dp(6);
        content.addView(t, lp);
    }

    private void addNote(String s) {
        TextView t = text(s, 12, Color.argb(150, 255, 255, 255), false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        content.addView(t, lp);
    }

    private MLUi.Tile tile(String s, float sp) {
        return new MLUi.Tile(getContext(), s, 12, sp);
    }

    /** Lays tiles out in rows of cols, each heightDp high */
    private void addGrid(List<? extends View> tiles, int cols, int heightDp) {
        LinearLayout row = null;
        for (int i = 0; i < tiles.size(); i++) {
            if (i % cols == 0) {
                row = new LinearLayout(getContext());
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(heightDp));
                rlp.bottomMargin = dp(10);
                content.addView(row, rlp);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (i % cols != cols - 1) {
                lp.rightMargin = dp(10);
            }
            row.addView(tiles.get(i), lp);
        }
        // Fill the last row so the tiles keep their width
        int rest = tiles.size() % cols;
        if (rest != 0 && row != null) {
            for (int i = rest; i < cols; i++) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                if (i != cols - 1) {
                    lp.rightMargin = dp(10);
                }
                row.addView(new View(getContext()), lp);
            }
        }
    }

    private void addBackHeader(String title) {
        LinearLayout head = new LinearLayout(getContext());
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        MLUi.Tile back = tile("‹ 返回", 14);
        back.setOnClickListener(v -> showMain());
        head.addView(back, new LinearLayout.LayoutParams(dp(78), dp(34)));
        TextView t = text(title, 17, Color.WHITE, true);
        t.setMaxLines(2);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.leftMargin = dp(10);
        head.addView(t, lp);
        content.addView(head);
    }

    // ---- Main page ----

    private void showMain() {
        content.removeAllViews();
        disarmEnd();

        FrameLayout head = new FrameLayout(getContext());
        TextView title = text("ML Touch", 20, Color.WHITE, true);
        head.addView(title, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.START | Gravity.CENTER_VERTICAL));
        latency = text("延迟 --", 13, Color.WHITE, true);
        latency.setGravity(Gravity.CENTER);
        head.addView(latency, new LayoutParams(dp(110), dp(26), Gravity.END | Gravity.CENTER_VERTICAL));
        content.addView(head, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(30)));

        // Stream info, and on the right this device's time and battery: a tap keeps that one
        // at the top left of the picture (lit = kept)
        LinearLayout infoRow = new LinearLayout(getContext());
        infoRow.setOrientation(LinearLayout.HORIZONTAL);
        info = text("", 12, Color.argb(153, 255, 255, 255), false);
        info.setSingleLine(true);
        info.setGravity(Gravity.CENTER_VERTICAL);
        info.setPadding(0, 0, 0, dp(5));
        infoRow.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        clockChip = statusChip(MLSettings.clockOn(getContext()));
        clockChip.setOnClickListener(v -> {
            boolean on = !MLSettings.clockOn(getContext());
            MLSettings.setClockOn(getContext(), on);
            clockChip.setChosen(on);
            host.statusLineChanged();
        });
        batteryChip = statusChip(MLSettings.batteryOn(getContext()));
        batteryChip.setOnClickListener(v -> {
            boolean on = !MLSettings.batteryOn(getContext());
            MLSettings.setBatteryOn(getContext(), on);
            batteryChip.setChosen(on);
            host.statusLineChanged();
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(CLOCK_W), ViewGroup.LayoutParams.MATCH_PARENT);
        clp.leftMargin = dp(6);
        infoRow.addView(clockChip, clp);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(BATTERY_W), ViewGroup.LayoutParams.MATCH_PARENT);
        blp.leftMargin = dp(6);
        infoRow.addView(batteryChip, blp);
        content.addView(infoRow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(32)));
        updateStatus();

        // 操作方式: switch mouse / touch at any time, no reconnect
        TextView modeLabel = text("操作方式（随时切换，不用重连）", 13, Color.argb(170, 255, 255, 255), true);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.bottomMargin = dp(6);
        content.addView(modeLabel, mlp);
        final int[] modes = {MLSettings.MODE_NATIVE, MLSettings.MODE_ABSOLUTE, MLSettings.MODE_TRACKPAD,
                MLSettings.MODE_TRACKPAD_PAD, MLSettings.MODE_KEYS_ACTION};
        final String[] modeNames = {"多点触控", "鼠标·点击", "触控板", "触控板＋手柄", "按键层"};
        final List<MLUi.Tile> modeTiles = new ArrayList<>();
        int current = host.touchMode();
        for (int i = 0; i < modes.length; i++) {
            final int m = modes[i];
            final MLUi.Tile t = tile(modeNames[i], 12);
            t.setChosen(m == current || (MLSettings.isKeyLayer(m) && MLSettings.isKeyLayer(current)));
            t.setOnClickListener(v -> {
                host.setTouchMode(m);
                int now = host.touchMode();
                for (int j = 0; j < modes.length; j++) {
                    modeTiles.get(j).setChosen(modes[j] == now
                            || (MLSettings.isKeyLayer(modes[j]) && MLSettings.isKeyLayer(now)));
                }
            });
            modeTiles.add(t);
        }
        addGrid(modeTiles, 3, 40);
        content.addView(MLUi.spacer(getContext(), 6));

        List<MLUi.Tile> tiles = new ArrayList<>();

        MLUi.Tile kb = tile("⌨\n键盘", 14);
        kb.setOnClickListener(v -> {
            close();
            host.systemKeyboard();
        });
        kb.setOnLongClickListener(v -> {
            close();
            host.glassKeyboard();
            return true;
        });
        tiles.add(kb);

        MLUi.Tile win = tile("⊞\nWin", 14);
        win.setOnClickListener(v -> MLKeys.combo(input, 0x5B));
        tiles.add(win);

        MLUi.Tile altTab = tile("⇄\nAlt+Tab", 14);
        altTab.setOnClickListener(v -> altTab());
        tiles.add(altTab);

        MLUi.Tile quick = tile("⚡\n快捷键", 14);
        quick.setOnClickListener(v -> showShortcuts());
        tiles.add(quick);

        MLUi.Tile pic = tile("▣\n画质", 14);
        pic.setOnClickListener(v -> showPicture());
        tiles.add(pic);

        final MLUi.Tile custom = tile("✚\n自定义按键", 13);
        custom.setChosen(host.customKeysOn());
        custom.setOnClickListener(v -> {
            boolean on = !host.customKeysOn();
            host.setCustomKeysOn(on);
            custom.setChosen(on);
        });
        custom.setOnLongClickListener(v -> {
            close();
            host.editCustomKeys();
            return true;
        });
        tiles.add(custom);

        MLUi.Tile perf = tile("📊\n性能显示", 13);
        perf.setChosen(MLSettings.perfOn(getContext()));
        perf.setOnClickListener(v -> showPerf());
        tiles.add(perf);

        final MLUi.Tile gyro = tile("◎\n陀螺仪瞄准", 13);
        gyro.setChosen(host.gyroAimOn());
        gyro.setOnClickListener(v -> {
            host.setGyroAimOn(!host.gyroAimOn());
            gyro.setChosen(host.gyroAimOn());
        });
        tiles.add(gyro);

        MLUi.Tile handles = tile("⚙\n把手", 14);
        handles.setOnClickListener(v -> showHandles());
        tiles.add(handles);

        pcScreen = tile("", 12);
        pcScreen.setOnClickListener(v -> {
            // One switch at a time: the key combination must be through before the next one
            long now = android.os.SystemClock.uptimeMillis();
            if (now - pcSwitchedAt < 600) {
                return;
            }
            pcSwitchedAt = now;
            host.setPcScreen(!MLSettings.pcScreenOn(getContext()));
            pcStatusChanged();
        });
        pcStatusChanged();
        tiles.add(pcScreen);

        MLUi.Tile follow = tile("", 12);
        follow.setText(icon(follow, "⛶") + "跟随客户端\n分辨率");
        follow.setChosen(MLSettings.resFollow(getContext()) == 1);
        follow.setOnClickListener(v -> toggleFollowClient());
        tiles.add(follow);

        addGrid(tiles, 3, 72);

        addNote("键盘：长按 = 透明键盘 · 自定义按键：长按 = 编辑");
        addNote("Alt+Tab：连点切换窗口，停手 1 秒后松开");

        endTile = new MLUi.Tile(getContext(), "结束串流", 14, 16);
        endTile.setNormalColor(MLUi.RED);
        endTile.setOnClickListener(v -> {
            if (endArmed) {
                disarmEnd();
                closeNow();
                host.endStream();
            }
            else {
                endArmed = true;
                endTile.setText("再点一次结束串流");
                handler.postDelayed(disarm, 3000);
            }
        });
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        elp.topMargin = dp(16);
        content.addView(endTile, elp);
    }

    private static final int CLOCK_W = 46, BATTERY_W = 70;

    private MLUi.Tile statusChip(boolean chosen) {
        MLUi.Tile t = new MLUi.Tile(getContext(), "", 11.5f, 12);
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        t.setSingleLine(true);
        t.setInsets(dp(2), dp(7)); // 23 dp drawn, 32 dp to touch
        t.setChosen(chosen);
        return t;
    }

    /** The picture in front of a tile's name, left out where the system font does not have it */
    private static String icon(TextView t, String glyph) {
        return android.os.Build.VERSION.SDK_INT < 23 || t.getPaint().hasGlyph(glyph) ? glyph + " " : "";
    }

    /** Brings the 电脑屏幕 tile up to date (new status from the PC, or switched) */
    public void pcStatusChanged() {
        if (pcScreen == null) {
            return;
        }
        int state = host.pcState();
        boolean on = MLSettings.pcScreenOn(getContext());
        String line;
        switch (state) {
            case Host.PC_READY: line = on ? "开" : "关"; break;
            case Host.PC_NO_SCREEN: line = "没接屏幕"; break;
            case Host.PC_NO_HELPER: line = "电脑没装助手"; break;
            default: line = "…"; break;
        }
        pcScreen.setText(icon(pcScreen, "🖥") + "电脑屏幕\n" + line);
        pcScreen.setAvailable(state == Host.PC_READY);
        pcScreen.setChosen(state == Host.PC_READY && on);
    }

    /** 跟随客户端分辨率: this device's size, or back to the PC's own; reconnects with the same FPS / bitrate */
    private void toggleFollowClient() {
        Context c = getContext();
        boolean client = MLSettings.resFollow(c) != 1;
        int[] size = client ? MLSettings.deviceStreamSize(c) : host.pcSize();
        int[] cur = host.streamInfo();
        MLSettings.setResFollow(c, client ? 1 : 2);
        closeNow();
        host.reconnect(size[0], size[1], cur[2], cur[3]);
    }

    private final Runnable disarm = this::disarmEnd;

    private void disarmEnd() {
        handler.removeCallbacks(disarm);
        endArmed = false;
        if (endTile != null) {
            endTile.setText("结束串流");
        }
    }

    private void altTab() {
        handler.removeCallbacks(releaseAlt);
        if (!altHeld) {
            altHeld = true;
            input.key(0xA4, true, MLKeys.modifierFor(0xA4));
        }
        byte alt = MLKeys.modifierFor(0xA4);
        input.key(0x09, true, alt);
        handler.postDelayed(() -> input.key(0x09, false, alt), 30);
        handler.postDelayed(releaseAlt, 1000);
    }

    private void updateStatus() {
        if (latency != null) {
            long rtt = MoonBridge.getEstimatedRttInfo();
            int color;
            if (rtt < 0) {
                latency.setText("延迟 --");
                color = Color.argb(90, 255, 255, 255);
            }
            else {
                int ms = (int) (rtt >> 32);
                latency.setText(String.format(Locale.ROOT, "延迟 %d ms", ms));
                color = ms < 30 ? GREEN : ms < 70 ? YELLOW : MLUi.RED;
            }
            latency.setBackground(MLUi.rounded(color, dp(13)));
        }
        if (info != null) {
            int[] s = host.streamInfo();
            info.setText(String.format(Locale.ROOT, "%d×%d · %d FPS · %.1f Mbps", s[0], s[1], s[2], s[3] / 1000f));
            // One line beside the chips: smaller letters when it is long
            float room = card.getLayoutParams().width - dp(14 * 2 + CLOCK_W + BATTERY_W + 6 * 2 + 2);
            info.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            float w = info.getPaint().measureText(info.getText().toString());
            if (w > room && room > 0) {
                info.setTextSize(TypedValue.COMPLEX_UNIT_PX, info.getTextSize() * room / w);
            }
            clockChip.setText(MLStatusLine.clockText());
            batteryChip.setText(MLStatusLine.batteryText(getContext()));
        }
    }

    // ---- 快捷键 page ----

    private void showShortcuts() {
        content.removeAllViews();
        latency = null;
        info = null;
        addBackHeader("快捷键");
        View gap = MLUi.spacer(getContext(), 12);
        content.addView(gap);
        Object[][] items = {
                {"Esc", new int[] {0x1B}}, {"Tab", new int[] {0x09}}, {"Enter", new int[] {0x0D}},
                {"Delete", new int[] {0x2E}}, {"Alt+F4\n关闭", new int[] {0xA4, 0x73}}, {"Alt+Enter\n全屏", new int[] {0xA4, 0x0D}},
                {"复制\nCtrl+C", new int[] {0xA2, 0x43}}, {"粘贴\nCtrl+V", new int[] {0xA2, 0x56}}, {"剪切\nCtrl+X", new int[] {0xA2, 0x58}},
                {"全选\nCtrl+A", new int[] {0xA2, 0x41}}, {"撤销\nCtrl+Z", new int[] {0xA2, 0x5A}}, {"任务\n管理器", new int[] {0xA2, 0xA0, 0x1B}},
                {"显示\n桌面", new int[] {0x5B, 0x44}}, {"截图\nWin+Shift+S", new int[] {0x5B, 0xA0, 0x53}}, {"F11", new int[] {0x7A}},
        };
        List<MLUi.Tile> tiles = new ArrayList<>();
        for (Object[] it : items) {
            final int[] keys = (int[]) it[1];
            MLUi.Tile t = tile((String) it[0], 13);
            t.setOnClickListener(v -> MLKeys.combo(input, keys));
            tiles.add(t);
        }
        addGrid(tiles, 3, 58);
        addNote("Ctrl+Alt+Del 是 Windows 的安全键，任何远程软件都发不过去；要结束程序请用「任务管理器」。");
    }

    // ---- 画质 page ----

    private int pickW, pickH, pickFollow, pickFps;
    private float pickMbps;
    private boolean pickPS, pickUltra;

    private void showPicture() {
        content.removeAllViews();
        latency = null;
        info = null;
        final Context c = getContext();
        addBackHeader("画质（改完点「应用」，几秒内重新连上）");

        int[] cur = host.streamInfo();
        int follow = MLSettings.resFollow(c);
        pickW = cur[0];
        pickH = cur[1];
        pickFollow = follow;
        pickFps = cur[2] >= 45 ? 60 : 30;
        pickMbps = Math.max(2f, Math.min(80f, Math.round(cur[3] / 500f) / 2f));
        pickPS = MLSettings.padTypePS(c);
        pickUltra = MLSettings.ultraLow(c);

        int[] dev = MLSettings.deviceStreamSize(c);
        int[] pc = host.pcSize();
        final Object[][] res = {
                {"跟随本机\n" + dev[0] + "×" + dev[1], dev[0], dev[1], 1},
                {"跟随电脑\n" + pc[0] + "×" + pc[1], pc[0], pc[1], 2},
                {"省电 4:3\n1440×1080", 1440, 1080, 0},
                {"1024×768", 1024, 768, 0},
                {"1280×720", 1280, 720, 0},
                {"2560×1440", 2560, 1440, 0},
        };
        addSection("分辨率");
        final List<MLUi.Tile> resTiles = new ArrayList<>();
        int chosen = -1;
        for (int i = 0; i < res.length; i++) {
            int f = (Integer) res[i][3];
            if (follow != 0 ? f == follow : (f == 0 && (Integer) res[i][1] == cur[0] && (Integer) res[i][2] == cur[1])) {
                chosen = i;
            }
        }
        if (chosen < 0 && cur[0] == 1920 && cur[1] == 1080) {
            chosen = 1;
        }
        for (int i = 0; i < res.length; i++) {
            final Object[] r = res[i];
            final MLUi.Tile t = tile((String) r[0], 12);
            t.setChosen(i == chosen);
            t.setOnClickListener(v -> {
                for (MLUi.Tile o : resTiles) {
                    o.setChosen(o == t);
                }
                pickW = (Integer) r[1];
                pickH = (Integer) r[2];
                pickFollow = (Integer) r[3];
            });
            resTiles.add(t);
        }
        addGrid(resTiles, 3, 52);

        addSection("帧率");
        final List<MLUi.Tile> fpsTiles = new ArrayList<>();
        for (final int f : new int[] {30, 60}) {
            final MLUi.Tile t = tile(f + " FPS", 14);
            t.setChosen(f == pickFps);
            t.setOnClickListener(v -> {
                for (MLUi.Tile o : fpsTiles) {
                    o.setChosen(o == t);
                }
                pickFps = f;
            });
            fpsTiles.add(t);
        }
        addGrid(fpsTiles, 2, 40);

        final TextView rateLabel = text("", 13, Color.argb(170, 255, 255, 255), true);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = dp(12);
        content.addView(rateLabel, rlp);
        rateLabel.setText(String.format(Locale.ROOT, "码率：%.1f Mbps", pickMbps));
        SeekBar bar = new SeekBar(c);
        bar.setMax(156); // 2..80 in 0.5 steps
        bar.setProgress((int) ((pickMbps - 2f) * 2));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                pickMbps = 2f + p * 0.5f;
                rateLabel.setText(String.format(Locale.ROOT, "码率：%.1f Mbps", pickMbps));
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {}

            @Override
            public void onStopTrackingTouch(SeekBar s) {}
        });
        content.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40)));
        addNote("局域网玩音游：60 FPS、20–40 Mbps 比较稳");

        addSection("超低延迟模式（音游）");
        final MLUi.Tile ultra = tile(pickUltra ? "已开启" : "已关闭", 14);
        ultra.setChosen(pickUltra);
        ultra.setOnClickListener(v -> {
            pickUltra = !pickUltra;
            ultra.setChosen(pickUltra);
            ultra.setText(pickUltra ? "已开启" : "已关闭");
        });
        List<MLUi.Tile> one = new ArrayList<>();
        one.add(ultra);
        addGrid(one, 1, 40);
        addNote("画面一到就显示、不排队，声音缓冲最小，固定 60 FPS。画质不变，重新连接后生效。");

        addSection("屏幕手柄 / 自定义手柄键在电脑上是");
        final List<MLUi.Tile> padTiles = new ArrayList<>();
        final MLUi.Tile xbox = tile("Xbox\nXInput（默认）", 12);
        final MLUi.Tile ps = tile("PlayStation\nDirectInput", 12);
        xbox.setChosen(!pickPS);
        ps.setChosen(pickPS);
        xbox.setOnClickListener(v -> {
            pickPS = false;
            xbox.setChosen(true);
            ps.setChosen(false);
        });
        ps.setOnClickListener(v -> {
            pickPS = true;
            xbox.setChosen(false);
            ps.setChosen(true);
        });
        padTiles.add(xbox);
        padTiles.add(ps);
        addGrid(padTiles, 2, 52);

        MLUi.Tile apply = new MLUi.Tile(c, "应用并重新连接", 14, 16);
        apply.setNormalColor(MLUi.ACCENT);
        apply.setOnClickListener(v -> {
            MLSettings.setResFollow(c, pickFollow);
            MLSettings.setPadTypePS(c, pickPS);
            MLSettings.setUltraLow(c, pickUltra);
            int fps = pickUltra ? 60 : pickFps;
            closeNow();
            host.reconnect(pickW, pickH, fps, (int) (pickMbps * 1000));
        });
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        alp.topMargin = dp(14);
        content.addView(apply, alp);
    }

    // ---- 把手 page ----

    private interface IntSetter {
        void set(int v);
    }

    private void addSlider(final String title, final String unit, int min, int max, int value, final IntSetter setter) {
        final TextView label = text(title + "：" + value + unit, 13, Color.argb(170, 255, 255, 255), true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        content.addView(label, lp);
        final int lo = min;
        SeekBar bar = new SeekBar(getContext());
        bar.setMax(max - min);
        bar.setProgress(value - min);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                label.setText(title + "：" + (p + lo) + unit);
                if (fromUser) {
                    setter.set(p + lo);
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {}

            @Override
            public void onStopTrackingTouch(SeekBar s) {}
        });
        content.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40)));
    }

    private void showHandles() {
        content.removeAllViews();
        latency = null;
        info = null;
        final Context c = getContext();
        addBackHeader("把手");
        addSlider("长度", " dp", 30, 160, MLEdgeHandle.lengthDp(c), v -> {
            MLSettings.prefs(c).edit().putInt(MLEdgeHandle.KEY_LEN, v).apply();
            host.handlesChanged();
        });
        addSlider("粗细", " dp", 3, 14, MLEdgeHandle.thicknessDp(c), v -> {
            MLSettings.prefs(c).edit().putInt(MLEdgeHandle.KEY_THICK, v).apply();
            host.handlesChanged();
        });
        addSlider("不透明度", " %", 20, 100, MLEdgeHandle.alphaPercent(c), v -> {
            MLSettings.prefs(c).edit().putInt(MLEdgeHandle.KEY_ALPHA, v).apply();
            host.handlesChanged();
        });

        addSection("键盘把手（橙色，向内滑 = 打开 / 收起透明键盘）");
        final List<MLUi.Tile> chips = new ArrayList<>();
        final MLUi.Tile on = tile("开", 14);
        final MLUi.Tile off = tile("关", 14);
        on.setChosen(MLSettings.kbHandleOn(c));
        off.setChosen(!MLSettings.kbHandleOn(c));
        on.setOnClickListener(v -> {
            MLSettings.setKbHandleOn(c, true);
            on.setChosen(true);
            off.setChosen(false);
            host.handlesChanged();
        });
        off.setOnClickListener(v -> {
            MLSettings.setKbHandleOn(c, false);
            on.setChosen(false);
            off.setChosen(true);
            host.handlesChanged();
        });
        chips.add(on);
        chips.add(off);
        addGrid(chips, 2, 40);
        addNote("两个把手都可以长按 0.45 秒后拖动，松手会贴到较近的一边。");
    }

    // ---- 性能显示 page ----

    private void showPerf() {
        content.removeAllViews();
        latency = null;
        info = null;
        final Context c = getContext();
        addBackHeader("性能显示");
        addSection("总开关（默认关闭）");
        final MLUi.Tile master = tile(MLSettings.perfOn(c) ? "已开启" : "已关闭", 14);
        master.setChosen(MLSettings.perfOn(c));
        master.setOnClickListener(v -> {
            boolean on = !MLSettings.perfOn(c);
            MLSettings.setPerfOn(c, on);
            master.setChosen(on);
            master.setText(on ? "已开启" : "已关闭");
            host.perfChanged();
        });
        List<MLUi.Tile> one = new ArrayList<>();
        one.add(master);
        addGrid(one, 1, 40);

        addSection("显示哪些项目（点选 / 取消）");
        List<MLUi.Tile> tiles = new ArrayList<>();
        for (int i = 0; i < MLSettings.PERF_KEYS.length; i++) {
            final int index = i;
            final MLUi.Tile t = tile(MLSettings.PERF_NAMES[i], 13);
            t.setChosen(MLSettings.perfItem(c, i));
            t.setOnClickListener(v -> {
                boolean on = !MLSettings.perfItem(c, index);
                MLSettings.setPerfItem(c, index, on);
                t.setChosen(on);
                host.perfChanged();
            });
            tiles.add(t);
        }
        addGrid(tiles, 2, 44);
        addNote("每秒更新一次，显示在左上角。估算总延迟 = 网络 + 电脑处理 + 设备。");
    }

    /** Shown once when a feature needs something the device lacks */
    public void toast(String s) {
        Toast.makeText(getContext(), s, Toast.LENGTH_SHORT).show();
    }
}
