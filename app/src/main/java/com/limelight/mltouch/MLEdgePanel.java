package com.limelight.mltouch;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.limelight.nvstream.input.KeyboardPacket;

/**
 * ML Touch: the right-edge swipe panel, present in every mode.
 * A thin, almost invisible strip on the right edge; swiping left from it (or tapping it)
 * opens a translucent dark panel of PC shortcuts. Swiping right or tapping outside closes it.
 * Touches on the strip and on the panel never reach the PC.
 */
@SuppressLint("ViewConstructor")
public class MLEdgePanel extends FrameLayout {
    public interface Actions {
        void onKeyboard();
        void onEditCustomKeys();
    }

    private final MLInput input;
    private final Actions actions;
    private final float density;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final View strip;
    private final LinearLayout card;
    private float downX, downY;
    private boolean swipeClosing;

    public MLEdgePanel(Context context, MLInput input, Actions actions) {
        super(context);
        this.input = input;
        this.actions = actions;
        density = context.getResources().getDisplayMetrics().density;
        setVisibility(GONE);
        setBackgroundColor(Color.argb(40, 0, 0, 0));

        // The panel itself: a dark translucent column on the right
        card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundColor(Color.argb(205, 24, 24, 28));
        int pad = (int) (10 * density);
        card.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(context);
        title.setText("快捷键（右滑或点空白处关闭）");
        title.setTextColor(Color.argb(170, 255, 255, 255));
        title.setTextSize(13);
        title.setPadding(0, 0, 0, pad);
        card.addView(title);

        addRow(btn("键盘", v -> { close(); actions.onKeyboard(); }),
               btn("Win", v -> combo(0x5B)));
        addRow(btn("Esc", v -> combo(0x1B)),
               btn("Tab", v -> combo(0x09)));
        addRow(btn("Alt+Tab", v -> combo(0xA4, 0x09)),
               btn("Alt+F4", v -> combo(0xA4, 0x73)));
        addRow(btn("任务管理器", v -> combo(0xA2, 0xA0, 0x1B)),
               btn("显示桌面", v -> combo(0x5B, 0x44)));
        addRow(btn("复制", v -> combo(0xA2, 0x43)),
               btn("粘贴", v -> combo(0xA2, 0x56)));
        addRow(btn("全选", v -> combo(0xA2, 0x41)),
               btn("截图", v -> combo(0x5B, 0xA0, 0x53)));
        LinearLayout.LayoutParams wide = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, (int) (44 * density));
        wide.topMargin = (int) (8 * density);
        card.addView(btn("编辑自定义按键", v -> { close(); actions.onEditCustomKeys(); }), wide);

        ScrollView scroll = new ScrollView(context);
        scroll.addView(card);
        scroll.setBackgroundColor(Color.argb(205, 24, 24, 28));
        addView(scroll, new LayoutParams((int) (260 * density), LayoutParams.MATCH_PARENT, Gravity.END));

        // The thin strip on the right edge
        strip = new View(context);
        strip.setBackgroundColor(Color.argb(22, 255, 255, 255));
        strip.setOnTouchListener(new OnTouchListener() {
            private float sx;
            private boolean opened;

            @SuppressLint("ClickableViewAccessibility")
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        sx = e.getRawX();
                        opened = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        if (!opened && sx - e.getRawX() > 20 * density) {
                            opened = true;
                            open();
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!opened) {
                            open(); // a tap opens it too
                        }
                        return true;
                    default:
                        return true;
                }
            }
        });
    }

    /** The strip is added to the game layout separately, under the panel */
    public View getStrip() {
        return strip;
    }

    public static int stripWidthPx(Context c) {
        return (int) (16 * c.getResources().getDisplayMetrics().density);
    }

    private Button btn(String text, OnClickListener l) {
        Button b = new Button(getContext());
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(14);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.argb(60, 255, 255, 255));
        bg.setCornerRadius(8 * density);
        b.setBackground(bg);
        b.setPadding(0, 0, 0, 0);
        b.setOnClickListener(l);
        return b;
    }

    private void addRow(Button a, Button b) {
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, (int) (44 * density), 1f);
        lp.rightMargin = (int) (4 * density);
        row.addView(a, lp);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, (int) (44 * density), 1f);
        lp2.leftMargin = (int) (4 * density);
        row.addView(b, lp2);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rowLp.bottomMargin = (int) (8 * density);
        card.addView(row, rowLp);
    }

    private static byte modifierFor(int vk) {
        switch (vk) {
            case 0x10: case 0xA0: case 0xA1: return KeyboardPacket.MODIFIER_SHIFT;
            case 0x11: case 0xA2: case 0xA3: return KeyboardPacket.MODIFIER_CTRL;
            case 0x12: case 0xA4: case 0xA5: return KeyboardPacket.MODIFIER_ALT;
            case 0x5B: case 0x5C: return KeyboardPacket.MODIFIER_META;
            default: return 0;
        }
    }

    /** Presses the keys in order and lets go of them in reverse order */
    private void combo(final int... vks) {
        byte mods = 0;
        for (int vk : vks) {
            mods |= modifierFor(vk);
            input.key(vk, true, mods);
        }
        final byte held = mods;
        handler.postDelayed(() -> {
            byte m = held;
            for (int i = vks.length - 1; i >= 0; i--) {
                m &= (byte) ~modifierFor(vks[i]);
                input.key(vks[i], false, m);
            }
        }, 50);
    }

    public boolean isOpen() {
        return getVisibility() == VISIBLE;
    }

    public void open() {
        setVisibility(VISIBLE);
        bringToFront();
    }

    public void close() {
        setVisibility(GONE);
    }

    private boolean insideCard(float x) {
        return x >= getWidth() - 260 * density;
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        // A swipe to the right anywhere on the panel closes it
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                swipeClosing = false;
                return false;
            case MotionEvent.ACTION_MOVE:
                if (e.getX() - downX > 40 * density && Math.abs(e.getY() - downY) < e.getX() - downX) {
                    swipeClosing = true;
                    return true;
                }
                return false;
            default:
                return false;
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        // Everything that reaches here is outside the buttons: never sent to the PC
        if (swipeClosing) {
            if (e.getActionMasked() == MotionEvent.ACTION_MOVE || e.getActionMasked() == MotionEvent.ACTION_UP) {
                close();
                swipeClosing = false;
            }
            return true;
        }
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            downX = e.getX();
            downY = e.getY();
        }
        else if (e.getActionMasked() == MotionEvent.ACTION_MOVE) {
            if (e.getX() - downX > 40 * density) {
                close();
            }
        }
        else if (e.getActionMasked() == MotionEvent.ACTION_UP) {
            if (!insideCard(downX)) {
                close(); // tap outside
            }
        }
        return true;
    }
}
