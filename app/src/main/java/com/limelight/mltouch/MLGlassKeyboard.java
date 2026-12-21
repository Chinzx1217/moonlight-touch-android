package com.limelight.mltouch;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.util.SparseArray;
import android.util.SparseIntArray;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import com.limelight.nvstream.input.KeyboardPacket;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * ML Touch: a see-through keyboard over the bottom of the stream. Keys stay down
 * as long as the finger stays on them (games can use it), several at once.
 * Shift / Ctrl / Alt / Win latch: tap one, the next key gets it (tap again to unlatch).
 * Three layouts (see MLKbLayout); a touch between keys goes to the nearest key.
 */
@SuppressLint("ViewConstructor")
public class MLGlassKeyboard extends View {
    /** The drag bar on top and the corner grips: move, resize, dock at the bottom */
    public interface BarListener {
        /** New top-left of the keyboard in the parent's coordinates, while dragging */
        void onMove(float x, float y);
        void onMoveEnd();
        void onDock();
        /** A bottom corner is dragged to this point (parent's coordinates); the other side stays */
        void onResize(boolean leftCorner, float x, float y);
        void onResizeEnd();
    }

    private static final int BAR_DRAG = 0;
    private static final int BAR_DOCK = 1;
    private static final int BAR_HIDE = 2;
    private static final int BAR_LAYOUT = 3;
    private static final int GRIP_LEFT = 4;
    private static final int GRIP_RIGHT = 5;

    private static final int GRIP_DP = 20;      // strip under the keys of a floating keyboard
    private static final int GRIP_WIDTH_DP = 64;

    private final MLInput input;
    private final Runnable onClose;
    private BarListener barListener;
    private final float barH;
    private final RectF dockBtn = new RectF(), hideBtn = new RectF(), layoutBtn = new RectF();
    private int barPointer = -1;
    private int barTarget;
    private float grabX, grabY;
    private final Paint barText = new Paint(Paint.ANTI_ALIAS_FLAG);

    private int layout;
    private boolean symbols;
    private boolean floating;
    private MLKbLayout board;
    private final SparseIntArray fingers = new SparseIntArray(); // pointer id -> key index
    private final SparseArray<Bubble> bubbles = new SparseArray<>(); // pointer id -> enlarged key
    private final Set<Integer> latched = new HashSet<>();
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF tmp = new RectF();
    private final float density;

    public MLGlassKeyboard(Context c, MLInput input, Runnable onClose) {
        super(c);
        this.input = input;
        this.onClose = onClose;
        density = c.getResources().getDisplayMetrics().density;
        layout = MLSettings.kbLayout(c);
        barH = 28 * density;
        barText.setColor(Color.WHITE);
        barText.setTextAlign(Paint.Align.CENTER);
        barText.setTextSize(13 * density);
        barText.setFakeBoldText(true);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(density);
        stroke.setColor(Color.argb(128, 255, 255, 255));
        text.setColor(Color.WHITE);
        text.setTextAlign(Paint.Align.CENTER);
        // Dark text shadow: readable on bright and dark pictures alike
        text.setShadowLayer(2.5f * density, 0, density, Color.argb(200, 0, 0, 0));
        barText.setShadowLayer(2.5f * density, 0, density, Color.argb(200, 0, 0, 0));
        rebuild();
    }

    public void setBarListener(BarListener l) {
        barListener = l;
    }

    /** Height of the drag bar, added on top of the keys */
    public static int barHeightPx(Context c) {
        return (int) (28 * c.getResources().getDisplayMetrics().density + 0.5f);
    }

    /** Height of the strip with the resize grips, added below the keys when floating */
    public static int gripHeightPx(Context c) {
        return (int) (GRIP_DP * c.getResources().getDisplayMetrics().density + 0.5f);
    }

    /** Floating = with resize grips at the bottom corners */
    public void setFloating(boolean on) {
        if (floating != on) {
            floating = on;
            rebuild();
        }
    }

