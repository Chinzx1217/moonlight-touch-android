package com.limelight.mltouch;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.Handler;
import android.os.Looper;
import android.util.SparseArray;
import android.view.MotionEvent;
import android.view.View;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * ML Touch: the on-screen key layer (port of the iOS MLKeyOverlay).
 * A left stick that presses WASD, buttons that press keyboard keys or mouse buttons,
 * and the rest of the screen moves the mouse (drag = look around, quick tap = left click).
 * Trackpad style: still 0.5 s then lift = right click, still 0.5 s then move = left drag.
 * Direct style: the left button goes down where the finger lands, a long press swaps it
 * for a held right button. Five fingers at once open the keyboard.
 */
@SuppressLint("ViewConstructor")
public class MLKeyOverlay extends View {
    public static final int LAYOUT_ACTION = 0;
    public static final int LAYOUT_SHOOTER = 1;

    static final int CODE_MOUSE_LEFT = -1;
    static final int CODE_MOUSE_RIGHT = -2;
    static final int CODE_MOUSE_MIDDLE = -3;

    private static final float TAP_MAX_DISTANCE_DP = 10f;
    private static final long TAP_MAX_TIME = 300;
    private static final long DRAG_HOLD_TIME = 500;

    static class Btn {
        String id, title;
        int code;
        float nx, ny, nr;
        boolean held;
    }

    static class Cam {
        float sx, sy, lx, ly;
        long began;
        boolean moved, direct, dragging, armed, rightHeld, alive = true;
        // Direct click: the left button goes down ~70 ms after the finger (or at once when it moves)
        boolean pressed, paired;
        Runnable press;
    }

    private static final long DIRECT_PRESS_DELAY = 70;
    private static final long TWO_FINGER_TAP_TIME = 500;
    // Two fingers in direct-click mode: no left button; lifted together quickly = right click
    private long pairStart;
    private boolean pairMoved;

    private static final Object STICK = new Object();
    private static final Object STICK_DRAG = new Object();

    private final List<Btn> buttons = new ArrayList<>();
    private final SparseArray<Object> owners = new SparseArray<>();
    private final Set<Integer> stickKeys = new HashSet<>();
    private final String storeKey;
    private final MLInput input;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;

    private float stickNX, stickNY, stickNR;
    private float knobX = Float.NaN, knobY = Float.NaN;
    private boolean sprintOnFullTilt;
    private boolean editing;
    private boolean direct;
    private float carryX, carryY;
    private float sensitivity;
    private float scale;
    private boolean keyboardGesture;

    public static String storeKey(int layout) {
        return "mlKeyLayout." + layout;
    }

    public MLKeyOverlay(Context context, int layout, MLInput input) {
        super(context);
        this.input = input;
        this.storeKey = storeKey(layout);
        density = context.getResources().getDisplayMetrics().density;
        sensitivity = MLSettings.sensitivity(context);
        scale = MLSettings.keyScale(context);
        direct = MLSettings.directTap(context);
        setAlpha(MLSettings.keyAlpha(context));

        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(1.5f * density);
        text.setColor(Color.WHITE);
        text.setTextAlign(Paint.Align.CENTER);
        text.setFakeBoldText(true);

        buildLayout(layout);
        loadSavedPositions();
    }

    // ---- Layout ----

    private void addButton(String id, String title, int code, float x, float y, float r) {
        Btn b = new Btn();
        b.id = id;
        b.title = title;
        b.code = code;
        b.nx = x;
        b.ny = y;
        b.nr = r;
        buttons.add(b);
    }

