// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.ventrygram;

import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.Set;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.MessagesController;
import org.telegram.tlgen.TLGen_Dialog;
import org.telegram.tlgen.TLGen_User;

/** Explicit opt-in exceptions for ordinary private-dialog read receipts only. */
public final class VentryGhost {
    private VentryGhost() {}
    static final String KEY = "v20ReadExceptions";
    private static final Object STATUS = new Object();

    private static boolean protectedMode(SharedPreferences p) {
        try {
            return p.getBoolean("streamerMode", false) || p.getBoolean(DesktopOptions.TIMER_ACTIVE, false)
                    || p.contains("v3ProfileBaseline");
        } catch (ClassCastException malformed) {
            return true;
        }
    }

    private static Set<String> selected(SharedPreferences p) {
        return p.getStringSet(KEY, Collections.emptySet());
    }

    private static boolean eligible(int account, long owner, long did) {
        return eligible(account, owner, did, new VentryChatActions.Visibility(ApplicationLoader.applicationContext, account, owner));
    }

    private static boolean eligible(int account, long owner, long did, VentryChatActions.Visibility visibility) {
        if (!DialogObject.isUserDialog(did) || did == owner || !visibility.visible(did)) return false;
        TLGen_User user = MessagesController.getInstance(account).getUser(did);
        return user != null && !user.bot && !user.deleted;
    }

    /** Called both at enqueue and before transmission. Slots changing owners fail closed. */
    public static boolean blockRead(int account, long did) {
        if (!Port120.ghost(account, "ghostMarkRead")) return false;
        try {
            long owner = Port120.owner(account);
            SharedPreferences p = VentryControl.prefs(account);
            if (p == null || protectedMode(p) || !selected(p).contains(Long.toString(did))) return true;
            return !VentryControlPolicy.allowReceipt(owner, Port120.owner(account), did,
                    eligible(account, owner, did), protectedMode(p), selected(p).contains(Long.toString(did)));
        } catch (RuntimeException unavailable) {
            return true;
        }
    }

    static void status(VentrySettingsActivity page) {
        page.label("", true).setTag(STATUS);
        refresh(page);
        VentryProfiles.quick(page);
    }

    static void refresh(VentrySettingsActivity page) {
        if (page.content == null || !page.accountValid()) return;
        TextView status = page.content.findViewWithTag(STATUS);
        SharedPreferences p = VentryControl.prefs(page.getCurrentAccount());
        if (status == null || p == null) return;
        int mask = DesktopOptions.mask(p);
        String state = mask == 0 && DesktopOptions.typingOnly(p, mask)
                ? page.tr("скрыт только набор текста", "typing only")
                : mask == 0 ? page.tr("выключена", "off")
                : mask == DesktopOptions.ALL ? page.tr("включена", "on")
                : page.tr("активно ", "active ") + Integer.bitCount(mask) + "/4";
        long until = VentryProfiles.deadline(page.getCurrentAccount(), page.userId);
        if (until > 0) state += page.tr(" до ", " until ") +
                android.text.format.DateFormat.getTimeFormat(page.content.getContext()).format(new Date(until));
        if ((mask & 2) != 0 && !protectedMode(p) && !selected(p).isEmpty()) state += page.tr(" · с исключениями", " · with exceptions");
        if (!StreamerPreferences.enabled(p) && VentryGhostPeers.active(p)) {
            if (mask == 0 && !DesktopOptions.typingOnly(p,mask)) state = page.tr("только по чатам", "per chat only");
            else state += page.tr(" · правила чатов", " · chat rules");
        }
        status.setText(page.tr("Невидимка · ", "Ghost · ") + state);
    }

    private static boolean current(VentrySettingsActivity page, SharedPreferences p) {
        return page.content != null && page.getParentActivity() != null && !page.isPaused() && page.accountValid()
                && p == VentryControl.prefs(page.getCurrentAccount());
    }

