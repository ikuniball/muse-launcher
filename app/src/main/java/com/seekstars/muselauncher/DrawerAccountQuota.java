package com.seekstars.muselauncher;

import android.content.Context;
import android.text.Layout;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** A drawer account's name, reset countdown and corresponding avatar ring. */
final class DrawerAccountQuota extends LinearLayout {
    final FrameLayout avatar;
    private final Account account;
    private final MergedPoolStore.PoolMemberStats member;
    private final TextView name;
    private final TextView countdown;
    private final WeeklyQuotaRing ring;
    private final int gap;
    private final int inlineWidth;

    DrawerAccountQuota(Context context, Account account, MergedPoolStore.PoolMemberStats member,
                       TextView name, int muted, boolean compact) {
        super(context);
        this.account = account;
        this.member = member;
        this.name = name;
        float density = getResources().getDisplayMetrics().density;
        gap = Math.round(6 * density);
        int size = Math.round((compact ? 32 : 44) * density);
        int inner = Math.round((compact ? 24 : 36) * density);
        avatar = new FrameLayout(context);
        avatar.setLayoutParams(new LayoutParams(size, size));
        ring = new WeeklyQuotaRing(context);
        avatar.addView(ring, new FrameLayout.LayoutParams(size, size));
        avatar.addView(AvatarTile.create(context, inner, compact ? 12f : 19f, account),
                new FrameLayout.LayoutParams(inner, inner, Gravity.CENTER));

        DrawerStyle style = new DrawerStyle(context);
        setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        setBaselineAligned(false);
        name.setMaxLines(1);
        name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        addView(name, style.weight());
        countdown = style.label("", 11.5f, muted, false);
        countdown.setFontFeatureSettings("tnum");
        style.leading(countdown, R.drawable.ic_drawer_clock, muted, 13);
        countdown.setVisibility(GONE);
        addView(countdown, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        // Use the same breakpoint across accounts and ticks, even when the time gets shorter.
        String longest = context.getString(R.string.quota_reset_hours_minutes, 23, 59);
        inlineWidth = (int) Math.ceil(5 * name.getTextSize() + gap
                + Layout.getDesiredWidth(longest, countdown.getPaint()))
                + countdown.getCompoundPaddingLeft() + countdown.getCompoundPaddingRight();
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        boolean wrap = countdown.getVisibility() == VISIBLE
                && MeasureSpec.getMode(widthSpec) != MeasureSpec.UNSPECIFIED
                && MeasureSpec.getSize(widthSpec) < inlineWidth;
        setOrientation(wrap ? VERTICAL : HORIZONTAL);
        LayoutParams title = (LayoutParams) name.getLayoutParams();
        title.width = wrap ? LayoutParams.MATCH_PARENT : 0;
        title.weight = wrap ? 0 : 1;
        LayoutParams lp = (LayoutParams) countdown.getLayoutParams();
        lp.setMarginStart(wrap ? 0 : gap);
        super.onMeasure(widthSpec, heightSpec);
    }

    /** Return the time until the next displayed unit changes, or MAX_VALUE if no update is due. */
    long refresh(WeeklyQuotaCache cache, long now) {
        WeeklyQuotaCache.Snapshot value = cache.read(account, member, now);
        ring.setRemaining(value.remaining);
        avatar.setContentDescription(value.remaining < 0
                ? getContext().getString(R.string.rail_quota_unknown, account.name)
                : getContext().getString(R.string.rail_quota_remaining, account.name, value.remaining));
        long left = value.resetAt - now;
        String label = formatDuration(getContext(), left);
        if (!TextUtils.equals(label, countdown.getText())) {
            countdown.setText(label);
            String description = formatReset(getContext(), left);
            countdown.setContentDescription(description);
            countdown.setTooltipText(description);
        }
        countdown.setVisibility(label.isEmpty() ? GONE : VISIBLE);
        if (left <= 0) return value.expiresAt > now ? value.expiresAt - now : Long.MAX_VALUE;
        long unit = left >= 86_400_000L ? 3_600_000L : 60_000L;
        return Math.min(left, left % unit + 1000L);
    }

    static String formatReset(Context context, long left) {
        if (left <= 0) return "";
        if (left < 60_000L) return context.getString(R.string.quota_reset_soon);
        return context.getString(R.string.quota_reset_in, formatDuration(context, left));
    }

    private static String formatDuration(Context context, long left) {
        if (left <= 0) return "";
        long minutes = left / 60_000L;
        long hours = minutes / 60;
        if (hours >= 24) return hours % 24 == 0
                ? context.getString(R.string.quota_reset_days, hours / 24)
                : context.getString(R.string.quota_reset_days_hours, hours / 24, hours % 24);
        if (hours > 0) return minutes % 60 == 0
                ? context.getString(R.string.quota_reset_hours, hours)
                : context.getString(R.string.quota_reset_hours_minutes, hours, minutes % 60);
        if (minutes > 0) return context.getString(R.string.quota_reset_minutes, minutes);
        return context.getString(R.string.quota_reset_under_minute);
    }
}
