// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.makugram;

import java.util.Calendar;
import java.util.Locale;

final class DiscoveryPolicy {
    static boolean inactive(long last, long now, int days) {
        return days == 0 || days > 0 && last > 0 && now - last >= days * 86400L;
    }
    static boolean matches(String name, String[] words) {
        String title = name.toLowerCase(Locale.ROOT).replace('ё','е');
        for (String word : words) if (!title.contains(word.replace('ё','е'))) return false;
        return true;
    }
    static long[] day(Calendar calendar) {
        Calendar local = (Calendar) calendar.clone();
        local.set(Calendar.HOUR_OF_DAY, 0);
        local.set(Calendar.MINUTE, 0);
        local.set(Calendar.SECOND, 0);
        local.set(Calendar.MILLISECOND, 0);
        long from = local.getTimeInMillis();
        local.add(Calendar.DAY_OF_MONTH, 1);
        return new long[]{from, local.getTimeInMillis() - 1};
    }
}
