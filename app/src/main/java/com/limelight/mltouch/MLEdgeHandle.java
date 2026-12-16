package com.limelight.mltouch;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * ML Touch: a small pill on the screen edge (the side-bar handle and the keyboard handle).
 * Swipe inward from it = its action; a plain tap does nothing (so game taps near the edge
 * never trigger it). Hold 0.45 s to pick it up and drag it; on release it snaps to the
 * nearer side and remembers side + height. Length, thickness and opacity are shared settings.
 */
@SuppressLint("ViewConstructor")
public class MLEdgeHandle extends View {
    public interface Listener {
        void onSwipeIn();
    }

    // Look, shared by both handles
    public static final String KEY_LEN = "mlHandleLen";        // dp, 30..160
    public static final String KEY_THICK = "mlHandleThick";    // dp, 3..14
    public static final String KEY_ALPHA = "mlHandleAlpha";    // percent, 20..100

    public static final int KIND_SIDEBAR = 0;
    public static final int KIND_KEYBOARD = 1;

    public static final int ORANGE = Color.rgb(0xFF, 0x9F, 0x0A);

    private final int kind;
    private final int color;
    private final Listener listener;
    private final float density;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bar = new RectF();
    private final List<Rect> exclusion = new ArrayList<>();
    private boolean left;
    private float yFrac;
    private float sx, sy;
    private boolean picked, fired;
    private final Runnable pick = () -> {
        picked = true;
        setScaleX(1.25f);
        setScaleY(1.25f);
        invalidate();
    };

    public MLEdgeHandle(Context c, int kind, int color, Listener listener) {
        super(c);
        this.kind = kind;
        this.color = color;
        this.listener = listener;
        density = c.getResources().getDisplayMetrics().density;
        exclusion.add(new Rect());
        loadPlace();
    }

    private static int clampInt(SharedPreferences p, String key, int def, int min, int max) {
        int v;
        try {
            v = p.getInt(key, def);
        } catch (ClassCastException e) {
            v = def;
        }
        return Math.max(min, Math.min(max, v));
    }

    public static int lengthDp(Context c) {
        return clampInt(MLSettings.prefs(c), KEY_LEN, 64, 30, 160);
    }

    public static int thicknessDp(Context c) {
        return clampInt(MLSettings.prefs(c), KEY_THICK, 6, 3, 14);
    }

    public static int alphaPercent(Context c) {
        return clampInt(MLSettings.prefs(c), KEY_ALPHA, 55, 20, 100);
    }

    private void loadPlace() {
        SharedPreferences p = MLSettings.prefs(getContext());
        boolean barLeft = p.getBoolean(MLSettings.KEY_HANDLE_LEFT, false);
        if (kind == KIND_SIDEBAR) {
            left = barLeft;
            yFrac = p.getFloat(MLSettings.KEY_HANDLE_Y, 0.5f);
        }
        else {
            String side = p.getString(MLSettings.KEY_KB_HANDLE_SIDE, null);
            left = side == null ? barLeft : "left".equals(side);
            yFrac = p.getFloat(MLSettings.KEY_KB_HANDLE_Y, 0.75f);
        }
    }

    private void savePlace() {
        SharedPreferences.Editor e = MLSettings.prefs(getContext()).edit();
        if (kind == KIND_SIDEBAR) {
            e.putBoolean(MLSettings.KEY_HANDLE_LEFT, left).putFloat(MLSettings.KEY_HANDLE_Y, yFrac);
        }
        else {
            e.putString(MLSettings.KEY_KB_HANDLE_SIDE, left ? "left" : "right").putFloat(MLSettings.KEY_KB_HANDLE_Y, yFrac);
        }
        e.apply();
    }

    public boolean isLeft() {
        return left;
    }

    private int touchWidthPx() {
        return (int) (Math.max(34, thicknessDp(getContext()) + 28) * density + 0.5f);
    }

    private int touchHeightPx() {
        return (int) (Math.max(96, lengthDp(getContext()) + 32) * density + 0.5f);
    }

