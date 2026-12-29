/* MakuGram Android adaptation. SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

/** Pure join-date policy; unknown dates and future timestamps never imply membership. */
public final class NewbiePeriod {
    public static final int DEFAULT_DAYS = 90;
    private NewbiePeriod() {}

    /** Desktop 1.2 fallback. This is a separate, approximate badge, never a membership date. */
    static boolean estimateById(long user, long messageDate, long now) {
        return user > 0 && messageDate > 0 && messageDate <= now && (user & 0xffff_ffffL) > 3_900_000_000L;
    }

    public static boolean valid(int days) { return days >= 1 && days <= 36500; }

    public static int parse(String value) {
        if (value == null) return -1;
        String text = value.trim();
        if (!text.matches("[0-9]{1,5}")) return -1;
        int days = Integer.parseInt(text);
        return valid(days) ? days : -1;
    }

    public static boolean isNewbie(long joined, long messageDate, long now, int days) {
        return valid(days) && joined > 0 && joined <= messageDate && messageDate <= now
                && now - joined < days * 86400L;
    }
}
