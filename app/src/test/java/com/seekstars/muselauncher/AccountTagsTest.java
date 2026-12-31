package com.seekstars.muselauncher;

import org.junit.Test;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import static org.junit.Assert.*;

public class AccountTagsTest {
    @Test public void migrationBatchAndReload() {
        AccountsStoreTest.FakeKv prefs = new AccountsStoreTest.FakeKv();
        AccountsStore store = new AccountsStore(prefs);
        Account first = store.addDefault(), second = store.addDefault();
        first.tags.addAll(Arrays.asList(" Work ", "work", "", "中文"));
        second.tags.add("WORK");
        prefs.putString("list", AccountJsonCodec.toJson(store.all()));
        store.reload();
        assertEquals(Arrays.asList("Work", "中文"), store.findById(first.id).tags);
        assertEquals(Collections.singletonList("Work"), store.findById(second.id).tags);
        assertTrue(store.tags().update(store.all(), "Work", "项目", 4));
        assertFalse(store.tags().update(store.all(), "项目", "中文", 3));
        assertTrue(store.tags().update(store.all(), null, "空闲", 1));
        assertTrue(store.save());
        store = new AccountsStore(prefs);
        assertEquals(4, store.tags().color("项目"));
        assertEquals(1, store.tags().color("空闲"));
        assertEquals(new HashSet<>(Arrays.asList(first.id, second.id)),
                AccountTags.assigned(store.all(), "项目"));
        store.tags().assign(store.all(), "项目", Collections.singleton(second.id));
        assertEquals(Collections.singletonList("中文"), store.findById(first.id).tags);
        store.tags().remove(store.all(), "项目");
        assertTrue(store.save());
        store.reload();
        assertFalse(store.tags().names().contains("项目"));
        assertTrue(store.findById(second.id).tags.isEmpty());
        assertEquals(2, store.all().size());
    }

    @Test public void matchModes() {
        AccountTags.Filter f = new AccountTags.Filter();
        assertTrue(f.matches(Collections.emptyList()));
        f.selected.addAll(Arrays.asList("A", "B"));
        assertTrue(f.matches(Collections.singletonList("A")));
        assertFalse(f.matches(Collections.singletonList("AB")));
        f.all = true;
        assertFalse(f.matches(Collections.singletonList("A")));
        assertTrue(f.matches(Arrays.asList("A", "B", "C")));
        f.clear();
        f.untagged = true;
        assertFalse(f.matches(Collections.singletonList("A")));
        assertTrue(f.matches(Collections.emptyList()));
    }

    @Test public void failedCommitRollsBackCatalogAndMembership() {
        AccountsStoreTest.FakeKv kv = new AccountsStoreTest.FakeKv() {
            @Override public boolean commitAll(java.util.Map<String,Object> changes) {
                if (m.containsKey("reject")) return false;
                putAll(changes);
                return true;
            }
        };
        AccountsStore store = new AccountsStore(kv);
        Account account = store.addDefault();
        account.tags.add("A");
        assertTrue(store.save());
        kv.m.put("reject", true);
        store.tags().update(store.all(), "A", "B", 2);
        assertFalse(store.save());
        assertEquals(Collections.singleton("A"), store.tags().names());
        assertEquals(Collections.singletonList("A"), store.findById(account.id).tags);
    }

    @Test public void limitsAndNoDuplicates() {
        assertTrue(AccountTags.valid("1234567😀"));
        assertFalse(AccountTags.valid("123456789"));
        assertFalse(AccountTags.valid("中，文"));
        AccountTags tags = new AccountTags("[]", Collections.emptyList());
        assertTrue(tags.update(Collections.emptyList(), null, "Test", 0));
        assertFalse(tags.update(Collections.emptyList(), null, "test", 0));
    }
}
