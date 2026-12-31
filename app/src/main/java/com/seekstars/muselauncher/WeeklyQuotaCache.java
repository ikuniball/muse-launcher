package com.seekstars.muselauncher;

import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;

/** Display-only snapshots, keyed by WebView profile. Never used to select an account or authorize spending. */
final class WeeklyQuotaCache {
    private static final long WEEK_MS = 7 * 86_400_000L;
    static final class Snapshot {
        static final Snapshot UNKNOWN = new Snapshot(-1, 0, 0);
        final int remaining;
        final long resetAt;
        final long expiresAt;

        Snapshot(int remaining, long resetAt, long expiresAt) {
            this.remaining = remaining;
            this.resetAt = resetAt;
            this.expiresAt = expiresAt;
        }
    }

    private final KeyValueStore prefs;

    WeeklyQuotaCache(KeyValueStore prefs) {
        this.prefs = prefs;
    }

    void record(long id, int remaining, long resetAt, long now) {
        if (resetAt > 0 && resetAt <= now) return;
        if (remaining < 0 || remaining > 100) {
            // A partial response can supply a countdown, but must not replace a usable percentage.
            long checked = prefs.getLong(id + ".checked", 0);
            long previousReset = prefs.getLong(id + ".reset", 0);
            if (resetAt <= now || checked == -1 || (checked > 0
                    && expiry(checked, previousReset) > now && prefs.getLong(id + ".remaining", -1) >= 0)) return;
            remaining = -1;
        }
        write(id, remaining, resetAt, now);
    }

    private void write(long id, int remaining, long resetAt, long now) {
        String key = id + ".";
        Map<String, Object> values = new HashMap<>();
        values.put(key + "remaining", (long) remaining);
        // A percentage-only update must not turn a legacy date estimate into an exact time.
        if (resetAt > 0 || now == -1 || prefs.getLong(key + "reset", 0) <= now) {
            values.put(key + "reset", resetAt);
            values.put(key + "resetConfirmed", resetAt > 0);
        }
        values.put(key + "checked", now);
        prefs.putAll(values);
    }

    void forget(long id) {
        // A prior pool snapshot must not reappear if a different user signs into this profile.
        if (prefs.getLong(id + ".checked", 0) != -1) write(id, -1, 0, -1);
    }

    private static long expiry(long checked, long reset) {
        return reset > 0 ? reset : checked + WEEK_MS;
    }

    private static boolean isEndOfDay(long reset) {
        return reset % 60_000L == 59_000L && Instant.ofEpochMilli(reset)
                .atZone(ZoneId.systemDefault()).toLocalTime().equals(LocalTime.of(23, 59, 59));
    }

    Snapshot read(Account account, MergedPoolStore.PoolMemberStats member, long now) {
        if (!account.logged) return Snapshot.UNKNOWN;
        String key = account.id + ".";
        long checked = prefs.getLong(key + "checked", 0);
        if (checked == -1) return Snapshot.UNKNOWN;
        long cachedReset = prefs.getLong(key + "reset", 0);
        long reset = cachedReset;
        int remaining = (int) prefs.getLong(key + "remaining", -1);
        if (member != null && member.quotaCheckedAtMs > checked) {
            int candidate = MergedPoolBridgeHelper.remainingWeeklyQuota(member.weeklyPercentUsed,
                    member.weeklyQuotaStatus, member.weeklyResetAtMs, now);
            if (candidate >= 0 || (remaining < 0 && member.weeklyResetAtMs > now)) {
                checked = member.quotaCheckedAtMs;
                if (member.weeklyResetAtMs > 0 || reset <= checked) reset = member.weeklyResetAtMs;
                remaining = candidate;
            }
        }
        long expiry = expiry(checked, reset);
        if (checked <= 0 || expiry <= now) return Snapshot.UNKNOWN;
        // Older versions guessed 23:59:59 local time for month/day labels. Keep the
        // old expiry for the ring, but only show that time once a new probe confirms it.
        if (isEndOfDay(reset) && (reset != cachedReset || !prefs.getBoolean(key + "resetConfirmed", false))) {
            reset = 0;
        }
        return new Snapshot(remaining, reset, expiry);
    }
}
