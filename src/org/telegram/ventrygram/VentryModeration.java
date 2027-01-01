/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.ventrygram;

import android.app.Activity;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.function.BooleanSupplier;

/** Explicitly selected, confirmed group moderation; no discovery, message deletion or retries. */
public final class VentryModeration {
    public static final int MAX_AUTHORS = 100;
    private VentryModeration() {}

    private static String tr(String ru, String en) {
        return "ru".equals(LocaleController.getInstance().getCurrentLocale().getLanguage()) ? ru : en;
    }

    public static boolean canBan(int account, long owner, long chatId) {
        if (owner <= 0 || chatId <= 0 || UserConfig.getInstance(account).getClientUserId() != owner) return false;
        MessagesController mc = MessagesController.getInstance(account);
        TLGen_Chat chat = mc.getChat(chatId);
        return chat != null && ChatObject.isChannel(chat) && !ChatObject.isMonoForum(chat)
                && !ChatObject.isNotInChat(chat) && !mc.isFrozen() && ChatObject.canBlockUsers(chat)
                && (chat.creator || (chat.admin_rights != null && chat.admin_rights.ban_users));
    }

    public static boolean candidate(TLGen_User user, long owner) {
        return user != null && user.id > 0 && user.id != owner && !UserObject.isUserSelf(user)
                && !UserObject.isDeleted(user) && !user.bot && user.id != 777000L;
    }

    public static void confirm(BaseFragment fragment, long chatId, List<TLGen_User> selected,
                               boolean applicant, BooleanSupplier valid, Runnable start, Runnable finish) {
        int account = fragment.getCurrentAccount();
        long owner = UserConfig.getInstance(account).getClientUserId();
        if (!canBan(account, owner, chatId) || !valid.getAsBoolean() || fragment.isPaused()
                || fragment.getParentActivity() == null || selected.isEmpty()
                || selected.size() > MAX_AUTHORS || (applicant && selected.size() != 1)) return;
        ArrayList<TLGen_User> targets = new ArrayList<>();
        LinkedHashSet<Long> seen = new LinkedHashSet<>();
        StringBuilder names = new StringBuilder();
        for (TLGen_User user : selected) {
            if (!candidate(user, owner)) return;
            if (seen.add(user.id)) {
                targets.add(user);
                names.append(UserObject.getUserName(user)).append(" (").append(user.id).append(")\n");
            }
        }
        String title = tr("Заблокировать участников", "Ban participants");
        String message = tr("Бессрочная блокировка в этом чате без удаления сообщений. Администраторы и неподтверждённые участники будут пропущены; при ошибке очередь остановится.\n\n",
                "Permanent ban in this chat without deleting messages. Administrators and unverified members are skipped; an error stops the queue.\n\n")
                + names + (applicant ? tr("\nЗаявка на вступление отдельно не отклоняется.", "\nThe join request is not separately declined.") : "");
        final boolean[] started = { false };
        fragment.showDialog(new AlertDialog.Builder(fragment.getParentActivity(), fragment.getResourceProvider())
                .setTitle(title).setMessage(message)
                .setNegativeButton(tr("Отмена", "Cancel"), null)
                .setPositiveButton(tr("Заблокировать", "Ban"), (d, w) -> {
                    if (started[0] || !valid.getAsBoolean() || !canBan(account, owner, chatId) || fragment.isPaused()
                            || fragment.getParentActivity() == null) return;
                    started[0] = true;
                    start.run();
                    new Session(fragment, account, owner, chatId, targets, applicant, valid, finish).begin();
                }).create());
    }

    private static final class Session {
        final BaseFragment fragment;
        final Activity activity;
        final int account;
        final long owner, chatId;
        final List<TLGen_User> targets;
        final boolean applicant;
        final BooleanSupplier valid;
        final Runnable finish;
        AlertDialog progress;
        boolean ended;
        int lookupToken;
        static final long TIMEOUT_MS = 20_000L;
        final Runnable timeout = () -> end(true);
        AlertDialog reportDialog;
        int next, applied, skipped;
        int attempted = 0;
        Session(BaseFragment fragment, int account, long owner, long chatId, List<TLGen_User> targets,
                boolean applicant, BooleanSupplier valid, Runnable finish) {
            this.fragment = fragment; this.activity = fragment.getParentActivity();
            this.account = account; this.owner = owner; this.chatId = chatId;
            this.targets = targets; this.applicant = applicant; this.valid = valid; this.finish = finish;
        }

