/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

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

    static boolean maskAccount(SharedPreferences active, SharedPreferences target) {
        return enabled(active) || enabled(target);
    }
}
