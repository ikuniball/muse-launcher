package com.seekstars.muselauncher;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** Private local search data. No account export or web bridge reads this database. */
final class ChatIndex extends SQLiteOpenHelper {
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean stopped;

    ChatIndex(Context context) {
        this(context, "local_chat_search.db");
    }

    ChatIndex(Context context, String name) {
        super(context.getApplicationContext(), name, null, 1);
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE chats(account INTEGER NOT NULL, url TEXT NOT NULL, title TEXT NOT NULL,"
                + " project TEXT NOT NULL, body TEXT NOT NULL, seen INTEGER NOT NULL, PRIMARY KEY(account,url))");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {}

    private void write(Runnable work, Runnable changed) {
        if (stopped) return;
        io.execute(() -> {
            try {
                work.run();
            } catch (android.database.SQLException ex) {
                // Storage may be full. Leave browsing operational.
                return;
            }
            if (changed != null) main.post(() -> { if (!stopped) changed.run(); });
        });
    }

    void forget(long account) {
        write(() -> getWritableDatabase().delete("chats", "account=?", new String[]{String.valueOf(account)}), null);
    }

    void clear(Runnable done) {
        write(() -> getWritableDatabase().delete("chats", null, null), done);
    }

    void capture(long account, String expected, String json, Runnable changed) {
        long now = System.currentTimeMillis();
        write(() -> insert(ChatPage.parse(account, expected, json, now)), changed);
    }

    void addHistory(List<ChatPage.Entry> rows, Runnable changed) {
        write(() -> insert(rows), changed);
    }

    void insert(List<ChatPage.Entry> rows) {
        if (rows.isEmpty()) return;
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            for (ChatPage.Entry e : rows) {
                if (e.link == null || (e.title.isEmpty() && e.body.isEmpty())) continue;
                db.execSQL("INSERT OR IGNORE INTO chats VALUES(?,?,?,?,?,?)",
                        new Object[]{e.id, e.link, e.title, e.project, e.body, e.seen});
                // Never lose full text, project or the visit date to a sidebar title-only hit.
                if (e.seen > 0) {
                    db.execSQL("UPDATE chats SET title=coalesce(nullif(?,''),title),"
                                    + " project=coalesce(nullif(?,''),project),"
                                    + " body=CASE WHEN instr(body,?)>0 OR ?='' THEN body ELSE ? END,"
                                    + " seen=? WHERE account=? AND url=?",
                            new Object[]{e.title, e.project, e.body, e.body, e.body, e.seen, e.id, e.link});
                } else {
                    db.execSQL("UPDATE chats SET title=? WHERE account=? AND url=? AND seen=0 AND title<>?",
                            new Object[]{e.title, e.id, e.link, e.title});
                }
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    static final class Results {
        final List<ChatPage.Entry> rows = new ArrayList<>();
        final Map<Long, Integer> counts = new HashMap<>();
        final Set<String> projects = new LinkedHashSet<>();
        int total, full;
        boolean more, failed;
    }

    void search(Set<Long> ids, String query, String project, long since, int limit, Consumer<Results> callback) {
        if (stopped) return;
        io.execute(() -> {
            Results hits = new Results();
            try {
                if (!ids.isEmpty()) lookup(hits, ids, query, project, since, limit);
            } catch (android.database.SQLException ex) {
                hits.failed = true;
            }
            main.post(() -> { if (!stopped) callback.accept(hits); });
        });
    }

    void lookup(Results hits, Set<Long> ids, String key, String project, long since, int limit) {
        SQLiteDatabase db = getReadableDatabase();
        // IDs come only from the native list of currently authenticated accounts.
        String scope = " FROM chats WHERE account IN (" + TextUtils.join(",", ids) + ")";
        try (Cursor c = db.rawQuery("SELECT account, project, count(*), sum(body<>'')" + scope
                + " GROUP BY account, project ORDER BY max(seen) DESC", null)) {
            while (c.moveToNext()) {
                hits.counts.merge(c.getLong(0), c.getInt(2), Integer::sum);
                hits.total += c.getInt(2);
                hits.full += c.getInt(3);
                if (!c.getString(1).isEmpty()) hits.projects.add(c.getString(1));
            }
        }
        // Only bring a short context fragment across CursorWindow, even for very long threads.
        String pos = "instr(lower(body),lower(?1))";
        String sql = "SELECT account,url,title,project,seen,substr(body,max(1," + pos + "-26),100)"
                + scope + " AND seen>=?2 AND (?3='' OR project=?3)"
                + " AND (?1='' OR instr(lower(title),lower(?1))>0 OR instr(lower(project),lower(?1))>0"
                + " OR " + pos + ">0) ORDER BY seen DESC,rowid DESC LIMIT ?4";
        try (Cursor c = db.rawQuery(sql, new String[]{key, Long.toString(since), project, String.valueOf(limit + 1)})) {
            while (c.moveToNext()) {
                if (hits.rows.size() == limit) { hits.more = true; break; }
                hits.rows.add(new ChatPage.Entry(c.getLong(0), c.getString(1), c.getString(2),
                        c.getString(3), c.getString(5), c.getLong(4)));
            }
        }
    }

    void stop() {
        stopped = true;
        io.execute(this::close);
        io.shutdown();
    }
}
