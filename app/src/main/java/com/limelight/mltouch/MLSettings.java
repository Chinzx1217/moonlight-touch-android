package com.limelight.mltouch;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.preference.PreferenceManager;

/**
 * ML Touch: every setting of the touch mod, kept in the app's default preferences
 * (the same file the settings page writes), plus the per-app memory of the last mode.
 */
public final class MLSettings {
    private MLSettings() {}

    // Control modes, same numbers as the iOS version
    public static final int MODE_FOLLOW = 0;       // whatever the settings page says (original behaviour)
    public static final int MODE_TRACKPAD = 1;     // trackpad mouse, no on-screen controller
    public static final int MODE_ABSOLUTE = 2;     // tap = click at that spot
    public static final int MODE_NATIVE = 3;       // real multi-touch passed to the host (Sunshine)
    public static final int MODE_KEYS_ACTION = 4;  // key layer, action game keys
    public static final int MODE_KEYS_SHOOTER = 5; // key layer, shooter keys
    public static final int MODE_TRACKPAD_PAD = 6; // trackpad mouse + the original on-screen controller
    private static final int MODE_LAST = MODE_TRACKPAD_PAD;

    public static final String EXTRA_MODE = "com.mltouch.TOUCH_MODE";

    // Preference keys (also used by res/xml/preferences.xml)
    public static final String KEY_DEFAULT_MODE = "ml_default_mode";   // "ask" or a mode number
    public static final String KEY_SENSITIVITY = "ml_sensitivity";     // x10, 5..60
    public static final String KEY_SCALE = "ml_key_scale";             // percent, 60..160
    public static final String KEY_ALPHA = "ml_key_alpha";             // percent, 20..100
    public static final String KEY_TAP_STYLE = "ml_tap_style";         // "trackpad" or "direct"
    public static final String KEY_CUSTOM_ENABLED = "ml_custom_keys_enabled";
    public static final String KEY_CUSTOM_KEYS = "ml_custom_keys";     // JSON list
    public static final String KEY_EDIT_ACTION = "ml_edit_action";
    public static final String KEY_EDIT_SHOOTER = "ml_edit_shooter";
    public static final String KEY_EDIT_CUSTOM = "ml_edit_custom";

