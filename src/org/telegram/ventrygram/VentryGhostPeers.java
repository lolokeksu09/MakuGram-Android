// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.ventrygram;

import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.view.View;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;

/** Additive per-dialog rules. No per-peer UI can clear the global mask or a running timer. */
public final class VentryGhostPeers {
    private static final String[] KEYS = {"v32GhostRead", "v32GhostStory", "v32GhostActivity"};
    private static final int READ = 2, STORY = 4, ACTIVITY = 8;

    private static Set<String> selected(SharedPreferences p, int index) {
        return p.getStringSet(KEYS[index], Collections.emptySet());
    }

    private static boolean blocked(int account, long did, int index) {
        // Telegram can send from a background account, not necessarily the selected slot.
        long owner = Port120.owner(account);
        if (did == 0 || did == owner || owner <= 0 || DialogObject.isEncryptedDialog(did)) return false;
        try {
            SharedPreferences p = HiddenStore.prefs(ApplicationLoader.applicationContext, owner);
            return selected(p, index).contains(Long.toString(did)) || owner != Port120.owner(account);
        } catch (RuntimeException unavailable) {
            return true;
        }
    }

    public static boolean read(int account, long did) { return blocked(account, did, 0); }
    public static boolean story(int account, long did) { return blocked(account, did, 1); }
    public static boolean activity(int account, long did) { return blocked(account, did, 2); }

    static boolean active(SharedPreferences p) {
        try {
            for (int i = 0; i < KEYS.length; i++) if (!selected(p, i).isEmpty()) return true;
            return false;
        } catch (ClassCastException unavailable) { return true; }
    }

    static int mask(SharedPreferences p, long did) {
        int result = 0;
        String id = Long.toString(did);
        for (int i = 0; i < KEYS.length; i++) if (selected(p,i).contains(id)) result |= READ << i;
        return result;
    }

    static boolean change(SharedPreferences p, long did, int before, int next) {
        if (did == 0 || before == next || (next & ~(READ|STORY|ACTIVITY)) != 0 || mask(p,did) != before)
            return false;
        String id = Long.toString(did);
        SharedPreferences.Editor edit = p.edit();
        for (int i = 0; i < KEYS.length; i++) {
            int flag = READ << i;
            if (((before ^ next) & flag) == 0) continue;
            Set<String> peers = new HashSet<>(selected(p, i));
            if ((next & flag) != 0) peers.add(id);
            else peers.remove(id);
            if (peers.isEmpty()) edit.remove(KEYS[i]);
            else edit.putStringSet(KEYS[i], peers);
        }
        // Never leave an allow rule that silently reappears when the per-peer protection is removed.
        if ((next & READ) != 0) {
            Set<String> exceptions = new HashSet<>(p.getStringSet(VentryGhost.KEY, Collections.emptySet()));
            if (exceptions.remove(id)) {
                if (exceptions.isEmpty()) edit.remove(VentryGhost.KEY);
                else edit.putStringSet(VentryGhost.KEY, exceptions);
            }
        }
        edit.apply();
        return true;
    }

    private final VentrySettingsActivity page;
    private final View content;
    private final SharedPreferences prefs;
    private final long owner;
    private final int account;

    private VentryGhostPeers(VentrySettingsActivity page, SharedPreferences prefs) {
        this.page = page;
        this.content = page.content;
        this.prefs = prefs;
        this.owner = page.userId;
        this.account = page.getCurrentAccount();
    }

    static void render(VentrySettingsActivity page, SharedPreferences prefs) {
        if (StreamerPreferences.enabled(prefs)) return;
        page.action(R.drawable.msg_secret, page.tr("Невидимка по чатам", "Ghost by chat"),
                () -> new VentryGhostPeers(page, prefs).choose()).setTag("v32-ghost-peers");
        page.label(page.tr("Правила чатов действуют даже при выключенной общей невидимке. Общие ограничения сохраняются. Статус «в сети» меняется для всего аккаунта.",
                "Chat rules also apply when global Ghost is off. Global protections still apply. Online status is account-wide."), false);
    }

    private boolean ready() {
        return page.content == content && page.getParentActivity() != null && page.getCurrentAccount() == account
                && page.userId == owner && page.accountValid() && !page.isPaused() && !StreamerPreferences.enabled(prefs)
                && VentryControl.prefs(account) == prefs && !SharedConfig.appLocked && !SharedConfig.isWaitingForPasscodeEnter;
    }

