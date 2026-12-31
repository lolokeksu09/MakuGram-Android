// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.makugram;

import java.util.Calendar;

/** Minute-precision local schedules use half-open ranges, including across midnight. */
final class VentryControlPolicy {
    private VentryControlPolicy() {}
    static final int STORIES = 1, HINTS = 2, COMPOSE = 4;
    static final int[] EFFECTS = {STORIES | HINTS, HINTS, STORIES | HINTS | COMPOSE};
    static final int DAY = 24 * 60;
    static final int EVERY_DAY = 0x7f;

    static boolean valid(int start, int end) {
        return start >= 0 && start < DAY && end >= 0 && end < DAY && start != end;
    }

    static boolean inWindow(int minute, int start, int end) {
        if (!valid(start, end) || minute < 0 || minute >= DAY) return false;
        return start < end ? minute >= start && minute < end : minute >= start || minute < end;
    }

    static boolean overlap(int start, int end, int otherStart, int otherEnd) {
        return weeklyOverlap(EVERY_DAY, start, end, EVERY_DAY, otherStart, otherEnd);
    }

    // Bit 0 is Monday. The early part of an overnight interval belongs to its start day.
    static boolean scheduled(int day, int minute, int days, int start, int end) {
        if (day < 0 || day > 6 || days <= 0 || days > EVERY_DAY || !inWindow(minute, start, end)) return false;
        if (start > end && minute < end) day = (day + 6) % 7;
        return (days & (1 << day)) != 0;
    }

    static boolean weeklyOverlap(int days, int start, int end, int otherDays, int otherStart, int otherEnd) {
        if (!valid(start, end) || !valid(otherStart, otherEnd)
                || days <= 0 || days > EVERY_DAY || otherDays <= 0 || otherDays > EVERY_DAY) return false;
        // Two half-open intervals overlap iff one contains the other's starting instant.
        for (int day = 0; day < 7; day++) {
            if ((days & (1 << day)) != 0 && scheduled(day, start, otherDays, otherStart, otherEnd)) return true;
            if ((otherDays & (1 << day)) != 0 && scheduled(day, otherStart, days, start, end)) return true;
        }
        return false;
    }

    static boolean temporary(long now, long until) {
        return temporary(now, until, 30);
    }

    static boolean temporary(long now, long until, int minutes) {
        return now > 0 && until > now && minutes > 0 && minutes <= 240 && until - now <= minutes * 60_000L;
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
