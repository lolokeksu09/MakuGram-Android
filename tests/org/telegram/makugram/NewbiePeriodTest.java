/* MakuGram Android adaptation. SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

public final class NewbiePeriodTest {
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        check(NewbiePeriod.DEFAULT_DAYS == 90, "desktop default");
        check(NewbiePeriod.parse("1") == 1 && NewbiePeriod.parse("36500") == 36500, "limits");
        check(NewbiePeriod.parse(" 90 ") == 90, "trim");
        for (String invalid : new String[]{null, "", "0", "36501", "-1", "+1", "1.5", "99999999"})
            check(NewbiePeriod.parse(invalid) == -1, "invalid " + invalid);
        long joined = 1700000000L;
        check(NewbiePeriod.isNewbie(joined, joined, joined, 1), "join instant");
        check(NewbiePeriod.isNewbie(joined, joined + 1, joined + 86399, 1), "before expiry");
        check(!NewbiePeriod.isNewbie(joined, joined, joined + 86400, 1), "expiry");
        check(!NewbiePeriod.isNewbie(0, joined, joined, 90), "unknown join");
        check(!NewbiePeriod.isNewbie(joined, joined - 1, joined, 90), "old history before rejoin");
        check(!NewbiePeriod.isNewbie(joined, joined + 1, joined, 90), "future message");
        check(!NewbiePeriod.isNewbie(joined + 1, joined, joined, 90), "future join");
        check(!NewbiePeriod.isNewbie(joined, joined, joined, 0), "invalid period");
        check(NewbiePeriod.isNewbie(1, 2, 3000000000L, 36500), "long period without integer overflow");
        check(!NewbiePeriod.estimateById(3900000000L, 10, 10), "strict id boundary");
        check(NewbiePeriod.estimateById(3900000001L, 10, 10), "desktop estimate");
        check(!NewbiePeriod.estimateById(4294967296L, 10, 10), "low 32 bits");
        check(!NewbiePeriod.estimateById(3900000001L, 11, 10), "future date");
        check(!NewbiePeriod.estimateById(-1, 10, 10), "invalid user");
        System.out.println("NewbiePeriodTest passed");
    }
}
