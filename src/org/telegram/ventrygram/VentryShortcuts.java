// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.ventrygram;

import java.util.Arrays;
import java.util.HashSet;

/** Four independent, account-local destinations. No action runs on assignment. */
final class VentryShortcuts {
    static final String KEY = "v21Shortcuts";
    static final String DEFAULT = "CONTROL,GHOST,STUDIO,FEED";
    enum Target { CONTROL, GHOST, STUDIO, ACTIONS, FOCUS, VAULT, INSIGHTS, PROFILES, DESIGN, DOWNLOADS, UPDATES, BACKUP, WORKSPACE, FEED }

    private VentryShortcuts() {}

    static boolean valid(String line) {
        if (line == null || line.isEmpty() || line.length() > 64) return false;
        String[] parts = line.split(",", -1);
        if (parts.length != 4 || new HashSet<>(Arrays.asList(parts)).size() != 4) return false;
        try {
            for (String part : parts) Target.valueOf(part);
            return true;
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    static String assign(String line, int index, Target target) {
        if (!valid(line) || target == null || index < 0 || index >= 4) throw new IllegalArgumentException();
        String[] names = line.split(",");
        for (int i = 0; i < names.length; i++) {
            if (names[i].equals(target.name())) names[i] = names[index];
        }
        names[index] = target.name();
        return names[0] + "," + names[1] + "," + names[2] + "," + names[3];
    }
}
