// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.ventrygram;

import android.content.Context;
import android.content.SharedPreferences;
import android.widget.CheckBox;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.ConnectionsManager;

/** tgnet keeps the main session awake when pushConnection is set. No polling or new service. */
public final class VentryDelivery {
    private VentryDelivery() {}
    private static final String KEY = "pushConnection";

    // Can run inside the ConnectionsManager constructor. Do not initialize another controller here.
    private static SharedPreferences settings(Context context, int account) {
        return context.getSharedPreferences(account == 0 ? "Notifications" : "Notifications" + account, Context.MODE_PRIVATE);
    }

    public static boolean enabled(int account) {
        Context context = ApplicationLoader.applicationContext;
        if (context == null || account < 0 || account >= UserConfig.MAX_ACCOUNT_COUNT) return false;
        try {
            SharedPreferences p = settings(context, account);
            if (p.contains(KEY)) return p.getBoolean(KEY, false);
            if (!ApplicationLoader.getPushProvider().hasServices()) return true;
            return context.getSharedPreferences(account == 0 ? "mainconfig" : "mainconfig" + account,
                    Context.MODE_PRIVATE).getBoolean("backgroundConnection", false);
        } catch (ClassCastException badSetting) {
            return false;
        }
    }

    static void render(VentrySettingsActivity page) {
        final int account = page.getCurrentAccount();
        CheckBox toggle = page.toggle(page.tr("Фоновое соединение Telegram", "Telegram background connection"), enabled(account));
        toggle.setTag("v36-background-connection");
        toggle.setOnCheckedChangeListener((button, on) -> {
            if (!page.accountValid() || UserConfig.selectedAccount != account || page.isPaused()) return;
            settings(button.getContext(), account).edit().putBoolean(KEY, on).apply();
            ConnectionsManager.getInstance(account).setPushConnectionEnabled(on);
        });
        page.label(page.tr("Действует для этого аккаунта. Без Firebase помогает получать уведомления в фоне, но может увеличить расход заряда. Android может задерживать сообщения в режиме сна.",
            "Applies to this account. Helps receive notifications without Firebase and may use more battery. Android may delay messages during sleep."), false);
    }
}