        boolean active() {
            return !ended && UserConfig.selectedAccount == account && activity != null && !activity.isFinishing() && !activity.isDestroyed()
                    && fragment.getCurrentAccount() == account && fragment.getParentActivity() == activity
                    && !fragment.isPaused() && canBan(account, owner, chatId) && valid.getAsBoolean();
        }

        void begin() {
            if (!active()) { end(true); return; }
            progress = new AlertDialog.Builder(activity, fragment.getResourceProvider())
                    .setTitle(tr("Модерация", "Moderation"))
                    .setMessage(tr("Проверка участника…", "Checking participant…"))
                    .setNegativeButton(tr("Остановить очередь", "Stop queue"), (d,w) -> end(true))
                    .create();
            progress.setOnCancelListener(d -> end(true));
            if (fragment.showDialog(progress, d -> end(true)) == null) { end(true); return; }
            step();
        }

        void step() {
            if (!active()) { end(true); return; }
            if (next == targets.size()) { end(false); return; }
            TLGen_User user = targets.get(next++);
            final int item = next;
            MessagesController mc = MessagesController.getInstance(account);
            TLGen_User current = mc.getUser(user.id);
            if (!candidate(current, owner)) { skipped++; step(); return; }
            TLGen_InputChannel channel = mc.getInputChannel(chatId);
            TLGen_InputPeer peer = mc.getInputPeer(current);
            if (!(channel instanceof TLGen_InputChannel_inputChannel) || !(peer instanceof TLGen_InputPeer_inputPeerUser)
                    || peer.user_id != user.id) { end(true); return; }
            TLMethod_channels_getParticipant lookup = new TLMethod_channels_getParticipant();
            lookup.channel = channel;
            lookup.participant = peer;
            progress.setMessage(item + " / " + targets.size() + tr(" · Проверка участника…", " · Checking participant…"));
            AndroidUtilities.runOnUIThread(timeout, TIMEOUT_MS);
            lookupToken = ConnectionsManager.getInstance(account).sendRequest(lookup, (response, error) ->
                AndroidUtilities.runOnUIThread(() -> {
                    if (ended || next != item) return;
                    lookupToken = 0;
                    AndroidUtilities.cancelRunOnUIThread(timeout);
                    if (!active()) { end(true); return; }
                    if (response instanceof TLGen_channels_ChannelParticipant && error == null) {
                        TLRPC.ChannelParticipant p = ((TLGen_channels_ChannelParticipant) response).participant;
                        if (!(p instanceof TLRPC.TL_channelParticipant) || p.peer == null
                                || !(p.peer instanceof TLGen_Peer_peerUser) || p.peer.user_id != user.id
                                || applicant) { skipped++; step(); return; }
                    } else if (!(applicant && error != null && "USER_NOT_PARTICIPANT".equals(error.text))) {
                        end(true); return;
                    }
                    if (!active()) { end(true); return; }
                    TLMethod_channels_editBanned request = new TLMethod_channels_editBanned();
                    request.channel = channel;
                    request.participant = peer;
                    request.banned_rights = new TLRPC.TL_chatBannedRights();
                    request.banned_rights.view_messages = true;
                    request.banned_rights.until_date = 0;
                    attempted++;
                    progress.setMessage(item + " / " + targets.size() + tr(
                            " · Запрос отправлен. Остановка очереди не отменит этот запрос.",
                            " · Request sent. Stopping the queue will not undo this request."));
                    AndroidUtilities.runOnUIThread(timeout, TIMEOUT_MS);
                    sendEdit(request, item);
                }));
        }

        // The timer owns the active operation. An edit that may already be committed
        // is never retried, and its network callback must not pin a finished Activity.
        void sendEdit(TLMethod_channels_editBanned request, int item) {
            int slot = account;
            long userId = owner;
            java.lang.ref.WeakReference<Session> ref = new java.lang.ref.WeakReference<>(this);
            ConnectionsManager.getInstance(slot).sendRequest(request, (result, failure) ->
                    AndroidUtilities.runOnUIThread(() -> {
                        Session session = ref.get();
                        if (session != null && session.next != item) return;
                        TLGen_Updates updates = failure == null && result instanceof TLGen_Updates value
                                && UserConfig.getInstance(slot).getClientUserId() == userId ? value : null;
                        if (updates != null) MessagesController.getInstance(slot).processUpdates(updates, false);
                        if (session != null) session.editResult(updates != null);
                    }));
        }

