/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.app.Dialog;
import android.content.Context;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLMethod;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ChatActivity;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Set;
import java.util.TimeZone;
import java.util.function.BooleanSupplier;
import java.util.function.IntFunction;
import java.util.function.Supplier;

/** Server reads are opt-in. Deletion is restricted to the explicitly confirmed immutable ID snapshot. */
public final class OwnHistory {
    public interface Eligibility { boolean test(MessageObject message, long start, long end); }
    private static String tr(String ru, String en) {
        return "ru".equals(LocaleController.getInstance().getCurrentLocale().getLanguage()) ? ru : en;
    }

    /** Pure queue state. Pages and acknowledgements are handled on the UI thread, one request at a time. */
    static final class Ledger {
        final LinkedHashMap<Integer, Long> versions = new LinkedHashMap<>();
        final ArrayList<Integer> ordered = new ArrayList<>();
        int cursor, confirmed, pages;
        boolean sealed;

        boolean add(int id, int date, int edited) {
            if (sealed || id <= 0 || date <= 0 || edited < 0) return false;
            if (versions.containsKey(id)) return same(id, date, edited);
            if (ordered.size() >= OwnMessagePeriod.MAX_MESSAGES) return false;
            versions.put(id, ((long) date << 32) | edited);
            ordered.add(id);
            return true;
        }

        boolean same(int id, int date, int edited) {
            Long v = versions.get(id);
            return v != null && date > 0 && edited >= 0 && v == (((long) date << 32) | edited);
        }

        boolean advance(int next) {
            if (sealed || next <= 0 || (cursor > 0 && next >= cursor) || pages >= 100) return false;
            cursor = next;
            pages++;
            return true;
        }

        ArrayList<Integer> batch() {
            if (!sealed) throw new IllegalStateException("not confirmed");
            return new ArrayList<>(ordered.subList(confirmed, Math.min(confirmed + 100, ordered.size())));
        }

        void ack(ArrayList<Integer> submitted) {
            if (submitted.isEmpty() || !batch().equals(submitted)) throw new IllegalStateException("invalid batch");
            confirmed += submitted.size();
        }
    }

    private static final Set<String> WRITES = new HashSet<>();
    private final int account;
    private final long owner, dialog;
    private final Activity host;
    private final ChatActivity parent;
    private final MessagesController mc;
    private final ConnectionsManager cm;
    private final BooleanSupplier active;
    private final Eligibility eligibility;
    private final Supplier<ArrayList<MessageObject>> loaded;
    private final IntFunction<MessageObject> local;
    private final String key;
    private final Ledger ledger = new Ledger();
    private AlertDialog progress;
    private int readToken, submitted;
    private long start, end;
    private boolean server, stopped, onlyMedia, forAll, limited;
    private final boolean channel;
    private Runnable pending;
    private String chatName;

    public static void choose(ChatActivity parent, long owner, long dialog, BooleanSupplier active,
                              Eligibility eligibility, Supplier<ArrayList<MessageObject>> loaded,
                              IntFunction<MessageObject> local) {
        new OwnHistory(parent, owner, dialog, active, eligibility, loaded, local).scope();
    }

    private OwnHistory(ChatActivity parent, long owner, long dialog, BooleanSupplier active,
                       Eligibility eligibility, Supplier<ArrayList<MessageObject>> loaded,
                       IntFunction<MessageObject> local) {
        this.parent = parent;
        this.owner = owner;
        this.dialog = dialog;
        this.host = parent.getParentActivity();
        this.account = parent.getCurrentAccount();
        this.mc = MessagesController.getInstance(account);
        this.cm = ConnectionsManager.getInstance(account);
        this.channel = dialog < 0 && ChatObject.isChannel(mc.getChat(-dialog));
        this.forAll = channel;
        this.active = active;
        this.eligibility = eligibility;
        this.loaded = loaded;
        this.local = local;
        key = owner + "/" + dialog;
    }

    private boolean sameAccount() {
        return owner > 0 && owner == UserConfig.getInstance(account).getClientUserId();
    }

