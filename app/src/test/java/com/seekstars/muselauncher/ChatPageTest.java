package com.seekstars.muselauncher;

import org.junit.Test;
import static org.junit.Assert.*;

public class ChatPageTest {
    @Test public void sessionAndLoginPage() {
        assertTrue(ChatPage.hasSession("flag=xyz; hatch_sess=abc=; theme=dark"));
        assertFalse(ChatPage.hasSession("test_hatch_sess=123"));
        assertFalse(ChatPage.hasSession("hatch_sess=; flag=yes"));
        assertFalse(ChatPage.hasSession(null));
        assertTrue(ChatPage.loginPage("https://muse.ai/auth/login?next=/"));
        assertFalse(ChatPage.loginPage("https://muse.ai/thread/login"));
    }
}
