package com.limelight.mltouch;

import android.app.Activity;
import android.app.AlertDialog;

import java.util.ArrayList;
import java.util.List;

/**
 * ML Touch: asks how to control this stream, every time one is started.
 * The last choice for each app is remembered and listed first with a check mark.
 */
public final class MLModePicker {
    private MLModePicker() {}

    public interface Callback {
        void onModeChosen(int mode);
    }

    static final int[] ORDER = {
            MLSettings.MODE_KEYS_ACTION,
            MLSettings.MODE_KEYS_SHOOTER,
            MLSettings.MODE_NATIVE,
            MLSettings.MODE_TRACKPAD,
            MLSettings.MODE_TRACKPAD_PAD,
            MLSettings.MODE_ABSOLUTE,
            MLSettings.MODE_FOLLOW,
    };

    public static String title(int mode) {
        switch (mode) {
            case MLSettings.MODE_KEYS_ACTION: return "按键层：动作游戏（原神键位，摇杆 + 技能键）";
            case MLSettings.MODE_KEYS_SHOOTER: return "按键层：射击游戏（摇杆 + 开火/瞄准）";
            case MLSettings.MODE_NATIVE: return "多点触控直传（游戏自己支持触屏时用）";
            case MLSettings.MODE_TRACKPAD: return "触控板（鼠标，没有屏幕手柄）";
            case MLSettings.MODE_TRACKPAD_PAD: return "触控板＋手柄（鼠标 + 屏幕手柄）";
            case MLSettings.MODE_ABSOLUTE: return "点哪里就点哪里（鼠标）";
            default: return "跟随设置页";
        }
    }

    public static void choose(final Activity activity, final String pcUuid, final int appId,
                              String appName, final Callback callback) {
        // A fixed mode picked on the settings page skips the question
        int fixed = MLSettings.fixedMode(activity);
        if (fixed >= 0) {
            callback.onModeChosen(fixed);
            return;
        }

        final int last = MLSettings.lastModeForApp(activity, pcUuid, appId);
        final List<Integer> ordered = new ArrayList<>();
        if (last >= 0) {
            ordered.add(last);
        }
        for (int m : ORDER) {
            if (m != last) {
                ordered.add(m);
            }
        }

        String[] titles = new String[ordered.size()];
        for (int i = 0; i < titles.length; i++) {
            int m = ordered.get(i);
            titles[i] = (m == last ? "✓ " : "") + title(m);
        }

        String heading = (appName != null && !appName.isEmpty() ? appName + "：" : "") + "这次用哪种操作方式？";
        new AlertDialog.Builder(activity)
                .setTitle(heading)
                .setItems(titles, (dialog, which) -> {
                    int mode = ordered.get(which);
                    MLSettings.rememberModeForApp(activity, pcUuid, appId, mode);
                    callback.onModeChosen(mode);
                })
                .setNegativeButton("取消", null)
                .show();
    }
}
