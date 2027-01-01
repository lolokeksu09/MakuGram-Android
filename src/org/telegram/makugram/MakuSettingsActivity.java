/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.widget.FrameLayout;
import android.graphics.Color;
import android.text.InputFilter;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.TextView;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;

/** Native mobile adaptation of the MakuGram v1.1.0 settings categories. */
public final class MakuSettingsActivity extends BaseFragment {
    private enum Page { HOME, MESSAGES, PRIVACY, MODERATION, PROFILE, HIDDEN_DIALOGS, MASK_USERS, FULL_USERS, LEGACY_HIDDEN_DIALOGS, APPEARANCE, MEDIA, GHOST, STREAMER, ABOUT, LIVE, FAVORITES, SIDE, CONTEXT, RECENT, NOTICES, TOOLS, CREDITS, PROFILES, DESIGN, CLEAN, BACKUP, DOWNLOADS, DIAGNOSTICS, PERFORMANCE, UPDATES, CONTROL, STUDIO, FOCUS, VAULT, INSIGHTS, WORKSPACE, SUPPORT, MENU, TRANSLATE, FEEDS, FIND, HISTORY }
    final long userId;
    private final Runnable onSaved;
    private Page page;
    int studioScene;
    private final boolean ru;
    LinearLayout content;
    private final java.util.ArrayList<CategoryRow> categoryRows = new java.util.ArrayList<>();
    private Runnable hiddenManagerRefresh;
    private Runnable ghostRefresh;
    private SharedPreferences observedHiddenPrefs;
    private NotificationCenter observedHiddenCenter;
    private boolean syncingHiddenToggle;
    private static final class HiddenLookup {
        final HiddenUsers.Mode mode;
        final String key;
        final long addedAt;
        int requestId;
        HiddenLookup(HiddenUsers.Mode mode, String key, long addedAt) {
            this.mode = mode;
            this.key = key;
            this.addedAt = addedAt;
        }
    }
    private HiddenLookup hiddenLookup;
    private String hiddenLookupStatus = "";
    private final android.os.Handler hiddenRefreshHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private boolean hiddenRefreshScheduled;
    private final Runnable pendingHiddenRefresh = () -> {
        hiddenRefreshScheduled = false;
        if (observedHiddenPrefs != null && hiddenManagerRefresh != null && !isPaused()) hiddenManagerRefresh.run();
    };
    private final SharedPreferences.OnSharedPreferenceChangeListener hiddenPrefsListener = (prefs, key) -> {
        String prefix = hiddenManagerPreferencePrefix();
        if (key == null || key.equals(prefix + "Enabled") || key.equals(prefix + "EntriesV1") || key.equals("streamerMode")) scheduleHiddenRefresh();
    };
    private final NotificationCenter.NotificationCenterDelegate hiddenPeerObserver = (id, account, args) -> {
        if (account != getCurrentAccount()) return;
        if (id == NotificationCenter.userInfoDidLoad) {
            scheduleHiddenRefresh();
        } else if (id == NotificationCenter.updateInterfaces && args.length > 0 && args[0] instanceof Integer) {
            int mask = (Integer) args[0];
            if (mask == 0 || (mask & (MessagesController.UPDATE_MASK_NAME | MessagesController.UPDATE_MASK_AVATAR)) != 0) scheduleHiddenRefresh();
        }
    };

    public MakuSettingsActivity(int account, long userId, Runnable onSaved) {
        this(account, userId, onSaved, Page.HOME);
    }
    private MakuSettingsActivity(int account, long userId, Runnable onSaved, Page page) {
        setCurrentAccount(account);
        this.userId = userId;
        this.onSaved = onSaved;
        // Preserve historic IDs in backups and shortcuts, but edit all style values in one Studio session.
        studioScene = page == Page.DESIGN ? 3 : 0;
        this.page = switch (page) {
            case DESIGN, APPEARANCE, CLEAN -> Page.STUDIO;
            case UPDATES -> Page.ABOUT;
            default -> page;
        };
        this.ru = "ru".equals(LocaleController.getInstance().getCurrentLocale().getLanguage());
    }
    String tr(String russian, String english) { return ru ? russian : english; }
    boolean accountValid() {
        return userId > 0 && UserConfig.getInstance(getCurrentAccount()).getClientUserId() == userId;
    }
    private void open(Page next) {
        if (!accountValid() || getCurrentAccount()!=UserConfig.selectedAccount) return;
        switch (next) {
            case TOOLS: ChannelTools.show(this, getCurrentAccount()); break;
            case LIVE: LiveWallpaper.show(this, getCurrentAccount()); break;
            case FAVORITES: MakuDialogs.favorites(this, getCurrentAccount()); break;
            case SIDE: MakuDialogs.menu(this, getCurrentAccount()); break;
            default: presentFragment(new MakuSettingsActivity(getCurrentAccount(), userId, onSaved, next));
        }
    }
    private String hiddenManagerPreferencePrefix() {
        return page == Page.MASK_USERS ? "hiddenUsers" : "fullHiddenUsers";
    }

    private void scheduleHiddenRefresh() {
        // Coalesce bursts without postponing indefinitely on a busy account.
        if (observedHiddenPrefs != null && !hiddenRefreshScheduled) {
            hiddenRefreshScheduled = true;
            hiddenRefreshHandler.postDelayed(pendingHiddenRefresh, 120);
        }
    }

    private void startHiddenObservation() {
        if (hiddenManagerRefresh == null || content == null || observedHiddenPrefs != null || !accountValid()) return;
        observedHiddenPrefs = MakuSettings.prefs(content.getContext(), userId);
        observedHiddenPrefs.registerOnSharedPreferenceChangeListener(hiddenPrefsListener);
        observedHiddenCenter = getNotificationCenter();
        observedHiddenCenter.addObserver(hiddenPeerObserver, NotificationCenter.updateInterfaces);
        observedHiddenCenter.addObserver(hiddenPeerObserver, NotificationCenter.userInfoDidLoad);
        hiddenManagerRefresh.run();
    }

    private void stopHiddenObservation() {
        cancelHiddenLookup();
        hiddenRefreshHandler.removeCallbacks(pendingHiddenRefresh);
        hiddenRefreshScheduled = false;
        if (observedHiddenPrefs != null) {
            observedHiddenPrefs.unregisterOnSharedPreferenceChangeListener(hiddenPrefsListener);
            observedHiddenPrefs = null;
        }
        if (observedHiddenCenter != null) {
            observedHiddenCenter.removeObserver(hiddenPeerObserver, NotificationCenter.updateInterfaces);
            observedHiddenCenter.removeObserver(hiddenPeerObserver, NotificationCenter.userInfoDidLoad);
            observedHiddenCenter = null;
        }
    }

    @Override public void onResume() {
        super.onResume();
        if (!accountValid() || getCurrentAccount() != UserConfig.selectedAccount) {
            forgetDrafts();
            finishFragment();
            return;
        }
        resumed = true;
        VentryBackup.watch(this);
        VentryProfiles.watch(this);
        if (page == Page.CONTROL || page == Page.FOCUS || page == Page.INSIGHTS || page == Page.VAULT) refreshV3();
        if (page == Page.HOME && content != null && accountValid()) {
            SharedPreferences config = MakuSettings.prefs(content.getContext(), userId);
            try {
                VentryStyle now = VentryStyle.read(getCurrentAccount(), config);
                if (style == null || now.black != style.black || now.hex != style.hex || now.index != style.index || now.glass != style.glass ||
                        now.motion != style.motion || now.haptics != style.haptics ||
                        now.unreadMark != style.unreadMark || now.chats != style.chats || now.profile != style.profile ||
                        now.studio != style.studio || now.radiusDp != style.radiusDp ||
                        now.opacityPercent != style.opacityPercent || now.avatarDp != style.avatarDp ||
                        now.motionPercent != style.motionPercent ||
                        liteAtOpen != VentryTools.lite(content.getContext(), userId) ||
                        config.getBoolean(COMPACT, false) != compactAtOpen ||
                        !quickAtOpen.equals(shortcutOrder(config)) || !pinsAtOpen.equals(config.getString(PINS, ""))) refreshV3();
            } catch (ClassCastException invalid) { refreshV3(); }
        }
        VentryTools.resume(this);
        if (hiddenManagerRefresh != null && !accountValid()) hiddenManagerRefresh.run();
        if (ghostRefresh != null) ghostRefresh.run();
        updateModeLabels();
        startHiddenObservation();
    }

    private CurrencyDialogs calculatorDialogs;

    private void closeCalculator() {
        if (calculatorDialogs != null) calculatorDialogs.close();
        calculatorDialogs = null;
    }

    @Override public void onPause() {
        stopHiddenObservation();
        VentryBackup.unwatch(this);
        resumed = false;
        VentryTools.pause(this);
        VentryProfiles.unwatch(this);
        closeCalculator();
        super.onPause();
    }

    @Override public void clearViews() {
        stopHiddenObservation();
        retainDrafts();
        VentryStudio.close(this);
        VentryBackup.unwatch(this);
        resumed = false;
        VentryTools.pause(this);
        VentryProfiles.unwatch(this);
        closeCalculator();
        hiddenManagerRefresh = null;
        ghostRefresh = null;
        drafts.clear();
        repairPending = false;
        categoryRows.clear();
        groups.clear();
        pins.clear();
        content = null;
        super.clearViews();
    }

    @Override public void onFragmentDestroy() {
        stopHiddenObservation();
        forgetDrafts();
        VentryBackup.unwatch(this);
        resumed = false;
        VentryTools.pause(this);
        VentryProfiles.unwatch(this);
        VentryStudio.close(this);
        VentryBackup.close(this);
        closeCalculator();
        hiddenManagerRefresh = null;
        ghostRefresh = null;
        drafts.clear();
        repairPending = false;
        categoryRows.clear();
        groups.clear();
        pins.clear();
        content = null;
        super.onFragmentDestroy();
    }

