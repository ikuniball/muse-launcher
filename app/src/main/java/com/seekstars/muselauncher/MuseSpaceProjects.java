package com.seekstars.muselauncher;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Display-only project names from each profile's own Muse web page. */
final class MuseSpaceProjects {
    private final SharedPreferences prefs;
    // A mounted recent-spaces menu can lag behind the library. Keep this guard
    // only for the lifetime of these WebViews, never persist deleted titles.
    private final Map<Long, Set<String>> staleTabs = new HashMap<>();

    MuseSpaceProjects(SharedPreferences prefs) {
        this.prefs = prefs;
    }

    private Set<String> titles(Account account) {
        if (!account.logged) return Collections.emptySet();
        String saved = prefs.getString("titles." + account.id, null);
        if (saved == null) {
            // Older builds saved only the display string. Replace it on the next successful read.
            String legacy = prefs.getString(Long.toString(account.id), "");
            return legacy.isEmpty() ? Collections.emptySet() : new LinkedHashSet<>(Arrays.asList(legacy.split("、")));
        }
        try {
            return parseTitles(new JSONArray(saved));
        } catch (JSONException ignored) {
            return Collections.emptySet();
        }
    }

    String names(Account account) {
        return String.join("、", titles(account));
    }

    boolean matches(Account account, String lowerCaseQuery) {
        for (String title : titles(account)) {
            if (title.toLowerCase(Locale.ROOT).contains(lowerCaseQuery)) return true;
        }
        return false;
    }

    void forget(long id) {
        staleTabs.remove(id);
        String legacy = Long.toString(id);
        String key = "titles." + id;
        if (prefs.contains(key) || prefs.contains(legacy)) prefs.edit().remove(key).remove(legacy).apply();
    }

    private static Set<String> parseTitles(JSONArray values) throws JSONException {
        Set<String> titles = new LinkedHashSet<>();
        for (int i = 0; i < values.length() && titles.size() < 100; i++) {
            Object value = values.get(i);
            if (value instanceof String && !((String) value).trim().isEmpty()) {
                titles.add(((String) value).trim());
            }
        }
        return titles;
    }

    boolean update(Account account, String result) {
        if (!account.logged || result == null || !result.startsWith("{") || result.length() > 65536) return false;
        try {
            JSONObject snapshot = new JSONObject(result);
            boolean library = snapshot.getBoolean("library");
            JSONArray values = snapshot.getJSONArray("titles");
            Set<String> names = parseTitles(values);
            if (names.size() != values.length()) return false;
            Set<String> previous = new LinkedHashSet<>(titles(account));
            Set<String> stale = staleTabs.computeIfAbsent(account.id, ignored -> new LinkedHashSet<>());
            if (library) {
                stale.addAll(previous);
                stale.removeAll(names);
            } else {
                // Missing from a recent list alone is not evidence of deletion.
                String removed = snapshot.optString("removed", "");
                if (names.isEmpty() && removed.isEmpty()) return false;
                if (previous.remove(removed)) stale.add(removed);
                names.removeAll(stale);
                for (String title : previous) {
                    if (names.size() >= 100) break;
                    names.add(title);
                }
            }
            while (stale.size() > 100) stale.remove(stale.iterator().next());
            String key = "titles." + account.id;
            String encoded = new JSONArray(names).toString();
            if (encoded.equals(prefs.getString(key, null))) return false;
            prefs.edit().remove(Long.toString(account.id)).putString(key, encoded).apply();
            return true;
        } catch (JSONException ignored) {
            return false;
        }
    }

    // The card button is an empty overlay. Its accessible name combines separate
    // title and activity nodes. Only read the title, never chat or status text.
    static final String READ = """
            (() => {
              if (location.origin !== 'https://muse.ai' || !document.body) return null;
              const row = '[data-pel-click="library_space_row_click"]';
              const tab = '[data-pel-click="space_tab_click"][aria-label]';
              const state = window.__museSpaceList ??= {items:[], deleteAt:0};
              if (!state.observer) {
                // The SPA can delete a space without navigating. Only signal a
                // change to Android, which re-reads the top frame after rendering.
                const selector = row + ',' + tab;
                const relevant = node => node.nodeType === 1 &&
                    (node.matches(selector) || node.querySelector(selector));
                state.observer = new MutationObserver(records => {
                  if (!records.some(r => [...r.addedNodes,...r.removedNodes].some(relevant))) return;
                  clearTimeout(state.timer);
                  state.timer = setTimeout(() => window.MuseTask?.onSpaceListChanged?.(), 250);
                });
                state.observer.observe(document.body, {childList:true, subtree:true});
                document.addEventListener('click', e => {
                  const action = e.target.closest?.('button,[role="button"],[role="menuitem"]');
                  const label = (action?.getAttribute('aria-label') || action?.textContent || '').trim();
                  const dialog = action?.closest('[role="dialog"],[role="alertdialog"],dialog');
                  const spaceAction = /空间|\\bspace\\b/i.test(label + ' ' + (dialog?.textContent || ''));
                  if (/^(?:确认)?删除(?:此?空间)?$|^delete(?: space)?$/i.test(label) &&
                      (spaceAction || state.library || Date.now() - state.deleteAt < 10000)) {
                    state.deleteAt = Date.now();
                  } else if (!/^(?:确认|确定|confirm|ok)$/i.test(label)) {
                    state.deleteAt = 0;
                  }
                }, true);
                document.addEventListener('keydown', e => {
                  if (e.key === 'Escape') state.deleteAt = 0;
                }, true);
              }
              const titles = new Set();
              const add = s => {
                const name = (s || '').replace(/\\s+/g,' ').trim();
                if (name && titles.size < 100) titles.add(name.slice(0,160));
              };
              const library = location.pathname.startsWith('/library/artifacts');
              // Deleting the active space can redirect to another chat while
              // keeping the same navigation. A filtered library is a different list.
              const sameList = library ? state.url === location.href : state.library === false;
              const before = sameList ? state.items : [];
              if (!sameList) state.deleteAt = 0;
              state.library = library;
              state.url = location.href;
              state.items = [];
              const deleting = Date.now() - state.deleteAt < 10000;
              if (library) {
                const query = new URLSearchParams(location.search);
                if (query.has('q') || query.has('search') ||
                    (query.has('view') && query.get('view') !== 'web')) return null;
                const cards = document.querySelectorAll(row);
                for (const card of cards) {
                  const ids = (card.getAttribute('aria-labelledby') || '').split(/\\s+/);
                  const title = ids.find(id => id.endsWith('-title'));
                  const name = title && document.getElementById(title)?.textContent;
                  if (!name?.trim()) return null;
                  add(name);
                }
                state.items = [...titles];
                if (titles.size < before.length) state.deleteAt = 0;
                if (titles.size) return {library,titles:state.items};
                if ((deleting && before.length === 1) ||
                    /^(?:你?还没有(?:创建)?(?:任何)?空间|暂无(?:任何)?空间|没有空间|No spaces(?: yet)?|You (?:have no|haven't created any) spaces(?: yet)?)[。.!！]?$/im.test(document.body.innerText))
                  return {library,titles:[]};
                return null;
              }
              for (const item of document.querySelectorAll(tab))
                add(item.getAttribute('aria-label'));
              state.items = [...titles];
              // Switching views or collapsing the menu also hides tabs. Only
              // accept a removal following a delete action on this list.
              const missing = before.filter(name => !titles.has(name));
              const removed = deleting && missing.length === 1 ? missing[0] : '';
              if (removed) state.deleteAt = 0;
              return titles.size || removed.length ? {library,titles:state.items,removed} : null;
            })()
            """;
}
