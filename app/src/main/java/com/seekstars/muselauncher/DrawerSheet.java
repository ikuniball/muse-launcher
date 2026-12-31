package com.seekstars.muselauncher;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** Scrollable bottom dialog with actions kept above the keyboard. */
final class DrawerSheet {
    final Dialog dialog;
    final LinearLayout header, body, actions;
    private final DrawerStyle ui;
    private final LinearLayout panel;

    DrawerSheet(Activity activity, DrawerStyle ui, int title) {
        this.ui = ui;
        dialog = new Dialog(activity, android.R.style.Theme_Material_Dialog_NoActionBar);
        Window w = dialog.getWindow();
        w.setGravity(Gravity.BOTTOM);
        w.setBackgroundDrawable(new ColorDrawable(0));
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        panel = ui.column();
        panel.setBackground(ui.round(ui.card, 20, 0));
        panel.setPadding(ui.dp(18), ui.dp(10), ui.dp(18), ui.dp(16));
        header = ui.row();
        header.addView(ui.label(activity.getString(title), 17, ui.text, true), ui.weight());
        TextView close = action("×", ui.sub, dialog::dismiss);
        close.setTextSize(22);
        close.setContentDescription(activity.getString(R.string.tags_close));
        header.addView(close, ui.dp(40), ui.dp(44));
        panel.addView(header);
        ScrollView scroll = new ScrollView(activity);
        body = ui.column();
        scroll.addView(body, MATCH_PARENT, WRAP_CONTENT);
        panel.addView(scroll, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, 1));
        actions = ui.row();
        actions.setPadding(0, ui.dp(10), 0, 0);
        panel.addView(actions);
        dialog.setContentView(panel);
    }

    void show() {
        dialog.show();
        dialog.getWindow().setLayout(Math.min(ui.dp(520),
                ui.context.getResources().getDisplayMetrics().widthPixels), WRAP_CONTENT);
    }

    TextView action(String text, int color, Runnable click) {
        TextView v = ui.label(text, 13, color, true);
        v.setGravity(Gravity.CENTER);
        v.setMinHeight(ui.dp(42));
        v.setPadding(ui.dp(6), ui.dp(5), ui.dp(6), ui.dp(5));
        v.setOnClickListener(ignored -> click.run());
        return v;
    }

    TextView note(String text) {
        TextView v = ui.label(text, 13, ui.sub, false);
        v.setPadding(0, ui.dp(6), 0, ui.dp(10));
        v.setLineSpacing(ui.dp(2), 1f);
        body.addView(v);
        return v;
    }

    TextView button(int id, boolean primary, Runnable click) {
        TextView v = action(ui.context.getString(id), primary ? 0xffffffff : ui.ink, click);
        v.setBackground(ui.round(primary ? 0xff2861db : ui.chip, 11, 0));
        LinearLayout.LayoutParams lp = ui.weight();
        if (actions.getChildCount() > 0) lp.leftMargin = ui.dp(8);
        if (primary) lp.weight = 1.45f;
        actions.addView(v, lp);
        return v;
    }
}