    private float gripH() {
        return floating ? GRIP_DP * density : 0;
    }

    /** Places the keys again; the caller has let go of the held ones */
    private void rebuild() {
        board = new MLKbLayout(layout, symbols, Math.max(1, getWidth()), barH,
                Math.max(barH + 1, getHeight() - gripH()), density);
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        float pad = 6 * density, m = 3 * density;
        dockBtn.set(pad, m, pad + 78 * density, barH - m);
        hideBtn.set(w - pad - 78 * density, m, w - pad, barH - m);
        layoutBtn.set(hideBtn.left - pad - 86 * density, m, hideBtn.left - pad, barH - m);
        if (fingers.size() > 0) {
            releaseAll(); // the keys move away under the fingers
        }
        rebuild();
    }

    private static final String BAR_LABEL = "═══  拖动这里移动键盘  ═══";

    private void drawPanel(Canvas canvas, float l, float t, float r, float b) {
        float big = 12 * density, half = density / 2;
        tmp.set(l + half, t + half, r - half, b - half);
        fill.setColor(Color.argb(77, 0, 0, 0));
        canvas.drawRoundRect(tmp, big, big, fill);
        int keyStroke = stroke.getColor();
        stroke.setColor(Color.argb(60, 255, 255, 255));
        canvas.drawRoundRect(tmp, big, big, stroke);
        stroke.setColor(keyStroke);
    }

    private void drawBarButton(Canvas canvas, RectF b, String label, float baseline) {
        float r = 7 * density;
        fill.setColor(Color.argb(71, 0, 0, 0));
        canvas.drawRoundRect(b, r, r, fill);
        canvas.drawRoundRect(b, r, r, stroke);
        canvas.drawText(label, b.centerX(), baseline, barText);
    }

    private boolean shiftOn() {
        return latched.contains(0xA0);
    }

    private String labelOf(MLKbLayout.Key k) {
        if (k.letter() && (layout == MLKbLayout.FULL || shiftOn())) {
            return k.label.toUpperCase(Locale.ROOT);
        }
        return k.label;
    }

    private boolean pressed(int index) {
        return fingers.indexOfValue(index) >= 0;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        if (board.split) {
            // The middle stays empty: only the bar goes across
            drawPanel(canvas, 0, 0, w, barH);
            drawPanel(canvas, 0, barH, board.gapLeft, h);
            drawPanel(canvas, board.gapRight, barH, w, h);
        }
        else {
            // Whole keyboard: black 30 %, rounded, faint white border
            drawPanel(canvas, 0, 0, w, h);
        }

        // Drag bar: ⤓ 贴底 · ═══ 拖动这里移动键盘 ═══ · 布局：手机 · ▾ 收起
        Paint.FontMetrics bfm = barText.getFontMetrics();
        float by = barH / 2f - (bfm.ascent + bfm.descent) / 2f;
        drawBarButton(canvas, dockBtn, "⤓ 贴底", by);
        drawBarButton(canvas, layoutBtn, "布局：" + MLKbLayout.NAMES[layout], by);
        drawBarButton(canvas, hideBtn, "▾ 收起", by);
        float room = layoutBtn.left - dockBtn.right - 8 * density;
        String grip = barText.measureText(BAR_LABEL) <= room ? BAR_LABEL : "═══";
        if (barText.measureText(grip) <= room) {
            canvas.drawText(grip, (layoutBtn.left + dockBtn.right) / 2f, by, barText);
        }

        float r = 7 * density;
        for (int i = 0; i < board.keys.size(); i++) {
            MLKbLayout.Key k = board.keys.get(i);
            boolean lit = pressed(i) || latched.contains(k.code);
            tmp.set(k.left, k.top, k.right, k.bottom);
            fill.setColor(lit ? Color.argb(166, 51, 158, 255) : Color.argb(71, 0, 0, 0));
            canvas.drawRoundRect(tmp, r, r, fill);
            canvas.drawRoundRect(tmp, r, r, stroke);
            String label = labelOf(k);
            float size = layout == MLKbLayout.FULL
                    ? Math.min(20 * density, board.rowHeight * 0.42f)
                    : Math.min((k.character() ? 24 : 17) * density, board.rowHeight * (k.character() ? 0.58f : 0.45f));
            text.setTextSize(size);
            float tw = text.measureText(label), max = k.right - k.left - 4 * density;
            if (tw > max && max > 0) {
                text.setTextSize(size * max / tw);
            }
            Paint.FontMetrics fm = text.getFontMetrics();
            canvas.drawText(label, k.centerX(), k.centerY() - (fm.ascent + fm.descent) / 2f, text);
        }

        if (floating) {
            drawGrip(canvas, true);
            drawGrip(canvas, false);
        }
    }

