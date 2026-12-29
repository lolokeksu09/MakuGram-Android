/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ChatActivity;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Set;

/** Native tools. Search requests never mark messages as read, save the query, or upload the reference file. */
public final class ChannelTools extends BaseFragment {
    private static String tr(String ru, String en) {
        return "ru".equals(LocaleController.getInstance().getCurrentLocale().getLanguage()) ? ru : en;
    }
    private enum Tool {
        PHOTO("Похожие фото", "Similar photos"),
        VIDEO("Перезаливы видео", "Reuploaded videos"),
        REACTIONS("Популярные реакции", "Most reactions"),
        ACTIVITY("Пересылки и комментарии", "Forwards and replies"),
        STALE("Заброшенные каналы", "Inactive channels"),
        TERMS("Переписки по словам", "Chats by keyword"),
        EMPTY("Пустые диалоги", "Empty chats"),
        BOTS("Боты и удалённые аккаунты", "Bots and deleted accounts"),
        ADMIN("Где я администратор", "Chats I manage");
        final String ru, en;
        Tool(String ru, String en) { this.ru = ru; this.en = en; }
        String title() { return tr(ru, en); }
    }

    public static void show(BaseFragment parent, int account) {
        if (parent.getParentActivity() == null || parent.isPaused() || parent.getCurrentAccount() != account) return;
        long owner = UserConfig.getInstance(account).getClientUserId();
        if (owner <= 0) return;
        CharSequence[] names = new CharSequence[Tool.values().length];
        for (int i = 0; i < names.length; i++) names[i] = Tool.values()[i].title();
        parent.showDialog(new AlertDialog.Builder(parent.getParentActivity(), parent.getResourceProvider())
                .setTitle(tr("Поиск и очистка", "Search and cleanup"))
                .setItems(names, (d, i) -> {
                    if (parent.getCurrentAccount() == account && !parent.isPaused()
                            && UserConfig.getInstance(account).getClientUserId() == owner) {
                        parent.presentFragment(new ChannelTools(account, owner, Tool.values()[i]));
                    }
                }).setNegativeButton(tr("Закрыть", "Close"), null).create());
    }

    private static final int PICK = 24972;
    private static final int MAX_RESULTS = 5000;
    private final long owner;
    private final Tool tool;
    private final MessagesController mc;
    private final ConnectionsManager cm;
    private final int account;
    private final ArrayList<Peer> peers = new ArrayList<>();
    private final HashSet<Long> seen = new HashSet<>();
    private final ArrayList<Row> rows = new ArrayList<>();
    private final LinkedHashMap<Long, Peer> checked = new LinkedHashMap<>();
    private final Set<String> missingWords = new HashSet<>();
    private final Set<String> hitIds = new HashSet<>();
    private LinearLayout root, form;
    private ListView list;
    private TextView status, primary, cleanup, source;
    private EditText threshold, query, scope, days;
    private CheckBox option;
    private String[] terms;
    private String[] scopeTerms;
    private String emoji;
    private boolean running, cleaning, flag, destroyed, incomplete;
    private int number, generation, requestId, fileGeneration, index, pages, skipped, sent, folder;
    private int width, height, older, ordinary, offset, offsetDate, since;
    private long millis, offsetPeer, sampleBytes;
    private Runnable next;
    private final ArrayList<Peer> queue = new ArrayList<>();
    private static final class Peer {
        long id;
        String name;
        int top, date, unread, read;
        boolean bot, deleted, creator;
    }
    private static final class Row {
        final Peer peer;
        final String label;
        final int message, score;
        Row(Peer p, String l, int m, int s) { peer = p; label = l; message = m; score = s; }
    }

    private ChannelTools(int account, long owner, Tool tool) {
        setCurrentAccount(account);
        this.owner = owner;
        this.account = account;
        this.tool = tool;
        mc = MessagesController.getInstance(account);
        cm = ConnectionsManager.getInstance(account);
    }
    private boolean media() { return tool == Tool.PHOTO || tool == Tool.VIDEO; }
    private boolean ranked() { return tool == Tool.ACTIVITY || tool == Tool.REACTIONS; }
    private boolean mutable() { return tool == Tool.EMPTY || tool == Tool.BOTS || tool == Tool.TERMS || tool == Tool.STALE; }
    private boolean valid() {
        return !destroyed && UserConfig.selectedAccount == account && root != null && getParentActivity() != null && !getParentActivity().isFinishing()
                && getCurrentAccount() == account && UserConfig.getInstance(account).getClientUserId() == owner
                && !MakuSettings.streamerMode(root.getContext(), owner);
    }
    private boolean active() { return running && valid() && !isPaused(); }
    private boolean visible(long did) {
        if (!valid() || did == owner || did == 0 || UserObject.isService(did)
                || did == UserObject.VERIFY || did == UserObject.OAUTH || UserObject.isReplyUser(did)
                || MakuDialogs.isSecret(account, did)
                || MakuSettings.hiddenDialogs(root.getContext(), owner).contains(did)) return false;
        TLRPC.User user = did > 0 ? mc.getUser(did) : null;
        return did < 0 || user != null && !MakuSettings.isFullyHiddenUser(root.getContext(), account, user)
                && !MakuSettings.isMaskedUser(root.getContext(), account, user);
    }

