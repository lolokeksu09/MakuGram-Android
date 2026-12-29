/* MakuGram Android adaptation. SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

import java.util.TimeZone;

public final class OwnMessagePeriodTest {
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        long now = 1700000000L;
        TimeZone utc = TimeZone.getTimeZone("UTC");
        check(OwnMessagePeriod.start(0, now, utc) == 1699920000L, "UTC midnight");
        check(OwnMessagePeriod.start(0, now, TimeZone.getTimeZone("GMT+03:00")) == 1699995600L, "local midnight");
        check(OwnMessagePeriod.start(1, now, utc) == now - 604800, "week");
        check(OwnMessagePeriod.start(2, now, utc) == now - 2592000, "month");
        check(OwnMessagePeriod.start(3, now, utc) == 0, "all loaded");
        check(OwnMessagePeriod.start(4, now, utc) == -1, "invalid period");
        check(OwnMessagePeriod.start(0, 0, utc) == -1, "unknown time");
        check(OwnMessagePeriod.eligible(5, -10, 5, -10, 1, now, now - 1, now), "own in scope");
        check(!OwnMessagePeriod.eligible(5, -10, 6, -10, 1, now, 0, now), "other author");
        check(!OwnMessagePeriod.eligible(5, -10, 5, -11, 1, now, 0, now), "other chat");
        check(!OwnMessagePeriod.eligible(5, -10, 5, -10, -1, now, 0, now), "local unsent");
        check(!OwnMessagePeriod.eligible(5, -10, 5, -10, 1, now - 2, now - 1, now), "outside period");
        check(!OwnMessagePeriod.eligible(5, -10, 5, -10, 1, now + 1, 0, now), "future");
        check(!OwnMessagePeriod.eligible(0, -10, 0, -10, 1, now, 0, now), "invalid account");
        check(OwnMessagePeriod.eligible(5, 10, 5, 10, 1, now, 0, now), "own private message");
        check(!OwnMessagePeriod.eligible(5, 5, 5, 5, 1, now, 0, now), "saved messages excluded");
        check(!OwnMessagePeriod.eligible(5, 0, 5, 0, 1, now, 0, now), "missing dialog excluded");
        check(!OwnMessagePeriod.eligible(5, 10, 10, 10, 1, now, 0, now), "incoming private message");
        check(OwnMessagePeriod.canRevoke(now, (int) now - 119, 120), "revocation in time");
        check(!OwnMessagePeriod.canRevoke(now, (int) now - 120, 120), "revocation expired");
        check(!OwnMessagePeriod.canRevoke(now, (int) now + 1, 120), "future revocation rejected");
        check(!OwnMessagePeriod.canRevoke(now, (int) now - 20, 0), "revocation disabled");
        check(OwnMessagePeriod.MAX_MESSAGES == 1000, "selection limit before 100-id chunks");
        System.out.println("OwnMessagePeriodTest passed");
    }
}
