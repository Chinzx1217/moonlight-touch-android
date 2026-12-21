package com.limelight.mltouch;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * ML Touch: what the PC helper says about the PC's own screen. The helper writes one line
 * after the end of the app's box art PNG on the PC:
 * MLTOUCH1 screens=1 mode=off w=1920 h=1080
 * No such line = the helper is not on that PC.
 */
public final class MLPcStatus {
    // Client -> helper: Ctrl+Alt+Shift + one of these (F13 and lower belong to Sunshine)
    public static final int KEY_SCREEN_OFF = 0x7D;     // F14: only the virtual screen
    public static final int KEY_SCREEN_NATIVE = 0x7E;  // F15: PC screen on, its own resolution
    public static final int KEY_SCREEN_CLIENT = 0x7F;  // F16: PC screen on, our resolution

    private static final byte[] MARK = "MLTOUCH1 ".getBytes(StandardCharsets.US_ASCII);
    private static final int MAX_BYTES = 32 * 1024 * 1024;

    public final boolean helper;
    /** Real monitors connected to the PC */
    public final int screens;
    /** The PC's own resolution, 0 = unknown */
    public final int width, height;

    private MLPcStatus(boolean helper, int screens, int width, int height) {
        this.helper = helper;
        this.screens = screens;
        this.width = width;
        this.height = height;
    }

    public interface Callback {
        /** On the UI thread; null = the request failed */
        void onStatus(MLPcStatus status);
    }

    /** Reads the answer to the end and closes it. Not on the UI thread. */
    public static MLPcStatus read(InputStream in) throws IOException {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                if (out.size() > MAX_BYTES) {
                    throw new IOException("Box art too large");
                }
            }
            return parse(out.toByteArray());
        } finally {
            in.close();
        }
    }

    static MLPcStatus parse(byte[] data) {
        int at = -1;
        for (int i = data.length - MARK.length; i >= 0 && at < 0; i--) {
            int j = 0;
            while (j < MARK.length && data[i + j] == MARK[j]) {
                j++;
            }
            if (j == MARK.length) {
                at = i + MARK.length;
            }
        }
        if (at < 0) {
            return new MLPcStatus(false, 0, 0, 0);
        }
        int end = at;
        while (end < data.length && end - at < 256 && data[end] != '\n' && data[end] != '\r') {
            end++;
        }
        int screens = 0, w = 0, h = 0;
        for (String part : new String(data, at, end - at, StandardCharsets.US_ASCII).trim().split(" +")) {
            int eq = part.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            int v;
            try {
                v = Integer.parseInt(part.substring(eq + 1));
            } catch (NumberFormatException e) {
                continue; // mode=... and anything newer
            }
            switch (part.substring(0, eq)) {
                case "screens": screens = v; break;
                case "w": w = v; break;
                case "h": h = v; break;
                default: break;
            }
        }
        if (w < 320 || h < 200 || w > 16384 || h > 16384) {
            w = h = 0;
        }
        return new MLPcStatus(true, screens, w & ~1, h & ~1);
    }
}
