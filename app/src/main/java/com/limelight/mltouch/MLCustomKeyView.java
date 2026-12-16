package com.limelight.mltouch;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

/**
 * ML Touch: one custom key during a stream. It is its own small view so a finger on it
 * never reaches the stream (or the host as a touch), whatever the control mode.
 */
@SuppressLint("ViewConstructor")
public class MLCustomKeyView extends View {
    public interface Listener {
        void onKeyChanged(MLCustomKey key, boolean down);
    }

    final MLCustomKey key;
    private final Listener listener;
    private boolean held;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);

    public MLCustomKeyView(Context context, MLCustomKey key, Listener listener) {
        super(context);
        this.key = key;
        this.listener = listener;
        float density = context.getResources().getDisplayMetrics().density;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(1.5f * density);
        text.setColor(Color.WHITE);
        text.setTextAlign(Paint.Align.CENTER);
        text.setFakeBoldText(true);
    }

    static void drawKey(Canvas canvas, String label, float cx, float cy, float r, boolean lit, int border,
                        Paint fill, Paint stroke, Paint text, float density) {
        fill.setColor(lit ? Color.argb(115, 255, 255, 255) : Color.argb(77, 0, 0, 0));
        canvas.drawCircle(cx, cy, r, fill);
        stroke.setColor(border);
        canvas.drawCircle(cx, cy, r - stroke.getStrokeWidth() / 2f, stroke);
        float size = Math.max(10f * density, r * 0.62f);
        text.setTextSize(size);
        float w = text.measureText(label);
        if (w > r * 1.7f) {
            text.setTextSize(size * (r * 1.7f) / w);
        }
        Paint.FontMetrics fm = text.getFontMetrics();
        canvas.drawText(label, cx, cy - (fm.ascent + fm.descent) / 2f, text);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float r = Math.min(getWidth(), getHeight()) / 2f;
        drawKey(canvas, key.shortLabel(), getWidth() / 2f, getHeight() / 2f, r, held,
                Color.argb(140, 255, 255, 255), fill, stroke, text,
                getResources().getDisplayMetrics().density);
    }

    public void release() {
        if (held) {
            held = false;
            listener.onKeyChanged(key, false);
            invalidate();
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                // Only the round key itself, not the corners of its square
                float r = Math.min(getWidth(), getHeight()) / 2f;
                float dx = event.getX() - getWidth() / 2f;
                float dy = event.getY() - getHeight() / 2f;
                if (dx * dx + dy * dy > r * r * 1.1f) {
                    return false;
                }
                requestUnbufferedDispatch(event);
                if (!held) {
                    held = true;
                    listener.onKeyChanged(key, true);
                    invalidate();
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                release();
                return true;
            default:
                return true;
        }
    }
}