    private static int dp(int n) { return AndroidUtilities.dp(n); }
    private <T extends TextView> T style(T v) {
        v.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
        v.setTextSize(15);
        v.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        v.setMinHeight(dp(48));
        v.setPaddingRelative(dp(12), dp(6), dp(12), dp(6));
        return v;
    }
    private TextView action(LinearLayout box, String text, Runnable click) {
        TextView v = style(new TextView(box.getContext()));
        v.setText(text);
        if (click != null) {
            v.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteValueText));
            v.setBackground(Theme.createSelectorDrawable(getThemedColor(Theme.key_listSelector)));
            v.setOnClickListener(ignore -> click.run());
            v.setFocusable(true);
        }
        box.addView(v, new LinearLayout.LayoutParams(-1, -2));
        return v;
    }
    private EditText input(String hint, String initial) {
        EditText v = style(new EditText(form.getContext()));
        v.setHint(hint);
        v.setHintTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText));
        v.setSingleLine(true);
        v.setSaveEnabled(false);
        v.setFilters(new InputFilter[] { new InputFilter.LengthFilter(256) });
        if (initial != null) { v.setInputType(InputType.TYPE_CLASS_NUMBER); v.setText(initial); }
        form.addView(v, new LinearLayout.LayoutParams(-1, -2));
        return v;
    }

    @Override public View createView(Context context) {
        stop();
        cleaning = false;
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setTitle(tool.title());
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) { if (id == -1) finishFragment(); }
        });
        root = new LinearLayout(context);
        fragmentView = root;
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundWhite));
        root.setFocusableInTouchMode(true);
        root.requestFocus();
        form = new LinearLayout(context);
        form.setOrientation(LinearLayout.VERTICAL);
        android.widget.ScrollView scroll = new android.widget.ScrollView(context);
        scroll.addView(form);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        if (media()) source = action(form, tr("Выбрать образец с устройства", "Select local sample"), this::pick);
        if (media() || ranked()) scope = input(tr("Название чата или ID через запятую", "Chat names or IDs, comma separated"), null);
        if (ranked() || media()) {
            String daysHint = tr("За сколько дней (0 — вся история)", "Days to scan (0 for all history)");
            action(form, daysHint, null);
            days = input(daysHint, "30");
            days.setContentDescription(daysHint);
        }
        if (tool == Tool.TERMS) query = input(tr("Любое из слов через запятую", "Any keyword, comma separated"), null);
        if (tool == Tool.REACTIONS) query = input(tr("Эмодзи или пусто для всех", "Emoji or leave blank for all"), null);
        if (ranked() || tool == Tool.STALE || tool == Tool.EMPTY) {
            String label = tool == Tool.STALE ? tr("Дней без активности", "Days inactive")
                    : tool == Tool.EMPTY ? tr("Максимум сообщений (0–3)", "Maximum messages (0–3)")
                    : tr("Минимальное количество", "Minimum count");
            action(form, label, null);
            threshold = input(label, tool == Tool.EMPTY ? "0" : tool == Tool.STALE ? "90" : "10");
            threshold.setContentDescription(label);
        }
        if (media() || tool == Tool.ACTIVITY || tool == Tool.STALE || tool == Tool.TERMS) {
            option = style(new CheckBox(context));
            option.setText(media() ? tr("Учитывать другие разрешения", "Allow resized copies")
                    : tool == Tool.TERMS ? tr("Все слова в одной переписке", "All keywords in one chat")
                    : tool == Tool.STALE ? tr("Есть непрочитанные посты старше срока", "Contains unread posts older than the cutoff")
                    : tr("Комментарии вместо пересылок", "Rank comments instead of forwards"));
            form.addView(option);
        }
        if (tool == Tool.BOTS) action(form, tr("Боты с непрочитанными сообщениями или без ваших ответов могут быть полезными. Проверьте каждый чат.",
                "Bots with unread messages or no replies from you may be useful. Review each chat."), null);
        if (media()) action(form, tr("Сравниваются размеры, длительность и объём файла. Совпадение не доказывает тождество файлов.",
                "Dimensions, duration and file size only. A match does not prove identical content."), null);
        if (media() || ranked()) action(form, tr("Пустой список — все доступные чаты. Поиск по истории может занять время.",
                "Leave blank for all eligible chats. History scans can take time."), null);
        primary = action(root, "", () -> {
            if (running) { finish(tr("Остановлено", "Stopped")); }
            else begin();
        });
        status = action(root, "", null);
        status.setTextSize(13);
        cleanup = action(root, "", this::confirm);
        list = new ListView(context);
        list.setAdapter(adapter);
        list.setOnItemClickListener((v, row, pos, id) -> open(rows.get(pos)));
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        refresh();
        return fragmentView;
    }

    private final BaseAdapter adapter = new BaseAdapter() {
        @Override public int getCount() { return rows.size(); }
        @Override public Row getItem(int position) { return rows.get(position); }
        @Override public long getItemId(int position) { return position; }
        @Override public View getView(int pos, View old, ViewGroup container) {
            Context c = container.getContext();
            LinearLayout holder = new LinearLayout(c);
            holder.setGravity(Gravity.CENTER_VERTICAL);
            Row r = getItem(pos);
            if (!visible(r.peer.id)) return holder;
            TextView title = style(new TextView(c));
            title.setText(r.peer.name + "\n" + r.label);
            holder.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
            if (mutable() && !running && r.peer.top > 0 && r.peer.top < Integer.MAX_VALUE) {
                CheckBox box = new CheckBox(c);
                box.setMinWidth(dp(48));
                box.setMinHeight(dp(48));
                box.setFocusable(false);
                box.setChecked(checked.containsKey(r.peer.id));
                box.setContentDescription(tr("Выбрать ", "Select ") + r.peer.name);
                box.setOnCheckedChangeListener((b, on) -> {
                    if (on && visible(r.peer.id)) checked.put(r.peer.id, r.peer);
                    else checked.remove(r.peer.id);
                    updateCleanup();
                });
                holder.addView(box);
            }
            return holder;
        }
    };
    private void updateCleanup() {
        cleanup.setVisibility(running || checked.isEmpty() ? View.GONE : View.VISIBLE);
        cleanup.setText((tool == Tool.STALE ? tr("Отписаться", "Leave channels") : tr("Удалить чаты у себя", "Delete chats for me"))
                + " (" + checked.size() + ")");
    }
    private void refresh() {
        if (root == null) return;
        primary.setEnabled(running || valid());
        primary.setText(running ? tr("Остановить", "Stop") : tr("Начать поиск", "Search"));
        for (int i = 0; i < form.getChildCount(); i++) form.getChildAt(i).setEnabled(!running);
        form.setEnabled(!running);
        ((View) form.getParent()).setVisibility(running ? View.GONE : View.VISIBLE);
        updateCleanup();
        adapter.notifyDataSetChanged();
    }
    private void open(Row r) {
        if (cleaning || isPaused() || !visible(r.peer.id)) return;
        Bundle args = new Bundle();
        if (r.peer.id < 0) args.putLong("chat_id", -r.peer.id);
        else args.putLong("user_id", r.peer.id);
        if (r.message != 0) args.putInt("message_id", r.message);
        if (mc.checkCanOpenChat(args, this)) {
            ChatActivity chat = new ChatActivity(args);
            chat.setCurrentAccount(account);
            presentFragment(chat);
        }
    }


    private void pick() {
        if (!valid() || running) return;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.setType(tool == Tool.PHOTO ? "image/*" : "video/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        try { startActivityForResult(intent, PICK); }
        catch (RuntimeException e) { status.setText(tr("Выбор файлов недоступен", "File picker unavailable")); }
    }
    @Override public void onActivityResultFragment(int request, int result, Intent data) {
        if (request != PICK) { super.onActivityResultFragment(request, result, data); return; }
        if (result != Activity.RESULT_OK || data == null || !valid()) return;
        Uri uri = data.getData();
        if (uri == null || !"content".equals(uri.getScheme())) return;
        Context c = root.getContext().getApplicationContext();
        int token = ++fileGeneration;
        width = height = 0;
        source.setText(tr("Чтение метаданных…", "Reading metadata…"));
        new Thread(() -> {
            int w = 0, h = 0;
            long ms = 0;
            try {
                if (tool == Tool.PHOTO) {
                    BitmapFactory.Options opts = new BitmapFactory.Options();
                    opts.inJustDecodeBounds = true;
                    try (InputStream stream = c.getContentResolver().openInputStream(uri)) {
                        BitmapFactory.decodeStream(stream, null, opts);
                    }
                    w = opts.outWidth; h = opts.outHeight;
                } else {
                    MediaMetadataRetriever reader = new MediaMetadataRetriever();
                    try {
                        reader.setDataSource(c, uri);
                        w = Integer.parseInt(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
                        h = Integer.parseInt(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
                        ms = Long.parseLong(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
                        String rotation = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
                        if ("90".equals(rotation) || "270".equals(rotation)) { int tmp = w; w = h; h = tmp; }
                    } finally { reader.release(); }
                }
            } catch (Exception failed) { w = h = 0; }
            long bytes = -1;
            try (android.content.res.AssetFileDescriptor fd = c.getContentResolver().openAssetFileDescriptor(uri, "r")) {
                if (fd != null) bytes = fd.getLength();
            } catch (Exception ignored) { /* Remote providers may not expose length. */ }
            long length = bytes;
            int x = w, y = h;
            long duration = ms;
            AndroidUtilities.runOnUIThread(() -> {
                if (token != fileGeneration || !valid()) return;
                width = x; height = y; millis = duration; sampleBytes = length;
                source.setText(x > 0 && y > 0 && (tool != Tool.VIDEO || duration > 0)
                        ? x + " × " + y + (duration > 0 ? " · " + duration + " ms" : "") + tr(" · Изменить", " · Change")
                        : tr("Не удалось прочитать. Выбрать другой файл", "Cannot read file. Choose another"));
            });
        }, "MakuMetadata").start();
    }
    private void begin() {
        if (!valid()) { status.setText(tr("Проверьте аккаунт и режим стримера", "Check account and streamer mode")); return; }
        if (media() && (width <= 0 || height <= 0 || tool == Tool.VIDEO && millis <= 0)) {
            status.setText(tr("Выберите образец", "Choose a sample")); return;
        }
        try {
            int history = days == null ? 0 : Integer.parseInt(days.getText().toString());
            if (history < 0) throw new NumberFormatException();
            since = history == 0 ? 0 : (int) Math.max(0L, cm.getCurrentTime() - history * 86400L);
            number = threshold == null ? 0 : Integer.parseInt(threshold.getText().toString());
            if (number < 0 || tool == Tool.EMPTY && number > 3 || tool == Tool.STALE && number == 0) throw new NumberFormatException();
        } catch (NumberFormatException e) { status.setText(tr("Проверьте число", "Check the number")); return; }
        emoji = query == null ? "" : query.getText().toString().trim();
        terms = ChannelToolsPolicy.terms(emoji);
        if (tool == Tool.TERMS && terms.length == 0) { status.setText(tr("Введите слова", "Enter keywords")); return; }
        scopeTerms = ChannelToolsPolicy.terms(scope == null ? "" : scope.getText().toString());
        flag = option != null && option.isChecked();
        if (root.findFocus() != null) AndroidUtilities.hideKeyboard(root.findFocus());
        peers.clear(); checked.clear(); rows.clear(); seen.clear(); hitIds.clear();
        index = pages = skipped = folder = offset = offsetDate = 0;
        offsetPeer = 0;
        generation++;
        incomplete = false;
        running = true;
        refresh();
        dialogs();
    }

    private interface Reply { void accept(TLObject response); }
    private void request(TLObject request, Reply reply) {
        if (!active()) return;
        int token = generation;
        requestId = cm.sendRequest(request, (result, error) -> AndroidUtilities.runOnUIThread(() -> {
            if (generation != token || !active()) return;
            requestId = 0;
            if (error != null || result == null) {
                if (cleaning || error != null && (error.code == 420 || error.code == 429 || error.code < 0)) {
                    finish(tr("Остановлено, ошибка Telegram ", "Stopped, Telegram error ") + (error == null ? "" : error.code));
                } else { skipped++; incomplete = true; reply.accept(null); }
                return;
            }
            reply.accept(result);
        }));
    }
    private void later(Runnable action) {
        // Some branches return early after adding a hit. Publish the changed count before yielding to ListView.
        if (list != null && list.getCount() != rows.size()) adapter.notifyDataSetChanged();
        int token = generation;
        next = () -> { if (token == generation && active()) action.run(); };
        AndroidUtilities.runOnUIThread(next, cleaning ? 800 : 260);
    }
    private void dialogs() {
        if (seen.size() >= 50000) { incomplete = true; advance(); return; }
        status.setText(tr("Чаты и архив… ", "Chats and archive… ") + seen.size());
        TLRPC.TL_messages_getDialogs req = new TLRPC.TL_messages_getDialogs();
        req.flags = 2;
        req.folder_id = folder;
        req.exclude_pinned = offsetPeer != 0;
        req.limit = 100;
        req.offset_date = offsetDate;
        req.offset_id = offset;
        req.offset_peer = offsetPeer == 0 ? new TLRPC.TL_inputPeerEmpty() : mc.getInputPeer(offsetPeer);
        request(req, result -> {
            if (!(result instanceof TLRPC.messages_Dialogs)) { incomplete = true; nextFolder(); return; }
            TLRPC.messages_Dialogs data = (TLRPC.messages_Dialogs) result;
            mc.putUsers(data.users, false);
            mc.putChats(data.chats, false);
            HashMap<Long, TLRPC.Message> tops = new HashMap<>();
            for (TLRPC.Message m : data.messages) tops.put(MessageObject.getDialogId(m), m);
            TLRPC.Message cursor = null;
            for (TLRPC.Dialog d : data.dialogs) {
                if (d.peer == null || d instanceof TLRPC.TL_dialogFolder) continue;
                long id = DialogObject.getPeerDialogId(d.peer);
                TLRPC.Message top = tops.get(id);
                if (top != null && !d.pinned && top.id > 0 && top.date > 0) cursor = top;
                if (id == 0 || !seen.add(id) || !visible(id)) continue;
                if ((media() || tool == Tool.TERMS) && mc.isPeerNoForwards(id)) continue;
                Peer p = new Peer();
                p.id = id;
                p.top = d.top_message;
                p.date = top == null ? 0 : top.date;
                p.unread = d.unread_count;
                p.read = d.read_inbox_max_id;
                if (DialogObject.isUserDialog(id)) {
                    if (ranked() || tool == Tool.STALE || tool == Tool.ADMIN) continue;
                    TLRPC.User u = mc.getUser(id);
                    if (u == null || UserObject.isUserSelf(u)) continue;
                    p.bot = u.bot;
                    p.deleted = UserObject.isDeleted(u);
                    if (tool == Tool.BOTS && !p.bot && !p.deleted || tool == Tool.EMPTY && (p.bot || p.deleted)) continue;
                    p.name = UserObject.getUserName(u);
                } else if (DialogObject.isChatDialog(id)) {
                    if (tool == Tool.BOTS || tool == Tool.EMPTY || tool == Tool.TERMS) continue;
                    TLRPC.Chat chat = mc.getChat(-id);
                    if (chat == null || ChatObject.isNotInChat(chat) || ChatObject.isMonoForum(chat)) continue;
                    if ((ranked() || tool == Tool.STALE) && (!ChatObject.isChannel(chat) || !chat.broadcast)) continue;
                    if (tool == Tool.ADMIN && !ChatObject.hasAdminRights(chat) && !chat.creator) continue;
                    if (tool == Tool.STALE && (ChatObject.hasAdminRights(chat) || chat.creator)) continue;
                    p.name = chat.title;
                    p.creator = chat.creator;
                } else continue;
                if (p.name != null) p.name = ChannelToolsPolicy.safeName(p.name);
                if (p.name == null || p.name.isEmpty()) p.name = Long.toString(id);
                if (!ChannelToolsPolicy.inScope(scopeTerms, p.name, id)) continue;
                peers.add(p);
            }
            if (result instanceof TLRPC.TL_messages_dialogsSlice && !data.dialogs.isEmpty()) {
                if (cursor != null && (cursor.id != offset || MessageObject.getDialogId(cursor) != offsetPeer)
                        && (offsetDate == 0 || cursor.date <= offsetDate)) {
                    offsetPeer = MessageObject.getDialogId(cursor);
                    offsetDate = cursor.date;
                    offset = cursor.id;
                    later(this::dialogs);
                    return;
                }
                incomplete = true;
            }
            nextFolder();
        });
    }
    private void nextFolder() {
        offsetPeer = offset = offsetDate = 0;
        if (++folder == 1) later(this::dialogs);
        else advance();
    }
    private void advance() {
        int budget = 32;
        while (active() && index < peers.size()) {
            if (--budget == 0) { later(this::advance); return; }
            Peer p = peers.get(index++);
            if (!visible(p.id)) continue;
            if (tool == Tool.ADMIN) {
                add(p, p.creator ? tr("Владелец", "Owner") : tr("Администратор", "Administrator"), 0, p.creator ? 1 : 0);
            } else if (tool == Tool.BOTS && (p.deleted || p.unread > 0)) {
                add(p, p.deleted ? tr("Удалённый аккаунт", "Deleted account") : tr("Бот, непрочитанных ", "Bot, unread ") + p.unread, 0, 0);
            } else if (tool == Tool.STALE && !flag) {
                stale(p, p.date);
            } else if (tool != Tool.STALE || p.unread > 0) {
                missingWords.clear();
                if (tool == Tool.TERMS) Collections.addAll(missingWords, terms);
                older = ordinary = 0;
                later(() -> history(p));
                return;
            }
        }
        finish(tr("Поиск завершён", "Scan finished"));
    }
    private void stale(Peer p, int date) {
        if (ChannelToolsPolicy.stale(cm.getCurrentTime(), date, number)) {
            int days = (cm.getCurrentTime() - date) / 86400;
            add(p, days + (flag ? tr(" дн. · непрочитанный пост", " days · unread post") : tr(" дн. без постов", " days without posts")), 0, days);
        }
    }
    private void add(Peer p, String label, int message, int score) {
        if (!hitIds.add(p.id + "/" + message)) return;
        if (rows.size() < MAX_RESULTS) rows.add(new Row(p, label, message, score));
        else incomplete = true;
    }
    private void history(Peer p) {
        if (!visible(p.id)) { advance(); return; }
        status.setText(index + "/" + peers.size() + tr(" чатов · страниц ", " chats · pages ") + (++pages)
                + tr(" · найдено ", " · matches ") + rows.size());
        TLRPC.InputPeer peer = mc.getInputPeer(p.id);
        if (peer == null || peer instanceof TLRPC.TL_inputPeerEmpty) { skipped++; advance(); return; }
        if (media()) {
            TLRPC.TL_messages_search q = new TLRPC.TL_messages_search();
            q.peer = peer;
            q.q = "";
            q.saved_reaction = null;
            q.min_date = since;
            q.filter = tool == Tool.PHOTO ? new TLRPC.TL_inputMessagesFilterPhotos() : new TLRPC.TL_inputMessagesFilterVideo();
            q.offset_id = older;
            q.limit = 100;
            request(q, result -> scan(p, result));
        } else {
            TLRPC.TL_messages_getHistory q = new TLRPC.TL_messages_getHistory();
            q.peer = peer;
            q.offset_id = older;
            q.limit = tool == Tool.EMPTY ? 10 : 100;
            if (tool == Tool.STALE) {
                q.min_id = Math.max(0, p.read);
            }
            request(q, result -> scan(p, result));
        }
    }


    private void scan(Peer p, TLObject result) {
        if (!(result instanceof TLRPC.messages_Messages) || !visible(p.id)) { advance(); return; }
        TLRPC.messages_Messages data = (TLRPC.messages_Messages) result;
        if (media()) {
            mc.putUsers(data.users, false);
            mc.putChats(data.chats, false);
        }
        int previous = older;
        for (TLRPC.Message m : data.messages) {
            if (m.id <= 0 || previous > 0 && m.id >= previous) continue;
            if (older == 0 || m.id < older) older = m.id;
            if (m instanceof TLRPC.TL_messageEmpty || MessageObject.getDialogId(m) != p.id) {
                if (tool == Tool.EMPTY || tool == Tool.BOTS) { skipped++; advance(); return; }
                continue;
            }
            if (m.date < since) { advance(); return; }
            if (tool == Tool.STALE) {
                if (m.id <= p.read) { advance(); return; }
                if (ChannelToolsPolicy.stale(cm.getCurrentTime(), m.date, number)) {
                    stale(p, m.date);
                    advance();
                    return;
                }
                continue;
            }
            if (m.action != null) continue;
            ordinary++;
            if ((tool == Tool.EMPTY && ordinary > number) || (tool == Tool.BOTS && m.out)) {
                advance();
                return;
            }
            if (tool == Tool.EMPTY || tool == Tool.BOTS || m.noforwards || m.ttl_period > 0
                    || m.media != null && (m.media.spoiler || m.media.ttl_seconds != 0)) continue;
            if ((tool == Tool.TERMS || media()) && mc.isPeerNoForwards(p.id)) { advance(); return; }
            if (tool == Tool.TERMS) {
                boolean spoiler = false;
                for (TLRPC.MessageEntity entity : m.entities) if (entity instanceof TLRPC.TL_messageEntitySpoiler) spoiler = true;
                if (spoiler || m.message == null) continue;
                if (flag) {
                    String lower = m.message.toLowerCase(Locale.ROOT);
                    for (String word : terms) if (lower.contains(word)) missingWords.remove(word);
                }
                if (flag ? missingWords.isEmpty() : ChannelToolsPolicy.matches(terms, m.message)) {
                    add(p, tr("Совпадение в переписке", "Keyword match") + " · " + date(m), m.id, m.date);
                    advance();
                    return;
                }
            } else if (ranked() && m.post) {
                int score = 0;
                if (tool == Tool.REACTIONS) {
                    if (m.reactions != null) for (TLRPC.ReactionCount rc : m.reactions.results) {
                        if (emoji.isEmpty() || rc.reaction instanceof TLRPC.TL_reactionEmoji
                                && emoji.equals(((TLRPC.TL_reactionEmoji) rc.reaction).emoticon)) {
                            score = (int) Math.min(Integer.MAX_VALUE, (long) score + rc.count);
                        }
                    }
                } else score = !flag ? m.forwards : m.replies == null ? 0 : m.replies.replies;
                if (score >= number) add(p, score + " · " + date(m), m.id, score);
            } else if (media() && m.media != null) {
                TLRPC.Chat ch = p.id < 0 ? mc.getChat(-p.id) : null;
                long author = m.from_id == null ? 0 : MessageObject.getPeerId(m.from_id);
                if (ch != null && ch.noforwards || author > 0 && author != owner && !visible(author)) continue;
                if (tool == Tool.PHOTO && m.media.photo != null) {
                    TLRPC.PhotoSize match = null;
                    for (TLRPC.PhotoSize size : m.media.photo.sizes) {
                        if (ChannelToolsPolicy.similar(width, height, 0, size.w, size.h, 0, flag)) {
                            if (match == null || size.w > match.w) match = size;
                            if (size.w == width && size.h == height) { match = size; break; }
                        }
                    }
                    if (match != null) mediaResult(p, m, match.w, match.h, match.size);
                } else if (tool == Tool.VIDEO && m.media.document != null) {
                    for (TLRPC.DocumentAttribute a : m.media.document.attributes) {
                        if (a instanceof TLRPC.TL_documentAttributeVideo
                                && ChannelToolsPolicy.similar(width, height, millis, a.w, a.h, Math.round(a.duration * 1000), flag)) {
                            mediaResult(p, m, a.w, a.h, m.media.document.size);
                            break;
                        }
                    }
                }
            }
        }
        adapter.notifyDataSetChanged();
        if (rows.size() >= MAX_RESULTS) {
            incomplete = true;
            finish(tr("Лимит результатов", "Result limit"));
        } else if (!data.messages.isEmpty() && older == previous) {
            incomplete = true;
            skipped++;
            advance();
        } else if (!data.messages.isEmpty() && !(result instanceof TLRPC.TL_messages_messages)) {
            later(() -> history(p));
        } else {
            if (tool == Tool.EMPTY && ordinary <= number) add(p, tr("Сообщений ", "Messages ") + ordinary, 0, ordinary);
            if (tool == Tool.BOTS && ordinary > 0) add(p, tr("Бот без ваших ответов", "Bot with no replies from you"), 0, 0);
            advance();
        }
    }
    private void mediaResult(Peer p, TLRPC.Message m, int w, int h, long bytes) {
        boolean sameBytes = sampleBytes > 0 && sampleBytes == bytes;
        int score = (w == width && h == height ? 1 : 0) + (sameBytes ? 2 : 0);
        add(p, w + " × " + h + " · " + date(m)
                + (sameBytes ? tr(" · объём совпал", " · same file size") : ""), m.id, score);
    }
    private String date(TLRPC.Message m) {
        return java.text.DateFormat.getDateInstance().format(new java.util.Date(m.date * 1000L));
    }

    private void confirm() {
        if (!valid() || running || checked.isEmpty() || mc.isFrozen()) return;
        ArrayList<Peer> targets = new ArrayList<>();
        StringBuilder names = new StringBuilder();
        for (Peer p : checked.values()) {
            if (p.top <= 0 || p.top == Integer.MAX_VALUE || !visible(p.id)) continue;
            targets.add(p);
            names.append("\n").append(p.name.replace('\n', ' ')).append(" (").append(p.id).append(")");
            if (tool != Tool.STALE) names.append(tr(" · по №", " · through #")).append(p.top);
        }
        if (targets.isEmpty()) return;
        boolean leave = tool == Tool.STALE;
        String warning = leave
                ? tr("Вы выйдете из выбранных каналов. Для возвращения может потребоваться новое приглашение.",
                        "You will leave these channels. Rejoining may require a new invitation.")
                : tr("Только у вас будут удалены сообщения по указанный номер включительно. Удаление необратимо. Остановка не отменит отправленный запрос.",
                        "Messages through each indicated ID will be deleted for you only. This is irreversible. Stopping cannot undo a submitted request.");
        showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                .setTitle((leave ? tr("Покинуть каналы", "Leave channels") : tr("Удалить чаты", "Delete chats")) + " (" + targets.size() + ")")
                .setMessage(warning + "\n" + names)
                .setNegativeButton(tr("Отмена", "Cancel"), null)
                .setPositiveButton(leave ? tr("Выйти", "Leave") : tr("Удалить", "Delete"), (d, w) -> {
                    if (isPaused() || !valid() || running || mc.isFrozen()) return;
                    queue.clear(); queue.addAll(targets);
                    checked.clear();
                    index = sent = skipped = 0;
                    generation++;
                    running = cleaning = true;
                    refresh();
                    verifyNext();
                }).create());
    }

    private void verifyNext() {
        if (!active()) return;
        if (index >= queue.size() || mc.isFrozen()) {
            finish(index < queue.size() ? tr("Остановлено", "Stopped") : tr("Очередь обработана", "Queue processed"));
            return;
        }
        Peer p = queue.get(index++);
        status.setText(tr("Повторная проверка ", "Rechecking ") + index + "/" + queue.size());
        if (p.top <= 0 || p.top == Integer.MAX_VALUE || !visible(p.id)) { skipped++; later(this::verifyNext); return; }
        TLRPC.TL_inputDialogPeer lookup = new TLRPC.TL_inputDialogPeer();
        lookup.peer = mc.getInputPeer(p.id);
        if (lookup.peer == null || DialogObject.getPeerDialogId(lookup.peer) != p.id) {
            skipped++; later(this::verifyNext); return;
        }
        TLRPC.TL_messages_getPeerDialogs req = new TLRPC.TL_messages_getPeerDialogs();
        req.peers.add(lookup);
        request(req, result -> {
            if (!(result instanceof TLRPC.TL_messages_peerDialogs)) {
                finish(tr("Невозможно проверить чат", "Cannot verify chat")); return;
            }
            TLRPC.TL_messages_peerDialogs response = (TLRPC.TL_messages_peerDialogs) result;
            mc.putChats(response.chats, false);
            mc.putUsers(response.users, false);
            TLRPC.Dialog fresh = response.dialogs.size() == 1 ? response.dialogs.get(0) : null;
            TLRPC.Dialog local = mc.getDialog(p.id);
            if (fresh == null || fresh.peer == null || !visible(p.id) || mc.isFrozen()
                    || !ChannelToolsPolicy.unchanged(owner, UserConfig.getInstance(account).getClientUserId(),
                    p.id, DialogObject.getPeerDialogId(fresh.peer), p.top, fresh.top_message,
                    local == null ? 0 : local.top_message, fresh.draft instanceof TLRPC.TL_draftMessage
                            || local != null && local.draft instanceof TLRPC.TL_draftMessage)) {
                skipped++; later(this::verifyNext); return;
            }
            if (tool == Tool.STALE) {
                TLRPC.Chat chat = mc.getChat(-p.id);
                if (p.id >= 0 || chat == null || !p.name.equals(ChannelToolsPolicy.safeName(chat.title)) || !ChatObject.isChannel(chat) || !chat.broadcast
                        || ChatObject.isNotInChat(chat) || chat.creator || ChatObject.hasAdminRights(chat)
                        || flag && (fresh.read_inbox_max_id != p.read || fresh.unread_count <= 0)) {
                    skipped++; later(this::verifyNext); return;
                }
                TLRPC.TL_channels_leaveChannel leave = new TLRPC.TL_channels_leaveChannel();
                leave.channel = mc.getInputChannel(-p.id);
                if (!(leave.channel instanceof TLRPC.TL_inputChannel) || leave.channel.channel_id != -p.id) {
                    skipped++; later(this::verifyNext); return;
                }
                int token = generation;
                sent++;
                // Never cancel an already dispatched write. Process its acknowledgement even if the UI closed.
                cm.sendRequest(leave, (value, error) -> {
                    if (owner != UserConfig.getInstance(account).getClientUserId()) return;
                    boolean success = error == null && value instanceof TLRPC.Updates;
                    if (success) mc.processUpdates((TLRPC.Updates) value, false);
                    AndroidUtilities.runOnUIThread(() -> {
                        if (token != generation || !active()) return;
                        if (!success) { finish(tr("Не удалось выйти из канала", "Could not leave channel")); return; }
                        remove(p);
                        later(this::verifyNext);
                    });
                });
            } else {
                TLRPC.User u = mc.getUser(p.id);
                if (!DialogObject.isUserDialog(p.id) || u == null || UserObject.isUserSelf(u)
                        || p.deleted != UserObject.isDeleted(u) || p.bot != u.bot
                        || !p.name.equals(ChannelToolsPolicy.safeName(UserObject.getUserName(u)))
                        || !(lookup.peer instanceof TLRPC.TL_inputPeerUser)) {
                    skipped++; later(this::verifyNext); return;
                }
                int token = generation;
                boolean dispatched = mc.makuDeleteConfirmedDialog(owner, p.id, p.top,
                        () -> token == generation && cleaning && active() && visible(p.id), success -> {
                    if (token != generation || !cleaning || !active()) return;
                    if (!success) {
                        finish(tr("Операция не завершена. Проверьте переписку перед повтором.",
                                "Operation incomplete. Review the chat before retrying."));
                        return;
                    }
                    remove(p);
                    later(this::verifyNext);
                });
                if (dispatched) sent++;
                else { skipped++; later(this::verifyNext); }
            }
        });
    }
    private void remove(Peer p) {
        for (int i = rows.size() - 1; i >= 0; i--) if (rows.get(i).peer.id == p.id) rows.remove(i);
        adapter.notifyDataSetChanged();
    }
    private void stop() {
        generation++;
        if (next != null) AndroidUtilities.cancelRunOnUIThread(next);
        if (requestId != 0) cm.cancelRequest(requestId, true);
        next = null;
        requestId = 0;
        running = false;
    }
    private void finish(String caption) {
        stop();
        if (cleaning) {
            caption += tr(" · чатов передано на обработку ", " · chats submitted ") + sent + "/" + queue.size()
                    + tr(". Проверьте результат в Telegram.", ". Verify results in Telegram.");
        } else {
            Collections.sort(rows, (a, b) -> Integer.compare(b.score, a.score));
            caption += tr(" · найдено ", " · matches ") + rows.size();
            if (incomplete) caption += tr(" · неполные данные", " · incomplete");
        }
        queue.clear();
        cleaning = false;
        if (skipped > 0) caption += tr(" · пропущено ", " · skipped ") + skipped;
        status.setText(caption);
        refresh();
    }
    @Override public void onPause() {
        if (running) finish(tr("Остановлено", "Stopped"));
        super.onPause();
    }
    @Override public void onResume() {
        super.onResume();
        if (root == null) return;
        if (!valid()) { rows.clear(); checked.clear(); status.setText(tr("Проверьте аккаунт и режим стримера", "Check account and streamer mode")); }
        else {
            Set<Long> hidden = new HashSet<>();
            Set<Long> visited = new HashSet<>();
            for (Row row : rows) if (visited.add(row.peer.id) && !visible(row.peer.id)) {
                hidden.add(row.peer.id);
                checked.remove(row.peer.id);
            }
            if (!hidden.isEmpty()) {
                for (int i = rows.size() - 1; i >= 0; i--) if (hidden.contains(rows.get(i).peer.id)) rows.remove(i);
            }
        }
        refresh();
    }
    @Override public void clearViews() {
        fileGeneration++;
        stop();
        cleaning = false;
        root = null;
        source = null;
        width = height = 0;
        super.clearViews();
    }
    @Override public void onFragmentDestroy() {
        destroyed = true;
        fileGeneration++;
        stop();
        super.onFragmentDestroy();
    }
}