    /** Two slanted lines in the corner, the usual "drag to resize" mark */
    private void drawGrip(Canvas canvas, boolean leftCorner) {
        int color = stroke.getColor();
        float width = stroke.getStrokeWidth();
        stroke.setColor(Color.argb(230, 255, 255, 255));
        stroke.setStrokeWidth(2 * density);
        float y = getHeight() - 5 * density;
        for (float s : new float[] {7, 13}) {
            float edge = 6 * density, len = s * density;
            if (leftCorner) {
                canvas.drawLine(edge, y - len, edge + len, y, stroke);
            }
            else {
                canvas.drawLine(getWidth() - edge, y - len, getWidth() - edge - len, y, stroke);
            }
        }
        stroke.setColor(color);
        stroke.setStrokeWidth(width);
    }

    // ---- The enlarged key above the finger ----

    /** Drawn in the parent's overlay: may stick out of the keyboard and can never take a touch */
    private static final class Bubble extends Drawable {
        private final String label;
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float radius;
        private final RectF box = new RectF();

        Bubble(String label, float density) {
            this.label = label;
            radius = 10 * density;
            fill.setColor(Color.argb(235, 30, 34, 46));
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(1.5f * density);
            line.setColor(MLUi.ACCENT);
            text.setColor(Color.WHITE);
            text.setTextAlign(Paint.Align.CENTER);
            text.setFakeBoldText(true);
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            box.set(b);
            box.inset(line.getStrokeWidth(), line.getStrokeWidth());
            canvas.drawRoundRect(box, radius, radius, fill);
            canvas.drawRoundRect(box, radius, radius, line);
            text.setTextSize(b.height() * 0.6f);
            Paint.FontMetrics fm = text.getFontMetrics();
            canvas.drawText(label, b.exactCenterX(), b.exactCenterY() - (fm.ascent + fm.descent) / 2f, text);
        }

        @Override
        public void setAlpha(int alpha) {}

        @Override
        public void setColorFilter(ColorFilter f) {}

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    private void showBubble(int id, MLKbLayout.Key k) {
        if (layout == MLKbLayout.FULL || !k.character() || !(getParent() instanceof ViewGroup)) {
            return;
        }
        hideBubble(id);
        ViewGroup parent = (ViewGroup) getParent();
        Bubble b = new Bubble(labelOf(k), density);
        int bw = (int) Math.max(52 * density, Math.min(76 * density, (k.right - k.left) * 1.3f));
        int bh = (int) (60 * density);
        int x = (int) (getX() + k.centerX() - bw / 2f);
        int y = (int) (getY() + k.top - bh - 8 * density);
        x = Math.max(0, Math.min(parent.getWidth() - bw, x));
        y = Math.max(0, y);
        b.setBounds(x, y, x + bw, y + bh);
        bubbles.put(id, b);
        parent.getOverlay().add(b);
    }