    /** Puts the handle at its saved side and height with the current look; call after size or look changes */
    public void place() {
        ViewGroup parent = (ViewGroup) getParent();
        if (parent == null || parent.getWidth() == 0) {
            return;
        }
        int w = parent.getWidth(), h = parent.getHeight();
        int hw = touchWidthPx(), hh = Math.min(touchHeightPx(), h);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(hw, hh, Gravity.TOP | Gravity.START);
        lp.leftMargin = left ? 0 : w - hw;
        lp.topMargin = Math.max(0, Math.min(h - hh, (int) (yFrac * h) - hh / 2));
        setTranslationX(0);
        setTranslationY(0);
        setLayoutParams(lp);
        invalidate();
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // The system back swipe must not take the swipe that starts here
            exclusion.get(0).set(0, 0, r - l, b - t);
            setSystemGestureExclusionRects(Collections.unmodifiableList(exclusion));
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        Context c = getContext();
        float bw = thicknessDp(c) * density, bh = Math.min(lengthDp(c) * density, getHeight() - 4 * density);
        float inset = 9 * density;
        float x = left ? inset : getWidth() - inset - bw;
        float y = (getHeight() - bh) / 2f;
        bar.set(x, y, x + bw, y + bh);
        int alpha = Math.round(alphaPercent(c) * 2.55f);
        // Soft dark shadow (two faint wider layers), so it shows on bright pictures too
        paint.setStyle(Paint.Style.FILL);
        float s1 = 3 * density, s2 = 1.8f * density;
        paint.setColor(Color.argb(28, 0, 0, 0));
        canvas.drawRoundRect(bar.left - s1, bar.top - s1 + density, bar.right + s1, bar.bottom + s1 + density, bw / 2 + s1, bw / 2 + s1, paint);
        paint.setColor(Color.argb(45, 0, 0, 0));
        canvas.drawRoundRect(bar.left - s2, bar.top - s2 + density, bar.right + s2, bar.bottom + s2 + density, bw / 2 + s2, bw / 2 + s2, paint);
        // The pill at the chosen opacity
        int fill = picked ? (kind == KIND_SIDEBAR ? MLUi.ACCENT : color)
                : Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color));
        paint.setColor(fill);
        canvas.drawRoundRect(bar, bw / 2, bw / 2, paint);
        // 1 dp dark outline (black 55 %)
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(density);
        paint.setColor(Color.argb(140, 0, 0, 0));
        canvas.drawRoundRect(bar, bw / 2, bw / 2, paint);
        paint.setStyle(Paint.Style.FILL);
        if (kind == KIND_KEYBOARD) {
            // A small ⌨ above the line says what this handle is for
            glyph.setTextSize(12 * density);
            glyph.setColor(Color.argb(Math.max(alpha, 200), Color.red(color), Color.green(color), Color.blue(color)));
            canvas.drawText("⌨", bar.centerX(), bar.top - 3 * density, glyph);
        }
    }

    private final Paint glyph = new Paint(Paint.ANTI_ALIAS_FLAG);
    {
        glyph.setTextAlign(Paint.Align.CENTER);
        glyph.setShadowLayer(2f, 0, 1f, Color.argb(200, 0, 0, 0));
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                sx = e.getRawX();
                sy = e.getRawY();
                picked = false;
                fired = false;
                handler.postDelayed(pick, 450);
                return true;
            case MotionEvent.ACTION_MOVE: {
                float dx = e.getRawX() - sx, dy = e.getRawY() - sy;
                if (picked) {
                    setTranslationX(dx);
                    setTranslationY(dy);
                    return true;
                }
                if (Math.hypot(dx, dy) > 10 * density) {
                    handler.removeCallbacks(pick);
                }
                float inward = left ? dx : -dx;
                if (!fired && inward > 28 * density && Math.abs(dy) < inward * 1.2f) {
                    fired = true;
                    listener.onSwipeIn();
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                handler.removeCallbacks(pick);
                if (picked) {
                    picked = false;
                    setScaleX(1f);
                    setScaleY(1f);
                    View parent = (View) getParent();
                    float cx = getLeft() + getTranslationX() + getWidth() / 2f;
                    float cy = getTop() + getTranslationY() + getHeight() / 2f;
                    left = cx < parent.getWidth() / 2f;
                    yFrac = Math.max(0.05f, Math.min(0.95f, cy / parent.getHeight()));
                    savePlace();
                    place();
                }
                // A plain tap does nothing on purpose
                return true;
            default:
                return true;
        }
    }
}
