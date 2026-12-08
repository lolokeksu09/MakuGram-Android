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
    public static boolean disableReactionAnimations(Context context, long userId) {
        return userId > 0 && prefs(context, userId).getBoolean("disableReactionAnimations", false);
    }
    public static boolean compactChatList(Context context, long userId) {
        return userId > 0 && prefs(context, userId).getBoolean("compactChatList", false);
    }
    public static String messageTime(Context context, long userId, int seconds, String upstreamTime) {
        if (userId <= 0 || !prefs(context, userId).getBoolean("showExactTime", false)) return upstreamTime;
        return MessageClock.format(seconds, java.time.ZoneId.systemDefault());
    }
    public static boolean hidePhoneInSettings(Context context, long userId) {
        if (userId <= 0) return false;
        SharedPreferences p = prefs(context, userId);
        return PrivacyPolicy.hidePhone(p.getBoolean("hidePhoneNumberInSettings", false), p.getBoolean("streamerMode", false));
    }
    public static boolean showProfileDetails(Context context, long userId) {
        if (userId <= 0) return false;
        SharedPreferences p = prefs(context, userId);
        return PrivacyPolicy.showProfileDetails(p.getBoolean("showProfileDetails", true), p.getBoolean("streamerMode", false));
    }
    public static java.util.Set<Long> hiddenDialogs(Context context, long userId) {
        if (userId <= 0) return java.util.Collections.emptySet();
        SharedPreferences p = prefs(context, userId);
        if (!p.getBoolean("hideDialogsInSearch", false)) return java.util.Collections.emptySet();
        try { return PrivacyPolicy.hiddenDialogs(p.getString("hiddenDialogIds", "")); }
        catch (IllegalArgumentException e) { return java.util.Collections.emptySet(); }
    }
    public static SpamFilter searchFilter(Context context, long userId) {
        if (userId <= 0) return null;
        SharedPreferences p = prefs(context, userId);
        if (!p.getBoolean("filterSpamInSearch", false)) return null;
        try { return SpamFilter.compile(p.getString("spamKeywords", "")); }
        catch (IllegalArgumentException e) { return null; }
    }
}
