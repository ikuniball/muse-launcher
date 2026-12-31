package com.seekstars.muselauncher;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Read only the top-level Muse document. The JS bridge carries change signals, never chat data. */
final class ChatPage {
    static String url(String value) {
        String path = MuseUrlHelper.resumableChat(value);
        return path != null && path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
    }

    static boolean hasSession(String cookies) {
        if (cookies != null) for (String raw : cookies.split(";")) {
            String cookie = raw.trim();
            if (cookie.startsWith("hatch_sess=")) {
                String value = cookie.substring("hatch_sess=".length()).trim();
                if (!value.isEmpty() && !"deleted".equalsIgnoreCase(value) && !"null".equals(value)) return true;
            }
        }
        return false;
    }

    static boolean loginPage(String url) {
        return url != null && url.matches("https://muse\\.ai/(?:auth/)?(?:login|sign-in|signin)(?:[/?#].*)?");
    }

    static final class Entry {
        final long id, seen;
        final String link, title, project, body;

        Entry(long id, String link, String title, String project, String body, long seen) {
            this.id = id;
            this.link = url(link);
            this.title = title == null ? "" : title.trim();
            this.project = project;
            this.body = body;
            this.seen = seen;
        }
    }

    static List<Entry> parse(long id, String expected, String json, long now) {
        List<Entry> result = new ArrayList<>();
        if (json == null || json.length() > 1_500_000) return result;
        try {
            JSONObject page = new JSONObject(json);
            String current = url(expected);
            if (current != null && current.equals(url(page.optString("url")))) {
                String title = page.optString("title").trim();
                String body = page.optString("body").trim();
                if (!body.isEmpty() || !title.isEmpty())
                    result.add(new Entry(id, current, title, page.optString("project"), body, now));
            }
            JSONArray links = page.optJSONArray("links");
            if (links != null) for (int i = 0; i < Math.min(links.length(), 300); i++) {
                JSONObject item = links.optJSONObject(i);
                if (item == null) continue;
                String link = url(item.optString("url"));
                String name = item.optString("title").trim();
                if (link != null && !name.isEmpty())
                    result.add(new Entry(id, link, name, "", "", 0));
            }
        } catch (org.json.JSONException ignored) {
            // No document during navigation.
        }
        return result;
    }

    static final String READ = """
        (() => {
          if (location.origin !== 'https://muse.ai' || !document.body) return null;
          const msg = '[data-message-item="true"],[data-message-author-role],[data-message-role="user"],[data-message-role="assistant"]';
          const trigger = '[data-testid="hatch-chat-switcher-trigger"]';
          const link = 'a[href*="/thread/"],a[href*="/chat/"]';
          const tab = '[data-pel-click="space_tab_click"]';
          const ignore = '#__muse_merged_history__,#__muse_stitched_history__,[contenteditable="true"],form,textarea,[aria-hidden="true"],[data-testid="hatch-chat-typing-indicator"]';
          if (!window.__museChatObserver) {
            let timer;
            const watch = [msg,trigger,link,tab].join(',');
            window.__museChatObserver = new MutationObserver(records => {
              if (document.hidden || !records.some(r =>
                  (r.target.nodeType === 1 ? r.target : r.target.parentElement)?.closest(watch) ||
                  [...r.addedNodes].some(n => n.nodeType === 1 && (n.matches(watch) || n.querySelector(watch))))) return;
              clearTimeout(timer);
              timer = setTimeout(() => window.MuseTask?.onChatChanged?.(), 700);
            });
            window.__museChatObserver.observe(document.body, {subtree:true,childList:true,characterData:true});
          }
          // A stale session cookie can survive a redirect to a sign-in form on the homepage.
          const signIn = document.querySelector('form[action*="/login"] input,form input[autocomplete="current-password"],[data-testid="login-form"],[data-testid="sign-in-form"]');
          if (signIn && signIn.getClientRects().length && !document.querySelector(msg)) return false;
          const clean = s => (s || '').replace(/\\s+/g,' ').trim();
          const links = [], seen = new Set();
          for (const a of document.querySelectorAll(link)) {
            if (a.closest(ignore + ',' + msg) || a.origin !== location.origin || seen.has(a.pathname)) continue;
            const title = clean(a.innerText || a.textContent || a.title);
            if (!title) continue;
            seen.add(a.pathname);
            links.push({url:a.origin+a.pathname,title:title.slice(0,180)});
            if (links.length >= 300) break;
          }
          const url = location.origin + location.pathname;
          if (!/^\\/(thread|chat)\\/(?!new\\/?$)[\\w-]+\\/?$/.test(location.pathname)) return {links};
          const root = document.querySelector('[role="log"],.hatch-chat-scrollbar') ||
                       document.querySelector('main,[role="main"]') || document.body;
          let turns = [], length = 0;
          for (const node of root.querySelectorAll(msg)) {
            if (node.closest(ignore) || node.parentElement?.closest(msg)) continue;
            const role = node.dataset.messageRole || node.dataset.messageAuthorRole;
            if (role && role !== 'user' && role !== 'assistant') continue;
            const copy = node.cloneNode(true);
            copy.querySelectorAll(ignore + ',button,script,style,input,select,[role="toolbar"]').forEach(n=>n.remove());
            const text = clean(copy.textContent);
            if (text) { turns.push(text); length += text.length; }
            if (length >= 250000) break;
          }
          const triggerTitle = clean(document.querySelector(trigger)?.innerText?.replace(/打开聊天和旁聊|努力工作中/g,''));
          const title = (!/^(Muse|聊天|Chat|New chat|新聊天)$/i.test(triggerTitle) && triggerTitle) ||
              links.find(l=>l.url === url)?.title || turns[0]?.slice(0,48) || '';
          const active = [...document.querySelectorAll(tab)].filter(t => t.matches(
              '[aria-selected="true"],[aria-current="page"],[data-state="active"],[data-active="true"]'));
          const project = active.length === 1 ? clean(active[0].getAttribute('aria-label')) : '';
          return {url,title:title.slice(0,180),project:project.slice(0,160),body:turns.join('\\n').slice(0,250000),links};
        })()
        """;
}
