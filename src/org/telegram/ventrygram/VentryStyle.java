// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.ventrygram;

import android.content.SharedPreferences;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.UserConfig;

/** The draw path uses an immutable snapshot, updated when the account resumes or its settings change. */
public final class VentryStyle {
    // Shared by Telegram's native chat palette and the Studio preview.
    public static final int AMOLED_IN = 0xff14161c, AMOLED_OUT = 0xff253454, AMOLED_MUTED = 0xffbdc4d2;
    static final int[] DAY = {0xff294fca, 0xff7840bb, 0xffa02e5b, 0xff924219, 0xff006272};
    static final int[] NIGHT = {0xffa4baff, 0xffceafff, 0xffffa7cd, 0xffffbc89, 0xff79dde9};
    // A matched pair per finish. Preserve Telegram's day/night schedule and contrast of
    // all untouched keys (including paid features, status icons and per-chat themes).
    static final int SURFACE = 0, BACKDROP = 1, TEXT = 2, MUTED = 3;
    private static final int[][] PALETTES = {
        {0xfffafafa, 0xffe6e8eb, 0xff191c21, 0xff4c535d}, // Graphite
        {0xff24272c, 0xff15171c, 0xfff3f5f7, 0xffbbc2cd},
        {0xfff6f7ff, 0xffe3e7fb, 0xff141e3b, 0xff474f6d}, // Midnight
        {0xff141d38, 0xff090e22, 0xfff3f5ff, 0xffb1c0e8},
        {0xffffffff, 0xffededed, 0xff0a0a0a, 0xff525252}, // Obsidian
        {0xff0b0b0c, 0xff000000, 0xfff9f9fa, 0xffb4b4ba},
        {0xfff5fcff, 0xffdaedf2, 0xff102636, 0xff3f5662}, // Glacier
        {0xff132b35, 0xff081a21, 0xffecfcff, 0xffaad0d9},
        {0xfffafaff, 0xffe1e9fa, 0xff1a2141, 0xff45516e}, // Ventry Glass
        {0xff1a253e, 0xff0d1226, 0xfff4f6ff, 0xffbac7e8}
    };
    private static volatile VentryStyle current = new VentryStyle(-1, null);
    final int account, index, studio, radiusDp, opacityPercent, avatarDp, motionPercent;
    final int hex, shape, navigation, density, inBubble, outBubble, spacing, clock;
    final int inTint, outTint, navTint, previewSize, rowGap, navOrder, navIcons, glassMode;
    private final int dayIn, dayOut, nightIn, nightOut, dayNav, nightNav;
    final boolean mini;
    private final int dayAccent, nightAccent;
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
        unreadMark = prefs != null && prefs.getBoolean("v21UnreadMark", true);
        hex = studio == 0 ? -1 : bounded(prefs, "studioHex", -1, 0xffffff, -1);
        shape = bounded(prefs, "studioShape", 0, 2, 0);
        navigation = bounded(prefs, "studioTabs", 0, 2, 0);
        density = prefs != null && prefs.getBoolean("compactChatList", false)
                ? 1 + bounded(prefs, "studioTight", 0, 1, 0) : 0;
        inBubble = bounded(prefs, "studioInBubble", 0, 17, 12);
        outBubble = bounded(prefs, "studioOutBubble", 0, 17, 12);
        spacing = bounded(prefs, "studioSpacing", 0, 6, 0);
        clock = bounded(prefs, "studioClock", 0, 2, 0);
        mini = bounded(prefs, "studioProfileMini", 0, 1, 0) == 1;
        dayAccent = readableAccent(hex, false, index);
        nightAccent = readableAccent(hex, true, index);
        inTint = bounded(prefs, "studioInTint", -1, 0xffffff, -1);
        outTint = bounded(prefs, "studioOutTint", -1, 0xffffff, -1);
        navTint = bounded(prefs, "studioNavTint", -1, 0xffffff, -1);
        previewSize = bounded(prefs, "studioPreviewSize", 0, 3, 0);
        navOrder = bounded(prefs, "studioNavOrder", 0, 24, 0);
        navIcons = bounded(prefs, "studioNavIcons", 0, 1, 0);
        glassMode = bounded(prefs, "studioGlassMode", 0, 2, 0);
        rowGap = bounded(prefs, "studioRowGap", 0, 4, 0);
        dayIn = readableTint(inTint, false, 0);
        dayOut = readableTint(outTint, false, 0);
        nightIn = readableTint(inTint, true, 0);
        nightOut = readableTint(outTint, true, 0);
        dayNav = navTint == -1 ? dayAccent : readableAccent(navTint, false, index);
        nightNav = navTint == -1 ? nightAccent : readableAccent(navTint, true, index);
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
                    VentrySettings.prefs(ApplicationLoader.applicationContext, user) : null);
        } catch (ClassCastException invalid) {
            current = new VentryStyle(-1, null);
        }
    }

    public static boolean activeBlack() {
        VentryStyle selected = current;
        return selected != null && selected.black && selected.account == UserConfig.selectedAccount;
    }
    /** AMOLED is also the dark finish of the Obsidian preset. No I/O while drawing. */
    public static boolean darkChatRequested() {
        VentryStyle s = current;
        return s != null && s.account == UserConfig.selectedAccount && s.usesBlack(s.studio);
    }

    boolean usesBlack(int preset) { return black || preset == 3; }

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
        if (selected.account != account || account != UserConfig.selectedAccount) return dark ? NIGHT[0] : DAY[0];
        return dark ? selected.nightAccent : selected.dayAccent;
    }
    public static int pinTint(int account) {
        VentryStyle selected = current;
        if (selected.account != account || !selected.chats) return 0;
        int alpha = selected.studio == 0 ? 27 : 27 * selected.opacityPercent / 100;
        return (alpha << 24) | (selected.dayAccent & 0x00ffffff);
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
        long base = ((long) (s.account + 1) << 40) | ((long) s.studio << 32) | ((long) s.index << 28)
                | ((long) s.radiusDp << 22) | ((long) s.avatarDp << 15)
                | ((long) s.opacityPercent << 8) | flags;
        long extras = (((((s.hex + 1L) * 3 + s.shape) * 3 + s.navigation) * 3 + s.density) * 18
                + s.inBubble) * 18 + s.outBubble;
        extras = (((extras * 7 + s.spacing) * 2 + (s.mini ? 1 : 0)) * 3 + s.clock);
        extras = ((extras * 5 + s.rowGap) * 4 + s.previewSize) * 31 + s.inTint;
        extras = (extras * 100000007L + s.outTint) * 100000007L + s.navTint;
        extras = (extras * 25 + s.navOrder) * 2 + s.navIcons;
        extras = extras * 3 + s.glassMode;
        return base ^ extras * 0x9E3779B97F4A7C15L;
    }

    public static boolean custom(int account) { return current.applies(account); }

    public static int radius(int account, int fallbackDp) {
        VentryStyle s = current;
        return s.applies(account) ? s.radiusDp : fallbackDp;
    }

    static int avatarFor(int diameter, int density) {
        return density == 0 ? diameter : Math.min(diameter, density == 1 ? 44 : 40);
    }

    static int avatarRadius(int shape, int radius) {
        return shape == 1 ? 28 : shape == 2 ? 5 : radius;
    }

    public static int portraitRadius(int account, int fallbackDp) {
        VentryStyle s = current;
        return s.applies(account) ? avatarRadius(s.shape, s.radiusDp) : fallbackDp;
    }

    // ProfileActivity scales a 100dp source instead of binding a 56dp list thumbnail.
    public static int profileRadius(int account, int fallbackDp) {
        VentryStyle s = current;
        if (!s.applies(account)) return fallbackDp;
        return s.shape == 1 ? 50 : avatarRadius(s.shape, s.radiusDp);
    }

    // Rank 0 preserves the original dynamic order (News precedes Chats when enabled).
    // Ranks 1..24 store permutations of the four logical slots, never an account's tab data.
    private static final int[] TAB_STEPS = {6, 2, 1}; // 3!, 2!, 1!

    static int[] tabSlots(int code) {
        int[] slots = {0, 1, 2, 3};
        int rank = code >= 1 && code <= 24 ? code - 1 : 0;
        for (int i = 0; i < TAB_STEPS.length; i++) {
            int step = TAB_STEPS[i];
            int j = i + rank / step;
            rank %= step;
            int value = slots[j];
            System.arraycopy(slots, i, slots, i + 1, j - i);
            slots[i] = value;
        }
        return slots;
    }

    static int tabCode(int[] slots) {
        int code = 1;
        for (int i = 0; i < TAB_STEPS.length; i++) {
            int step = TAB_STEPS[i];
            for (int j = i + 1; j < 4; j++) if (slots[j] < slots[i]) code += step;
        }
        return code;
    }

    public static int[] mainTabs(int account, int[] nativeOrder) {
        VentryStyle s = current;
        if (!s.applies(account) || s.navOrder == 0) return nativeOrder;
        int[] indices = new int[6];
        int i = 0;
        for (int slot : tabSlots(s.navOrder)) {
            switch (slot) {
                case 0: indices[i++] = 0; break; // Chats
                case 1: indices[i++] = 1; indices[i++] = 2; break; // News or Contacts
                case 2: indices[i++] = 3; indices[i++] = 4; break; // Settings or Calls
                case 3: indices[i++] = 5; break; // Profile
            }
        }
        return indices;
    }

    /** Telegram chooses hardware/software fallbacks. Lite mode does not request live tab captures. */
    public static int glassMode(int account, boolean lite) {
        VentryStyle s = current;
        return lite ? 2 : s.applies(account) ? s.glassMode : 0;
    }

    public static boolean tabIcons(int account) {
        VentryStyle s = current;
        return s.applies(account) && s.navIcons == 1;
    }

    public static int navigation(int account) {
        VentryStyle s = current;
        return s.applies(account) ? s.navigation : 0;
    }

    public static int navigationColor(int account, boolean dark) {
        VentryStyle s = current;
        return s.applies(account) ? (dark ? s.nightNav : s.dayNav) : accent(account, dark);
    }

    public static int previewSize(int account) {
        VentryStyle s = current;
        return s.applies(account) && s.chats && s.previewSize != 0 ? 13 + s.previewSize : 0;
    }

    public static int rowGap(int account) {
        VentryStyle s = current;
        return s.applies(account) && s.chats ? s.rowGap : 0;
    }

    public static int bubbleColor(int account, boolean out, boolean dark, int fallback) {
        VentryStyle s = current;
        if (!s.applies(account)) return fallback;
        int tint = out ? (dark ? s.nightOut : s.dayOut) : (dark ? s.nightIn : s.dayIn);
        return tint == 0 ? fallback : tint;
    }

    public static boolean miniProfile(int account) {
        VentryStyle s = current;
        return s.applies(account) && s.profile && s.mini;
    }

    public static boolean tight(int account) {
        VentryStyle s = current;
        return s.applies(account) && s.density == 2;
    }

    public static int bubble(int account, boolean out, int fallback) {
        VentryStyle s = current;
        return s.applies(account) ? (out ? s.outBubble : s.inBubble) : fallback;
    }

    public static int spacing(int account) {
        VentryStyle s = current;
        return s.applies(account) ? s.spacing : 0;
    }

    public static int clock(int account, int fallback, boolean dark) {
        VentryStyle s = current;
        if (!s.applies(account) || s.clock == 0) return fallback;
        return s.clock == 1 ? accent(account, dark) : themeColor(account, fallback, dark, TEXT);
    }

    public static int compactAvatar(int account, int fallback) {
        VentryStyle s = current;
        return s.applies(account) && s.chats ? avatarFor(s.avatarDp, Math.max(1, s.density)) : fallback;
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

    private static double channel(int value) {
        double x = (value & 255) / 255.0;
        return x <= .04045 ? x / 12.92 : Math.pow((x + .055) / 1.055, 2.4);
    }

    private static double luminance(int color) {
        return .2126 * channel(color >> 16) + .7152 * channel(color >> 8) + .0722 * channel(color);
    }

    // At least 3:1 on both boundaries, even with a custom Telegram palette.
    static int toggleTrack(int surface, int accent, boolean on) {
        int track = on ? accent | 0xff000000 : 0xff81868e;
        double a = luminance(surface) + .05, b = luminance(track) + .05;
        if (Math.max(a, b) >= 3 * Math.min(a, b)) return track;
        return toggleThumb(surface);
    }

    static int toggleThumb(int track) {
        return luminance(track) <= .30 ? 0xffffffff : 0xff000000;
    }

    // Compute once per style snapshot. Keep the chosen hue if it already contrasts
    // with the active surface, otherwise move towards the legible endpoint.
    static int readableAccent(int rgb, boolean dark, int index) {
        if (rgb < 0) return (dark ? NIGHT : DAY)[index];
        return adjustTone(rgb, dark, dark ? .50 : .09);
    }

    // Keep links, message text, and the weakest timestamp readable on the same surface.
    // Native rows use the cached results. Studio only performs the calculation on draft changes.
    static int readableTint(int rgb, boolean dark, int fallback) {
        if (rgb < 0) return fallback;
        return adjustTone(rgb, !dark, dark ? .055 : .78);
    }

    private static int adjustTone(int rgb, boolean lighter, double threshold) {
        for (int step = 0; step <= 32; step++) {
            int end = lighter ? 255 * step : 0;
            int r = ((rgb >> 16 & 255) * (32 - step) + end) / 32;
            int g = ((rgb >> 8 & 255) * (32 - step) + end) / 32;
            int b = ((rgb & 255) * (32 - step) + end) / 32;
            double y = .2126 * channel(r) + .7152 * channel(g) + .0722 * channel(b);
            if (lighter ? y >= threshold : y <= threshold) return 0xff000000 | r << 16 | g << 8 | b;
        }
        return lighter ? 0xffffffff : 0xff000000;
    }

    static int palette(int preset, boolean dark, int role, int opacity, int accent) {
        return tintedPalette(preset, dark, role, opacity, DAY[accent]);
    }

    static int tintedPalette(int preset, boolean dark, int role, int opacity, int tint) {
        int base = PALETTES[(preset - 1) * 2 + (dark ? 1 : 0)][role];
        if (role != SURFACE || opacity == 100) return base;
        // Precompose translucent panels to keep the root opaque while scrolling.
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
        return themeColor(id, fallback, dark, role);
    }

    public static int surface(int account, int fallback) { return tone(account, fallback, SURFACE); }
    public static int backdrop(int account, int fallback) { return tone(account, fallback, BACKDROP); }
    public static int text(int account, int fallback) { return tone(account, fallback, TEXT); }
    public static int muted(int account, int fallback) { return tone(account, fallback, MUTED); }

    public static int themeColor(int account, int fallback, boolean dark, int role) {
        VentryStyle s = current;
        if (!s.applies(account)) return fallback;
        if (s.black && dark && role == BACKDROP) return fallback & 0xff000000;
        int paint = role == 4 ? (dark ? s.nightAccent : s.dayAccent)
                : tintedPalette(s.studio, dark, role, s.opacityPercent, s.dayAccent);
        return (fallback & 0xff000000) | (paint & 0x00ffffff);
    }
}
