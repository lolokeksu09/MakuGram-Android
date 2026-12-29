/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.view.DragEvent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.DialogsActivity;
import org.telegram.ui.LaunchActivity;

import static org.telegram.messenger.AndroidUtilities.dp;

/** A local projection of loaded ordinary peers. Never change Telegram folders or pin order. */
public final class MakuDialogs {
    private static final String FOLDERS = "localFolders120", SECRET = "localHidden120";
    private static final String PINS = "gridPins120";
    private static final String CHATS = "favoriteDialogs120", CHANNELS = "favoriteChannels120";
    private final BaseFragment parent;
    private final int account;
    private final long owner;
    private final Activity host;
    private final SharedPreferences prefs;
    private final MessagesController mc;

    private MakuDialogs(BaseFragment parent, int account) {
        this.parent = parent;
        this.account = account;
        this.owner = UserConfig.getInstance(account).getClientUserId();
        this.host = parent.getParentActivity();
        this.prefs = MakuSettings.prefs(host, owner);
        this.mc = MessagesController.getInstance(account);
    }

    private boolean valid() {
        return !host.isFinishing() && !host.isDestroyed() && parent.getParentActivity() == host
            && !parent.isPaused() && parent.getCurrentAccount() == account && UserConfig.selectedAccount == account
            && UserConfig.getInstance(account).getClientUserId() == owner;
    }

    private static boolean ready(BaseFragment parent, int account) {
        return UserConfig.isValidAccount(account) && UserConfig.selectedAccount == account
            && parent.getCurrentAccount() == account && parent.getParentActivity() != null
            && !parent.isPaused() && UserConfig.getInstance(account).getClientUserId() > 0;
    }

    public static String tr(String ru, String en) {
        return "ru".equals(LocaleController.getInstance().getCurrentLocale().getLanguage()) ? ru : en;
    }

    private static SharedPreferences settings(int account) {
        if (!UserConfig.isValidAccount(account)) return null;
        long userId = UserConfig.getInstance(account).getClientUserId();
        return userId <= 0 ? null : MakuSettings.prefs(ApplicationLoader.applicationContext, userId);
    }

    public static boolean option(int account, String key) {
        SharedPreferences p = settings(account);
        return p != null && p.getBoolean(key, !"archiveShortcut".equals(key) && !"quickSwitch".equals(key)
                && !"newChannel".equals(key) && !"ghostShortcut".equals(key) && !"streamerShortcut".equals(key));
    }

    public static Set<String> secretIds(int account) {
        SharedPreferences p = settings(account);
        return p == null ? Collections.emptySet() : p.getStringSet(SECRET, Collections.emptySet());
    }

    public static boolean isSecret(int account, long did) {
        return did != 0 && secretIds(account).contains(Long.toString(did));
    }

    public static void switched(int previous, int next) {
        SharedPreferences p = settings(next);
        if (p != null && UserConfig.isValidAccount(previous) && previous != next) {
            p.edit().putLong("previousAccountOwner", UserConfig.getInstance(previous).getClientUserId()).apply();
        }
    }

    private int previous() {
        long preferred = prefs.getLong("previousAccountOwner", 0);
        long[] owners = new long[UserConfig.MAX_ACCOUNT_COUNT];
        for (int i = 0; i < owners.length; i++) {
            if (UserConfig.isValidAccount(i)) owners[i] = UserConfig.getInstance(i).getClientUserId();
        }
        return MakuDialogPolicy.previousAccount(account, preferred, owners);
    }

    public static void quick(BaseFragment parent, int account) {
        if (!ready(parent, account)) return;
        MakuDialogs self = new MakuDialogs(parent, account);
        int next = self.previous();
        if (!self.valid() || next < 0 || !(self.host instanceof LaunchActivity)) {
            self.say(tr("Нет второго аккаунта", "No second account"));
            return;
        }
        ((LaunchActivity) self.host).switchToAccount(next, true);
    }

    public static void archive(BaseFragment parent, int account) {
        if (!ready(parent, account)) return;
        Bundle args = new Bundle();
        args.putInt("folderId", 1);
        parent.presentFragment(new DialogsActivity(args));
    }