        void editResult(boolean confirmed) {
            if (ended) {
                if (confirmed) resolved();
                return;
            }
            AndroidUtilities.cancelRunOnUIThread(timeout);
            if (!confirmed) { end(true); return; }
            applied++;
            if (!active()) { end(true); return; }
            step();
        }

        void end(boolean interrupted) {
            if (ended) return;
            ended = true;
            AndroidUtilities.cancelRunOnUIThread(timeout);
            if (lookupToken != 0) ConnectionsManager.getInstance(account).cancelRequest(lookupToken, true);
            lookupToken = 0;
            if (progress != null && progress.isShowing()) progress.dismiss();
            if (UserConfig.getInstance(account).getClientUserId() == owner) {
                MessagesController.getInstance(account).loadFullChat(chatId, 0, true);
            }
            finish.run();
            if (UserConfig.selectedAccount != account || activity == null || activity.isFinishing() || activity.isDestroyed() || fragment.isPaused()
                    || fragment.getParentActivity() != activity
                    || UserConfig.getInstance(account).getClientUserId() != owner) return;
            ModerationResult report = ModerationResult.of(targets.size(), attempted, applied, skipped);
            String summary = summary(report, interrupted);
            reportDialog = new AlertDialog.Builder(activity, fragment.getResourceProvider())
                    .setTitle(tr("Результат модерации", "Moderation result")).setMessage(summary)
                    .setPositiveButton("OK", null).create();
            if (fragment.showDialog(reportDialog) != null && report.unconfirmed != 0) verifyPending();
        }

        String summary(ModerationResult report, boolean interrupted) {
            String summary = tr("Подтверждённых блокировок: ", "Confirmed bans: ") + report.confirmed
                    + tr("\nПропущено: ", "\nSkipped: ") + report.skipped
                    + tr("\nОтправлено, не подтверждено: ", "\nSent, not confirmed: ") + report.unconfirmed
                    + tr("\nНе отправлено: ", "\nNot sent: ") + report.notAttempted;
            if (interrupted) summary += tr("\nОперация остановлена. Проверьте состояние участников. Автоматического повтора нет.",
                    "\nStopped. Check participant status. No automatic retry.");
            return summary;
        }

        // A sent edit may have reached Telegram. Re-read just that participant, never resend the edit.
        void verifyPending() {
            if (!canBan(account, owner, chatId)) return;
            long userId = targets.get(next - 1).id;
            MessagesController mc = MessagesController.getInstance(account);
            TLGen_User user = mc.getUser(userId);
            if (!candidate(user, owner)) return;
            TLMethod_channels_getParticipant check = new TLMethod_channels_getParticipant();
            check.channel = mc.getInputChannel(chatId);
            check.participant = mc.getInputPeer(user);
            if (!(check.channel instanceof TLGen_InputChannel_inputChannel)
                    || !(check.participant instanceof TLGen_InputPeer_inputPeerUser) || check.participant.user_id != userId) return;
            ConnectionsManager network = ConnectionsManager.getInstance(account);
            int token = network.sendRequest(check, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
                if (error == null && response instanceof TLGen_channels_ChannelParticipant info
                        && info.participant instanceof TLRPC.TL_channelParticipantBanned ban
                        && ban.peer instanceof TLGen_Peer_peerUser && ban.peer.user_id == userId
                        && ban.banned_rights != null && ban.banned_rights.view_messages
                        && ban.banned_rights.until_date == 0) resolved();
            }));
            if (token != 0) AndroidUtilities.runOnUIThread(() -> network.cancelRequest(token, true), TIMEOUT_MS);
        }

        void resolved() {
            if (applied >= attempted || reportDialog == null || !reportDialog.isShowing()
                    || UserConfig.selectedAccount != account || fragment.isPaused()
                    || fragment.getParentActivity() != activity
                    || UserConfig.getInstance(account).getClientUserId() != owner) return;
            applied++;
            reportDialog.setMessage(summary(ModerationResult.of(targets.size(), attempted, applied, skipped), true)
                    + tr("\nПоследняя блокировка подтверждена после остановки.",
                            "\nLast ban confirmed after stopping."));
        }
    }
}
