/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.ventrygram;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/** Local privacy preferences only. Dialog IDs are internal signed Telegram IDs, not Bot API IDs. */
public final class PrivacyPolicy {
    public static final int PHONE_HEADER_HIDDEN = 1;
    public static final int PROFILE_ID_VISIBLE = 1 << 1;

    private PrivacyPolicy() {}
    public static boolean hidePhone(boolean configured, boolean streamer) {
        return configured || streamer;
    }
    public static boolean showProfileDetails(boolean configured, boolean streamer) {
        return configured && !streamer;
    }

    /** Returns the effective local visibility flags for the settings header and profile menu only. */
    public static int effectiveLocalVisibility(boolean hidePhoneConfigured, boolean showProfileDetailsConfigured, boolean streamer) {
        return (hidePhone(hidePhoneConfigured, streamer) ? PHONE_HEADER_HIDDEN : 0)
                | (showProfileDetails(showProfileDetailsConfigured, streamer) ? PROFILE_ID_VISIBLE : 0);
    }

    public static Set<Long> hiddenDialogs(String raw) {
        if (raw == null || raw.isEmpty()) return Collections.emptySet();
        if (raw.length() > 16384) throw new IllegalArgumentException("Too much dialog ID input");
        Set<Long> ids = new LinkedHashSet<>();
        for (String token : raw.split("[,;\\s]+")) {
            if (token.isEmpty()) continue;
            ids.add(parseDialogId(token));
            if (ids.size() > 512) throw new IllegalArgumentException("Too many dialog IDs");
        }
        return Collections.unmodifiableSet(ids);
    }

    /** Parses exactly one dialog ID token, without list separators. */
    static long parseDialogId(String token) {
        if (token == null || !token.matches("-?[0-9]{1,19}")) throw new IllegalArgumentException("Invalid dialog ID");
        final long id;
        try { id = Long.parseLong(token); }
        catch (NumberFormatException e) { throw new IllegalArgumentException("Invalid dialog ID"); }
        validateDialogId(id);
        return id;
    }

    private static void validateDialogId(long id) {
        if (id == 0 || id == Long.MIN_VALUE) throw new IllegalArgumentException("Invalid dialog ID");
    }

    /** Validates and serializes unique dialog IDs as comma-separated decimals in first-occurrence order. */
    public static String canonicalHiddenDialogs(String raw) {
        return serializeHiddenDialogs(hiddenDialogs(raw));
    }

    /** Validates the list and target, then returns the canonical list without that exact signed ID. */
    public static String removeHiddenDialog(String raw, long id) {
        validateDialogId(id);
        Set<Long> remaining = new LinkedHashSet<>(hiddenDialogs(raw));
        remaining.remove(id);
        return serializeHiddenDialogs(remaining);
    }

    private static String serializeHiddenDialogs(Set<Long> ids) {
        StringBuilder canonical = new StringBuilder();
        for (long id : ids) {
            if (canonical.length() > 0) canonical.append(',');
            canonical.append(id);
        }
        return canonical.toString();
    }
}