    private static void update(VentrySettingsActivity page, SharedPreferences p, long did, boolean allow) {
        if (!current(page, p)) return;
        int account = page.getCurrentAccount();
        if (allow && (protectedMode(p) || !eligible(account, page.userId, did) || VentryGhostPeers.read(account,did))) return;
        HashSet<String> ids = new HashSet<>(selected(p));
        if (did == 0) ids.clear();
        else if (allow) ids.add(Long.toString(did));
        else ids.remove(Long.toString(did));
        if (ids.isEmpty()) p.edit().remove(KEY).apply();
        else p.edit().putStringSet(KEY, ids).apply();
        Port120.ghostChanged(account, page.userId, 2, 0);
        page.refreshV3();
    }

    private static void choose(VentrySettingsActivity page, SharedPreferences p) {
        if (!current(page, p) || protectedMode(p)) return;
        int account = page.getCurrentAccount();
        ArrayList<String> labels = new ArrayList<>();
        ArrayList<Long> peers = new ArrayList<>();
        Set<String> existing = selected(p);
        Set<Long> known = new HashSet<>();
        VentryChatActions.Visibility visibility = new VentryChatActions.Visibility(page.content.getContext(), account, page.userId);
        MessagesController controller = MessagesController.getInstance(account);
        for (int folder = 0; folder <= 1; folder++) {
            for (TLGen_Dialog row : controller.getDialogs(folder)) {
                if (row == null || !known.add(row.id) || !eligible(account, page.userId, row.id, visibility)) continue;
                String name = DialogObject.getName(account, row.id);
                if (name == null || name.isEmpty()) continue;
                labels.add((existing.contains(Long.toString(row.id)) ? "✓  " : "") + name);
                peers.add(row.id);
            }
        }
        if (peers.isEmpty()) {
            Toast.makeText(page.content.getContext(), page.tr("Нет подходящих личных чатов", "No eligible private chats"), Toast.LENGTH_SHORT).show();
            return;
        }
        AlertDialog picker = new AlertDialog.Builder(page.getParentActivity()).setTitle(page.tr("Личные чаты", "Private chats"))
                .setItems(labels.toArray(new String[0]), (dialog, index) -> {
                    long did = peers.get(index);
                    if (!current(page, p) || protectedMode(p) || !existing.equals(selected(p))
                            || !eligible(account, page.userId, did)) return;
                    if (existing.contains(Long.toString(did))) {
                        update(page, p, did, false);
                        return;
                    }
                    if (VentryGhostPeers.read(account, did)) {
                        Toast.makeText(page.content.getContext(), page.tr("Сначала отключите скрытие прочтения в правилах этого чата.",
                                "Disable the chat's own read protection first."), Toast.LENGTH_LONG).show();
                        return;
                    }
                    AlertDialog confirmation = new AlertDialog.Builder(page.getParentActivity()).setTitle(labels.get(index))
                            .setMessage(page.tr("Этот собеседник сможет видеть галочки прочтения даже при ручном включении невидимки.",
                                    "This person will see read receipts even when you turn on Ghost manually."))
                            .setNegativeButton(android.R.string.cancel, null)
                            .setPositiveButton(page.tr("Разрешить", "Allow"), (confirm, which) -> {
                                if (existing.equals(selected(p))) update(page, p, did, true);
                            }).create();
                    if (VentryChatActions.protectDialog(confirmation, p)) page.showDialog(confirmation);
                }).setNegativeButton(android.R.string.cancel, null).create();
        if (VentryChatActions.protectDialog(picker, p)) page.showDialog(picker);
    }

    static void render(VentrySettingsActivity page) {
        SharedPreferences p = VentryControl.prefs(page.getCurrentAccount());
        if (p == null || !page.accountValid()) return;
        status(page);
        VentryGhostPeers.render(page,p);
        page.label(page.tr("Исключения разрешают только галочки прочтения в выбранных личных чатах. При активном таймере или профиле они приостановлены.",
                "Exceptions allow only read receipts in selected private chats. A running timer or privacy profile suspends them."), false);
        if (!protectedMode(p)) {
            page.button(page.tr("Исключения · ", "Exceptions · ") + selected(p).size(), () -> choose(page, p));
        }
        if (!selected(p).isEmpty()) {
            page.button(page.tr("Убрать все исключения", "Remove all exceptions"), () -> update(page, p, 0, false));
        }
    }
}
