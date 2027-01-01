/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.ventrygram;

import android.content.Context;
import android.content.SharedPreferences;

/** Stable storage contract for legacy MASK/FULL lists. Reads never migrate or erase data. */
public final class HiddenStore {
    private HiddenStore() {}
    private static final HiddenUsers.ParseCache HIDDEN_CACHE = new HiddenUsers.ParseCache(16);
    // Hot list and message filters alternate between an Activity and the application.
    // Cache handles only. Every flag is read live, including edits made on another page.
    private static final class Handle {
        final long owner;
        final java.lang.ref.WeakReference<Context> context;
        final SharedPreferences value;
        Handle(Context context, long owner, SharedPreferences value) {
            this.owner = owner;
            this.context = new java.lang.ref.WeakReference<>(context);
            this.value = value;
        }
    }
    private static volatile Handle first, second;
    static SharedPreferences prefs(Context context, long userId) {
        if (userId <= 0) throw new IllegalArgumentException("Invalid user ID");
        Handle a = first, b = second;
        if (a != null && a.owner == userId && a.context.get() == context) return a.value;
        if (b != null && b.owner == userId && b.context.get() == context) return b.value;
        SharedPreferences p = context.getSharedPreferences("makugram_user_" + userId, Context.MODE_PRIVATE);
        second = a;
        first = new Handle(context,userId,p);
        return p;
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

    /** Main-thread subscription scoped to a single visible consumer and account. */
    public static final class Watch implements SharedPreferences.OnSharedPreferenceChangeListener {
        private SharedPreferences source;
        private Runnable refresh;
        private final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
        private final Runnable deliver = () -> {
            if (refresh != null) refresh.run();
        };

        public void start(Context context, long owner, Runnable action) {
            stop();
            if (context == null || owner <= 0) return;
            source = prefs(context.getApplicationContext(), owner);
            refresh = action;
            source.registerOnSharedPreferenceChangeListener(this);
        }

        public void stop() {
            handler.removeCallbacks(deliver);
            if (source != null) source.unregisterOnSharedPreferenceChangeListener(this);
            source = null;
            refresh = null;
        }

        @Override public void onSharedPreferenceChanged(SharedPreferences prefs, String key) {
            if (prefs != source || refresh == null) return;
            if (key == null || key.equals("hiddenUsersEnabled") || key.equals("fullHiddenUsersEnabled")
                    || key.equals("hiddenUsersEntriesV1") || key.equals("fullHiddenUsersEntriesV1")) {
                handler.removeCallbacks(deliver);
                handler.post(deliver);
            }
        }
    }
}
