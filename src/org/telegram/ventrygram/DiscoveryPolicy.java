// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.ventrygram;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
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
    static boolean canSearch(boolean subscriptions, String query, int type, boolean byDate) {
        return subscriptions || type > 0 || byDate || !query.trim().isEmpty();
    }
    static long[] day(Calendar calendar) {
        long selected = calendar.getTimeInMillis();
        var timeZone = calendar.getTimeZone();
        ZoneId zone;
        try {
            zone = ZoneId.of(timeZone.getID(), ZoneId.SHORT_IDS);
        } catch (java.time.DateTimeException unknown) {
            // A vendor-supplied fixed offset may not have a name in the zone database.
            zone = ZoneOffset.ofTotalSeconds(timeZone.getOffset(selected) / 1000);
        }
        // Midnight can be skipped or repeated. Resolve the two local dates independently.
        var day = Instant.ofEpochMilli(selected).atZone(zone).toLocalDate();
        long from = day.atStartOfDay(zone).toInstant().toEpochMilli();
        long until = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli();
        return new long[]{from, until - 1};
    }
}