    private void hideBubble(int id) {
        Bubble b = bubbles.get(id);
        if (b != null) {
            bubbles.remove(id);
            if (getParent() instanceof ViewGroup) {
                ((ViewGroup) getParent()).getOverlay().remove(b);
            }
        }
    }

    // ---- Keys ----

    // Shift / Ctrl / Alt / Win: latched = lit on the phone only; sent = really down on the PC.
    // They go down on the PC just before the next real key, and up when no finger is on a key.
    private final java.util.List<Integer> latchOrder = new java.util.ArrayList<>();
    private final java.util.List<Integer> sentMods = new java.util.ArrayList<>();

    private byte sentModifiers() {
        byte m = 0;
        for (int vk : sentMods) {
            m |= MLKeys.modifierFor(vk);
        }
        return m;
    }

    private void sendLatchedModifiers() {
        for (int vk : latchOrder) {
            if (!sentMods.contains(vk)) {
                sentMods.add(vk);
                input.key(vk, true, sentModifiers());
            }
        }
    }

    /** Lets go of the modifiers that were sent (reverse order) and clears every latch */
    private void unlatchAll() {
        for (int i = sentMods.size() - 1; i >= 0; i--) {
            int vk = sentMods.remove(i);
            input.key(vk, false, sentModifiers());
        }
        latchOrder.clear();
        latched.clear();
        invalidate();
    }

    /** Lets go of everything held on the PC */
    public void releaseAll() {
        for (int i = 0; i < fingers.size(); i++) {
            MLKbLayout.Key k = board.keys.get(fingers.valueAt(i));
            if (!k.shifted) {
                input.key(k.code, false, (byte) 0);
            }
        }
        fingers.clear();
        while (bubbles.size() > 0) {
            hideBubble(bubbles.keyAt(0));
        }
        unlatchAll();
        invalidate();
    }

    /** False = not ours (the empty middle of 分离): the touch goes on to the game */
    private boolean fingerDown(int id, float x, float y) {
        if (y < barH) {
            grab(id, dockBtn.contains(x, y) ? BAR_DOCK : hideBtn.contains(x, y) ? BAR_HIDE
                    : layoutBtn.contains(x, y) ? BAR_LAYOUT : BAR_DRAG, x, y);
            return true;
        }
        if (floating && y > getHeight() - gripH()) {
            float gw = GRIP_WIDTH_DP * density;
            if (x < gw || x > getWidth() - gw) {
                if (barPointer < 0) {
                    releaseAll();
                    grab(id, x < gw ? GRIP_LEFT : GRIP_RIGHT, x, y);
                }
                return true;
            }
        }
        int index = board.nearest(x, y);
        if (index < 0) {
            return false;
        }
        MLKbLayout.Key k = board.keys.get(index);
        int vk = k.code;
        if (vk == MLKbLayout.CODE_HIDE) {
            releaseAll();
            onClose.run();
            return true;
        }
        if (vk == MLKbLayout.CODE_PAGE) {
            // 符号 / 字母; a latched Ctrl and the like stays for the key on the other page
            if (fingers.size() > 0) {
                releaseAll();
            }
            symbols = !symbols;
            rebuild();
            return true;
        }
        if (MLKeys.isModifier(vk)) {
            // Latch on the phone only, or off again with a second tap (nothing is sent either way).
            // One already down on the PC (a key is held with it) stays until the fingers lift.
            if (sentMods.contains(vk)) {
                return true;
            }
            if (latched.remove(vk)) {
                latchOrder.remove(Integer.valueOf(vk));
            }
            else {
                latched.add(vk);
                latchOrder.add(vk);
            }
            invalidate();
            return true;
        }
        showBubble(id, k);
        fingers.put(id, index);
        invalidate();
        sendLatchedModifiers();
        if (k.shifted) {
            // ! @ # ...: Shift + digit in one go, so a key typed right after is not shifted too
            byte mods = sentModifiers();
            boolean addShift = !sentMods.contains(0xA0);
            byte withShift = (byte) (mods | KeyboardPacket.MODIFIER_SHIFT);
            if (addShift) {
                input.key(0xA0, true, withShift);
            }
            input.key(vk, true, withShift);
            input.key(vk, false, withShift);
            if (addShift) {
                input.key(0xA0, false, mods);
            }
        }
        else {
            input.key(vk, true, sentModifiers());
        }
        return true;
    }

