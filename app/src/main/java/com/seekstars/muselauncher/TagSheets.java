package com.seekstars.muselauncher;

import android.app.Activity;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.ToIntFunction;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

final class TagSheets {
    private final Activity host;
    private final DrawerStyle ui;
    private final AccountsStore store;
    private final AccountTags.Filter filter;
    private final Runnable refresh;
    private final AccountTags.Filter draft = new AccountTags.Filter();

    TagSheets(Activity host, DrawerStyle ui, AccountsStore store, AccountTags.Filter filter, Runnable refresh) {
        this.host = host;
        this.ui = ui;
        this.store = store;
        this.filter = filter;
        this.refresh = refresh;
    }

    private String str(int id, Object... args) { return host.getString(id, args); }

    private boolean save() {
        boolean ok = store.save();
        if (!ok) Toast.makeText(host, R.string.toast_config_save_failed, Toast.LENGTH_SHORT).show();
        refresh.run();
        return ok;
    }

    private void choice(TextView v, boolean picked) {
        v.setTextColor(picked ? ui.blue : ui.ink);
        v.setBackground(ui.round(picked ? ui.selected : ui.chip, 10, picked ? ui.bright : 0));
        v.setSelected(picked);
    }

    private void tagGrid(DrawerSheet sheet, LinearLayout grid, Set<String> selected,
                         boolean counts, Consumer<String> toggle) {
        grid.removeAllViews();
        LinearLayout row = null;
        int i = 0;
        for (String name : store.tags().names()) {
            if (i++ % 2 == 0) {
                row = ui.row();
                row.setPadding(0, ui.dp(7), 0, 0);
                grid.addView(row);
            }
            boolean picked = selected.contains(name);
            String text = counts ? name + "  " + AccountTags.assigned(store.all(), name).size() : name;
            TextView v = sheet.action(text, ui.ink, () -> toggle.accept(name));
            v.setGravity(Gravity.CENTER_VERTICAL);
            choice(v, picked);
            v.setCompoundDrawablePadding(ui.dp(4));
            v.setCompoundDrawables(ui.icon(R.drawable.ic_drawer_tag, ui.accent(store.tags().color(name)), 16),
                    null, picked ? ui.icon(R.drawable.ic_check, ui.blue, 15) : null, null);
            LinearLayout.LayoutParams lp = ui.weight();
            if (i % 2 == 0) lp.leftMargin = ui.dp(7);
            row.addView(v, lp);
        }
        if (i % 2 == 1) row.addView(new View(ui.context), ui.weight());
        if (i == 0) grid.addView(ui.label(str(R.string.tags_empty), 13, ui.sub, false));
    }

    void filter(ToIntFunction<AccountTags.Filter> count) {
        draft.set(filter);
        DrawerSheet sheet = new DrawerSheet(host, ui, R.string.tags_filter);
        LinearLayout modes = ui.row(), grid = ui.column();
        sheet.body.addView(modes);
        sheet.body.addView(grid);
        TextView untagged = sheet.action("", ui.ink, () -> {});
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        lp.topMargin = ui.dp(10);
        sheet.body.addView(untagged, lp);
        TextView any = sheet.action(str(R.string.tags_any), ui.ink, () -> {});
        TextView all = sheet.action(str(R.string.tags_all), ui.ink, () -> {});
        modes.addView(any, ui.weight());
        LinearLayout.LayoutParams right = ui.weight();
        right.leftMargin = ui.dp(6);
        modes.addView(all, right);
        TextView clear = sheet.button(R.string.shared_btn_clear, false, draft::clear);
        TextView apply = sheet.button(R.string.tags_save, true, () -> {
            filter.set(draft);
            sheet.dialog.dismiss();
            refresh.run();
        });
        Runnable draw = new Runnable() {
            @Override public void run() {
                draft.selected.retainAll(store.tags().names());
                choice(any, !draft.all);
                choice(all, draft.all);
                tagGrid(sheet, grid, draft.selected, true, name -> {
                    draft.untagged = false;
                    if (!draft.selected.add(name)) draft.selected.remove(name);
                    run();
                });
                int empty = 0;
                for (Account a : store.all()) if (a.tags.isEmpty()) empty++;
                untagged.setText(str(R.string.tags_none) + "  " + empty);
                choice(untagged, draft.untagged);
                apply.setText(str(R.string.tags_view, count.applyAsInt(draft)));
            }
        };
        any.setOnClickListener(v -> { draft.all = false; draw.run(); });
        all.setOnClickListener(v -> { draft.all = true; draw.run(); });
        untagged.setOnClickListener(v -> {
            draft.selected.clear();
            draft.untagged = !draft.untagged;
            draw.run();
        });
        clear.setOnClickListener(v -> { draft.clear(); draw.run(); });
        sheet.header.addView(sheet.action(str(R.string.tags_manage), ui.blue, () -> manage(draw)), 1);
        draw.run();
        sheet.show();
    }

