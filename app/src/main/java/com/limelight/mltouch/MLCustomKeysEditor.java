package com.limelight.mltouch;

import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/**
 * ML Touch: full-screen editor for the custom on-screen keys. Used over a running stream
 * (opened from the edge panel) and from the settings page. Add, drag, resize, delete.
 * Nothing is sent to the PC while it is open.
 */
@SuppressLint("ViewConstructor")
public class MLCustomKeysEditor extends FrameLayout {
    public interface Listener {
        void onEditorDone();
    }

    private final List<MLCustomKey> keys;
    private final Listener listener;
    private final float density;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int selected = -1;
    private int dragging = -1;
    private float grabDX, grabDY;
    private final TextView hint;

    public MLCustomKeysEditor(Context context, int background, Listener listener) {
        super(context);
        this.listener = listener;
        this.keys = MLCustomKey.load(context);
        density = context.getResources().getDisplayMetrics().density;
        setWillNotDraw(false);
        setBackgroundColor(background);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(2f * density);
        text.setColor(Color.WHITE);
        text.setTextAlign(Paint.Align.CENTER);
        text.setFakeBoldText(true);

        hint = new TextView(context);
        hint.setTextColor(Color.argb(150, 255, 255, 255));
        hint.setTextSize(16);
        hint.setGravity(Gravity.CENTER);
        addView(hint, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        updateHint();

        LinearLayout bar = new LinearLayout(context);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER);
        addBarButton(bar, "＋键盘/鼠标", v -> pickFrom(MLCustomKey.keyboardCatalog()));
        addBarButton(bar, "＋手柄键", v -> pickFrom(MLCustomKey.padCatalog()));
        addBarButton(bar, "变大", v -> resizeSelected(1.15f));
        addBarButton(bar, "变小", v -> resizeSelected(1f / 1.15f));
        addBarButton(bar, "删除", v -> deleteSelected());
        addBarButton(bar, "完成", v -> finish());
        LayoutParams lp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        lp.topMargin = (int) (12 * density);
        addView(bar, lp);
    }

    private void addBarButton(LinearLayout bar, String title, OnClickListener l) {
        Button b = new Button(getContext());
        b.setText(title);
        b.setTextColor(Color.WHITE);
        b.setAllCaps(false);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.argb(70, 255, 255, 255));
        bg.setCornerRadius(8 * density);
        b.setBackground(bg);
        b.setOnClickListener(l);
        int pad = (int) (12 * density);
        b.setPadding(pad, 0, pad, 0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, (int) (40 * density));
        lp.leftMargin = lp.rightMargin = (int) (5 * density);
        bar.addView(b, lp);
    }

    private void updateHint() {
        if (keys.isEmpty()) {
            hint.setText("自定义屏幕按键\n点上方「＋键盘/鼠标」或「＋手柄键」添加");
        }
        else {
            hint.setText("拖动按键放到想要的位置 · 点一下选中（蓝框）再按变大/变小/删除");
        }
    }

    private void addKey() {
        final String[] groups = {"键盘 / 鼠标按键", "手柄按键"};
        new AlertDialog.Builder(getContext())
                .setTitle("添加哪一类按键？")
                .setItems(groups, (d, which) -> pickFrom(which == 0 ? MLCustomKey.keyboardCatalog() : MLCustomKey.padCatalog()))
                .setNegativeButton("取消", null)
                .show();
    }

    private void pickFrom(final List<MLCustomKey.Entry> catalog) {
        String[] labels = new String[catalog.size()];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = catalog.get(i).label;
        }
        new AlertDialog.Builder(getContext())
                .setTitle("选择按键")
                .setItems(labels, (d, which) -> {
                    MLCustomKey.Entry e = catalog.get(which);
                    MLCustomKey k = new MLCustomKey(e.type, e.code, e.label);
                    // New keys appear in the middle, a little apart from each other
                    k.nx = 0.5f + 0.04f * (keys.size() % 5) - 0.08f;
                    k.ny = 0.45f;
                    keys.add(k);
                    selected = keys.size() - 1;
                    save();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void deleteSelected() {
        if (selected >= 0 && selected < keys.size()) {
            keys.remove(selected);
            selected = -1;
            save();
        }
    }

    private void resizeSelected(float factor) {
        if (selected >= 0 && selected < keys.size()) {
            MLCustomKey k = keys.get(selected);
            k.nr = Math.max(0.03f, Math.min(0.15f, k.nr * factor));
            save();
        }
    }

    private void save() {
        MLCustomKey.save(getContext(), keys);
        updateHint();
        invalidate();
    }

    private void finish() {
        save();
        listener.onEditorDone();
    }

    private int keyAt(float x, float y) {
        for (int i = keys.size() - 1; i >= 0; i--) {
            MLCustomKey k = keys.get(i);
            float r = k.nr * getHeight() * 1.15f;
            float dx = x - k.nx * getWidth();
            float dy = y - k.ny * getHeight();
            if (dx * dx + dy * dy <= r * r) {
                return i;
            }
        }
        return -1;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        for (int i = 0; i < keys.size(); i++) {
            MLCustomKey k = keys.get(i);
            int border = i == selected ? Color.rgb(51, 158, 255)
                    : k.type == MLCustomKey.TYPE_PAD ? Color.argb(230, 120, 190, 255) : Color.argb(230, 255, 217, 51);
            MLCustomKeyView.drawKey(canvas, k.shortLabel(), k.nx * getWidth(), k.ny * getHeight(),
                    k.nr * getHeight(), false, border, fill, stroke, text, density);
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        float x = event.getX();
        float y = event.getY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                dragging = keyAt(x, y);
                selected = dragging;
                if (dragging >= 0) {
                    MLCustomKey k = keys.get(dragging);
                    grabDX = k.nx * getWidth() - x;
                    grabDY = k.ny * getHeight() - y;
                }
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (dragging >= 0 && getWidth() > 0 && getHeight() > 0) {
                    MLCustomKey k = keys.get(dragging);
                    k.nx = Math.min(Math.max((x + grabDX) / getWidth(), 0.02f), 0.98f);
                    k.ny = Math.min(Math.max((y + grabDY) / getHeight(), 0.02f), 0.98f);
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (dragging >= 0) {
                    dragging = -1;
                    save();
                }
                return true;
            default:
                return true;
        }
    }
}
