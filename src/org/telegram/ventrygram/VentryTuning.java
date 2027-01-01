// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.ventrygram;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Device-local settings policies. Only the portable preference allowlist enters the session journal. */
final class VentryTuning {
    private VentryTuning() {}

    // Balanced, battery saver, smooth scrolling. Do not overwrite any user preset or privacy rule.
    static Map<String,Object> preset(int id) {
        if (id < 0 || id > 2) throw new IllegalArgumentException("Profile");
        Map<String,Object> options = new LinkedHashMap<>();
        options.put("v3AutoPower", true);
        options.put("v3Lite", id == 1);
        options.put("v3HighRefresh", id == 2);
        options.put("v3Glass", id != 1);
        options.put("v3Motion", id != 1);
        return options;
    }

    static int conflicts(Map<String,?> p, int priority) {
        int flags = 0;
        if (Boolean.TRUE.equals(p.get("v3Lite")) && Boolean.TRUE.equals(p.get("v3HighRefresh"))) flags |= 1;
        if (Boolean.TRUE.equals(p.get("v3CleanArchive")) && Boolean.TRUE.equals(p.get("archiveShortcut"))) flags |= 2;
        if (priority > 0 && Boolean.TRUE.equals(p.get("menuHide" + priority))) flags |= 4;
        if (Boolean.FALSE.equals(p.get("v3ChatStyle")) && (positive(p.get("studioPreviewSize"))
                || positive(p.get("studioRowGap")))) flags |= 8;
        return flags;
    }

    private static boolean positive(Object value) {
        return value instanceof Integer n && n > 0;
    }

    // One byte in a separate local key. Old builds can still read / edit the base theme.
    static int tint(int incoming, int outgoing) {
        return incoming >= 0 && incoming <= 5 && outgoing >= 0 && outgoing <= 5 ? incoming | outgoing << 4 : 0;
    }

    static int chat(int base, int tint) {
        if (base < 1 || base > 5) return 0;
        return base | (tint(tint & 15, tint >>> 4) << 4);
    }

    /** One active account, at most eight atomic preference edits, never written to disk. */
    static final class Recent {
        private final ArrayList<VentryBackupData.Edit> items = new ArrayList<>();
        private long owner;
        private Map<String,Object> baseline = Collections.emptyMap();

        void reset() {
            owner = 0;
            baseline = Collections.emptyMap();
            items.clear();
        }

        void open(long id, Map<String,?> source) {
            Map<String,Object> now = VentryBackupData.snapshot(source);
            if (owner != id || !baseline.equals(now)) reset();
            if (id <= 0) return;
            owner = id;
            baseline = now;
        }

        void changed(long id, Map<String,?> source) {
            if (id <= 0 || id != owner) return;
            Map<String,Object> now = VentryBackupData.snapshot(source);
            if (now.equals(baseline)) return;
            VentryBackupData.Edit edit = new VentryBackupData.Edit(id, baseline,
                    VentryBackupData.differences(baseline, now, true), EnumSet.allOf(VentryBackupData.Group.class));
            items.add(0, edit);
            if (items.size() > 8) items.remove(8);
            baseline = edit.after;
        }

        List<VentryBackupData.Edit> items(long id) {
            return id == owner ? Collections.unmodifiableList(items) : Collections.emptyList();
        }

        VentryBackupData.Edit last(long id) {
            return owner == id && !items.isEmpty() ? items.get(0) : null;
        }

        void undone(long id, VentryBackupData.Edit edit) {
            if (edit == null || last(id) != edit) return;
            items.remove(0);
            baseline = edit.before;
        }
    }
}
