package com.limelight.mltouch;

import java.util.ArrayList;
import java.util.List;

/**
 * ML Touch: where every key of the see-through keyboard sits. Three layouts:
 * 完整 (a PC keyboard), 手机 (big keys like a phone, 符号 page) and 分离 (the phone keys in
 * two halves for the thumbs). Plain numbers only, nothing from Android.
 */
final class MLKbLayout {
    static final int FULL = 0;
    static final int PHONE = 1;
    static final int SPLIT = 2;
    static final String[] NAMES = {"完整", "手机", "分离"};

    /** 收起 (完整 layout) */
    static final int CODE_HIDE = 0;
    /** 符号 / 字母 */
    static final int CODE_PAGE = -1;

    static final class Key {
        final String label;
        final int code;
        /** Typed as Shift + this key (! @ # ...) */
        final boolean shifted;
        final float units;
        float left, top, right, bottom;

        Key(String label, int code, float units, boolean shifted) {
            this.label = label;
            this.code = code;
            this.units = units;
            this.shifted = shifted;
        }

        boolean letter() {
            return code >= 'A' && code <= 'Z';
        }

        /** A key that types one visible character */
        boolean character() {
            return code > 0 && label.length() == 1 && !MLKbLayout.isSpecial(code);
        }

        float centerX() {
            return (left + right) / 2;
        }

        float centerY() {
            return (top + bottom) / 2;
        }
    }

    private static boolean isSpecial(int code) {
        return code == 0x08 || code == 0xA0 || (code >= 0x25 && code <= 0x28);
    }

    final List<Key> keys = new ArrayList<>();
    final boolean split;
    /** 分离: the empty middle, from .. to (nothing drawn, touches go on to the game) */
    float gapLeft, gapRight;
    float rowHeight;

    private static Key k(String label, int code, float units) {
        return new Key(label, code, units, false);
    }

    /** One key per character of s, 1 unit each */
    private static List<Key> chars(String s) {
        List<Key> out = new ArrayList<>();
        for (char c : s.toCharArray()) {
            out.add(charKey(c));
        }
        return out;
    }

    private static Key charKey(char c) {
        if (c >= 'a' && c <= 'z') {
            return k(String.valueOf(c), c - 'a' + 'A', 1);
        }
        if (c >= '0' && c <= '9') {
            return k(String.valueOf(c), c, 1);
        }
        int digit = ")!@#$%^&*(".indexOf(c);
        if (digit >= 0) {
            return new Key(String.valueOf(c), '0' + digit, 1, true);
        }
        switch (c) {
            case '-': return k("-", 0xBD, 1);
            case '=': return k("=", 0xBB, 1);
            case '[': return k("[", 0xDB, 1);
            case ']': return k("]", 0xDD, 1);
            case '\\': return k("\\", 0xDC, 1);
            case ';': return k(";", 0xBA, 1);
            case '\'': return k("'", 0xDE, 1);
            case '/': return k("/", 0xBF, 1);
            case '`': return k("`", 0xC0, 1);
            case ',': return k(",", 0xBC, 1);
            case '.': return k(".", 0xBE, 1);
            default: throw new IllegalArgumentException(String.valueOf(c));
        }
    }

    private static List<Key> row(Object... parts) {
        List<Key> out = new ArrayList<>();
        for (Object p : parts) {
            if (p instanceof Key) {
                out.add((Key) p);
            }
            else {
                out.addAll(chars((String) p));
            }
        }
        return out;
    }

    private static List<List<Key>> fullRows() {
        List<List<Key>> rows = new ArrayList<>();
        rows.add(row(k("Esc", 0x1B, 1), "1234567890-=", k("⌫", 0x08, 1.5f)));
        rows.add(row(k("Tab", 0x09, 1.5f), "qwertyuiop[]\\"));
        rows.add(row(k("Caps", 0x14, 1.75f), "asdfghjkl;'", k("Enter", 0x0D, 1.75f)));
        rows.add(row(k("Shift", 0xA0, 2.25f), "zxcvbnm,./", k("↑", 0x26, 1), k("Del", 0x2E, 1.25f)));
        rows.add(row(k("Ctrl", 0xA2, 1.5f), k("Win", 0x5B, 1.25f), k("Alt", 0xA4, 1.25f), k("空格", 0x20, 6.5f),
                k("←", 0x25, 1), k("↓", 0x28, 1), k("→", 0x27, 1), k("收起", CODE_HIDE, 1.25f)));
        return rows;
    }

    private static Key shift() {
        return k("⇧", 0xA0, 1.5f);
    }

    private static Key backspace() {
        return k("⌫", 0x08, 1.5f);
    }

    private static Key page(boolean symbols) {
        return k(symbols ? "字母" : "符号", CODE_PAGE, 1.5f);
    }

    private static List<List<Key>> phoneRows(boolean symbols) {
        List<List<Key>> rows = new ArrayList<>();
        rows.add(row("1234567890"));
        if (symbols) {
            rows.add(row("-=[]\\;'/`"));
            rows.add(row("!@#$%^&*()"));
            rows.add(row(shift(), k("←", 0x25, 1), k("↑", 0x26, 1), k("↓", 0x28, 1), k("→", 0x27, 1),
                    k("Tab", 0x09, 1.5f), k("Esc", 0x1B, 1.5f), backspace()));
        }
        else {
            rows.add(row("qwertyuiop"));
            rows.add(row("asdfghjkl"));
            rows.add(row(shift(), "zxcvbnm", backspace()));
        }
        rows.add(row(page(symbols), ",", k("空格", 0x20, 4.5f), ".", k("Enter", 0x0D, 2)));
        return rows;
    }

