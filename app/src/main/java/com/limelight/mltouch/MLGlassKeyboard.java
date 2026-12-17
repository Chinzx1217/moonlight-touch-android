package com.limelight.mltouch;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.SparseIntArray;
import android.view.MotionEvent;
import android.view.View;

import com.limelight.nvstream.input.KeyboardPacket;

import java.util.HashSet;
import java.util.Set;

/**
 * ML Touch: a see-through full keyboard over the bottom of the stream. Keys stay down
 * as long as the finger stays on them (games can use it), several at once.
 * Shift / Ctrl / Alt / Win latch: tap one, the next key gets it (tap again to unlatch).
 */
@SuppressLint("ViewConstructor")
public class MLGlassKeyboard extends View {
    /** 中/英: a lone Shift tap, which switches Chinese / English in Microsoft Pinyin and Google Pinyin on the PC */
    private static final int CODE_IME = -100;
    private static final int IME_TEXT = Color.rgb(0xFF, 0xBF, 0x4D);

    private static final Object[][][] ROWS = {
            {{"Esc", 0x1B, 1f}, {"1", 0x31, 1f}, {"2", 0x32, 1f}, {"3", 0x33, 1f}, {"4", 0x34, 1f}, {"5", 0x35, 1f}, {"6", 0x36, 1f}, {"7", 0x37, 1f}, {"8", 0x38, 1f}, {"9", 0x39, 1f}, {"0", 0x30, 1f}, {"-", 0xBD, 1f}, {"=", 0xBB, 1f}, {"⌫", 0x08, 1.5f}},
            {{"Tab", 0x09, 1.5f}, {"Q", 0x51, 1f}, {"W", 0x57, 1f}, {"E", 0x45, 1f}, {"R", 0x52, 1f}, {"T", 0x54, 1f}, {"Y", 0x59, 1f}, {"U", 0x55, 1f}, {"I", 0x49, 1f}, {"O", 0x4F, 1f}, {"P", 0x50, 1f}, {"[", 0xDB, 1f}, {"]", 0xDD, 1f}, {"\\", 0xDC, 1f}},
            {{"Caps", 0x14, 1.75f}, {"A", 0x41, 1f}, {"S", 0x53, 1f}, {"D", 0x44, 1f}, {"F", 0x46, 1f}, {"G", 0x47, 1f}, {"H", 0x48, 1f}, {"J", 0x4A, 1f}, {"K", 0x4B, 1f}, {"L", 0x4C, 1f}, {";", 0xBA, 1f}, {"'", 0xDE, 1f}, {"Enter", 0x0D, 1.75f}},
            {{"Shift", 0xA0, 2.25f}, {"Z", 0x5A, 1f}, {"X", 0x58, 1f}, {"C", 0x43, 1f}, {"V", 0x56, 1f}, {"B", 0x42, 1f}, {"N", 0x4E, 1f}, {"M", 0x4D, 1f}, {",", 0xBC, 1f}, {".", 0xBE, 1f}, {"/", 0xBF, 1f}, {"↑", 0x26, 1f}, {"Del", 0x2E, 1.25f}},
            {{"Ctrl", 0xA2, 1.5f}, {"Win", 0x5B, 1.25f}, {"Alt", 0xA4, 1.25f}, {"中/英", CODE_IME, 1.5f}, {"空格", 0x20, 5.0f}, {"←", 0x25, 1f}, {"↓", 0x28, 1f}, {"→", 0x27, 1f}, {"收起", 0, 1.25f}},
    };

    /** The drag bar on top: move the keyboard, dock it at the bottom, hide it */
    public interface BarListener {
        /** New top-left of the keyboard in the parent's coordinates, while dragging */
        void onMove(float x, float y);
        void onMoveEnd();
        void onDock();
    }

    private final MLInput input;
    private final Runnable onClose;
    private BarListener barListener;
    private final float barH;
    private final RectF dockBtn = new RectF(), hideBtn = new RectF(), barRect = new RectF();
    private int barPointer = -1;
    private int barTarget; // 0 drag, 1 dock button, 2 hide button
    private float grabX, grabY;
    private final Paint barText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int count;
    private final String[] names;
    private final int[] codes;
    private final RectF[] rects;
    private final boolean[] lit;
    private final SparseIntArray fingers = new SparseIntArray(); // pointer id -> key index
    private final Set<Integer> latched = new HashSet<>();
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;