    public static void grid(BaseFragment parent, int account) {
        if (ready(parent, account)) new MakuDialogs(parent, account).tiles(null);
    }
    public static void favorites(BaseFragment parent, int account) {
        if (ready(parent, account)) new MakuDialogs(parent, account).favoriteMenu();
    }
    public static void menu(BaseFragment parent, int account) {
        if (ready(parent, account)) new MakuDialogs(parent, account).customize();
    }
    public static void folders(BaseFragment parent, int account) {
        if (ready(parent, account)) new MakuDialogs(parent, account).folderList();
    }
    public static void panel(BaseFragment parent, int account) {
        if (ready(parent, account)) new MakuDialogs(parent, account).side();
    }

    private void say(String text) {
        Toast.makeText(host, text, Toast.LENGTH_SHORT).show();
    }

    private void refresh() {
        NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.dialogsNeedReload, true);
    }

    private AlertDialog.Builder box(String title) {
        return new AlertDialog.Builder(host).setTitle(title).setNegativeButton(android.R.string.cancel, null);
    }

    private AlertDialog show(AlertDialog.Builder b) {
        AlertDialog d = b.create();
        if (d.getWindow() != null) d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        if (valid()) parent.showDialog(d);
        return d;
    }

    private LinearLayout stack() {
        LinearLayout l = new LinearLayout(host);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(16), dp(6), dp(16), dp(6));
        return l;
    }

    private ScrollView scroll(View v) {
        ScrollView s = new ScrollView(host);
        s.addView(v);
        return s;
    }

    private void command(LinearLayout l, String label, Runnable action) {
        Button b = new Button(host, null, android.R.attr.borderlessButtonStyle);
        b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        b.setMinHeight(dp(48));
        b.setAllCaps(false);
        b.setText(label);
        b.setOnClickListener(v -> {
            if (!valid()) return;
            parent.dismissCurrentDialog();
            action.run();
        });
        l.addView(b);
    }

    private void check(LinearLayout l, String key, String title) {
        CheckBox item = new CheckBox(host);
        item.setMinHeight(dp(48));
        item.setText(title);
        item.setChecked(option(account, key));
        item.setOnCheckedChangeListener((box, on) -> {
            if (!valid()) return;
            prefs.edit().putBoolean(key, on).apply();
            refresh();
        });
        l.addView(item);
    }

    private void customize() {
        LinearLayout list = stack();
        check(list, "archiveShortcut", tr("Архив над чатами", "Archive above chats"));
        check(list, "quickSwitch", tr("Смена аккаунта", "Switch account"));
        check(list, "panelSettings", tr("Настройки MakuGram", "MakuGram settings"));
        check(list, "panelProxy", tr("Прокси", "Proxy"));
        check(list, "panelRecent", tr("Недавно прочитанные", "Recently read"));
        check(list, "panelChats", tr("Любимые чаты", "Favorite chats"));
        check(list, "panelChannels", tr("Любимые каналы", "Favorite channels"));
        check(list, "streamerShortcut", tr("Переключатель стримера", "Streamer shortcut"));
        check(list, "ghostShortcut", tr("Переключатель невидимки", "Ghost shortcut"));
        check(list, "nativeNight", tr("Ночной режим", "Night mode"));
        check(list, "nativeContacts", tr("Контакты", "Contacts"));
        check(list, "nativeCalls", tr("Звонки", "Calls"));
        check(list, "nativeNewGroup", tr("Создать группу", "Create group"));
        check(list, "newChannel", tr("Создать канал", "Create channel"));
        check(list, "nativeSaved", tr("Избранное", "Saved Messages"));
        check(list, "nativeWallet", tr("Кошелёк", "Wallet"));
        show(box(tr("Меню чатов и панель MakuGram", "Chat menu and MakuGram panel"))
            .setView(scroll(list)).setNegativeButton(android.R.string.ok, null));
    }

    private void shortcut(LinearLayout list, String key, String title) {
        boolean on = prefs.getBoolean(key, false);
        command(list, title + (on ? tr(" · вкл.", " · on") : tr(" · выкл.", " · off")), () -> {
            if (prefs.getBoolean(key, false) != on) return;
            prefs.edit().putBoolean(key, !on).apply();
            refresh();
            say(title + (!on ? tr(" включён", " enabled") : tr(" выключен", " disabled")));
        });
    }

    private void side() {
        LinearLayout list = stack();
        if (option(account, "panelSettings")) command(list, tr("Настройки MakuGram", "MakuGram settings"),
                () -> parent.presentFragment(new MakuSettingsActivity(account, owner, this::refresh)));
        if (option(account, "panelProxy")) command(list, tr("Прокси", "Proxy"),
                () -> parent.presentFragment(new org.telegram.ui.ProxyListActivity()));
        if (option(account, "quickSwitch")) command(list, tr("Сменить аккаунт", "Switch account"), () -> quick(parent, account));
        if (option(account, "ghostShortcut")) shortcut(list, "ghostMode", tr("Режим невидимки", "Ghost mode"));
        if (option(account, "streamerShortcut")) shortcut(list, "streamerMode", tr("Режим стримера", "Streamer mode"));
        if (option(account, "newChannel")) command(list, tr("Создать канал", "Create channel"),
                () -> parent.presentFragment(new org.telegram.ui.ChannelCreateActivity(new Bundle())));
        if (option(account, "panelRecent")) command(list, tr("Недавно прочитанные", "Recently read"),
                () -> RecentReads.show(parent, account));
        command(list, tr("Секретные папки", "Secret folders"), this::folderList);
        command(list, tr("Любимые чаты и каналы", "Favorites"), this::favoriteMenu);
        if (!streaming()) {
            for (String key : new String[]{CHATS, CHANNELS}) {
                if (!option(account, key.equals(CHATS) ? "panelChats" : "panelChannels")) continue;
                for (long did : favorites(key)) {
                    String name = display(did, null);
                    if (name.isEmpty()) continue;
                    LinearLayout row = new LinearLayout(host);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setMinimumHeight(dp(54));
                    row.addView(avatar(did, 38), dp(38), dp(38));
                    TextView text = new TextView(host);
                    text.setPaddingRelative(dp(12), 0, 0, 0);
                    text.setText(name);
                    text.setSingleLine(true);
                    text.setEllipsize(TextUtils.TruncateAt.END);
                    row.addView(text);
                    row.setOnClickListener(v -> open(did, null));
                    list.addView(row);
                }
            }
        }
        command(list, tr("Изменить меню", "Edit menu"), this::customize);
        AlertDialog d = show(box("MakuGram").setView(scroll(list)));
        if (d.getWindow() != null) d.getWindow().setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
    }

    private boolean streaming() {
        return MakuSettings.streamerMode(host, owner);
    }

    private boolean visible() {
        if (!valid()) return false;
        if (!streaming()) return true;
        say(tr("Недоступно в режиме стримера", "Unavailable in streamer mode"));
        return false;
    }

    private String display(long did, String folder) {
        if (!valid() || (!DialogObject.isUserDialog(did) && !DialogObject.isChatDialog(did))) return "";
        if (!MakuDialogPolicy.canList(did, streaming(), isSecret(account, did), folder != null,
                folder != null && members(folder).contains(Long.toString(did)))) return "";
        if (did > 0) {
            for (HiddenUsers.Mode mode : HiddenUsers.Mode.values())
                if (MakuSettings.matchesHiddenPeer(MakuSettings.activeHiddenUsers(host, owner, mode), account, owner, did)) return "";
        }
        String name = DialogObject.getName(account, did);
        return name == null ? "" : name;
    }

    private void open(long did, String folder) {
        if (!valid() || display(did, folder).isEmpty()) return;
        Bundle args = new Bundle();
        args.putLong(did > 0 ? "user_id" : "chat_id", Math.abs(did));
        parent.dismissCurrentDialog();
        if (mc.checkCanOpenChat(args, parent)) parent.presentFragment(new ChatActivity(args));
    }

    private View avatar(long did, int size) {
        BackupImageView avatar = new BackupImageView(host);
        avatar.setRoundRadius(dp(size / 2));
        TLObject peer = mc.getUserOrChat(did);
        if (peer != null) {
            AvatarDrawable fallback = new AvatarDrawable();
            fallback.setInfo(account, peer);
            avatar.setForUserOrChat(peer, fallback);
        }
        return avatar;
    }

    private ArrayList<Long> favorites(String key) {
        return MakuDialogPolicy.decode(prefs.getString(key, ""));
    }

    private String category(long did) {
        return did < 0 && ChatObject.isChannelAndNotMegaGroup(mc.getChat(-did)) ? CHANNELS : CHATS;
    }

    private LinkedHashSet<Long> allPeers() {
        LinkedHashSet<Long> result = new LinkedHashSet<>();
        for (int i = 0; i <= 1; i++)
            for (TLRPC.Dialog dialog : mc.getDialogs(i)) if (dialog != null) result.add(dialog.id);
        return result;
    }

    private void favoriteMenu() {
        if (!visible()) return;
        LinearLayout list = stack();
        for (String key : new String[]{CHANNELS, CHATS}) {
            command(list, key.equals(CHATS) ? tr("Добавить чат", "Add chat") : tr("Добавить канал", "Add channel"),
                    () -> chooseFavorite(key));
            for (long id : favorites(key)) {
                String name = display(id, null);
                if (name.isEmpty()) continue;
                command(list, name, () -> editFavorite(id, key, true, true));
            }
        }
        show(box(tr("Любимые чаты и каналы", "Favorite chats and channels")).setView(scroll(list)));
    }

    private void chooseFavorite(String key) {
        if (!visible()) return;
        ArrayList<String> labels = new ArrayList<>();
        ArrayList<Long> ids = new ArrayList<>();
        ArrayList<Long> already = favorites(key);
        for (long id : allPeers()) {
            String name = display(id, null);
            if (!name.isEmpty() && !already.contains(id) && key.equals(category(id))) {
                labels.add(name);
                ids.add(id);
            }
        }
        if (ids.isEmpty()) { say(tr("Нет подходящих загруженных чатов", "No matching loaded chats")); return; }
        show(box(tr("Выберите диалог", "Choose a chat"))
            .setItems(labels.toArray(new String[0]), (d,i) -> editFavorite(ids.get(i), key, false, true)));
    }

    private void editFavorite(long id, String key, boolean exists, boolean fromList) {
        String name = display(id, null);
        if (name.isEmpty()) return;
        ArrayList<Long> before = favorites(key);
        if (before.contains(id) != exists) return;
        if (key.equals(PINS) && !exists && before.size() >= 40) {
            say(tr("Лимит сетки — 40", "Grid limit of 40")); return;
        }
        if (!key.equals(PINS) && !exists && before.size() >= 10) { say(tr("Лимит списка — 10", "Limit of 10 per list")); return; }
        String[] actions = exists ? new String[]{tr("Выше", "Up"), tr("Ниже", "Down"), tr("Убрать", "Remove")}
                : new String[]{key.equals(PINS) ? tr("Закрепить в сетке", "Pin to grid") : tr("Добавить в любимые", "Add to favorites")};
        show(box(name).setItems(actions, (d,i) -> {
            if (!valid() || display(id, null).isEmpty() || !before.equals(favorites(key))) return;
            int at = before.indexOf(id);
            if (!exists) before.add(id);
            else if (i == 2) before.remove(at);
            else Collections.swap(before, at, Math.max(0, Math.min(before.size()-1, at+(i==0 ? -1 : 1))));
            prefs.edit().putString(key, MakuDialogPolicy.encode(before)).apply();
            if (fromList) favoriteMenu(); else tiles(null);
        }));
    }

    private void tiles(String folder) {
        if (!visible()) return;
        LinearLayout layout = stack();
        EditText search = new EditText(host);
        search.setSingleLine(true);
        search.setHint(tr("Поиск по названию", "Search by name"));
        search.setFocusableInTouchMode(true);
        layout.setFocusableInTouchMode(true);
        layout.addView(search);
        GridView grid = new GridView(host);
        int width = Math.min(540, Math.round(host.getResources().getDisplayMetrics().widthPixels /
                host.getResources().getDisplayMetrics().density) - 72);
        int columns = MakuDialogPolicy.columns(prefs.getInt("gridColumns", 4), width);
        grid.setNumColumns(columns);
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setVerticalSpacing(dp(7));
        grid.setGravity(Gravity.CENTER_HORIZONTAL);
        final long[] dragging = {0};
        final ArrayList<Long> peers = new ArrayList<>();
        final LinkedHashSet<Long> pinned = new LinkedHashSet<>();
        final java.util.LinkedHashMap<Long,String> names = new java.util.LinkedHashMap<>();
        LinkedHashSet<Long> ordered = new LinkedHashSet<>();
        if (folder == null) {
            pinned.addAll(favorites(PINS));
            ordered.addAll(pinned);
            for (TLRPC.Dialog dialog : mc.getDialogs(0)) if (dialog != null) ordered.add(dialog.id);
        } else {
            for (String token : members(folder)) {
                try { ordered.add(Long.parseLong(token)); } catch (NumberFormatException ignored) {}
            }
        }
        for (long did : ordered) {
            String name = display(did, folder);
            if (!name.isEmpty()) names.put(did, name);
        }
        BaseAdapter adapter = new BaseAdapter() {
            @Override public int getCount() { return peers.size(); }
            @Override public Long getItem(int position) { return peers.get(position); }
            @Override public long getItemId(int position) { return getItem(position); }
            @Override public View getView(int position, View convert, ViewGroup container) {
                long did = getItem(position);
                LinearLayout item = new LinearLayout(host);
                item.setGravity(Gravity.CENTER_HORIZONTAL);
                item.setOrientation(LinearLayout.VERTICAL);
                item.setPadding(0, dp(4), 0, dp(2));
                String title = display(did, folder);
                if (title.isEmpty()) return item;
                FrameLayout image = new FrameLayout(host);
                image.addView(avatar(did, 48), new FrameLayout.LayoutParams(dp(48),dp(48),Gravity.CENTER));
                TLRPC.Dialog data = mc.getDialog(did);
                int count = data == null ? 0 : data.unread_count;
                if (count > 0) {
                    TextView badge = new TextView(host);
                    badge.setText(count > 99 ? "99+" : Integer.toString(count));
                    badge.setTextSize(11);
                    badge.setTextColor(Color.WHITE);
                    badge.setMinWidth(dp(18));
                    badge.setGravity(Gravity.CENTER);
                    GradientDrawable bg = new GradientDrawable();
                    bg.setColor(Color.rgb(20,99,178));
                    bg.setCornerRadius(dp(10));
                    badge.setBackground(bg);
                    badge.setPadding(dp(3), 0, dp(3), 0);
                    image.addView(badge, new FrameLayout.LayoutParams(-2,dp(18),Gravity.BOTTOM|Gravity.END));
                }
                item.addView(image, dp(54), dp(50));
                TextView label = new TextView(host);
                label.setSingleLine(true);
                label.setEllipsize(TextUtils.TruncateAt.END);
                label.setGravity(Gravity.CENTER);
                label.setTextSize(12);
                String heading = (pinned.contains(did) ? "★ " : "") + title;
                CharSequence typing = prefs.getBoolean("gridTyping", true) ? mc.getPrintingString(did,0,true) : null;
                // Never include a group member's identity from typing metadata.
                label.setText(TextUtils.isEmpty(typing) ? heading : tr("Печатает…", "Typing…"));
                item.setContentDescription(heading + (count > 0 ? tr(", непрочитанных ", ", unread ") + count : ""));
                item.addView(label, -1, -2);
                if (pinned.contains(did) && prefs.getBoolean("gridDivider", true)) {
                    View line = new View(host);
                    line.setBackgroundColor(Color.rgb(85,148,212));
                    item.addView(line, dp(36), dp(2));
                }
                return item;
            }
        };
        grid.setAdapter(adapter);
        TextView hint = new TextView(host);
        hint.setPadding(0,dp(8),0,dp(12));
        hint.setTextSize(13);
        Runnable filter = () -> {
            String query = search.getText().toString().trim().toLowerCase(Locale.ROOT);
            peers.clear();
            for (long id : names.keySet()) if (names.get(id).toLowerCase(Locale.ROOT).contains(query)) peers.add(id);
            hint.setText(peers.isEmpty() ? tr("Нет загруженных диалогов", "No loaded chats")
                    : folder == null ? tr("Удерживайте для закрепления. Перетащите ★ для перестановки", "Hold to pin. Drag a ★ to reorder")
                    : tr("Показываются загруженные диалоги", "Loaded chats only"));
            adapter.notifyDataSetChanged();
        };
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence value, int a, int b, int c) {}
            public void onTextChanged(CharSequence value, int a, int b, int c) {}
            public void afterTextChanged(Editable value) { filter.run(); }
        });
        filter.run();
        grid.setOnItemClickListener((p,v,i,id) -> open(id, folder));
        if (folder == null) {
            grid.setOnDragListener((v, event) -> {
                if (event.getLocalState() != dragging || !valid()) return false;
                if (event.getAction() == DragEvent.ACTION_DRAG_ENDED) dragging[0] = 0;
                if (event.getAction() != DragEvent.ACTION_DROP) return true;
                int at = grid.pointToPosition((int)event.getX(), (int)event.getY());
                long source = dragging[0];
                if (at < 0 || at >= peers.size() || display(source, null).isEmpty()) return false;
                long dest = peers.get(at);
                if (source == dest || !pinned.contains(dest)) {
                    grid.post(() -> editFavorite(source,PINS,true,false));
                    return true;
                }
                ArrayList<Long> before = favorites(PINS);
                if (display(dest, null).isEmpty() || !before.equals(new ArrayList<>(pinned))
                        || !MakuDialogPolicy.move(before, source, dest)) return false;
                prefs.edit().putString(PINS, MakuDialogPolicy.encode(before)).apply();
                grid.post(() -> tiles(null));
                return true;
            });
            grid.setOnItemLongClickListener((p,v,i,id) -> {
                if (!valid()) return false;
                if (pinned.contains(id) && android.os.Build.VERSION.SDK_INT >= 24) {
                    dragging[0] = id;
                    if (v.startDragAndDrop(ClipData.newPlainText("MakuGram", ""), new View.DragShadowBuilder(v),
                            dragging,0)) return true;
                    dragging[0] = 0;
                }
                editFavorite(id, PINS, pinned.contains(id), false);
                return true;
            });
        }
        layout.addView(hint);
        layout.addView(grid, -1, Math.min(dp(440), host.getResources().getDisplayMetrics().heightPixels / 2));
        AlertDialog.Builder b = box(folder == null ? tr("Плитки чатов", "Chat grid") : folder).setView(layout);
        if (folder == null) {
            b.setNeutralButton(tr("Вид", "Layout"), (d,i) -> gridSettings());
            if (!pinned.isEmpty()) b.setPositiveButton(tr("Закрепления", "Pins"), (d,i) -> {
                if (!visible()) return;
                LinearLayout list = stack();
                for (long did : pinned) {
                    String title = display(did, null);
                    if (!title.isEmpty()) command(list, title, () -> editFavorite(did, PINS, true, false));
                }
                show(box(tr("Закрепления", "Pins")).setView(scroll(list)));
            });
        }
        AlertDialog dialog = show(b);
        if (dialog.getWindow() != null) dialog.getWindow().setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        if (folder == null) {
            Runnable redraw = new Runnable() {
                public void run() {
                    if (!dialog.isShowing() || !valid()) return;
                    if (dragging[0] == 0) adapter.notifyDataSetChanged();
                    grid.postDelayed(this, 2000);
                }
            };
            grid.postDelayed(redraw, 2000);
        }
    }

    private void gridSettings() {
        if (!visible()) return;
        LinearLayout list = stack();
        NumberPicker columns = new NumberPicker(host);
        columns.setMinValue(2);
        columns.setMaxValue(6);
        columns.setValue(prefs.getInt("gridColumns", 4));
        columns.setWrapSelectorWheel(false);
        list.addView(columns);
        check(list, "gridDivider", tr("Подчеркнуть закреплённые", "Underline pinned chats"));
        check(list, "gridTyping", tr("Показывать набор текста", "Show typing"));
        show(box(tr("Число колонок", "Columns")).setView(list).setPositiveButton(android.R.string.ok, (d,i) -> {
            if (!valid()) return;
            prefs.edit().putInt("gridColumns", columns.getValue()).apply();
            tiles(null);
        }));
    }

    private Set<String> members(String folder) {
        return prefs.getStringSet("localPeers120." + folder, Collections.emptySet());
    }

    private Set<String> names() {
        return new java.util.TreeSet<>(prefs.getStringSet(FOLDERS, Collections.emptySet()));
    }

    private void folderList() {
        if (!visible()) return;
        LinearLayout list = stack();
        TextView info = new TextView(host);
        info.setText(tr("PIN скрывает чаты из обычных списков на этом устройстве. Ссылки, звонки, специальные режимы поиска и другие устройства могут показать их. Переписка не шифруется дополнительно.",
                "PIN hides chats from ordinary lists on this device. Links, calls, special search modes and other devices may still show them. No additional message encryption."));
        list.addView(info);
        for (String folder : names()) command(list, folder, () -> pin(folder, false));
        command(list, tr("Создать папку", "New folder"), () -> pin(null, true));
        if (!names().isEmpty()) command(list, tr("Забыли PIN?", "Forgot PIN?"), () -> {
            ArrayList<String> names = new ArrayList<>(names());
            show(box(tr("Сброс локальной папки", "Reset local folder")).setItems(names.toArray(new String[0]),
                    (d,i) -> confirmRemoval(names.get(i))));
        });
        show(box(tr("Секретные папки", "Secret folders")).setView(scroll(list)));
    }

    private EditText pinField(String hint) {
        EditText field = new EditText(host);
        field.setHint(hint);
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(12)});
        field.setSaveEnabled(false);
        if (android.os.Build.VERSION.SDK_INT >= 26) field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        return field;
    }

    private void pin(String existing, boolean create) {
        if (!visible()) return;
        LinearLayout list = stack();
        EditText name = new EditText(host);
        name.setSingleLine(true);
        name.setHint(tr("Название", "Name"));
        name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(48)});
        if (create) list.addView(name);
        EditText code = pinField(tr("PIN от 6 до 12 цифр", "6–12 digit PIN"));
        EditText confirm = pinField(tr("Повторите PIN", "Confirm PIN"));
        list.addView(code);
        if (create) list.addView(confirm);
        AlertDialog dialog = show(box(create ? tr("Новая папка", "New folder") : existing).setView(list)
                .setPositiveButton(android.R.string.ok, null));
        if (!dialog.isShowing()) return;
        Button ok = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        ok.setOnClickListener(v -> {
            if (!valid()) return;
            String folder = create ? name.getText().toString().trim() : existing;
            if (folder.isEmpty() || names().contains(folder) == create) {
                name.setError(tr("Укажите уникальное название", "Enter a unique name")); return;
            }
            if (code.length() < 6 || (create && !TextUtils.equals(code.getText(), confirm.getText()))) {
                code.setError(tr("Проверьте PIN", "Check PIN")); return;
            }
            String lock = "localRetry120." + folder;
            if (prefs.getLong(lock,0) > System.currentTimeMillis()) {
                code.setError(tr("Повторите через несколько секунд", "Try again in a few seconds"));
                return;
            }
            String key = "localPin120." + folder;
            String saved = prefs.getString(key, "");
            char[] chars = new char[code.length()];
            code.getText().getChars(0, chars.length, chars, 0);
            code.setText("");
            confirm.setText("");
            ok.setEnabled(false);
            new Thread(() -> {
                String result = null;
                try {
                    result = create ? MakuDialogPolicy.enroll(chars)
                        : MakuDialogPolicy.matches(chars, saved) ? saved : "";
                } catch (java.security.GeneralSecurityException unavailable) {
                    // Older Android providers may lack PBKDF2-HMAC-SHA256. Never write plaintext.
                } finally {
                    Arrays.fill(chars, (char)0);
                }
                String token = result;
                AndroidUtilities.runOnUIThread(() -> {
                    if (!dialog.isShowing() || !valid() || !prefs.getString(key, "").equals(saved)) return;
                    ok.setEnabled(true);
                    if (token == null) { say(tr("PIN недоступен на этом устройстве", "PIN unsupported on this device")); return; }
                    if (token.isEmpty()) {
                        prefs.edit().putLong(lock, System.currentTimeMillis() + 5000).apply();
                        code.setError(tr("Неверный PIN", "Wrong PIN"));
                        return;
                    }
                    Set<String> current = names();
                    if (create) current.add(folder);
                    prefs.edit().putStringSet(FOLDERS, current).putString(key, token).remove(lock).apply();
                    dialog.dismiss();
                    if (create) chooseMembers(folder); else unlocked(folder);
                });
            }, "MakuFolderPin").start();
        });
    }

    private void unlocked(String folder) {
        if (!visible() || !names().contains(folder)) return;
        LinearLayout list = stack();
        command(list, tr("Открыть", "Open"), () -> tiles(folder));
        command(list, tr("Выбрать чаты", "Select chats"), () -> chooseMembers(folder));
        command(list, tr("Убрать папку", "Remove folder"), () -> confirmRemoval(folder));
        show(box(folder).setView(list));
    }

    private void confirmRemoval(String folder) {
        if (!visible()) return;
        show(box(folder).setMessage(tr("Убрать локальную папку и вернуть её чаты в списки? Переписки сохранятся.",
                "Remove this local folder and show the chats again? No messages will be deleted."))
                .setPositiveButton(tr("Вернуть чаты", "Show chats"), (d,i) -> saveMembers(folder, null)));
    }

    private void chooseMembers(String folder) {
        if (!visible()) return;
        ArrayList<String> labels = new ArrayList<>();
        ArrayList<String> ids = new ArrayList<>();
        Set<String> chosen = new HashSet<>(members(folder));
        for (long id : allPeers()) {
            String token = Long.toString(id);
            String name = display(id, chosen.contains(token) ? folder : null);
            if (!name.isEmpty()) {
                labels.add(name);
                ids.add(token);
            }
        }
        boolean[] checked = new boolean[ids.size()];
        for (int i = 0; i < ids.size(); i++) checked[i] = chosen.contains(ids.get(i));
        show(box(folder).setMultiChoiceItems(labels.toArray(new String[0]), checked, (d,i,on) -> {
            if (on) chosen.add(ids.get(i)); else chosen.remove(ids.get(i));
        }).setPositiveButton(android.R.string.ok, (d,i) -> saveMembers(folder, chosen)));
    }

    private void saveMembers(String folder, Set<String> chosen) {
        if (!visible()) return;
        Set<String> folders = names();
        if (!folders.contains(folder)) return;
        Set<String> total = new HashSet<>();
        for (String other : folders) if (!folder.equals(other)) total.addAll(members(other));
        SharedPreferences.Editor edit = prefs.edit();
        if (chosen == null) {
            folders.remove(folder);
            edit.remove("localPin120." + folder).remove("localPeers120." + folder).remove("localRetry120." + folder);
        } else {
            chosen.removeAll(total);
            total.addAll(chosen);
            edit.putStringSet("localPeers120." + folder, chosen);
            for (String key : new String[]{CHATS, CHANNELS, PINS}) {
                ArrayList<Long> fav = favorites(key);
                fav.removeIf(id -> total.contains(Long.toString(id)));
                edit.putString(key, MakuDialogPolicy.encode(fav));
            }
        }
        Set<String> wasHidden = secretIds(account);
        edit.putStringSet(FOLDERS, folders).putStringSet(SECRET, total).apply();
        if (!wasHidden.containsAll(total)) {
            org.telegram.messenger.NotificationsController center =
                    org.telegram.messenger.NotificationsController.getInstance(account);
            center.hideNotifications();
            center.showNotifications();
        }
        refresh();
        folderList();
    }
}