    private void buildLayout(int layout) {
        stickNX = 0.15f;
        stickNY = 0.72f;
        stickNR = 0.13f;

        // Shared by every layout
        addButton("esc", "Esc", 0x1B, 0.04f, 0.06f, 0.04f);
        addButton("tab", "Tab", 0x09, 0.11f, 0.06f, 0.04f);
        addButton("alt", "Alt", 0xA4, 0.18f, 0.06f, 0.04f);

        if (layout == LAYOUT_SHOOTER) {
            sprintOnFullTilt = true;
            addButton("fire", "开火", CODE_MOUSE_LEFT, 0.87f, 0.72f, 0.09f);
            addButton("aim", "瞄准", CODE_MOUSE_RIGHT, 0.75f, 0.86f, 0.065f);
            addButton("jump", "跳", 0x20, 0.95f, 0.52f, 0.06f);
            addButton("crouch", "蹲", 0xA2, 0.64f, 0.90f, 0.055f);
            addButton("reload", "R", 0x52, 0.76f, 0.66f, 0.055f);
            addButton("use", "E", 0x45, 0.65f, 0.52f, 0.05f);
            addButton("f", "F", 0x46, 0.65f, 0.40f, 0.05f);
            addButton("q", "Q", 0x51, 0.85f, 0.50f, 0.05f);
            addButton("g", "G", 0x47, 0.86f, 0.90f, 0.05f);
            addButton("n1", "1", 0x31, 0.95f, 0.14f, 0.04f);
            addButton("n2", "2", 0x32, 0.95f, 0.24f, 0.04f);
            addButton("n3", "3", 0x33, 0.95f, 0.34f, 0.04f);
            addButton("map", "M", 0x4D, 0.25f, 0.06f, 0.04f);
        }
        else {
            sprintOnFullTilt = false;
            addButton("attack", "普攻", CODE_MOUSE_LEFT, 0.87f, 0.74f, 0.09f);
            addButton("skill", "E", 0x45, 0.75f, 0.68f, 0.06f);
            addButton("burst", "Q", 0x51, 0.84f, 0.54f, 0.06f);
            addButton("jump", "跳", 0x20, 0.95f, 0.56f, 0.06f);
            addButton("dash", "冲刺", CODE_MOUSE_RIGHT, 0.75f, 0.88f, 0.065f);
            addButton("pick", "F", 0x46, 0.64f, 0.50f, 0.05f);
            addButton("aim", "R", 0x52, 0.64f, 0.80f, 0.05f);
            addButton("n1", "1", 0x31, 0.95f, 0.12f, 0.04f);
            addButton("n2", "2", 0x32, 0.95f, 0.22f, 0.04f);
            addButton("n3", "3", 0x33, 0.95f, 0.32f, 0.04f);
            addButton("n4", "4", 0x34, 0.95f, 0.42f, 0.04f);
            addButton("map", "M", 0x4D, 0.25f, 0.06f, 0.04f);
            addButton("bag", "B", 0x42, 0.32f, 0.06f, 0.04f);
        }
    }

    private void loadSavedPositions() {
        String json = MLSettings.prefs(getContext()).getString(storeKey, null);
        if (json == null) {
            return;
        }
        try {
            JSONObject saved = new JSONObject(json);
            for (Btn b : buttons) {
                JSONArray pos = saved.optJSONArray(b.id);
                if (pos != null && pos.length() == 2) {
                    b.nx = (float) pos.getDouble(0);
                    b.ny = (float) pos.getDouble(1);
                }
            }
            JSONArray stick = saved.optJSONArray("@stick");
            if (stick != null && stick.length() == 2) {
                stickNX = (float) stick.getDouble(0);
                stickNY = (float) stick.getDouble(1);
            }
        } catch (JSONException ignored) {
        }
    }

    public void savePositions() {
        try {
            JSONObject saved = new JSONObject();
            for (Btn b : buttons) {
                saved.put(b.id, new JSONArray().put((double) b.nx).put((double) b.ny));
            }
            saved.put("@stick", new JSONArray().put((double) stickNX).put((double) stickNY));
            MLSettings.prefs(getContext()).edit().putString(storeKey, saved.toString()).apply();
        } catch (JSONException ignored) {
        }
    }

    public static void resetPositions(Context c, int layout) {
        MLSettings.prefs(c).edit().remove(storeKey(layout)).apply();
    }

    public void setEditing(boolean editing) {
        if (editing) {
            // Nothing may stay pressed on the PC while buttons are being moved
            releaseAll();
        }
        this.editing = editing;
        invalidate();
    }

    // ---- Geometry ----

    private float stickCX() { return stickNX * getWidth(); }
    private float stickCY() { return stickNY * getHeight(); }
    private float stickRadius() { return stickNR * getHeight() * scale; }
    private float btnRadius(Btn b) { return b.nr * getHeight() * scale; }

