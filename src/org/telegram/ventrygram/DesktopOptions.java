// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.ventrygram;

import android.content.SharedPreferences;

/** Desktop 1.2.0 defaults are only seeded for a previously empty Android profile. */
final class DesktopOptions {
    private DesktopOptions() {}
    private static final java.util.Set<SharedPreferences> checked =
            java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    static synchronized void initialize(SharedPreferences p) {
        if (!checked.add(p) || !p.getAll().isEmpty()) return;
        p.edit().putBoolean("newbieIdEstimate",true).putBoolean("quickBanInRequests",true)
                .putBoolean("massJoinRequests",false).putBoolean("massBanSelectedMessages",false)
                .putBoolean("autoRefreshChannelSubscribers",false).putBoolean("showProfileDetails",false)
                .putBoolean("increaseMessageSelectLimit",false).putBoolean("sendMediaHighQuality",true)
                .putBoolean("hiddenUsersEnabled",false).putBoolean("fullHiddenUsersEnabled",false)
                .putBoolean("archiveShortcut",true).putBoolean("quickSwitch",true)
                .putBoolean("newChannel",true).putBoolean("panelProxy",false)
                .putBoolean("nativeWallet",false).putBoolean("nativeNight",false)
                .putBoolean("panelChannels",false).putBoolean("panelChats",false)
                .putBoolean("showAdminLogButtonInTopBar",true).putBoolean("estimateRegistration",true)
                .putBoolean("liveWallpapersEnabled",false).putBoolean("muteButton",true)
                .putBoolean("panelRecent",false).apply();
    }

    static final int ALL = 15;
    static final int HIDE_ACTIVITY = 1 << 3;
    private static final String TYPING_BEFORE_ACTIVITY = "typingBeforeActivity";
    static final String[] KEYS = {"ghostHideOnline", "ghostMarkRead", "ghostHideStoriesView", "hideActivity"};
    static int mask(SharedPreferences p) {
        if (p.getBoolean("ghostMode",false)) return ALL;
        int result=0;
        for(int i=0;i<KEYS.length;i++) if(p.getBoolean(KEYS[i],false)) result|=1<<i;
        return result;
    }
    static boolean typingOnly(SharedPreferences p, int mask) {
        // Old profiles used hideTypingStatus=true for the whole activity group.
        // Only a separately saved choice should survive switching that group off.
        return p.getBoolean((mask & HIDE_ACTIVITY) != 0 ? TYPING_BEFORE_ACTIVITY : "hideTypingStatus", false);
    }
    static final String TIMER_ACTIVE = "v3GhostTimerActive";
    // A direct edit always takes precedence over a previously scheduled change.
    static void setMask(SharedPreferences p,int mask) {
        stageMask(p,mask).putBoolean(TIMER_ACTIVE,false).apply();
    }
    static SharedPreferences.Editor stageMask(SharedPreferences p,int mask) {
        if ((mask & ~ALL)!=0) throw new IllegalArgumentException("Invalid visibility settings");
        int previous=mask(p);
        SharedPreferences.Editor e=p.edit().putBoolean("ghostMode",mask==ALL);
        for(int i=0;i<KEYS.length;i++) e.putBoolean(KEYS[i],(mask & (1<<i))!=0);
        if (((mask ^ previous) & HIDE_ACTIVITY) != 0) {
            boolean standalone = typingOnly(p, previous);
            boolean activity = (mask & HIDE_ACTIVITY) != 0;
            if (activity) e.putBoolean(TYPING_BEFORE_ACTIVITY, standalone);
            e.putBoolean("hideTypingStatus", activity || standalone);
        }
        return e;
    }
    static boolean canSignal(long captured,long owner,boolean hidden) {
        return captured>0 && captured==owner && hidden;
    }
}
