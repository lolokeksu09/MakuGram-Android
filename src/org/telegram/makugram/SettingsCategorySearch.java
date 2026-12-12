/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

import java.util.Locale;

/** Local, transient search over the visible category titles and summaries. */
public final class SettingsCategorySearch {
    private SettingsCategorySearch() {}

    public static boolean matches(String label, CharSequence query) {
        if (query == null) return true;
        String normalized = query.toString().trim().toLowerCase(Locale.ROOT);
        if (normalized.isEmpty()) return true;
        if (label == null) return false;
        String haystack = label.toLowerCase(Locale.ROOT);
        for (String token : normalized.split("\\s+")) {
            if (!haystack.contains(token)) return false;
        }
        return true;
    }
}
