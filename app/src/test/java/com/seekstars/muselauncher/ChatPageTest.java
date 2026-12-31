package com.seekstars.muselauncher;

import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;

public class ChatPageTest {
    @Test public void topFrameAndHistoryAreScopedToProfile() {
        String json = """
            {"url":"https://muse.ai/thread/1","title":"项目回顾","project":"耳机","body":"自动配对失败",
             "links":[{"title":"历史","url":"https://muse.ai/chat/ABC-123/?secret=1#fragment"},
             {"title":"外部","url":"https://muse.ai.example.org/thread/1"},
             {"title":"草稿","url":"https://muse.ai/thread/new"},
             {"title":"跳转","url":"https://muse.ai/chat/../login"}]}
            """;
        List<ChatPage.Entry> page = ChatPage.parse(23, "https://muse.ai/thread/1?x=y", json, 100);
        assertEquals(2, page.size());
        assertEquals(23, page.get(0).id);
        assertEquals("自动配对失败", page.get(0).body);
        assertEquals("耳机", page.get(0).project);
        assertEquals(100, page.get(0).seen);
        assertEquals("https://muse.ai/chat/ABC-123", page.get(1).link);
        assertEquals(0, page.get(1).seen);
        assertEquals(1, ChatPage.parse(23, "https://muse.ai/chat/2", json, 101).size());
        assertTrue(ChatPage.parse(1, "", "null", 101).isEmpty());
    }

    @Test public void sessionAndLoginPage() {
        assertTrue(ChatPage.hasSession("flag=xyz; hatch_sess=abc=; theme=dark"));
        assertFalse(ChatPage.hasSession("test_hatch_sess=123"));
        assertFalse(ChatPage.hasSession("hatch_sess=; flag=yes"));
        assertFalse(ChatPage.hasSession(null));
        assertTrue(ChatPage.loginPage("https://muse.ai/auth/login?next=/"));
        assertFalse(ChatPage.loginPage("https://muse.ai/thread/login"));
    }
}
