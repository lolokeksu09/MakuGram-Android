// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.ventrygram;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.widget.Toast;
import java.util.Map;
import java.util.UUID;
import org.telegram.messenger.UserConfig;

/** Calendar sees only a random local reference. No routing across accounts or devices. */
public final class VentryReminder {
    private VentryReminder() {}
    private static final String KEY = "v30Work.reminder.";
    private static final String LINK = "tg://openmessage?ventry_ref=";
    private static final long GRACE = 30L * 24 * 60 * 60 * 1000;

    static String create(Context c, int account, long owner, long peer, int id, long at) {
        if (owner <= 0 || owner != Port120.owner(account) || UserConfig.selectedAccount != account ||
                id <= 0 || peer == 0 || peer == Long.MIN_VALUE || at <= 0 || at > Long.MAX_VALUE - GRACE) return null;
        SharedPreferences p = HiddenStore.prefs(c, owner);
        SharedPreferences.Editor change = p.edit();
        int count = 0;
        long now = System.currentTimeMillis();
        for (Map.Entry<String, ?> pair : p.getAll().entrySet()) {
            if (!pair.getKey().startsWith(KEY)) continue;
            if (decode(pair.getValue(), now) == null) change.remove(pair.getKey());
            else count++;
        }
        if (count >= 256) {
            Toast.makeText(c, Port120.tr("Достигнут лимит напоминаний", "Reminder limit reached"), Toast.LENGTH_SHORT).show();
            return null;
        }
        String token = UUID.randomUUID().toString();
        change.putString(KEY + token, peer + "/" + id + "/" + (at + GRACE)).apply();
        return LINK + token;
    }

    static void discard(Context c, long owner, String link) {
        if (owner > 0 && link.startsWith(LINK))
            HiddenStore.prefs(c, owner).edit().remove(KEY + link.substring(LINK.length())).apply();
    }

    static long[] decode(Object value, long now) {
        if (!(value instanceof String text) || text.length() > 56) return null;
        String[] parts = text.split("/", -1);
        if (parts.length != 3) return null;
        try {
            long peer = Long.parseLong(parts[0]);
            int id = Integer.parseInt(parts[1]);
            if (peer == 0 || peer == Long.MIN_VALUE || id <= 0 || Long.parseLong(parts[2]) <= now) return null;
            return new long[]{peer, id};
        } catch (NumberFormatException invalid) { return null; }
    }

    public static long[] resolve(Context c, int account, Uri uri) {
        long owner = Port120.owner(account);
        String token = uri.getQueryParameter("ventry_ref");
        if (owner > 0 && account == UserConfig.selectedAccount && token != null && token.length() == 36 &&
                uri.getQueryParameterNames().size() == 1 && uri.getQueryParameters("ventry_ref").size() == 1 &&
                token.matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")) {
            SharedPreferences prefs = HiddenStore.prefs(c, owner);
            try {
                long[] target = decode(prefs.getString(KEY + token, null), System.currentTimeMillis());
                if (target != null && !VentrySettings.streamerMode(c, owner) &&
                        new VentryChatActions.Visibility(c, account, owner).visible(target[0])) return target;
            } catch (ClassCastException badState) {
                // Invalid local state must not select a different account or dialog.
            }
        }
        Toast.makeText(c, Port120.tr("Напоминание недоступно. Проверьте аккаунт и доступ к чату.",
                "Reminder unavailable. Check your account and chat access."), Toast.LENGTH_LONG).show();
        return null;
    }
}
