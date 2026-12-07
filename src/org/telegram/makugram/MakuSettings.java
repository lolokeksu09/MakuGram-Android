/* MakuGram Android adaptation. SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

import android.content.Context;
import android.content.SharedPreferences;

/** Account-scoped local settings; no server mutations. */
public final class MakuSettings {
    private MakuSettings() {}
    static SharedPreferences prefs(Context context, long userId) {
        if (userId <= 0) throw new IllegalArgumentException("Invalid user ID");
        return context.getSharedPreferences("makugram_user_" + userId, Context.MODE_PRIVATE);
    }
    public static boolean hidePhoneInSettings(Context context, long userId) {
        return userId > 0 && prefs(context, userId).getBoolean("hidePhoneNumberInSettings", false);
    }
    public static boolean showProfileDetails(Context context, long userId) {
        return userId > 0 && prefs(context, userId).getBoolean("showProfileDetails", true);
    }
    public static SpamFilter searchFilter(Context context, long userId) {
        if (userId <= 0) return null;
        SharedPreferences p = prefs(context, userId);
        if (!p.getBoolean("filterSpamInSearch", false)) return null;
        try { return SpamFilter.compile(p.getString("spamKeywords", "")); }
        catch (IllegalArgumentException e) { return null; }
    }
}
