package com.limelight.mltouch;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * ML Touch: editors opened from the settings page, without a stream running.
 * EXTRA_WHAT = 0: action key layout, 1: shooter key layout, 2: custom on-screen keys.
 */
public class MLEditorActivity extends Activity {
    public static final String EXTRA_WHAT = "com.mltouch.EDIT_WHAT";
    public static final int EDIT_ACTION = 0;
    public static final int EDIT_SHOOTER = 1;
    public static final int EDIT_CUSTOM = 2;

    private FrameLayout root;
    private MLKeyOverlay overlay;
    private int what;

    // Nothing is sent anywhere from the editors
    private static final MLInput NO_INPUT = new MLInput() {
        @Override public void key(int vk, boolean down, byte modifiers) {}
        @Override public void mouseButton(byte button, boolean down) {}
        @Override public void mouseMove(int dx, int dy) {}
        @Override public void mousePosition(float x, float y) {}
        @Override public void pad(int buttons, byte leftTrigger, byte rightTrigger) {}
        @Override public void toggleKeyboard() {}
        @Override public int[] streamInfo() { return new int[] {0, 0, 0, 0}; }
        @Override public void endStream() {}
        @Override public void reconnect(int width, int height, int fps, int kbps) {}
        @Override public void showPerf(int mask) {}
        @Override public int touchMode() { return MLSettings.MODE_ABSOLUTE; }
        @Override public void switchTouchMode(int mode) {}
        @Override public void statusLineShown(boolean on) {}
        @Override public void fetchPcStatus(MLPcStatus.Callback callback) {}
        @Override public int[] pcSize() { return new int[] {1920, 1080}; }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);

        what = getIntent().getIntExtra(EXTRA_WHAT, EDIT_ACTION);
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.rgb(31, 31, 31));
        setContentView(root);

        if (what == EDIT_CUSTOM) {
            MLSettings.setCustomKeysEnabled(this, true);
            MLCustomKeysEditor editor = new MLCustomKeysEditor(this, Color.rgb(31, 31, 31), this::finish);
            root.addView(editor, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            return;
        }

        float density = getResources().getDisplayMetrics().density;
        TextView hint = new TextView(this);
        hint.setText(what == EDIT_SHOOTER ? "射击键位\n拖动按键和摇杆到顺手的位置" : "动作键位\n拖动按键和摇杆到顺手的位置");
        hint.setTextColor(Color.argb(115, 255, 255, 255));
        hint.setTextSize(17);
        hint.setGravity(Gravity.CENTER);
        root.addView(hint, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        rebuildOverlay();

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.addView(barButton("恢复默认", v -> {
            MLKeyOverlay.resetPositions(this, layout());
            rebuildOverlay();
        }), barParams(density));
        bar.addView(barButton("完成", v -> {
            overlay.savePositions();
            finish();
        }), barParams(density));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        lp.topMargin = (int) (28 * density);
        root.addView(bar, lp);
    }

    private int layout() {
        return what == EDIT_SHOOTER ? MLKeyOverlay.LAYOUT_SHOOTER : MLKeyOverlay.LAYOUT_ACTION;
    }

    private LinearLayout.LayoutParams barParams(float density) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams((int) (120 * density), (int) (40 * density));
        lp.leftMargin = lp.rightMargin = (int) (10 * density);
        return lp;
    }

    private Button barButton(String title, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(title);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.argb(46, 255, 255, 255));
        bg.setCornerRadius(8 * getResources().getDisplayMetrics().density);
        b.setBackground(bg);
        b.setOnClickListener(l);
        return b;
    }

    private void rebuildOverlay() {
        if (overlay != null) {
            root.removeView(overlay);
        }
        overlay = new MLKeyOverlay(this, layout(), NO_INPUT);
        // Fully visible here, whatever opacity is set for the stream
        overlay.setAlpha(1f);
        overlay.setEditing(true);
        root.addView(overlay, 1, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
    }
}
