/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

import android.content.Context;
import android.content.SharedPreferences;

/** Stable storage contract for legacy MASK/FULL lists. Reads never migrate or erase data. */
final class HiddenStore {
    private HiddenStore() {}
    private static final HiddenUsers.ParseCache HIDDEN_CACHE = new HiddenUsers.ParseCache(16);
    static SharedPreferences prefs(Context context, long userId) {
        if (userId <= 0) throw new IllegalArgumentException("Invalid user ID");
        return context.getSharedPreferences("makugram_user_" + userId, Context.MODE_PRIVATE);
    }
    private static String hiddenKey(HiddenUsers.Mode mode) {
        return mode == HiddenUsers.Mode.MASK ? "hiddenUsers" : "fullHiddenUsers";
    }
    public static boolean hiddenUsersEnabled(Context context, long userId, HiddenUsers.Mode mode) {
        return userId > 0 && prefs(context, userId).getBoolean(hiddenKey(mode) + "Enabled", true);
    }
    public static HiddenUsers hiddenUsers(Context context, long userId, HiddenUsers.Mode mode) {
        if (userId <= 0) return HiddenUsers.empty();
        try {
            return HIDDEN_CACHE.read(userId, mode, prefs(context, userId).getString(hiddenKey(mode) + "EntriesV1", ""));
        } catch (ClassCastException invalid) {
            throw new IllegalArgumentException("Invalid stored hidden-user list", invalid);
        }
    }
    public static synchronized void setHiddenUsersEnabled(Context context, long userId, HiddenUsers.Mode mode, boolean enabled) {
        prefs(context, userId).edit().putBoolean(hiddenKey(mode) + "Enabled", enabled).apply();
    }
    static void writeHiddenUsers(Context context, long userId, HiddenUsers.Mode mode, HiddenUsers users) {
        String encoded = users.encode();
        // Keep the V1 row layout, without a trailing newline that invites XML indentation.
        if (encoded.endsWith("\n")) encoded = encoded.substring(0, encoded.length() - 1);
        prefs(context, userId).edit().putString(hiddenKey(mode) + "EntriesV1", encoded).apply();
    }
}
