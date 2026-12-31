/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.graphics.Bitmap;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashSet;
import org.telegram.messenger.ImageLoader;
import org.telegram.messenger.FileLoader;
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
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLMethod;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;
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
        if (owner <= 0 || UserConfig.selectedAccount != account) return;
        // A minimized scan sits directly beneath its own settings screen. Never reuse another stack or account.
        BaseFragment previous = parent.getParentLayout() == null ? null : parent.getParentLayout().getBackgroundFragment();
        if (previous instanceof ChannelTools) {
            ChannelTools task = (ChannelTools) previous;
            if (task.cover == parent) {
                if (task.owner != owner || task.account != account || !task.valid()) task.discard();
                else task.restore();
                return;
            }
        }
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
    private final Set<String> hitIds = new HashSet<>();
    private LinearLayout root, form;
    private ListView list;
    private TextView status, primary, cleanup, source, minimize;
    private BaseFragment cover;
    private LinearLayout taskBar;
    private TextView taskProgress;
    private boolean closing;
    private final NotificationCenter.NotificationCenterDelegate logout = (id, changedAccount, args) -> {
        if (id == NotificationCenter.appDidLogout && changedAccount == getCurrentAccount()) discard();
    };
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener privacyChanged = (settings, key) -> {
        if (cover != null && (key == null || key.startsWith("hidden") || key.startsWith("fullHidden")
                || key.startsWith("spam") || key.startsWith("secret") || key.equals("streamerMode")
                || key.equals("hideDialogsInSearch") || key.equals("filterSpamInSearch") || key.equals("hideMessagesFromBlocked")))
            discard();
    };
    private android.content.SharedPreferences watchedSettings;
    private EditText threshold, query, scope, days;
    private CheckBox option, remember, incoming, alsoUnread, fastSearch, creators, admins;
    private final HashMap<Long, Peer> keywordDialogs = new HashMap<>();
    private int keywordPage, rate;
    private TextView dateRange;
    private int fromDate, toDate, until;
    private boolean documentPass;
    private volatile int visualGeneration;
    private ArrayList<ChannelToolsPolicy.Frame> references = new ArrayList<>();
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
        boolean bot, deleted, creator, replied;
        int oldestUnread;
        ChannelToolsPolicy.KeywordHits hits;
        final ArrayList<String> preview = new ArrayList<>();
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
        return !destroyed && !closing && UserConfig.selectedAccount == account && root != null && getParentActivity() != null && !getParentActivity().isFinishing()
                && getCurrentAccount() == account && UserConfig.getInstance(account).getClientUserId() == owner
                && !MakuSettings.streamerMode(root.getContext(), owner);
    }
    static boolean canMinimize(boolean running, boolean cleaning, boolean closing, boolean paused, boolean hasResults) {
        return !cleaning && !closing && !paused && (running || hasResults);
    }

    static boolean canContinue(boolean running, boolean cleaning, boolean paused, boolean minimized,
                               boolean valid, boolean matchingAccount) {
        return running && valid && matchingAccount && (!paused || minimized && !cleaning);
    }

    private boolean active() {
        return canContinue(running, cleaning, isPaused(), cover != null, valid(),
                cover == null || cover.getCurrentAccount() == account);
    }

    @Override public boolean onFragmentCreate() {
        if (!super.onFragmentCreate()) return false;
        getNotificationCenter().addObserver(logout, NotificationCenter.appDidLogout);
        return true;
    }

    private void minimizeScan() {
        if (!valid() || !canMinimize(running, cleaning, closing, isPaused(), !rows.isEmpty())
                || cover != null || getParentLayout() == null || getParentLayout().getLastFragment() != this) return;
        BaseFragment settings = new MakuSettingsActivity(account, owner, null);
        cover = settings;
        if (!presentFragment(settings)) { cover = null; return; }
        watchedSettings = MakuSettings.prefs(root.getContext(), owner);
        watchedSettings.registerOnSharedPreferenceChangeListener(privacyChanged);
        AndroidUtilities.runOnUIThread(taskTick, 300L);
    }

    private final Runnable taskTick = new Runnable() {
        @Override public void run() {
            if (cover == null || destroyed || closing) return;
            if (!valid() || cleaning || cover.getCurrentAccount() != account
                    || getParentLayout() == null || !getParentLayout().getFragmentStack().contains(cover)) {
                discard();
                return;
            }
            View page = cover.getFragmentView();
            if (page instanceof android.widget.ScrollView && ((ViewGroup) page).getChildAt(0) instanceof LinearLayout) {
                LinearLayout settings = (LinearLayout) ((ViewGroup) page).getChildAt(0);
                if (taskBar == null || taskBar.getParent() != settings) {
                    removeBar();
                    taskBar = new LinearLayout(settings.getContext());
                    taskBar.setOrientation(LinearLayout.HORIZONTAL);
                    taskProgress = action(taskBar, "", ChannelTools.this::restore);
                    taskProgress.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
                    TextView cancel = action(taskBar, tr("Закрыть", "Close"), ChannelTools.this::discard);
                    cancel.setLayoutParams(new LinearLayout.LayoutParams(-2, -2));
                    settings.addView(taskBar, 0, new LinearLayout.LayoutParams(-1, -2));
                }
                // No query, chat title or message text in the compact control.
                taskProgress.setText(tool.title() + " · " + (running ? tr("Идёт поиск", "Searching") : tr("Готово", "Done"))
                        + "\n" + status.getText());
            }
            AndroidUtilities.runOnUIThread(this, 750L);
        }
    };

    private void removeBar() {
        if (taskBar != null && taskBar.getParent() instanceof ViewGroup)
            ((ViewGroup) taskBar.getParent()).removeView(taskBar);
        taskBar = null;
        taskProgress = null;
    }

    private void disconnectCover() {
        AndroidUtilities.cancelRunOnUIThread(taskTick);
        removeBar();
        if (watchedSettings != null) watchedSettings.unregisterOnSharedPreferenceChangeListener(privacyChanged);
        watchedSettings = null;
        cover = null;
    }

    private void restore() {
        if (cover == null || cleaning || !valid() || cover.isPaused() || cover.getCurrentAccount() != account
                || getParentLayout() == null || getParentLayout().getLastFragment() != cover
                || getParentLayout().getBackgroundFragment() != this) return;
        cover.finishFragment();
    }

    private void discard() {
        if (destroyed || closing) return;
        closing = true;
        stop();
        fileGeneration++;
        references = new ArrayList<>();
        peers.clear(); rows.clear(); checked.clear(); queue.clear(); seen.clear(); keywordDialogs.clear(); hitIds.clear();
        if (root != null) root.setVisibility(View.INVISIBLE);
        adapter.notifyDataSetChanged();
        BaseFragment settings = cover;
        disconnectCover();
        AndroidUtilities.runOnUIThread(() -> {
            if (destroyed || getParentLayout() == null) return;
            if (settings != null && getParentLayout().getLastFragment() == settings
                    && getParentLayout().getBackgroundFragment() == this) settings.finishFragment();
            else if (getParentLayout().getLastFragment() == this) finishFragment();
            else removeSelfFromStack(true);
        });
    }

    @Override public void onBecomeFullyVisible() {
        super.onBecomeFullyVisible();
        if (cover != null && getParentLayout() != null && getParentLayout().getLastFragment() == this) disconnectCover();
        if (closing) AndroidUtilities.runOnUIThread(() -> {
            if (!destroyed && getParentLayout() != null && getParentLayout().getLastFragment() == this) finishFragment();
        });
    }
    private boolean visible(long did) {
        if (!valid() || did == owner || did == 0 || UserObject.isService(did)
                || did == UserObject.VERIFY || did == UserObject.OAUTH || UserObject.isReplyUser(did)
                || MakuDialogs.isSecret(account, did)
                || MakuSettings.hiddenDialogs(root.getContext(), owner).contains(did)) return false;
        TLGen_User user = did > 0 ? mc.getUser(did) : null;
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
        if (media() || ranked()) {
            action(form, tr("Выбрать чаты из списка", "Choose chats from list"), this::pickPeers);
            scope = input(tr("Название чата или ID через запятую", "Chat names or IDs, comma separated"), null);
            scope.setFilters(new InputFilter[] { new InputFilter.LengthFilter(640) });
            if (media()) {
                remember = toggle(tr("Запоминать выбранные чаты", "Remember selected chats"));
                try {
                    String saved = MakuSettings.prefs(context, owner).getString("mediaSearchPeers", "");
                    LinkedHashSet<Long> restored = selectedPeers(saved);
                    if (!restored.isEmpty()) {
                        remember.setChecked(true);
                        scope.setText(android.text.TextUtils.join(", ", restored));
                    }
                } catch (ClassCastException ignored) {}
                remember.setOnCheckedChangeListener((b, enabled) -> {
                    if (!enabled && valid()) MakuSettings.prefs(context, owner).edit().remove("mediaSearchPeers").apply();
                });
            }
        }
        if (ranked() || media()) {
            String daysHint = media() ? tr("Последние 1–731 день", "Last 1–731 days")
                    : tr("За сколько дней (0 — вся история)", "Days to scan (0 for all history)");
            action(form, daysHint, null);
            days = input(daysHint, media() ? "30" : "0");
            days.setContentDescription(daysHint);
            dateRange = action(form, "", this::chooseDates);
            updateRange();
        }
        if (tool == Tool.TERMS) query = input(tr("Любое из слов через запятую", "Any keyword, comma separated"), null);
        if (tool == Tool.REACTIONS) {
            query = input(tr("Эмодзи, ⭐, #ID или пусто для всех", "Emoji, ⭐, #ID or blank for all"), null);
            action(form, tr("Выбрать реакцию канала", "Choose a channel reaction"), this::pickReaction);
        }
        if (ranked() || tool == Tool.STALE || tool == Tool.BOTS || tool == Tool.EMPTY) {
            String label = tool == Tool.STALE || tool == Tool.BOTS ? tr("Дней без активности", "Days inactive")
                    : tool == Tool.EMPTY ? tr("Максимум сообщений (0–3)", "Maximum messages (0–3)")
                    : tr("Минимальное количество", "Minimum count");
            action(form, label, null);
            threshold = input(label, tool == Tool.EMPTY ? "3" : tool == Tool.STALE || tool == Tool.BOTS ? "90" : "10");
            threshold.setContentDescription(label);
            if (tool == Tool.STALE || tool == Tool.BOTS) action(form, tr("Выбрать срок в месяцах", "Choose months"), this::pickMonths);
        }
        if (media() || tool == Tool.ACTIVITY || tool == Tool.STALE || tool == Tool.TERMS) {
            option = style(new CheckBox(context));
            option.setText(media() ? tr("Учитывать другие разрешения", "Allow resized copies")
                    : tool == Tool.TERMS ? tr("Все слова в одной переписке", "All keywords in one chat")
                    : tool == Tool.STALE ? tr("Есть непрочитанные посты старше срока", "Contains unread posts older than the cutoff")
                    : tr("Комментарии вместо пересылок", "Rank comments instead of forwards"));
            form.addView(option);
        }
        if (media() || tool == Tool.TERMS) option.setChecked(true);
        if (tool == Tool.TERMS) {
            incoming = toggle(tr("Только входящие", "Only incoming messages"));
            fastSearch = toggle(tr("Быстрый поиск · отправить ключевые слова в Telegram",
                    "Fast search · send keywords to Telegram"));
        }
        if (tool == Tool.ADMIN) {
            creators = toggle(tr("Где я владелец", "Where I am an owner"));
            admins = toggle(tr("Где я администратор", "Where I am an administrator"));
            creators.setChecked(true);
            admins.setChecked(true);
        }
        if (tool == Tool.STALE) {
            option.setText(tr("Только давно непрочитанные", "Only long-unread channels"));
            alsoUnread = toggle(tr("Без новых постов или давно не читали", "No new posts or long unread"));
            alsoUnread.setChecked(true);
            option.setOnCheckedChangeListener((box, on) -> { if (on) alsoUnread.setChecked(false); });
            alsoUnread.setOnCheckedChangeListener((box, on) -> { if (on) option.setChecked(false); });
        }
        if (tool == Tool.BOTS) action(form, tr("Боты с непрочитанными сообщениями или без ваших ответов могут быть полезными. Проверьте каждый чат.",
                "Bots with unread messages or no replies from you may be useful. Review each chat."), null);
        if (media()) action(form, tr("До 30 чатов. Сравнение по миниатюрам и метаданным на устройстве. Совпадения не доказывают тождество файлов.",
                "Up to 30 chats. Thumbnails and metadata are compared locally. Matches do not prove identical content."), null);
        if (ranked()) action(form, tr("Пустой список — все доступные каналы.", "Leave blank for all eligible channels."), null);
        primary = action(root, "", () -> {
            if (running) { finish(tr("Остановлено", "Stopped")); }
            else begin();
        });
        minimize = action(root, tr("Свернуть в настройки", "Minimize to settings"), this::minimizeScan);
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
            title.setText(r.peer.name + "\n" + r.label + (r.peer.preview.isEmpty() ? ""
                    : "\n" + android.text.TextUtils.join("\n", r.peer.preview)));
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
        minimize.setVisibility(!cleaning && (running || !rows.isEmpty()) ? View.VISIBLE : View.GONE);
        primary.setText(running ? tr("Остановить", "Stop") : tr("Начать поиск", "Search"));
        for (int i = 0; i < form.getChildCount(); i++) form.getChildAt(i).setEnabled(!running);
        form.setEnabled(!running);
        if (dateRange != null) updateRange();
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


    private CheckBox toggle(String text) {
        CheckBox box = style(new CheckBox(form.getContext()));
        box.setText(text);
        form.addView(box, new LinearLayout.LayoutParams(-1, -2));
        return box;
    }

    private LinkedHashSet<Long> selectedPeers(String input) {
        LinkedHashSet<Long> selected = new LinkedHashSet<>();
        for (String part : ChannelToolsPolicy.terms(input)) {
            try {
                long id = Long.parseLong(part);
                if (visible(id) && selected.size() < 30) selected.add(id);
            } catch (NumberFormatException ignored) {}
        }
        return selected;
    }

    private void pickPeers() {
        if (!valid() || running) return;
        LinkedHashSet<Long> selected = selectedPeers(scope.getText().toString());
        ArrayList<Peer> available = new ArrayList<>(), shown = new ArrayList<>();
        HashSet<Long> visited = new HashSet<>();
        for (TLGen_Dialog dialog : mc.getAllDialogs()) {
            if (dialog == null || dialog instanceof TLGen_Dialog_dialogFolder || dialog.peer == null) continue;
            long id = DialogObject.getPeerDialogId(dialog.peer);
            if (!visited.add(id) || !visible(id) || media() && mc.isPeerNoForwards(id)) continue;
            Peer p = new Peer();
            p.id = id;
            if (DialogObject.isChatDialog(id)) {
                TLGen_Chat ch = mc.getChat(-id);
                if (ch == null || ChatObject.isNotInChat(ch) || ChatObject.isMonoForum(ch) || ranked() && !ch.broadcast) continue;
                p.name = ChannelToolsPolicy.safeName(ch.title);
            } else if (DialogObject.isUserDialog(id) && media()) {
                p.name = ChannelToolsPolicy.safeName(UserObject.getUserName(mc.getUser(id)));
            } else continue;
            available.add(p);
        }
        shown.addAll(available);
        LinearLayout body = new LinearLayout(root.getContext());
        body.setOrientation(LinearLayout.VERTICAL);
        EditText search = style(new EditText(body.getContext()));
        search.setHint(tr("Название или ID", "Name or ID"));
        search.setSingleLine(true);
        body.addView(search);
        ListView choices = new ListView(body.getContext());
        body.addView(choices, new LinearLayout.LayoutParams(-1, dp(250)));
        BaseAdapter picker = new BaseAdapter() {
            @Override public int getCount() { return shown.size(); }
            @Override public Peer getItem(int position) { return shown.get(position); }
            @Override public long getItemId(int position) { return getItem(position).id; }
            @Override public View getView(int pos, View old, ViewGroup container) {
                Peer p = getItem(pos);
                CheckBox choice = style(new CheckBox(container.getContext()));
                if (!visible(p.id)) return choice;
                choice.setText(p.name + " (" + p.id + ")");
                choice.setChecked(selected.contains(p.id));
                choice.setOnCheckedChangeListener((button, on) -> {
                    if (!on) selected.remove(p.id);
                    else if (!visible(p.id) || selected.size() >= 30) {
                        button.setChecked(false);
                        search.setError(tr("До 30 чатов", "Up to 30 chats"));
                    } else selected.add(p.id);
                });
                return choice;
            }
        };
        choices.setAdapter(picker);
        search.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence t, int a, int b, int c) {}
            public void onTextChanged(CharSequence t, int a, int b, int c) {}
            public void afterTextChanged(android.text.Editable t) {
                String[] filters = ChannelToolsPolicy.terms(t.toString());
                shown.clear();
                for (Peer p : available) if (ChannelToolsPolicy.inScope(filters, p.name, p.id)) shown.add(p);
                picker.notifyDataSetChanged();
            }
        });
        showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                .setTitle(tr("Загруженные чаты", "Loaded chats")).setView(body)
                .setNegativeButton(tr("Отмена", "Cancel"), null)
                .setPositiveButton(tr("Применить", "Apply"), (d,i) -> {
                    if (!valid() || running) return;
                    scope.setText(android.text.TextUtils.join(", ", selected));
                }).create());
    }

    private void pickReaction() {
        LinkedHashSet<String> available = new LinkedHashSet<>();
        available.add("");
        for (long id : selectedPeers(scope.getText().toString())) {
            if (id >= 0) continue;
            TLGen_ChatFull full = mc.getChatFull(-id);
            if (full == null || !(full.available_reactions instanceof TLGen_ChatReactions_chatReactionsSome)) continue;
            for (TLRPC.Reaction reaction : ((TLGen_ChatReactions_chatReactionsSome) full.available_reactions).reactions) {
                String key = reactionKey(reaction);
                if (!key.isEmpty()) available.add(key);
            }
        }
        ArrayList<String> labels = new ArrayList<>(available);
        labels.set(0, tr("Сумма всех реакций", "All reactions"));
        showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                .setTitle(tr("Из списка выбранных каналов", "From selected channels"))
                .setItems(labels.toArray(new String[0]), (d,i) -> {
                    if (valid() && !running && i >= 0 && i < labels.size()) query.setText(i == 0 ? "" : labels.get(i));
                }).setNegativeButton(tr("Закрыть", "Close"), null).create());
    }

    private static String reactionKey(TLRPC.Reaction reaction) {
        if (reaction instanceof TLRPC.TL_reactionEmoji)
            return ChannelToolsPolicy.emojiKey(((TLRPC.TL_reactionEmoji) reaction).emoticon);
        if (reaction instanceof TLRPC.TL_reactionPaid) return "⭐";
        if (reaction instanceof TLRPC.TL_reactionCustomEmoji) return "#" + ((TLRPC.TL_reactionCustomEmoji) reaction).document_id;
        return "";
    }

    private void pickMonths() {
        int[] months = {1, 3, tool == Tool.BOTS ? 12 : 6};
        String[] labels = new String[months.length];
        for (int i=0; i<months.length; i++) labels[i] = months[i] + tr(" мес.", " mo.");
        showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                .setTitle(tr("Период", "Period")).setItems(labels, (d,i) -> {
                    if (valid() && !running && i >= 0 && i < months.length) threshold.setText(Integer.toString(months[i] * 30));
                }).setNegativeButton(tr("Отмена", "Cancel"), null).create());
    }

    private void updateRange() {
        days.setEnabled(fromDate == 0 && !running);
        if (fromDate == 0) dateRange.setText(tr("Указать даты", "Choose dates"));
        else {
            java.text.DateFormat fmt = java.text.DateFormat.getDateInstance();
            dateRange.setText(fmt.format(new Date(fromDate * 1000L)) + " — " + fmt.format(new Date(toDate * 1000L))
                    + tr(" · Сбросить", " · Reset"));
        }
    }

    private void chooseDates() {
        if (!valid() || running) return;
        if (fromDate > 0) { fromDate = toDate = 0; updateRange(); return; }
        pickDate(0, cm.getCurrentTime());
    }

    private void pickDate(int start, int now) {
        if (!valid() || running || now <= 0) return;
        Calendar initial = Calendar.getInstance();
        initial.setTimeInMillis(now * 1000L);
        DatePickerDialog picker = new DatePickerDialog(getParentActivity(), (view, year, month, day) -> {
            if (!valid() || running) return;
            Calendar picked = Calendar.getInstance();
            picked.clear();
            picked.set(year, month, day);
            if (start == 0) {
                int first = (int) (picked.getTimeInMillis() / 1000L);
                AndroidUtilities.runOnUIThread(() -> pickDate(first, now));
            } else {
                picked.add(Calendar.DAY_OF_MONTH, 1);
                int last = (int)Math.min(now, picked.getTimeInMillis() / 1000L - 1);
                if (last < start || media() && last - (long) start >= 732L * 86400 + 7200) {
                    status.setText(tr("Проверьте даты. Для медиа до 2 лет.", "Check the range. Media searches cover up to 2 years."));
                    return;
                }
                fromDate = start;
                toDate = last;
                updateRange();
            }
        }, initial.get(Calendar.YEAR), initial.get(Calendar.MONTH), initial.get(Calendar.DAY_OF_MONTH));
        picker.setTitle(start == 0 ? tr("С даты", "From date") : tr("По дату включительно", "Through date"));
        picker.getDatePicker().setMaxDate(now * 1000L);
        picker.getDatePicker().setMinDate(start > 0 ? start * 1000L : 1356998400000L);
        showDialog(picker);
    }

    private static ChannelToolsPolicy.Frame frame(Bitmap bitmap) {
        if (bitmap == null || bitmap.getWidth() < 8 || bitmap.getHeight() < 8) return null;
        Bitmap tiny = Bitmap.createScaledBitmap(bitmap, 16, 16, true);
        int[] pixels = new int[256];
        tiny.getPixels(pixels, 0, 16, 0, 0, 16, 16);
        if (tiny != bitmap) tiny.recycle();
        return new ChannelToolsPolicy.Frame(pixels);
    }

    private static BitmapFactory.Options sampleOptions(int w, int h) {
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = 1;
        while (Math.max(w,h) / opts.inSampleSize > 384) opts.inSampleSize *= 2;
        return opts;
    }

    private static void referenceVideo(MediaMetadataRetriever reader, long duration, ArrayList<ChannelToolsPolicy.Frame> refs) {
        for (int i = 0; i < 17; i++) {
            long time = i < 12 ? i * 350L : Math.round(duration * (0.20 + (i - 12) * 0.15));
            if (time >= duration || i >= 12 && duration < 4500) continue;
            try {
                Bitmap sample;
                if (android.os.Build.VERSION.SDK_INT >= 27) {
                    sample = reader.getScaledFrameAtTime(time * 1000L, MediaMetadataRetriever.OPTION_CLOSEST, 160, 160);
                } else {
                    if (i != 0 && i != 14) continue;
                    sample = reader.getFrameAtTime(time * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                }
                ChannelToolsPolicy.Frame fp = frame(sample);
                if (sample != null) sample.recycle();
                if (fp != null && fp.useful()) refs.add(fp);
            } catch (RuntimeException unavailable) { break; }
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
            ArrayList<ChannelToolsPolicy.Frame> refs = new ArrayList<>();
            try {
                if (tool == Tool.PHOTO) {
                    BitmapFactory.Options opts = new BitmapFactory.Options();
                    opts.inJustDecodeBounds = true;
                    try (InputStream stream = c.getContentResolver().openInputStream(uri)) {
                        BitmapFactory.decodeStream(stream, null, opts);
                    }
                    w = opts.outWidth; h = opts.outHeight;
                    if (w > 0 && h > 0) {
                        try (InputStream stream = c.getContentResolver().openInputStream(uri)) {
                            Bitmap sample = BitmapFactory.decodeStream(stream, null, sampleOptions(w, h));
                            ChannelToolsPolicy.Frame fp = frame(sample);
                            if (sample != null) sample.recycle();
                            if (fp != null && fp.useful()) refs.add(fp);
                        }
                    }
                } else {
                    MediaMetadataRetriever reader = new MediaMetadataRetriever();
                    try {
                        reader.setDataSource(c, uri);
                        w = Integer.parseInt(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
                        h = Integer.parseInt(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
                        ms = Long.parseLong(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
                        String rotation = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
                        if ("90".equals(rotation) || "270".equals(rotation)) { int tmp = w; w = h; h = tmp; }
                        referenceVideo(reader, ms, refs);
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
                references = refs;
                source.setText(x > 0 && y > 0 && (tool != Tool.VIDEO || duration > 0)
                        ? x + " × " + y + (duration > 0 ? " · " + duration + " ms" : "") + (refs.isEmpty() ? tr(" · только метаданные", " · metadata only")
                            : tr(" · кадров ", " · frames ") + refs.size()) + tr(" · Изменить", " · Change")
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
            int history = days == null || fromDate > 0 ? 0 : Integer.parseInt(days.getText().toString());
            if (history < 0 || media() && fromDate == 0 && (history == 0 || history > 731)) throw new NumberFormatException();
            since = fromDate > 0 ? fromDate : history == 0 ? 0 : (int) Math.max(0L, cm.getCurrentTime() - history * 86400L);
            until = toDate > 0 ? toDate : cm.getCurrentTime();
            number = threshold == null ? 0 : Integer.parseInt(threshold.getText().toString());
            if (number < 0 || tool == Tool.EMPTY && number > 3 || (tool == Tool.STALE || tool == Tool.BOTS || ranked()) && number == 0) throw new NumberFormatException();
        } catch (NumberFormatException e) { status.setText(tr("Проверьте число", "Check the number")); return; }
        emoji = query == null ? "" : query.getText().toString().trim();
        terms = ChannelToolsPolicy.terms(emoji);
        if (tool == Tool.REACTIONS) emoji = ChannelToolsPolicy.emojiKey(emoji);
        if (tool == Tool.ADMIN && !creators.isChecked() && !admins.isChecked()) {
            status.setText(tr("Выберите хотя бы одну роль", "Choose at least one role")); return;
        }
        if (tool == Tool.TERMS && terms.length == 0) { status.setText(tr("Введите слова", "Enter keywords")); return; }
        scopeTerms = ChannelToolsPolicy.terms(scope == null ? "" : scope.getText().toString());
        if (media() && (scopeTerms.length == 0 || scopeTerms.length > 30)) {
            status.setText(tr("Выберите от 1 до 30 чатов", "Select 1 to 30 chats")); return;
        }
        flag = option != null && option.isChecked();
        if (root.findFocus() != null) AndroidUtilities.hideKeyboard(root.findFocus());
        peers.clear(); checked.clear(); rows.clear(); seen.clear(); hitIds.clear(); keywordDialogs.clear();
        keywordPage = rate = 0;
        index = pages = skipped = folder = offset = offsetDate = 0;
        offsetPeer = 0;
        generation++;
        incomplete = false;
        running = true;
        refresh();
        dialogs();
    }

    private interface Reply { void accept(TLObject response); }
    private void request(TLMethod<?> request, Reply reply) {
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
        if (seen.size() >= 50000) { incomplete = true; folder = 1; nextFolder(); return; }
        status.setText(tr("Чаты и архив… ", "Chats and archive… ") + seen.size());
        TLMethod_messages_getDialogs req = new TLMethod_messages_getDialogs();
        req.flags = 2;
        req.folder_id = folder;
        req.exclude_pinned = offsetPeer != 0;
        req.limit = 100;
        req.offset_date = offsetDate;
        req.offset_id = offset;
        req.offset_peer = offsetPeer == 0 ? new TLGen_InputPeer_inputPeerEmpty() : mc.getInputPeer(offsetPeer);
        request(req, result -> {
            if (!(result instanceof TLGen_messages_Dialogs)) { incomplete = true; nextFolder(); return; }
            TLGen_messages_Dialogs data = (TLGen_messages_Dialogs) result;
            mc.putUsers(data.users, false);
            mc.putChats(data.chats, false);
            HashMap<Long, TLRPC.Message> tops = new HashMap<>();
            for (TLRPC.Message m : data.messages) tops.put(MessageObject.getDialogId(m), m);
            TLRPC.Message cursor = null;
            for (TLGen_Dialog d : data.dialogs) {
                if (d.peer == null || d instanceof TLGen_Dialog_dialogFolder) continue;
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
                    TLGen_User u = mc.getUser(id);
                    if (u == null || UserObject.isUserSelf(u)) continue;
                    p.bot = u.bot;
                    p.deleted = UserObject.isDeleted(u);
                    if (tool == Tool.BOTS && !p.bot && !p.deleted || tool == Tool.EMPTY && (p.bot || p.deleted)) continue;
                    p.name = UserObject.getUserName(u);
                } else if (DialogObject.isChatDialog(id)) {
                    if (tool == Tool.BOTS || tool == Tool.EMPTY || tool == Tool.TERMS) continue;
                    TLGen_Chat chat = mc.getChat(-id);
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
            if (result instanceof TLGen_messages_Dialogs_dialogsSlice && !data.dialogs.isEmpty()) {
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
        else if (tool == Tool.TERMS && fastSearch.isChecked()) {
            for (Peer p : peers) keywordDialogs.put(p.id, p);
            later(this::globalKeywords);
        } else if (media() && peers.size() > 30) {
            finish(tr("Уточните выбор до 30 чатов", "Narrow your selection to 30 chats"));
        } else {
            if (media() && remember.isChecked() && !peers.isEmpty()) {
                ArrayList<Long> ids = new ArrayList<>();
                for (Peer p : peers) if (visible(p.id)) ids.add(p.id);
                MakuSettings.prefs(root.getContext(), owner).edit()
                        .putString("mediaSearchPeers", android.text.TextUtils.join(",", ids)).apply();
            }
            advance();
        }
    }
    private void advance() {
        int budget = 32;
        while (active() && index < peers.size()) {
            if (--budget == 0) { later(this::advance); return; }
            Peer p = peers.get(index++);
            if (!visible(p.id)) continue;
            if (tool == Tool.ADMIN) {
                if (p.creator ? creators.isChecked() : admins.isChecked())
                    add(p, p.creator ? tr("Владелец", "Owner") : tr("Администратор", "Administrator"), 0, p.creator ? 1 : 0);
            } else if (tool == Tool.STALE && !flag && ChannelToolsPolicy.stale(cm.getCurrentTime(), p.date, number)) {
                stale(p, p.date, false);
            } else if (tool != Tool.STALE || p.unread > 0 && (flag || alsoUnread.isChecked())) {
                documentPass = false;
                older = ordinary = 0;
                later(() -> history(p));
                return;
            }
        }
        finish(tr("Поиск завершён", "Scan finished"));
    }
    private void stale(Peer p, int date, boolean unread) {
        if (ChannelToolsPolicy.stale(cm.getCurrentTime(), date, number)) {
            int days = (cm.getCurrentTime() - date) / 86400;
            if (unread) p.oldestUnread = date;
            add(p, days + (unread ? tr(" дн. · непрочитанный пост", " days · unread post") : tr(" дн. без постов", " days without posts")), 0, days);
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
        TLGen_InputPeer peer = mc.getInputPeer(p.id);
        if (peer == null || peer instanceof TLGen_InputPeer_inputPeerEmpty) { skipped++; advance(); return; }
        if (media()) {
            TLMethod_messages_search q = new TLMethod_messages_search();
            q.peer = peer;
            q.q = "";
            q.saved_reaction = null;
            q.min_date = Math.max(0, since - 1);
            q.max_date = (int) Math.min(Integer.MAX_VALUE, (long) until + 1);
            q.filter = documentPass ? new TLGen_MessagesFilter_inputMessagesFilterDocument() : tool == Tool.PHOTO ? new TLGen_MessagesFilter_inputMessagesFilterPhotos() : new TLGen_MessagesFilter_inputMessagesFilterVideo();
            q.offset_id = older;
            q.limit = 100;
            request(q, result -> scan(p, result));
        } else {
            TLMethod_messages_getHistory q = new TLMethod_messages_getHistory();
            q.peer = peer;
            q.offset_id = older;
            q.limit = tool == Tool.EMPTY ? 10 : tool == Tool.BOTS ? 20 : 100;
            if (ranked() && older == 0) q.offset_date = (int) Math.min(Integer.MAX_VALUE, (long) until + 1);
            if (tool == Tool.STALE) {
                q.min_id = Math.max(0, p.read);
            }
            request(q, result -> scan(p, result));
        }
    }


    private boolean mayShow(Peer p, TLRPC.Message m) {
        if (m == null || m.id <= 0 || m.date <= 0 || m.noforwards || m.ttl_period > 0
                || m.action != null || m instanceof TLRPC.TL_messageEmpty || MessageObject.getDialogId(m) != p.id
                || mc.isPeerNoForwards(p.id) || !visible(p.id)
                || m.media instanceof TLRPC.TL_messageMediaPaidMedia
                || m.media != null && (m.media.spoiler || m.media.ttl_seconds != 0)) return false;
        if (m.entities != null) for (TLRPC.MessageEntity entity : m.entities)
            if (entity instanceof TLRPC.TL_messageEntitySpoiler) return false;
        long from = m.from_id == null ? 0 : MessageObject.getPeerId(m.from_id);
        if (from != 0 && from != owner && !visible(from)) return false;
        MessageObject shown = new MessageObject(account, m, false, false);
        return !shown.isSecretMedia() && !shown.isHiddenSensitive() && !shown.isEphemeral()
                && !MakuSettings.rejectSearch(root.getContext(), account, shown)
                && !MakuSettings.shouldConcealMessage(root.getContext(), account, shown)
                && !MakuSettings.rejectRow(root.getContext(), account, shown, false);
    }

    private String preview(TLRPC.Message m) {
        String text = ChannelToolsPolicy.safeName(m.message);
        if (text.isEmpty()) text = tr("Медиа", "Media");
        if (text.codePointCount(0, text.length()) > 85) text = text.substring(0, text.offsetByCodePoints(0, 85)) + "…";
        return date(m) + (m.out ? tr(" · Вы · ", " · You · ") : " · ") + text;
    }

    private void publishKeywords(Peer p) {
        ChannelToolsPolicy.KeywordHits h = p.hits;
        if (h == null || !h.matches(terms.length, flag) || !visible(p.id)) return;
        p.preview.addAll(h.preview);
        add(p, tr("Совпало слов ", "Keywords matched ") + h.tags.cardinality() + "/" + terms.length,
                h.firstId(), h.firstDate());
    }

    private void globalKeywords() {
        if (!active()) return;
        if (index >= terms.length) {
            for (Peer p : peers) publishKeywords(p);
            finish(tr("Поиск завершён", "Scan finished"));
            return;
        }
        status.setText(tr("Слово ", "Keyword ") + (index + 1) + "/" + terms.length
                + tr(" · страница ", " · page ") + (keywordPage + 1));
        TLMethod_messages_searchGlobal q = new TLMethod_messages_searchGlobal();
        q.users_only = true;
        q.q = terms[index];
        q.filter = new TLGen_MessagesFilter_inputMessagesFilterEmpty();
        q.limit = 100;
        q.offset_rate = rate;
        q.offset_id = offset;
        q.offset_peer = offsetPeer == 0 ? new TLGen_InputPeer_inputPeerEmpty() : mc.getInputPeer(offsetPeer);
        request(q, result -> {
            boolean more = false;
            if (result instanceof TLGen_messages_Messages && !(result instanceof TLGen_messages_Messages_messagesNotModified)) {
                TLGen_messages_Messages data = (TLGen_messages_Messages) result;
                mc.putUsers(data.users, false);
                mc.putChats(data.chats, false);
                long lastPeer = 0;
                int lastId = 0;
                for (TLRPC.Message m : data.messages) {
                    if (m.id <= 0 || m.peer_id == null || m instanceof TLRPC.TL_messageEmpty) continue;
                    long id = MessageObject.getDialogId(m);
                    if (!DialogObject.isUserDialog(id)) continue;
                    lastId = m.id;
                    lastPeer = id;
                    Peer p = keywordDialogs.get(id);
                    if (p == null || incoming.isChecked() && m.out || !mayShow(p,m)) continue;
                    if (p.hits == null) p.hits = new ChannelToolsPolicy.KeywordHits();
                    p.hits.accept(index, m.id, m.date, preview(m));
                }
                if (!data.messages.isEmpty() && !(result instanceof TLGen_messages_Messages_messages)) {
                    if (++keywordPage >= 30 || lastId == 0 || lastId == offset && lastPeer == offsetPeer && data.next_rate == rate) {
                        incomplete = true;
                    } else {
                        offsetPeer = lastPeer;
                        offset = lastId;
                        rate = data.next_rate;
                        more = true;
                    }
                }
            } else incomplete = true;
            if (!more) { index++; offset = keywordPage = rate = 0; offsetPeer = 0; }
            later(this::globalKeywords);
        });
    }

    private void scan(Peer p, TLObject result) {
        if (!(result instanceof TLGen_messages_Messages) || result instanceof TLGen_messages_Messages_messagesNotModified
                || !visible(p.id)) { incomplete = true; advance(); return; }
        TLGen_messages_Messages data = (TLGen_messages_Messages) result;
        mc.putUsers(data.users, false);
        mc.putChats(data.chats, false);
        if (!visible(p.id)) { advance(); return; }
        int previous = older;
        ArrayList<Candidate> candidates = new ArrayList<>();
        boolean exhausted = false;
        for (TLRPC.Message m : data.messages) {
            if (m.id <= 0 || previous > 0 && m.id >= previous) continue;
            if (older == 0 || m.id < older) older = m.id;
            if (m instanceof TLRPC.TL_messageEmpty || MessageObject.getDialogId(m) != p.id) {
                if (tool == Tool.EMPTY || tool == Tool.BOTS) { skipped++; advance(); return; }
                continue;
            }
            if ((ranked() || media()) && m.date > until) continue;
            if (m.date < since) { exhausted = true; break; }
            if (tool == Tool.STALE) {
                if (m.id <= p.read) { advance(); return; }
                if (!m.out && ChannelToolsPolicy.stale(cm.getCurrentTime(), m.date, number)) {
                    stale(p, m.date, true);
                    advance();
                    return;
                }
                continue;
            }
            if (m.action != null) continue;
            ordinary++;
            if (tool == Tool.EMPTY && ordinary > number) { advance(); return; }
            if (tool == Tool.EMPTY || tool == Tool.BOTS) {
                if (m.out && ChannelToolsPolicy.botReply(m.message, m.media != null && !(m.media instanceof TLRPC.TL_messageMediaEmpty)))
                    p.replied = true;
                if (!m.out && p.unread > 0 && m.id > p.read && m.date > 0 && (p.oldestUnread == 0 || m.date < p.oldestUnread))
                    p.oldestUnread = m.date;
                if (p.date <= 0) p.date = m.date;
                if (p.preview.size() < 3 && mayShow(p,m)) p.preview.add(preview(m));
                continue;
            }
            if (tool == Tool.TERMS) {
                if (incoming.isChecked() && m.out || !ChannelToolsPolicy.matches(terms, m.message) || !mayShow(p,m)) continue;
                String lower = m.message.toLowerCase(Locale.ROOT);
                if (p.hits == null) p.hits = new ChannelToolsPolicy.KeywordHits();
                String line = preview(m);
                for (int i = 0; i < terms.length; i++) if (lower.contains(terms[i])) p.hits.accept(i, m.id, m.date, line);
                if (p.hits.preview.size() == 3 && p.hits.matches(terms.length, flag)) { exhausted = true; break; }
            } else if (ranked() && m.post) {
                int score = 0;
                if (tool == Tool.REACTIONS) {
                    if (m.reactions != null) for (TLRPC.ReactionCount rc : m.reactions.results) {
                        if (emoji.isEmpty() || emoji.equals(reactionKey(rc.reaction)))
                            score = (int) Math.min(Integer.MAX_VALUE, (long) score + rc.count);
                    }
                } else score = !flag ? m.forwards : m.replies == null ? 0 : m.replies.replies;
                if (score >= number && mayShow(p,m)) add(p, score + " · " + date(m), m.id, score);
            } else if (media() && m.media != null) {
                Candidate candidate = candidate(m);
                if (candidate != null && !hitIds.contains(p.id + "/" + m.id) && mayShow(p,m)) candidates.add(candidate);
            }
        }
        boolean more = !exhausted && tool != Tool.BOTS && !data.messages.isEmpty()
                && !(result instanceof TLGen_messages_Messages_messages);
        if (more && older == previous) { incomplete = true; skipped++; advance(); return; }
        if (candidates.isEmpty()) pageFinished(p, more);
        else compareThumbnails(p, candidates, more);
    }

    private void pageFinished(Peer p, boolean more) {
        if (!active()) return;
        adapter.notifyDataSetChanged();
        if (rows.size() >= MAX_RESULTS) {
            incomplete = true;
            finish(tr("Лимит результатов", "Result limit"));
        } else if (more) {
            later(() -> history(p));
        } else if (media() && !documentPass) {
            // Uploaded-as-file photos and videos live in a different Telegram filter.
            documentPass = true;
            older = 0;
            later(() -> history(p));
        } else {
            if (tool == Tool.EMPTY && ordinary <= number) add(p, tr("Сообщений ", "Messages ") + ordinary, 0, -ordinary);
            if (tool == Tool.TERMS) publishKeywords(p);
            if (tool == Tool.BOTS && ChannelToolsPolicy.staleBot(cm.getCurrentTime(), p.date, p.oldestUnread,
                    number, p.deleted, p.unread > 0, p.replied)) {
                String reason = p.deleted ? tr("Удалённый аккаунт", "Deleted account")
                        : p.unread > 0 ? tr("Бот, непрочитанных ", "Bot, unread ") + p.unread
                        : tr("Бот без ваших ответов", "Bot with no replies from you");
                add(p, reason, 0, -p.date);
            }
            advance();
        }
    }

    private static final class Candidate {
        final TLRPC.Message message;
        final ArrayList<TLRPC.PhotoSize> thumbs;
        final int width, height;
        final boolean exact, sameSize;
        int score = -1;
        Candidate(TLRPC.Message message, ArrayList<TLRPC.PhotoSize> thumbs, int w, int h, boolean exact, boolean sameSize) {
            this.message = message;
            this.thumbs = thumbs;
            this.width = w;
            this.height = h;
            this.exact = exact;
            this.sameSize = sameSize;
        }
    }

    private Candidate candidate(TLRPC.Message m) {
        int w = 0, h = 0;
        long duration = 0;
        boolean sameSize = false;
        ArrayList<TLRPC.PhotoSize> thumbs;
        if (tool == Tool.PHOTO && m.media instanceof TLRPC.TL_messageMediaPhoto && m.media.photo != null) {
            thumbs = m.media.photo.sizes;
            for (TLRPC.PhotoSize size : thumbs) {
                if (size.w > w && size.h > 0) { w = size.w; h = size.h; }
            }
        } else if (m.media instanceof TLRPC.TL_messageMediaDocument && m.media.document != null) {
            TLRPC.Document doc = m.media.document;
            if (MessageObject.isStickerDocument(doc)) return null;
            boolean video = false;
            for (TLRPC.DocumentAttribute a : doc.attributes) {
                if (a instanceof TLRPC.TL_documentAttributeVideo) {
                    w = a.w; h = a.h; duration = Math.round(a.duration * 1000); video = true;
                } else if (!video && a instanceof TLRPC.TL_documentAttributeImageSize) { w = a.w; h = a.h; }
            }
            String mime = doc.mime_type == null ? "" : doc.mime_type.toLowerCase(Locale.ROOT);
            if (tool == Tool.PHOTO ? video || !mime.startsWith("image/") : !video && !mime.startsWith("video/")) return null;
            thumbs = doc.thumbs;
            sameSize = sampleBytes > 10240 && sampleBytes == doc.size;
        } else return null;
        boolean exact = ChannelToolsPolicy.exactDimensions(width, height, w, h);
        if (!sameSize && !ChannelToolsPolicy.similar(width, height, millis, w, h, duration, flag)) {
            if (!flag || references.isEmpty() || thumbs == null || thumbs.isEmpty()) return null;
            if (w > 0 && h > 0 && !ChannelToolsPolicy.similar(width, height, 0, w, h, 0, true)) return null;
            if (millis > 0 && duration > 0) return null;
        }
        return new Candidate(m, thumbs, w, h, exact, sameSize);
    }

    private ChannelToolsPolicy.Frame thumbnail(Candidate item) {
        if (item.thumbs == null) return null;
        for (int pass = 0; pass < 2; pass++) for (TLRPC.PhotoSize size : item.thumbs) {
            try {
                Bitmap thumb;
                if (pass == 0) {
                    if (size.w < 8 || size.h < 8 || Math.max(size.w, size.h) > 400) continue;
                    if (size instanceof TLRPC.TL_photoCachedSize && size.bytes != null) {
                        thumb = BitmapFactory.decodeByteArray(size.bytes, 0, size.bytes.length);
                    } else {
                        java.io.File file = FileLoader.getInstance(account).getPathToAttach(size, true);
                        if (!file.isFile() || file.length() > 1024 * 1024) continue;
                        BitmapFactory.Options bounds = new BitmapFactory.Options();
                        bounds.inJustDecodeBounds = true;
                        BitmapFactory.decodeFile(file.getPath(), bounds);
                        if (bounds.outHeight < 8 || bounds.outWidth < 8) continue;
                        thumb = BitmapFactory.decodeFile(file.getPath(), sampleOptions(bounds.outWidth, bounds.outHeight));
                    }
                } else {
                    if (!(size instanceof TLRPC.TL_photoStrippedSize) || size.bytes == null || size.bytes.length < 4) continue;
                    thumb = ImageLoader.getStrippedPhotoBitmap(size.bytes, "");
                }
                ChannelToolsPolicy.Frame fingerprint = frame(thumb);
                if (thumb != null && thumb.getWidth() >= 8) thumb.recycle();
                if (fingerprint != null && fingerprint.useful()) return fingerprint;
            } catch (RuntimeException ignored) { /* Another thumbnail or exact metadata can still be used. */ }
        }
        return null;
    }

    private void compareThumbnails(Peer p, ArrayList<Candidate> candidates, boolean more) {
        int token = ++visualGeneration;
        ArrayList<ChannelToolsPolicy.Frame> refs = references;
        new Thread(() -> {
            for (Candidate item : candidates) {
                if (visualGeneration != token) return;
                if (item.sameSize || refs.isEmpty()) continue;
                ChannelToolsPolicy.Frame fp = thumbnail(item);
                if (fp != null) {
                    item.score = 0;
                    for (ChannelToolsPolicy.Frame ref : refs) item.score = Math.max(item.score, ref.similarity(fp));
                }
            }
            AndroidUtilities.runOnUIThread(() -> {
                if (visualGeneration != token || !active()) return;
                if (visible(p.id)) for (Candidate item : candidates) {
                    if (!item.sameSize && (item.score < 0 ? !item.exact : item.score < (item.exact ? 74 : 76))) continue;
                    if (!mayShow(p, item.message)) continue;
                    String evidence = item.sameSize ? tr("Совпадает объём", "Same file size")
                            : item.score < 0 ? tr("Только метаданные", "Metadata only")
                            : tr("Сходство ", "Similarity ") + item.score + "%";
                    String dimensions = item.width > 0 && item.height > 0 ? " · " + item.width + " × " + item.height : "";
                    add(p, evidence + dimensions + " · " + date(item.message), item.message.id, item.sameSize ? 101 : item.score);
                }
                pageFinished(p, more);
            });
        }, "MakuThumbnails").start();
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
        TLGen_InputDialogPeer_inputDialogPeer lookup = new TLGen_InputDialogPeer_inputDialogPeer();
        lookup.peer = mc.getInputPeer(p.id);
        if (lookup.peer == null || DialogObject.getPeerDialogId(lookup.peer) != p.id) {
            skipped++; later(this::verifyNext); return;
        }
        TLMethod_messages_getPeerDialogs req = new TLMethod_messages_getPeerDialogs();
        req.peers.add(lookup);
        request(req, result -> {
            if (!(result instanceof TLGen_messages_PeerDialogs)) {
                finish(tr("Невозможно проверить чат", "Cannot verify chat")); return;
            }
            TLGen_messages_PeerDialogs response = (TLGen_messages_PeerDialogs) result;
            mc.putChats(response.chats, false);
            mc.putUsers(response.users, false);
            TLGen_Dialog fresh = response.dialogs.size() == 1 ? response.dialogs.get(0) : null;
            TLGen_Dialog local = mc.getDialog(p.id);
            if (fresh == null || fresh.peer == null || !visible(p.id) || mc.isFrozen()
                    || !ChannelToolsPolicy.unchanged(owner, UserConfig.getInstance(account).getClientUserId(),
                    p.id, DialogObject.getPeerDialogId(fresh.peer), p.top, fresh.top_message,
                    local == null ? 0 : local.top_message, fresh.draft instanceof TLGen_DraftMessage_draftMessage
                            || local != null && local.draft instanceof TLGen_DraftMessage_draftMessage)) {
                skipped++; later(this::verifyNext); return;
            }
            if (tool == Tool.STALE) {
                TLGen_Chat chat = mc.getChat(-p.id);
                if (p.id >= 0 || chat == null || !p.name.equals(ChannelToolsPolicy.safeName(chat.title)) || !ChatObject.isChannel(chat) || !chat.broadcast
                        || ChatObject.isNotInChat(chat) || chat.creator || ChatObject.hasAdminRights(chat)
                        || p.oldestUnread > 0 && (fresh.read_inbox_max_id != p.read || fresh.unread_count <= 0)) {
                    skipped++; later(this::verifyNext); return;
                }
                TLMethod_channels_leaveChannel leave = new TLMethod_channels_leaveChannel();
                leave.channel = mc.getInputChannel(-p.id);
                if (!(leave.channel instanceof TLGen_InputChannel_inputChannel) || leave.channel.channel_id != -p.id) {
                    skipped++; later(this::verifyNext); return;
                }
                int token = generation;
                sent++;
                // Never cancel an already dispatched write. Process its acknowledgement even if the UI closed.
                cm.sendRequest(leave, (value, error) -> {
                    if (owner != UserConfig.getInstance(account).getClientUserId()) return;
                    boolean success = error == null && value instanceof TLGen_Updates;
                    if (success) mc.processUpdates((TLGen_Updates) value, false);
                    AndroidUtilities.runOnUIThread(() -> {
                        if (token != generation || !active()) return;
                        if (!success) { finish(tr("Не удалось выйти из канала", "Could not leave channel")); return; }
                        remove(p);
                        later(this::verifyNext);
                    });
                });
            } else {
                TLGen_User u = mc.getUser(p.id);
                if (!DialogObject.isUserDialog(p.id) || u == null || UserObject.isUserSelf(u)
                        || p.deleted != UserObject.isDeleted(u) || p.bot != u.bot
                        || tool == Tool.BOTS && (fresh.read_inbox_max_id != p.read || fresh.unread_count != p.unread)
                        || !p.name.equals(ChannelToolsPolicy.safeName(UserObject.getUserName(u)))
                        || !(lookup.peer instanceof TLGen_InputPeer_inputPeerUser)) {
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
        visualGeneration++;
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
        if (cover == null || cleaning || closing || !valid()) {
            if (running) finish(tr("Остановлено", "Stopped"));
            for (Peer p : peers) { p.preview.clear(); p.hits = null; }
            keywordDialogs.clear();
            adapter.notifyDataSetChanged();
        }
        super.onPause();
    }
    @Override public void onResume() {
        super.onResume();
        if (cover != null && getParentLayout() != null && getParentLayout().getLastFragment() == this) disconnectCover();
        if (root == null || closing) return;
        if (UserConfig.selectedAccount != account || UserConfig.getInstance(account).getClientUserId() != owner) {
            discard(); return;
        }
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
        disconnectCover();
        fileGeneration++;
        stop();
        cleaning = false;
        root = null;
        source = null;
        references = new ArrayList<>();
        width = height = 0;
        super.clearViews();
    }
    @Override public void onFragmentDestroy() {
        destroyed = true;
        getNotificationCenter().removeObserver(logout, NotificationCenter.appDidLogout);
        disconnectCover();
        fileGeneration++;
        stop();
        super.onFragmentDestroy();
    }
}