    private void grab(int id, int target, float x, float y) {
        if (barPointer < 0) {
            barPointer = id;
            barTarget = target;
            grabX = target == GRIP_RIGHT ? x - getWidth() : x;
            grabY = target >= GRIP_LEFT ? y - getHeight() : y;
        }
    }

    private void nextLayout() {
        releaseAll();
        layout = (layout + 1) % MLKbLayout.NAMES.length;
        symbols = false;
        MLSettings.setKbLayout(getContext(), layout);
        rebuild();
    }

    private void fingerUp(int id, boolean cancel) {
        if (id == barPointer) {
            barPointer = -1;
            if (barTarget >= GRIP_LEFT) {
                if (barListener != null) {
                    barListener.onResizeEnd();
                }
                return;
            }
            if (cancel) {
                return;
            }
            if (barTarget == BAR_DOCK && barListener != null) {
                barListener.onDock();
            }
            else if (barTarget == BAR_HIDE) {
                releaseAll();
                onClose.run();
            }
            else if (barTarget == BAR_LAYOUT) {
                nextLayout();
            }
            else if (barTarget == BAR_DRAG && barListener != null) {
                barListener.onMoveEnd();
            }
            return;
        }
        int index = fingers.get(id, -1);
        if (index < 0) {
            return;
        }
        fingers.delete(id);
        hideBubble(id);
        invalidate();
        MLKbLayout.Key k = board.keys.get(index);
        if (!k.shifted && !heldElsewhere(k.code)) {
            input.key(k.code, false, sentModifiers());
        }
        // A latched modifier lasts for one key
        if (fingers.size() == 0 && !latched.isEmpty()) {
            unlatchAll();
        }
    }

    /** 分离 has two space keys: the PC's one goes up with the last finger */
    private boolean heldElsewhere(int code) {
        for (int i = 0; i < fingers.size(); i++) {
            MLKbLayout.Key k = board.keys.get(fingers.valueAt(i));
            if (k.code == code && !k.shifted) {
                return true;
            }
        }
        return false;
    }

    @Override
    protected void onDetachedFromWindow() {
        releaseAll();
        super.onDetachedFromWindow();
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (!fingerDown(e.getPointerId(0), e.getX(), e.getY())) {
                    return false;
                }
                requestUnbufferedDispatch(e);
                return true;
            case MotionEvent.ACTION_POINTER_DOWN: {
                int i = e.getActionIndex();
                fingerDown(e.getPointerId(i), e.getX(i), e.getY(i));
                return true;
            }
            case MotionEvent.ACTION_MOVE:
                if (barPointer >= 0 && barListener != null) {
                    int i = e.findPointerIndex(barPointer);
                    if (i >= 0) {
                        // Pointer in the parent's coordinates minus where it was grabbed
                        float px = e.getX(i) + getX() - grabX, py = e.getY(i) + getY() - grabY;
                        if (barTarget == BAR_DRAG) {
                            barListener.onMove(px, py);
                        }
                        else if (barTarget >= GRIP_LEFT) {
                            barListener.onResize(barTarget == GRIP_LEFT, px, py);
                        }
                    }
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP:
                fingerUp(e.getPointerId(e.getActionIndex()), false);
                return true;
            case MotionEvent.ACTION_CANCEL:
                for (int i = 0; i < e.getPointerCount(); i++) {
                    fingerUp(e.getPointerId(i), true);
                }
                return true;
            default:
                return true;
        }
    }
}
