package com.limelight.mltouch;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * ML Touch: the look shared by the side bar, key row and pickers.
 */
public final class MLUi {
    private MLUi() {}

    public static final int ACCENT = Color.rgb(51, 158, 255);
    public static final int TILE = Color.argb(26, 255, 255, 255);
    public static final int PANEL = Color.argb(237, 15, 18, 26);
    public static final int RED = Color.argb(230, 191, 46, 41);

    public static int dp(Context c, float v) {
        return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
    }

    public static GradientDrawable rounded(int color, float radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radiusPx);
        return d;
    }

    /** A tile / chip: white text on a rounded translucent square. Long press optional. */
    public static class Tile extends TextView {
        private boolean chosen;
        private int normalColor = TILE;
        private final float radius;
        private int insetTop, insetBottom;

        public Tile(Context c, String text, float radiusDp, float textSp) {
            super(c);
            radius = dp(c, radiusDp);
            setText(text);
            setTextColor(Color.WHITE);
            setTextSize(TypedValue.COMPLEX_UNIT_SP, textSp);
            setGravity(Gravity.CENTER);
            setMaxLines(2);
            setEllipsize(TextUtils.TruncateAt.END);
            getPaint().setFakeBoldText(true);
            setBackground(rounded(normalColor, radius));
            setClickable(true);
        }

        public void setNormalColor(int color) {
            normalColor = color;
            refresh();
        }

        public void setChosen(boolean chosen) {
            this.chosen = chosen;
            refresh();
        }

        /** Small chips: the drawn part is lower than the part that takes the finger */
        public void setInsets(int top, int bottom) {
            insetTop = top;
            insetBottom = bottom;
            refresh();
        }

        /** False = grey and not tappable */
        public void setAvailable(boolean on) {
            setEnabled(on);
            setTextColor(on ? Color.WHITE : Color.argb(90, 255, 255, 255));
            setAlpha(1f);
        }

        public boolean isChosen() {
            return chosen;
        }

        private void refresh() {
            GradientDrawable d = rounded(chosen ? ACCENT : normalColor, radius);
            boolean inset = insetTop != 0 || insetBottom != 0;
            setBackground(inset ? new InsetDrawable(d, 0, insetTop, 0, insetBottom) : d);
            if (inset) {
                setPadding(0, insetTop, 0, insetBottom);
            }
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (!isEnabled()) {
                return true;
            }
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                setAlpha(0.6f);
            }
            else if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                setAlpha(1f);
            }
            return super.onTouchEvent(e);
        }
    }

    public interface PickListener {
        void onPicked(MLKeys.Item item, boolean on);
    }

    /**
     * A sheet over the screen with a grid of keys. multi = several can be switched
     * on/off (closed with 完成), otherwise the first tap picks one and closes.
     */
    @SuppressLint("ClickableViewAccessibility")
    public static void showKeyPicker(final ViewGroup host, String title, List<MLKeys.Item> items,
                                     Set<Integer> chosen, final boolean multi,
                                     final PickListener picked, final Runnable closed) {
        final Context c = host.getContext();
        final FrameLayout shade = new FrameLayout(c);
        shade.setBackgroundColor(Color.argb(140, 0, 0, 0));
        shade.setOnTouchListener((v, e) -> true); // nothing below gets these fingers

        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(rounded(Color.argb(247, 18, 20, 28), dp(c, 18)));
        int pad = dp(c, 14);
        box.setPadding(pad, pad, pad, pad);

        LinearLayout head = new LinearLayout(c);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView label = new TextView(c);
        label.setText(title);
        label.setTextColor(Color.WHITE);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        label.getPaint().setFakeBoldText(true);
        head.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final Runnable close = () -> {
            host.removeView(shade);
            if (closed != null) {
                closed.run();
            }
        };
        Tile done = new Tile(c, multi ? "完成" : "取消", 10, 14);
        done.setNormalColor(multi ? ACCENT : TILE);
        done.setOnClickListener(v -> close.run());
        head.addView(done, new LinearLayout.LayoutParams(dp(c, 86), dp(c, 36)));
        box.addView(head);

        ScrollView scroll = new ScrollView(c);
        GridLayout grid = new GridLayout(c);
        int cell = dp(c, 68), gap = dp(c, 4);
        int maxW = Math.min(host.getWidth() - dp(c, 30), dp(c, 680));
        int cols = Math.max(1, (maxW - pad * 2) / (cell + gap * 2));
        grid.setColumnCount(cols);
        final Set<Integer> on = new HashSet<>();
        if (chosen != null) {
            on.addAll(chosen);
        }
        for (final MLKeys.Item item : items) {
            final Tile t = new Tile(c, item.name, 10, 14);
            t.setChosen(on.contains(item.code));
            t.setOnClickListener(v -> {
                if (multi) {
                    t.setChosen(!t.isChosen());
                    picked.onPicked(item, t.isChosen());
                }
                else {
                    picked.onPicked(item, true);
                    close.run();
                }
            });
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = cell;
            lp.height = dp(c, 44);
            lp.setMargins(gap, gap, gap, gap);
            grid.addView(t, lp);
        }
        scroll.addView(grid);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, 0, 1f);
        slp.topMargin = dp(c, 10);
        box.addView(scroll, slp);

        int boxH = Math.min(host.getHeight() - dp(c, 40), dp(c, 480));
        shade.addView(box, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, boxH, Gravity.CENTER));
        host.addView(shade, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        shade.bringToFront();
    }

    public static View spacer(Context c, int heightDp) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(c, heightDp)));
        return v;
    }
}
