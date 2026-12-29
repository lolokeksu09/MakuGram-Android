/* MakuGram Android adaptation. SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

import java.util.Calendar;
import java.util.TimeZone;

public final class OwnMessagePeriod {
    public static final int MAX_MESSAGES = 1000;
    private OwnMessagePeriod() {}

    public static long start(int period, long now, TimeZone zone) {
        if (now <= 0 || now > Integer.MAX_VALUE || zone == null) return -1;
        switch (period) {
            case 0:
                Calendar day = Calendar.getInstance(zone);
                day.setTimeInMillis(now * 1000L);
                day.set(Calendar.HOUR_OF_DAY, 0);
                day.set(Calendar.MINUTE, 0);
                day.set(Calendar.SECOND, 0);
                day.set(Calendar.MILLISECOND, 0);
                return Math.max(0, day.getTimeInMillis() / 1000L);
            case 1: return Math.max(0, now - 7L * 86400);
            case 2: return Math.max(0, now - 30L * 86400);
            case 3: return 0;
            default: return -1;
        }
    }

    public static boolean canRevoke(long now, int messageDate, int limit) {
        return limit > 0 && messageDate > 0 && now >= messageDate && now - messageDate < limit;
    }

    public static boolean eligible(long owner, long dialog, long author, long actualDialog,
                                   int messageId, long date, long start, long end) {
        return owner > 0 && dialog != 0 && dialog != owner && author == owner && actualDialog == dialog
                && messageId > 0 && date > 0 && start >= 0 && end > 0
                && start <= end && date >= start && date <= end;
    }
}
