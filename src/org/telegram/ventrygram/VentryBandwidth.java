// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.ventrygram;

import android.content.SharedPreferences;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.UserConfig;

/** Only accessed on Telegram's download stage queue. No sleeping or request cancellation. */
public final class VentryBandwidth {
    static final String KEY = "v31DocumentKiB";
    private static final VentryBandwidth[] slots = new VentryBandwidth[UserConfig.MAX_ACCOUNT_COUNT];
    private final TransferPace pace = new TransferPace();
    private final long owner;
    private int currentLimit;
    private final SharedPreferences preferences;

    private VentryBandwidth(long id) {
        owner = id;
        preferences = VentrySettings.prefs(ApplicationLoader.applicationContext, id);
    }
    static int limit(SharedPreferences preferences) {
        try { return TransferPace.valid(preferences.getInt(KEY, 0)); }
        catch (ClassCastException e) { return 0; }
    }
    public static VentryBandwidth active(int account) {
        long user = Port120.owner(account);
        if (user <= 0 || ApplicationLoader.applicationContext == null) return null;
        VentryBandwidth current = slots[account];
        if (current == null || current.owner != user) slots[account] = current = new VentryBandwidth(user);
        int limit = limit(current.preferences);
        if (current.currentLimit != limit) {
            current.currentLimit = limit;
            current.pace.remaining(user, limit, 0);
        }
        return limit == 0 ? null : current;
    }
    public long remaining(long now) { return pace.remaining(owner, currentLimit, now); }
    public void sent(int bytes, long now) { pace.sent(bytes, now); }
}
