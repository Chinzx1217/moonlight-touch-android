package com.limelight.mltouch;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * ML Touch: this device's time and battery at the top left of the picture. One small
 * see-through line, each part switched by tapping it in the side bar; off by default.
 * Takes no touches. The performance box sits below it.
 */
@SuppressLint("ViewConstructor")
public class MLStatusLine extends TextView {
    public static final int HEIGHT_DP = 22;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean hidden;
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            update();
            handler.postDelayed(this, 5000);
        }
    };

    public MLStatusLine(Context c) {
        super(c);
        setTextColor(Color.WHITE);
        setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        getPaint().setFakeBoldText(true);
        setGravity(Gravity.CENTER);
        setSingleLine(true);
        setIncludeFontPadding(false);
        setPadding(MLUi.dp(c, 8), 0, MLUi.dp(c, 8), 0);
        setBackground(MLUi.rounded(Color.argb(115, 0, 0, 0), MLUi.dp(c, 8)));
        setVisibility(View.GONE);
    }

    static FrameLayout.LayoutParams place(Context c) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                MLUi.dp(c, HEIGHT_DP), Gravity.TOP | Gravity.LEFT);
        lp.leftMargin = lp.topMargin = MLUi.dp(c, 10);
        return lp;
    }

    public static boolean on(Context c) {
        return MLSettings.clockOn(c) || MLSettings.batteryOn(c);
    }

    /** Settings changed, or the picture is hidden / shown again (PiP) */
    public void refresh(boolean hide) {
        hidden = hide;
        handler.removeCallbacks(tick);
        boolean show = !hidden && on(getContext());
        setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) {
            tick.run();
        }
    }

    public void stop() {
        handler.removeCallbacks(tick);
    }

    private void update() {
        Context c = getContext();
        String s = MLSettings.clockOn(c) ? clockText() : "";
        if (MLSettings.batteryOn(c)) {
            s += (s.isEmpty() ? "" : "  ") + batteryText(c);
        }
        if (!s.contentEquals(getText())) {
            setText(s);
        }
    }

    static String clockText() {
        return new SimpleDateFormat("HH:mm", Locale.ROOT).format(new Date());
    }

    static String batteryText(Context c) {
        Intent i = c.getApplicationContext().registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        int level = i != null ? i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) : -1;
        int scale = i != null ? i.getIntExtra(BatteryManager.EXTRA_SCALE, 100) : 100;
        if (level < 0 || scale <= 0) {
            return "电量 --";
        }
        int state = i.getIntExtra(BatteryManager.EXTRA_STATUS, 0);
        boolean charging = state == BatteryManager.BATTERY_STATUS_CHARGING || state == BatteryManager.BATTERY_STATUS_FULL;
        return (charging ? "充电 " : "电量 ") + Math.round(level * 100f / scale) + "%";
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        return false; // fingers go straight through to the game
    }
}
