// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.ventrygram;

import java.util.LinkedHashSet;
import java.util.Set;

final class FeedPolicy {
    static final int SOURCES = 20, POSTS = 12, LIMIT = 400;
    static Set<Long> selected(Set<String> ids) {
        Set<Long> result = new LinkedHashSet<>();
        if (ids != null) for (String id : ids) {
            if (result.size() >= SOURCES) break;
            try {
                long n = Long.parseLong(id);
                if (n < 0 && n != Long.MIN_VALUE) result.add(n);
            } catch (NumberFormatException ignored) {}
        }
        return result;
    }

    static boolean accepts(long bytes, long minMiB, long maxMiB, long seconds, long start, long end) {
        return minMiB >= 0 && maxMiB >= 0 && seconds > 0 && seconds >= start
                && (end == 0 || seconds <= end)
                && (minMiB == 0 && maxMiB == 0 || bytes > 0 && bytes >= minMiB * 1048576L
                    && (maxMiB == 0 || bytes <= maxMiB * 1048576L));
    }

    static int order(long time, long peer, int id, long t, long p, int mid) {
        int date = Long.compare(t, time);
        if (date != 0) return date;
        int source = Long.compare(peer,p);
        return source == 0 ? Integer.compare(mid, id) : source;
    }
}
