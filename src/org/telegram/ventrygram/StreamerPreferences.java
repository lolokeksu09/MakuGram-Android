/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.ventrygram;

import android.content.SharedPreferences;

/** Effective values only. Disabling streamer mode restores the owner's story preference. */
final class StreamerPreferences {
    private StreamerPreferences() {}

    static boolean enabled(SharedPreferences prefs) {
        try { return prefs.getBoolean("streamerMode", false); }
        catch (ClassCastException invalid) { return true; }
    }

    static boolean storiesHidden(SharedPreferences prefs) {
        if (enabled(prefs)) return true;
        try { return prefs.getBoolean("disableStories", false); }
        catch (ClassCastException invalid) { return false; }
    }

    // Exclude the whole section, including its header, without modifying Telegram's lists.
    static <T> java.util.List<T> phonebook(boolean hidden, java.util.List<T> source) {
        return hidden ? java.util.Collections.emptyList() : source;
    }

    // In a filtered search only the global section has a header.
    static boolean globalRow(int position, int localCount, int globalCount) {
        return position > localCount && position - localCount <= globalCount;
    }

    static boolean maskAccount(SharedPreferences active, SharedPreferences target) {
        return enabled(active) || enabled(target);
    }
}