    void editAccount(long id) {
        Account a = store.findById(id);
        if (a == null) return;
        pickAccount(a, new LinkedHashSet<>(a.tags), picked -> {
            Account target = store.findById(id);
            if (target == null) return false;
            target.tags = new ArrayList<>(picked);
            return save();
        });
    }

    void pickAccount(Account a, Set<String> picked, java.util.function.Predicate<Set<String>> apply) {
        DrawerSheet sheet = new DrawerSheet(host, ui, R.string.tags_account);
        LinearLayout profile = ui.row();
        profile.addView(ui.tile(AvatarTile.create(ui.context, ui.dp(32), 16, a), false));
        profile.addView(ui.label("   " + a.name, 15, ui.text, true), ui.weight());
        sheet.body.addView(profile);
        LinearLayout grid = ui.column();
        sheet.body.addView(grid);
        Runnable draw = new Runnable() {
            @Override public void run() {
                tagGrid(sheet, grid, picked, false, name -> {
                    if (!picked.add(name)) picked.remove(name);
                    run();
                });
            }
        };
        draw.run();
        sheet.body.addView(sheet.action("＋ " + str(R.string.tags_new), ui.blue,
                () -> editor(null, name -> { picked.add(name); draw.run(); })));
        sheet.button(R.string.shared_btn_clear, false, () -> { picked.clear(); draw.run(); });
        sheet.button(R.string.tags_save, true, () -> {
            picked.retainAll(store.tags().names());
            if (apply.test(picked)) sheet.dialog.dismiss();
        });
        sheet.show();
    }

    private void manage(Runnable onClose) {
        DrawerSheet sheet = new DrawerSheet(host, ui, R.string.tags_manage);
        Runnable draw = new Runnable() {
            @Override public void run() {
                sheet.body.removeAllViews();
                int n = store.tags().names().size();
                sheet.note(n == 0 ? str(R.string.tags_empty) : str(R.string.tags_total, n));
                for (String name : store.tags().names()) {
                    LinearLayout row = ui.row();
                    TextView label = ui.label(name, 14, ui.ink, true);
                    ui.leading(label, R.drawable.ic_drawer_tag, ui.accent(store.tags().color(name)), 17);
                    row.addView(label, ui.weight());
                    String count = str(R.string.tags_count, AccountTags.assigned(store.all(), name).size());
                    row.addView(sheet.action(count + "  ›", ui.blue, () -> batch(name, this)));
                    TextView edit = sheet.action("", ui.sub, () -> editor(name, ignored -> run()));
                    edit.setContentDescription(str(R.string.tags_edit) + " " + name);
                    ui.leading(edit, R.drawable.ic_drawer_pencil, ui.sub, 17);
                    row.addView(edit, ui.dp(38), ui.dp(46));
                    sheet.body.addView(row);
                    ui.divider(sheet.body);
                }
            }
        };
        draw.run();
        sheet.button(R.string.tags_new, true, () -> editor(null, ignored -> draw.run()));
        sheet.dialog.setOnDismissListener(ignored -> onClose.run());
        sheet.show();
    }

