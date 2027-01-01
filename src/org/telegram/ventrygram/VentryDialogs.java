/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.ventrygram;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.view.DragEvent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.content.res.ColorStateList;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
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
import androidx.core.graphics.ColorUtils;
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
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLObject;
import org.telegram.tlgen.*;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.DialogsActivity;
import org.telegram.ui.LaunchActivity;

import static org.telegram.messenger.AndroidUtilities.dp;

/** A local projection of loaded ordinary peers. Never change Telegram folders or pin order. */
public final class VentryDialogs {
    private static final String FOLDERS = "localFolders120", SECRET = "localHidden120";
    private static final String ENABLED = "secretArchiveFoldersEnabled", REVISION = "secretRevision121";
    // Main-thread only. No UI or PIN is retained by a value. Process recreation always relocks.
    private static final java.util.WeakHashMap<BaseFragment,VentryDialogPolicy.Access> grants =
            new java.util.WeakHashMap<>();
    private static final String PINS = "gridPins120";
    private static final String CHATS = "favoriteDialogs120", CHANNELS = "favoriteChannels120";
    private final BaseFragment parent;
    private final int account;
    private final long owner;
    private final Activity host;
    private final SharedPreferences prefs;
    private final MessagesController mc;

    private Dock dock;

    private VentryDialogs(BaseFragment parent, int account) {
        this.parent = parent;
        this.account = account;
        this.owner = UserConfig.getInstance(account).getClientUserId();
        this.host = parent.getParentActivity();
        this.prefs = VentrySettings.prefs(host, owner);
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
        return userId <= 0 ? null : VentrySettings.prefs(ApplicationLoader.applicationContext, userId);
    }

    public static boolean option(int account, String key) {
        SharedPreferences p = settings(account);
        if (p == null) return false;
        try {
            if ("archiveShortcut".equals(key) && p.getBoolean("v3CleanArchive", false)) return false;
            return p.getBoolean(key, !"archiveShortcut".equals(key) && !"quickSwitch".equals(key)
                    && !"newChannel".equals(key) && !"ghostShortcut".equals(key) && !"streamerShortcut".equals(key));
        } catch (ClassCastException invalid) {
            return false;
        }
    }

    public static Set<String> secretIds(int account) {
        SharedPreferences p = settings(account);
        return p == null || !foldersEnabled(p) ? Collections.emptySet() : p.getStringSet(SECRET, Collections.emptySet());
    }

    private static boolean foldersEnabled(SharedPreferences p) {
        try {
            // Owners who already used 1.2.0 keep their existing local folders protected.
            return p.getBoolean(ENABLED, p.contains(FOLDERS) || p.contains(SECRET));
        } catch (ClassCastException invalid) {
            return true;
        }
    }

    public static void lockFolders() {
        grants.clear();
    }

    public static boolean canStay(BaseFragment page, int account, long did) {
        if (!isSecret(account, did)) return true;
        VentryDialogPolicy.Access access = grants.get(page);
        SharedPreferences p = settings(account);
        return p != null && page.getCurrentAccount() == account && account == UserConfig.selectedAccount
                && access != null && access.matches(UserConfig.getInstance(account).getClientUserId(),
                did, p.getLong(REVISION, 0), StreamerPreferences.enabled(p));
    }

    /** A link can request a private peer, never provide an unlock credential or an automatic action. */
    public static boolean allowOpen(BaseFragment page, int account, long did) {
        if (canStay(page, account, did)) return true;
        long owner = UserConfig.getInstance(account).getClientUserId();
        int message = page instanceof ChatActivity && page.getArguments() != null
                ? Math.max(0, page.getArguments().getInt("message_id", 0)) : 0;
        AndroidUtilities.runOnUIThread(() -> {
            BaseFragment current = LaunchActivity.getLastFragmentIncludeMainTabs();
            if (current == null || !ready(current,account) || ApplicationLoader.mainInterfacePaused
                    || UserConfig.getInstance(account).getClientUserId() != owner || !isSecret(account,did)
                    || current.getVisibleDialog() != null) return;
            VentryDialogs self = new VentryDialogs(current, account);
            if (!self.visible()) return;
            for (String folder : self.names()) {
                if (!self.members(folder).contains(Long.toString(did))) continue;
                self.pin(folder, false, () -> self.open(did, folder, message));
                break;
            }
        }, 120);
        return false;
    }

    public static boolean isSecret(int account, long did) {
        return did != 0 && secretIds(account).contains(Long.toString(did));
    }

    /** Keep story ownership, moderation and live streams reachable from their avatars. */
    public static boolean hideStoryRing(int account, long did) {
        if (did == 0 || !UserConfig.isValidAccount(account)) return false;
        long owner = UserConfig.getInstance(account).getClientUserId();
        if (!VentrySettings.disableStories(ApplicationLoader.applicationContext, owner)) return false;
        MessagesController controller = MessagesController.getInstance(account);
        boolean managed = false;
        if (DialogObject.isChatDialog(did)) {
            TLGen_Chat chat = controller.getChat(-did);
            managed = chat == null || chat.creator || ChatObject.hasAdminRights(chat);
        }
        return VentryDialogPolicy.hideStoryRing(owner, did, managed, controller.getStoriesController().hasLiveStory(did));
    }

    public static void switched(int previous, int next) {
        lockFolders();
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
        return VentryDialogPolicy.previousAccount(account, preferred, owners);
    }

