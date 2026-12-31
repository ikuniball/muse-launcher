package com.seekstars.muselauncher;

import android.content.Context;
import android.content.res.Configuration;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Arrays;
import java.util.Collections;
import java.util.Locale;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class DrawerAccountQuotaRuntimeTest {
    @Test public void chatBadgeShowsOnlyDigitsAndHidesInvalidQuota() throws Exception {
        AndroidTestSupport.onMain(() -> {
            Context themed = new android.view.ContextThemeWrapper(AndroidTestSupport.targetContext(),
                    R.style.Theme_MuseLauncher);
            View root = android.view.LayoutInflater.from(themed).inflate(R.layout.activity_main, null);
            ChatQuotaBadge badge = root.findViewById(R.id.chatQuotaBadge);
            badge.setPage("https://muse.ai/thread/123");
            assertEquals(View.GONE, badge.getVisibility());
            for (int remaining : new int[]{68, 0, 100}) {
                badge.setRemaining(remaining);
                assertEquals(View.VISIBLE, badge.getVisibility());
                assertEquals(Integer.toString(remaining), badge.getText().toString());
            }
            assertFalse(badge.isClickable());
            badge.setPage("https://example.org/");
            assertEquals(View.GONE, badge.getVisibility());
            badge.setPage("https://muse.ai/");
            assertEquals(View.VISIBLE, badge.getVisibility());
            badge.setRemaining(-1);
            assertEquals(View.GONE, badge.getVisibility());
            assertEquals("", badge.getText().toString());
            return null;
        });
    }

    private static Context chineseContext() {
        Context base = AndroidTestSupport.targetContext();
        Configuration config = new Configuration(base.getResources().getConfiguration());
        config.setLocale(Locale.SIMPLIFIED_CHINESE);
        config.fontScale = 1;
        return base.createConfigurationContext(config);
    }

    @Test public void countdownUsesTheLargestTwoUnitsAndHidesAtReset() {
        Context zh = chineseContext();
        assertEquals("2天3小时后重置", DrawerAccountQuota.formatReset(zh, 51 * 3_600_000L));
        assertEquals("1天后重置", DrawerAccountQuota.formatReset(zh, 86_400_000L));
        assertEquals("1小时5分钟后重置", DrawerAccountQuota.formatReset(zh, 65 * 60_000L));
        assertEquals("1小时后重置", DrawerAccountQuota.formatReset(zh, 3_600_000L));
        assertEquals("5分钟后重置", DrawerAccountQuota.formatReset(zh, 300_000));
        assertEquals("1分钟内重置", DrawerAccountQuota.formatReset(zh, 59_999));
        assertEquals("", DrawerAccountQuota.formatReset(zh, 0));
        assertEquals("", DrawerAccountQuota.formatReset(zh, -1));
    }

    private static void layout(View view, int width) {
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        view.layout(0, 0, width, view.getMeasuredHeight());
    }

    @Test public void countdownAlignsAcrossNamesAndFallsBackOnNarrowRows() throws Exception {
        AndroidTestSupport.onMain(() -> {
            Context c = chineseContext();
            DrawerStyle ui = new DrawerStyle(c);
            WeeklyQuotaCache cache = new WeeklyQuotaCache(new SharedPreferencesStore(c, "quota_row_test"));
            long now = 1_800_000_000_000L;
            long reset = now + 51 * 3_600_000L;
            for (boolean compact : new boolean[]{false, true}) {
                Account a = new Account(compact ? 2 : 1, "Long account name that needs all available space");
                a.logged = true;
                cache.record(a.id, compact ? 0 : 93, reset, now);
                TextView name = ui.label(a.name, 14.5f, ui.text, true);
                DrawerAccountQuota title = new DrawerAccountQuota(c, a, null, name, 0xff888888, compact);
                assertTrue(title.refresh(cache, now) > 0);
                TextView clock = (TextView) title.getChildAt(1);
                layout(title, ui.dp(204));
                assertEquals(LinearLayout.HORIZONTAL, title.getOrientation());
                assertTrue(name.getRight() < clock.getLeft());
                assertEquals(title.getWidth(), clock.getRight());
                assertEquals("2天3小时", clock.getText().toString());
                assertEquals("2天3小时后重置", clock.getContentDescription());
                name.setText("M1");
                title.refresh(cache, reset - 65 * 60_000L);
                layout(title, ui.dp(204));
                assertEquals(title.getWidth(), clock.getRight());
                assertEquals("1小时5分钟", clock.getText().toString());
                layout(title, ui.dp(140));
                assertEquals(LinearLayout.VERTICAL, title.getOrientation());
                assertTrue(clock.getTop() >= name.getBottom());
                assertEquals(name.getLeft(), clock.getLeft());
                assertTrue(title.avatar.getChildAt(0) instanceof WeeklyQuotaRing);
                assertEquals(c.getString(R.string.rail_quota_remaining, a.name, compact ? 0 : 93),
                        title.avatar.getContentDescription());
                assertEquals(View.VISIBLE, title.getChildAt(1).getVisibility());
                title.refresh(cache, reset);
                assertEquals(View.GONE, title.getChildAt(1).getVisibility());
                assertEquals(c.getString(R.string.rail_quota_unknown, a.name), title.avatar.getContentDescription());
            }
            return null;
        });
    }

    @Test public void labelsReserveOverflowSpaceAndRecoverAfterResize() throws Exception {
        AndroidTestSupport.onMain(() -> {
            DrawerStyle ui = new DrawerStyle(chineseContext());
            DrawerLabels labels = new DrawerLabels(ui);
            AccountTags tags = new AccountTags("[]", Collections.emptyList());
            labels.bind(Arrays.asList("常用", "办公", "编程", "会议", "测试"), tags, v -> {});
            TextView count = (TextView) labels.getChildAt(3);
            layout(labels, ui.dp(70));
            assertEquals("+4", count.getText().toString());
            assertTrue(count.getRight() <= labels.getWidth());
            assertTrue(labels.getChildAt(0).getRight() < count.getLeft());
            layout(labels, ui.dp(380));
            assertEquals("+2", count.getText().toString());
            assertEquals(View.VISIBLE, labels.getChildAt(2).getVisibility());
            assertTrue(labels.isClickable());

            labels.bind(Arrays.asList("A project name that will not fit in a narrow drawer", "Rise"),
                    null, v -> {});
            layout(labels, ui.dp(100));
            assertTrue(labels.isClickable());
            assertEquals("+1", count.getText().toString());
            assertTrue(count.getRight() <= labels.getWidth());
            labels.bind(Collections.singletonList("Aura"), null, v -> {});
            layout(labels, ui.dp(200));
            assertEquals(View.GONE, count.getVisibility());
            assertFalse(labels.isClickable());
            labels.bind(Collections.emptyList(), null, v -> {});
            assertEquals(View.GONE, labels.getVisibility());
            return null;
        });
    }
}