    @Override
    protected void onDraw(Canvas canvas) {
        int border = editing ? Color.argb(230, 255, 217, 51) : Color.argb(140, 255, 255, 255);

        // Stick
        float sr = stickRadius();
        fill.setColor(Color.argb(64, 0, 0, 0));
        canvas.drawCircle(stickCX(), stickCY(), sr, fill);
        stroke.setColor(editing ? border : Color.argb(128, 255, 255, 255));
        canvas.drawCircle(stickCX(), stickCY(), sr, stroke);
        float kx = Float.isNaN(knobX) ? stickCX() : knobX;
        float ky = Float.isNaN(knobY) ? stickCY() : knobY;
        fill.setColor(Color.argb(115, 255, 255, 255));
        canvas.drawCircle(kx, ky, sr * 0.45f, fill);

        // Buttons
        for (Btn b : buttons) {
            float r = btnRadius(b);
            float cx = b.nx * getWidth();
            float cy = b.ny * getHeight();
            fill.setColor(b.held ? Color.argb(115, 255, 255, 255) : Color.argb(77, 0, 0, 0));
            canvas.drawCircle(cx, cy, r, fill);
            stroke.setColor(border);
            canvas.drawCircle(cx, cy, r, stroke);

            float size = Math.max(10f * density, r * 0.62f);
            text.setTextSize(size);
            float w = text.measureText(b.title);
            if (w > r * 1.8f) {
                text.setTextSize(size * (r * 1.8f) / w);
            }
            Paint.FontMetrics fm = text.getFontMetrics();
            canvas.drawText(b.title, cx, cy - (fm.ascent + fm.descent) / 2f, text);
        }
    }

    // ---- Sending ----

    private void sendCode(int code, boolean down) {
        if (code > 0) {
            input.key(code, down, (byte) 0);
        }
        else if (code == CODE_MOUSE_LEFT) {
            input.mouseButton(MLInput.MOUSE_LEFT, down);
        }
        else if (code == CODE_MOUSE_RIGHT) {
            input.mouseButton(MLInput.MOUSE_RIGHT, down);
        }
        else if (code == CODE_MOUSE_MIDDLE) {
            input.mouseButton(MLInput.MOUSE_MIDDLE, down);
        }
    }

    private void setStickKeys(Set<Integer> wanted) {
        for (Integer key : new ArrayList<>(stickKeys)) {
            if (!wanted.contains(key)) {
                sendCode(key, false);
                stickKeys.remove(key);
            }
        }
        for (Integer key : wanted) {
            if (!stickKeys.contains(key)) {
                sendCode(key, true);
                stickKeys.add(key);
            }
        }
    }

    private void updateStick(float x, float y) {
        float radius = stickRadius();
        float dx = (x - stickCX()) / radius;
        float dy = (y - stickCY()) / radius;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len > 1f) {
            dx /= len;
            dy /= len;
        }
        knobX = stickCX() + dx * radius;
        knobY = stickCY() + dy * radius;
        invalidate();