    private boolean allowed(long did, VentryChatActions.Visibility visible) {
        if (did == owner || !visible.visible(did)) return false;
        MessagesController mc = MessagesController.getInstance(account);
        if (mc.getDialog(did) == null) return false;
        if (did > 0) {
            var user = mc.getUser(did);
            return user != null && !user.deleted;
        }
        var chat = mc.getChat(-did);
        return chat != null && !ChatObject.isNotInChat(chat) && !ChatObject.isMonoForum(chat);
    }

    private VentryChatActions.Visibility visible() {
        return new VentryChatActions.Visibility(content.getContext(), account, owner);
    }

    private void show(AlertDialog.Builder builder) {
        if (!ready()) return;
        AlertDialog sheet = builder.setNegativeButton(android.R.string.cancel,null).create();
        if (VentryChatActions.protectDialog(sheet, prefs)) page.showDialog(sheet);
    }

    private void choose() {
        if (!ready()) return;
        // Partition once so lookup cost stays linear even for accounts with many dialogs.
        Set<String> configured = new HashSet<>();
        try {
            for (int i = 0; i < KEYS.length; i++) configured.addAll(selected(prefs, i));
        } catch (ClassCastException unavailable) {
            Toast.makeText(content.getContext(), page.tr("Не удалось прочитать правила чатов",
                    "Could not read chat rules"), Toast.LENGTH_SHORT).show();
            return;
        }
        ArrayList<Long> peers = new ArrayList<>(), other = new ArrayList<>();
        ArrayList<String> names = new ArrayList<>(), otherNames = new ArrayList<>();
        HashSet<Long> seen = new HashSet<>();
        VentryChatActions.Visibility visibility = visible();
        MessagesController mc = MessagesController.getInstance(account);
        for (var row : mc.getAllDialogs()) {
            if (row == null || row instanceof org.telegram.tlgen.TLGen_Dialog_dialogFolder
                    || row.peer == null || !seen.add(row.id) || !allowed(row.id, visibility)) continue;
            String name = DialogObject.getName(account, row.id);
            if (name == null || name.trim().isEmpty()) continue;
            if (configured.contains(Long.toString(row.id))) {
                peers.add(row.id);
                names.add("✓  " + name);
            } else {
                other.add(row.id);
                otherNames.add(name);
            }
        }
        peers.addAll(other);
        names.addAll(otherNames);
        if (peers.isEmpty()) {
            Toast.makeText(content.getContext(), page.tr("Нет доступных чатов", "No available chats"),
                    Toast.LENGTH_SHORT).show();
            return;
        }
        show(new AlertDialog.Builder(page.getParentActivity())
                .setTitle(page.tr("Невидимка по чатам", "Ghost by chat"))
                .setItems(names.toArray(new String[0]), (d,i) -> edit(peers.get(i))));
    }

    private void edit(long did) {
        if (!ready() || !allowed(did, visible())) return;
        int original = mask(prefs,did);
        boolean[] state = {(original & READ)!=0, (original & STORY)!=0, (original & ACTIVITY)!=0};
        String[] labels = {
                page.tr("Скрывать прочтение", "Hide read receipts"),
                page.tr("Скрывать просмотр историй", "Hide story views"),
                page.tr("Скрывать набор и действия", "Hide typing and activity")
        };
        show(new AlertDialog.Builder(page.getParentActivity()).setTitle(DialogObject.getName(account,did))
                .setMultiChoiceItems(labels,state,(d,i,on) -> state[i] = on)
                .setPositiveButton(page.tr("Сохранить", "Save"), (d,w) -> {
                    if (!ready() || !allowed(did,visible())) return;
                    int next = (state[0]?READ:0) | (state[1]?STORY:0) | (state[2]?ACTIVITY:0);
                    if (next == original) return;
                    if ((next & READ)!=0 && prefs.getStringSet(VentryGhost.KEY, Collections.emptySet()).contains(Long.toString(did))) {
                        show(new AlertDialog.Builder(page.getParentActivity())
                                .setMessage(page.tr("Убрать чат из исключений и скрывать прочтение?",
                                        "Remove this chat from exceptions and hide read receipts?"))
                                .setPositiveButton(page.tr("Скрывать", "Hide"), (d2,w2) -> save(did, original, next)));
                    } else save(did, original, next);
                }));
    }

    private void save(long did, int before, int next) {
        if (!ready() || !allowed(did,visible()) || !change(prefs,did,before,next)) return;
        Port120.ghostChanged(account, owner, before, next);
        page.refreshV3();
    }
}
