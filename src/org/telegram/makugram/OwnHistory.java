/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.app.Dialog;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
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
    private boolean server, stopped;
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
        this.active = active;
        this.eligibility = eligibility;
        this.loaded = loaded;
        this.local = local;
        key = owner + "/" + dialog;
    }

    private boolean sameAccount() {
        return owner > 0 && owner == UserConfig.getInstance(account).getClientUserId();
    }

    private boolean valid() {
        if (stopped || dialog >= 0 || host == null || host.isDestroyed() || host.isFinishing()
                || parent.getParentActivity() != host || parent.getCurrentAccount() != account
                || account != UserConfig.selectedAccount || !sameAccount() || !active.getAsBoolean()
                || mc.isFrozen() || MakuDialogs.isSecret(account, dialog) || MakuSettings.streamerMode(host, owner)) return false;
        TLRPC.Chat chat = mc.getChat(-dialog);
        return chat != null && chat.id == -dialog && ChatObject.isChannel(chat) && chat.megagroup
                && !chat.broadcast && !ChatObject.isNotInChat(chat) && !ChatObject.isForum(chat)
                && !ChatObject.isMonoForum(chat) && !chat.noforwards
                && (chatName == null || chatName.equals(chat.title));
    }

    private AlertDialog.Builder box() { return new AlertDialog.Builder(host, parent.getResourceProvider()); }
    private void scope() {
        if (!valid()) return;
        chatName = mc.getChat(-dialog).title;
        parent.showDialog(box().setTitle(tr("Мои сообщения", "My messages"))
                .setItems(new CharSequence[] {tr("Уже загруженные", "Loaded messages"),
                        tr("Найти на сервере Telegram", "Search Telegram history")}, (d, i) -> {
                    if (i != 0 && i != 1) return;
                    server = i == 1;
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
        if (!server) labels.add(tr("Вся загруженная история", "All loaded history"));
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
        return m.peer_id instanceof TLRPC.TL_peerChannel && m.peer_id.channel_id == -dialog
                && m.from_id instanceof TLRPC.TL_peerUser && m.from_id.user_id == owner
                && m.out && !m.post && !m.pinned && !m.noforwards && m.grouped_id == 0
                && m.ttl_period == 0 && message.canDeleteMessage(false, mc.getChat(-dialog));
    }

    private void begin() {
        if (!valid() || start < 0 || start > end || end <= 0 || server && start == 0) return;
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

    private interface Result { void accept(TLRPC.messages_Messages page); }
    private void read(TLObject request, Result result) {
        if (!running()) { stop(); return; }
        readToken = cm.sendRequest(request, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            readToken = 0;
            if (!running()) { stop(); return; }
            if (error != null || !(response instanceof TLRPC.messages_Messages)
                    || response instanceof TLRPC.TL_messages_messagesNotModified) {
                finish(tr("Telegram не подтвердил список. Повторите поиск позже.", "Cannot verify history. Search again later."));
                return;
            }
            result.accept((TLRPC.messages_Messages) response);
        }), ConnectionsManager.RequestFlagFailOnServerErrors);
    }

    private void page() {
        if (!running()) { stop(); return; }
        TLRPC.TL_messages_search q = new TLRPC.TL_messages_search();
        q.peer = mc.getInputPeer(dialog);
        if (!(q.peer instanceof TLRPC.TL_inputPeerChannel) || q.peer.channel_id != -dialog) { changed(); return; }
        q.from_id = new TLRPC.TL_inputPeerSelf();
        q.filter = new TLRPC.TL_inputMessagesFilterEmpty();
        q.saved_reaction = null;
        q.q = "";
        q.min_date = (int) Math.max(0, start - 1);
        q.max_date = (int) Math.min(Integer.MAX_VALUE, end + 1);
        q.limit = 100;
        q.offset_id = ledger.cursor;
        read(q, result -> {
            int cursor = Integer.MAX_VALUE;
            for (TLRPC.Message m : result.messages) {
                if (m.id <= 0) continue;
                cursor = Math.min(cursor, m.id);
                if (m instanceof TLRPC.TL_messageEmpty || m.date < start || m.date > end
                        || !(m.from_id instanceof TLRPC.TL_peerUser) || m.from_id.user_id != owner || !m.out
                        || !(m.peer_id instanceof TLRPC.TL_peerChannel) || m.peer_id.channel_id != -dialog) continue;
                if (allowed(new MessageObject(account, m, false, false)) && !add(m)) return;
            }
            progress.setMessage(tr("Подходящих сообщений ", "Eligible messages ") + ledger.ordered.size()
                    + tr(" · страниц ", " · pages ") + (ledger.pages + 1));
            if (result.messages.isEmpty() || result instanceof TLRPC.TL_messages_messages) preview();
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
                + "\n" + (start == 0 ? tr("Вся загруженная история", "All loaded history")
                : dates.format(new Date(start * 1000L)) + " — " + dates.format(new Date(end * 1000L)));
        parent.showDialog(box().setTitle(tr("Удалить для всех?", "Delete for everyone?"))
                .setMessage(scope + "\n" + tr("Ваших сообщений ", "Your messages ") + ledger.ordered.size()
                        + tr("\n\nАльбомы, закреплённые и защищённые сообщения исключены. Удаление необратимо. Остановка не вернёт уже удалённое.",
                            "\n\nAlbums, pinned and protected messages are excluded. Deletion is irreversible. Stopping cannot undo completed batches."))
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
        TLRPC.TL_channels_getMessages lookup = new TLRPC.TL_channels_getMessages();
        lookup.channel = mc.getInputChannel(-dialog);
        if (!(lookup.channel instanceof TLRPC.TL_inputChannel) || lookup.channel.channel_id != -dialog) { changed(); return; }
        lookup.id.addAll(ids);
        read(lookup, response -> {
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
        TLRPC.TL_channels_deleteMessages request = new TLRPC.TL_channels_deleteMessages();
        request.channel = mc.getInputChannel(-dialog);
        if (!(request.channel instanceof TLRPC.TL_inputChannel) || request.channel.channel_id != -dialog) { changed(); return; }
        request.id.addAll(ids);
        submitted += ids.size();
        inFlight = true;
        // Never repeat or cancel a dispatched mutation. Cache changes follow a server response only.
        cm.sendRequest(request, (result, error) -> {
            final boolean ok = error == null && result instanceof TLRPC.TL_messages_affectedMessages;
            if (ok && sameAccount()) {
                mc.makuOwnHistoryPts(owner, -dialog, (TLRPC.TL_messages_affectedMessages) result);
            }
            AndroidUtilities.runOnUIThread(() -> {
                inFlight = false;
                if (ok && sameAccount()) {
                    ledger.ack(ids);
                    mc.deleteMessages(new ArrayList<>(ids), null, null, dialog, 0, true, ChatActivity.MODE_DEFAULT, true);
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
