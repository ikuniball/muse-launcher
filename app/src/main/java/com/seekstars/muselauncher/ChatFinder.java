package com.seekstars.muselauncher;

import android.app.Activity;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Calendar;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.function.BiConsumer;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** An independent drawer page. Searching never switches a WebView or its proxy. */
final class ChatFinder {
    private final Activity host;
    private final DrawerStyle ui;
    private final AccountsStore store;
    private final ChatIndex index;
    private final BiConsumer<Long, String> open;
    private final Runnable scan;
    private final EditText query;
    private final ScrollView scroll;
    private final LinearLayout projects, periods, list;
    private final TextView coverage;
    private final Runnable lookup = this::search;
    private String project = "";
    private int days, revision, limit = 30;
    private boolean closed;
    private DrawerSheet history;
    private ChatIndex.Results results = new ChatIndex.Results();
    final LinearLayout panel;

    ChatFinder(Activity host, DrawerStyle ui, AccountsStore store, ChatIndex index,
               BiConsumer<Long, String> open, Runnable scan, Runnable back) {
        this.host = host;
        this.ui = ui;
        this.store = store;
        this.index = index;
        this.open = open;
        this.scan = scan;
        panel = ui.column();
        panel.setBackgroundColor(ui.bg);
        panel.setPadding(ui.dp(10), ui.dp(12), ui.dp(10), 0);
        LinearLayout top = ui.row();
        TextView arrow = ui.label("", 14, ui.text, true);
        ui.leading(arrow, R.drawable.ic_chevron_left, ui.text, 24);
        arrow.setContentDescription(str(R.string.drawer_title));
        arrow.setOnClickListener(v -> back.run());
        top.addView(arrow, ui.dp(35), ui.dp(44));
        LinearLayout heading = ui.column();
        heading.addView(ui.label(str(R.string.chat_find), 17, ui.text, true));
        heading.addView(ui.label(str(R.string.chat_all_accounts), 11, ui.sub, false));
        top.addView(heading, ui.weight());
        TextView check = pill(str(R.string.chat_scan), true, this::history);
        top.addView(check);
        top.setPadding(0, 0, 0, ui.dp(10));
        panel.addView(top);
        query = new EditText(host);
        query.setHint(R.string.chat_search);
        query.setSingleLine(true);
        query.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        query.setTextSize(12.5f);
        query.setTextColor(ui.text);
        query.setHintTextColor(ui.sub);
        query.setBackground(ui.round(ui.card, 12, ui.edge));
        ui.leading(query, R.drawable.ic_search, ui.sub, 16);
        query.setPadding(ui.dp(10), ui.dp(10), ui.dp(10), ui.dp(10));
        query.setMinHeight(ui.dp(41));
        query.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) { reset(); }
        });
        panel.addView(query);
        projects = strip();
        periods = strip();
        coverage = ui.label("", 11, ui.sub, false);
        coverage.setPadding(ui.dp(3), ui.dp(10), 0, ui.dp(8));
        panel.addView(coverage);
        scroll = new ScrollView(host);
        list = ui.column();
        scroll.addView(list, MATCH_PARENT, WRAP_CONTENT);
        panel.addView(scroll, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));
    }

    private String str(int id, Object... args) { return host.getString(id, args); }

    private LinearLayout strip() {
        HorizontalScrollView strip = new HorizontalScrollView(host);
        strip.setHorizontalScrollBarEnabled(false);
        LinearLayout row = ui.row();
        strip.addView(row, WRAP_CONTENT, WRAP_CONTENT);
        panel.addView(strip, MATCH_PARENT, WRAP_CONTENT);
        return row;
    }

    private TextView pill(String name, boolean selected, Runnable click) {
        TextView v = ui.label(name, 11.5f, selected ? ui.blue : ui.ink, selected);
        v.setGravity(Gravity.CENTER);
        v.setBackground(ui.round(selected ? ui.selected : ui.card, 10, selected ? 0 : ui.edge));
        v.setPadding(ui.dp(9), ui.dp(5), ui.dp(9), ui.dp(5));
        v.setMinHeight(ui.dp(32));
        v.setOnClickListener(ignored -> click.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT);
        lp.rightMargin = ui.dp(4);
        lp.topMargin = ui.dp(6);
        v.setLayoutParams(lp);
        return v;
    }

    private void reset() {
        limit = 30;
        scroll.scrollTo(0, 0);
        refresh();
    }

    void refresh() {
        if (closed) return;
        revision++;
        panel.removeCallbacks(lookup);
        panel.postDelayed(lookup, 150);
    }

    void start(String initial) {
        query.setText(initial);
        query.setSelection(initial.length());
        search();
    }

    void close() {
        closed = true;
        panel.removeCallbacks(lookup);
        if (history != null) history.dialog.dismiss();
        host.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(query.getWindowToken(), 0);
    }

    private long since() {
        if (days == 0) return 0L;
        Calendar start = Calendar.getInstance();
        start.add(Calendar.DAY_OF_YEAR, 1 - days);
        start.set(Calendar.HOUR_OF_DAY, 0);
        start.set(Calendar.MINUTE, 0);
        start.set(Calendar.SECOND, 0);
        start.set(Calendar.MILLISECOND, 0);
        return start.getTimeInMillis();
    }

    private void search() {
        panel.removeCallbacks(lookup);
        int token = ++revision;
        Set<Long> ids = new LinkedHashSet<>();
        for (Account a : store.all()) if (a.logged) ids.add(a.id);
        String key = query.getText().toString().trim();
        index.search(ids, key, project, since(), limit, hits -> {
            if (closed || token != revision) return;
            results = hits;
            if (!project.isEmpty() && !hits.projects.contains(project)) {
                project = "";
                reset();
                return;
            }
            filters();
            coverage.setText(hits.failed ? str(R.string.chat_error) : str(R.string.chat_local, hits.total, hits.full));
            list.removeAllViews();
            for (ChatPage.Entry e : hits.rows) {
                Account a = store.findById(e.id);
                if (a != null && a.logged && e.link != null) result(a, e, key);
            }
            if (hits.more) list.addView(pill(str(R.string.chat_more), true, () -> {
                limit += 30;
                search();
            }));
            if (hits.rows.isEmpty()) {
                TextView empty = ui.label(str(hits.total == 0 ? R.string.chat_guide : R.string.chat_empty),
                        13, ui.sub, false);
                empty.setGravity(Gravity.CENTER);
                empty.setPadding(ui.dp(12), ui.dp(26), ui.dp(12), ui.dp(12));
                list.addView(empty);
                list.addView(pill(str(R.string.chat_scan), true, this::history), MATCH_PARENT, ui.dp(42));
            }
            if (history != null) drawHistory();
        });
    }

    private void filters() {
        projects.removeAllViews();
        projects.addView(pill(str(R.string.chat_projects), project.isEmpty(), () -> {
            project = "";
            reset();
        }));
        for (String name : results.projects) projects.addView(pill(name, name.equals(project), () -> {
            project = name;
            reset();
        }));
        periods.removeAllViews();
        int[] values = {0, 1, 7, 30};
        int[] names = {R.string.chat_anytime, R.string.chat_today, R.string.chat_week, R.string.chat_month};
        for (int i = 0; i < values.length; i++) {
            int n = values[i];
            periods.addView(pill(str(names[i]), days == n, () -> {
                days = n;
                reset();
            }));
        }
    }

    private CharSequence highlight(String text, String key) {
        if (key.isEmpty()) return text;
        SpannableString out = new SpannableString(text);
        for (int i = 0; i <= text.length() - key.length(); i++) {
            if (!text.regionMatches(true, i, key, 0, key.length())) continue;
            out.setSpan(new ForegroundColorSpan(ui.blue), i, i + key.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            out.setSpan(new StyleSpan(Typeface.BOLD), i, i + key.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            i += key.length() - 1;
        }
        return out;
    }

    private void result(Account account, ChatPage.Entry hit, String key) {
        LinearLayout card = ui.column();
        card.setBackground(ui.round(ui.card, 13, ui.edge));
        card.setPadding(ui.dp(11), ui.dp(10), ui.dp(11), ui.dp(10));
        String title = hit.title.isEmpty() ? str(R.string.chat_unknown) : hit.title;
        card.addView(ui.label(highlight(title, key), 14, ui.text, true));
        TextView snippet = ui.label(hit.body.isEmpty() ? str(R.string.chat_card_title)
                : highlight(hit.body.replace('\n', ' '), key), 12, ui.sub, false);
        snippet.setPadding(0, ui.dp(4), 0, ui.dp(4));
        card.addView(snippet);
        DrawerStyle.Flow meta = new DrawerStyle.Flow(ui.context);
        if (!hit.project.isEmpty())
            meta.addView(ui.chip(highlight(hit.project, key), R.drawable.ic_drawer_folder, ui.sub));
        meta.addView(ui.label(account.name, 11, ui.sub, true));
        if (hit.seen > 0)
            meta.addView(ui.label(new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
                    .format(new java.util.Date(hit.seen)), 10.5f, ui.sub, false));
        card.addView(meta);
        card.setOnClickListener(v -> open.accept(hit.id, hit.link));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        lp.bottomMargin = ui.dp(7);
        list.addView(card, lp);
    }

    private void history() {
        history = new DrawerSheet(host, ui, R.string.chat_scan);
        history.dialog.setOnDismissListener(ignored -> history = null);
        history.button(R.string.chat_refresh, true, () -> {
            scan.run();
            refresh();
        });
        history.button(R.string.tags_done, false, history.dialog::dismiss);
        drawHistory();
        history.show();
        scan.run();
    }

    private void drawHistory() {
        DrawerSheet sheet = history;
        sheet.body.removeAllViews();
        sheet.note(str(R.string.chat_scope));
        for (Account a : store.all()) {
            LinearLayout row = ui.row();
            row.addView(ui.tile(AvatarTile.create(ui.context, ui.dp(30), 15, a), false));
            TextView title = ui.label("  " + a.name, 13, ui.text, true);
            title.setMinHeight(ui.dp(44));
            row.addView(title, ui.weight());
            int n = results.counts.getOrDefault(a.id, 0);
            row.addView(ui.label((!a.logged ? str(R.string.chat_signed_out)
                    : n == 0 ? str(R.string.chat_pending) : String.valueOf(n)) + "   ›", 12, ui.blue, false));
            if (!a.logged) DrawerStyle.dim(row);
            row.setOnClickListener(v -> {
                sheet.dialog.dismiss();
                open.accept(a.id, null);
            });
            sheet.body.addView(row);
        }
        sheet.body.addView(sheet.action(str(R.string.chat_clear), ui.danger, () -> {
            DrawerSheet ask = new DrawerSheet(host, ui, R.string.chat_clear);
            ask.note(str(R.string.chat_clear_confirm));
            ask.button(R.string.btn_cancel, false, ask.dialog::dismiss);
            ask.button(R.string.shared_btn_clear, true, () -> {
                ask.dialog.dismiss();
                sheet.dialog.dismiss();
                index.clear(this::reset);
            }).setBackground(ui.round(0xffbc3849, 11, 0));
            ask.show();
        }));
    }
}