        Set<Integer> wanted = new HashSet<>();
        if (len >= 0.30f) {
            // Eight directions: a key joins in once the push leans far enough its way
            float ux = dx / Math.min(len, 1f);
            float uy = dy / Math.min(len, 1f);
            if (uy < -0.38f) wanted.add(0x57); // W
            if (uy > 0.38f) wanted.add(0x53);  // S
            if (ux < -0.38f) wanted.add(0x41); // A
            if (ux > 0.38f) wanted.add(0x44);  // D
            if (sprintOnFullTilt && len >= 0.95f) wanted.add(0xA0); // Left Shift
        }
        setStickKeys(wanted);
    }

    private void releaseStick() {
        setStickKeys(new HashSet<Integer>());
        knobX = Float.NaN;
        knobY = Float.NaN;
        invalidate();
    }

    /** Lets go of everything held on the PC */
    public void releaseAll() {
        for (Btn b : buttons) {
            if (b.held) {
                b.held = false;
                sendCode(b.code, false);
            }
        }
        for (int i = 0; i < owners.size(); i++) {
            Object owner = owners.valueAt(i);
            if (owner instanceof Cam) {
                Cam cam = (Cam) owner;
                cam.alive = false;
                handler.removeCallbacks(cam.press);
                if (cam.rightHeld) {
                    cam.rightHeld = false;
                    input.mouseButton(MLInput.MOUSE_RIGHT, false);
                }
                else if (cam.pressed || cam.dragging) {
                    cam.pressed = false;
                    cam.dragging = false;
                    input.mouseButton(MLInput.MOUSE_LEFT, false);
                }
            }
        }
        owners.clear();
        pairStart = 0;
        releaseStick();
    }

    // ---- Touches ----

    private Btn buttonAt(float x, float y) {
        for (int i = buttons.size() - 1; i >= 0; i--) {
            Btn b = buttons.get(i);
            float r = btnRadius(b) * 1.15f;
            float dx = x - b.nx * getWidth();
            float dy = y - b.ny * getHeight();
            if (dx * dx + dy * dy <= r * r) {
                return b;
            }
        }
        return null;
    }

    private boolean pointOnStick(float x, float y) {
        float r = stickRadius() * 1.6f;
        float dx = x - stickCX();
        float dy = y - stickCY();
        return dx * dx + dy * dy <= r * r;
    }

    private boolean stickOwned() {
        for (int i = 0; i < owners.size(); i++) {
            if (owners.valueAt(i) == STICK) {
                return true;
            }
        }
        return false;
    }

    private void fingerBegan(int id, float x, float y, long time) {
        Btn button = buttonAt(x, y);

        if (editing) {
            if (button != null) {
                owners.put(id, button);
            }
            else if (pointOnStick(x, y)) {
                owners.put(id, STICK_DRAG);
            }
            return;
        }

        if (button != null) {
            if (!button.held) {
                button.held = true;
                sendCode(button.code, true);
                owners.put(id, button);
                invalidate();
            }
            return;
        }

        if (pointOnStick(x, y) && !stickOwned()) {
            owners.put(id, STICK);
            updateStick(x, y);
            return;
        }

        // Anywhere else moves the mouse
        final Cam cam = new Cam();
        cam.sx = cam.lx = x;
        cam.sy = cam.ly = y;
        cam.began = time;
        cam.direct = direct;
        if (cam.direct) {
            // A second finger: let go of the first one's left button; both lifted soon = right click
            Cam other = null;
            for (int i = 0; i < owners.size(); i++) {
                Object o = owners.valueAt(i);
                if (o instanceof Cam && ((Cam) o).direct && ((Cam) o).alive) {
                    other = (Cam) o;
                }
            }
            owners.put(id, cam);
            if (other != null) {
                if (pairStart == 0) {
                    pairStart = time;
                    pairMoved = false;
                }
                for (Cam c : new Cam[] {other, cam}) {
                    c.paired = true;
                    handler.removeCallbacks(c.press);
                    if (c.pressed) {
                        c.pressed = false;
                        input.mouseButton(MLInput.MOUSE_LEFT, false);
                    }
                }
                return;
            }
            // Never a right click on a long press: hold + drag selects text
            cam.press = () -> pressDirect(cam);
            handler.postDelayed(cam.press, DIRECT_PRESS_DELAY);
            return;
        }
        owners.put(id, cam);
        // Long press, the way Windows treats a finger: keep still, then
        // lift = right click; keep still, then move = drag with the left button.
        handler.postDelayed(() -> startDrag(cam), DRAG_HOLD_TIME);
    }

    private void pressDirect(Cam cam) {
        if (!cam.alive || cam.pressed || cam.paired) {
            return;
        }
        cam.pressed = true;
        input.mousePosition(cam.sx, cam.sy);
        input.mouseButton(MLInput.MOUSE_LEFT, true);
    }

    private void startDrag(Cam cam) {
        if (!cam.alive || cam.moved || cam.dragging || cam.armed || cam.rightHeld) {
            return;
        }
        if (cam.direct) {
            // The left button was already down: a long press swaps it for the right button
            cam.rightHeld = true;
            input.mouseButton(MLInput.MOUSE_LEFT, false);
            input.mouseButton(MLInput.MOUSE_RIGHT, true);
        }
        else {
            cam.armed = true;
        }
    }

    private void fingerMoved(int id, float x, float y) {
        Object owner = owners.get(id);
        if (owner == null) {
            return;
        }
        if (owner instanceof Btn) {
            if (editing) {
                Btn b = (Btn) owner;
                b.nx = Math.min(Math.max(x / getWidth(), 0.02f), 0.98f);
                b.ny = Math.min(Math.max(y / getHeight(), 0.02f), 0.98f);
                invalidate();
            }
        }
        else if (owner == STICK_DRAG) {
            stickNX = Math.min(Math.max(x / getWidth(), 0.05f), 0.95f);
            stickNY = Math.min(Math.max(y / getHeight(), 0.05f), 0.95f);
            invalidate();
        }
        else if (owner == STICK) {
            updateStick(x, y);
        }
        else if (owner instanceof Cam) {
            Cam cam = (Cam) owner;
            float fx = x - cam.sx;
            float fy = y - cam.sy;
            float tap = TAP_MAX_DISTANCE_DP * density;
            if (fx * fx + fy * fy > tap * tap) {
                cam.moved = true;
            }
            if (cam.armed && cam.moved && !cam.dragging) {
                cam.dragging = true;
                input.mouseButton(MLInput.MOUSE_LEFT, true);
            }
            if (cam.direct && cam.paired) {
                if (cam.moved) {
                    pairMoved = true;
                }
            }
            else if (cam.direct) {
                if (cam.moved && !cam.pressed) {
                    // Moving before the delay: press at once where the finger started
                    handler.removeCallbacks(cam.press);
                    pressDirect(cam);
                }
                if (cam.pressed) {
                    input.mousePosition(x, y);
                }
            }
            else {
                // Keep the fractions so slow drags are not lost to rounding.
                // Sensitivity is in host pixels per point (iOS points ~ dp).
                carryX += (x - cam.lx) / density * sensitivity;
                carryY += (y - cam.ly) / density * sensitivity;
                int mx = (int) carryX;
                int my = (int) carryY;
                if (mx != 0 || my != 0) {
                    input.mouseMove(mx, my);
                    carryX -= mx;
                    carryY -= my;
                }
            }
            cam.lx = x;
            cam.ly = y;
        }
    }

    private void fingerEnded(int id, long time, boolean cancelled) {
        Object owner = owners.get(id);
        if (owner == null) {
            return;
        }
        owners.remove(id);

        if (owner instanceof Btn) {
            Btn b = (Btn) owner;
            if (b.held) {
                b.held = false;
                sendCode(b.code, false);
                invalidate();
            }
        }
        else if (owner == STICK) {
            releaseStick();
        }
        else if (owner instanceof Cam) {
            Cam cam = (Cam) owner;
            cam.alive = false;
            if (cam.direct) {
                handler.removeCallbacks(cam.press);
                if (cam.paired) {
                    boolean anyLeft = false;
                    for (int i = 0; i < owners.size(); i++) {
                        Object o = owners.valueAt(i);
                        if (o instanceof Cam && ((Cam) o).direct && ((Cam) o).alive) {
                            anyLeft = true;
                        }
                    }
                    if (!anyLeft) {
                        if (!cancelled && !pairMoved && time - pairStart <= TWO_FINGER_TAP_TIME) {
                            click(MLInput.MOUSE_RIGHT); // two-finger tap
                        }
                        pairStart = 0;
                    }
                }
                else if (cam.pressed) {
                    cam.pressed = false;
                    input.mouseButton(MLInput.MOUSE_LEFT, false);
                }
                else if (!cancelled) {
                    // Lifted before the press: a click where the finger was
                    input.mousePosition(cam.sx, cam.sy);
                    click(MLInput.MOUSE_LEFT);
                }
                return;
            }
            if (cam.rightHeld) {
                cam.rightHeld = false;
                input.mouseButton(MLInput.MOUSE_RIGHT, false);
            }
            else if (cam.dragging) {
                cam.dragging = false;
                input.mouseButton(MLInput.MOUSE_LEFT, false);
            }
            else if (cam.armed && !cam.moved && !cancelled) {
                // Long press without moving = right click
                click(MLInput.MOUSE_RIGHT);
            }
            else if (!cam.moved && time - cam.began <= TAP_MAX_TIME && !cancelled) {
                // A quick tap is a left click
                click(MLInput.MOUSE_LEFT);
            }
        }
    }

    private void click(final byte button) {
        input.mouseButton(button, true);
        handler.postDelayed(() -> input.mouseButton(button, false), 60);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        switch (action) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN: {
                if (action == MotionEvent.ACTION_DOWN) {
                    keyboardGesture = false;
                    requestUnbufferedDispatch(event);
                }
                if (!editing && event.getPointerCount() >= 5) {
                    // Five fingers: not game input. Let go of everything and open the keyboard.
                    if (!keyboardGesture) {
                        keyboardGesture = true;
                        releaseAll();
                        input.toggleKeyboard();
                    }
                    return true;
                }
                if (keyboardGesture) {
                    return true;
                }
                int idx = event.getActionIndex();
                fingerBegan(event.getPointerId(idx), event.getX(idx), event.getY(idx), event.getEventTime());
                return true;
            }
            case MotionEvent.ACTION_MOVE:
                for (int i = 0; i < event.getPointerCount(); i++) {
                    fingerMoved(event.getPointerId(i), event.getX(i), event.getY(i));
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP: {
                int idx = event.getActionIndex();
                boolean cancelled = (event.getFlags() & MotionEvent.FLAG_CANCELED) != 0;
                fingerEnded(event.getPointerId(idx), event.getEventTime(), cancelled);
                if (action == MotionEvent.ACTION_UP) {
                    keyboardGesture = false;
                    if (editing) {
                        savePositions();
                    }
                }
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                for (int i = 0; i < event.getPointerCount(); i++) {
                    fingerEnded(event.getPointerId(i), event.getEventTime(), true);
                }
                keyboardGesture = false;
                return true;
            default:
                return true;
        }
    }
}
