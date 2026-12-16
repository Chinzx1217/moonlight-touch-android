package com.limelight.mltouch;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * ML Touch: our own row of keys right above the system soft keyboard.
 * 收起 + the keys the owner picked (default Win Esc Tab Shift Ctrl Alt Del ↑↓←→) + ✎ 编辑.
 * Shift / Ctrl / Alt / Win stay down until tapped again; the other keys are a tap.
 */
@SuppressLint("ViewConstructor")
public class MLKeyRow extends HorizontalScrollView {
    public interface Host {
        void hideKeyboard();
        void editRow();
    }

    private final MLInput input;
    private final Host host;
    private final LinearLayout row;
    private final Set<Integer> held = new HashSet<>();
    private final List<MLUi.Tile> modifierTiles = new ArrayList<>();

    public MLKeyRow(Context c, MLInput input, Host host) {
        super(c);
        this.input = input;
        this.host = host;
        setHorizontalScrollBarEnabled(false);
        setBackgroundColor(Color.argb(200, 18, 20, 28));
        row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int p = MLUi.dp(c, 4);
        row.setPadding(p, p, p, p);
        addView(row, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        rebuild();
    }

    public static int heightPx(Context c) {
        return MLUi.dp(c, 46);
    }

    private byte mods() {
        byte m = 0;
        for (int vk : held) {
            m |= MLKeys.modifierFor(vk);
        }
        return m;
    }

    private MLUi.Tile add(String text, int widthDp) {
        Context c = getContext();
        MLUi.Tile t = new MLUi.Tile(c, text, 8, 14);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MLUi.dp(c, widthDp), ViewGroup.LayoutParams.MATCH_PARENT);
        lp.rightMargin = MLUi.dp(c, 4);
        row.addView(t, lp);
        return t;
    }

    public void rebuild() {
        releaseAll();
        row.removeAllViews();
        modifierTiles.clear();
        MLUi.Tile hide = add("收起", 58);
        hide.setNormalColor(MLUi.ACCENT);
        hide.setOnClickListener(v -> host.hideKeyboard());
        for (final int code : MLSettings.keyRow(getContext())) {
            String name = MLKeys.nameOf(code);
            if (name == null) {
                continue;
            }
            final MLUi.Tile t = add(name, name.length() > 2 ? 58 : 46);
            if (MLKeys.isModifier(code)) {
                t.setTag(code);
                modifierTiles.add(t);
                t.setOnClickListener(v -> {
                    if (held.remove(code)) {
                        input.key(code, false, mods());
                        t.setChosen(false);
                    }
                    else {
                        held.add(code);
                        input.key(code, true, mods());
                        t.setChosen(true);
                    }
                });
            }
            else {
                t.setOnClickListener(v -> {
                    byte m = mods();
                    input.key(code, true, m);
                    input.key(code, false, m);
                });
            }
        }
        MLUi.Tile edit = add("✎ 编辑", 72);
        edit.setOnClickListener(v -> host.editRow());
    }

    /** Lets go of the held modifiers */
    public void releaseAll() {
        for (int vk : new ArrayList<>(held)) {
            held.remove(vk);
            input.key(vk, false, mods());
        }
        for (MLUi.Tile t : modifierTiles) {
            t.setChosen(false);
        }
    }
}
