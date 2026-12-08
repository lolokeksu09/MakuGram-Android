/* MakuGram Android adaptation. SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

import java.util.LinkedHashMap;
import java.util.function.LongPredicate;

/** Local display projection; never mutates messages or block lists. */
public final class HistoryFilter {
    private HistoryFilter() {}

    public static boolean hides(boolean eligible, boolean nonPrivateChat, long author, long viaBot,
                                boolean hideBlocked, LongPredicate blocked, SpamFilter spam, String originalText) {
        if (!eligible) return false;
        if (hideBlocked && nonPrivateChat && blocked != null
                && ((author > 0 && blocked.test(author)) || (viaBot > 0 && blocked.test(viaBot)))) return true;
        return spam != null && originalText != null && !originalText.isEmpty() && spam.matches(originalText);
    }

    /** Bounded account-scoped cache, invalidated by exact raw rules. */
    public static final class Cache {
        private static final class Entry {
            final String raw;
            final SpamFilter filter;
            Entry(String raw, SpamFilter filter) { this.raw = raw; this.filter = filter; }
        }
        private final LinkedHashMap<Long, Entry> entries = new LinkedHashMap<>(8, .75f, true);
        public synchronized SpamFilter read(long owner, String raw) {
            if (owner <= 0 || raw == null) return null;
            Entry entry = entries.get(owner);
            if (entry != null && raw.equals(entry.raw)) return entry.filter;
            SpamFilter filter;
            try { filter = SpamFilter.compile(raw); }
            catch (IllegalArgumentException invalid) { filter = null; }
            entries.put(owner, new Entry(raw, filter));
            if (entries.size() > 8) entries.remove(entries.keySet().iterator().next());
            return filter;
        }
    }
}