    /** {left half, right half} of each row */
    private static List<List<List<Key>>> splitRows(boolean symbols) {
        List<List<Key>> l = new ArrayList<>(), r = new ArrayList<>();
        l.add(row("12345"));
        r.add(row("67890"));
        if (symbols) {
            l.add(row("-=[]\\"));
            r.add(row(";'/`"));
            l.add(row("!@#$%"));
            r.add(row("^&*()"));
            l.add(row(shift(), k("←", 0x25, 1), k("↑", 0x26, 1), k("↓", 0x28, 1), k("→", 0x27, 1)));
            r.add(row(k("Tab", 0x09, 1.5f), k("Esc", 0x1B, 1.5f), backspace()));
        }
        else {
            l.add(row("qwert"));
            r.add(row("yuiop"));
            l.add(row("asdfg"));
            r.add(row("hjkl"));
            l.add(row(shift(), "zxcv"));
            r.add(row("bnm", backspace()));
        }
        l.add(row(page(symbols), ",", k("空格", 0x20, 3)));
        r.add(row(k("空格", 0x20, 2), ".", k("Enter", 0x0D, 2)));
        List<List<List<Key>>> out = new ArrayList<>();
        out.add(l);
        out.add(r);
        return out;
    }

    /**
     * @param top    where the keys start (below the drag bar)
     * @param bottom where they end (above the resize grips when floating)
     */
    MLKbLayout(int layout, boolean symbols, float w, float top, float bottom, float density) {
        float pad = 6 * density, gap = 5 * density;
        split = layout == SPLIT;
        rowHeight = Math.max(1, (bottom - top - pad * 2 - gap * 4) / 5);
        if (layout == FULL) {
            int r = 0;
            for (List<Key> row : fullRows()) {
                float units = 0;
                for (Key key : row) {
                    units += key.units;
                }
                float unit = (w - pad * 2 - gap * (row.size() - 1)) / units;
                float x = pad;
                for (Key key : row) {
                    x = put(key, x, unit * key.units, r, top + pad, gap);
                }
                r++;
            }
        }
        else if (layout == PHONE) {
            float unit = (w - pad * 2 - gap * 9) / 10;
            int r = 0;
            for (List<Key> row : phoneRows(symbols)) {
                float x = (w - width(row, unit, gap)) / 2;
                for (Key key : row) {
                    x = put(key, x, keyWidth(key, unit, gap), r, top + pad, gap);
                }
                r++;
            }
        }
        else {
            // Keys no wider than a thumb likes; at least about one key of empty space in the middle
            float unit = Math.min(58 * density, (w - pad * 2) / 11.5f - gap);
            List<List<List<Key>>> halves = splitRows(symbols);
            gapLeft = 0;
            gapRight = w;
            for (int r = 0; r < 5; r++) {
                List<Key> l = halves.get(0).get(r), rr = halves.get(1).get(r);
                // a s d f g and the 4-key right rows sit half a key in, like on a phone
                float inset = (unit + gap) / 2;
                float x = pad + (!symbols && r == 2 ? inset : 0);
                for (Key key : l) {
                    x = put(key, x, keyWidth(key, unit, gap), r, top + pad, gap);
                }
                gapLeft = Math.max(gapLeft, x - gap + pad);
                x = w - pad - (rr.size() == 4 && units(rr) == 4 ? inset : 0) - width(rr, unit, gap);
                gapRight = Math.min(gapRight, x - pad);
                for (Key key : rr) {
                    x = put(key, x, keyWidth(key, unit, gap), r, top + pad, gap);
                }
            }
        }
    }

    private static float units(List<Key> row) {
        float u = 0;
        for (Key key : row) {
            u += key.units;
        }
        return u;
    }

    private static float keyWidth(Key key, float unit, float gap) {
        return key.units * unit + (key.units - 1) * gap;
    }

    private static float width(List<Key> row, float unit, float gap) {
        float w = gap * (row.size() - 1);
        for (Key key : row) {
            w += keyWidth(key, unit, gap);
        }
        return w;
    }

    private float put(Key key, float x, float w, int row, float top, float gap) {
        key.left = x;
        key.right = x + w;
        key.top = top + row * (rowHeight + gap);
        key.bottom = key.top + rowHeight;
        keys.add(key);
        return key.right + gap;
    }

    /** The key under the finger, or the nearest one; -1 only in the empty middle of 分离 */
    int nearest(float x, float y) {
        if (split && x > gapLeft && x < gapRight) {
            return -1;
        }
        int best = -1;
        float bestD = Float.MAX_VALUE;
        for (int i = 0; i < keys.size(); i++) {
            Key key = keys.get(i);
            float dx = Math.max(0, Math.max(key.left - x, x - key.right));
            float dy = Math.max(0, Math.max(key.top - y, y - key.bottom));
            float d = dx * dx + dy * dy;
            if (d < bestD) {
                bestD = d;
                best = i;
            }
        }
        return best;
    }
}
