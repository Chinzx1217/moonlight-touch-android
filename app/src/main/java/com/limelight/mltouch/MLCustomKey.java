package com.limelight.mltouch;

import android.content.Context;

import com.limelight.nvstream.input.ControllerPacket;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * ML Touch: one user-made on-screen key (keyboard key, mouse button or gamepad button),
 * plus the catalog of keys that can be added and the saved list.
 */
public class MLCustomKey {
    public static final int TYPE_KEYBOARD = 0; // code = Windows virtual key, or -1/-2/-3 = mouse buttons
    public static final int TYPE_PAD = 1;      // code = ControllerPacket flag, or PAD_LT / PAD_RT

    public static final int PAD_LT = -10;
    public static final int PAD_RT = -11;

    public int type;
    public int code;
    public String label;
    public float nx = 0.5f, ny = 0.5f; // centre, fraction of the screen width / height
    public float nr = 0.06f;           // radius, fraction of the screen height

    public MLCustomKey(int type, int code, String label) {
        this.type = type;
        this.code = code;
        this.label = label;
    }

    // ---- Catalog ----

    public static final class Entry {
        public final int type, code;
        public final String label;

        Entry(int type, int code, String label) {
            this.type = type;
            this.code = code;
            this.label = label;
        }
    }

    public static List<Entry> keyboardCatalog() {
        List<Entry> l = new ArrayList<>();
        l.add(new Entry(TYPE_KEYBOARD, MLKeyOverlay.CODE_MOUSE_LEFT, "鼠标左键"));
        l.add(new Entry(TYPE_KEYBOARD, MLKeyOverlay.CODE_MOUSE_RIGHT, "鼠标右键"));
        l.add(new Entry(TYPE_KEYBOARD, MLKeyOverlay.CODE_MOUSE_MIDDLE, "鼠标中键"));
        l.add(new Entry(TYPE_KEYBOARD, 0x1B, "Esc"));
        l.add(new Entry(TYPE_KEYBOARD, 0x09, "Tab"));
        l.add(new Entry(TYPE_KEYBOARD, 0x20, "空格"));
        l.add(new Entry(TYPE_KEYBOARD, 0x0D, "回车"));
        l.add(new Entry(TYPE_KEYBOARD, 0x08, "退格"));
        l.add(new Entry(TYPE_KEYBOARD, 0xA0, "Shift"));
        l.add(new Entry(TYPE_KEYBOARD, 0xA2, "Ctrl"));
        l.add(new Entry(TYPE_KEYBOARD, 0xA4, "Alt"));
        l.add(new Entry(TYPE_KEYBOARD, 0x5B, "Win"));
        l.add(new Entry(TYPE_KEYBOARD, 0x26, "↑"));
        l.add(new Entry(TYPE_KEYBOARD, 0x28, "↓"));
        l.add(new Entry(TYPE_KEYBOARD, 0x25, "←"));
        l.add(new Entry(TYPE_KEYBOARD, 0x27, "→"));
        for (char c = 'A'; c <= 'Z'; c++) {
            l.add(new Entry(TYPE_KEYBOARD, c, String.valueOf(c)));
        }
        for (char c = '0'; c <= '9'; c++) {
            l.add(new Entry(TYPE_KEYBOARD, c, String.valueOf(c)));
        }
        for (int i = 1; i <= 12; i++) {
            l.add(new Entry(TYPE_KEYBOARD, 0x70 + i - 1, "F" + i));
        }
        l.add(new Entry(TYPE_KEYBOARD, 0x14, "CapsLock"));
        l.add(new Entry(TYPE_KEYBOARD, 0x2D, "Insert"));
        l.add(new Entry(TYPE_KEYBOARD, 0x2E, "Delete"));
        l.add(new Entry(TYPE_KEYBOARD, 0x24, "Home"));
        l.add(new Entry(TYPE_KEYBOARD, 0x23, "End"));
        l.add(new Entry(TYPE_KEYBOARD, 0x21, "PgUp"));
        l.add(new Entry(TYPE_KEYBOARD, 0x22, "PgDn"));
        l.add(new Entry(TYPE_KEYBOARD, 0xC0, "`"));
        l.add(new Entry(TYPE_KEYBOARD, 0xBD, "-"));
        l.add(new Entry(TYPE_KEYBOARD, 0xBB, "="));
        l.add(new Entry(TYPE_KEYBOARD, 0xDB, "["));
        l.add(new Entry(TYPE_KEYBOARD, 0xDD, "]"));
        l.add(new Entry(TYPE_KEYBOARD, 0xDC, "\\"));
        l.add(new Entry(TYPE_KEYBOARD, 0xBA, ";"));
        l.add(new Entry(TYPE_KEYBOARD, 0xDE, "'"));
        l.add(new Entry(TYPE_KEYBOARD, 0xBC, ","));
        l.add(new Entry(TYPE_KEYBOARD, 0xBE, "."));
        l.add(new Entry(TYPE_KEYBOARD, 0xBF, "/"));
        return l;
    }