    public static void quick(BaseFragment parent, int account) {
        if (!ready(parent, account)) return;
        VentryDialogs self = new VentryDialogs(parent, account);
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

    public static boolean wantsGrid(BaseFragment parent, int account, boolean temporaryList,
                                    boolean mainScope, boolean busy) {
        if (!mainScope || busy || !ready(parent, account)) return false;
        SharedPreferences p = settings(account);
        return p != null && VentryDialogPolicy.showGrid(p.getBoolean("gridDefault120", false),
                temporaryList, StreamerPreferences.enabled(p), mainScope, busy, parent.getCurrentAccount() == account);
    }

    /** The fragment owns this view. No static references to a tab, activity or adapter. */
    public static final class Dock {
        private final FrameLayout page;
        private final View list;
        private final int oldVisibility;
        private final int type;
        private final int tab;
        private final Runnable exit;
        private final java.util.function.Supplier<ArrayList<TLGen_Dialog>> source;
        private LinearLayout surface;
        private GridView grid;
        private Runnable reload;
        private Runnable ticker;
        private boolean closed;
        private final View.OnLayoutChangeListener listener = (v,l,t,r,b,ol,ot,or,ob) -> insets();

        private Dock(FrameLayout page, View list, int type, int tab,
                     java.util.function.Supplier<ArrayList<TLGen_Dialog>> source, Runnable exit) {
            this.page = page;
            this.list = list;
            this.type = type;
            this.tab = tab;
            this.source = source;
            this.exit = exit;
            this.oldVisibility = list.getVisibility();
        }

        public boolean matches(FrameLayout current, int currentType, int currentTab) {
            return !closed && page == current && type == currentType && tab == currentTab;
        }

        private void insets() {
            if (closed || surface == null) return;
            int top = Math.max(0, list.getPaddingTop());
            int bottom = Math.max(dp(8), list.getPaddingBottom());
            if (surface.getPaddingTop()!=top || surface.getPaddingBottom()!=bottom)
                surface.setPadding(dp(8),top,dp(8),bottom);
        }

        public void refresh() {
            if (closed || grid == null || reload == null) return;
            insets();
            grid.removeCallbacks(reload);
            grid.postDelayed(reload, 70);
        }

        public int position() {return grid == null ? 0 : Math.max(0,grid.getFirstVisiblePosition());}

        public void close() {
            if (closed) return;
            closed = true;
            list.removeOnLayoutChangeListener(listener);
            if (grid != null) {
                if (reload != null) grid.removeCallbacks(reload);
                if (ticker != null) grid.removeCallbacks(ticker);
                grid.setOnScrollListener(null);
                grid.setAdapter(null);
            }
            if (surface != null && surface.getParent() == page) page.removeView(surface);
            list.setVisibility(oldVisibility);
        }
    }

    public static Dock install(BaseFragment parent,int account,FrameLayout page,View list,int type,int tab,
                               int position,java.util.function.Supplier<ArrayList<TLGen_Dialog>> source,Runnable exit) {
        if (!ready(parent,account) || list.getParent()!=page || list.getVisibility()!=View.VISIBLE) return null;
        VentryDialogs instance = new VentryDialogs(parent,account);
        if (!instance.valid() || instance.streaming()) return null;
        Dock d = instance.dock = new Dock(page,list,type,tab,source,exit);
        instance.tiles(null);
        if (d.surface == null) return null;
        d.insets();
        page.addView(d.surface, new FrameLayout.LayoutParams(-1,-1));
        list.addOnLayoutChangeListener(d.listener);
        list.setVisibility(View.INVISIBLE);
        if (position > 0) d.grid.setSelection(Math.min(position,Math.max(0,d.grid.getCount()-1)));
        return d;
    }

    public static void grid(BaseFragment parent, int account) {
        if (ready(parent, account)) new VentryDialogs(parent, account).tiles(null);
    }
    public static void favorites(BaseFragment parent, int account) {
        if (ready(parent, account)) new VentryDialogs(parent, account).favoriteMenu();
    }
    public static void menu(BaseFragment parent, int account) {
        menu(parent, account, null);
    }
    static void menu(BaseFragment parent, int account, String target) {
        if (ready(parent, account)) new VentryDialogs(parent, account).customize(target);
    }
    public static void folders(BaseFragment parent, int account) {
        if (ready(parent, account)) new VentryDialogs(parent, account).folderList();
    }
    public static void panel(BaseFragment parent, int account) {
        if (ready(parent, account)) new VentryDialogs(parent, account).side();
    }
    public static void actions(BaseFragment parent, int account) {
        if (ready(parent, account)) new VentryDialogs(parent, account).quickActions();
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

    // Keep platform dialogs outside the quick menu on their native theme.
    private static final class PanelList extends LinearLayout {
        final int background = Theme.getColor(Theme.key_windowBackgroundWhite);
        final int text = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText);
        final int accent;

        PanelList(Activity host) {
            super(host);
            int solid = background | 0xff000000;
            int cobalt = ColorUtils.calculateLuminance(solid) < .24 ? 0xff99b7ff : 0xff2856ca;
            accent = ColorUtils.calculateContrast(cobalt, solid) >= 4.5 ? cobalt : text;
            setOrientation(VERTICAL);
            setPadding(dp(8), 0, dp(8), dp(12));
        }

        Drawable ripple() {
            return new RippleDrawable(ColorStateList.valueOf((accent & 0x00ffffff) | 0x20000000),
                    null, new ColorDrawable(Color.WHITE));
        }

        int section(int start, String label) {
            if (getChildCount() == start) return start;
            TextView title = new TextView(getContext());
            title.setText(label);
            title.setTextColor(accent);
            title.setTextSize(14);
            title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            title.setPaddingRelative(dp(12), dp(start == 0 ? 6 : 16), dp(12), dp(4));
            if (android.os.Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
            addView(title, start);
            return getChildCount();
        }

        void icon(LinearLayout bar, int id, String label, Runnable action) {
            ImageButton button = new ImageButton(getContext());
            button.setImageResource(id);
            button.setColorFilter(accent);
            button.setBackground(ripple());
            button.setContentDescription(label);
            if (android.os.Build.VERSION.SDK_INT >= 26) button.setTooltipText(label);
            button.setOnClickListener(v -> action.run());
            bar.addView(button, dp(48), dp(48));
        }
    }

    private void showMenu(PanelList list, boolean editing) {
        showMenu(list, editing ? tr("Настройка меню", "Edit menu") : "VentryGram", !editing);
    }

    private void showMenu(PanelList list, String title, boolean customizable) {
        LinearLayout frame = new LinearLayout(host);
        frame.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable surface = new GradientDrawable();
        surface.setCornerRadius(dp(22));
        surface.setColor(list.background);
        frame.setBackground(surface);
        frame.setClipToOutline(true);
        LinearLayout bar = new LinearLayout(host);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPaddingRelative(dp(18), dp(8), dp(6), dp(8));
        ImageView mark = new ImageView(host);
        mark.setImageResource(R.drawable.ventry_mark);
        bar.addView(mark, dp(32), dp(32));
        TextView header = new TextView(host);
        header.setText(title);
        header.setTextColor(list.text);
        header.setTextSize(19);
        header.setMaxLines(2);
        header.setEllipsize(TextUtils.TruncateAt.END);
        header.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        header.setPaddingRelative(dp(10), 0, 0, 0);
        bar.addView(header, new LinearLayout.LayoutParams(0, -2, 1));
        if (customizable) {
            list.icon(bar, R.drawable.msg_customize, tr("Изменить меню", "Edit menu"), () -> {
                if (!valid()) return;
                parent.dismissCurrentDialog();
                customize(null);
            });
        }
        list.icon(bar, R.drawable.ic_close_white, tr("Закрыть", "Close"), parent::dismissCurrentDialog);
        frame.addView(bar);
        frame.addView(scroll(list));
        AlertDialog d = show(new AlertDialog.Builder(host).setView(frame));
        if (!d.isShowing() || d.getWindow() == null) return;
        d.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        d.getWindow().setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        int width = host.getWindow().getDecorView().getWidth();
        if (width > dp(24)) d.getWindow().setLayout(Math.min(dp(384), width - dp(24)), -2);
    }

    private void command(LinearLayout l, String label, Runnable action) {
        command(l, 0, label, action);
    }

    private void command(LinearLayout l, int icon, String label, Runnable action) {
        Button b = new Button(host, null, android.R.attr.borderlessButtonStyle);
        b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        b.setMinHeight(dp(48));
        b.setAllCaps(false);
        b.setText(label);
        if (l instanceof PanelList panel) {
            b.setSingleLine(false);
            b.setTextSize(16);
            b.setTextColor(panel.text);
            b.setBackground(panel.ripple());
            b.setMinHeight(dp(52));
            b.setPaddingRelative(dp(12), dp(8), dp(12), dp(8));
            Drawable glyph = host.getDrawable(icon == 0 ? R.drawable.msg_stories_stealth2 : icon).mutate();
            glyph.setBounds(0, 0, dp(24), dp(24));
            glyph.setTint(panel.accent);
            b.setCompoundDrawablesRelative(glyph, null, null, null);
            b.setCompoundDrawablePadding(dp(16));
        }
        b.setOnClickListener(v -> {
            if (!valid()) return;
            parent.dismissCurrentDialog();
            action.run();
        });
        l.addView(b);
    }

    private CheckBox menuToggle(LinearLayout list) {
        if (!(list instanceof PanelList panel)) return new CheckBox(host);
        return new VentryToggle(host, panel.accent, panel.background);
    }

    private void check(LinearLayout l, String key, String title) {
        CheckBox item = menuToggle(l);
        item.setMinHeight(dp(48));
        item.setText(title);
        item.setTag(key);
        item.setChecked(option(account, key));
        if ("archiveShortcut".equals(key) && prefs.getBoolean("v3CleanArchive", false)) {
            item.setEnabled(false);
            item.setText(title + tr(" · скрыт в настройках интерфейса", " · hidden in interface settings"));
        }
        item.setOnCheckedChangeListener((box, on) -> {
            if (!valid()) return;
            prefs.edit().putBoolean(key, on).apply();
            refresh();
        });
        l.addView(item);
    }

    private void customize(String target) {
        PanelList list = new PanelList(host);
        gridOptions(list);
        check(list, "archiveShortcut", tr("Архив над чатами", "Archive above chats"));
        int start = list.section(0, tr("Список чатов", "Chat list"));
        check(list, "quickSwitch", tr("Смена аккаунта", "Switch account"));
        check(list, "panelProfile", tr("Мой профиль", "My profile"));
        check(list, "panelAddAccount", tr("Добавить аккаунт", "Add account"));
        check(list, "panelSettings", tr("Настройки VentryGram", "VentryGram settings"));
        check(list, "panelProxy", tr("Прокси", "Proxy"));
        check(list, "panelRecent", tr("Недавно прочитанные", "Recently read"));
        check(list, "panelChats", tr("Любимые чаты", "Favorite chats"));
        check(list, "panelChannels", tr("Любимые каналы", "Favorite channels"));
        check(list, "streamerShortcut", tr("Переключатель стримера", "Streamer shortcut"));
        check(list, "ghostShortcut", tr("Переключатель невидимки", "Ghost shortcut"));
        check(list, "newChannel", tr("Создать канал", "Create channel"));
        start = list.section(start, tr("Быстрый доступ", "Quick access"));
        check(list, "nativeNight", tr("Ночной режим", "Night mode"));
        check(list, "nativeContacts", tr("Контакты", "Contacts"));
        check(list, "nativeCalls", tr("Звонки", "Calls"));
        check(list, "nativeNewGroup", tr("Создать группу", "Create group"));
        check(list, "nativeSaved", tr("Избранное", "Saved Messages"));
        check(list, "nativeWallet", tr("Кошелёк", "Wallet"));
        list.section(start, tr("Меню Telegram", "Telegram menu"));
        for (int i = 0; i < list.getChildCount(); i++) {
            if (list.getChildAt(i) instanceof CheckBox box) {
                box.setTextColor(list.text);
                box.setTextSize(16);
                box.setMinHeight(dp(54));
                box.setBackground(list.ripple());
                box.setPaddingRelative(dp(12), dp(8), dp(12), dp(8));
            }
        }
        showMenu(list, true);
        View row = target == null ? null : list.findViewWithTag(target);
        if (row != null) row.post(() -> {
            if (!valid() || !row.isShown() || !row.isAttachedToWindow()) return;
            android.graphics.Rect bounds = new android.graphics.Rect();
            row.getDrawingRect(bounds);
            row.requestRectangleOnScreen(bounds, true);
            row.setPressed(true);
            row.postDelayed(() -> row.setPressed(false), 850);
            row.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_FOCUSED);
        });
    }

    private void preset(String key, String label) {
        Runnable apply = () -> {
            if (!valid()) return;
            if (!VentryProfiles.apply(account, owner, key)) {
                say(tr("Не удалось изменить профиль", "Profile change failed"));
            } else if ("streamer".equals(key)) {
                say(tr("Перезапустите клиент и проверьте экран перед трансляцией",
                        "Restart the app and check the screen before sharing"));
            } else {
                say(tr("Профиль · ", "Profile · ") + label);
            }
        };
        if (streaming() && !"streamer".equals(key)) {
            show(box(label).setMessage(tr("При смене профиля личные данные могут стать видимыми. Продолжить?",
                    "Changing profile may reveal personal data. Continue?"))
                    .setPositiveButton(android.R.string.ok, (dialog, which) -> apply.run()));
        } else {
            apply.run();
        }
    }

    private void quickActions() {
        PanelList list = new PanelList(host);
        String normal = tr("Обычный", "Normal");
        String privacy = tr("Приватный", "Private");
        String stream = tr("Стример", "Streamer");
        command(list, R.drawable.msg_contact, normal, () -> preset("normal", normal));
        command(list, R.drawable.outline_shield_plain_24, privacy, () -> preset("private", privacy));
        command(list, R.drawable.msg_screencast, stream, () -> preset("streamer", stream));
        int start = list.section(0, tr("Профили", "Profiles"));
        long deadline = VentryProfiles.deadline(account, owner);
        String timed = tr("Невидимка на 30 минут", "Ghost mode for 30 minutes");
        command(list, R.drawable.msg_stories_stealth2, timed, () -> {
            if (valid() && VentryProfiles.timer(account, owner, 30)) say(timed);
        });
        if (deadline > 0) {
            command(list, R.drawable.msg_recent, tr("Отменить таймер и оставить невидимку", "Cancel timer and keep ghost mode"), () -> {
                if (valid() && deadline == VentryProfiles.deadline(account, owner)
                        && VentryProfiles.timer(account, owner, 0)) say(tr("Таймер отменён", "Timer cancelled"));
            });
        }
        command(list, R.drawable.msg_customize, tr("Профили и таймер", "Profiles and timer"),
                () -> parent.presentFragment(VentrySettingsActivity.forSection(account, owner, this::refresh, "PROFILES")));
        command(list, R.drawable.msg_download, tr("Загрузки", "Downloads"),
                () -> parent.presentFragment(VentrySettingsActivity.forSection(account, owner, this::refresh, "DOWNLOADS")));
        list.section(start, tr("Инструменты", "Tools"));
        showMenu(list, tr("Быстрые действия", "Quick actions"), false);
    }

    private void shortcut(LinearLayout list, String key, String title) {
        final boolean on;
        try {
            on = prefs.getBoolean(key, false);
        } catch (ClassCastException invalid) {
            // Only explicit Save on the settings screen may repair a damaged privacy preference.
            command(list, title + tr(" · проверьте настройки", " · check settings"),
                    () -> parent.presentFragment(new VentrySettingsActivity(account, owner, this::refresh)));
            return;
        }
        command(list, title + (on ? tr(" · вкл.", " · on") : tr(" · выкл.", " · off")), () -> {
            try {
                if (prefs.getBoolean(key, false) != on) return;
            } catch (ClassCastException invalid) {
                return;
            }
            prefs.edit().putBoolean(key, !on).apply();
            if ("streamerMode".equals(key)) {
                org.telegram.messenger.NotificationsController.getInstance(account).showNotifications();
            }
            refresh();
            say(title + (!on ? tr(" включён", " enabled") : tr(" выключен", " disabled")));
        });
    }

    private void side() {
        PanelList list = new PanelList(host);
        if (option(account, "panelProfile") && !streaming()) command(list, R.drawable.msg_openprofile, tr("Мой профиль", "My profile"), () -> {
            if (!visible()) return;
            Bundle args = new Bundle();
            args.putLong("user_id", owner);
            args.putBoolean("my_profile", true);
            parent.presentFragment(new org.telegram.ui.ProfileActivity(args));
        });
        if (option(account, "panelAddAccount") && !streaming()) command(list, R.drawable.msg_add, tr("Добавить аккаунт", "Add account"), () -> {
            if (!visible()) return;
            if (UserConfig.getActivatedAccountsCount() < UserConfig.getMaxAccountCount()) {
                for (int i = 0; i < UserConfig.MAX_ACCOUNT_COUNT; i++) {
                    if (UserConfig.getInstance(i).isClientActivated()) continue;
                    parent.presentFragment(new org.telegram.ui.LoginActivity(i));
                    return;
                }
            }
            say(tr("Достигнут лимит аккаунтов", "Account limit reached"));
        });
        if (option(account, "quickSwitch")) command(list, R.drawable.msg_limit_accounts, tr("Сменить аккаунт", "Switch account"), () -> quick(parent, account));
        int start = list.section(0, tr("Аккаунт", "Account"));
        command(list, R.drawable.msg_speed, tr("Быстрые действия", "Quick actions"), this::quickActions);
        if (option(account, "panelSettings")) command(list, R.drawable.msg_settings, tr("Настройки VentryGram", "VentryGram settings"),
                () -> parent.presentFragment(new VentrySettingsActivity(account, owner, this::refresh)));
        if (option(account, "panelProxy")) command(list, R.drawable.outline_shield_plain_24, tr("Прокси", "Proxy"),
                () -> parent.presentFragment(new org.telegram.ui.ProxyListActivity()));
        if (option(account, "ghostShortcut")) shortcut(list, "ghostMode", tr("Режим невидимки", "Ghost mode"));
        if (option(account, "streamerShortcut")) shortcut(list, "streamerMode", tr("Режим стримера", "Streamer mode"));
        start = list.section(start, tr("Управление", "Controls"));
        if (option(account, "newChannel")) command(list, R.drawable.msg_channel_create, tr("Создать канал", "Create channel"),
                () -> parent.presentFragment(new org.telegram.ui.ChannelCreateActivity(new Bundle())));
        if (option(account, "panelRecent")) command(list, R.drawable.msg_recent, tr("Недавно прочитанные", "Recently read"),
                () -> RecentReads.show(parent, account));
        command(list, R.drawable.outline_header_lock_24, tr("Секретные папки", "Secret folders"), this::folderList);
        command(list, R.drawable.msg_fave, tr("Любимые чаты и каналы", "Favorites"), this::favoriteMenu);
        start = list.section(start, tr("Чаты и каналы", "Chats and channels"));
        if (!streaming()) {
            for (String key : new String[]{CHATS, CHANNELS}) {
                if (!option(account, key.equals(CHATS) ? "panelChats" : "panelChannels")) continue;
                for (long did : favorites(key)) {
                    String name = display(did, null);
                    if (name.isEmpty()) continue;
                    LinearLayout row = new LinearLayout(host);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setMinimumHeight(dp(54));
                    row.setPaddingRelative(dp(6), 0, dp(12), 0);
                    row.setBackground(list.ripple());
                    row.setFocusable(true);
                    row.addView(avatar(did, 38), dp(38), dp(38));
                    TextView text = new TextView(host);
                    text.setPaddingRelative(dp(12), 0, 0, 0);
                    text.setText(name);
                    text.setTextSize(16);
                    text.setTextColor(list.text);
                    text.setSingleLine(true);
                    text.setEllipsize(TextUtils.TruncateAt.END);
                    row.addView(text);
                    row.setOnClickListener(v -> open(did, null));
                    list.addView(row);
                }
                start = list.section(start, key.equals(CHATS)
                        ? tr("Любимые чаты", "Favorite chats") : tr("Любимые каналы", "Favorite channels"));
            }
        }
        showMenu(list, false);
    }

    private boolean streaming() {
        return VentrySettings.streamerMode(host, owner);
    }

    private boolean visible() {
        if (!valid()) return false;
        if (!streaming()) return true;
        say(tr("Недоступно в режиме стримера", "Unavailable in streamer mode"));
        return false;
    }

    private String display(long did, String folder) {
        if (!valid() || (!DialogObject.isUserDialog(did) && !DialogObject.isChatDialog(did))) return "";
        if (!VentryDialogPolicy.canList(did, streaming(), isSecret(account, did), folder != null,
                folder != null && members(folder).contains(Long.toString(did)))) return "";
        if (did > 0) {
            for (HiddenUsers.Mode mode : HiddenUsers.Mode.values())
                if (VentrySettings.matchesHiddenPeer(VentrySettings.activeHiddenUsers(host, owner, mode), account, owner, did)) return "";
        }
        String name = DialogObject.getName(account, did);
        return name == null ? "" : name;
    }

    private void open(long did, String folder) {
        open(did, folder, 0);
    }

    private void open(long did, String folder, int message) {
        if (!valid() || display(did, folder).isEmpty()) return;
        Bundle args = new Bundle();
        args.putLong(did > 0 ? "user_id" : "chat_id", Math.abs(did));
        if (message > 0) args.putInt("message_id", message);
        parent.dismissCurrentDialog();
        if (!mc.checkCanOpenChat(args, parent)) return;
        ChatActivity target = new ChatActivity(args);
        if (folder != null && isSecret(account,did) && members(folder).contains(Long.toString(did))) {
            grants.put(target, new VentryDialogPolicy.Access(owner, did, prefs.getLong(REVISION, 0)));
        }
        if (!parent.presentFragment(target)) grants.remove(target);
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
        return VentryDialogPolicy.decode(prefs.getString(key, ""));
    }

    private String category(long did) {
        return did < 0 && ChatObject.isChannelAndNotMegaGroup(mc.getChat(-did)) ? CHANNELS : CHATS;
    }

    private LinkedHashSet<Long> allPeers() {
        return new LinkedHashSet<>(LoadedDialogs.collect(mc).keySet());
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
            prefs.edit().putString(key, VentryDialogPolicy.encode(before)).apply();
            if (fromList) favoriteMenu(); else tiles(null);
        }));
    }

    private void defaultGridOption(LinearLayout list) {
        CheckBox option = menuToggle(list);
        option.setMinHeight(dp(48));
        option.setText(tr("Открывать чаты плитками", "Use grid as default chat view"));
        option.setTag("gridDefault120");
        option.setChecked(prefs.getBoolean("gridDefault120",false));
        option.setOnCheckedChangeListener((button, on) -> {
            if (!valid()) return;
            prefs.edit().putBoolean("gridDefault120",on).apply();
            refresh();
        });
        list.addView(option);
    }

    private void tiles(String folder) {
        if (dock != null && dock.surface != null) {
            if (!dock.closed) dock.refresh();
            return;
        }
        if (!visible()) return;
        LinearLayout layout = stack();
        EditText search = new EditText(host);
        search.setSingleLine(true);
        search.setHint(tr("Поиск по названию", "Search by name"));
        search.setFocusableInTouchMode(true);
        layout.setFocusableInTouchMode(true);
        if (dock == null) layout.addView(search);
        GridView grid = new GridView(host);
        int width = Math.min(540, Math.round(host.getResources().getDisplayMetrics().widthPixels /
                host.getResources().getDisplayMetrics().density) - 72);
        int columns = VentryDialogPolicy.columns(prefs.getInt("gridColumns", 4), width);
        grid.setNumColumns(columns);
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setVerticalSpacing(dp(7));
        grid.setGravity(Gravity.CENTER_HORIZONTAL);
        final long[] dragging = {0};
        final ArrayList<Long> peers = new ArrayList<>();
        final LinkedHashSet<Long> pinned = new LinkedHashSet<>();
        final java.util.LinkedHashMap<Long,String> names = new java.util.LinkedHashMap<>();
        Runnable collect = () -> {
            names.clear();
            pinned.clear();
            LinkedHashSet<Long> ordered = new LinkedHashSet<>();
            if (folder == null) {
                if (dock == null) {
                    pinned.addAll(favorites(PINS));
                    ordered.addAll(pinned);
                    for (TLGen_Dialog dialog : mc.getDialogs(0)) if (dialog != null) ordered.add(dialog.id);
                } else {
                    ArrayList<TLGen_Dialog> rows = dock.source.get();
                    LinkedHashSet<Long> ids = new LinkedHashSet<>();
                    if (rows != null) for (TLGen_Dialog row : rows) if (row != null) ids.add(row.id);
                    for (long id : favorites(PINS)) if (ids.contains(id)) pinned.add(id);
                    ordered.addAll(pinned);
                    ordered.addAll(ids);
                }
            } else {
                for (String token : members(folder)) {
                    try { ordered.add(Long.parseLong(token)); } catch (NumberFormatException ignored) {}
                }
            }
            for (long did : ordered) {
                String name = display(did, folder);
                if (!name.isEmpty()) names.put(did, name);
            }
        };
        collect.run();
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
                TLGen_Dialog data = mc.getDialog(did);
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
                if (dock != null) label.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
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
                if (display(dest, null).isEmpty() || !pinned.contains(source)
                        || !VentryDialogPolicy.move(before, source, dest)) return false;
                prefs.edit().putString(PINS, VentryDialogPolicy.encode(before)).apply();
                grid.post(() -> tiles(null));
                return true;
            });
            grid.setOnItemLongClickListener((p,v,i,id) -> {
                if (!valid()) return false;
                if (pinned.contains(id) && android.os.Build.VERSION.SDK_INT >= 24) {
                    dragging[0] = id;
                    if (v.startDragAndDrop(ClipData.newPlainText("VentryGram", ""), new View.DragShadowBuilder(v),
                            dragging,0)) return true;
                    dragging[0] = 0;
                }
                editFavorite(id, PINS, pinned.contains(id), false);
                return true;
            });
        }
        if (dock != null) {
            dock.surface = layout;
            dock.grid = grid;
            layout.setClickable(true);
            layout.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
            LinearLayout actions = new LinearLayout(host);
            actions.setGravity(Gravity.CENTER_VERTICAL);
            for (int action=0; action<3; action++) {
                Button b = new Button(host,null,android.R.attr.borderlessButtonStyle);
                b.setAllCaps(false);
                b.setTextSize(14);
                b.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText));
                b.setMinWidth(0);
                b.setMinimumWidth(0);
                b.setMinHeight(dp(48));
                b.setPadding(dp(2),0,dp(2),0);
                b.setText(action==0 ? tr("Список","List") : action==1 ? tr("Архив","Archive") : tr("Вид","Layout"));
                final int choice = action;
                b.setOnClickListener(v -> {
                    if (dock.closed || !valid()) return;
                    if (choice==0) dock.exit.run();
                    else if (choice==1) archive(parent,account);
                    else gridSettings();
                });
                actions.addView(b,new LinearLayout.LayoutParams(0,-2,1));
            }
            layout.addView(actions);
            hint.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
            hint.setVisibility(peers.isEmpty() ? View.VISIBLE : View.GONE);
            layout.addView(hint);
            layout.addView(grid,new LinearLayout.LayoutParams(-1,0,1));
            grid.setOnScrollListener(new AbsListView.OnScrollListener() {
                public void onScroll(AbsListView v,int first,int count,int total) {}
                public void onScrollStateChanged(AbsListView v,int state) {
                    if (state!=SCROLL_STATE_IDLE || !valid() || dock.closed || grid.getLastVisiblePosition()<peers.size()-8) return;
                    boolean cache = !mc.isDialogsEndReached(0);
                    if (cache || !mc.isServerDialogsEndReached(0)) mc.loadDialogs(0,-1,100,cache);
                }
            });
            dock.reload = () -> {
                if (dock.closed || !valid() || streaming()) return;
                if (dragging[0]!=0) {dock.refresh();return;}
                int first = dock.position();
                long firstId = first<peers.size() ? peers.get(first) : 0;
                int top = grid.getChildCount() == 0 ? 0 : grid.getChildAt(0).getTop();
                collect.run();
                int actual = Math.round(grid.getWidth()/host.getResources().getDisplayMetrics().density);
                int cols = VentryDialogPolicy.columns(prefs.getInt("gridColumns",4),actual>0 ? actual : width);
                if (cols!=grid.getNumColumns()) grid.setNumColumns(cols);
                filter.run();
                int next = peers.indexOf(firstId);
                if (first>0 && next>=0) grid.setSelectionFromTop(next,top);
                hint.setVisibility(peers.isEmpty() ? View.VISIBLE : View.GONE);
            };
            dock.ticker = new Runnable() {
                public void run() {
                    if (dock.closed || !valid()) return;
                    if (grid.isShown() && dragging[0]==0 && !streaming() && !grid.isPressed()) {
                        for (int i=0;i<grid.getChildCount();i++) {
                            int pos=grid.getFirstVisiblePosition()+i;
                            if (pos>=peers.size()) break;
                            long id=peers.get(pos);
                            CharSequence typing=prefs.getBoolean("gridTyping",true) ? mc.getPrintingString(id,0,true) : null;
                            LinearLayout cell=(LinearLayout)grid.getChildAt(i);
                            if (cell.getChildCount()<2) continue;
                            TextView title=(TextView)cell.getChildAt(1);
                            String value=TextUtils.isEmpty(typing) ? (pinned.contains(id)?"★ ":"")+names.get(id) : tr("Печатает…","Typing…");
                            if (!TextUtils.equals(value,title.getText())) title.setText(value);
                        }
                    }
                    grid.postDelayed(this,1800);
                }
            };
            grid.postDelayed(dock.ticker,1800);
            return;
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

    private void gridOptions(LinearLayout list) {
        defaultGridOption(list);
        check(list, "gridDivider", tr("Подчеркнуть закреплённые", "Underline pinned chats"));
        check(list, "gridTyping", tr("Показывать набор текста", "Show typing"));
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
        gridOptions(list);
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

    private void updateFolders(boolean enabled) {
        if (!visible()) return;
        lockFolders();
        prefs.edit().putBoolean(ENABLED, enabled).putLong(REVISION, prefs.getLong(REVISION, 0) + 1).apply();
        org.telegram.messenger.NotificationsController center =
                org.telegram.messenger.NotificationsController.getInstance(account);
        center.hideNotifications();
        center.showNotifications();
        refresh();
        folderList();
    }

    private void confirmDisable(ArrayList<String> folders, int index, long revision) {
        if (!visible() || prefs.getLong(REVISION, 0) != revision || !foldersEnabled(prefs)) return;
        if (index == folders.size()) {
            if (names().equals(new HashSet<>(folders))) updateFolders(false);
            return;
        }
        pin(folders.get(index), false, () -> confirmDisable(folders, index + 1, revision));
    }

    private void folderList() {
        if (!visible()) return;
        LinearLayout list = stack();
        TextView info = new TextView(host);
        info.setText(tr("Папки скрывают чаты на этом устройстве. Для перехода по ссылке нужен PIN. Звонки, упоминания, отдельные экраны и другие устройства могут раскрыть данные. Дополнительного шифрования нет.",
                "Folders hide chats locally. Opening a chat link requires its PIN. Calls, mentions, some screens and other devices can still reveal details. No extra encryption."));
        list.addView(info);
        ArrayList<String> folders = new ArrayList<>(names());
        if (foldersEnabled(prefs)) {
            for (String folder : folders) command(list, folder + " · " + members(folder).size(), () -> pin(folder, false));
            command(list, tr("Создать папку", "New folder"), () -> pin(null, true));
            command(list, tr("Отключить папки", "Disable folders"), () ->
                    show(box(tr("Вернуть чаты в списки?", "Show chats again?"))
                    .setMessage(tr("Состав папок сохранится. Для отключения введите PIN каждой папки.",
                            "Folder membership will be kept. Enter each folder’s PIN to disable protection."))
                    .setPositiveButton(android.R.string.ok, (d,i) ->
                            confirmDisable(folders, 0, prefs.getLong(REVISION, 0)))));
        } else {
            command(list, tr("Включить секретные папки", "Enable secret folders"), () -> updateFolders(true));
        }
        show(box(tr("Секретные папки", "Secret folders")).setView(scroll(list)));
    }

    private EditText pinField(String hint) {
        EditText field = new EditText(host);
        field.setHint(hint);
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(32)});
        field.setSaveEnabled(false);
        if (android.os.Build.VERSION.SDK_INT >= 26) field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        return field;
    }

    private void pin(String existing, boolean create) {
        pin(existing, create, null);
    }

    private void pin(String existing, boolean create, Runnable accepted) {
        if (!visible() || !foldersEnabled(prefs)) return;
        final boolean editing = create && existing != null;
        final long revision = prefs.getLong(REVISION, 0);
        LinearLayout list = stack();
        EditText name = new EditText(host);
        name.setSingleLine(true);
        name.setHint(tr("Название", "Name"));
        name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(48)});
        if (editing) name.setText(existing);
        if (create) {
            TextView warning = new TextView(host);
            warning.setText(tr("Запомните PIN. Без него нельзя открыть или убрать эту папку. Восстановить PIN в приложении нельзя.",
                    "Remember your PIN. You need it to open or remove this folder. The app cannot recover it."));
            list.addView(warning);
            list.addView(name);
        }
        EditText code = pinField(tr("PIN или пароль, 6–32 символа", "PIN or password, 6–32 characters"));
        EditText confirm = pinField(tr("Повторите PIN", "Confirm PIN"));
        list.addView(code);
        if (create) list.addView(confirm);
        AlertDialog dialog = show(box(editing ? tr("Название и новый пароль", "Name and new password")
                : create ? tr("Новая папка", "New folder") : existing).setView(scroll(list))
                .setPositiveButton(android.R.string.ok, null));
        if (!dialog.isShowing()) return;
        Button ok = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        ok.setOnClickListener(v -> {
            if (!valid() || revision != prefs.getLong(REVISION, 0) || streaming()) return;
            String folder = create ? name.getText().toString().trim() : existing;
            if (folder.isEmpty() || (create ? !folder.equals(existing) && names().contains(folder) : !names().contains(folder))) {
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
            String key = "localPin120." + (editing ? existing : folder);
            String saved = prefs.getString(key, "");
            char[] chars = new char[code.length()];
            code.getText().getChars(0, chars.length, chars, 0);
            code.setText("");
            confirm.setText("");
            ok.setEnabled(false);
            new Thread(() -> {
                String result = null;
                try {
                    result = create ? VentryDialogPolicy.enroll(chars)
                        : VentryDialogPolicy.matches(chars, saved) ? saved : "";
                } catch (java.security.GeneralSecurityException unavailable) {
                    // Older Android providers may lack PBKDF2-HMAC-SHA256. Never write plaintext.
                } finally {
                    Arrays.fill(chars, (char)0);
                }
                String token = result;
                AndroidUtilities.runOnUIThread(() -> {
                    if (!dialog.isShowing() || !valid() || streaming() || revision != prefs.getLong(REVISION, 0)
                            || !prefs.getString(key, "").equals(saved)) return;
                    ok.setEnabled(true);
                    if (token == null) { say(tr("PIN недоступен на этом устройстве", "PIN unsupported on this device")); return; }
                    if (token.isEmpty()) {
                        prefs.edit().putLong(lock, System.currentTimeMillis() + 5000).apply();
                        code.setError(tr("Неверный PIN", "Wrong PIN"));
                        return;
                    }
                    Set<String> current = names();
                    SharedPreferences.Editor change = prefs.edit().remove(lock);
                    if (create) {
                        if (editing && !existing.equals(folder)) {
                            current.remove(existing);
                            change.putStringSet("localPeers120." + folder, new HashSet<>(members(existing)));
                            change.remove("localPeers120." + existing).remove(key).remove("localRetry120." + existing);
                        }
                        current.add(folder);
                        change.putStringSet(FOLDERS, current).putString("localPin120." + folder, token)
                                .putLong(REVISION, revision + 1);
                        lockFolders();
                    }
                    change.apply();
                    dialog.dismiss();
                    if (accepted != null) accepted.run();
                    else if (create && !editing) chooseMembers(folder);
                    else unlocked(folder);
                });
            }, "VentryFolderPin").start();
        });
    }

    private void unlocked(String folder) {
        if (!visible() || !names().contains(folder)) return;
        LinearLayout list = stack();
        command(list, tr("Открыть", "Open"), () -> tiles(folder));
        command(list, tr("Выбрать чаты", "Select chats"), () -> chooseMembers(folder));
        command(list, tr("Изменить название и пароль", "Edit name and password"), () -> pin(folder, true));
        command(list, tr("Убрать папку", "Remove folder"), () -> confirmRemoval(folder));
        show(box(folder).setView(list));
    }

    private void confirmRemoval(String folder) {
        if (!visible()) return;
        show(box(folder).setMessage(tr("Убрать локальную папку и вернуть её чаты в списки? Переписки сохранятся.",
                "Remove this local folder and show the chats again? No messages will be deleted."))
                .setPositiveButton(tr("Вернуть чаты", "Show chats"), (d,i) -> saveMembers(folder, null)));
    }

    private static final class FolderPeer {
        long id;
        String name, label, query;
        int kind, size;
        boolean archived;
    }

    private void chooseMembers(String folder) {
        if (!visible()) return;
        final long revision = prefs.getLong(REVISION, 0);
        Set<String> chosen = new HashSet<>(members(folder));
        Set<Long> archive = new HashSet<>();
        for (TLGen_Dialog row : mc.getDialogs(1)) archive.add(LoadedDialogs.id(row));
        Set<Long> candidates = allPeers();
        for (String token : chosen) {
            try { candidates.add(Long.parseLong(token)); } catch (NumberFormatException ignored) {}
        }
        ArrayList<FolderPeer> rows = new ArrayList<>();
        for (long id : candidates) {
            boolean selected = chosen.contains(Long.toString(id));
            TLGen_Chat chat = id < 0 ? mc.getChat(-id) : null;
            boolean joined = id > 0 || (chat != null && !ChatObject.isNotInChat(chat));
            if (!selected && !VentryDialogPolicy.folderCandidate(owner, id, joined, isSecret(account,id))) continue;
            String name = display(id, selected ? folder : null);
            if (name.isEmpty()) continue;
            FolderPeer row = new FolderPeer();
            row.id = id;
            row.name = name;
            row.kind = id > 0 ? 2 : CHANNELS.equals(category(id)) ? 0 : 1;
            row.size = chat == null ? 0 : Math.max(0, chat.participants_count);
            row.archived = selected || archive.contains(id);
            String handle = DialogObject.getPublicUsername(mc.getUserOrChat(id));
            String kind = row.kind == 0 ? tr("Канал", "Channel") : row.kind == 1 ? tr("Группа", "Group") : tr("Чат", "Chat");
            row.label = name + "\n" + kind + (row.size == 0 ? "" : " · " + row.size)
                    + (TextUtils.isEmpty(handle) ? "" : " · @" + handle);
            row.query = row.label.toLowerCase(Locale.ROOT);
            rows.add(row);
        }
        rows.sort((a,b) -> VentryDialogPolicy.comparePeers(a.kind,b.kind,a.size,b.size,a.name,b.name));
        LinearLayout content = stack();
        EditText search = new EditText(host);
        search.setSingleLine(true);
        search.setHint(tr("Поиск по названию или @имени", "Search by name or @username"));
        content.addView(search);
        CheckBox all = new CheckBox(host);
        all.setText(tr("Включить чаты вне архива", "Include chats outside Archive"));
        all.setChecked(archive.isEmpty());
        content.addView(all);
        TextView count = new TextView(host);
        content.addView(count);
        ListView list = new ListView(host);
        ArrayList<FolderPeer> visibleRows = new ArrayList<>();
        BaseAdapter adapter = new BaseAdapter() {
            public int getCount() {return visibleRows.size();}
            public FolderPeer getItem(int position) {return visibleRows.get(position);}
            public long getItemId(int position) {return getItem(position).id;}
            public View getView(int position, View recycled, ViewGroup container) {
                FolderPeer row = getItem(position);
                LinearLayout item = new LinearLayout(host);
                item.setGravity(Gravity.CENTER_VERTICAL);
                item.setPadding(0, dp(5), 0, dp(5));
                if (!valid() || streaming()) return item;
                item.addView(avatar(row.id, 38), dp(38), dp(38));
                CheckBox box = new CheckBox(host);
                box.setText(row.label);
                box.setMaxLines(2);
                box.setEllipsize(TextUtils.TruncateAt.END);
                box.setChecked(chosen.contains(Long.toString(row.id)));
                box.setClickable(false);
                box.setFocusable(false);
                item.addView(box, new LinearLayout.LayoutParams(0,-2,1));
                return item;
            }
        };
        list.setAdapter(adapter);
        Runnable filter = () -> {
            String query = search.getText().toString().trim().toLowerCase(Locale.ROOT);
            visibleRows.clear();
            for (FolderPeer row : rows) {
                if ((all.isChecked() || row.archived) && row.query.contains(query)) visibleRows.add(row);
            }
            count.setText(tr("Выбрано ", "Selected ") + chosen.size() + tr(" · найдено ", " · found ") + visibleRows.size());
            adapter.notifyDataSetChanged();
        };
        list.setOnItemClickListener((parent, view, index, id) -> {
            if (!valid() || streaming() || prefs.getLong(REVISION,0) != revision) return;
            String token = Long.toString(id);
            if (!chosen.remove(token)) chosen.add(token);
            filter.run();
        });
        all.setOnCheckedChangeListener((button, checked) -> filter.run());
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence value, int a, int b, int c) {}
            public void onTextChanged(CharSequence value, int a, int b, int c) {}
            public void afterTextChanged(Editable value) {filter.run();}
        });
        filter.run();
        content.addView(list, new LinearLayout.LayoutParams(-1, Math.min(dp(380),
                host.getResources().getDisplayMetrics().heightPixels / 2)));
        AlertDialog chooser = show(box(folder).setView(content).setPositiveButton(android.R.string.ok, (d,i) -> {
            if (prefs.getLong(REVISION,0) == revision) saveMembers(folder, chosen);
        }));
        if (chooser.getWindow() != null) chooser.getWindow().setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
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
                edit.putString(key, VentryDialogPolicy.encode(fav));
            }
        }
        Set<String> wasHidden = secretIds(account);
        lockFolders();
        edit.putStringSet(FOLDERS, folders).putStringSet(SECRET, total)
                .putLong(REVISION, prefs.getLong(REVISION, 0) + 1).apply();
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
