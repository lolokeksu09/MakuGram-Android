/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/** Local privacy preferences only. Dialog IDs are internal signed Telegram IDs, not Bot API IDs. */
public final class PrivacyPolicy {
    private PrivacyPolicy() {}
    public static boolean hidePhone(boolean configured, boolean streamer) {
        return configured || streamer;
    }
    public static boolean showProfileDetails(boolean configured, boolean streamer) {
        return configured && !streamer;
    }
    public static Set<Long> hiddenDialogs(String raw) {
        if (raw == null || raw.isEmpty()) return Collections.emptySet();
        if (raw.length() > 16384) throw new IllegalArgumentException("Too much dialog ID input");
        Set<Long> ids = new LinkedHashSet<>();
        for (String token : raw.split("[,;\\s]+")) {
            if (token.isEmpty()) continue;
            if (!token.matches("-?[0-9]{1,19}")) throw new IllegalArgumentException("Invalid dialog ID");
            final long id;
            try { id = Long.parseLong(token); }
            catch (NumberFormatException e) { throw new IllegalArgumentException("Invalid dialog ID"); }
            if (id == 0 || id == Long.MIN_VALUE) throw new IllegalArgumentException("Invalid dialog ID");
            ids.add(id);
            if (ids.size() > 512) throw new IllegalArgumentException("Too many dialog IDs");
        }
        return Collections.unmodifiableSet(ids);
    }

    /** Validates and serializes unique dialog IDs as comma-separated decimals in first-occurrence order. */
    public static String canonicalHiddenDialogs(String raw) {
        StringBuilder canonical = new StringBuilder();
        for (long id : hiddenDialogs(raw)) {
            if (canonical.length() > 0) canonical.append(',');
            canonical.append(id);
        }
        return canonical.toString();
    }
}