    public static List<Entry> padCatalog() {
        List<Entry> l = new ArrayList<>();
        l.add(new Entry(TYPE_PAD, ControllerPacket.A_FLAG, "A"));
        l.add(new Entry(TYPE_PAD, ControllerPacket.B_FLAG, "B"));
        l.add(new Entry(TYPE_PAD, ControllerPacket.X_FLAG, "X"));
        l.add(new Entry(TYPE_PAD, ControllerPacket.Y_FLAG, "Y"));
        l.add(new Entry(TYPE_PAD, ControllerPacket.LB_FLAG, "LB"));
        l.add(new Entry(TYPE_PAD, ControllerPacket.RB_FLAG, "RB"));
        l.add(new Entry(TYPE_PAD, PAD_LT, "LT"));
        l.add(new Entry(TYPE_PAD, PAD_RT, "RT"));
        l.add(new Entry(TYPE_PAD, ControllerPacket.PLAY_FLAG, "Start"));
        l.add(new Entry(TYPE_PAD, ControllerPacket.BACK_FLAG, "Back"));
        l.add(new Entry(TYPE_PAD, ControllerPacket.UP_FLAG, "十字↑"));
        l.add(new Entry(TYPE_PAD, ControllerPacket.DOWN_FLAG, "十字↓"));
        l.add(new Entry(TYPE_PAD, ControllerPacket.LEFT_FLAG, "十字←"));
        l.add(new Entry(TYPE_PAD, ControllerPacket.RIGHT_FLAG, "十字→"));
        l.add(new Entry(TYPE_PAD, ControllerPacket.LS_CLK_FLAG, "左摇杆按下"));
        l.add(new Entry(TYPE_PAD, ControllerPacket.RS_CLK_FLAG, "右摇杆按下"));
        l.add(new Entry(TYPE_PAD, ControllerPacket.SPECIAL_BUTTON_FLAG, "Guide"));
        return l;
    }

    /** Short text drawn on the key */
    public String shortLabel() {
        if (label.startsWith("鼠标")) {
            return label.substring(2, 3); // 左 / 右 / 中
        }
        if (label.startsWith("十字")) {
            return label.substring(2);
        }
        if (label.equals("左摇杆按下")) return "LS";
        if (label.equals("右摇杆按下")) return "RS";
        return label;
    }

    // ---- Storage ----

    public static List<MLCustomKey> load(Context c) {
        List<MLCustomKey> keys = new ArrayList<>();
        String json = MLSettings.prefs(c).getString(MLSettings.KEY_CUSTOM_KEYS, null);
        if (json == null) {
            return keys;
        }
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                MLCustomKey k = new MLCustomKey(o.getInt("t"), o.getInt("c"), o.getString("l"));
                k.nx = (float) o.optDouble("x", 0.5);
                k.ny = (float) o.optDouble("y", 0.5);
                k.nr = (float) o.optDouble("r", 0.06);
                keys.add(k);
            }
        } catch (JSONException ignored) {
        }
        return keys;
    }

    public static void save(Context c, List<MLCustomKey> keys) {
        JSONArray arr = new JSONArray();
        try {
            for (MLCustomKey k : keys) {
                JSONObject o = new JSONObject();
                o.put("t", k.type);
                o.put("c", k.code);
                o.put("l", k.label);
                o.put("x", (double) k.nx);
                o.put("y", (double) k.ny);
                o.put("r", (double) k.nr);
                arr.put(o);
            }
        } catch (JSONException ignored) {
        }
        MLSettings.prefs(c).edit().putString(MLSettings.KEY_CUSTOM_KEYS, arr.toString()).apply();
    }
}
