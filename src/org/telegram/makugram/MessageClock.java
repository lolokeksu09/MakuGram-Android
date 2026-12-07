/* MakuGram Android adaptation. SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Desktop showExactTime: local send time, HH:mm:ss. */
public final class MessageClock {
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ROOT);
    private MessageClock() {}
    public static String format(int unixSeconds, ZoneId zone) {
        return CLOCK.format(Instant.ofEpochSecond(unixSeconds).atZone(zone));
    }
}