    public static boolean supports(Context context, int account, long did) {
        if (context == null || account != UserConfig.selectedAccount || did == 0 || DialogObject.isEncryptedDialog(did)) return false;
        long userId = UserConfig.getInstance(account).getClientUserId();
        MessagesController controller = MessagesController.getInstance(account);
        if (userId <= 0 || did == userId || controller.isFrozen() || controller.isPeerNoForwards(did)
                || MakuDialogs.isSecret(account, did) || MakuSettings.streamerMode(context, userId)
                || MakuSettings.hiddenDialogs(context, userId).contains(did)) return false;
        if (DialogObject.isUserDialog(did)) {
            TLGen_User user = controller.getUser(did);
            return user != null && user.id == did && !user.self && !UserObject.isService(did)
                    && did != UserObject.VERIFY && did != UserObject.OAUTH && !UserObject.isReplyUser(did)
                    && !UserObject.isDeleted(user) && !MakuSettings.isFullyHiddenUser(context, account, user)
                    && !MakuSettings.isMaskedUser(context, account, user)
                    && controller.getInputPeer(did) instanceof TLGen_InputPeer_inputPeerUser;
        }
        if (!DialogObject.isChatDialog(did)) return false;
        TLGen_Chat chat = controller.getChat(-did);
        return chat != null && chat.id == -did && !chat.broadcast && !ChatObject.isNotInChat(chat)
                && !ChatObject.isMonoForum(chat) && !chat.noforwards && chat.migrated_to == null
                && (ChatObject.isChannel(chat) ? chat.megagroup : chat instanceof TLGen_Chat_chat);
    }

    private String currentName() {
        if (dialog > 0) return UserObject.getUserName(mc.getUser(dialog));
        return mc.getChat(-dialog).title;
    }

    private boolean valid() {
        if (stopped || host == null || host.isDestroyed() || host.isFinishing()
                || parent.getParentActivity() != host || parent.getCurrentAccount() != account
                || account != UserConfig.selectedAccount || !sameAccount() || !active.getAsBoolean()
                || !supports(host, account, dialog)) return false;
        return channel == (dialog < 0 && ChatObject.isChannel(mc.getChat(-dialog)))
                && (chatName == null || chatName.equals(currentName()));
    }

    private AlertDialog.Builder box() { return new AlertDialog.Builder(host, parent.getResourceProvider()); }
    private void scope() {
        if (!valid()) return;
        chatName = currentName();
        parent.showDialog(box().setTitle(tr("Мои сообщения", "My messages"))
                .setItems(new CharSequence[] {tr("Уже загруженные", "Loaded messages"),
                        tr("Найти на сервере Telegram", "Search Telegram history")}, (d, i) -> {
                    if (i != 0 && i != 1) return;
                    server = i == 1;
                    AndroidUtilities.runOnUIThread(this::kind);
                }).setNegativeButton(tr("Отмена", "Cancel"), null).create());
    }

    private void kind() {
        if (!valid()) return;
        parent.showDialog(box().setTitle(tr("Что искать?", "What to find?"))
                .setItems(new CharSequence[] {tr("Все мои сообщения", "All my messages"),
                        tr("Только мои медиа и файлы", "Only my media and files")}, (d, i) -> {
                    if (i != 0 && i != 1) return;
                    onlyMedia = i == 1;
                    AndroidUtilities.runOnUIThread(this::audience);
                }).setNegativeButton(tr("Отмена", "Cancel"), null).create());
    }

    private void audience() {
        if (!valid()) return;
        if (channel || dialog > 0 && mc.getUser(dialog).bot) { period(); return; }
        parent.showDialog(box().setTitle(tr("У кого удалить?", "Delete for whom?"))
                .setItems(new CharSequence[] {tr("Только у меня", "Only for me"),
                        tr("У всех, если доступно", "For everyone where allowed")}, (d, i) -> {
                    if (i != 0 && i != 1) return;
                    forAll = i == 1;
                    AndroidUtilities.runOnUIThread(this::period);
                }).setNegativeButton(tr("Отмена", "Cancel"), null).create());
    }