    public MLGlassKeyboard(Context c, MLInput input, Runnable onClose) {
        super(c);
        this.input = input;
        this.onClose = onClose;
        density = c.getResources().getDisplayMetrics().density;
        barH = 28 * density;
        barText.setColor(Color.argb(220, 255, 255, 255));
        barText.setTextAlign(Paint.Align.CENTER);
        barText.setTextSize(13 * density);
        barText.setFakeBoldText(true);
        int n = 0;
        for (Object[][] row : ROWS) {
            n += row.length;
        }
        count = n;
        names = new String[n];
        codes = new int[n];
        rects = new RectF[n];
        lit = new boolean[n];
        int i = 0;
        for (Object[][] row : ROWS) {
            for (Object[] k : row) {
                names[i] = (String) k[0];
                codes[i] = (Integer) k[1];
                rects[i] = new RectF();
                i++;
            }
        }
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(density);
        stroke.setColor(Color.argb(128, 255, 255, 255));
        text.setColor(Color.WHITE);
        text.setTextAlign(Paint.Align.CENTER);
        // Dark text shadow: readable on bright and dark pictures alike
        text.setShadowLayer(2.5f * density, 0, density, Color.argb(200, 0, 0, 0));
        barText.setShadowLayer(2.5f * density, 0, density, Color.argb(200, 0, 0, 0));
        barText.setColor(Color.WHITE);
    }

    public void setBarListener(BarListener l) {
        barListener = l;
    }

