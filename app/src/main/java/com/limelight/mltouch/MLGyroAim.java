package com.limelight.mltouch;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.view.Display;
import android.view.Surface;
import android.view.WindowManager;

/**
 * ML Touch: 陀螺仪瞄准. Turning the phone moves the PC mouse (relative moves, like a real
 * mouse), so it aims in games that look around with the mouse (原神 etc.).
 * Left/right = turning around the screen's vertical axis, up/down = tilting around the
 * screen's horizontal axis, for whichever way the screen is rotated.
 */
public class MLGyroAim implements SensorEventListener {
    private static final float PIXELS_PER_RADIAN = 600f;
    private static final float DEADZONE = 0.02f; // rad/s, hides sensor noise when the phone is still

    private final MLInput input;
    private final SensorManager sm;
    private final Sensor gyro;
    private final Display display;
    private final float sensitivity;
    private final boolean invertY;
    private boolean running;
    private long lastNs;
    private float restX, restY;

    public MLGyroAim(Context c, MLInput input) {
        this.input = input;
        sm = (SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
        gyro = sm != null ? sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE) : null;
        display = ((WindowManager) c.getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay();
        sensitivity = MLSettings.gyroSensitivity(c);
        invertY = MLSettings.gyroInvertY(c);
    }

    public boolean available() {
        return gyro != null;
    }

    public boolean isRunning() {
        return running;
    }

    public void start() {
        if (running || gyro == null) {
            return;
        }
        running = true;
        lastNs = 0;
        restX = restY = 0;
        sm.registerListener(this, gyro, SensorManager.SENSOR_DELAY_GAME);
    }

    public void stop() {
        if (!running) {
            return;
        }
        running = false;
        sm.unregisterListener(this);
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        long now = e.timestamp;
        if (lastNs == 0 || now <= lastNs) {
            lastNs = now;
            return;
        }
        float dt = Math.min(0.1f, (now - lastNs) / 1e9f);
        lastNs = now;

        // Device axes (natural orientation) -> screen axes
        float dx = e.values[0], dy = e.values[1];
        float sx, sy;
        switch (display.getRotation()) {
            case Surface.ROTATION_90:
                sx = -dy;
                sy = dx;
                break;
            case Surface.ROTATION_180:
                sx = -dx;
                sy = -dy;
                break;
            case Surface.ROTATION_270:
                sx = dy;
                sy = -dx;
                break;
            default:
                sx = dx;
                sy = dy;
                break;
        }
        if (Math.abs(sx) < DEADZONE) {
            sx = 0;
        }
        if (Math.abs(sy) < DEADZONE) {
            sy = 0;
        }
        // Turning left (positive around the up axis) moves the mouse left;
        // tilting the top edge toward you (positive around the right axis) looks up.
        float scale = PIXELS_PER_RADIAN * sensitivity * dt;
        float mx = -sy * scale + restX;
        float my = -sx * scale * (invertY ? -1 : 1) + restY;
        int ix = (int) mx, iy = (int) my;
        restX = mx - ix;
        restY = my - iy;
        if (ix != 0 || iy != 0) {
            input.mouseMove(ix, iy);
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {}
}
