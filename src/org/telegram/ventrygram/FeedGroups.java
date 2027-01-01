// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.ventrygram;

import android.content.SharedPreferences;
import java.util.Collections;
import java.util.Set;

/** Small, per-owner catalog. Slot zero reads the 3.2 selection in place. UI thread only. */
final class FeedGroups {
    static final int COUNT = 8, NAME_LENGTH = 32;
    private final SharedPreferences prefs;
    private final String base, fallback;
    private int revision;

    FeedGroups(SharedPreferences prefs, String base, String fallback) {
        this.prefs = prefs;
        this.base = base;
        this.fallback = fallback;
        revision = number(".revision", 0);
    }

    private int number(String key, int fallback) {
        try { return prefs.getInt(base + key, fallback); }
        catch (ClassCastException invalid) { return fallback; }
    }

    private String sourceKey(int id) { return id == 0 ? base : base + "." + id; }
    private String nameKey(int id) { return base + ".title." + id; }
    private boolean current() { return revision == number(".revision", 0); }

    private void commit(SharedPreferences.Editor editor) {
        editor.putInt(base + ".revision", ++revision).apply();
    }

    int active() {
        int id = number(".active", 0);
        return name(id) == null ? 0 : id;
    }

    String name(int id) {
        if (id < 0 || id >= COUNT) return null;
        String preset = id == 0 ? fallback : null;
        try { return prefs.getString(nameKey(id), preset); }
        catch (ClassCastException invalid) { return preset; }
    }

    int free() {
        for (int id = 1; id < COUNT; id++) if (name(id) == null) return id;
        return -1;
    }

    Set<Long> channels(int id) {
        if (name(id) == null) return Collections.emptySet();
        try { return FeedPolicy.selected(prefs.getStringSet(sourceKey(id), Collections.emptySet())); }
        catch (ClassCastException invalid) { return Collections.emptySet(); }
    }

    boolean canName(int id, String label) {
        if (id < 0 || id >= COUNT || label == null) return false;
        label = label.trim();
        if (label.isEmpty() || label.length() > NAME_LENGTH) return false;
        boolean visible = false;
        for (int i = 0; i < label.length();) {
            int c = label.codePointAt(i);
            i += Character.charCount(c);
            if (Character.isISOControl(c) || c == 0x2028 || c == 0x2029 ||
                    c >= 0x202a && c <= 0x202e || c >= 0x2066 && c <= 0x2069) return false;
            if (!Character.isSpaceChar(c) && Character.getType(c) != Character.FORMAT) visible = true;
        }
        for (int other = 0; other < COUNT; other++)
            if (other != id && label.equalsIgnoreCase(name(other))) return false;
        return visible;
    }

    boolean switchTo(int id) {
        if (!current() || name(id) == null) return false;
        if (id != active()) commit(prefs.edit().putInt(base + ".active", id));
        return true;
    }

    boolean rename(int id, String label) {
        if (!current() || name(id) == null || !canName(id, label)) return false;
        commit(prefs.edit().putString(nameKey(id), label.trim()));
        return true;
    }

    /** Create only on the final Save. Cancelling either step leaves no placeholder or selection change. */
    boolean save(int id, String newName, Set<String> sources) {
        if (!current() || sources.size() > FeedPolicy.SOURCES || FeedPolicy.selected(sources).size() != sources.size())
            return false;
        SharedPreferences.Editor editor = prefs.edit();
        if (newName != null) {
            if (name(id) != null || sources.isEmpty() || !canName(id, newName)) return false;
            editor.putString(nameKey(id), newName.trim());
        } else if (name(id) == null) return false;
        commit(editor.putStringSet(sourceKey(id), sources).putInt(base + ".active", id));
        return true;
    }

    boolean delete(int id) {
        if (!current() || id <= 0 || name(id) == null) return false;
        SharedPreferences.Editor editor = prefs.edit().remove(nameKey(id)).remove(sourceKey(id));
        if (active() == id) editor.putInt(base + ".active", 0);
        commit(editor);
        return true;
    }
}