    private void period() {
        if (!valid()) return;
        ArrayList<String> labels = new ArrayList<>();
        labels.add(tr("Сегодня", "Today"));
        labels.add(tr("Последние 7 дней", "Last 7 days"));
        labels.add(tr("Последние 30 дней", "Last 30 days"));
        labels.add(tr("Выбрать даты", "Choose dates"));
        labels.add(server ? tr("За всё время", "All time") : tr("Вся загруженная история", "All loaded history"));
        parent.showDialog(box().setTitle(server ? tr("Поиск на сервере", "Search Telegram") : tr("Загруженные", "Loaded"))
                .setItems(labels.toArray(new String[0]), (d, i) -> {
                    if (!valid() || i < 0 || i >= labels.size()) return;
                    end = cm.getCurrentTime();
                    if (end <= 0) return;
                    if (i == 3) AndroidUtilities.runOnUIThread(() -> pick(true));
                    else {
                        start = OwnMessagePeriod.start(i == 4 ? 3 : i, end, TimeZone.getDefault());
                        AndroidUtilities.runOnUIThread(this::begin);
                    }
                }).setNegativeButton(tr("Отмена", "Cancel"), null).create());
    }

    private void pick(boolean first) {
        if (!valid()) return;
        Calendar date = Calendar.getInstance();
        date.setTimeInMillis(end * 1000L);
        DatePickerDialog picker = new DatePickerDialog(host, (view, year, month, day) -> {
            if (!valid()) return;
            Calendar picked = Calendar.getInstance();
            picked.clear();
            picked.set(year, month, day);
            if (first) {
                start = picked.getTimeInMillis() / 1000L;
                AndroidUtilities.runOnUIThread(() -> pick(false));
            } else {
                picked.add(Calendar.DAY_OF_MONTH, 1);
                end = Math.min(end, picked.getTimeInMillis() / 1000L - 1);
                AndroidUtilities.runOnUIThread(this::begin);
            }
        }, date.get(Calendar.YEAR), date.get(Calendar.MONTH), date.get(Calendar.DAY_OF_MONTH));
        picker.setTitle(first ? tr("С даты", "From date") : tr("По дату включительно", "Through date"));
        picker.getDatePicker().setMaxDate(end * 1000L);
        if (!first && start > 0) picker.getDatePicker().setMinDate(start * 1000L);
        parent.showDialog(picker);
    }

    private boolean allowed(MessageObject message) {
        if (message == null || message.messageOwner == null || !eligibility.test(message, start, end)) return false;
        TLRPC.Message m = message.messageOwner;
        if (onlyMedia && !(m.media instanceof TLRPC.TL_messageMediaPhoto || m.media instanceof TLRPC.TL_messageMediaDocument)) return false;
        if (forAll && !channel && !OwnMessagePeriod.canRevoke(cm.getCurrentTime(), m.date,
                dialog > 0 ? mc.revokeTimePmLimit : mc.revokeTimeLimit)) return false;
        boolean peerMatches = channel ? m.peer_id instanceof TLGen_Peer_peerChannel && m.peer_id.channel_id == -dialog
                : dialog > 0 ? m.peer_id instanceof TLGen_Peer_peerUser && m.peer_id.user_id == dialog
                : m.peer_id instanceof TLGen_Peer_peerChat && m.peer_id.chat_id == -dialog;
        return peerMatches && m.from_id instanceof TLGen_Peer_peerUser && m.from_id.user_id == owner
                && !(m.media instanceof TLRPC.TL_messageMediaPaidMedia)
                && m.out && !m.post && !m.pinned && !m.noforwards && m.grouped_id == 0
                && m.ttl_period == 0 && message.canDeleteMessage(false, dialog > 0 ? null : mc.getChat(-dialog));
    }

    private void begin() {
        if (!valid() || start < 0 || start > end || end <= 0) return;
        if (WRITES.contains(key)) { finish(tr("Уже идёт удаление.", "Deletion already in progress.")); return; }
        if (server) {
            if (showProgress(tr("Поиск своих сообщений…", "Searching your messages…"))) page();
        } else {
            for (MessageObject message : loaded.get()) {
                if (allowed(message) && !add(message.messageOwner)) return;
            }
            preview();
        }
    }

    private boolean add(TLRPC.Message m) {
        if (ledger.add(m.id, m.date, m.edit_date)) return true;
        finish(tr("Список изменился или найдено более 1000 сообщений. Выберите меньший период. Ничего не удалено.",
                "List changed or more than 1000 matches. Choose a smaller period. Nothing deleted."));
        return false;
    }