    public static SharedPreferences prefs(Context c) {
        return PreferenceManager.getDefaultSharedPreferences(c);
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

    public static float sensitivity(Context c) {
        return clampInt(prefs(c), KEY_SENSITIVITY, 20, 5, 60) / 10.0f;
    }

    public static float keyScale(Context c) {
        return clampInt(prefs(c), KEY_SCALE, 100, 60, 160) / 100.0f;
    }

    public static float keyAlpha(Context c) {
        return clampInt(prefs(c), KEY_ALPHA, 100, 20, 100) / 100.0f;
    }

    public static boolean directTap(Context c) {
        return "direct".equals(prefs(c).getString(KEY_TAP_STYLE, "trackpad"));
    }

    public static boolean customKeysEnabled(Context c) {
        return prefs(c).getBoolean(KEY_CUSTOM_ENABLED, false);
    }

    /** Are there own on-screen keys that need a gamepad on the PC? */
    public static boolean customPadKeys(Context c) {
        if (customKeysEnabled(c)) {
            for (MLCustomKey k : MLCustomKey.load(c)) {
                if (k.type == MLCustomKey.TYPE_PAD) {
                    return true;
                }
            }
        }
        return false;
    }

    public static void setCustomKeysEnabled(Context c, boolean on) {
        prefs(c).edit().putBoolean(KEY_CUSTOM_ENABLED, on).apply();
    }

    /** -1 = ask at every connection, else a fixed mode */
    public static int fixedMode(Context c) {
        String s = prefs(c).getString(KEY_DEFAULT_MODE, "ask");
        if (s == null || "ask".equals(s)) {
            return -1;
        }
        try {
            int m = Integer.parseInt(s);
            return (m >= MODE_FOLLOW && m <= MODE_LAST) ? m : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    static String appKey(String pcUuid, int appId) {
        return "mlTouchMode." + pcUuid + "." + appId;
    }

    /** Last mode picked for this app, or -1 */
    public static int lastModeForApp(Context c, String pcUuid, int appId) {
        return prefs(c).getInt(appKey(pcUuid, appId), -1);
    }

    public static void rememberModeForApp(Context c, String pcUuid, int appId, int mode) {
        prefs(c).edit().putInt(appKey(pcUuid, appId), mode).apply();
    }

    /**
     * The mode for the stream that is starting: the one picked in the dialog (intent extra),
     * else a fixed mode from settings, else the last one used for this app (shortcuts),
     * else follow the settings page.
     */
    public static int sessionMode(Context c, Intent intent, String pcUuid, int appId) {
        int mode = intent.getIntExtra(EXTRA_MODE, -1);
        if (mode < 0) {
            mode = fixedMode(c);
        }
        if (mode < 0 && pcUuid != null) {
            mode = lastModeForApp(c, pcUuid, appId);
        }
        if (mode < MODE_FOLLOW || mode > MODE_LAST) {
            mode = MODE_FOLLOW;
        }
        return mode;
    }

    public static boolean isKeyLayer(int mode) {
        return mode == MODE_KEYS_ACTION || mode == MODE_KEYS_SHOOTER;
    }

    // ---- Side bar / picture settings ----

    public static final String KEY_PAD_TYPE = "ml_pad_type";      // "xbox" (default) or "ps"
    public static final String KEY_RES_FOLLOW = "ml_res_follow";  // "0" settings, "1" this device, "2" the PC (see pcSize)
    public static final String KEY_KEY_ROW = "ml_key_row";        // comma separated Windows keys
    public static final String KEY_HANDLE_LEFT = "ml_handle_left";
    public static final String KEY_HANDLE_Y = "ml_handle_y";
    // The see-through keyboard: its own edge handle and where it floats
    public static final String KEY_KB_HANDLE_ON = "mlKbHandleOn";      // default on
    public static final String KEY_KB_HANDLE_SIDE = "mlKbHandleSide";  // "left" / "right", absent = side-bar side
    public static final String KEY_KB_HANDLE_Y = "mlKbHandleY";        // fraction, default 0.75
    public static final String KEY_KB_X = "mlKbX";                     // fraction, -1 / absent = docked at the bottom
    public static final String KEY_KB_Y = "mlKbY";
    public static final String KEY_KB_W = "ml_kb_w";                  // floating size, fractions of the screen
    public static final String KEY_KB_H = "ml_kb_h";
    public static final String KEY_KB_LAYOUT = "ml_kb_layout";        // MLKbLayout.FULL / PHONE / SPLIT

    public static int kbLayout(Context c) {
        return clampInt(prefs(c), KEY_KB_LAYOUT, MLKbLayout.PHONE, MLKbLayout.FULL, MLKbLayout.SPLIT);
    }

    public static void setKbLayout(Context c, int layout) {
        prefs(c).edit().putInt(KEY_KB_LAYOUT, layout).apply();
    }

    /** {width, height} of the floating keyboard as fractions of the screen, or null = never resized */
    public static float[] kbSize(Context c) {
        SharedPreferences p = prefs(c);
        float w = p.getFloat(KEY_KB_W, 0f), h = p.getFloat(KEY_KB_H, 0f);
        return (w <= 0 || h <= 0) ? null : new float[] {w, h};
    }

    public static void setKbSize(Context c, float w, float h) {
        prefs(c).edit().putFloat(KEY_KB_W, w).putFloat(KEY_KB_H, h).apply();
    }

    // ---- The PC's screen and sound, time and battery ----

    public static final String KEY_PC_SCREEN = "ml_pc_screen";    // "0" off (default), "1" on while streaming
    public static final String KEY_AUDIO_OUT = "ml_audio_out";    // "0" this device, "1" the PC, "2" both
    public static final String KEY_CLOCK_ON = "ml_clock_on";
    public static final String KEY_BATTERY_ON = "ml_battery_on";

    public static final int AUDIO_CLIENT = 0;
    public static final int AUDIO_PC = 1;
    public static final int AUDIO_BOTH = 2;

    public static boolean pcScreenOn(Context c) {
        return "1".equals(prefs(c).getString(KEY_PC_SCREEN, "0"));
    }

    public static void setPcScreenOn(Context c, boolean on) {
        prefs(c).edit().putString(KEY_PC_SCREEN, on ? "1" : "0").apply();
    }

    public static int audioOut(Context c) {
        String s = prefs(c).getString(KEY_AUDIO_OUT, "0");
        return "1".equals(s) ? AUDIO_PC : "2".equals(s) ? AUDIO_BOTH : AUDIO_CLIENT;
    }

    public static boolean clockOn(Context c) {
        return prefs(c).getBoolean(KEY_CLOCK_ON, false);
    }

    public static void setClockOn(Context c, boolean on) {
        prefs(c).edit().putBoolean(KEY_CLOCK_ON, on).apply();
    }

    public static boolean batteryOn(Context c) {
        return prefs(c).getBoolean(KEY_BATTERY_ON, false);
    }

    public static void setBatteryOn(Context c, boolean on) {
        prefs(c).edit().putBoolean(KEY_BATTERY_ON, on).apply();
    }

    /** The PC's own resolution as its helper last reported it, else 1920x1080 */
    public static int[] pcSize(Context c, String pcUuid) {
        SharedPreferences p = prefs(c);
        int w = p.getInt("mlPcW." + pcUuid, 0), h = p.getInt("mlPcH." + pcUuid, 0);
        return (w > 0 && h > 0) ? new int[] {w, h} : new int[] {1920, 1080};
    }

    public static void setPcSize(Context c, String pcUuid, int w, int h) {
        prefs(c).edit().putInt("mlPcW." + pcUuid, w).putInt("mlPcH." + pcUuid, h).apply();
    }

    public static boolean kbHandleOn(Context c) {
        return prefs(c).getBoolean(KEY_KB_HANDLE_ON, true);
    }

    public static void setKbHandleOn(Context c, boolean on) {
        prefs(c).edit().putBoolean(KEY_KB_HANDLE_ON, on).apply();
    }

    /** {x, y} fractions of the floating keyboard, or null when docked at the bottom */
    public static float[] kbPosition(Context c) {
        SharedPreferences p = prefs(c);
        float x = p.getFloat(KEY_KB_X, -1f), y = p.getFloat(KEY_KB_Y, -1f);
        return (x < 0 || y < 0) ? null : new float[] {x, y};
    }

    public static void setKbPosition(Context c, float[] xy) {
        SharedPreferences.Editor e = prefs(c).edit();
        if (xy == null) {
            e.putFloat(KEY_KB_X, -1f).putFloat(KEY_KB_Y, -1f);
        }
        else {
            e.putFloat(KEY_KB_X, xy[0]).putFloat(KEY_KB_Y, xy[1]);
        }
        e.apply();
    }

    public static boolean padTypePS(Context c) {
        return "ps".equals(prefs(c).getString(KEY_PAD_TYPE, "xbox"));
    }

    public static void setPadTypePS(Context c, boolean ps) {
        prefs(c).edit().putString(KEY_PAD_TYPE, ps ? "ps" : "xbox").apply();
    }

    public static int resFollow(Context c) {
        try {
            return Integer.parseInt(prefs(c).getString(KEY_RES_FOLLOW, "0"));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    public static void setResFollow(Context c, int follow) {
        prefs(c).edit().putString(KEY_RES_FOLLOW, String.valueOf(follow)).apply();
    }

    /** This device's screen in landscape pixels, even numbers (encoders want even sizes) */
    public static int[] deviceStreamSize(Context c) {
        android.util.DisplayMetrics dm = new android.util.DisplayMetrics();
        android.view.WindowManager wm = (android.view.WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
        wm.getDefaultDisplay().getRealMetrics(dm);
        int w = Math.max(dm.widthPixels, dm.heightPixels);
        int h = Math.min(dm.widthPixels, dm.heightPixels);
        return new int[] { w & ~1, h & ~1 };
    }

    static final int[] DEFAULT_KEY_ROW = {0x5B, 0x1B, 0x09, 0xA0, 0xA2, 0xA4, 0x2E, 0x26, 0x28, 0x25, 0x27};

    public static int[] keyRow(Context c) {
        String s = prefs(c).getString(KEY_KEY_ROW, null);
        if (s == null || s.isEmpty()) {
            return DEFAULT_KEY_ROW.clone();
        }
        String[] parts = s.split(",");
        int[] out = new int[parts.length];
        int n = 0;
        for (String p : parts) {
            try {
                out[n++] = Integer.parseInt(p.trim());
            } catch (NumberFormatException ignored) {
            }
        }
        return java.util.Arrays.copyOf(out, n);
    }

    public static void setKeyRow(Context c, java.util.List<Integer> codes) {
        StringBuilder sb = new StringBuilder();
        for (int code : codes) {
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(code);
        }
        // An empty row is saved as one space so the default does not come back
        prefs(c).edit().putString(KEY_KEY_ROW, sb.length() > 0 ? sb.toString() : " ").apply();
    }

    // ---- 性能显示 / 超低延迟 / 陀螺仪 ----

    public static final String KEY_PERF_ON = "ml_perf_on";
    /** One switch per line of the 性能显示 box, bit i = PERF_KEYS[i] */
    public static final String[] PERF_KEYS = {
            "ml_perf_rtt", "ml_perf_host", "ml_perf_device", "ml_perf_total",
            "ml_perf_host_fps", "ml_perf_device_fps", "ml_perf_drops", "ml_perf_res"};
    public static final String[] PERF_NAMES = {
            "网络延迟", "电脑处理延迟", "设备延迟", "估算总延迟",
            "电脑 FPS", "设备 FPS", "丢帧 %", "分辨率/码率"};
    public static final String KEY_ULTRA_LOW = "ml_ultra_low";
    public static final String KEY_GYRO_MODE = "ml_gyro_mode";      // "0" off, "1" 陀螺仪瞄准, "2" 手柄体感
    public static final String KEY_GYRO_SENS = "ml_gyro_sens";      // x10, 2..60
    public static final String KEY_GYRO_INVERT_Y = "ml_gyro_invert_y";

    public static final int GYRO_OFF = 0;
    public static final int GYRO_AIM = 1;
    public static final int GYRO_PAD = 2;

    public static boolean perfOn(Context c) {
        return prefs(c).getBoolean(KEY_PERF_ON, false);
    }

    public static void setPerfOn(Context c, boolean on) {
        prefs(c).edit().putBoolean(KEY_PERF_ON, on).apply();
    }

    public static boolean perfItem(Context c, int i) {
        return prefs(c).getBoolean(PERF_KEYS[i], true);
    }

    public static void setPerfItem(Context c, int i, boolean on) {
        prefs(c).edit().putBoolean(PERF_KEYS[i], on).apply();
    }

    /** Bits of the lines to show, 0 when the box is off */
    public static int perfMask(Context c) {
        if (!perfOn(c)) {
            return 0;
        }
        int m = 0;
        for (int i = 0; i < PERF_KEYS.length; i++) {
            if (perfItem(c, i)) {
                m |= 1 << i;
            }
        }
        return m;
    }

    public static boolean ultraLow(Context c) {
        return prefs(c).getBoolean(KEY_ULTRA_LOW, false);
    }

    public static void setUltraLow(Context c, boolean on) {
        prefs(c).edit().putBoolean(KEY_ULTRA_LOW, on).apply();
    }

    public static int gyroMode(Context c) {
        try {
            int m = Integer.parseInt(prefs(c).getString(KEY_GYRO_MODE, "0"));
            return (m >= GYRO_OFF && m <= GYRO_PAD) ? m : GYRO_OFF;
        } catch (NumberFormatException e) {
            return GYRO_OFF;
        }
    }

    public static void setGyroMode(Context c, int mode) {
        prefs(c).edit().putString(KEY_GYRO_MODE, String.valueOf(mode)).apply();
    }

    public static float gyroSensitivity(Context c) {
        return clampInt(prefs(c), KEY_GYRO_SENS, 10, 2, 60) / 10.0f;
    }

    public static boolean gyroInvertY(Context c) {
        return prefs(c).getBoolean(KEY_GYRO_INVERT_Y, false);
    }
}
