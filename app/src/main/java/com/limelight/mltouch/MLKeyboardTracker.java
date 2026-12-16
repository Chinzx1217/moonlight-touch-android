package com.limelight.mltouch;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.PopupWindow;

/**
 * ML Touch: finds out how tall the system soft keyboard is. The game window itself never
 * resizes (adjustNothing, so the video is not squeezed); an invisible, untouchable popup that
 * does resize with the keyboard tells us its height.
 */
public class MLKeyboardTracker extends PopupWindow implements ViewTreeObserver.OnGlobalLayoutListener {
    public interface Listener {
        void onKeyboardHeight(int heightPx);
    }

    private final Activity activity;
    private final View anchor;
    private final View probe;
    private final Listener listener;
    private int lastHeight = -1;
    private final Rect frame = new Rect();

    public MLKeyboardTracker(Activity activity, View anchor, Listener listener) {
        super(activity);
        this.activity = activity;
        this.anchor = anchor;
        this.listener = listener;
        probe = new View(activity);
        setContentView(probe);
        setWidth(0);
        setHeight(ViewGroup.LayoutParams.MATCH_PARENT);
        setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        setInputMethodMode(PopupWindow.INPUT_METHOD_NEEDED);
        setTouchable(false);
        setFocusable(false);
        setClippingEnabled(false);
    }

    public void start() {
        if (isShowing() || activity.isFinishing()) {
            return;
        }
        anchor.post(() -> {
            if (anchor.getWindowToken() == null || isShowing() || activity.isFinishing()) {
                return;
            }
            try {
                showAtLocation(anchor, Gravity.NO_GRAVITY, 0, 0);
                probe.getViewTreeObserver().addOnGlobalLayoutListener(this);
            } catch (RuntimeException ignored) {
                // Window not ready: the key row then simply uses the fallback height
            }
        });
    }

    public void stop() {
        if (isShowing()) {
            probe.getViewTreeObserver().removeOnGlobalLayoutListener(this);
            dismiss();
        }
    }

    /** Height now, measured directly (0 when no keyboard is up) */
    public int currentHeight() {
        int h = 0;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowInsets in = anchor.getRootWindowInsets();
            if (in != null && in.isVisible(WindowInsets.Type.ime())) {
                h = in.getInsets(WindowInsets.Type.ime()).bottom;
            }
        }
        if (h == 0 && isShowing()) {
            probe.getWindowVisibleDisplayFrame(frame);
            int screen = anchor.getRootView().getHeight();
            int[] loc = new int[2];
            anchor.getRootView().getLocationOnScreen(loc);
            h = Math.max(0, loc[1] + screen - frame.bottom);
            // Ignore a navigation bar sized difference
            if (h < screen / 8) {
                h = 0;
            }
        }
        return h;
    }

    @Override
    public void onGlobalLayout() {
        int h = currentHeight();
        if (h != lastHeight) {
            lastHeight = h;
            listener.onKeyboardHeight(h);
        }
    }
}
