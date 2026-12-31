package com.seekstars.muselauncher;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class ChatIndexRuntimeTest {
    @Test public void bodySearchIsLiteralAndScopedByAccountProjectAndDate() {
        ChatIndex index = new ChatIndex(AndroidTestSupport.targetContext(), null);
        String url = "https://muse.ai/thread/123";
        try {
            index.insert(Arrays.asList(
                    new ChatPage.Entry(1, url, "回顾", "耳机", "回复里才出现断连 10%_off", 200),
                    new ChatPage.Entry(2, url, "回顾", "网页", "其他账号", 100),
                    new ChatPage.Entry(1, url, "旧标题", "", "", 0),
                    new ChatPage.Entry(1, "https://muse.ai/thread/456", "待验收", "", "", 0)));
            ChatIndex.Results hits = new ChatIndex.Results();
            index.lookup(hits, Collections.singleton(1L), "断连", "耳机", 150, 5);
            assertEquals(2, hits.total);
            assertEquals(1, hits.full);
            assertEquals(1, hits.rows.size());
            assertEquals("回顾", hits.rows.get(0).title);
            assertTrue(hits.rows.get(0).body.contains("断连"));
            hits = new ChatIndex.Results();
            index.lookup(hits, Collections.singleton(2L), "断连", "", 0, 5);
            assertTrue(hits.rows.isEmpty());
            hits = new ChatIndex.Results();
            index.lookup(hits, Collections.singleton(1L), "%_OFF", "", 0, 5);
            assertEquals(1, hits.rows.size());
            hits = new ChatIndex.Results();
            index.lookup(hits, Collections.singleton(1L), "", "", 201, 5);
            assertTrue(hits.rows.isEmpty());
            hits = new ChatIndex.Results();
            index.lookup(hits, Collections.singleton(1L), "耳机", "", 0, 5);
            assertEquals(1, hits.rows.size());
            hits = new ChatIndex.Results();
            index.lookup(hits, Collections.singleton(1L), "", "", 0, 1);
            assertTrue(hits.more);
        } finally {
            index.stop();
        }
    }
}
