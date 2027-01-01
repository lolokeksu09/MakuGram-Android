// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.ventrygram;

import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.text.TextUtils;
import java.lang.ref.WeakReference;
import java.util.List;
import org.telegram.messenger.MessageObject;
import org.telegram.ui.ChatActivity;

/** Owned by a ChatActivity. No global cache and no saved message content on disk. */
public final class VentryEdits {
    static final String KEY = "v30Work.edits";
    private SharedPreferences observed;
    private VentryRevisions log;
    private WeakReference<AlertDialog> panel;
    private int panelId;
    private final SharedPreferences.OnSharedPreferenceChangeListener watcher = (p, key) -> {
        if (KEY.equals(key) || VentryChatActions.Rules.privacyChanged(key)) clear();
    };

    static boolean enabled(SharedPreferences prefs) {
        try {
            return prefs != null && prefs.getBoolean(KEY, false);
        } catch (ClassCastException badSetting) {
            return false;
        }
    }

    static boolean plain(MessageObject m) {
        if (m == null || m.messageOwner == null || m.type != MessageObject.TYPE_TEXT || m.translated
                || m.messageOwner.ttl != 0 || m.messageOwner.ttl_period != 0 || m.messageOwner.destroyTime != 0
                || m.messageOwner.destroyTimeMillis != 0 || m.messageOwner.fwd_from != null
                || m.messageOwner.rich_message != null || TextUtils.isEmpty(m.messageOwner.message)
                || !TextUtils.equals(m.messageText, m.messageOwner.message)) return false;
        if (m.messageOwner.entities != null) for (Object e : m.messageOwner.entities) {
            if (e instanceof org.telegram.tgnet.TLRPC.TL_messageEntitySpoiler) return false;
        }
        return true;
    }

    public void replace(ChatActivity chat, MessageObject old, MessageObject next, boolean regular) {
        if (old == null || old.messageOwner == null) return;
        final int id = old.getId();
        if (id == panelId) close();
        if (next == null || next.messageOwner == null || !regular || chat.isPaused()
                || old.getDialogId() != next.getDialogId() || old.getId() != next.getId()
                || old.getFromChatId() != next.getFromChatId() || old.messageOwner.date != next.messageOwner.date) {
            if (log != null) log.remove(id);
            return;
        }
        if (log == null && (next.messageOwner.edit_date <= 0
                || TextUtils.equals(old.messageOwner.message, next.messageOwner.message))) return;
        SharedPreferences prefs = VentryControl.prefs(chat.getCurrentAccount());
        if (!enabled(prefs) || !plain(old) || !plain(next) || !VentryChatActions.canUse(chat, old)
                || !VentryChatActions.canUse(chat, next)) {
            if (log != null) log.remove(id);
            return;
        }
        if (observed != prefs) {
            clear();
            observed = prefs;
            observed.registerOnSharedPreferenceChangeListener(watcher);
            log = new VentryRevisions();
        }
        log.edit(Port120.owner(chat.getCurrentAccount()), chat.getDialogId(), id, old.getFromChatId(),
                old.messageOwner.date, old.messageOwner.edit_date, next.messageOwner.edit_date,
                old.messageOwner.message, next.messageOwner.message);
    }

    List<VentryRevisions.Entry> versions(long owner, MessageObject m) {
        if (log == null || !enabled(observed) || !plain(m)) return java.util.Collections.emptyList();
        return log.get(owner, m.getDialogId(), m.getId(), m.getFromChatId(), m.messageOwner.date);
    }

    void track(AlertDialog next, int id) {
        close();
        panel = new WeakReference<>(next);
        panelId = id;
    }

    public void removed(List<Integer> ids) {
        if (ids == null || panel == null && log == null) return;
        for (Integer id : ids) {
            if (id == null) continue;
            if (log != null) log.remove(id);
            if (panelId == id) close();
        }
    }

    private void close() {
        AlertDialog d = panel == null ? null : panel.get();
        panel = null;
        panelId = 0;
        if (d != null && d.isShowing()) d.dismiss();
    }

    public void clear() {
        close();
        if (observed != null) observed.unregisterOnSharedPreferenceChangeListener(watcher);
        observed = null;
        if (log != null) log.clear();
        log = null;
    }
}
