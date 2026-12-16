package com.limelight.mltouch;

import android.os.Handler;
import android.os.Looper;

import com.limelight.nvstream.input.KeyboardPacket;

import java.util.ArrayList;
import java.util.List;

/**
 * ML Touch: key names and codes shared by the pickers, and shortcut sending.
 */
public final class MLKeys {
    private MLKeys() {}

    private static final Handler HANDLER = new Handler(Looper.getMainLooper());

    public static byte modifierFor(int vk) {
        switch (vk) {
            case 0x10: case 0xA0: case 0xA1: return KeyboardPacket.MODIFIER_SHIFT;
            case 0x11: case 0xA2: case 0xA3: return KeyboardPacket.MODIFIER_CTRL;
            case 0x12: case 0xA4: case 0xA5: return KeyboardPacket.MODIFIER_ALT;
            case 0x5B: case 0x5C: return KeyboardPacket.MODIFIER_META;
            default: return 0;
        }
    }

    public static boolean isModifier(int vk) {
        return modifierFor(vk) != 0;
    }

    /** Sends one key, or a mouse button for the negative codes */
    public static void send(MLInput input, int code, boolean down, byte modifiers) {
        if (code > 0) {
            input.key(code, down, modifiers);
        }
        else if (code == MLKeyOverlay.CODE_MOUSE_LEFT) {
            input.mouseButton(MLInput.MOUSE_LEFT, down);
        }
        else if (code == MLKeyOverlay.CODE_MOUSE_RIGHT) {
            input.mouseButton(MLInput.MOUSE_RIGHT, down);
        }
        else if (code == MLKeyOverlay.CODE_MOUSE_MIDDLE) {
            input.mouseButton(MLInput.MOUSE_MIDDLE, down);
        }
    }

    /**
     * Presses the keys in order, holds briefly, lets go in reverse order, so a shortcut
     * such as Alt+F4 arrives on the PC exactly as if it was typed.
     */
    public static void combo(final MLInput input, final int... keys) {
        long t = 0;
        byte mods = 0;
        for (final int vk : keys) {
            mods |= modifierFor(vk);
            final byte m = mods;
            HANDLER.postDelayed(() -> input.key(vk, true, m), t);
            t += 15;
        }
        t += 40;
        for (int i = keys.length - 1; i >= 0; i--) {
            final int vk = keys[i];
            mods &= (byte) ~modifierFor(vk);
            final byte m = mods;
            HANDLER.postDelayed(() -> input.key(vk, false, m), t);
            t += 15;
        }
    }

    public static final class Item {
        public final String name;
        public final int code;

        public Item(String name, int code) {
            this.name = name;
            this.code = code;
        }
    }

    /** Every keyboard key the pickers offer */
    public static List<Item> keyboardList() {
        List<Item> l = new ArrayList<>();
        Object[][] fixed = {
                {"Esc", 0x1B}, {"Tab", 0x09}, {"Enter", 0x0D}, {"空格", 0x20},
                {"⌫", 0x08}, {"Del", 0x2E}, {"Shift", 0xA0}, {"Ctrl", 0xA2},
                {"Alt", 0xA4}, {"Win", 0x5B}, {"↑", 0x26}, {"↓", 0x28},
                {"←", 0x25}, {"→", 0x27}, {"Home", 0x24}, {"End", 0x23},
                {"PgUp", 0x21}, {"PgDn", 0x22}, {"Ins", 0x2D}, {"PrtSc", 0x2C},
                {"Caps", 0x14}, {"`", 0xC0}, {"-", 0xBD}, {"=", 0xBB},
        };
        for (Object[] f : fixed) {
            l.add(new Item((String) f[0], (Integer) f[1]));
        }
        for (char c = 'A'; c <= 'Z'; c++) {
            l.add(new Item(String.valueOf(c), c));
        }
        for (char c = '0'; c <= '9'; c++) {
            l.add(new Item(String.valueOf(c), c));
        }
        for (int f = 1; f <= 12; f++) {
            l.add(new Item("F" + f, 0x6F + f));
        }
        return l;
    }

    public static String nameOf(int code) {
        for (Item i : keyboardList()) {
            if (i.code == code) {
                return i.name;
            }
        }
        return null;
    }
}
