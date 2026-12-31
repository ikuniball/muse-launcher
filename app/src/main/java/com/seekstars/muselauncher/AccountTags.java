package com.seekstars.muselauncher;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Names remain the account/backup format. The catalog also retains unused labels and colors. */
final class AccountTags {
    static final int COLORS = 6;
    private final LinkedHashMap<String, Integer> colors = new LinkedHashMap<>();

    AccountTags(String saved, List<Account> accounts) {
        try {
            JSONArray list = new JSONArray(saved);
            for (int i = 0; i < list.length(); i++) {
                JSONObject item = list.optJSONObject(i);
                if (item == null) continue;
                String name = item.optString("name").trim();
                if (!name.isEmpty() && find(name) == null)
                    colors.put(name, Math.floorMod(item.optInt("color"), COLORS));
            }
        } catch (Exception ignored) {
            // Old versions only stored the names on individual accounts.
        }
        include(accounts);
    }

    void include(List<Account> accounts) {
        for (Account a : accounts) {
            Set<String> names = new LinkedHashSet<>();
            if (a.tags != null) for (String raw : a.tags) {
                if (raw == null || raw.trim().isEmpty()) continue;
                String name = raw.trim();
                String canonical = find(name);
                if (canonical == null) colors.put(name, colors.size() % COLORS);
                names.add(canonical == null ? name : canonical);
            }
            if (!new ArrayList<>(names).equals(a.tags)) a.tags = new ArrayList<>(names);
        }
    }

    String encode() throws org.json.JSONException {
        JSONArray list = new JSONArray();
        for (String name : colors.keySet())
            list.put(new JSONObject().put("name", name).put("color", color(name)));
        return list.toString();
    }

    private String find(String name) {
        if (colors.containsKey(name)) return name;
        for (String n : colors.keySet()) if (n.equalsIgnoreCase(name)) return n;
        return null;
    }

    Set<String> names() { return java.util.Collections.unmodifiableSet(colors.keySet()); }
    int color(String name) { return colors.getOrDefault(name, 0); }

    static boolean valid(String name) {
        return !name.isEmpty() && name.codePointCount(0, name.length()) <= 8
                && !name.contains(",") && !name.contains("，") && !name.contains("\n");
    }

    boolean update(List<Account> accounts, String old, String name, int color) {
        name = name.trim();
        if (!valid(name) || (old != null && !colors.containsKey(old))) return false;
        String taken = find(name);
        if (taken != null && !taken.equals(old)) return false;
        if (old != null && !old.equals(name)) {
            for (Account a : accounts) java.util.Collections.replaceAll(a.tags, old, name);
            colors.remove(old);
        }
        colors.put(name, Math.floorMod(color, COLORS));
        return true;
    }

    void remove(List<Account> accounts, String name) {
        colors.remove(name);
        for (Account a : accounts) a.tags.remove(name);
    }

    static Set<Long> assigned(List<Account> accounts, String name) {
        Set<Long> ids = new LinkedHashSet<>();
        for (Account a : accounts) if (a.tags.contains(name)) ids.add(a.id);
        return ids;
    }

    void assign(List<Account> accounts, String name, Set<Long> ids) {
        if (!colors.containsKey(name)) return;
        for (Account a : accounts) {
            if (!ids.contains(a.id)) a.tags.remove(name);
            else if (!a.tags.contains(name)) a.tags.add(name);
        }
    }

    static final class Filter {
        final Set<String> selected = new LinkedHashSet<>();
        boolean all, untagged;
        boolean active() { return untagged || !selected.isEmpty(); }
        void clear() { selected.clear(); untagged = false; }
        boolean matches(Collection<String> tags) {
            if (untagged) return tags.isEmpty();
            if (selected.isEmpty()) return true;
            return all ? tags.containsAll(selected) : !java.util.Collections.disjoint(tags, selected);
        }
        void set(Filter other) {
            clear();
            all = other.all;
            untagged = other.untagged;
            selected.addAll(other.selected);
        }
    }
}
