// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.makugram;

import android.content.SharedPreferences;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.UserConfig;

/** The draw path uses an immutable snapshot, updated when the account resumes or its settings change. */
public final class VentryStyle {
    static final int[] DAY = {0xff294fca, 0xff7840bb, 0xffaa325f, 0xff9c491b, 0xff006773};
    static final int[] NIGHT = {0xffa4baff, 0xffceafff, 0xffffa7cd, 0xffffbc89, 0xff79dde9};
    private static volatile VentryStyle current = new VentryStyle(-1, null);
    final int account, index;
    final boolean black, glass, motion, haptics, chats, profile;

    private VentryStyle(int id, SharedPreferences prefs) {
        account = id;
        int n = prefs == null ? 0 : prefs.getInt("v3Accent", 0);
        index = (n < 0 || n >= DAY.length) ? 0 : n;
        black = prefs != null && prefs.getBoolean("v3Amoled", false);
        glass = prefs != null && prefs.getBoolean("v3Glass", true);
        motion = prefs != null && prefs.getBoolean("v3Motion", true);
        haptics = prefs != null && prefs.getBoolean("v3Haptics", true);
        chats = prefs != null && prefs.getBoolean("v3ChatStyle", true);
        profile = prefs != null && prefs.getBoolean("v3ProfileStyle", true);
    }

    static VentryStyle read(int account, SharedPreferences prefs) {
        VentryStyle next = new VentryStyle(account, prefs);
        if (account == UserConfig.selectedAccount) current = next;
        return next;
    }

    public static void activate(int account) {
        if (account != UserConfig.selectedAccount) return;
        long user = Port120.owner(account);
        try {
            read(account, user > 0 && ApplicationLoader.applicationContext != null ?
                    MakuSettings.prefs(ApplicationLoader.applicationContext, user) : null);
        } catch (ClassCastException invalid) {
            current = new VentryStyle(-1, null);
        }
    }

    public static boolean activeBlack() {
        VentryStyle selected = current;
        return selected != null && selected.black && selected.account == UserConfig.selectedAccount;
    }
    public static boolean chats(int account) {
        VentryStyle selected = current;
        return selected.account == account && selected.chats;
    }
    public static boolean profile(int account) {
        VentryStyle selected = current;
        return selected.account == account && selected.profile;
    }
    public static int accent(int account) {
        return accent(account, false);
    }
    public static int accent(int account, boolean dark) {
        VentryStyle selected = current;
        return (dark ? NIGHT : DAY)[selected.account == account ? selected.index : 0];
    }
    public static int pinTint(int account) {
        VentryStyle selected = current;
        if (selected.account != account || !selected.chats) return 0;
        return 0x1b000000 | (DAY[selected.index] & 0x00ffffff);
    }
}
