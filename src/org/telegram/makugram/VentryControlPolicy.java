// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.makugram;

import java.util.Calendar;

/** Minute-precision local schedules use half-open ranges, including across midnight. */
final class VentryControlPolicy {
    private VentryControlPolicy() {}
    static final int STORIES = 1, HINTS = 2, COMPOSE = 4;
    static final int[] EFFECTS = {STORIES | HINTS, HINTS, STORIES | HINTS | COMPOSE};
    static final int DAY = 24 * 60;

    static boolean valid(int start, int end) {
        return start >= 0 && start < DAY && end >= 0 && end < DAY && start != end;
    }

    static boolean inWindow(int minute, int start, int end) {
        if (!valid(start, end) || minute < 0 || minute >= DAY) return false;
        return start < end ? minute >= start && minute < end : minute >= start || minute < end;
    }

    static boolean overlap(int start, int end, int otherStart, int otherEnd) {
        return inWindow(start, otherStart, otherEnd) || inWindow(otherStart, start, end);
    }

    static boolean temporary(long now, long until) {
        return now > 0 && until > now && until - now <= 30 * 60_000L;
    }

    // One slot per local civil day. The date also guards against stale data after a week.
    static int dayKey(Calendar local) {
        return local.get(Calendar.YEAR) * 1000 + local.get(Calendar.DAY_OF_YEAR);
    }

    static int slot(Calendar local) { return local.get(Calendar.DAY_OF_WEEK) - 1; }

    static long elapsed(long started, long now) {
        return started >= 0 && now >= started ? Math.min(86_400_000L, now - started) : 0;
    }

    static boolean allowReceipt(long owner, long currentOwner, long peer, boolean privateChat,
                                boolean protectedMode, boolean explicitlyAllowed) {
        return owner > 0 && owner == currentOwner && privateChat && peer > 0
                && peer != owner && !protectedMode && explicitlyAllowed;
    }
}