    private boolean showProgress(String text) {
        if (!valid()) return false;
        AlertDialog bar = box().setTitle(tr("Мои сообщения", "My messages")).setMessage(text)
                .setNegativeButton(tr("Остановить", "Stop"), (d, i) -> cancel()).create();
        progress = bar;
        Dialog shown = parent.showDialog(bar, dismissed -> {
            if (progress == bar && !stopped) cancel();
        });
        if (shown == null) { progress = null; stop(); return false; }
        return true;
    }

    private void closeProgress() {
        AlertDialog bar = progress;
        progress = null;
        if (bar != null && bar.isShowing()) bar.dismiss();
    }

    private boolean running() {
        return valid() && progress != null && progress.isShowing();
    }

    private void delay(Runnable step) {
        if (!running()) { stop(); return; }
        pending = () -> {
            pending = null;
            if (running()) step.run(); else stop();
        };
        AndroidUtilities.runOnUIThread(pending, 850L);
    }

    private interface Result { void accept(TLGen_messages_Messages page); }
    private void read(TLMethod<TLGen_messages_Messages> request, Result result) {
        if (!running()) { stop(); return; }
        readToken = cm.sendRequest(request, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            readToken = 0;
            if (!running()) { stop(); return; }
            if (error != null || !(response instanceof TLGen_messages_Messages)
                    || response instanceof TLGen_messages_Messages_messagesNotModified) {
                finish(tr("Telegram не подтвердил список. Повторите поиск позже.", "Cannot verify history. Search again later."));
                return;
            }
            result.accept((TLGen_messages_Messages) response);
        }), ConnectionsManager.RequestFlagFailOnServerErrors);
    }

    private void page() {
        if (!running()) { stop(); return; }
        TLGen_InputPeer peer = mc.getInputPeer(dialog);
        TLMethod<TLGen_messages_Messages> query;
        if (channel) {
            if (!(peer instanceof TLGen_InputPeer_inputPeerChannel) || peer.channel_id != -dialog) { changed(); return; }
            TLMethod_messages_search q = new TLMethod_messages_search();
            q.peer = peer;
            q.from_id = new TLGen_InputPeer_inputPeerSelf();
            q.filter = new TLGen_MessagesFilter_inputMessagesFilterEmpty();
            q.saved_reaction = null;
            q.q = "";
            q.min_date = (int) Math.max(0, start - 1);
            q.max_date = (int) Math.min(Integer.MAX_VALUE, end + 1);
            q.limit = 100;
            q.offset_id = ledger.cursor;
            query = q;
        } else {
            if (dialog > 0 ? !(peer instanceof TLGen_InputPeer_inputPeerUser) || peer.user_id != dialog
                    : !(peer instanceof TLGen_InputPeer_inputPeerChat) || peer.chat_id != -dialog) { changed(); return; }
            TLMethod_messages_getHistory q = new TLMethod_messages_getHistory();
            q.peer = peer;
            q.offset_id = ledger.cursor;
            if (ledger.cursor == 0) q.offset_date = (int) Math.min(Integer.MAX_VALUE, end + 1);
            q.limit = 100;
            query = q;
        }
        read(query, result -> {
            boolean beforeStart = false;
            int cursor = Integer.MAX_VALUE;
            for (TLRPC.Message m : result.messages) {
                if (m.id <= 0) continue;
                cursor = Math.min(cursor, m.id);
                if (m instanceof TLRPC.TL_messageEmpty || m.date <= 0 || m.date > end) continue;
                if (m.date < start) { beforeStart = true; continue; }
                if (!(m.from_id instanceof TLGen_Peer_peerUser) || m.from_id.user_id != owner || !m.out
                        || MessageObject.getDialogId(m) != dialog) continue;
                if (allowed(new MessageObject(account, m, false, false))) {
                    if (!add(m)) return;
                    if (ledger.ordered.size() >= OwnMessagePeriod.MAX_MESSAGES) { limited = true; break; }
                }
            }
            progress.setMessage(tr("Подходящих сообщений ", "Eligible messages ") + ledger.ordered.size()
                    + tr(" · страниц ", " · pages ") + (ledger.pages + 1));
            if (beforeStart || limited || result.messages.isEmpty() || result instanceof TLGen_messages_Messages_messages) preview();
            else if (ledger.pages >= 100 && !ledger.ordered.isEmpty()) { limited = true; preview(); }
            else if (cursor == Integer.MAX_VALUE || !ledger.advance(cursor)) {
                finish(tr("Поиск не закончен. Выберите меньший период. Ничего не удалено.",
                        "Incomplete scan. Choose a shorter period. Nothing deleted."));
            } else delay(this::page);
        });
    }

    private void preview() {
        closeProgress();
        if (!valid()) return;
        if (ledger.ordered.isEmpty()) {
            finish(tr("Подходящих сообщений нет.", "No eligible messages."));
            return;
        }
        DateFormat dates = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT);
        String scope = (server ? tr("Поиск на сервере", "Server search") : tr("Только загруженные", "Loaded only"))
                + "\n" + ChannelToolsPolicy.safeName(chatName) + " (" + dialog + ")"
                + (channel && ChatObject.isForum(mc.getChat(-dialog)) ? tr(" · все темы", " · all topics") : "")
                + "\n" + (start == 0 ? (server ? tr("За всё время", "All time") : tr("Вся загруженная история", "All loaded history"))
                : dates.format(new Date(start * 1000L)) + " — " + dates.format(new Date(end * 1000L)));
        parent.showDialog(box().setTitle(forAll ? tr("Удалить для всех?", "Delete for everyone?")
                : tr("Удалить только у вас?", "Delete only for you?"))
                .setMessage(scope + "\n" + (onlyMedia ? tr("Медиа и файлы ", "Media and files ") : tr("Ваших сообщений ", "Your messages ")) + ledger.ordered.size()
                        + (limited ? tr("\nДостигнут лимит. Только найденная часть. Для продолжения понадобится новый поиск.",
                            "\nLimit reached. Only these matches are included. Search again to continue.") : "")
                        + tr("\n\nАльбомы, закреплённые, платные и защищённые сообщения исключены. Удаление необратимо. Остановка не вернёт уже удалённое.",
                            "\n\nAlbums, pinned, paid and protected messages are excluded. Deletion is irreversible. Stopping cannot undo completed batches."))
                .setNegativeButton(tr("Отмена", "Cancel"), null)
                .setPositiveButton(tr("Удалить", "Delete"), (d, i) -> {
                    if (ledger.sealed || !valid()) return;
                    ledger.sealed = true;
                    AndroidUtilities.runOnUIThread(this::startWrite);
                }).create());
    }


    private boolean ownsWrite, inFlight;
    private void startWrite() {
        if (!ledger.sealed || !valid()) return;
        if (!WRITES.add(key)) { finish(tr("Уже идёт удаление.", "Deletion already in progress.")); return; }
        ownsWrite = true;
        if (showProgress(tr("Проверка выбранных сообщений…", "Rechecking selected messages…"))) verify();
    }

    private void verify() {
        if (!running() || !ledger.sealed || !ownsWrite || inFlight) { stop(); return; }
        ArrayList<Integer> ids = ledger.batch();
        if (ids.isEmpty()) { finish(tr("Очередь завершена.", "Queue completed.")); return; }
        TLMethod<TLGen_messages_Messages> request;
        if (channel) {
            TLMethod_channels_getMessages lookup = new TLMethod_channels_getMessages();
            lookup.channel = mc.getInputChannel(-dialog);
            if (!(lookup.channel instanceof TLGen_InputChannel_inputChannel) || lookup.channel.channel_id != -dialog) { changed(); return; }
            lookup.id = MessagesController.getInputMessages(ids);
            request = lookup;
        } else {
            TLMethod_messages_getMessages lookup = new TLMethod_messages_getMessages();
            lookup.id = MessagesController.getInputMessages(ids);
            request = lookup;
        }
        read(request, response -> {
            HashSet<Integer> pendingIds = new HashSet<>(ids);
            if (response.messages.size() != ids.size()) { changed(); return; }
            for (TLRPC.Message m : response.messages) {
                if (!pendingIds.remove(m.id) || !ledger.same(m.id, m.date, m.edit_date)
                        || m instanceof TLRPC.TL_messageEmpty || !allowed(new MessageObject(account, m, false, false))) {
                    changed();
                    return;
                }
                MessageObject current = local.apply(m.id);
                if ((current == null && !server) || current != null && (!allowed(current)
                        || current.getId() != m.id || !ledger.same(m.id, current.messageOwner.date, current.messageOwner.edit_date))) {
                    changed();
                    return;
                }
            }
            if (!pendingIds.isEmpty()) { changed(); return; }
            send(ids);
        });
    }

    private void send(ArrayList<Integer> ids) {
        if (!running() || !ownsWrite || inFlight || !ledger.sealed || ids.isEmpty() || !ids.equals(ledger.batch())) {
            stop();
            return;
        }
        TLMethod<TLGen_messages_AffectedMessages> mutation;
        if (channel) {
            TLMethod_channels_deleteMessages request = new TLMethod_channels_deleteMessages();
            request.channel = mc.getInputChannel(-dialog);
            if (!(request.channel instanceof TLGen_InputChannel_inputChannel) || request.channel.channel_id != -dialog) { changed(); return; }
            request.id.addAll(ids);
            mutation = request;
        } else {
            TLMethod_messages_deleteMessages request = new TLMethod_messages_deleteMessages();
            request.revoke = forAll;
            request.id.addAll(ids);
            mutation = request;
        }
        submitted += ids.size();
        inFlight = true;
        // Never repeat or cancel a dispatched mutation. Cache changes follow a server response only.
        cm.sendRequest(mutation, (result, error) -> {
            final boolean ok = error == null && result instanceof TLGen_messages_AffectedMessages;
            if (ok && sameAccount()) {
                TLGen_messages_AffectedMessages affected = (TLGen_messages_AffectedMessages) result;
                if (channel) mc.makuOwnHistoryPts(owner, -dialog, affected);
                else mc.processNewDifferenceParams(-1, affected.pts, -1, affected.pts_count);
            }
            AndroidUtilities.runOnUIThread(() -> {
                inFlight = false;
                if (ok && sameAccount()) {
                    ledger.ack(ids);
                    mc.deleteMessages(new ArrayList<>(ids), null, null, dialog, 0, forAll, ChatActivity.MODE_DEFAULT, true);
                }
                if (!running()) { stop(); return; }
                if (!ok) {
                    finish(tr("Telegram не подтвердил операцию. Проверьте чат перед новым поиском.",
                            "Operation not acknowledged. Check the chat before searching again."));
                } else if (ledger.confirmed == ledger.ordered.size()) {
                    finish(tr("Очередь завершена.", "Queue completed."));
                } else {
                    progress.setMessage(summary());
                    delay(this::verify);
                }
            });
        }, ConnectionsManager.RequestFlagFailOnServerErrors);
    }

    private String summary() {
        return tr("В подтверждённых пакетах ", "In acknowledged batches ") + ledger.confirmed
                + "/" + ledger.ordered.size() + tr("\nБез подтверждения ", "\nUnconfirmed ") + (submitted - ledger.confirmed)
                + tr("\nНе отправлено ", "\nUnsent ") + (ledger.ordered.size() - submitted);
    }

    private void changed() {
        finish(tr("Список или права изменились. Проверьте чат и выполните новый поиск.",
                "Messages or permissions changed. Check the chat and start a fresh search."));
    }

    private void stop() {
        stopped = true;
        if (pending != null) AndroidUtilities.cancelRunOnUIThread(pending);
        pending = null;
        if (readToken != 0) cm.cancelRequest(readToken, true);
        readToken = 0;
        if (ownsWrite && !inFlight) {
            WRITES.remove(key);
            ownsWrite = false;
        }
        closeProgress();
    }

    private void cancel() {
        if (stopped) return;
        finish(inFlight ? tr("Очередь остановлена. Последний запрос уже отправлен. Проверьте чат.",
                            "Queue stopped. Last request already submitted. Check the chat.")
                : tr("Остановлено.", "Stopped."));
    }

    private void finish(String reason) {
        boolean show = valid();
        String text = reason + (ledger.sealed ? "\n\n" + summary() : "");
        stop();
        if (show && !parent.isPaused() && sameAccount()) {
            parent.showDialog(box().setTitle(tr("Мои сообщения", "My messages")).setMessage(text)
                    .setPositiveButton("OK", null).create());
        }
    }
}