    /** Height of the drag bar, added on top of the keys */
    public static int barHeightPx(Context c) {
        return (int) (28 * c.getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        float pad = 6 * density, gap = 5 * density;
        barRect.set(0, 0, w, barH);
        dockBtn.set(pad, 3 * density, pad + 78 * density, barH - 3 * density);
        hideBtn.set(w - pad - 78 * density, 3 * density, w - pad, barH - 3 * density);
        float top = barH;
        h -= (int) barH;
        float rowH = (h - pad * 2 - gap * (ROWS.length - 1)) / ROWS.length;
        int index = 0;
        for (int r = 0; r < ROWS.length; r++) {
            float units = 0;
            for (Object[] k : ROWS[r]) {
                units += (Float) k[2];
            }
            float unitW = (w - pad * 2 - gap * (ROWS[r].length - 1)) / units;
            float x = pad;
            for (Object[] k : ROWS[r]) {
                float kw = unitW * (Float) k[2];
                rects[index++].set(x, top + pad + r * (rowH + gap), x + kw, top + pad + r * (rowH + gap) + rowH);
                x += kw + gap;
            }
        }
        text.setTextSize(Math.min(20 * density, rowH * 0.42f));
    }

    private final RectF whole = new RectF();
    private static final String BAR_LABEL = "═══  拖动这里移动键盘  ═══";

    @Override
    protected void onDraw(Canvas canvas) {
        float r = 7 * density, big = 12 * density;
        // Whole keyboard: black 30 %, rounded, faint white border
        whole.set(density / 2, density / 2, getWidth() - density / 2, getHeight() - density / 2);
        fill.setColor(Color.argb(77, 0, 0, 0));
        canvas.drawRoundRect(whole, big, big, fill);
        int keyStroke = stroke.getColor();
        stroke.setColor(Color.argb(60, 255, 255, 255));
        canvas.drawRoundRect(whole, big, big, stroke);
        stroke.setColor(keyStroke);

        // Drag bar: ⤓ 贴底 · ═══ 拖动这里移动键盘 ═══ · ▾ 收起
        fill.setColor(Color.argb(71, 0, 0, 0));
        canvas.drawRoundRect(dockBtn, r, r, fill);
        canvas.drawRoundRect(hideBtn, r, r, fill);
        canvas.drawRoundRect(dockBtn, r, r, stroke);
        canvas.drawRoundRect(hideBtn, r, r, stroke);
        Paint.FontMetrics bfm = barText.getFontMetrics();
        float by = barH / 2f - (bfm.ascent + bfm.descent) / 2f;
        canvas.drawText("⤓ 贴底", dockBtn.centerX(), by, barText);
        canvas.drawText("▾ 收起", hideBtn.centerX(), by, barText);
        float room = hideBtn.left - dockBtn.right - 8 * density;
        canvas.drawText(barText.measureText(BAR_LABEL) <= room ? BAR_LABEL : "═══", getWidth() / 2f, by, barText);

        Paint.FontMetrics fm = text.getFontMetrics();
        for (int i = 0; i < count; i++) {
            fill.setColor(lit[i] ? Color.argb(166, 51, 158, 255) : Color.argb(71, 0, 0, 0));
            canvas.drawRoundRect(rects[i], r, r, fill);
            canvas.drawRoundRect(rects[i], r, r, stroke);
            text.setColor(codes[i] == CODE_IME ? IME_TEXT : Color.WHITE);
            canvas.drawText(names[i], rects[i].centerX(), rects[i].centerY() - (fm.ascent + fm.descent) / 2f, text);
        }
        text.setColor(Color.WHITE);
    }

    private int keyAt(float x, float y) {
        float slack = 2 * density;
        for (int i = 0; i < count; i++) {
            RectF k = rects[i];
            if (x >= k.left - slack && x <= k.right + slack && y >= k.top - slack && y <= k.bottom + slack) {
                return i;
            }
        }
        return -1;
    }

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

    private void setLit(int vk, boolean on) {
        for (int i = 0; i < count; i++) {
            if (codes[i] == vk) {
                lit[i] = on;
            }
        }
        invalidate();
    }

    /** Lets go of the modifiers that were sent (reverse order) and clears every latch */
    private void unlatchAll() {
        for (int i = sentMods.size() - 1; i >= 0; i--) {
            int vk = sentMods.remove(i);
            input.key(vk, false, sentModifiers());
        }
        for (int vk : latchOrder) {
            setLit(vk, false);
        }
        latchOrder.clear();
        latched.clear();
    }

    /** Lets go of everything held on the PC */
    public void releaseAll() {
        for (int i = 0; i < fingers.size(); i++) {
            int k = fingers.valueAt(i);
            if (codes[k] > 0) {
                input.key(codes[k], false, (byte) 0); // 中/英 sends nothing until the finger lifts
            }
            lit[k] = false;
        }
        fingers.clear();
        unlatchAll();
        invalidate();
    }

    private void fingerDown(int id, float x, float y) {
        if (y < barH) {
            if (barPointer < 0) {
                barPointer = id;
                barTarget = dockBtn.contains(x, y) ? 1 : hideBtn.contains(x, y) ? 2 : 0;
                grabX = x;
                grabY = y;
            }
            return;
        }
        int k = keyAt(x, y);
        if (k < 0) {
            return;
        }
        int vk = codes[k];
        if (vk == CODE_IME) {
            // Decided when the finger lifts (tap or long press); lit while held
            fingers.put(id, k);
            imeDownAt = android.os.SystemClock.uptimeMillis();
            lit[k] = true;
            invalidate();
            return;
        }
        if (vk == 0) {
            releaseAll();
            onClose.run();
            return;
        }
        if (MLKeys.isModifier(vk)) {
            // Latch on the phone only, or off again with a second tap (nothing is sent either way).
            // One already down on the PC (a key is held with it) stays until the fingers lift.
            if (sentMods.contains(vk)) {
                return;
            }
            if (latched.remove(vk)) {
                latchOrder.remove(Integer.valueOf(vk));
                setLit(vk, false);
            }
            else {
                latched.add(vk);
                latchOrder.add(vk);
                setLit(vk, true);
            }
            return;
        }
        fingers.put(id, k);
        lit[k] = true;
        invalidate();
        sendLatchedModifiers();
        input.key(vk, true, sentModifiers());
    }

    private long imeDownAt;
    // Main-looper handler, not the view: key-ups must happen even if the keyboard closes
    private final android.os.Handler keyHandler = new android.os.Handler(android.os.Looper.getMainLooper());

    /**
     * 中/英. Tap = a lone Shift tap: switches Chinese / English inside Microsoft Pinyin or Google Pinyin.
     * Long press = Win+Space: switches the PC's input language (e.g. English keyboard -> 微软拼音),
     * since Shift only works once the pinyin IME is the active language.
     */
    private void imeKey(boolean longPress) {
        final byte win = KeyboardPacket.MODIFIER_META;
        if (longPress) {
            input.key(0x5B, true, win);
            input.key(0x20, true, win);
            keyHandler.postDelayed(() -> {
                input.key(0x20, false, win);
                input.key(0x5B, false, (byte) 0);
            }, 40);
        }
        else {
            input.key(0xA0, true, KeyboardPacket.MODIFIER_SHIFT);
            keyHandler.postDelayed(() -> input.key(0xA0, false, (byte) 0), 40);
        }
    }

    private void fingerUp(int id, boolean cancel) {
        if (id == barPointer) {
            barPointer = -1;
            if (cancel) {
                return;
            }
            if (barTarget == 1 && barListener != null) {
                barListener.onDock();
            }
            else if (barTarget == 2) {
                releaseAll();
                onClose.run();
            }
            else if (barTarget == 0 && barListener != null) {
                barListener.onMoveEnd();
            }
            return;
        }
        int k = fingers.get(id, -1);
        if (k < 0) {
            return;
        }
        fingers.delete(id);
        lit[k] = false;
        invalidate();
        if (codes[k] == CODE_IME) {
            if (!cancel) {
                imeKey(android.os.SystemClock.uptimeMillis() - imeDownAt >= 500);
            }
            if (fingers.size() == 0 && !sentMods.isEmpty()) {
                unlatchAll();
            }
            return;
        }
        input.key(codes[k], false, sentModifiers());
        // A latched modifier lasts for one key
        if (fingers.size() == 0 && !latched.isEmpty()) {
            unlatchAll();
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                requestUnbufferedDispatch(e);
                // fall through
            case MotionEvent.ACTION_POINTER_DOWN: {
                int i = e.getActionIndex();
                fingerDown(e.getPointerId(i), e.getX(i), e.getY(i));
                return true;
            }
            case MotionEvent.ACTION_MOVE:
                if (barPointer >= 0 && barTarget == 0 && barListener != null) {
                    int i = e.findPointerIndex(barPointer);
                    if (i >= 0) {
                        // Pointer in the parent's coordinates minus where the bar was grabbed
                        barListener.onMove(e.getX(i) + getX() - grabX, e.getY(i) + getY() - grabY);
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
