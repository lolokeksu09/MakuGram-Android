// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.ventrygram;

import android.content.SharedPreferences;

/** Separate local verifier, never the device credential or a message encryption key. */
final class VentryVaultPin {
    private VentryVaultPin() {}
    private static final String VERIFIER = "v32VaultVerifier";
    private static final String TRIES = "v32VaultFailures";
    private static final String UNTIL = "v32VaultRetry";
    private static final long MAX_PAUSE = 300_000L;

    static boolean enabled(SharedPreferences p) { return p.contains(VERIFIER); }

    static String read(SharedPreferences p) {
        try {
            String result = p.getString(VERIFIER, null);
            return result == null && enabled(p) ? "" : result;
        } catch (ClassCastException corrupt) { return ""; }
    }

    static boolean valid(char[] pin) {
        if (pin.length < 6 || pin.length > 12) return false;
        for (char c : pin) if (c < '0' || c > '9') return false;
        return true;
    }

    static long waitMs(SharedPreferences p, long now) {
        try { return Math.min(MAX_PAUSE, Math.max(0, p.getLong(UNTIL, 0) - now)); }
        catch (ClassCastException corrupt) { return MAX_PAUSE; }
    }

    static void failed(SharedPreferences p, long now) {
        int prior;
        try { prior = Math.min(6, Math.max(0, p.getInt(TRIES, 0))); }
        catch (ClassCastException corrupt) { prior = 6; }
        long wait = Math.min(MAX_PAUSE, 5000L << prior);
        p.edit().putInt(TRIES, prior + 1).putLong(UNTIL, now + wait).apply();
    }

    static void passed(SharedPreferences p) {
        if (p.contains(TRIES) || p.contains(UNTIL)) p.edit().remove(TRIES).remove(UNTIL).apply();
    }

    static boolean replace(SharedPreferences p, String expected, String next) {
        if (expected != null && expected.isEmpty() || !java.util.Objects.equals(read(p), expected)
                || next == null && expected == null || next != null && !next.matches("[0-9a-f]{32}\\.[0-9a-f]{64}")) return false;
        SharedPreferences.Editor change = p.edit().remove(TRIES).remove(UNTIL);
        if (next == null) change.remove(VERIFIER); else change.putString(VERIFIER, next);
        change.apply();
        return true;
    }
}
