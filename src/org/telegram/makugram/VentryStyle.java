// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.makugram;

import android.content.SharedPreferences;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.UserConfig;

/** The draw path uses an immutable snapshot, updated when the account resumes or its settings change. */
public final class VentryStyle {
    static final int[] DAY = {0xff294fca, 0xff7840bb, 0xffaa325f, 0xff9c491b, 0xff006773};
    static final int[] NIGHT = {0xffa4baff, 0xffceafff, 0xffffa7cd, 0xffffbc89, 0xff79dde9};
    // A matched pair per finish. Preserve Telegram's day/night schedule and contrast of
    // all untouched keys (including paid features, status icons and per-chat themes).
    static final int SURFACE = 0, BACKDROP = 1, TEXT = 2, MUTED = 3;
    private static final int[][] PALETTES = {
        {0xfffafafa, 0xffe6e8eb, 0xff191c21, 0xff555d68}, // Graphite
        {0xff24272c, 0xff15171c, 0xfff3f5f7, 0xffb7bec8},
        {0xfff6f7ff, 0xffe3e7fb, 0xff141e3b, 0xff525e80}, // Midnight
        {0xff141d38, 0xff090e22, 0xfff3f5ff, 0xffadbce2},
        {0xffffffff, 0xffededed, 0xff0a0a0a, 0xff525252}, // Obsidian
        {0xff0b0b0c, 0xff000000, 0xfff9f9fa, 0xffb4b4ba},
        {0xfff5fcff, 0xffdaedf2, 0xff102636, 0xff455f6b}, // Glacier
        {0xff132b35, 0xff081a21, 0xffecfcff, 0xffaad0d9},
        {0xfffafaff, 0xffe1e9fa, 0xff1a2141, 0xff515b7c}, // Ventry Glass
        {0xff1a253e, 0xff0d1226, 0xfff4f6ff, 0xffbac7e8}
    };
    private static volatile VentryStyle current = new VentryStyle(-1, null);
    final int account, index, studio, radiusDp, opacityPercent, avatarDp, motionPercent;
    final boolean black, glass, motion, haptics, chats, profile, unreadMark;

    private VentryStyle(int id, SharedPreferences prefs) {
        account = id;
        int n = prefs == null ? 0 : prefs.getInt("v3Accent", 0);
        index = (n < 0 || n >= DAY.length) ? 0 : n;
        studio = bounded(prefs, "studioPreset", 0, 5, 0);
        radiusDp = bounded(prefs, "studioRadius", 4, 28, 17);
        opacityPercent = bounded(prefs, "studioOpacity", 55, 100, 85);
        avatarDp = bounded(prefs, "studioAvatar", 40, 56, 52);
        motionPercent = bounded(prefs, "studioMotion", 0, 150, 100);
        black = prefs != null && prefs.getBoolean("v3Amoled", false);
        glass = prefs != null && prefs.getBoolean("v3Glass", true);
        motion = prefs != null && prefs.getBoolean("v3Motion", true);
        haptics = prefs != null && prefs.getBoolean("v3Haptics", true);
        chats = prefs != null && prefs.getBoolean("v3ChatStyle", true);
        unreadMark = chats && prefs.getBoolean("v21UnreadMark", true);
        profile = prefs != null && prefs.getBoolean("v3ProfileStyle", true);
    }

    private static int bounded(SharedPreferences prefs, String key, int min, int max, int fallback) {
        int n = prefs == null ? fallback : prefs.getInt(key, fallback);
        return n < min || n > max ? fallback : n;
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
    public static boolean unreadMark(int account) {
        VentryStyle s = current;
        return s.unreadMark && s.account == account && account == UserConfig.selectedAccount;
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
        int alpha = selected.studio == 0 ? 27 : 27 * selected.opacityPercent / 100;
        return (alpha << 24) | (DAY[selected.index] & 0x00ffffff);
    }

    private boolean applies(int id) {
        return studio != 0 && account == id && id == UserConfig.selectedAccount;
    }

    public static long themeStamp() {
        VentryStyle s = current;
        // Even without a Studio theme a changed chat accent, AMOLED or account
        // invalidates Telegram's cached paints. Keep zero for an untouched account 0.
        if (s.account != UserConfig.selectedAccount) return 0L;
        long flags = (s.black ? 1 : 0) | (s.chats ? 0 : 2) | (s.unreadMark ? 0 : 4);
        if (s.studio == 0) return ((long) s.account << 40) | ((long) s.index << 28) | flags;
        return ((long) (s.account + 1) << 40) | ((long) s.studio << 32) | ((long) s.index << 28)
                | ((long) s.radiusDp << 22) | ((long) s.avatarDp << 15)
                | ((long) s.opacityPercent << 8) | flags;
    }

    public static boolean custom(int account) { return current.applies(account); }

    public static int radius(int account, int fallbackDp) {
        VentryStyle s = current;
        return s.applies(account) ? s.radiusDp : fallbackDp;
    }

    public static int avatar(int account, int fallbackDp) {
        VentryStyle s = current;
        return s.applies(account) ? s.avatarDp : fallbackDp;
    }

    public static int duration(int account, int fallbackMs) {
        VentryStyle s = current;
        return s.applies(account) ? (s.motion ? Math.round(fallbackMs * (s.motionPercent / 100f)) : 0) : fallbackMs;
    }

    public static int glassAlpha(int account, int fallback) {
        VentryStyle s = current;
        return s.applies(account) ? fallback * s.opacityPercent / 100 : fallback;
    }

    static int palette(int preset, boolean dark, int role, int opacity, int accent) {
        int base = PALETTES[(preset - 1) * 2 + (dark ? 1 : 0)][role];
        if (role != SURFACE || opacity == 100) return base;
        // Precompose translucent panels to keep the root opaque while scrolling.
        int tint = DAY[accent];
        int weight = (100 - opacity) / (dark ? 2 : 4);
        int color = 0xff000000;
        for (int shift = 0; shift <= 16; shift += 8) {
            color |= (((base >> shift & 255) * (100 - weight) +
                    (tint >> shift & 255) * weight) / 100) << shift;
        }
        return color;
    }

    private static int tone(int id, int fallback, int role) {
        VentryStyle s = current;
        if (!s.applies(id)) return fallback;
        boolean darkColor = ((fallback >> 16 & 255) * 3 + (fallback >> 8 & 255) * 6 + (fallback & 255)) < 1280;
        boolean dark = role < TEXT ? darkColor : !darkColor;
        return (fallback & 0xff000000) | (palette(s.studio, dark, role, s.opacityPercent, s.index) & 0x00ffffff);
    }

    public static int surface(int account, int fallback) { return tone(account, fallback, SURFACE); }
    public static int backdrop(int account, int fallback) { return tone(account, fallback, BACKDROP); }
    public static int text(int account, int fallback) { return tone(account, fallback, TEXT); }
    public static int muted(int account, int fallback) { return tone(account, fallback, MUTED); }

    public static int themeColor(int account, int fallback, boolean dark, int role) {
        VentryStyle s = current;
        if (!s.applies(account)) return fallback;
        int paint = role == 4 ? (dark ? NIGHT : DAY)[s.index]
                : palette(s.studio, dark, role, s.opacityPercent, s.index);
        return (fallback & 0xff000000) | (paint & 0x00ffffff);
    }
}