    private void batch(String name, Runnable done) {
        DrawerSheet sheet = new DrawerSheet(host, ui, R.string.tags_batch);
        Set<Long> ids = AccountTags.assigned(store.all(), name);
        Runnable draw = new Runnable() {
            @Override public void run() {
                sheet.body.removeAllViews();
                sheet.note(name + "  ·  " + str(R.string.tags_count, ids.size()));
                for (Account a : store.all()) {
                    LinearLayout row = ui.row();
                    row.addView(ui.tile(AvatarTile.create(ui.context, ui.dp(29), 14, a), false));
                    TextView v = sheet.action("  " + a.name, ui.ink, () -> {});
                    v.setGravity(Gravity.CENTER_VERTICAL);
                    v.setClickable(false);
                    if (ids.contains(a.id)) v.setCompoundDrawables(null, null,
                            ui.icon(R.drawable.ic_check, ui.blue, 18), null);
                    row.addView(v, ui.weight());
                    row.setOnClickListener(ignored -> {
                        if (!ids.add(a.id)) ids.remove(a.id);
                        run();
                    });
                    sheet.body.addView(row);
                }
            }
        };
        draw.run();
        sheet.header.addView(sheet.action(str(R.string.tags_select_all), ui.blue, () -> {
            for (Account a : store.all()) ids.add(a.id);
            draw.run();
        }), 1);
        sheet.button(R.string.shared_btn_clear, false, () -> { ids.clear(); draw.run(); });
        sheet.button(R.string.tags_save, true, () -> {
            store.tags().assign(store.all(), name, ids);
            if (save()) { sheet.dialog.dismiss(); done.run(); }
        });
        sheet.show();
    }

    private void editor(String old, Consumer<String> done) {
        DrawerSheet sheet = new DrawerSheet(host, ui, old == null ? R.string.tags_new : R.string.tags_edit);
        EditText name = new EditText(host);
        name.setInputType(InputType.TYPE_CLASS_TEXT);
        name.setSingleLine(true);
        name.setText(old);
        name.setHint(R.string.tags_hint);
        name.setHintTextColor(ui.sub);
        name.setTextColor(ui.text);
        name.setTextSize(15);
        name.setPadding(ui.dp(12), ui.dp(12), ui.dp(12), ui.dp(12));
        name.setBackground(ui.round(ui.chip, 10, 0));
        sheet.body.addView(name);
        sheet.note(str(R.string.tags_color));
        LinearLayout palette = ui.row();
        sheet.body.addView(palette);
        int[] color = {old == null ? store.tags().names().size() % AccountTags.COLORS : store.tags().color(old)};
        Runnable mark = () -> {
            for (int i = 0; i < palette.getChildCount(); i++) {
                TextView v = (TextView) palette.getChildAt(i);
                v.setText(color[0] == i ? "✓" : "");
                v.setSelected(color[0] == i);
            }
        };
        for (int i = 0; i < AccountTags.COLORS; i++) {
            int index = i;
            TextView swatch = sheet.action("", 0xff162336, () -> { color[0] = index; mark.run(); });
            swatch.setTextColor(ui.bright == 0xff2861db ? 0xffffffff : 0xff162336);
            swatch.setContentDescription(str(R.string.tags_color) + " " + (i + 1));
            swatch.setBackground(ui.round(ui.accent(i), 12, 0));
            LinearLayout.LayoutParams lp = ui.weight();
            if (i > 0) lp.leftMargin = ui.dp(6);
            palette.addView(swatch, lp);
        }
        mark.run();
        if (old != null) {
            int n = AccountTags.assigned(store.all(), old).size();
            sheet.note(str(R.string.tags_impact, n));
            sheet.button(R.string.tags_delete, false, () -> {
                DrawerSheet ask = new DrawerSheet(host, ui, R.string.tags_delete);
                ask.note(str(R.string.tags_confirm, old, n));
                ask.button(R.string.btn_cancel, false, ask.dialog::dismiss);
                ask.button(R.string.btn_delete, true, () -> {
                    store.tags().remove(store.all(), old);
                    if (save()) {
                        ask.dialog.dismiss();
                        sheet.dialog.dismiss();
                        done.accept(null);
                    }
                }).setBackground(ui.round(0xffbc3849, 11, 0));
                ask.show();
            }).setTextColor(ui.danger);
        }
        sheet.button(R.string.tags_save, true, () -> {
            String value = name.getText().toString().trim();
            if (!AccountTags.valid(value)) { name.setError(str(R.string.tags_invalid)); return; }
            if (!store.tags().update(store.all(), old, value, color[0])) {
                name.setError(str(R.string.tags_duplicate));
                return;
            }
            if (old != null && filter.selected.remove(old)) filter.selected.add(value);
            if (old != null && draft.selected.remove(old)) draft.selected.add(value);
            if (save()) { sheet.dialog.dismiss(); done.accept(value); }
        });
        sheet.show();
    }
}