    @Override public View createView(Context context) {
        stopHiddenObservation();
        retainDrafts();
        hiddenManagerRefresh = null;
        ghostRefresh = null;
        drafts.clear();
        repairPending = false;
        categoryRows.clear();
        groups.clear();
        pins.clear();
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setTitle(title());
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) { if (id == -1 && onBackPressed(true)) finishFragment(); }
        });
        ScrollView scroll = new ScrollView(context);
        return populate(context, scroll);
    }

    private final java.util.IdentityHashMap<EditText, String> drafts = new java.util.IdentityHashMap<>();
    private final java.util.HashMap<String, String> retainedFields = new java.util.HashMap<>();
    private VentryStudioData retainedTheme;
    private int messagePane;
    private boolean repairPending;
    private Boolean dialogFilterDraft;

    private void forgetDrafts() {
        retainedFields.clear();
        retainedTheme = null;
        dialogFilterDraft = null;
        messagePane = 0;
    }

    // Unlock rebuilds this fragment's views without navigating back. Keep only edited
    // values in this owner-bound instance, never views or serialized Android state.
    private void retainDrafts() {
        if (!accountValid() || getCurrentAccount() != UserConfig.selectedAccount) {
            forgetDrafts();
            return;
        }
        if (content == null) return;
        retainedFields.clear();
        // Keep the query in this fragment only. It is navigation state, not an unsaved setting.
        if (page == Page.HOME) {
            EditText search = content.findViewWithTag("section-search");
            if (search != null && search.length() != 0) retainedFields.put("section-search", search.getText().toString());
        }
        for (java.util.Map.Entry<EditText, String> field : drafts.entrySet()) {
            EditText input = field.getKey();
            if (input.getTag() instanceof String key && !field.getValue().contentEquals(input.getText())) {
                retainedFields.put(key, input.getText().toString());
            }
        }
        retainedTheme = page == Page.STUDIO ? VentryStudio.copyDraft(this) : null;
    }

    void track(EditText input) {
        input.setSaveEnabled(false);
        drafts.put(input, input.getText().toString());
        String text = retainedFields.remove(input.getTag());
        if (text != null) {
            input.setText(text);
            input.setSelection(input.length());
        }
    }

    private boolean dirty() {
        if (page == Page.STUDIO) return VentryStudio.isDirty(this);
        if (repairPending || dialogFilterDraft != null) return true;
        for (java.util.Map.Entry<EditText, String> field : drafts.entrySet()) {
            if (!field.getValue().contentEquals(field.getKey().getText())) return true;
        }
        return false;
    }

    @Override public boolean isSwipeBackEnabled(android.view.MotionEvent event) {
        return !dirty() && super.isSwipeBackEnabled(event);
    }

    @Override public boolean onBackPressed(boolean invoked) {
        if (content == null || !accountValid() || getParentActivity() == null) return super.onBackPressed(invoked);
        if (page == Page.HOME) {
            EditText search = content.findViewWithTag("section-search");
            if (search != null && search.length() != 0) {
                if (invoked) {
                    search.setText("");
                    AndroidUtilities.hideKeyboard(search);
                    search.clearFocus();
                }
                return false;
            }
        }
        if (!dirty()) return super.onBackPressed(invoked);
        if (invoked && !isPaused()) {
            showDialog(new android.app.AlertDialog.Builder(getParentActivity())
                    .setTitle(tr("Отменить несохранённые изменения?", "Discard unsaved changes?"))
                    .setMessage(tr("Можно вернуться и сохранить правки.", "You can go back and save your edits."))
                    .setNegativeButton(tr("Продолжить", "Keep editing"), null)
                    .setPositiveButton(tr("Выйти без сохранения", "Discard"), (dialog, which) -> finishFragment())
                    .create());
        }
        return false;
    }

    private final java.util.Set<String> openedPanels = new java.util.HashSet<>();

    // Keep child views (including draft values and dynamic status visibility) intact when folded.
    // A direct search result must open the enclosing panel before layout and scrolling.
    void fold(int first, String tag, String title) {
        LinearLayout form = content;
        LinearLayout body = new LinearLayout(form.getContext());
        body.setOrientation(LinearLayout.VERTICAL);
        while (form.getChildCount() > first) {
            View child = form.getChildAt(first);
            form.removeViewAt(first);
            body.addView(child);
        }
        TextView header = type(title, 16, ink(), true);
        header.setTag(tag);
        header.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        header.setPaddingRelative(dp(16), dp(12), dp(16), dp(12));
        header.setMinHeight(dp(52));
        header.setBackground(press(surface(), 16, 16));
        header.setCompoundDrawablePadding(dp(10));
        header.setFocusable(true);
        if (android.os.Build.VERSION.SDK_INT >= 28) header.setAccessibilityHeading(true);
        form.addView(header, controlLayout());
        form.addView(body, new LinearLayout.LayoutParams(-1,-2));
        if (tag.equals(jumpTag) || (jumpTag != null && body.findViewWithTag(jumpTag) != null)
                || (jumpTo != null && findLabel(body, jumpTo) != null)) openedPanels.add(tag);
        Runnable bind = () -> {
            boolean open = openedPanels.contains(tag);
            body.setVisibility(open ? View.VISIBLE : View.GONE);
            header.setSelected(open);
            header.setTextColor(open ? accent() : ink());
            header.setContentDescription(title + (open ? tr(", развернуто", ", expanded") : tr(", свернуто", ", collapsed")));
            android.graphics.drawable.Drawable icon = form.getContext().getDrawable(R.drawable.settings_arrow).mutate();
            icon.setTint(open ? accent() : muted());
            android.graphics.drawable.RotateDrawable arrow = new android.graphics.drawable.RotateDrawable();
            arrow.setDrawable(icon);
            arrow.setFromDegrees(open ? 90 : LocaleController.isRTL ? 180 : 0);
            arrow.setToDegrees(arrow.getFromDegrees());
            arrow.setLevel(10000);
            arrow.setBounds(0,0,dp(9),dp(14));
            header.setCompoundDrawablesRelative(null,null,arrow,null);
        };
        bind.run();
        header.setOnClickListener(v -> {
            if (form != content || !accountValid() || getCurrentAccount()!=UserConfig.selectedAccount) return;
            if (!openedPanels.add(tag)) openedPanels.remove(tag);
            feedback(header);
            bind.run();
            header.announceForAccessibility(header.getContentDescription());
        });
    }

    private boolean compactAtOpen, liteAtOpen;
    private String pinsAtOpen = "", quickAtOpen = "";

    private View populate(Context context, ScrollView scroll) {
        style = null;
        motion = false;
        scroll.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundGray));
        content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        int p = AndroidUtilities.dp(16);
        content.setPadding(p, p, p, dp(32));
        scroll.addView(content, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        fragmentView = scroll;
        if (!accountValid()) {
            label(tr("Аккаунт недоступен", "Account unavailable"), true);
            return fragmentView;
        }
        SharedPreferences prefs = MakuSettings.prefs(context, userId);
        try {
        style = VentryStyle.read(getCurrentAccount(), prefs);
        liteAtOpen = VentryTools.lite(context, userId);
        motion = style.motion && (style.studio == 0 || style.motionPercent > 0) && !liteAtOpen && (android.os.Build.VERSION.SDK_INT < 26
                || android.animation.ValueAnimator.areAnimatorsEnabled());
        scroll.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundGray));
        if (amoledActive()) {
            actionBar.setBackgroundColor(Color.BLACK);
            actionBar.setItemsColor(Color.WHITE, false);
            actionBar.setTitleColor(Color.WHITE);
        } else {
            actionBar.setBackgroundColor(super.getThemedColor(Theme.key_actionBarDefault));
            actionBar.setItemsColor(super.getThemedColor(Theme.key_actionBarDefaultIcon), false);
            actionBar.setTitleColor(super.getThemedColor(Theme.key_actionBarDefaultTitle));
        }
        switch (page) {
            case GHOST, PROFILES -> tabs(Page.GHOST, tr("Правила", "Rules"), Page.PROFILES, tr("Режимы и таймер", "Modes and timer"));
            case NOTICES, FOCUS -> tabs(Page.NOTICES, tr("Уведомления", "Notifications"), Page.FOCUS, tr("Фокус", "Focus"));
            case PERFORMANCE, DIAGNOSTICS -> tabs(Page.PERFORMANCE, tr("Настройки", "Settings"), Page.DIAGNOSTICS, tr("Диагностика", "Diagnostics"));
            case MENU, CONTEXT -> tabs(Page.MENU, tr("Кнопки и жесты", "Shortcuts"), Page.CONTEXT, tr("Меню сообщений", "Message menu"));
            case FEEDS, RECENT -> tabs(Page.FEEDS, tr("Подписки", "Subscriptions"), Page.RECENT, tr("Прочитанные", "Read posts"));
        }
        switch (page) {
            case HOME:
                FrameLayout homeBanner = brand(null);
                FrameLayout quick = shortcuts();
                compactAtOpen = prefs.getBoolean(COMPACT, false);
                pinsAtOpen = prefs.getString(PINS, "");
                content.setFocusableInTouchMode(true);
                content.requestFocus();
                FrameLayout searchBox = new FrameLayout(context);
                searchBox.setBackground(round(surface(), 16, 16));
                EditText categorySearch = new EditText(context);
                categorySearch.setTag("section-search");
                categorySearch.setSingleLine(true);
                categorySearch.setTextSize(16);
                categorySearch.setTextColor(ink());
                categorySearch.setHintTextColor(muted());
                categorySearch.setHint(tr("Поиск по функциям", "Find a feature"));
                categorySearch.setFilters(new InputFilter[]{new InputFilter.LengthFilter(120)});
                categorySearch.setSaveEnabled(false);
                categorySearch.setBackground(null);
                categorySearch.setPaddingRelative(dp(46), dp(10), dp(48), dp(10));
                categorySearch.setMinHeight(dp(50));
                categorySearch.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
                searchBox.addView(categorySearch, new FrameLayout.LayoutParams(-1, -2));
                ImageView loupe = symbol(R.drawable.msg_search, muted());
                searchBox.addView(loupe, new FrameLayout.LayoutParams(dp(46), dp(48), Gravity.START | Gravity.CENTER_VERTICAL));
                ImageView clear = symbol(R.drawable.msg_clear_input, muted());
                clear.setContentDescription(tr("Очистить поиск", "Clear search"));
                clear.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
                clear.setTag("clear-search");
                clear.setBackground(press(Color.TRANSPARENT, 24, 24));
                clear.setOnClickListener(v -> categorySearch.setText(""));
                clear.setVisibility(View.GONE);
                searchBox.addView(clear, new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.END | Gravity.CENTER_VERTICAL));
                ImageView densityButton = symbol(R.drawable.msg_list, accent());
                searchBox.addView(densityButton, new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.END | Gravity.CENTER_VERTICAL));
                content.addView(searchBox, new LinearLayout.LayoutParams(-1, -2));
                TextView categoryStatus = label("", false);
                categoryStatus.setTextSize(13);
                categoryStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
                FrameLayout hits = new FrameLayout(context);
                LinearLayout results = new LinearLayout(context);
                results.setOrientation(LinearLayout.VERTICAL);
                results.setTag("v3-search-results");
                hits.addView(results, new FrameLayout.LayoutParams(-1, -2));
                content.addView(hits, new LinearLayout.LayoutParams(-1, -2));

                TextView expand = type("", 14, accent(), true);
                expand.setTag("section-expand");
                expand.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
                expand.setPaddingRelative(dp(8), dp(6), dp(8), dp(6));
                expand.setMinHeight(dp(48));
                expand.setBackground(press(Color.TRANSPARENT, 12, 12));
                expand.setFocusable(true);
                expand.setOnClickListener(v -> {
                    if (content == null || content.findViewWithTag("section-expand") != expand) return;
                    expandedSections = expandedSections == ALL_SECTIONS ? 0 : ALL_SECTIONS;
                    updateCategorySearch(categoryRows, categoryStatus, categorySearch.getText());
                    feedback(v);
                });
                LinearLayout sectionBar = new LinearLayout(context);
                sectionBar.setTag("section-bar");
                sectionBar.setGravity(Gravity.CENTER_VERTICAL);
                TextView jump = type(tr("К разделу", "Jump to"), 14, accent(), true);
                jump.setTag("section-jump");
                jump.setPaddingRelative(dp(8), dp(6), dp(8), dp(6));
                jump.setMinHeight(dp(48));
                jump.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                jump.setBackground(press(Color.TRANSPARENT, 12, 12));
                android.graphics.drawable.Drawable indexIcon = context.getDrawable(R.drawable.msg_list).mutate();
                indexIcon.setBounds(0, 0, dp(19), dp(19));
                indexIcon.setTint(accent());
                jump.setCompoundDrawablesRelative(indexIcon, null, null, null);
                jump.setCompoundDrawablePadding(dp(7));
                jump.setFocusable(true);
                jump.setOnClickListener(v -> chooseGroup(categoryStatus, categorySearch));
                sectionBar.addView(jump, new LinearLayout.LayoutParams(0, -2, 1));
                sectionBar.addView(expand, new LinearLayout.LayoutParams(0, -2, 1));
                content.addView(sectionBar, new LinearLayout.LayoutParams(-1, -2));
                group(tr("Закреплено", "Pinned"));
                group(tr("Приватность", "Privacy"));
                category(tr("Невидимка и таймер", "Ghost and timer"), R.drawable.msg_stories_myhide, Page.GHOST, 0xff6750ce);
                category(tr("Режим стримера", "Streamer mode"), R.drawable.msg_screencast, Page.STREAMER, 0xff356be0);
                category(tr("Защита чатов", "Chat protection"), R.drawable.msg_secret, Page.VAULT, 0xff465ec0);
                category(tr("Скрытые пользователи", "Hidden users"), R.drawable.msg_mask, Page.HIDDEN_DIALOGS, 0xffb74f83);
                category(tr("Номер и блокировки", "Phone and blocks"), R.drawable.msg_secret, Page.PRIVACY, 0xff2b8597);
                group(tr("Оформление и меню", "Appearance and menus"));
                category(tr("Ventry Studio", "Ventry Studio"), R.drawable.msg_colors, Page.STUDIO, 0xff7253be);
                category(tr("Профиль и истории", "Profile and stories"), R.drawable.msg_contact, Page.PROFILE, 0xff356be0);
                category(tr("Меню и жесты", "Menus and gestures"), R.drawable.msg_list, Page.MENU, 0xff2b8597);
                group(tr("Чаты и каналы", "Chats and channels"));
                category(tr("Сообщения", "Messages"), R.drawable.msg_discussion, Page.MESSAGES, 0xff356be0);
                category(tr("Перевод", "Translation"), R.drawable.msg_translate, Page.TRANSLATE, 0xff356be0);
                category(tr("Ленты и папки", "Feeds and folders"), R.drawable.msg_discussion, Page.FEEDS, 0xff2b8597);
                category(tr("Поиск и очистка", "Search and cleanup"), R.drawable.msg_search, Page.FIND, 0xff2b8597);
                category(tr("Уведомления и фокус", "Notifications and focus"), R.drawable.msg_notifications, Page.NOTICES, 0xffca6034);
                category(tr("Модерация", "Moderation"), R.drawable.msg_admins, Page.MODERATION, 0xff6750ce);
                group(tr("Медиа и данные", "Media and data"));
                category(tr("Медиа и галерея", "Media and gallery"), R.drawable.msg_media, Page.MEDIA, 0xff6750ce);
                category(tr("Загрузки и кеш", "Downloads and cache"), R.drawable.msg_download, Page.DOWNLOADS, 0xff356be0);
                category(tr("Копии и профили", "Backups and profiles"), R.drawable.msg_saved, Page.BACKUP, 0xffb74f83);
                group(tr("Система", "System"));
                category(tr("Производительность", "Performance"), R.drawable.msg_speed, Page.PERFORMANCE, 0xffca6034);
                category(tr("Статистика", "Statistics"), R.drawable.msg_stats, Page.INSIGHTS, 0xff3765aa);
                category(tr("О приложении", "About"), R.drawable.ventry_glyph, Page.ABOUT, 0xff2045dd);
                loadPins(prefs);
                configureDensity(prefs, densityButton);
                updateModeLabels();
                arrange(prefs, categoryStatus, categorySearch);
                categorySearch.addTextChangedListener(new TextWatcher() {
                    @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                    @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                        if (content == null || categoryStatus.getParent() != content) return;
                        clear.setVisibility(s.length() == 0 ? View.GONE : View.VISIBLE);
                        densityButton.setVisibility(s.length() == 0 ? View.VISIBLE : View.GONE);
                        homeBanner.setVisibility(s.length() == 0 ? View.VISIBLE : View.GONE);
                        quick.setVisibility(s.length() == 0 ? View.VISIBLE : View.GONE);
                        updateCategorySearch(categoryRows, categoryStatus, s);
                    }
                    @Override public void afterTextChanged(Editable s) {}
                });
                String query = retainedFields.remove("section-search");
                if (query != null) {
                    categorySearch.setText(query);
                    categorySearch.setSelection(categorySearch.length());
                }
                break;
            case MESSAGES:
                content.setFocusableInTouchMode(true);
                content.requestFocus();
                LinearLayout msgBar = tabBar();
                int mainStart = content.getChildCount();
                VentryChatActions.messages(this);
                label(tr("Действия с сообщениями", "Message actions"), true);
                instant("replyPrivatelyEnabled",false,"Ответить лично из группы","Reply privately from a group");
                CheckBox unread = toggle(tr("Кнопка непрочитанных чатов", "Unread chats button"), prefs.getBoolean("showUnreadFilterButton", true));
                persist(unread, "showUnreadFilterButton");
                label(tr("Показывает только непрочитанные чаты, не меняя папки.", "Show only unread chats without changing your folders."), false);
                CheckBox withoutAuthor = toggle(tr("Переслать без автора", "Forward without author"), prefs.getBoolean("forwardWithoutAuthor", true));
                persist(withoutAuthor, "forwardWithoutAuthor");
                label(tr("Работает с сообщениями и альбомами, если автор разрешил пересылку.", "Works with messages and albums that allow forwarding."), false);
                CheckBox expandedSelection = toggle(tr("Выделение до 1000 сообщений", "Select up to 1000 messages"), prefs.getBoolean("increaseMessageSelectLimit", true));
                persist(expandedSelection, "increaseMessageSelectLimit");
                label(tr("Пересылку в несколько чатов и удаление нужно подтвердить. Для некоторых действий лимит остаётся 100.", "Confirm before forwarding to multiple chats or deleting. Some actions still have a limit of 100."), false);
                CheckBox exactTime = toggle(tr("Точное время сообщений (с секундами)", "Exact message time (with seconds)"), prefs.getBoolean("showExactTime", false));
                persist(exactTime, "showExactTime");
                CheckBox periodDelete = toggle(tr("Удаление моих сообщений за период", "Delete my messages by period"), MakuSettings.quickMassDeleteMyMessages(context, userId));
                persist(periodDelete, "quickMassDeleteMyMessages");
                label(tr("Можно найти сообщения по дате и удалить до 1000 своих сообщений за раз. Удаление необратимо.", "You can search Telegram by date and delete up to 1,000 of your messages at once. Deletion is irreversible."), false);
                int currencyStart = content.getChildCount();
                CheckBox currencies = toggle(tr("Конвертер валют", "Currency converter"), prefs.getBoolean("currencyConverter", false));
                persist(currencies, "currencyConverter");
                label(tr("Нажмите на сумму или откройте меню сообщения. Курсы загружаются с ExchangeRate-API. Текст и сумма остаются на устройстве.", "Tap an amount or open the message menu. Rates come from ExchangeRate-API. Your text and amount stay on this device."), false);
                EditText currencyTargets = field(tr("Целевые валюты (USD,RUB,KZT)", "Target currencies (USD,RUB,KZT)"), String.join(",", MakuSettings.currencyTargets(context, userId)), 256);
                currencyTargets.setTag("currency-draft");
                track(currencyTargets);
                button(tr("Выбрать валюты", "Choose currencies"), () -> {
                    java.util.List<String> draft;
                    try { draft = CurrencyAmounts.targets(currencyTargets.getText().toString()); }
                    catch (IllegalArgumentException invalid) {
                        currencyTargets.setError(tr("Исправьте список валют", "Correct the currency list"));
                        return;
                    }
                    CurrencyTargetsDialog.show(getParentActivity(), draft,
                            LocaleController.getInstance().getCurrentLocale().getLanguage().equals("ru"),
                            () -> accountValid() && !isPaused() && currencyTargets.isAttachedToWindow(),
                            targets -> currencyTargets.setText(String.join(",", targets)));
                });
                button(tr("Рассчитать сумму", "Convert an amount"), () -> {
                    java.util.List<String> draft;
                    try { draft = CurrencyAmounts.validatedTargets(currencyTargets.getText().toString()); }
                    catch (IllegalArgumentException invalid) {
                        currencyTargets.setError(tr("Проверьте коды валют", "Check currency codes"));
                        return;
                    }
                    closeCalculator();
                    calculatorDialogs = new CurrencyDialogs();
                    CurrencyRates.calculator(getParentActivity(), draft,
                            LocaleController.getInstance().getCurrentLocale().getLanguage().equals("ru"),
                            () -> accountValid() && !isPaused() && currencyTargets.isAttachedToWindow(), calculatorDialogs);
                });
                button(tr("Сохранить валюты", "Save currencies"), () -> {
                    if (!accountValid() || getCurrentAccount() != UserConfig.selectedAccount || currencyTargets.getParent() != content) return;
                    java.util.List<String> targets;
                    try { targets = CurrencyAmounts.validatedTargets(currencyTargets.getText().toString()); }
                    catch (IllegalArgumentException invalid) {
                        currencyTargets.setError(tr("Укажите 1–12 кодов валют ISO через запятую", "Enter 1–12 ISO currency codes separated by commas"));
                        return;
                    }
                    String codes = String.join(",", targets);
                    prefs.edit().putString("currencyConverterTargets", codes).apply();
                    currencyTargets.setError(null);
                    currencyTargets.setText(codes);
                    track(currencyTargets);
                    android.widget.Toast.makeText(context, tr("Валюты сохранены", "Currencies saved"),
                            android.widget.Toast.LENGTH_SHORT).show();
                }).setTag("save-currencies");
                int spamStart = content.getChildCount();
                CheckBox historySpam = toggle(tr("Скрывать спам в истории", "Hide spam in chat history"), prefs.getBoolean("spamFilterEnabled", false));
                persist(historySpam, "spamFilterEnabled");
                label(tr("Скрывает сообщения по вашим правилам. История сохраняется.", "Hides matching messages without deleting them."),false);
                CheckBox enabled = toggle(tr("Исключать спам из глобального поиска", "Exclude spam from global search"), prefs.getBoolean("filterSpamInSearch", false));
                persist(enabled, "filterSpamInSearch");
                String savedRules = prefs.getString("spamKeywords", "");
                EditText rules = field(tr("Правила: спам*, *реклама*", "Rules: spam*, *advert*"), savedRules, 65536);
                rules.setTag("spam-draft");
                track(rules);
                String savedSummary;
                try {
                    savedSummary = tr("Сохранено правил: ", "Saved rules: ") + SpamFilter.compile(savedRules).ruleCount();
                } catch (IllegalArgumentException e) {
                    savedSummary = tr("Сохранённые правила недопустимы", "Saved rules are invalid");
                }
                TextView ruleSummary = label(savedSummary, false);
                EditText sample = field(tr("Текст для проверки", "Sample text"), "", 4096);
                sample.setSaveEnabled(false);
                TextView result = label("", false);
                result.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
                label(tr("До 256 правил по 256 символов.", "Up to 256 rules, each up to 256 characters."), false);
                TextWatcher invalidatePreview = new TextWatcher() {
                    @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                    @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                        rules.setError(null);
                        result.setText(tr("Черновик изменён. Нажмите «Проверить».", "Draft changed. Tap Test."));
                    }
                    @Override public void afterTextChanged(Editable s) {}
                };
                rules.addTextChangedListener(invalidatePreview);
                sample.addTextChangedListener(invalidatePreview);
                button(tr("Проверить", "Test"), () -> {
                    if (!accountValid()) return;
                    SpamFilter.DraftValidation validation = SpamFilter.validateDraft(rules.getText().toString());
                    if (!validation.isValid()) {
                        String error = filterDraftError(validation.error());
                        rules.setError(error);
                        result.setText(error);
                        return;
                    }
                    SpamFilter.PreviewSummary preview = validation.filter().preview(sample.getText().toString());
                    rules.setError(null);
                    result.setText(tr("Правил для проверки: ", "Preview rules: ") + preview.ruleCount() + "\n"
                            + (preview.matches() ? tr("Совпадение найдено", "Match found") : tr("Совпадений нет", "No match")));
                });
                button(tr("Сохранить правила", "Save rules"), () -> {
                    if (!accountValid() || getCurrentAccount() != UserConfig.selectedAccount || rules.getParent() != content) return;
                    String raw = rules.getText().toString();
                    SpamFilter.DraftValidation validation = SpamFilter.validateDraft(raw);
                    if (!validation.isValid()) {
                        String error = filterDraftError(validation.error());
                        rules.setError(error);
                        result.setText(error + "\n" + tr("Изменения не сохранены.", "Changes were not saved."));
                        return;
                    }
                    prefs.edit().putString("spamKeywords", raw).apply();
                    rules.setError(null);
                    track(rules);
                    ruleSummary.setText(tr("Сохранено правил: ", "Saved rules: ") + validation.filter().ruleCount());
                    result.setText(tr("Правила сохранены", "Rules saved"));
                }).setTag("save-spam");
                messageTabs(msgBar, mainStart, currencyStart, spamStart);
                break;
            case MODERATION:
                instant("showAdminLogButtonInTopBar",false,"Журнал действий в шапке чата","Admin log in chat header");
                CheckBox newbieBadge = toggle(tr("Бейдж «Новичок» в чатах", "Newbie badge in chats"), MakuSettings.showNewbieBadge(context, userId));
                persist(newbieBadge, "showNewbieBadge");
                label(tr("Метка появится, если известна дата вступления.", "The badge appears if the join date is known."), false);
                instant("newbieIdEstimate",false,"«Новичок?» по ID при неизвестной дате","Estimate by ID when join date is unknown");
                label(tr("Знак вопроса означает, что дата вступления приблизительная.", "A question mark indicates an estimated join date."),false);
                EditText newbieDays = field(tr("Период новичка (1–36500 дней)", "Newbie period (1–36500 days)"), Integer.toString(MakuSettings.newbiePeriodDays(context, userId)), 5);
                newbieDays.setTag("newbie-days-draft");
                track(newbieDays);
                newbieDays.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
                newbieDays.setSingleLine(true);
                CheckBox quickBan = toggle(tr("Блокировка заявителя", "Ban applicant"), prefs.getBoolean("quickBanInRequests", false));
                persist(quickBan, "quickBanInRequests");
                CheckBox massBan = toggle(tr("Блокировка авторов выделенных сообщений", "Ban selected message authors"), prefs.getBoolean("massBanSelectedMessages", true));
                persist(massBan, "massBanSelectedMessages");
                label(tr("До 100 авторов за раз. Потребуется подтверждение. Сообщения сохранятся.", "Up to 100 authors at a time. Confirmation is required. Messages are kept."), false);
                CheckBox massRequests = toggle(tr("Принять всех / Отклонить всех", "Accept all / Decline all"), prefs.getBoolean("massJoinRequests", true));
                persist(massRequests, "massJoinRequests");
                label(tr("Для администраторов с правом приглашать участников. Массовое действие нужно подтвердить.", "For admins who can invite members. Bulk actions require confirmation."), false);
                CheckBox authorSearch = toggle(tr("Найти сообщения этого автора", "Find messages from this user"), prefs.getBoolean("searchUserMessagesInChat", true));
                persist(authorSearch, "searchUserMessagesInChat");
                label(tr("Внутри темы поиск ограничен этой темой. Анонимные авторы и скрытые сообщения исключены.", "In a topic, results stay within that topic. Anonymous authors and hidden messages are excluded."), false);
                button(tr("Сохранить период", "Save period"), () -> {
                    if (!accountValid() || getCurrentAccount() != UserConfig.selectedAccount || newbieDays.getParent() != content) return;
                    int days = NewbiePeriod.parse(newbieDays.getText().toString());
                    if (!NewbiePeriod.valid(days)) {
                        newbieDays.setError(tr("Введите от 1 до 36500 дней", "Enter 1 to 36500 days"));
                        return;
                    }
                    prefs.edit().putInt("newbiePeriodDays", days).apply();
                    finishFragment();
                });
                break;
            case PRIVACY:
                CheckBox blocked = toggle(tr("Скрывать сообщения заблокированных в группах и каналах", "Hide blocked users' messages in groups and channels"), prefs.getBoolean("hideMessagesFromBlocked", false));
                persist(blocked, "hideMessagesFromBlocked");
                label(tr("Личные чаты останутся без изменений.", "Private chats are unaffected."), false);
                CheckBox phone = toggle(tr("Скрывать номер в шапке настроек", "Hide phone in settings header"), prefs.getBoolean("hidePhoneNumberInSettings", false));
                persist(phone, "hidePhoneNumberInSettings");
                label(tr("Локальная настройка не меняет видимость номера для других пользователей Telegram.", "This local setting does not change who can see your phone number in Telegram."), false);
                button(tr("Кто видит мой номер в Telegram", "Who can see my phone number in Telegram"), () -> {
                    if (!accountValid() || UserConfig.selectedAccount != getCurrentAccount()
                            || isPaused() || getParentActivity() == null) return;
                    getContactsController().loadPrivacySettings();
                    org.telegram.ui.PrivacyControlActivity nativePrivacy = new org.telegram.ui.PrivacyControlActivity(org.telegram.messenger.ContactsController.PRIVACY_RULES_TYPE_PHONE);
                    nativePrivacy.setCurrentAccount(getCurrentAccount());
                    presentFragment(nativePrivacy);
                });
                break;
            case PROFILE:
                instant("estimateRegistration",false,"Показывать оценку года регистрации рядом с ID","Estimate registration year alongside ID");
                label(tr("Дата приблизительная и может отличаться от настоящей.", "The estimate may differ from the actual date."),false);
                instant("showChannelForwards",true,"Число пересылок на постах","Show forward counts on posts");
                CheckBox ids = toggle(tr("Показывать числовой ID в профиле", "Show numeric ID in profile"), prefs.getBoolean("showProfileDetails", true));
                persist(ids, "showProfileDetails");
                label(tr("Коснитесь ID, чтобы скопировать. В режиме стримера он скрыт.", "Tap the ID to copy it. Streamer mode hides it."), false);
                CheckBox stories = toggle(tr("Скрывать истории", "Hide stories"), prefs.getBoolean("disableStories", false));
                persist(stories, "disableStories");
                label(tr("Ваши истории, эфиры и управление каналом останутся доступны.", "Your stories, live streams and channel controls stay available."),false);
                CheckBox subscribers = toggle(tr("Автообновление подписчиков в канале и профиле", "Auto-refresh subscribers in chat and profile"), prefs.getBoolean("autoRefreshChannelSubscribers", true));
                persist(subscribers, "autoRefreshChannelSubscribers");
                label(tr("Число подписчиков обновляется, пока открыт канал или его профиль.", "The subscriber count updates while the channel or its profile is open."), false);
                break;
            case HIDDEN_DIALOGS:
                label(tr("Маскировка", "Masking"), true);
                label(tr("Имя и фото будут скрыты, уведомления отключены. Чтобы увидеть скрытое сообщение или медиа, коснитесь его.", "Hides the name and photo and mutes notifications. Tap a masked message or media item to reveal it."), false);
                button(tr("Настроить скрытых пользователей…", "Manage hidden users…"), () -> open(Page.MASK_USERS));
                label(tr("Полное скрытие", "Full hiding"), true);
                label(tr("Убирает чат из списка и поиска, скрывает сообщения и отключает уведомления. Счётчики и списки управления могут выдать пользователя.", "Hides the chat in lists and search, hides messages and mutes notifications. Counts and management screens may still reveal the user."), false);
                button(tr("Настроить полностью скрытых…", "Manage fully hidden users…"), () -> open(Page.FULL_USERS));
                button(tr("Прежний фильтр диалогов", "Legacy dialog filter"), () -> open(Page.LEGACY_HIDDEN_DIALOGS));
                break;
            case MASK_USERS:
                hiddenManager(HiddenUsers.Mode.MASK);
                break;
            case FULL_USERS:
                hiddenManager(HiddenUsers.Mode.FULL);
                break;
            case LEGACY_HIDDEN_DIALOGS:
                CheckBox hideDialogs = toggle(tr("Скрывать диалоги в глобальном поиске", "Hide dialogs in global search"), prefs.getBoolean("hideDialogsInSearch", false));
                hideDialogs.setTag("hideDialogsInSearch");
                hideDialogs.setSaveEnabled(false);
                boolean filterAtOpen = hideDialogs.isChecked();
                if (dialogFilterDraft != null) {
                    hideDialogs.setChecked(dialogFilterDraft);
                    if (dialogFilterDraft == filterAtOpen) dialogFilterDraft = null;
                }
                hideDialogs.setOnCheckedChangeListener((box, on) -> {
                    if (box.getParent() != content || !accountValid() || getCurrentAccount() != UserConfig.selectedAccount) return;
                    dialogFilterDraft = on == filterAtOpen ? null : on;
                });
                label(tr("Введите ID из профиля. Для чата поставьте минус перед числом. Фильтр скрывает диалог в поиске, но не удаляет сообщения.", "Enter the ID from the profile. Use a minus sign for chats. The filter hides search results without deleting messages."), false);
                EditText dialogIds = field(tr("123, -456", "123, -456"), prefs.getString("hiddenDialogIds", ""), 16384);
                dialogIds.setTag("dialog-ids-draft");
                track(dialogIds);
                TextView dialogPreview = label("", false);
                dialogPreview.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
                String invalidDialogIds = tr("Недопустимый список ID", "Invalid ID list");
                button(tr("Проверить", "Validate"), () -> {
                    if (!accountValid()) return;
                    try {
                        int count = PrivacyPolicy.hiddenDialogs(dialogIds.getText().toString()).size();
                        dialogIds.setError(null);
                        dialogPreview.setText(tr("Выбрано диалогов: ", "Selected dialogs: ") + count);
                    } catch (IllegalArgumentException e) {
                        dialogIds.setError(invalidDialogIds);
                        dialogPreview.setText(invalidDialogIds);
                    }
                });
                EditText removalId = field(tr("Один ID для удаления (например, -456)", "One ID to remove (e.g. -456)"), "", 16384);
                removalId.setSaveEnabled(false);
                button(tr("Убрать ID из списка", "Remove ID from list"), () -> {
                    if (!accountValid()) return;
                    final long targetId;
                    try {
                        targetId = PrivacyPolicy.parseDialogId(removalId.getText().toString().trim());
                    } catch (IllegalArgumentException e) {
                        String invalidRemovalId = tr("Введите один допустимый числовой ID, например -456.", "Enter one valid numeric dialog ID, such as -456.");
                        removalId.setError(invalidRemovalId);
                        dialogPreview.setText(invalidRemovalId);
                        return;
                    }
                    removalId.setError(null);
                    String draft = dialogIds.getText().toString();
                    try {
                        boolean present = PrivacyPolicy.hiddenDialogs(draft).contains(targetId);
                        dialogIds.setError(null);
                        if (!present) {
                            dialogPreview.setText(tr("Этого ID нет в текущем списке.", "That ID is not in the current list."));
                            return;
                        }
                        dialogIds.setText(PrivacyPolicy.removeHiddenDialog(draft, targetId));
                        removalId.setText("");
                        dialogPreview.setText(tr("ID убран из списка. Нажмите «Сохранить», чтобы применить изменение.", "ID removed from the list. Tap Save to apply the change."));
                    } catch (IllegalArgumentException e) {
                        dialogIds.setError(invalidDialogIds);
                        dialogPreview.setText(invalidDialogIds);
                    }
                });
                button(tr("Сохранить", "Save"), () -> {
                    if (!accountValid() || getCurrentAccount() != UserConfig.selectedAccount || dialogIds.getParent() != content) return;
                    final String canonical;
                    try {
                        canonical = PrivacyPolicy.canonicalHiddenDialogs(dialogIds.getText().toString());
                    } catch (IllegalArgumentException e) {
                        dialogIds.setError(invalidDialogIds);
                        dialogPreview.setText(invalidDialogIds);
                        return;
                    }
                    prefs.edit().putString("hiddenDialogIds", canonical).putBoolean("hideDialogsInSearch", hideDialogs.isChecked()).apply();
                    finishFragment();
                });
                break;
            case MEDIA:
                VentryDiscovery.gallery(this);
                label(tr("Просмотр и отправка медиа", "Media viewing and sending"), true);
                CheckBox mediaFit = toggle(tr("Всегда открывать медиа по размеру экрана", "Always open media fit to screen"), MakuSettings.alwaysZoomMediaToScreen(context, userId));
                persist(mediaFit, "alwaysZoomMediaToScreen");
                label(tr("Без увеличения маленькие фото и видео откроются в исходном размере.", "Turn off to open small photos and videos at their original size."), false);
                CheckBox mediaResolution = toggle(tr("Показывать разрешение медиа", "Show media resolution"), prefs.getBoolean("showMediaResolution", false));
                persist(mediaResolution, "showMediaResolution");
                CheckBox mediaWheel = toggle(tr("Громкость колесом мыши", "Mouse wheel volume control"), prefs.getBoolean("videoVolumeWheel", false));
                persist(mediaWheel, "videoVolumeWheel");
                CheckBox fullscreenSelection = toggle(tr("Выделение медиа в просмотрщике", "Fullscreen media selection"), prefs.getBoolean("fullscreenMediaSelection", false));
                persist(fullscreenSelection, "fullscreenMediaSelection");
                label(tr("Можно переслать до 100 фото и видео, а с расширенным выделением — до 1000.", "Forward up to 100 items, or 1,000 with expanded selection."), false);
                CheckBox mediaExpand = toggle(tr("Расширенный предпросмотр отправки", "Expanded send preview"), prefs.getBoolean("expandMediaSendDialog", false));
                persist(mediaExpand, "expandMediaSendDialog");
                label(tr("Больше места для фото и подписи.", "More room for the photo and caption."), false);
                CheckBox mediaHd = toggle(tr("HD-фото по умолчанию", "HD photos by default"), prefs.getBoolean("sendMediaHighQuality", false));
                persist(mediaHd, "sendMediaHighQuality");
                label(tr("Для видео также выбирается высокое качество. Его можно изменить перед отправкой.", "High quality also applies to videos. You can change it before sending."), false);
                break;
            case GHOST:
                ghostControls(prefs);
                VentryGhost.render(this);
                label(tr("Другие устройства могут показать вашу активность. В секретных чатах и у исчезающих медиа отметки сохраняются.",
                        "Other devices may reveal activity. Secret chats and disappearing media still use receipts."), false);
                int ghostDetails = content.getChildCount();
                label(tr("Отправка сообщения может выдать активность. После отключения режима чат может стать прочитанным.", "Sending a message can reveal activity. Turning this off may mark chats as read."), false);
                label(tr("Последняя активность и время прочтения", "Last seen and read time"), true);
                label(tr("Эта настройка Telegram меняет видимость времени, но не отключает отметки о прочтении.", "This Telegram setting controls timestamps. Read receipts still apply."), false);
                button(tr("Настройки приватности Telegram", "Telegram privacy settings"), () -> {
                    if (!accountValid() || UserConfig.selectedAccount != getCurrentAccount()) return;
                    getContactsController().loadPrivacySettings();
                    org.telegram.ui.PrivacyControlActivity nativePrivacy = new org.telegram.ui.PrivacyControlActivity(org.telegram.messenger.ContactsController.PRIVACY_RULES_TYPE_LASTSEEN);
                    nativePrivacy.setCurrentAccount(getCurrentAccount());
                    presentFragment(nativePrivacy);
                });
                label(tr("Истории", "Stories"), true);
                label(tr("Для скрытого просмотра нужен Telegram Premium. Режим включается отдельно и действует ограниченное время.", "Stealth Mode requires Telegram Premium. It is temporary and must be turned on separately."), false);
                button(tr("Открыть режим историй Telegram", "Open Telegram story stealth mode"), () -> {
                    if (!accountValid() || UserConfig.selectedAccount != getCurrentAccount()
                            || getParentActivity() == null || getUserConfig().getCurrentUser() == null) return;
                    showDialog(new org.telegram.ui.Stories.StealthModeAlert(getParentActivity(), 0,
                            org.telegram.ui.Stories.StealthModeAlert.TYPE_FROM_DIALOGS, getResourceProvider()));
                });
                fold(ghostDetails, "ghost-info", tr("Ограничения и настройки Telegram", "Limits and Telegram settings"));
                break;
            case STREAMER:
                boolean storedStreamerInvalid;
                try {
                    prefs.getBoolean("streamerMode", false);
                    storedStreamerInvalid = false;
                } catch (ClassCastException invalid) {
                    storedStreamerInvalid = true;
                }
                final boolean repairStreamer = storedStreamerInvalid;
                CheckBox streamer = toggle(tr("Режим стримера", "Streamer Mode"), MakuSettings.streamerMode(context, userId));
                if (repairStreamer) label(tr("Повреждена настройка режима стримера. До явного сохранения поддерживаемые данные скрыты. Сохранение заменит только настройку режима стримера.", "Streamer preference is invalid. Supported data stays hidden until you explicitly save. Saving replaces only the streamer preference."), false);
                label(tr("Скрывает личные данные в настройках и списках этого аккаунта. Новые уведомления о сообщениях обезличены, а всплывающие окна отключены, если режим включён у активного аккаунта или у получателя.",
                        "Hides personal details in this account’s settings and lists. New message notifications are masked and popups suppressed if either the active or receiving account has Streamer Mode on."), false);
                label(tr("При смене аккаунта проверьте режим заново. Сообщения, фото, имена на других экранах, звонки и старые уведомления могут остаться видны. Перед трансляцией перезапустите приложение и проверьте экран.",
                        "Check the mode again when switching accounts. Messages, photos, names on other screens, calls and earlier notifications may still be visible. Restart the app and check the screen before sharing."), false);
                TextView streamerPreview = label(streamerPreviewText(prefs, streamer.isChecked()), false);
                streamerPreview.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
                Runnable applyStream = () -> {
                    if (!accountValid()) return;
                    if (UserConfig.selectedAccount != getCurrentAccount() || streamer.getParent() != content) return;
                    boolean changed = repairStreamer || MakuSettings.streamerMode(context, userId) != streamer.isChecked();
                    prefs.edit().putBoolean("streamerMode", streamer.isChecked()).apply();
                    repairPending = false;
                    if (changed) getNotificationsController().showNotifications();
                    if (onSaved != null) onSaved.run();
                };
                streamer.setOnCheckedChangeListener((view, checked) -> {
                    if (!accountValid()) return;
                    if (repairStreamer) repairPending = true;
                    else applyStream.run();
                    streamerPreview.setText(streamerPreviewText(prefs, checked));
                });
                if (repairStreamer) button(tr("Сохранить", "Save"), () -> {
                    applyStream.run();
                    finishFragment();
                });
                break;
            case MENU:
                action(R.drawable.msg_list, tr("Боковое меню", "Side menu"), () -> open(Page.SIDE));
                action(R.drawable.msg_speed, tr("Быстрая панель", "Quick panel"), () -> open(Page.CONTROL));
                label(tr("Быстрые кнопки", "Quick shortcuts"), true);
                shortcuts();
                label(tr("Удерживайте кнопку для замены или перестановки.", "Hold a shortcut to replace it or swap positions."), false);
                VentryChatActions.gestures(this);
                break;
            case CONTEXT:
                VentryPriority.render(this);
                content.setFocusableInTouchMode(true);
                content.requestFocus();
                EditText menuFilter = field(tr("Найти действие", "Find an action"), "", 80);
                menuFilter.setTag("menu-filter");
                menuFilter.setSaveEnabled(false);
                menuFilter.setSingleLine(true);
                menuFilter.setMinLines(1);
                menuFilter.setMinHeight(dp(48));
                menuFilter.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
                menuFilter.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
                CheckBox onlyHidden = toggle(tr("Только скрытые действия", "Hidden actions only"), false);
                onlyHidden.setTag("menu-only-hidden");
                onlyHidden.setSaveEnabled(false);
                TextView emptyMenu = label(tr("Нет подходящих действий", "No matching actions"), false);
                emptyMenu.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
                int menuStart = content.getChildCount();
                label(tr("Скрыть действия в меню сообщения", "Hide message actions"), true).setTag("menu-heading");
                instant("menuHide8",false,"Ответить","Reply");
                instant("menuHide3",false,"Копировать","Copy");
                instant("menuHide2",false,"Переслать","Forward");
                instant("menuHide19012",false,"Переслать без автора","Forward without author");
                instant("menuHide12",false,"Редактировать","Edit");
                instant("menuHide1",false,"Удалить","Delete");
                instant("menuHide13",false,"Закрепить","Pin");
                instant("menuHide14",false,"Открепить","Unpin");
                instant("menuHide4",false,"Сохранить в галерею","Save to gallery");
                instant("menuHide7",false,"Сохранить медиа в галерею","Save media to gallery");
                instant("menuHide10",false,"Сохранить в загрузки или музыку","Save to downloads or music");
                instant("menuHide6",false,"Поделиться","Share");
                instant("menuHide19013",false,"Конвертер валют","Currency converter");
                instant("menuHide19014",false,"Поиск по автору","Search by author");
                instant("menuHide19122",false,"Ответить лично","Reply privately");
                instant("menuHide19123",false,"Выделить сообщение","Select message");
                instant("menuHide22",false,"Копировать ссылку на сообщение","Copy message link");
                instant("menuHide23",false,"Пожаловаться","Report")
                        .setContentDescription(tr("Пожаловаться на сообщение", "Report a message"));
                instant("menuHide27",false,"Просмотреть ответы или ветку","View replies or thread");
                instant("menuHide32",false,"Показать в теме","View in topic");
                label(tr("Скрыть при выделении сообщений","Hide when selecting messages"), true).setTag("menu-heading");
                instant("hideSelectionCopy",false,"Копировать","Copy");
                instant("hideSelectionShare",false,"Поделиться","Share");
                instant("hideSelectionDelete",false,"Удалить","Delete");
                instant("hideSelectionSave",false,"Сохранить","Save");
                instant("hideSelectionStar",false,"Добавить в избранное","Add to favorites");
                instant("hideSelectionEdit",false,"Редактировать","Edit");
                label(tr("Скрыть в меню чата","Hide in chat menu"), true).setTag("menu-heading");
                instant("hideMenuSearch",false,"Поиск","Search");
                instant("hideMenuReport",false,"Жалоба","Report")
                        .setContentDescription(tr("Жалоба на чат", "Report a chat"));
                instant("hideMenuClear",false,"Очистить историю","Clear history");
                instant("hideMenuDelete",false,"Удалить чат или выйти","Delete chat or leave");
                instant("hideMenuBoost",false,"Поддержать группу или канал","Boost group or channel");
                instant("hideMenuDirect",false,"Личные сообщения канала","Channel direct messages");
                instant("hideMenuStories",false,"Архив историй","Story archive");
                instant("hideMenuTodo",false,"Создать список задач во вложениях","Create checklist in attachments");
                label(tr("Скрыть в списке чатов","Hide in chat list"), true).setTag("menu-heading");
                instant("hideMenuRead",false,"Отметить прочитанным или непрочитанным","Mark as read or unread");
                instant("hideMenuFolder",false,"Добавить в папку","Add to folder");
                instant("hideMenuBlock",false,"Заблокировать","Block");
                instant("hideMenuListClear",false,"Очистить историю или кеш","Clear history or cache");
                label(tr("Скрыть в меню редактирования текста","Hide in text editor"), true).setTag("menu-heading");
                instant("format_undo",false,"Отменить","Undo");
                instant("format_redo",false,"Повторить","Redo");
                instant("format_cut",false,"Вырезать","Cut");
                instant("format_copy",false,"Копировать","Copy");
                instant("format_paste",false,"Вставить","Paste");
                instant("format_delete",false,"Удалить выделенный текст","Delete selected text");
                instant("format_selectAll",false,"Выделить всё","Select all");
                label(tr("Форматирование текста","Text formatting"), true).setTag("menu-heading");
                instant("promoteFormattingMenu",false,"Форматирование в начале меню","Formatting at the top");
                label(tr("Скрыть в форматировании","Hide formatting actions"), true).setTag("menu-heading");
                instant("format_quote",false,"Цитата","Quote");
                instant("format_spoiler",false,"Спойлер","Spoiler");
                instant("format_bold",false,"Жирный","Bold");
                instant("format_italic",false,"Курсив","Italic");
                instant("format_strike",false,"Зачёркнутый","Strike");
                instant("format_mono",false,"Моноширинный","Monospace");
                instant("format_underline",false,"Подчёркнутый","Underline");
                instant("format_link",false,"Ссылка","Link");
                instant("format_date",false,"Дата","Date");
                instant("format_regular",false,"Очистить форматирование","Clear formatting");
                VentryMenuGroups.bind(this, prefs, menuStart, jumpTag, jumpTo, menuFilter, onlyHidden, emptyMenu);
                label(tr("В меню сообщения нажмите «Скрытые действия», чтобы разово открыть остальные доступные пункты.","Tap Hidden actions in the message menu to access the remaining available commands once."),false);
                break;
            case NOTICES:
                VentryDelivery.render(this);
                instant("muteButton",false,"Кнопка «Тишина 30 минут»","Show mute for 30 minutes");
                instant("copyButton",false,"Копировать видимый текст уведомления","Copy visible notification text");
                instant("hideReplyButton",false,"Скрыть быстрый ответ","Hide quick reply");
                label(tr("Тишина действует на сообщения всех аккаунтов на этом устройстве. Для защищённых чатов, при блокировке и в режиме стримера копирование недоступно.","Mute applies to chat messages for all accounts here. Copy is unavailable for protected chats, while locked or in streamer mode."),false);
                button(tr("Включить уведомления сейчас","Resume notifications now"),()->{Port120.mute(false);finishFragment();});
                break;
            case RECENT:
                instant("recentReadPostsEnabled",false,"Сохранять историю на устройстве","Save history on device");
                label(tr("До 2000 постов. В новых записях сохраняются ссылки и первые "+RecentReads.PREVIEW_LIMIT+" символов. Защищённые каналы пропускаются.","Up to 2,000 posts. New entries store references and the first "+RecentReads.PREVIEW_LIMIT+" characters. Protected channels are skipped."),false);
                label(tr("Выключение останавливает запись. Старые записи могут содержать больше текста. Их можно оставить до истечения срока или удалить кнопкой «Очистить историю».",
                        "Turning history off stops new entries. Older entries may contain more text. Keep them until expiry or use Clear history to delete them."),false);
                label(tr("Срок хранения. Просроченные записи удаляются при смене срока, запуске приложения и обращении к истории.",
                        "Retention. Expired entries are removed when the period changes, on app startup and when history is used."),false);
                android.widget.RadioGroup period=new android.widget.RadioGroup(context);
                int retention=PortPolicy.hours(prefs.getInt("recentReadPostsRetentionHours",168));
                for (int h:new int[]{24,72,168}) {
                    android.widget.RadioButton item=new android.widget.RadioButton(context);
                    item.setText(h+tr(" ч"," h"));item.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
                    item.setMinHeight(AndroidUtilities.dp(48));item.setChecked(h==retention);period.addView(item);
                    item.setOnClickListener(v->{
                        if(!accountValid() || period.getParent()!=content) return;
                        prefs.edit().putInt("recentReadPostsRetentionHours",h).apply();
                        RecentReads.enforceRetention(userId);
                    });
                }
                content.addView(period);
                button(tr("Открыть историю","Open history"),()->RecentReads.show(this,getCurrentAccount()));
                button(tr("Очистить историю","Clear history"),()->showDialog(new android.app.AlertDialog.Builder(context)
                    .setMessage(tr("Удалить локальную историю прочитанных постов этого аккаунта?","Clear local post history for this account?"))
                    .setNegativeButton(android.R.string.cancel,null).setPositiveButton(android.R.string.ok,(d,w)->{if(accountValid())RecentReads.clear(userId);}).create()));
                break;
            case ABOUT:
                showAbout();
                break;
            case PROFILES: VentryProfiles.render(this); break;
            case CONTROL: VentryControl.render(this); break;
            case STUDIO:
                VentryStudio.render(this, retainedTheme);
                retainedTheme = null;
                break;
            case FOCUS:
                label(tr("Расписание действует только для текущего аккаунта.", "Schedules apply only to the current account."), false);
                VentryFocus.render(this);
                break;
            case VAULT: VentryVault.render(this); break;
            case INSIGHTS: VentryInsights.render(this); break;
            case FEEDS:
                VentryDiscovery.feeds(this);
                VentryChatActions.foldersRow(this);
                action(R.drawable.msg_fave, tr("Любимые чаты и каналы", "Favorite chats and channels"), () -> open(Page.FAVORITES));
                break;
            case FIND:
                VentryDiscovery.find(this);
                action(R.drawable.msg_search, tr("Поиск по чатам и каналам", "Search chats and channels"), () -> open(Page.TOOLS));
                label(tr("Поиск по образцу, активности и типу чата. Очистка требует подтверждения.",
                        "Search by example, activity and chat type. Cleanup requires confirmation."), false);
                break;
            case TRANSLATE: VentryChatActions.translation(this); break;
            case WORKSPACE: VentryDiscovery.render(this); VentryChatActions.render(this); break;
            case SUPPORT: VentrySupport.render(this); break;
            case BACKUP: VentryBackup.render(this); break;
            case DOWNLOADS:
            case DIAGNOSTICS:
            case PERFORMANCE: VentryTools.render(this, page.name()); break;
            case HISTORY: history(); break;
            case CREDITS:
                showCredits();
                break;
        }
        } catch (ClassCastException invalid) {
            // Do not display default values as if they were saved settings, or overwrite bad data.
            content.removeAllViews();
            label(tr("Ошибка типа сохранённых настроек. Данные не изменены.", "Stored settings have an invalid type. Data has not been changed."), true);
        }
        reveal(scroll);
        return fragmentView;
    }
    private LinearLayout tabBar() {
        LinearLayout bar = new LinearLayout(content.getContext());
        bar.setBaselineAligned(false);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(3), dp(3), dp(3), dp(3));
        bar.setBackground(round(surface(), 16, 16));
        content.addView(bar, controlLayout());
        return bar;
    }

    private TextView tab(LinearLayout bar, String name, String id) {
        TextView item = type(name, 14, ink(), true);
        item.setTag("section-tab-" + id);
        item.setGravity(Gravity.CENTER);
        item.setMinHeight(dp(48));
        item.setPadding(dp(3), dp(4), dp(3), dp(4));
        item.setFocusable(true);
        bar.addView(item, new LinearLayout.LayoutParams(0, -2, 1));
        return item;
    }

    private void selectedTab(TextView item, boolean selected) {
        item.setSelected(selected);
        item.setTextColor(selected ? accent() : ink());
        item.setBackground(press(selected ? blend(surface(), accent(), .14f) : Color.TRANSPARENT, 13, 13));
    }

    // Only stateless sections switch by rebinding. Detach diagnostics and discard stale callbacks.
    private void tabs(Page left, String leftText, Page right, String rightText) {
        LinearLayout bar = tabBar();
        for (Page target : new Page[]{left, right}) {
            TextView item = tab(bar, target == left ? leftText : rightText, target.name());
            selectedTab(item, page == target);
            item.setOnClickListener(v -> {
                if (page == target || bar.getParent() != content || !accountValid() || dirty()
                        || getCurrentAccount() != UserConfig.selectedAccount) return;
                feedback(v);
                AndroidUtilities.hideKeyboard(v);
                page = target;
                jumpTag = jumpTo = null;
                actionBar.setTitle(title());
                if (content.getParent() instanceof ScrollView scroll) scroll.scrollTo(0, 0);
                refreshV3();
            });
        }
    }

    // All three panes stay mounted so drafts and validation errors survive switching.
    private void messageTabs(LinearLayout bar, int main, int currency, int spam) {
        int[] offsets = {main, currency, spam, content.getChildCount()};
        String[] names = {tr("Общие", "General"), tr("Валюты", "Currencies"), tr("Антиспам", "Spam")};
        View target = jumpTag == null ? null : content.findViewWithTag(jumpTag);
        if (target == null && jumpTo != null) target = findLabel(content, jumpTo);
        int index = content.indexOfChild(target);
        if (index >= 0) messagePane = index >= spam ? 2 : index >= currency ? 1 : 0;
        int initial = messagePane;
        for (int i = 0; i < names.length; i++) {
            int pane = i;
            TextView item = tab(bar, names[i], "messages-" + i);
            selectedTab(item, pane == initial);
            if (pane != initial) {
                for (int k = offsets[pane]; k < offsets[pane+1]; k++) content.getChildAt(k).setVisibility(View.GONE);
            }
            item.setOnClickListener(v -> {
                if (bar.getParent() != content || !accountValid() || getCurrentAccount() != UserConfig.selectedAccount) return;
                messagePane = pane;
                if (v.isAttachedToWindow()) {
                    AndroidUtilities.hideKeyboard(v);
                    content.requestFocus();
                }
                for (int j = 0; j < names.length; j++) {
                    selectedTab((TextView) bar.getChildAt(j), j == pane);
                    for (int k = offsets[j]; k < offsets[j+1]; k++)
                        content.getChildAt(k).setVisibility(j == pane ? View.VISIBLE : View.GONE);
                }
            });
        }
    }

    private VentryStyle style;
    private boolean motion;
    private String jumpTo, jumpTag;
    private boolean resumed;

    public static MakuSettingsActivity forSection(int account, long id, Runnable saved, String section) {
        return new MakuSettingsActivity(account, id, saved, Page.valueOf(section));
    }
    void openV3(String section) { open(Page.valueOf(section)); }

    void refreshV3State() {
        if (ghostRefresh != null) ghostRefresh.run();
        updateModeLabels();
        if (page == Page.PROFILES || page == Page.CONTROL) refreshV3();
    }

    void refreshV3() {
        if (content == null || !accountValid() || !(content.getParent() instanceof ScrollView scroll)) return;
        int offset = scroll.getScrollY();
        if (page == Page.HOME) retainDrafts();
        boolean jumping = jumpTo != null;
        VentryTools.pause(this);
        stopHiddenObservation();
        hiddenManagerRefresh = null;
        ghostRefresh = null;
        drafts.clear();
        repairPending = false;
        categoryRows.clear();
        groups.clear();
        pins.clear();
        scroll.removeAllViews();
        populate(scroll.getContext(), scroll);
        if (!jumping) scroll.post(() -> scroll.scrollTo(0, offset));
        if (resumed) {
            startHiddenObservation();
            VentryTools.resume(this);
        }
    }

    private boolean amoledActive() {
        return style != null && style.black &&
                (getResourceProvider() != null ? getResourceProvider().isDark() : Theme.isCurrentThemeDark());
    }

    @Override public int getThemedColor(int key) {
        if (amoledActive()) {
            if (key == Theme.key_windowBackgroundGray) return Color.BLACK;
            if (key == Theme.key_windowBackgroundWhite) return 0xff101116;
            if (key == Theme.key_windowBackgroundWhiteBlackText) return 0xfff6f7fa;
            if (key == Theme.key_windowBackgroundWhiteGrayText || key == Theme.key_windowBackgroundWhiteGrayIcon)
                return 0xffb5bac7;
        }
        return super.getThemedColor(key);
    }

    void feedback(View v) {
        if (style != null && style.haptics) v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
    }
    private void animateIcon(ImageView icon) {
        if (!motion) return;
        icon.animate().cancel();
        icon.setScaleX(0.82f);
        icon.setScaleY(0.82f);
        icon.setRotation(-8f);
        icon.animate().scaleX(1f).scaleY(1f).rotation(0).setDuration(VentryStyle.duration(getCurrentAccount(), 225))
            .setInterpolator(new android.view.animation.OvershootInterpolator(1.25f)).start();
    }

    private String shortcutOrder(SharedPreferences prefs) {
        try {
            String value = prefs.getString(VentryShortcuts.KEY, VentryShortcuts.DEFAULT);
            return VentryShortcuts.valid(value) ? value : VentryShortcuts.DEFAULT;
        } catch (ClassCastException invalid) {
            return VentryShortcuts.DEFAULT;
        }
    }

    private void chooseShortcut(FrameLayout container, int index, String[] titles) {
        if (container.getParent() != content || !accountValid() || isPaused() || getParentActivity() == null ||
                getCurrentAccount() != UserConfig.selectedAccount) return;
        SharedPreferences prefs = MakuSettings.prefs(content.getContext(), userId);
        String before = quickAtOpen;
        String[] menu = java.util.Arrays.copyOf(titles, titles.length + 1);
        menu[titles.length] = tr("Вернуть исходные кнопки", "Restore default buttons");
        int selected = VentryShortcuts.Target.valueOf(before.split(",")[index]).ordinal();
        showDialog(new android.app.AlertDialog.Builder(getParentActivity())
                .setTitle(tr("Выберите действие", "Choose a shortcut"))
                .setSingleChoiceItems(menu, selected, (dialog, choice) -> {
                    dialog.dismiss();
                    if (choice < 0 || choice > titles.length || container.getParent() != content || !accountValid()
                            || isPaused() || getCurrentAccount() != UserConfig.selectedAccount
                            || !before.equals(shortcutOrder(prefs))) return;
                    String next = choice == titles.length ? VentryShortcuts.DEFAULT :
                            VentryShortcuts.assign(before, index, VentryShortcuts.Target.values()[choice]);
                    if (!next.equals(before)) {
                        prefs.edit().putString(VentryShortcuts.KEY, next).apply();
                        refreshV3();
                    }
                }).setNegativeButton(android.R.string.cancel, null).create());
    }

    private FrameLayout shortcuts() {
        Context c = content.getContext();
        FrameLayout container = new FrameLayout(c);
        container.setTag("v3-quick");
        LinearLayout row = new LinearLayout(c);
        row.setBackground(round(surface(), 19, 19));
        quickAtOpen = shortcutOrder(MakuSettings.prefs(c, userId));
        String[] order = quickAtOpen.split(",");
        VentryShortcuts.Target[] targets = VentryShortcuts.Target.values();
        int[] icons = new int[targets.length];
        String[] titles = new String[targets.length];
        for (VentryShortcuts.Target target : targets) {
            int id = target.ordinal();
            switch (target) {
                case CONTROL: icons[id] = R.drawable.msg_speed; titles[id] = tr("Панель", "Control"); break;
                case GHOST: icons[id] = R.drawable.msg_stories_myhide; titles[id] = tr("Невидимка", "Ghost"); break;
                case STUDIO: icons[id] = R.drawable.msg_colors; titles[id] = tr("Студия", "Studio"); break;
                case FEED: icons[id] = R.drawable.msg_discussion; titles[id] = tr("Лента", "Feed"); break;
                case ACTIONS: icons[id] = R.drawable.msg_list; titles[id] = tr("Действия", "Actions"); break;
                case FOCUS: icons[id] = R.drawable.msg_notifications; titles[id] = tr("Фокус", "Focus"); break;
                case VAULT: icons[id] = R.drawable.msg_secret; titles[id] = tr("Сейф", "Vault"); break;
                case INSIGHTS: icons[id] = R.drawable.msg_stats; titles[id] = tr("Статистика", "Insights"); break;
                case PROFILES: icons[id] = R.drawable.msg_recent; titles[id] = tr("Режимы", "Modes"); break;
                case DESIGN: icons[id] = R.drawable.msg_customize; titles[id] = tr("Стиль", "Style"); break;
                case DOWNLOADS: icons[id] = R.drawable.msg_download; titles[id] = tr("Загрузки", "Files"); break;
                case UPDATES: icons[id] = R.drawable.msg_retry; titles[id] = tr("Обновления", "Updates"); break;
                case WORKSPACE: icons[id] = R.drawable.msg_discussion; titles[id] = tr("Мои чаты", "Chat tools"); break;
                case BACKUP: icons[id] = R.drawable.msg_saved; titles[id] = tr("Копия", "Backup"); break;
            }
        }
        for (int slot = 0; slot < order.length; slot++) {
            final int index = slot;
            VentryShortcuts.Target destination = VentryShortcuts.Target.valueOf(order[slot]);
            int i = destination.ordinal();
            LinearLayout tile = new LinearLayout(c);
            tile.setTag("shortcut-" + destination.name());
            tile.setGravity(Gravity.CENTER);
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setPadding(dp(1), dp(10), dp(1), dp(10));
            tile.setFocusable(true);
            tile.setBackground(press(Color.TRANSPARENT, 18, 18));
            ImageView icon = symbol(icons[i], accent());
            icon.setBackground(round(blend(surface(), accent(), dark() ? .16f : .08f), 12, 12));
            icon.setPadding(dp(6), dp(6), dp(6), dp(6));
            tile.addView(icon, new LinearLayout.LayoutParams(dp(38), dp(38)));
            TextView title = type(titles[i], 12, ink(), true);
            title.setGravity(Gravity.CENTER);
            title.setMaxLines(2);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            if (android.os.Build.VERSION.SDK_INT >= 26)
                title.setAutoSizeTextTypeUniformWithConfiguration(10, 12, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
            title.setPadding(0, dp(4), 0, 0);
            tile.addView(title);
            tile.setContentDescription(titles[i]);
            tile.setOnLongClickListener(v -> { chooseShortcut(container, index, titles); return true; });
            tile.setAccessibilityDelegate(new View.AccessibilityDelegate() {
                @Override public void onInitializeAccessibilityNodeInfo(View v, android.view.accessibility.AccessibilityNodeInfo node) {
                    super.onInitializeAccessibilityNodeInfo(v, node);
                    node.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(
                            android.view.accessibility.AccessibilityNodeInfo.ACTION_LONG_CLICK,
                            tr("Заменить кнопку", "Change shortcut")));
                }
            });
            tile.setOnClickListener(v -> {
                if (container.getParent() != content || !accountValid() || getCurrentAccount() != UserConfig.selectedAccount) return;
                feedback(v);
                animateIcon(icon);
                if (destination == VentryShortcuts.Target.FEED) VentryFeed.open(this, false);
                else if (destination == VentryShortcuts.Target.ACTIONS) MakuDialogs.actions(this, getCurrentAccount());
                else open(Page.valueOf(destination.name()));
            });
            row.addView(tile, new LinearLayout.LayoutParams(0, -1, 1));
        }
        container.addView(row, new FrameLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(12);
        content.addView(container, lp);
        return container;
    }

    private String menuPath(String tag) {
        if (tag == null || "v33-menu-first".equals(tag) || "menu-only-hidden".equals(tag)) return title(Page.CONTEXT);
        if (tag.startsWith("hideSelection")) return tr("Выделение сообщений", "Message selection");
        if (tag.startsWith("hideMenu")) {
            return switch (tag) {
                case "hideMenuRead", "hideMenuFolder", "hideMenuBlock", "hideMenuListClear" ->
                        tr("Список чатов", "Chat list");
                default -> tr("Меню чата", "Chat menu");
            };
        }
        if (tag.startsWith("format_") || "promoteFormattingMenu".equals(tag)) {
            return switch (tag) {
                case "format_undo", "format_redo", "format_cut", "format_copy", "format_paste", "format_delete", "format_selectAll" ->
                        tr("Редактор текста", "Text editor");
                default -> tr("Форматирование", "Formatting");
            };
        }
        return tr("Меню сообщений", "Message menu");
    }

    private String searchPath(Page section, String tag) {
        String group = switch (section) {
            case GHOST, PROFILES, STREAMER, VAULT, HIDDEN_DIALOGS, MASK_USERS, FULL_USERS, LEGACY_HIDDEN_DIALOGS, PRIVACY -> tr("Приватность", "Privacy");
            case STUDIO, DESIGN, CLEAN, APPEARANCE, LIVE, PROFILE, MENU, SIDE, CONTEXT, CONTROL -> tr("Оформление и меню", "Appearance and menus");
            case MEDIA, DOWNLOADS, BACKUP -> tr("Медиа и данные", "Media and data");
            case PERFORMANCE, DIAGNOSTICS, INSIGHTS, ABOUT, UPDATES, HISTORY, SUPPORT, CREDITS -> tr("Система", "System");
            default -> tr("Чаты и каналы", "Chats and channels");
        };
        String destination = switch (section) {
            case DESIGN, APPEARANCE, CLEAN, LIVE, STUDIO -> {
                int scene = VentryStudio.sceneFor(tag, section == Page.DESIGN || section == Page.LIVE ? 3 : 0);
                String tab = switch (scene) {
                    case 1 -> tr("Диалог", "Chat");
                    case 2 -> tr("Профиль", "Profile");
                    case 3 -> tr("Тема", "Theme");
                    default -> tr("Чаты", "Chats");
                };
                yield "Ventry Studio › " + tab;
            }
            case PROFILES -> title(Page.GHOST) + tr(" › Режимы и таймер", " › Modes and timer");
            case MASK_USERS, FULL_USERS, LEGACY_HIDDEN_DIALOGS -> title(Page.HIDDEN_DIALOGS);
            case SIDE -> title(Page.MENU) + tr(" › Боковое меню", " › Side menu");
            case CONTROL -> title(Page.MENU);
            case CONTEXT -> title(Page.MENU) + " › " + menuPath(tag);
            case FAVORITES -> title(Page.FEEDS);
            case RECENT -> title(Page.FEEDS) + tr(" › Прочитанные", " › Read posts");
            case TOOLS -> title(Page.FIND);
            case FOCUS -> title(Page.NOTICES) + tr(" › Фокус", " › Focus");
            case DIAGNOSTICS -> title(Page.PERFORMANCE) + tr(" › Диагностика", " › Diagnostics");
            case UPDATES, HISTORY, SUPPORT, CREDITS -> title(Page.ABOUT);
            default -> title(section);
        };
        return group + " › " + destination;
    }

    private int searchOptions(SettingsCategorySearch.Query query) {
        LinearLayout list = content.findViewWithTag("v3-search-results");
        list.removeAllViews();
        list.setVisibility(View.GONE);
        if (query.text.length() < 2) return 0;
        for (String[] hit : VentrySearch.ranked(query, ru)) {
            Page section = Page.valueOf(hit[0]);
            TextView label = type("", 16, ink(), true);
            android.text.SpannableStringBuilder text = new android.text.SpannableStringBuilder(hit[3]);
            text.append('\n');
            int start = text.length();
            text.append(searchPath(section, hit[2]));
            text.setSpan(new android.text.style.RelativeSizeSpan(.80f), start, text.length(), 0);
            text.setSpan(new android.text.style.ForegroundColorSpan(muted()), start, text.length(), 0);
            label.setText(text);
            label.setTag("v3-hit-" + (section == Page.CONTEXT && hit[2] != null ? hit[2] : hit[0]));
            label.setFocusable(true);
            label.setMinHeight(dp(52));
            label.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            label.setPaddingRelative(dp(15), dp(12), dp(12), dp(12));
            label.setBackground(press(surface(), 14, 14));
            label.setOnClickListener(v -> {
                if (content == null || content.findViewWithTag("v3-search-results") != list ||
                        v.getParent() != list || !accountValid() || UserConfig.selectedAccount != getCurrentAccount()) return;
                feedback(v);
                openSetting(section.name(), hit[1], hit[2]);
            });
            list.addView(label, controlLayout());
        }
        if (list.getChildCount() != 0) list.setVisibility(View.VISIBLE);
        return list.getChildCount();
    }

    void openSetting(String section, String label, String tag) {
        if (!accountValid() || UserConfig.selectedAccount != getCurrentAccount() || isPaused()) return;
        Page next = Page.valueOf(section);
        if (next == Page.SIDE) {
            MakuDialogs.menu(this, getCurrentAccount(), tag);
            return;
        }
        if (next == Page.LIVE || next == Page.TOOLS || next == Page.FAVORITES) {
            open(next);
            return;
        }
        MakuSettingsActivity dest = forSection(getCurrentAccount(), userId, onSaved, section);
        dest.jumpTo = label;
        dest.jumpTag = tag;
        presentFragment(dest);
    }

    private static View findLabel(View root, String text) {
        if (root.getVisibility() != View.VISIBLE) return null;
        if (root instanceof TextView label && text.contentEquals(label.getText())) return root;
        if (root instanceof ViewGroup parent) {
            for (int i = 0; i < parent.getChildCount(); i++) {
                View found = findLabel(parent.getChildAt(i), text);
                if (found != null) return found;
            }
        }
        return null;
    }

    private void reveal(ScrollView scroll) {
        if (jumpTo == null) return;
        String target = jumpTo, tag = jumpTag;
        LinearLayout form = content;
        if (page == Page.STUDIO) VentryStudio.reveal(this, tag);
        scroll.post(() -> {
            if (content != form || content.getParent() != scroll || !accountValid() || getCurrentAccount() != UserConfig.selectedAccount) return;
            jumpTo = jumpTag = null;
            View tagged = tag == null ? null : content.findViewWithTag(tag);
            View match = tagged == null ? findLabel(content, target) : tagged;
            if (match == null || match.getVisibility() != View.VISIBLE) return;
            android.graphics.Rect bounds = new android.graphics.Rect();
            match.getDrawingRect(bounds);
            scroll.offsetDescendantRectToMyCoords(match, bounds);
            scroll.scrollTo(0, Math.max(0, bounds.top - dp(36)));
            match.setPressed(true);
            match.postDelayed(() -> match.setPressed(false), 850);
            CharSequence description = match.getContentDescription();
            if (description == null || !match.performAccessibilityAction(
                    android.view.accessibility.AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null)) {
                match.announceForAccessibility(description == null ? target : description);
            }
        });
    }

    private void styleOption(SharedPreferences prefs, String key, String ruTitle, String enTitle, boolean defaultValue) {
        CheckBox view = toggle(tr(ruTitle, enTitle), prefs.getBoolean(key, defaultValue));
        view.setTag(key);
        view.setOnCheckedChangeListener((v, checked) -> {
            if (content == null || v.getParent() != content || !accountValid() ||
                    UserConfig.selectedAccount != getCurrentAccount()) return;
            prefs.edit().putBoolean(key, checked).apply();
            style = VentryStyle.read(getCurrentAccount(), prefs);
            // Do not discard a theme draft while changing a live switch.
            if (("v3Amoled".equals(key) || "v3Motion".equals(key) || "v3Glass".equals(key)) && !dirty()) refreshV3();
            if (onSaved != null) onSaved.run();
        });
    }
    void themeOptions(SharedPreferences prefs) {
        label(tr("Применяются сразу", "Applied immediately"), true);
        action(R.drawable.msg_photos, tr("Живые обои", "Live wallpapers"), () -> open(Page.LIVE));
        styleOption(prefs, "v3Amoled", "Чёрный фон AMOLED", "AMOLED black", false);
        styleOption(prefs, "v3Glass", "Матовое стекло", "Frosted glass", true);
        styleOption(prefs, "v3Motion", "Анимация значков", "Animate icons", true);
        styleOption(prefs, "v3Haptics", "Тактильный отклик", "Haptic feedback", true);
        label(tr("В тёмной теме AMOLED затемняет фон, сообщения и панели чатов.",
                "In dark mode, AMOLED darkens backgrounds, messages and chat panels."), false);
    }

    void listOptions(SharedPreferences prefs) {
        label(tr("Применяются сразу", "Applied immediately"), true);
        styleOption(prefs, "v3ChatStyle", "Стиль списка чатов", "Chat list style", true);
        styleOption(prefs, "v21UnreadMark", "Полоска у непрочитанных чатов", "Mark unread chats at the edge", true);
        button(tr("Сетка чатов","Chat grid"),()->MakuDialogs.grid(this,getCurrentAccount()));
        instant("disableNewsFeed",false,"Убрать ленту новостей и команды добавления каналов","Hide the news feed and add-to-feed actions");
        instant("disableReactionNotifications",false,"Скрыть индикаторы непросмотренных реакций","Hide unread reaction indicators");
        CheckBox reactionEffects = toggle(tr("Отключить анимации реакций", "Disable reaction animations"), prefs.getBoolean("disableReactionAnimations", false));
        persist(reactionEffects, "disableReactionAnimations");
        label(tr("Реакции будут отправляться как обычно. Некоторые особые эффекты останутся.", "Reactions still work. Some special effects may remain."), false);
        label(tr("Список чатов", "Chat list"), true);
        styleOption(prefs, "v3CleanStories", "Скрыть истории", "Hide stories", false);
        styleOption(prefs, "v3CleanCompose", "Скрыть кнопку нового чата", "Hide new chat button", false);
        styleOption(prefs, "v3CleanArchive", "Убрать архив из панели", "Remove archive shortcut", false);
        styleOption(prefs, "v3CleanSearch", "Скрыть подсказки поиска", "Hide search hints", false);
        label(tr("Изменения применятся при следующем открытии списка. Чаты и история поиска сохранятся.",
                 "Reopen the list to apply. Your chats and search history are preserved."), false);
    }

    void profileOptions(SharedPreferences prefs) {
        label(tr("Применяются сразу", "Applied immediately"), true);
        styleOption(prefs, "v3ProfileStyle", "Стиль профиля", "Profile style", true);
    }

    void chatThemes() { VentryChatActions.themesRow(this); }

    private void history() {
        VentrySupport.history(this);
        action(R.drawable.msg_openin, tr("Полный список изменений на GitHub", "Full changelog on GitHub"),
                () -> openAboutLink("https://github.com/lolokeksu09/MakuGram-Android/blob/port/026-forward-without-author/CHANGELOG.md"));
        Button more = action(R.drawable.msg_list, tr("Открыть функции из описания", "Explore these features"), this::toggleHistoryLinks);
        more.setTag("history-links");
        int start = content.getChildCount();
        action(R.drawable.msg_discussion, tr("Лента каналов", "Channel feed"), () -> VentryFeed.open(this, false));
        action(R.drawable.msg_search, tr("Медиагалерея", "Media gallery"), () -> VentryFeed.open(this, true));
        action(R.drawable.msg_discussion, tr("Инструменты чатов", "Chat tools"), () -> open(Page.WORKSPACE));
        action(R.drawable.msg_colors, tr("Редактор сообщений", "Message appearance"),
                () -> openSetting("STUDIO", tr("Оформление сообщений", "Message appearance"), "studio-message-editor"));
        action(R.drawable.msg_customize, "Liquid Glass", () -> openSetting("STUDIO", "Liquid Glass", "studio-glass-mode"));
        action(R.drawable.msg_list, tr("Контекстное меню", "Context menu"), () -> open(Page.CONTEXT));
        action(R.drawable.msg_download, tr("Управление кешем", "Manage cache"), () -> open(Page.DOWNLOADS));
        action(R.drawable.msg_recent, tr("Фокус по дням недели", "Focus by weekday"), () -> open(Page.FOCUS));
        action(R.drawable.msg_stats, tr("Время и активность", "Time and activity"), () -> open(Page.INSIGHTS));
        action(R.drawable.msg_saved, tr("Перенос темы и кнопок", "Transfer themes and shortcuts"), () -> open(Page.BACKUP));
        action(R.drawable.msg_list, tr("Панель быстрых действий", "Quick controls"), () -> open(Page.CONTROL));
        action(R.drawable.msg_secret, tr("Блокировка чатов", "Lock chats"), () -> open(Page.VAULT));
        for (int i = start; i < content.getChildCount(); i++) content.getChildAt(i).setVisibility(View.GONE);
    }

    private void toggleHistoryLinks() {
        if (content == null || page != Page.HISTORY || !accountValid() || getCurrentAccount() != UserConfig.selectedAccount) return;
        Button more = content.findViewWithTag("history-links");
        int start = content.indexOfChild(more) + 1;
        if (start == 0 || start >= content.getChildCount()) return;
        boolean showing = content.getChildAt(start).getVisibility() == View.VISIBLE;
        for (int i = start; i < content.getChildCount(); i++) content.getChildAt(i).setVisibility(showing ? View.GONE : View.VISIBLE);
        more.setText(showing ? tr("Открыть функции из описания", "Explore these features")
                : tr("Скрыть список функций", "Hide feature links"));
    }

    private TextView ghostHint(String text) {
        TextView hint = label(text, false);
        hint.setPaddingRelative(dp(12), dp(5), dp(12), dp(12));
        return hint;
    }

    private void ghostControls(SharedPreferences p) {
        CheckBox master = toggle(tr("Полная невидимка", "Full ghost mode"), false);
        ghostHint(tr("Включает все четыре режима ниже. Изменения сохраняются сразу.",
                "Controls the four options below. Changes are saved immediately."));
        CheckBox[] rows = new CheckBox[DesktopOptions.KEYS.length];
        rows[0] = toggle(tr("Не передавать статус «В сети»", "Hide online status"), false);
        rows[1] = toggle(tr("Скрывать прочтение и прослушивание", "Hide read and played receipts"), false);
        ghostHint(tr("В том числе просмотр сообщений с трансляцией геопозиции.", "Includes viewing live location messages."));
        rows[2] = toggle(tr("Скрывать просмотры историй", "Hide story views"), false);
        rows[3] = toggle(tr("Скрывать набор, запись и загрузку", "Hide typing, recording and uploads"), false);
        ghostHint(tr("Также скрывает выбор стикеров и нажатия на интерактивные эмодзи.",
                "Also hides sticker selection and taps on interactive emoji."));
        String typingTitle = tr("Скрывать только набор текста", "Hide typing only");
        CheckBox hideTyping = toggle(typingTitle, false);
        TextView hint = ghostHint("");
        CheckBox shortcut = toggle(tr("Переключатель невидимки в боковом меню", "Ghost mode shortcut in side menu"), false);

        boolean[] updating = {false};
        Runnable refresh = () -> {
            if (!accountValid()) {
                content.removeAllViews();
                label(tr("Аккаунт недоступен", "Account unavailable"), true);
                ghostRefresh = null;
                return;
            }
            updating[0] = true;
            try {
                int mask = DesktopOptions.mask(p);
                VentryGhost.refresh(this);
                master.setChecked(mask == DesktopOptions.ALL);
                for (int i = 0; i < rows.length; i++) rows[i].setChecked((mask & (1 << i)) != 0);
                boolean included = (mask & DesktopOptions.HIDE_ACTIVITY) != 0;
                boolean standalone = DesktopOptions.typingOnly(p, mask);
                hideTyping.setChecked(included || standalone);
                hideTyping.setEnabled(!included);
                hideTyping.setText(included ? tr("Набор текста уже скрыт", "Typing is already hidden") : typingTitle);
                hint.setVisibility(included ? View.VISIBLE : View.GONE);
                if (included) {
                    hint.setText(standalone
                            ? tr("Если выключить опцию выше, набор текста останется скрытым.", "Typing will stay hidden if you turn off the option above.")
                            : tr("После отключения набор текста будет виден, кроме чатов со своим правилом.", "Turning this off reveals typing except in chats with their own protection."));
                }
                shortcut.setChecked(p.getBoolean("ghostShortcut", false));
            } finally {
                updating[0] = false;
            }
        };
        refresh.run();
        ghostRefresh = refresh;
        android.widget.CompoundButton.OnCheckedChangeListener change = (view, checked) -> {
            if (updating[0] || ghostRefresh != refresh) return;
            if (accountValid() && UserConfig.selectedAccount == getCurrentAccount()) {
                int mask = DesktopOptions.mask(p);
                if (view == hideTyping) {
                    if ((mask & DesktopOptions.HIDE_ACTIVITY) == 0) {
                        p.edit().putBoolean("hideTypingStatus", hideTyping.isChecked()).apply();
                    }
                } else if (view == shortcut) {
                    p.edit().putBoolean("ghostShortcut", checked).apply();
                } else if (view == master) {
                    Port120.applyGhost(getCurrentAccount(), userId, p, checked ? DesktopOptions.ALL : 0);
                } else {
                    for (int i = 0; i < rows.length; i++) {
                        if (view != rows[i]) continue;
                        int bit = 1 << i;
                        Port120.applyGhost(getCurrentAccount(), userId, p, checked ? mask | bit : mask & ~bit);
                        break;
                    }
                }
            }
            refresh.run();
        };
        master.setOnCheckedChangeListener(change);
        for (CheckBox row : rows) row.setOnCheckedChangeListener(change);
        hideTyping.setOnCheckedChangeListener(change);
        shortcut.setOnCheckedChangeListener(change);
    }

    private void persist(CheckBox option, String key) {
        option.setTag(key);
        option.setOnCheckedChangeListener((view, checked) -> {
            if (!accountValid() || UserConfig.selectedAccount != getCurrentAccount()
                    || content == null || view.getParent() != content) return;
            MakuSettings.prefs(content.getContext(), userId).edit().putBoolean(key, checked).apply();
            if (onSaved != null && page == Page.PRIVACY) onSaved.run();
        });
    }

    private CheckBox instant(String key,boolean fallback,String ruText,String enText) {
        SharedPreferences p=MakuSettings.prefs(content.getContext(),userId);
        CheckBox option=toggle(tr(ruText,enText),p.getBoolean(key,fallback));
        persist(option, key);
        return option;
    }

    private void showAbout() {
        brand(tr("Версия ", "Version ") + VentryRelease.VERSION);
        label(tr("Неофициальный клиент Telegram для Android.", "Unofficial Telegram client for Android."), false);
        updateControls();
        action(R.drawable.msg_recent, tr("Что нового", "What’s new"), () -> open(Page.HISTORY)).setTag("about-history");
        label(tr("О проекте", "Project"), true);
        action(R.drawable.msg_openin, tr("Конфиденциальность", "Privacy"), () -> openAboutLink("https://github.com/lolokeksu09/MakuGram-Android/blob/port/026-forward-without-author/docs/PRIVACY.md"));
        action(R.drawable.msg_discussion, tr("Помощь и обратная связь", "Help and feedback"), () -> open(Page.SUPPORT));
        action(R.drawable.msg_info, tr("Лицензии и исходный код", "Licenses and source code"), () -> open(Page.CREDITS));
    }

    void openIssues() {
        openAboutLink("https://github.com/lolokeksu09/MakuGram-Android/issues/new");
    }

    void updateCheckLabel() {
        if (page != Page.ABOUT || content == null || !accountValid()) return;
        TextView status = content.findViewWithTag("checked-at");
        if (status == null) return;
        SharedPreferences p = MakuSettings.prefs(content.getContext(), userId);
        long when = p.getLong(p.getBoolean("v20Beta", false) ? "updateCheckBetaSuccess" : "updateCheckSuccess", 0);
        String date = when > 0 ? new java.text.SimpleDateFormat("d MMM yyyy, HH:mm",
                ru ? new java.util.Locale("ru") : java.util.Locale.ENGLISH).format(new java.util.Date(when)) : tr("ещё не проверяли", "not checked yet");
        status.setText(tr("Последняя успешная проверка GitHub · ", "Last successful GitHub check · ") + date);
    }

    private void updateControls() {
        action(R.drawable.msg_retry, tr("Проверить обновления", "Check for updates"), () -> PortUpdater.check(this,true))
                .setTag("ventry-check-updates");
        action(R.drawable.msg_download, tr("Обновить из файла", "Update from file"), () -> PortUpdater.pick(this))
                .setTag("update-local");
        action(R.drawable.msg_openin, tr("Открыть форум 4PDA", "Open the 4PDA forum"), () -> openAboutLink("https://4pda.to/forum/"))
                .setTag("update-forum");
        label(tr("Для обновления с 4PDA выберите скачанный APK. Перед установкой приложение проверит версию и подпись.",
                "For updates from 4PDA, select the downloaded APK. Its signature and version are checked before installation."), false);
        label("GitHub Releases", true);
        instant("autoUpdate", false, "Проверять раз в сутки", "Check daily");
        CheckBox beta = instant("v20Beta", false, "Бета-версии", "Beta releases");
        beta.setOnClickListener(v -> { feedback(v); updateCheckLabel(); });
        label("", false).setTag("checked-at");
        updateCheckLabel();
        label(tr("Проверка GitHub не видит файлы форума. Загрузка и установка требуют подтверждения.",
                "GitHub checks do not include forum files. Downloads and installation need confirmation."), false);
    }

    private void showCredits() {
        label(tr("Лицензия", "License"), true);
        action(R.drawable.msg_openin, "GNU GPL v3", () -> openAboutLink("https://www.gnu.org/licenses/gpl-3.0.html"));
        label(tr("Исходный код", "Source code"), true);
        action(R.drawable.ventry_glyph, "VentryGram", () -> openAboutLink("https://github.com/lolokeksu09/MakuGram-Android/tree/" + VentrySource.REVISION));
        action(R.drawable.msg_openin, "Telegram Android", () -> openAboutLink("https://github.com/TelegramMessenger/Telegram-Android/tree/6121048fa20114a8a44534ffad0758a5587be63d"));
    }

    private void openAboutLink(String url) {
        if ((page != Page.ABOUT && page != Page.CREDITS && page != Page.SUPPORT && page != Page.HISTORY) || !accountValid() || isPaused() || getParentActivity() == null) return;
        try {
            android.content.Intent intent = new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url));
            intent.addCategory(android.content.Intent.CATEGORY_BROWSABLE);
            getParentActivity().startActivity(intent);
        } catch (android.content.ActivityNotFoundException | SecurityException e) {
            android.widget.Toast.makeText(getParentActivity(), tr("Не удалось открыть ссылку", "Unable to open link"), android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    private void hiddenManager(HiddenUsers.Mode mode) {
        Context context = content.getContext();
        CheckBox enabled = toggle(tr("Включено", "Enabled"), false);
        enabled.setOnCheckedChangeListener((v, checked) -> {
            if (accountValid() && !syncingHiddenToggle && !MakuSettings.streamerMode(context, userId)) MakuSettings.setHiddenUsersEnabled(context, userId, mode, checked);
        });
        label(tr("Введите @username или ID пользователя. Изменения сохраняются сразу.", "Enter a username or user ID. Changes are saved automatically."), false);
        EditText identifier = field("@username / ID", "", 64);
        identifier.setSaveEnabled(false);
        // Keep the add control above the list, as in Desktop.
        final Runnable[] refreshRef = new Runnable[1];
        button(tr("Добавить", "Add"), () -> editHiddenEntry(context, mode, identifier, true, refreshRef[0]));
        identifier.setSingleLine(true);
        identifier.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        identifier.setOnEditorActionListener((v, action, event) -> {
            if (action != android.view.inputmethod.EditorInfo.IME_ACTION_DONE || refreshRef[0] == null) return false;
            editHiddenEntry(context, mode, identifier, true, refreshRef[0]);
            return true;
        });
        EditText search = field(tr("Имя, @username, ID — можно вместе", "Name, @username, ID — combine terms"), "", 64);
        search.setSingleLine(true);
        search.setSaveEnabled(false);
        final HiddenUsers.Sort[] sort = {HiddenUsers.Sort.INSERTION};
        Button sortButton = new Button(context);
        sortButton.setAllCaps(false);
        sortButton.setText(hiddenSortLabel(sort[0]));
        content.addView(sortButton, new LinearLayout.LayoutParams(-1, -2));
        label(tr("Для проверки Telegram получит только выбранное имя пользователя.", "Only the selected username is sent to Telegram for verification."), false);
        TextView lookupStatus = label("", false);
        lookupStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        TextView count = label("", false);
        LinearLayout cards = new LinearLayout(context);
        cards.setOrientation(LinearLayout.VERTICAL);
        content.addView(cards, new LinearLayout.LayoutParams(-1, -2));
        final int pageSize = 30;
        final int[] page = {0};
        Button previous = new Button(context), next = new Button(context);
        previous.setAllCaps(false);
        next.setAllCaps(false);
        previous.setText(tr("Назад", "Previous"));
        next.setText(tr("Далее", "Next"));
        LinearLayout pagination = new LinearLayout(context);
        pagination.addView(previous, new LinearLayout.LayoutParams(0, -2, 1));
        pagination.addView(next, new LinearLayout.LayoutParams(0, -2, 1));
        content.addView(pagination, new LinearLayout.LayoutParams(-1, -2));
        refreshRef[0] = () -> {
            if (!accountValid() || MakuSettings.streamerMode(context, userId)) {
                cancelHiddenLookup();
                lookupStatus.setText("");
                cards.removeAllViews();
                enabled.setEnabled(false);
                sortButton.setEnabled(false);
                if (identifier.length() != 0) identifier.setText("");
                if (search.length() != 0) search.setText("");
                identifier.setEnabled(false);
                search.setEnabled(false);
                count.setText(accountValid() ? tr("Список скрыт в режиме стримера. Отключите режим для управления.", "List hidden in Streamer Mode. Disable the mode to manage it.") : tr("Аккаунт недоступен", "Account unavailable"));
                previous.setEnabled(false);
                next.setEnabled(false);
                return;
            }
            cards.removeAllViews();
            enabled.setEnabled(true);
            identifier.setEnabled(true);
            search.setEnabled(true);
            sortButton.setEnabled(true);
            try {
                syncingHiddenToggle = true;
                try {
                    enabled.setChecked(MakuSettings.hiddenUsersEnabled(context, userId, mode));
                } finally {
                    syncingHiddenToggle = false;
                }
                HiddenUsers list = MakuSettings.hiddenUsers(context, userId, mode);
                if (hiddenLookup != null && !hiddenCardAvailable(context, hiddenLookup.mode, hiddenLookup.key, hiddenLookup.addedAt)) cancelHiddenLookup();
                lookupStatus.setText(hiddenLookupStatus);
                java.util.List<String> keys = list.sortedKeys(search.getText().toString(), sort[0], key -> {
                    org.telegram.tlgen.TLGen_User user = cachedHiddenUser(key);
                    if (user == null) return "";
                    return hiddenCardName(user) + " " + hiddenCardUsername(user) + " " + user.id;
                });
                int pages = Math.max(1, (keys.size() + pageSize - 1) / pageSize);
                page[0] = Math.min(Math.max(0, page[0]), pages - 1);
                int start = page[0] * pageSize, end = Math.min(start + pageSize, keys.size());
                count.setText(tr("Показано: ", "Showing: ") + keys.size() + " / " + list.entries().size() + " · " + (page[0] + 1) + "/" + pages);
                previous.setEnabled(page[0] > 0);
                next.setEnabled(page[0] + 1 < pages);
                if (keys.isEmpty()) {
                    TextView empty = new TextView(context);
                    empty.setText(list.entries().isEmpty() ? tr("Список пуст", "List is empty") : tr("Ничего не найдено", "No matches"));
                    empty.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText));
                    empty.setPadding(0, AndroidUtilities.dp(12), 0, AndroidUtilities.dp(12));
                    cards.addView(empty);
                }
                java.text.DateFormat format = java.text.DateFormat.getDateInstance();
                for (int i = start; i < end; i++) {
                    final String key = keys.get(i);
                    long addedAt = list.entries().get(key);
                    String added = addedAt <= Long.MAX_VALUE / 1000L
                            ? format.format(new java.util.Date(addedAt * 1000L))
                            : tr("Неизвестная дата", "Unknown date");
                    addHiddenCard(cards, key, addedAt, added, mode, refreshRef[0]);
                }
            } catch (IllegalArgumentException | ClassCastException invalid) {
                cancelHiddenLookup();
                lookupStatus.setText("");
                enabled.setEnabled(false);
                count.setText(tr("Ошибка сохранённого списка. Скрытие этого режима недоступно; записи не удалены.", "Stored list is invalid. Hiding for this mode is unavailable; entries have not been deleted."));
                previous.setEnabled(false);
                next.setEnabled(false);
            }
        };
        sortButton.setOnClickListener(v -> {
            if (!accountValid() || MakuSettings.streamerMode(context, userId) || getParentActivity() == null) return;
            final HiddenUsers.Sort[] choices = HiddenUsers.Sort.values();
            CharSequence[] labels = new CharSequence[choices.length];
            for (int i = 0; i < choices.length; i++) labels[i] = hiddenSortLabel(choices[i]);
            showDialog(new org.telegram.ui.ActionBar.AlertDialog.Builder(getParentActivity(), getResourceProvider())
                    .setTitle(tr("Сортировка", "Sort"))
                    .setItems(labels, (dialog, which) -> {
                        if (!accountValid() || MakuSettings.streamerMode(context, userId)) return;
                        sort[0] = choices[which];
                        sortButton.setText(hiddenSortLabel(sort[0]));
                        page[0] = 0;
                        refreshRef[0].run();
                    }).create());
        });
        previous.setOnClickListener(v -> { page[0]--; refreshRef[0].run(); });
        next.setOnClickListener(v -> { page[0]++; refreshRef[0].run(); });
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                page[0] = 0;
                refreshRef[0].run();
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        hiddenManagerRefresh = refreshRef[0];
        refreshRef[0].run();
        if (!isPaused()) startHiddenObservation();
    }

    private void cancelHiddenLookup() {
        HiddenLookup old = hiddenLookup;
        hiddenLookup = null;
        hiddenLookupStatus = "";
        if (old != null && old.requestId != 0) getConnectionsManager().cancelRequest(old.requestId, true);
    }

    private static boolean hiddenUsernameMatches(org.telegram.tlgen.TLGen_User user, String key) {
        if (user == null || user.id <= 0 || !key.startsWith("@")) return false;
        String username = key.substring(1);
        if (user.username != null && username.equalsIgnoreCase(user.username)) return true;
        if (user.usernames != null) {
            for (org.telegram.tlgen.TLGen_Username alias : user.usernames) {
                if (alias != null && alias.active && username.equalsIgnoreCase(alias.username)) return true;
            }
        }
        return false;
    }

    private void resolveHiddenUsername(Context context, HiddenUsers.Mode mode, String key, long addedAt, Runnable refresh) {
        if (isPaused() || observedHiddenPrefs == null || hiddenLookup != null || !key.startsWith("@")
                || !hiddenCardAvailable(context, mode, key, addedAt)) return;
        final HiddenLookup lookup = new HiddenLookup(mode, key, addedAt);
        hiddenLookup = lookup;
        hiddenLookupStatus = tr("Загрузка профиля…", "Loading profile…");
        refresh.run();
        if (hiddenLookup != lookup) return;
        org.telegram.tlgen.TLMethod_contacts_resolveUsername request = new org.telegram.tlgen.TLMethod_contacts_resolveUsername();
        request.username = key.substring(1);
        lookup.requestId = getConnectionsManager().sendRequest(request, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            if (hiddenLookup != lookup) return;
            hiddenLookup = null;
            if (isPaused() || observedHiddenPrefs == null || !hiddenCardAvailable(context, mode, key, addedAt)) {
                hiddenLookupStatus = "";
                if (!isPaused() && hiddenManagerRefresh != null) hiddenManagerRefresh.run();
                return;
            }
            org.telegram.tlgen.TLGen_User resolved = null;
            if (error == null && response instanceof org.telegram.tlgen.TLGen_contacts_ResolvedPeer) {
                org.telegram.tlgen.TLGen_contacts_ResolvedPeer result = (org.telegram.tlgen.TLGen_contacts_ResolvedPeer) response;
                if (result.peer instanceof org.telegram.tlgen.TLGen_Peer_peerUser && result.users != null) {
                    for (org.telegram.tlgen.TLGen_User candidate : result.users) {
                        if (candidate != null && candidate.id == result.peer.user_id && candidate.id != userId
                                && hiddenUsernameMatches(candidate, key)) {
                            resolved = candidate;
                            break;
                        }
                    }
                }
            }
            if (resolved != null) {
                getMessagesController().putUser(resolved, false);
                hiddenLookupStatus = tr("Профиль обновлён", "Profile updated");
            } else {
                hiddenLookupStatus = error != null && error.text != null && error.text.startsWith("FLOOD_WAIT")
                        ? tr("Telegram ограничил запросы. Повторите позже.", "Telegram rate limited the request. Try later.")
                        : tr("Не удалось подтвердить профиль пользователя. Запись сохранена.", "Could not verify the user profile. The entry was retained.");
            }
            refresh.run();
        }));
        getConnectionsManager().bindRequestToGuid(lookup.requestId, getClassGuid());
    }

    private org.telegram.tlgen.TLGen_User cachedHiddenUser(String key) {
        org.telegram.messenger.MessagesController controller = org.telegram.messenger.MessagesController.getInstance(getCurrentAccount());
        if (!key.startsWith("@")) return controller.getUser(Long.parseLong(key));
        org.telegram.tlgen.TLGen_User user = controller.getUser(key.substring(1));
        return hiddenUsernameMatches(user, key) && user.id != userId ? user : null;
    }

    private static String hiddenCardName(org.telegram.tlgen.TLGen_User user) {
        return ((user.first_name == null ? "" : user.first_name) + " " + (user.last_name == null ? "" : user.last_name)).trim();
    }

    private static String hiddenCardUsername(org.telegram.tlgen.TLGen_User user) {
        String name = org.telegram.messenger.UserObject.getPublicUsername(user);
        return name == null || name.isEmpty() ? "" : "@" + name;
    }

    private String hiddenSortLabel(HiddenUsers.Sort sort) {
        switch (sort) {
            case NEWEST: return tr("Сначала новые", "Newest first");
            case OLDEST: return tr("Сначала старые", "Oldest first");
            case NAME: return tr("По имени / ID", "By name / ID");
            default: return tr("Порядок добавления", "Insertion order");
        }
    }

    private boolean hiddenCardAvailable(Context context, HiddenUsers.Mode mode, String key, long addedAt) {
        if (!accountValid() || MakuSettings.streamerMode(context, userId)) return false;
        try {
            Long current = MakuSettings.hiddenUsers(context, userId, mode).entries().get(key);
            return current != null && current.longValue() == addedAt;
        } catch (IllegalArgumentException | ClassCastException invalid) {
            return false;
        }
    }

    private void confirmHiddenRemoval(Context context, HiddenUsers.Mode mode, String key, long addedAt, Runnable refresh) {
        if (!hiddenCardAvailable(context, mode, key, addedAt) || getParentActivity() == null) {
            refresh.run();
            return;
        }
        showDialog(new org.telegram.ui.ActionBar.AlertDialog.Builder(getParentActivity(), getResourceProvider())
                .setTitle(tr("Убрать из списка?", "Remove from list?"))
                .setMessage(tr("Пользователь снова может отображаться в этом режиме. Сообщения и данные Telegram не удаляются.", "The user may become visible in this mode again. Telegram messages and data will not be deleted."))
                .setNegativeButton(tr("Отмена", "Cancel"), null)
                .setPositiveButton(tr("Убрать", "Remove"), (dialog, which) -> {
                    if (!accountValid() || MakuSettings.streamerMode(context, userId)) return;
                    try {
                        if (!MakuSettings.removeHiddenUserIfUnchanged(context, userId, mode, key, addedAt)) {
                            android.widget.Toast.makeText(context, tr("Запись изменилась. Обновите список.", "Entry changed. Refresh the list."), android.widget.Toast.LENGTH_SHORT).show();
                        }
                    } catch (IllegalArgumentException | ClassCastException invalid) {
                        android.widget.Toast.makeText(context, tr("Не удалось изменить список", "Could not edit list"), android.widget.Toast.LENGTH_SHORT).show();
                    }
                    refresh.run();
                }).create());
    }

    private void showHiddenCardActions(Context context, HiddenUsers.Mode mode, String key, long addedAt, Runnable refresh) {
        if (!hiddenCardAvailable(context, mode, key, addedAt) || getParentActivity() == null) {
            refresh.run();
            return;
        }
        CharSequence[] actions = key.startsWith("@")
                ? new CharSequence[]{tr("Копировать сохранённый ID / username", "Copy stored ID / username"),
                    tr("Убрать из списка", "Remove from list"), tr("Проверить профиль через Telegram", "Check profile via Telegram")}
                : new CharSequence[]{tr("Копировать сохранённый ID / username", "Copy stored ID / username"),
                    tr("Убрать из списка", "Remove from list")};
        showDialog(new org.telegram.ui.ActionBar.AlertDialog.Builder(getParentActivity(), getResourceProvider())
                .setTitle(tr("Действия", "Actions"))
                .setItems(actions, (dialog, which) -> {
                    if (!hiddenCardAvailable(context, mode, key, addedAt)) {
                        refresh.run();
                        return;
                    }
                    if (which == 0) AndroidUtilities.addToClipboard(key);
                    else if (which == 1) AndroidUtilities.runOnUIThread(() -> confirmHiddenRemoval(context, mode, key, addedAt, refresh));
                    else if (which == 2 && key.startsWith("@")) resolveHiddenUsername(context, mode, key, addedAt, refresh);
                }).create());
    }

    private void addHiddenCard(LinearLayout cards, String key, long addedAt, String added, HiddenUsers.Mode mode, Runnable refresh) {
        Context context = cards.getContext();
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(8), AndroidUtilities.dp(8), AndroidUtilities.dp(8));
        android.graphics.drawable.GradientDrawable background = new android.graphics.drawable.GradientDrawable();
        background.setColor(getThemedColor(Theme.key_windowBackgroundWhite));
        background.setCornerRadius(AndroidUtilities.dp(12));
        background.setStroke(AndroidUtilities.dp(1), getThemedColor(Theme.key_windowBackgroundWhiteGrayIcon));
        row.setBackground(background);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
        rowParams.bottomMargin = AndroidUtilities.dp(8);
        cards.addView(row, rowParams);
        org.telegram.tlgen.TLGen_User user = cachedHiddenUser(key);
        org.telegram.ui.Components.AvatarDrawable placeholder = new org.telegram.ui.Components.AvatarDrawable();
        org.telegram.ui.Components.BackupImageView avatar = new org.telegram.ui.Components.BackupImageView(context);
        avatar.getImageReceiver().setCurrentAccount(getCurrentAccount());
        avatar.setRoundRadius(AndroidUtilities.dp(21));
        avatar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        if (user != null) {
            placeholder.setInfo(getCurrentAccount(), user);
            avatar.setForUserOrChat(user, placeholder);
        } else {
            String seed = key.startsWith("@") ? key.substring(1) : key;
            placeholder.setInfo((long) key.hashCode(), seed, null);
            avatar.setImageDrawable(placeholder);
        }
        LinearLayout.LayoutParams avatarParams = new LinearLayout.LayoutParams(AndroidUtilities.dp(42), AndroidUtilities.dp(42));
        avatarParams.setMarginEnd(AndroidUtilities.dp(12));
        row.addView(avatar, avatarParams);

        LinearLayout words = new LinearLayout(context);
        words.setOrientation(LinearLayout.VERTICAL);
        row.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
        String titleText = key;
        if (user != null) {
            String name = hiddenCardName(user);
            String username = hiddenCardUsername(user);
            if (!name.isEmpty()) titleText = name + (username.isEmpty() ? "" : " (" + username + ")");
            else if (!username.isEmpty()) titleText = username;
        }
        TextView title = new TextView(context);
        title.setText(titleText);
        title.setTextSize(16);
        title.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
        words.addView(title);
        TextView details = new TextView(context);
        String identity = user != null ? "ID: " + user.id + (key.equals(Long.toString(user.id)) ? "" : " · " + key) : (key.startsWith("@") ? key : "ID: " + key);
        details.setText(identity + "\n" + tr("Добавлено: ", "Added: ") + added);
        details.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText));
        words.addView(details);
        if (user == null) {
            TextView unresolved = new TextView(context);
            unresolved.setText(key.startsWith("@")
                    ? tr("Проверьте username через меню карточки", "Check username via card menu")
                    : tr("Нет данных в локальном кеше", "No local profile data"));
            unresolved.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText));
            words.addView(unresolved);
        }
        Button actions = new Button(context);
        actions.setAllCaps(false);
        actions.setText("⋮");
        actions.setContentDescription(tr("Действия: ", "Actions: ") + key);
        actions.setOnClickListener(v -> showHiddenCardActions(context, mode, key, addedAt, refresh));
        row.setOnLongClickListener(v -> {
            showHiddenCardActions(context, mode, key, addedAt, refresh);
            return true;
        });
        row.addView(actions, new LinearLayout.LayoutParams(AndroidUtilities.dp(48), -2));
    }

    private void editHiddenEntry(Context context, HiddenUsers.Mode mode, EditText identifier, boolean add, Runnable refresh) {
        if (!accountValid() || MakuSettings.streamerMode(context, userId)) return;
        try {
            MakuSettings.editHiddenUser(context, userId, mode, identifier.getText().toString(), add);
            identifier.setError(null);
            identifier.setText("");
            refresh.run();
        } catch (IllegalArgumentException error) {
            identifier.setError(tr("Недопустимый ID, username, лимит или повреждённый сохранённый список", "Invalid ID, username, list limit or damaged stored list"));
        }
    }
    private String filterDraftError(SpamFilter.DraftError error) {
        switch (error) {
            case RAW_INPUT_TOO_LONG:
                return tr("Список правил слишком длинный.", "The rule list is too long.");
            case RULE_TOO_LONG:
                return tr("Сократите правило до 256 символов.", "Shorten the rule to 256 characters.");
            case TOO_MANY_RULES:
                return tr("Допускается не более 256 правил.", "At most 256 rules are allowed.");
            default:
                return tr("Недопустимые правила.", "Invalid rules.");
        }
    }
    private String streamerPreviewText(SharedPreferences prefs, boolean streamer) {
        boolean configuredPhoneHidden;
        boolean configuredProfileVisible;
        try { configuredPhoneHidden = prefs.getBoolean("hidePhoneNumberInSettings", false); }
        catch (ClassCastException invalid) { configuredPhoneHidden = true; }
        try { configuredProfileVisible = prefs.getBoolean("showProfileDetails", true); }
        catch (ClassCastException invalid) { configuredProfileVisible = false; }
        int visibility = PrivacyPolicy.effectiveLocalVisibility(
                configuredPhoneHidden, configuredProfileVisible, streamer);
        boolean phoneHidden = (visibility & PrivacyPolicy.PHONE_HEADER_HIDDEN) != 0;
        boolean profileIdVisible = (visibility & PrivacyPolicy.PROFILE_ID_VISIBLE) != 0;
        return tr("Выбранные настройки", "Selected settings") + "\n"
                + tr("Истории · ", "Stories · ")
                + (streamer ? tr("скрыты", "hidden") : tr("по настройке профиля", "profile preference")) + "\n"
                + tr("Номер в настройках · ", "Number in settings · ")
                + (phoneHidden ? tr("скрыт", "hidden") : tr("виден", "visible")) + "\n"
                + tr("ID профиля · ", "Profile ID · ")
                + (profileIdVisible ? tr("виден", "visible") : tr("скрыт", "hidden")) + "\n"
                + tr("Телефон в профиле · ", "Phone in profile · ")
                + (streamer ? tr("скрыт", "hidden") : tr("по настройкам Telegram", "as in Telegram")) + "\n"
                + tr("Фото в списках · ", "Photos in lists · ")
                + (streamer ? tr("скрыты", "hidden") : tr("как в Telegram", "as in Telegram"));
    }
    private String title() { return title(page); }

    private String title(Page section) {
        switch (section) {
            case MESSAGES: return tr("Сообщения", "Messages");
            case MODERATION: return tr("Модерация чатов", "Chat Moderation");
            case PRIVACY: return tr("Номер и блокировки", "Phone and blocks");
            case PROFILE: return tr("Профиль и истории", "Profile and stories");
            case HIDDEN_DIALOGS: return tr("Скрытые пользователи", "Hidden users");
            case MASK_USERS: return tr("Скрытые пользователи", "Hidden users");
            case FULL_USERS: return tr("Полностью скрытые", "Fully hidden users");
            case LEGACY_HIDDEN_DIALOGS: return tr("Фильтр диалогов", "Dialog filter");
            case APPEARANCE: return tr("Внешний вид", "Appearance");
            case MEDIA: return tr("Медиа и галерея", "Media and gallery");
            case GHOST: return tr("Невидимка и таймер", "Ghost and timer");
            case STREAMER: return tr("Режим стримера", "Streamer Mode");
            case LIVE: return tr("Живые обои", "Live wallpapers");
            case FAVORITES: return tr("Любимые каналы и чаты", "Favorite channels and chats");
            case SIDE: return tr("Боковое меню", "Side menu");
            case CONTEXT: return tr("Меню и жесты", "Menus and gestures");
            case RECENT: return tr("Ленты и папки", "Feeds and folders");
            case NOTICES: return tr("Уведомления и фокус", "Notifications and focus");
            case TOOLS: return tr("Поиск переписок, постов и каналов", "Search chats, posts and channels");
            case ABOUT: return tr("О приложении", "About");
            case PROFILES: return tr("Невидимка и таймер", "Ghost and timer");
            case CONTROL: return tr("Быстрая панель", "Quick panel");
            case STUDIO: return "Ventry Studio";
            case FOCUS: return tr("Уведомления и фокус", "Notifications and focus");
            case VAULT: return tr("Защита чатов", "Chat protection");
            case INSIGHTS: return tr("Статистика", "Statistics");
            case WORKSPACE: return tr("Инструменты чатов", "Chat tools");
            case SUPPORT: return tr("Помощь и обратная связь", "Help and feedback");
            case DESIGN: return tr("Стиль VentryGram", "VentryGram style");
            case CLEAN: return tr("Элементы интерфейса", "Interface elements");
            case BACKUP: return tr("Копии и профили", "Backups and profiles");
            case DOWNLOADS: return tr("Загрузки и кеш", "Downloads and cache");
            case DIAGNOSTICS: return tr("Производительность", "Performance");
            case PERFORMANCE: return tr("Производительность", "Performance");
            case UPDATES: return tr("Обновления", "Updates");
            case CREDITS: return tr("Лицензии и исходный код", "Licenses and source code");
            case MENU: return tr("Меню и жесты", "Menus and gestures");
            case TRANSLATE: return tr("Перевод", "Translation");
            case FEEDS: return tr("Ленты и папки", "Feeds and folders");
            case FIND: return tr("Поиск и очистка", "Search and cleanup");
            case HISTORY: return tr("История версий", "Version history");
            default: return tr("Настройки клиента", "Client settings");
        }
    }
    private static int dp(int value) { return AndroidUtilities.dp(value); }
    private int surface() { return VentryStyle.surface(getCurrentAccount(), getThemedColor(Theme.key_windowBackgroundWhite)); }
    private int ink() { return VentryStyle.text(getCurrentAccount(), getThemedColor(Theme.key_windowBackgroundWhiteBlackText)); }
    private int blend(int base, int tint, float proportion) {
        return android.graphics.Color.rgb(
                Math.round(Color.red(base) + (Color.red(tint) - Color.red(base)) * proportion),
                Math.round(Color.green(base) + (Color.green(tint) - Color.green(base)) * proportion),
                Math.round(Color.blue(base) + (Color.blue(tint) - Color.blue(base)) * proportion));
    }
    private int muted() { return VentryStyle.muted(getCurrentAccount(), blend(surface(), ink(), 0.65f)); }
    private boolean dark() { return Color.green(surface()) < 128; }
    LinearLayout v20Content() { return content; }
    int accent() { return VentryStyle.accent(getCurrentAccount(), dark()); }

    private GradientDrawable round(int color, int top, int bottom) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        float t = dp(top >= 14 && top != 18 ? VentryStyle.radius(getCurrentAccount(), top) : top);
        float b = dp(bottom >= 14 && bottom != 18 ? VentryStyle.radius(getCurrentAccount(), bottom) : bottom);
        shape.setCornerRadii(new float[]{t, t, t, t, b, b, b, b});
        return shape;
    }
    private RippleDrawable press(int color, int top, int bottom) {
        return new RippleDrawable(ColorStateList.valueOf(0x244d7aff), round(color, top, bottom),
                round(Color.WHITE, top, bottom));
    }

    private ImageView symbol(int icon, int color) {
        ImageView v = new ImageView(content.getContext());
        v.setImageResource(icon);
        v.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        v.setColorFilter(color);
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return v;
    }
    private TextView type(String text, int size, int color, boolean medium) {
        TextView v = new TextView(content.getContext());
        v.setText(text);
        v.setTextSize(size);
        v.setTextColor(color);
        if (medium) v.setTypeface(android.graphics.Typeface.create("sans-serif-medium", 0));
        v.setIncludeFontPadding(false);
        return v;
    }
    private FrameLayout brand(String subtitle) {
        FrameLayout identity = new FrameLayout(content.getContext());
        VentryBanner banner = new VentryBanner(LocaleController.isRTL, dark());
        if (style != null && style.index != 0)
            banner.setColorFilter(new android.graphics.PorterDuffColorFilter(
                    (VentryStyle.DAY[style.index] & 0x00ffffff) | 0x9a000000, android.graphics.PorterDuff.Mode.SRC_ATOP));
        identity.setTag("ventry-brand");
        // Decorative MATCH_PARENT layers must not determine a ScrollView child's height.
        float scale = content.getResources().getConfiguration().fontScale;
        int bannerHeight = dp((subtitle == null ? 88 : 108)
                + Math.round(Math.max(0f, Math.min(1f, scale - 1f)) * (subtitle == null ? 38 : 56)));
        if (page == Page.HOME) {
            identity.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33ffffff),
                    banner, round(Color.WHITE, 22, 22)));
            identity.setOnClickListener(v -> open(Page.ABOUT));
            identity.setContentDescription("VentryGram. " + tr("О клиенте", "About the app"));
            identity.setFocusable(true);
        } else {
            identity.setBackground(banner);
        }
        LinearLayout words = new LinearLayout(content.getContext());
        words.setOrientation(LinearLayout.VERTICAL);
        words.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        words.setPaddingRelative(dp(21), dp(18), dp(12), dp(18));
        TextView name = type("VentryGram", 28, Color.WHITE, true);
        name.setLetterSpacing(-0.035f);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        if (android.os.Build.VERSION.SDK_INT >= 26)
            name.setAutoSizeTextTypeUniformWithConfiguration(16, 28, 1, android.util.TypedValue.COMPLEX_UNIT_DIP);
        words.addView(name);
        if (page == Page.HOME) {
            android.graphics.drawable.Drawable arrow = content.getContext().getDrawable(R.drawable.settings_arrow).mutate();
            arrow.setTint(0xffd9e7ff);
            arrow.setBounds(0, 0, dp(8), dp(12));
            arrow.setAutoMirrored(true);
            name.setCompoundDrawablesRelative(null, null, arrow, null);
            name.setCompoundDrawablePadding(dp(9));
        }
        if (style != null && style.glass) {
            // Blur just the translucent highlight. Text and the vector mark remain crisp.
            identity.setClipToOutline(true);
            View glow = new View(content.getContext());
            GradientDrawable light = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[]{0x3dffffff, 0x0affffff, 0x22ffffff});
            light.setCornerRadius(dp(18));
            glow.setBackground(light);
            if (android.os.Build.VERSION.SDK_INT >= 31 && !liteAtOpen) {
                glow.setRenderEffect(android.graphics.RenderEffect.createBlurEffect(
                    dp(9), dp(9), android.graphics.Shader.TileMode.CLAMP));
            }
            FrameLayout.LayoutParams glass = new FrameLayout.LayoutParams(-1, -1);
            glass.setMargins(dp(6), dp(6), dp(6), dp(6));
            glass.setMarginEnd(dp(96));
            identity.addView(glow, glass);
            View rim = new View(content.getContext());
            GradientDrawable highlight = round(0x0dffffff, 18, 18);
            highlight.setStroke(1, 0x42ffffff);
            rim.setBackground(highlight);
            identity.addView(rim, new FrameLayout.LayoutParams(glass));
        }
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView byline = type(subtitle, 14, 0xffd9e7ff, false);
            byline.setPaddingRelative(0, dp(5), 0, 0);
            words.addView(byline);
        }
        LinearLayout column = new LinearLayout(content.getContext());
        column.addView(words, new LinearLayout.LayoutParams(0, -2, 0.72f));
        column.setWeightSum(1f);
        identity.addView(column, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_VERTICAL));
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-1, bannerHeight);
        layout.bottomMargin = dp(12);
        content.addView(identity, layout);
        return identity;
    }

    TextView label(String text, boolean heading) {
        TextView v = type(text, heading ? 17 : 14, heading ? ink() : muted(), heading);
        v.setPadding(dp(6), dp(heading ? 16 : 9), dp(6), dp(8));
        v.setLineSpacing(dp(2), 1f);
        if (heading && android.os.Build.VERSION.SDK_INT >= 28) v.setAccessibilityHeading(true);
        content.addView(v, new LinearLayout.LayoutParams(-1, -2));
        return v;
    }

    private static final String COMPACT = "compactSettingsSections";

    private void configureDensity(SharedPreferences prefs, ImageView button) {
        button.setTag("section-density");
        button.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        button.setFocusable(true);
        button.setBackground(press(Color.TRANSPARENT, 18, 18));
        applyDensity(button, prefs.getBoolean(COMPACT, false));
        button.setOnClickListener(v -> {
            if (content == null || content.findViewWithTag("section-density") != v
                    || !accountValid() || UserConfig.selectedAccount != getCurrentAccount()) return;
            boolean compact = !v.isSelected();
            prefs.edit().putBoolean(COMPACT, compact).apply();
            applyDensity(button, compact);
            v.announceForAccessibility(compact ? tr("Компактный список", "Compact list")
                    : tr("Список с описаниями", "Detailed list"));
        });
    }

    private void applyDensity(ImageView button, boolean compact) {
        button.setSelected(compact);
        button.setImageResource(compact ? R.drawable.msg_viewchats : R.drawable.msg_info);
        String action = compact ? tr("Показать описания", "Show descriptions")
                : tr("Скрыть описания", "Hide descriptions");
        button.setContentDescription(action);
        if (android.os.Build.VERSION.SDK_INT >= 26) button.setTooltipText(action);
        for (CategoryRow row : categoryRows) {
            row.detail.setVisibility(compact ? View.GONE : View.VISIBLE);
            row.setMinimumHeight(dp(compact ? 52 : 68));
            row.setPaddingRelative(dp(14), dp(compact ? 7 : 12), dp(12), dp(compact ? 7 : 12));
        }
    }

    private void updateModeLabels() {
        if (page != Page.HOME || content == null || categoryRows.isEmpty()) return;
        SharedPreferences prefs = accountValid() ? MakuSettings.prefs(content.getContext(), userId) : null;
        for (CategoryRow row : categoryRows) {
            if (row.mode == null) continue;
            if (prefs == null) {
                row.mode.setVisibility(View.GONE);
                continue;
            }
            boolean on = false;
            String state;
            try {
                if (row.key == Page.GHOST) {
                    int mask = DesktopOptions.mask(prefs);
                    on = mask != 0 || DesktopOptions.typingOnly(prefs, mask)
                            || (!StreamerPreferences.enabled(prefs) && VentryGhostPeers.active(prefs));
                    state = mask == DesktopOptions.ALL ? tr("Вкл.", "On")
                            : on ? tr("Частично", "Partial") : tr("Выкл.", "Off");
                } else {
                    on = prefs.getBoolean("streamerMode", false);
                    state = on ? tr("Вкл.", "On") : tr("Выкл.", "Off");
                }
            } catch (ClassCastException invalid) {
                state = tr("Ошибка", "Error");
            }
            row.mode.setText(state);
            row.mode.setTextColor(on ? accent() : muted());
            row.mode.setBackground(round(blend(surface(), on ? accent() : ink(), on ? 0.14f : 0.07f), 12, 12));
            row.mode.setVisibility(View.VISIBLE);
        }
    }

    private static final String PINS = "pinnedSettingsSections";
    private static final int PIN_LIMIT = 4;
    private final java.util.LinkedHashSet<Page> pins = new java.util.LinkedHashSet<>();
    private final java.util.ArrayList<TextView> groups = new java.util.ArrayList<>();
    private static final class CategoryRow extends LinearLayout {
        final Page key;
        final int group;
        final ImageView end;
        final android.graphics.Paint divider = new android.graphics.Paint();
        TextView detail;
        TextView mode;
        boolean drawDivider;
        @Override protected void dispatchDraw(android.graphics.Canvas canvas) {
            super.dispatchDraw(canvas);
            if (!drawDivider) return;
            int inset = dp(63);
            boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            canvas.drawRect(rtl ? 0 : inset, getHeight() - 1, getWidth() - (rtl ? inset : 0), getHeight(), divider);
        }
        CategoryRow(Context context, Page key, int group, ImageView end) {
            super(context);
            this.key = key;
            this.group = group;
            this.end = end;
        }
    }

    private static final int ALL_SECTIONS = 0x3e; // 1..5. The pinned group always stays open.
    private int expandedSections = 1 << 1;

    private void group(String text) {
        TextView header = type(text, 15, accent(), true);
        header.setTag("home-group-" + groups.size());
        header.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        header.setMinHeight(dp(48));
        header.setPaddingRelative(dp(14), dp(12), dp(14), dp(12));
        if (android.os.Build.VERSION.SDK_INT >= 28) header.setAccessibilityHeading(true);
        groups.add(header);
    }

    // Only materialize retired shortcuts when the user has one pinned. Never rewrite a backup on read.
    private void legacyPin(Page key) {
        switch (key) {
            case PROFILES: category(tr("Режимы и таймер", "Modes and timer"), R.drawable.msg_recent, key, 0xff6750ce, 0); break;
            case DESIGN: category(tr("Стиль VentryGram", "VentryGram style"), R.drawable.msg_customize, key, 0xff356be0, 0); break;
            case APPEARANCE: category(tr("Внешний вид", "Appearance"), R.drawable.msg_colors, key, 0xff6750ce, 0); break;
            case LIVE: category(tr("Живые обои", "Live wallpapers"), R.drawable.msg_photos, key, 0xff356be0, 0); break;
            case WORKSPACE: category(tr("Инструменты чатов", "Chat tools"), R.drawable.msg_discussion, key, 0xff356be0, 0); break;
            case FAVORITES: category(tr("Любимые чаты и каналы", "Favorite chats and channels"), R.drawable.msg_fave, key, 0xffb74f83, 0); break;
            case RECENT: category(tr("Прочитанные посты", "Recently read posts"), R.drawable.msg_recent, key, 0xff2b8597, 0); break;
            case CLEAN: category(tr("Элементы интерфейса", "Interface elements"), R.drawable.msg_list, key, 0xff2b8597, 0); break;
            case SIDE: category(tr("Боковое меню", "Side menu"), R.drawable.msg_list, key, 0xff2b8597, 0); break;
            case CONTEXT: category(tr("Контекстное меню", "Context menu"), R.drawable.msg_discuss, key, 0xffca6034, 0); break;
            case CONTROL: category(tr("Ventry Control", "Ventry Control"), R.drawable.msg_list, key, 0xff4664ce, 0); break;
            case FOCUS: category(tr("Ventry Focus", "Ventry Focus"), R.drawable.msg_notifications, key, 0xff297982, 0); break;
            case TOOLS: category(tr("Поиск по чатам и каналам", "Search chats and channels"), R.drawable.msg_search, key, 0xff2b8597, 0); break;
            case DIAGNOSTICS: category(tr("Диагностика", "Diagnostics"), R.drawable.msg_stats, key, 0xff2b8597, 0); break;
            case UPDATES: category(tr("Обновления", "Updates"), R.drawable.msg_retry, key, 0xff6750ce, 0); break;
            case SUPPORT: category(tr("Помощь и обратная связь", "Help and feedback"), R.drawable.msg_info, key, 0xff2b8597, 0); break;
            default: break;
        }
    }

    private void loadPins(SharedPreferences prefs) {
        pins.clear();
        for (String id : prefs.getString(PINS, "").split(",")) {
            Page key;
            try { key = Page.valueOf(id); }
            catch (IllegalArgumentException unknown) { continue; }
            if (pins.contains(key)) continue;
            legacyPin(key);
            for (CategoryRow row : categoryRows) {
                if (row.key == key) pins.add(key);
            }
            if (pins.size() == PIN_LIMIT) break;
        }
    }

    private void togglePin(Page key, SharedPreferences prefs, TextView status, EditText search) {
        if (!accountValid() || UserConfig.selectedAccount != getCurrentAccount() || content == null
                || search.getParent() == null || search.getParent().getParent() != content) return;
        boolean adding = !pins.remove(key);
        if (adding && pins.size() == PIN_LIMIT) {
            android.widget.Toast.makeText(content.getContext(),
                    tr("Можно закрепить до четырёх разделов", "You can pin up to four sections"),
                    android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        if (adding) pins.add(key);
        else {
            for (int i = categoryRows.size() - 1; i >= 0; i--) {
                CategoryRow row = categoryRows.get(i);
                if (row.key == key && row.group == 0) {
                    content.removeView(row);
                    categoryRows.remove(i);
                }
            }
        }
        if (pins.isEmpty()) prefs.edit().remove(PINS).apply();
        else prefs.edit().putString(PINS, android.text.TextUtils.join(",", pins)).apply();
        pinsAtOpen = prefs.getString(PINS, "");
        arrange(prefs, status, search);
        android.widget.Toast.makeText(content.getContext(), adding
                ? tr("Раздел закреплён", "Section pinned") : tr("Раздел откреплён", "Section unpinned"),
                android.widget.Toast.LENGTH_SHORT).show();
    }

    // Reuse existing views. Moving one never duplicates a search result or changes a feature flag.
    private void arrange(SharedPreferences prefs, TextView status, EditText search) {
        for (CategoryRow row : categoryRows) content.removeView(row);
        for (TextView header : groups) content.removeView(header);
        for (int i = 0; i < groups.size(); i++) {
            int section = i;
            TextView title = groups.get(i);
            LinearLayout.LayoutParams headParams = new LinearLayout.LayoutParams(-1, -2);
            headParams.topMargin = dp(4);
            headParams.bottomMargin = dp(2);
            content.addView(title, headParams);
            if (section != 0) {
                title.setOnClickListener(v -> {
                    if (content == null || title.getParent() != content || search.length() != 0) return;
                    expandedSections ^= 1 << section;
                    updateCategorySearch(categoryRows, status, search.getText());
                    if ((expandedSections & (1 << section)) != 0) revealRows(section);
                    feedback(v);
                });
            }
            for (CategoryRow row : categoryRows) {
                boolean pinned = pins.contains(row.key);
                if ((pinned ? 0 : row.group) != i) continue;
                row.end.setImageResource(pinned ? R.drawable.msg_pin_filled : R.drawable.settings_arrow);
                row.end.setColorFilter(pinned ? accent() : blend(surface(), ink(), 0.40f));
                row.end.setScaleX(!pinned && LocaleController.isRTL ? -1 : 1);
                row.setOnLongClickListener(v -> {
                    togglePin(row.key, prefs, status, search);
                    return true;
                });
                String action = pinned ? tr("Открепить", "Unpin") : tr("Закрепить", "Pin");
                row.setAccessibilityDelegate(new View.AccessibilityDelegate() {
                    @Override public void onInitializeAccessibilityNodeInfo(View v, android.view.accessibility.AccessibilityNodeInfo node) {
                        super.onInitializeAccessibilityNodeInfo(v, node);
                        node.addAction(new android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction(
                                android.view.accessibility.AccessibilityNodeInfo.ACTION_LONG_CLICK, action));
                    }
                });
                LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-1, -2);
                content.addView(row, layout);
            }
        }
        TextView hint = content.findViewWithTag("pin-hint");
        if (hint == null) {
            hint = label(tr("Удерживайте раздел, чтобы закрепить его, или кнопку под логотипом, чтобы заменить её.", "Hold a section to pin it or a shortcut under the logo to change it."), false);
            hint.setTag("pin-hint");
            hint.setTextSize(13);
        }
        hint.bringToFront();
        updateCategorySearch(categoryRows, status, search.getText());
    }
    // Scroll to the existing rows, preserving pins and the selected density. No second category list.
    private void chooseGroup(TextView status, EditText search) {
        LinearLayout form = content;
        if (form == null || status.getParent() != form || !accountValid() || isPaused() || getParentActivity() == null
                || getCurrentAccount() != UserConfig.selectedAccount || search.length() > 0) return;
        java.util.ArrayList<Integer> indices = new java.util.ArrayList<>();
        java.util.ArrayList<CharSequence> choices = new java.util.ArrayList<>();
        for (int i = 0; i < groups.size(); i++) {
            if (groups.get(i).getVisibility() != View.VISIBLE) continue;
            indices.add(i);
            choices.add(groups.get(i).getText());
        }
        showDialog(new android.app.AlertDialog.Builder(getParentActivity())
                .setTitle(tr("К разделу", "Jump to"))
                .setItems(choices.toArray(new CharSequence[0]), (dialog, selected) -> {
                    if (form != content || isPaused() || !accountValid() || getCurrentAccount() != UserConfig.selectedAccount
                            || selected < 0 || selected >= indices.size() || search.length() != 0) return;
                    int index = indices.get(selected);
                    if (index != 0) expandedSections |= 1 << index;
                    updateCategorySearch(categoryRows, status, search.getText());
                    TextView header = groups.get(index);
                    header.post(() -> {
                        if (content != form || isPaused() || header.getParent() != form
                                || !(form.getParent() instanceof ScrollView scroll)) return;
                        int y = Math.max(0, header.getTop() - dp(8));
                        if (motion) scroll.smoothScrollTo(0, y);
                        else scroll.scrollTo(0, y);
                        header.announceForAccessibility(header.getText());
                    });
                }).setNegativeButton(android.R.string.cancel, null).create());
    }

    private void revealRows(int section) {
        if (!motion || !content.isAttachedToWindow()) return;
        for (CategoryRow row : categoryRows) {
            if (row.group != section || pins.contains(row.key) || row.getVisibility() != View.VISIBLE) continue;
            row.animate().cancel();
            row.setAlpha(.65f);
            row.setTranslationY(-dp(4));
            row.animate().alpha(1f).translationY(0).setDuration(VentryStyle.duration(getCurrentAccount(), 145))
                    .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        }
    }

    private void updateCategorySearch(java.util.List<CategoryRow> rows, TextView status, CharSequence query) {
        if (content == null || status.getParent() != content) return;
        boolean filtering = !query.toString().trim().isEmpty();
        TextView expand = content.findViewWithTag("section-expand");
        ((View) expand.getParent()).setVisibility(filtering ? View.GONE : View.VISIBLE);
        expand.setText(expandedSections == ALL_SECTIONS
                ? tr("Свернуть все", "Collapse all") : tr("Развернуть все", "Expand all"));
        int visible = 0;
        SettingsCategorySearch.Query compiled = new SettingsCategorySearch.Query(query);
        int[] counts = new int[groups.size()];
        for (CategoryRow row : rows) {
            int index = pins.contains(row.key) ? 0 : row.group;
            boolean matches = !filtering || SettingsCategorySearch.matchesQuery(String.valueOf(row.getTag()), compiled);
            boolean opened = filtering || index == 0 || (expandedSections & (1 << index)) != 0;
            row.setVisibility(matches && opened ? View.VISIBLE : View.GONE);
            if (matches) {
                counts[index]++;
                visible++;
            }
        }
        int[] icons = {R.drawable.msg_pin_filled, R.drawable.msg_secret, R.drawable.msg_colors,
                R.drawable.msg_discussion, R.drawable.msg_media, R.drawable.msg_settings};
        for (int i = 0; i < groups.size(); i++) {
            TextView header = groups.get(i);
            boolean interactive = i > 0 && !filtering;
            boolean opened = !interactive || (expandedSections & (1 << i)) != 0;
            header.setVisibility(counts[i] > 0 ? View.VISIBLE : View.GONE);
            header.setClickable(interactive);
            header.setFocusable(interactive);
            header.setTextSize(interactive ? 17 : 15);
            header.setTextColor(opened ? accent() : ink());
            header.setBackground(interactive ? press(opened ? blend(surface(), accent(), .08f) : surface(), 16, 16) : null);
            android.graphics.drawable.Drawable icon = content.getContext().getDrawable(icons[i]).mutate();
            icon.setBounds(0, 0, dp(22), dp(22));
            icon.setTint(accent());
            android.graphics.drawable.Drawable end = null;
            if (interactive) {
                end = content.getContext().getDrawable(R.drawable.settings_arrow).mutate();
                end.setTint(muted());
                android.graphics.drawable.RotateDrawable arrow = new android.graphics.drawable.RotateDrawable();
                arrow.setDrawable(end);
                arrow.setFromDegrees(opened ? 90 : LocaleController.isRTL ? 180 : 0);
                arrow.setToDegrees(arrow.getFromDegrees());
                arrow.setLevel(10000);
                arrow.setBounds(0, 0, dp(9), dp(14));
                end = arrow;
            }
            header.setCompoundDrawablesRelative(icon, null, end, null);
            header.setCompoundDrawablePadding(dp(13));
            header.setContentDescription(header.getText() + (interactive
                    ? opened ? tr(", развернуто", ", expanded") : tr(", свернуто", ", collapsed") : ""));
            if (!opened) continue;
            int position = 0;
            for (CategoryRow row : rows) {
                if (row.getVisibility() == View.GONE || (pins.contains(row.key) ? 0 : row.group) != i) continue;
                row.drawDivider = position < counts[i] - 1;
                row.setBackground(press(surface(), position == 0 ? 20 : 0, row.drawDivider ? 0 : 20));
                position++;
            }
        }
        int controls = searchOptions(compiled);
        View pinHint = content.findViewWithTag("pin-hint");
        pinHint.setVisibility(filtering ? View.GONE : View.VISIBLE);
        status.setVisibility(filtering ? View.VISIBLE : View.GONE);
        if (filtering) {
            if (controls > 0) status.setText(tr("Настройки", "Settings") + " · " + controls);
            else status.setText(visible == 0 ? tr("Ничего не найдено. Измените запрос.", "No results. Try another search.")
                    : tr("Найдено разделов: ", "Matching sections: ") + visible);
        }
    }

    private String categoryDetail(Page next) {
        if (next == null) return tr("В разработке", "Not ported");
        switch (next) {
            case MESSAGES: return tr("Шаблоны, закладки, спам, валюты", "Templates, bookmarks, spam, currencies");
            case MENU: return tr("Кнопки, боковое и контекстное меню", "Shortcuts, side and context menus");
            case TRANSLATE: return tr("Автоперевод, сервис и язык", "Automatic translation, service and language");
            case FEEDS: return tr("Каналы, любимые чаты, прочитанные посты", "Channels, favorites and read posts");
            case FIND: return tr("Сообщения, файлы и ссылки", "Messages, files and links");
            case PRIVACY: return tr("Номер телефона и блокировки", "Phone number and blocked users");
            case MODERATION: return tr("Участники и заявки", "Members, requests, new users");
            case PROFILE: return tr("ID, истории, подписчики", "IDs, stories, subscribers");
            case HIDDEN_DIALOGS: return tr("Маскировка и фильтр диалогов", "Masking and dialog filter");
            case APPEARANCE: return tr("Список чатов и анимации", "Chat list and animations");
            case MEDIA: return tr("Качество фото и видео", "Quality, resolution, preview");
            case GHOST: return tr("Статус, прочтение, профили и таймер", "Status, reads, profiles and timer");
            case STREAMER: return tr("Скрытие личных данных", "Local data masking");
            case LIVE: return tr("Видео и GIF", "Video and GIF");
            case FAVORITES: return tr("Быстрый доступ и порядок", "Quick access and order");
            case SIDE: return tr("Кнопки и аккаунты", "Shortcuts and accounts");
            case CONTEXT: return tr("Порядок и скрытые действия", "Order and hidden actions");
            case RECENT: return tr("Локальная история и поиск", "Local history and search");
            case NOTICES: return tr("Тишина, расписание и ответы", "Mute, schedules and replies");
            case TOOLS: return tr("Медиа, статистика, очистка", "Media, ranking, cleanup");
            case PROFILES: return tr("Приватность и стримы", "Privacy and streaming");
            case CONTROL: return tr("Быстрые действия", "Quick actions");
            case STUDIO: return tr("Темы, обои, список чатов и диалог", "Themes, wallpapers, chat list and messages");
            case FOCUS: return tr("Режимы и расписание", "Modes and schedule");
            case VAULT: return tr("Ventry Vault и папки с PIN", "Ventry Vault and PIN folders");
            case INSIGHTS: return tr("Статистика на устройстве", "On-device statistics");
            case WORKSPACE: return tr("Папки, шаблоны, закладки и жесты", "Folders, replies, bookmarks and gestures");
            case SUPPORT: return tr("Отчёт об ошибке", "Issue report");
            case DESIGN: return tr("AMOLED, акцент, стекло", "AMOLED, accent, glass");
            case CLEAN: return tr("Истории, кнопки и подсказки", "Stories, buttons and hints");
            case BACKUP: return tr("Профили, отмена и восстановление", "Profiles, undo and restore");
            case DOWNLOADS: return tr("Кеш, очередь и трафик", "Cache, queue and data usage");
            case DIAGNOSTICS: return tr("Подключение и плавность", "Connection and rendering");
            case PERFORMANCE: return tr("Плавность, энергосбережение и диагностика", "Rendering, power saving and diagnostics");
            case UPDATES: return tr("Что нового", "What’s new");
            case ABOUT: return tr("Обновления, история версий и помощь", "Updates, version history and help");
            default: return "";
        }
    }

    private void category(String text, int iconRes, Page next, int tint) {
        category(text, iconRes, next, tint, groups.size() - 1);
    }

    private void category(String text, int iconRes, Page next, int tint, int group) {
        Context context = content.getContext();
        ImageView end = symbol(R.drawable.settings_arrow, muted());
        CategoryRow row = new CategoryRow(context, next, group, end);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(AndroidUtilities.dp(64));
        row.divider.setColor(blend(surface(), ink(), dark() ? 0.13f : 0.10f));
        int pigment = dark() ? blend(tint, Color.WHITE, 0.43f) : blend(tint, Color.BLACK, 0.11f);
        ImageView icon = symbol(iconRes, pigment);
        icon.setPadding(dp(6), dp(6), dp(6), dp(6));
        icon.setBackground(round(blend(surface(), tint, dark() ? 0.26f : 0.12f), 12, 12));
        LinearLayout.LayoutParams badge = new LinearLayout.LayoutParams(dp(36), dp(36));
        badge.setMarginEnd(dp(13));
        row.addView(icon, badge);
        LinearLayout words = new LinearLayout(context);
        words.setOrientation(LinearLayout.VERTICAL);
        words.addView(type(text, 16, ink(), true));
        String description = categoryDetail(next);
        row.detail = type(description, 13, muted(), false);
        row.detail.setTag("section-detail");
        row.detail.setPaddingRelative(0, dp(3), dp(4), 0);
        words.addView(row.detail);
        row.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
        if (next == Page.GHOST || next == Page.STREAMER) {
            row.mode = type("", 12, muted(), true);
            row.mode.setGravity(Gravity.CENTER);
            row.mode.setTag(next == Page.GHOST ? "ghost-state" : "streamer-state");
            row.mode.setPaddingRelative(dp(9), dp(4), dp(9), dp(4));
            LinearLayout.LayoutParams state = new LinearLayout.LayoutParams(-2, -2);
            state.setMarginEnd(dp(4));
            if (context.getResources().getConfiguration().fontScale > 1.25f
                    || context.getResources().getConfiguration().screenWidthDp < 350) {
                state.topMargin = dp(5);
                words.addView(row.mode, state);
            } else {
                row.addView(row.mode, state);
            }
        }
        row.addView(end, new LinearLayout.LayoutParams(dp(18), dp(20)));
        row.setTag(text + " " + description + " " + SettingsCategorySearch.sectionTerms(next.name()));
        row.setOnClickListener(v -> { feedback(v); animateIcon(icon); open(next); });
        row.setFocusable(true);
        categoryRows.add(row);
    }

    private LinearLayout.LayoutParams controlLayout() {
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-1, -2);
        layout.topMargin = dp(2);
        layout.bottomMargin = dp(2);
        return layout;
    }
    Button button(String text, Runnable callback) {
        Button b = new Button(content.getContext());
        b.setAllCaps(false);
        b.setText(text);
        b.setTextColor(accent());
        b.setTextSize(15);
        b.setLetterSpacing(0);
        b.setStateListAnimator(null);
        b.setElevation(0);
        b.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        b.setBackground(press(blend(surface(), accent(), dark() ? 0.11f : 0.085f), 14, 14));
        b.setPaddingRelative(dp(16), dp(12), dp(16), dp(12));
        b.setMinHeight(AndroidUtilities.dp(48));
        b.setOnClickListener(v -> { feedback(v); callback.run(); });
        content.addView(b, controlLayout());
        return b;
    }
    Button action(int icon, String text, Runnable callback) {
        Button b = new Button(content.getContext());
        b.setAllCaps(false);
        b.setText(text);
        b.setTextColor(ink());
        b.setTextSize(16);
        b.setTypeface(android.graphics.Typeface.create("sans-serif", 0));
        b.setLetterSpacing(0);
        b.setStateListAnimator(null);
        b.setElevation(0);
        b.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        b.setBackground(press(surface(), 16, 16));
        b.setPaddingRelative(dp(16), dp(13), dp(16), dp(13));
        b.setMinHeight(dp(56));
        android.graphics.drawable.Drawable glyph = content.getContext().getDrawable(icon).mutate();
        glyph.setBounds(0, 0, dp(23), dp(23));
        glyph.setTint(accent());
        b.setCompoundDrawablePadding(dp(14));
        b.setCompoundDrawablesRelative(glyph, null, null, null);
        b.setOnClickListener(v -> { feedback(v); callback.run(); });
        content.addView(b, controlLayout());
        return b;
    }

    CheckBox toggle(String text, boolean checked) {
        CheckBox s = new VentryToggle(content.getContext(), accent(), surface());
        ((VentryToggle) s).allowAnimation = motion;
        s.setOnClickListener(this::feedback);
        s.setText(text);
        s.setTextColor(ink());
        s.setChecked(checked);
        s.setTextSize(16);
        s.setBackground(press(surface(), 16, 16));
        s.setPaddingRelative(dp(16), dp(13), dp(16), dp(13));
        s.setMinHeight(dp(56));
        content.addView(s, controlLayout());
        return s;
    }
    EditText field(String hint, String text, int limit) {
        EditText e = new EditText(content.getContext());
        e.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
        e.setHintTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText));
        e.setHint(hint);
        e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(limit)});
        e.setText(text);
        e.setMinLines(2);
        e.setMaxLines(6);
        e.setBackground(round(surface(), 14, 14));
        e.setPaddingRelative(dp(14), dp(12), dp(14), dp(12));
        content.addView(e, controlLayout());
        return e;
    }
}
