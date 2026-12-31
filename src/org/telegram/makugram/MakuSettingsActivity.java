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
    private enum Page { HOME, MESSAGES, PRIVACY, MODERATION, PROFILE, HIDDEN_DIALOGS, MASK_USERS, FULL_USERS, LEGACY_HIDDEN_DIALOGS, APPEARANCE, MEDIA, GHOST, STREAMER, ABOUT, LIVE, FAVORITES, SIDE, CONTEXT, RECENT, NOTICES, TOOLS, CREDITS, PROFILES, DESIGN, CLEAN, BACKUP, DOWNLOADS, DIAGNOSTICS, PERFORMANCE, UPDATES }
    final long userId;
    private final Runnable onSaved;
    private final Page page;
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
        this.page = page;
        this.ru = "ru".equals(LocaleController.getInstance().getCurrentLocale().getLanguage());
    }
    String tr(String russian, String english) { return ru ? russian : english; }
    boolean accountValid() {
        return userId > 0 && UserConfig.getInstance(getCurrentAccount()).getClientUserId() == userId;
    }
    private void open(Page next) {
        if (!accountValid()) return;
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
        resumed = true;
        VentryProfiles.watch(this);
        if (page == Page.HOME && content != null && accountValid()) {
            SharedPreferences config = MakuSettings.prefs(content.getContext(), userId);
            try {
                VentryStyle now = VentryStyle.read(getCurrentAccount(), config);
                if (style == null || now.black != style.black || now.index != style.index || now.glass != style.glass ||
                        now.motion != style.motion || now.haptics != style.haptics ||
                        liteAtOpen != VentryTools.lite(content.getContext(), userId) ||
                        config.getBoolean(COMPACT, false) != compactAtOpen ||
                        !pinsAtOpen.equals(config.getString(PINS, ""))) refreshV3();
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
        resumed = false;
        VentryTools.pause(this);
        VentryProfiles.unwatch(this);
        closeCalculator();
        super.onPause();
    }

    @Override public void clearViews() {
        stopHiddenObservation();
        resumed = false;
        VentryTools.pause(this);
        VentryProfiles.unwatch(this);
        closeCalculator();
        hiddenManagerRefresh = null;
        ghostRefresh = null;
        categoryRows.clear();
        groups.clear();
        pins.clear();
        content = null;
        super.clearViews();
    }

    @Override public void onFragmentDestroy() {
        stopHiddenObservation();
        resumed = false;
        VentryTools.pause(this);
        VentryProfiles.unwatch(this);
        VentryBackup.close(this);
        closeCalculator();
        hiddenManagerRefresh = null;
        ghostRefresh = null;
        categoryRows.clear();
        groups.clear();
        pins.clear();
        content = null;
        super.onFragmentDestroy();
    }

    @Override public View createView(Context context) {
        stopHiddenObservation();
        hiddenManagerRefresh = null;
        ghostRefresh = null;
        categoryRows.clear();
        groups.clear();
        pins.clear();
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setTitle(title());
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) { if (id == -1) finishFragment(); }
        });
        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        return populate(context, scroll);
    }

    private boolean compactAtOpen, liteAtOpen;
    private String pinsAtOpen = "";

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
        motion = style.motion && !liteAtOpen && (android.os.Build.VERSION.SDK_INT < 26
                || android.animation.ValueAnimator.areAnimatorsEnabled());
        scroll.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundGray));
        if (style.black) {
            actionBar.setBackgroundColor(Color.BLACK);
            actionBar.setItemsColor(Color.WHITE, false);
            actionBar.setTitleColor(Color.WHITE);
        } else {
            actionBar.setBackgroundColor(super.getThemedColor(Theme.key_actionBarDefault));
            actionBar.setItemsColor(super.getThemedColor(Theme.key_actionBarDefaultIcon), false);
            actionBar.setTitleColor(super.getThemedColor(Theme.key_actionBarDefaultTitle));
        }
        switch (page) {
            case HOME:
                FrameLayout homeBanner = brand("3.0.0  ·  Telegram 13.5.0");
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

                group(tr("Закреплено", "Pinned"));
                group(tr("Приватность", "Privacy"));
                category(tr("Режим невидимки", "Ghost mode"), R.drawable.msg_stories_myhide, Page.GHOST, 0xff6750ce);
                category(tr("Режим стримера", "Streamer mode"), R.drawable.msg_screencast, Page.STREAMER, 0xff356be0);
                category(tr("Скрытие пользователей", "Hidden users"), R.drawable.msg_mask, Page.HIDDEN_DIALOGS, 0xffb74f83);
                category(tr("Безопасность", "Security"), R.drawable.msg_secret, Page.PRIVACY, 0xff2b8597);

                group(tr("Общение", "Conversations"));
                category(tr("Сообщения", "Messages"), R.drawable.msg_discussion, Page.MESSAGES, 0xff356be0);
                category(tr("Уведомления", "Notifications"), R.drawable.msg_notifications, Page.NOTICES, 0xffca6034);
                category(tr("Медиа", "Media"), R.drawable.msg_media, Page.MEDIA, 0xff6750ce);
                category(tr("Любимые чаты и каналы", "Favorite chats and channels"), R.drawable.msg_fave, Page.FAVORITES, 0xffb74f83);
                category(tr("Прочитанные посты", "Recently read posts"), R.drawable.msg_recent, Page.RECENT, 0xff2b8597);

                group(tr("Оформление", "Personalization"));
                category(tr("Внешний вид", "Appearance"), R.drawable.msg_colors, Page.APPEARANCE, 0xff6750ce);
                category(tr("Живые обои", "Live wallpapers"), R.drawable.msg_photos, Page.LIVE, 0xff356be0);
                category(tr("Боковое меню", "Side menu"), R.drawable.msg_list, Page.SIDE, 0xff2b8597);
                category(tr("Контекстное меню", "Context menu"), R.drawable.msg_discuss, Page.CONTEXT, 0xffca6034);

                group(tr("Инструменты", "Tools"));
                category(tr("Профиль", "Profile"), R.drawable.msg_contact, Page.PROFILE, 0xff356be0);
                category(tr("Модерация", "Moderation"), R.drawable.msg_admins, Page.MODERATION, 0xff6750ce);
                category(tr("Поиск по чатам и каналам", "Search chats and channels"), R.drawable.msg_search, Page.TOOLS, 0xff2b8597);
                category(tr("О клиенте", "About VentryGram"), R.drawable.ventry_glyph, Page.ABOUT, 0xff2045dd);

                group("VentryGram 3");
                category(tr("Режимы и таймер", "Modes and timer"), R.drawable.msg_recent, Page.PROFILES, 0xff6750ce);
                category(tr("Стиль VentryGram", "VentryGram style"), R.drawable.msg_customize, Page.DESIGN, 0xff356be0);
                category(tr("Элементы интерфейса", "Interface elements"), R.drawable.msg_list, Page.CLEAN, 0xff2b8597);
                category(tr("Перенос настроек", "Transfer settings"), R.drawable.msg_saved, Page.BACKUP, 0xffb74f83);
                category(tr("Загрузки", "Downloads"), R.drawable.msg_download, Page.DOWNLOADS, 0xff356be0);
                category(tr("Диагностика", "Diagnostics"), R.drawable.msg_stats, Page.DIAGNOSTICS, 0xff2b8597);
                category(tr("Производительность", "Performance"), R.drawable.msg_speed, Page.PERFORMANCE, 0xffca6034);
                category(tr("Обновления", "Updates"), R.drawable.msg_retry, Page.UPDATES, 0xff6750ce);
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
                break;
            case MESSAGES:
                instant("replyPrivatelyEnabled",false,"Ответить лично из группы","Reply privately from a group");
                CheckBox unread = toggle(tr("Кнопка непрочитанных чатов", "Unread chats button"), prefs.getBoolean("showUnreadFilterButton", true));
                label(tr("Кнопка в основном списке переключает все чаты и непрочитанные. Фильтр действует временно и сохраняет настройки папок.", "A main-list button switches between all chats and unread chats. The temporary filter preserves your folder settings."), false);
                CheckBox withoutAuthor = toggle(tr("Переслать без автора", "Forward without author"), prefs.getBoolean("forwardWithoutAuthor", true));
                label(tr("Одиночные сообщения, целые фото/видеоальбомы и выделение до 1000 допустимых сообщений при расширенном выделении. Для пакета выберите один обычный чат: откроется штатный черновик.", "Single messages, complete photo/video albums and selections of up to 1000 eligible messages with expanded selection. For a batch, choose one ordinary chat to open the native draft."), false);
                label(tr("Добавляет отдельное действие в меню обычного одиночного текста, фото или видео. Штатные запреты пересылки сохраняются.", "Adds a separate action to the menu of ordinary standalone text, photo or video. Native forwarding restrictions are retained."), false);
                CheckBox expandedSelection = toggle(tr("Выделение до 1000 сообщений", "Select up to 1000 messages"), prefs.getBoolean("increaseMessageSelectLimit", true));
                label(tr("В обычном чате можно переслать до 1000 отдельных сообщений в один чат или удалить их с подтверждением, если есть права. Для некоторых действий остаётся лимит 100.", "Forward up to 1000 individual messages to one chat or delete them with confirmation and permission. Some actions keep the limit of 100."), false);
                CheckBox exactTime = toggle(tr("Точное время сообщений (с секундами)", "Exact message time (with seconds)"), prefs.getBoolean("showExactTime", false));
                label(tr("Время отправки обычных сообщений в формате ЧЧ:ММ:СС. Применяется при повторном открытии чата. Особые метки времени сохраняются.", "Ordinary message send times use HH:mm:ss. Reopen the chat to apply. Special timestamp labels are preserved."), false);
                CheckBox periodDelete = toggle(tr("Удаление моих сообщений за период", "Delete my messages by period"), MakuSettings.quickMassDeleteMyMessages(context, userId));
                label(tr("В меню обычной супергруппы: сегодня, 7 дней, 30 дней или вся загруженная история. До 1000 уже загруженных собственных сообщений за подтверждение. Удаление для всех; восстановление не гарантируется.", "In ordinary supergroup menus: today, 7 days, 30 days or all loaded history. Up to 1000 loaded messages of your own per confirmation. Deletes for everyone; recovery is not guaranteed."), false);
                CheckBox historySpam = toggle(tr("Скрывать спам в истории", "Hide spam in chat history"), prefs.getBoolean("spamFilterEnabled", false));
                label(tr("Локальная фильтрация входящих сообщений. Исходная история не удаляется.", "Filter incoming messages locally. Original history is retained."),false);
                CheckBox enabled = toggle(tr("Исключать спам из глобального поиска", "Exclude spam from global search"), prefs.getBoolean("filterSpamInSearch", false));
                label(tr("Локальный фильтр текста сообщений. Не удаляет историю и не меняет серверные данные. Применяется при новом поиске.", "Local message text filter. Does not delete history or change server data. Applies to a new search."), false);
                CheckBox currencies = toggle(tr("Конвертер валют", "Currency converter"), prefs.getBoolean("currencyConverter", false));
                label(tr("Нажмите на подчёркнутую сумму или откройте пункт конвертации в меню сообщения. Распознаются суммы в обычных и форматированных текстах, исключая скрытые и семантические фрагменты. По выбору суммы загружаются общие курсы ExchangeRate-API; текст и сумма не отправляются.", "Tap an underlined amount or use the message context menu. Recognizes amounts in ordinary and formatted text, excluding hidden or semantic spans. Selecting an amount fetches general ExchangeRate-API rates; text and amount are not sent."), false);
                EditText currencyTargets = field(tr("Целевые валюты (USD,RUB,KZT)", "Target currencies (USD,RUB,KZT)"), String.join(",", MakuSettings.currencyTargets(context, userId)), 256);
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
                String savedRules = prefs.getString("spamKeywords", "");
                EditText rules = field(tr("Правила: спам*, *реклама*", "Rules: spam*, *advert*"), savedRules, 65536);
                String savedSummary;
                try {
                    savedSummary = tr("Сохранено правил: ", "Saved rules: ") + SpamFilter.compile(savedRules).ruleCount();
                } catch (IllegalArgumentException e) {
                    savedSummary = tr("Сохранённые правила недопустимы", "Saved rules are invalid");
                }
                label(savedSummary, false);
                EditText sample = field(tr("Текст для проверки", "Sample text"), "", 4096);
                sample.setSaveEnabled(false);
                TextView result = label("", false);
                result.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
                label(tr("До 256 правил, не более 256 символов UTF-16 в нормализованном правиле. Пустой список допустим.", "Up to 256 rules, at most 256 UTF-16 code units per normalized rule. An empty list is allowed."), false);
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
                button(tr("Сохранить", "Save"), () -> {
                    if (!accountValid()) return;
                    String raw = rules.getText().toString();
                    SpamFilter.DraftValidation validation = SpamFilter.validateDraft(raw);
                    if (!validation.isValid()) {
                        String error = filterDraftError(validation.error());
                        rules.setError(error);
                        result.setText(error + "\n" + tr("Изменения не сохранены.", "Changes were not saved."));
                        return;
                    }
                    java.util.List<String> targets;
                    try { targets = CurrencyAmounts.validatedTargets(currencyTargets.getText().toString()); }
                    catch (IllegalArgumentException invalid) {
                        currencyTargets.setError(tr("Укажите 1–12 кодов валют ISO через запятую", "Enter 1–12 ISO currency codes separated by commas"));
                        return;
                    }
                    prefs.edit().putBoolean("quickMassDeleteMyMessages", periodDelete.isChecked()).putBoolean("currencyConverter", currencies.isChecked()).putString("currencyConverterTargets", String.join(",", targets)).putString("spamKeywords", raw).putBoolean("filterSpamInSearch", enabled.isChecked()).putBoolean("spamFilterEnabled", historySpam.isChecked()).putBoolean("showExactTime", exactTime.isChecked()).putBoolean("showUnreadFilterButton", unread.isChecked()).putBoolean("forwardWithoutAuthor", withoutAuthor.isChecked()).putBoolean("increaseMessageSelectLimit", expandedSelection.isChecked()).apply();
                    finishFragment();
                });
                break;
            case MODERATION:
                instant("showAdminLogButtonInTopBar",false,"Журнал действий в шапке чата","Admin log in chat header");
                CheckBox newbieBadge = toggle(tr("Бейдж «Новичок» в чатах", "Newbie badge in chats"), MakuSettings.showNewbieBadge(context, userId));
                label(tr("Показывает статус рядом с именем, если известна дата вступления. Применяется при повторном открытии чата; неизвестные даты не угадываются.", "Shows a badge next to the name when a join date is available. Reopen the chat to apply; unknown dates are not inferred."), false);
                instant("newbieIdEstimate",false,"«Новичок?» по ID при неизвестной дате","Estimate by ID when join date is unknown");
                label(tr("Знак вопроса указывает на приблизительную дату. ID не подтверждает дату вступления.", "A question mark indicates an estimated date. An ID cannot establish the date someone joined."),false);
                EditText newbieDays = field(tr("Период новичка (1–36500 дней)", "Newbie period (1–36500 days)"), Integer.toString(MakuSettings.newbiePeriodDays(context, userId)), 5);
                newbieDays.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
                newbieDays.setSingleLine(true);
                CheckBox quickBan = toggle(tr("Блокировка заявителя", "Ban applicant"), prefs.getBoolean("quickBanInRequests", false));
                CheckBox massBan = toggle(tr("Блокировка авторов выделенных сообщений", "Ban selected message authors"), prefs.getBoolean("massBanSelectedMessages", true));
                label(tr("До 100 уникальных авторов обычных сообщений супергруппы. Требуется подтверждение и проверка прав/статуса на сервере. Сообщения не удаляются.", "Up to 100 unique ordinary-message authors in a supergroup. Requires confirmation and server-side rights/status checks. Messages are not deleted."), false);
                CheckBox massRequests = toggle(tr("Принять всех / Отклонить всех", "Accept all / Decline all"), prefs.getBoolean("massJoinRequests", true));
                label(tr("Добавляет действия и ручное обновление в полный список заявок канала или супергруппы для администраторов с правом приглашения. Массовое действие требует подтверждения; после успеха список перечитывается.", "Adds actions and manual refresh to the full request list of a channel or supergroup for admins with invite rights. Bulk actions require confirmation; the list refreshes after success."), false);
                CheckBox authorSearch = toggle(tr("Найти сообщения этого автора", "Find messages from this user"), prefs.getBoolean("searchUserMessagesInChat", true));
                label(tr("Добавляет поиск по автору в меню обычного сообщения группы. Использует штатный поиск Telegram; анонимные авторы и скрытые сообщения исключены.", "Adds author search to ordinary group-message menus. Uses native Telegram search; anonymous authors and hidden messages are excluded."), false);
                button(tr("Сохранить", "Save"), () -> {
                    if (!accountValid()) return;
                    int days = NewbiePeriod.parse(newbieDays.getText().toString());
                    if (!NewbiePeriod.valid(days)) {
                        newbieDays.setError(tr("Введите от 1 до 36500 дней", "Enter 1 to 36500 days"));
                        return;
                    }
                    prefs.edit().putBoolean("showNewbieBadge", newbieBadge.isChecked()).putInt("newbiePeriodDays", days).putBoolean("searchUserMessagesInChat", authorSearch.isChecked()).putBoolean("massJoinRequests", massRequests.isChecked()).putBoolean("quickBanInRequests", quickBan.isChecked()).putBoolean("massBanSelectedMessages", massBan.isChecked()).apply();
                    finishFragment();
                });
                break;
            case PRIVACY:
                button(tr("Секретные папки в архиве","Secret archive folders"),()->MakuDialogs.folders(this,getCurrentAccount()));
                CheckBox blocked = toggle(tr("Скрывать сообщения заблокированных в группах и каналах", "Hide blocked users' messages in groups and channels"), prefs.getBoolean("hideMessagesFromBlocked", false));
                label(tr("Использует известный клиенту список блокировок автора и бота-посредника. Личные чаты и специальные режимы не затрагиваются.", "Uses the client's known block list for authors and via-bots. Private chats and special modes are unaffected."), false);
                CheckBox phone = toggle(tr("Скрывать номер в шапке настроек", "Hide phone in settings header"), prefs.getBoolean("hidePhoneNumberInSettings", false));
                label(tr("Локальная настройка не меняет видимость номера для других пользователей Telegram.", "This local setting does not change who can see your phone number in Telegram."), false);
                button(tr("Кто видит мой номер в Telegram", "Who can see my phone number in Telegram"), () -> {
                    if (!accountValid() || UserConfig.selectedAccount != getCurrentAccount()
                            || isPaused() || getParentActivity() == null) return;
                    getContactsController().loadPrivacySettings();
                    org.telegram.ui.PrivacyControlActivity nativePrivacy = new org.telegram.ui.PrivacyControlActivity(org.telegram.messenger.ContactsController.PRIVACY_RULES_TYPE_PHONE);
                    nativePrivacy.setCurrentAccount(getCurrentAccount());
                    presentFragment(nativePrivacy);
                });
                button(tr("Сохранить", "Save"), () -> {
                    if (!accountValid()) return;
                    prefs.edit().putBoolean("hidePhoneNumberInSettings", phone.isChecked()).putBoolean("hideMessagesFromBlocked", blocked.isChecked()).apply();
                    if (onSaved != null) onSaved.run();
                    finishFragment();
                });
                break;
            case PROFILE:
                instant("estimateRegistration",false,"Показывать оценку года регистрации рядом с ID","Estimate registration year alongside ID");
                label(tr("Оценка по диапазону ID приблизительна и может быть ошибочной.","ID ranges provide rough estimates and can be inaccurate."),false);
                instant("showChannelForwards",true,"Число пересылок на постах","Show forward counts on posts");
                CheckBox ids = toggle(tr("Показывать числовой ID в профиле", "Show numeric ID in profile"), prefs.getBoolean("showProfileDetails", true));
                label(tr("Нажмите на ID для копирования. ID чатов отображается во внутреннем формате Telegram Android. Режим стримера скрывает ID.", "Tap the ID to copy. Chat IDs use Telegram Android internal format. Streamer mode hides IDs."), false);
                CheckBox stories = toggle(tr("Скрывать истории", "Hide stories"), prefs.getBoolean("disableStories", false));
                label(tr("Скрывает панель и кольца в чатах, архиве, поиске, контактах и профилях. Остаются свои истории, управление каналом, эфиры и открытые вручную альбомы.", "Hide story bars and rings in chats, archive, search, contacts and profiles. Keep your own stories, channel management, live streams and explicitly opened albums."),false);
                CheckBox subscribers = toggle(tr("Автообновление подписчиков в канале и профиле", "Auto-refresh subscribers in chat and profile"), prefs.getBoolean("autoRefreshChannelSubscribers", true));
                label(tr("Работает в открытом канале и его профиле, если вы состоите в канале. Обычный интервал — 10 секунд, при отсутствии нового результата — 60 секунд. При уходе с экрана таймер останавливается.", "Applies to the visible chat and profile of a joined broadcast channel. Normal interval: 10 seconds; without a new result: 60 seconds. Stops when leaving the screen."), false);
                button(tr("Сохранить", "Save"), () -> {
                    if (!accountValid()) return;
                    prefs.edit().putBoolean("showProfileDetails", ids.isChecked()).putBoolean("disableStories", stories.isChecked()).putBoolean("autoRefreshChannelSubscribers", subscribers.isChecked()).apply();
                    finishFragment();
                });
                break;
            case HIDDEN_DIALOGS:
                label(tr("Скрытые пользователи (спойлер и маска)", "Hidden users (spoiler and mask)"), true);
                label(tr("Маскирует имя и аватар в обычных личных диалогах и строках поиска, глушит обычные входящие уведомления. В обычном списке участников и поиске по нему вместо имени показывается маска. Текст и одиночные фото, видео, GIF, документы, аудио и стикеры закрываются локальной маской с раскрытием по нажатию; превью входящих сообщений скрываются в списке чатов. В групповых индикаторах набора имя заменяется маской. Фото и видео в общей сетке также закрываются маской. В альбомах документов маску можно раскрыть нажатием. При изменении списка полноэкранный просмотр может закрыться.", "Masks names and avatars in ordinary private dialog rows and search profile rows, and mutes ordinary incoming notifications. Ordinary member rows and member search use a hidden label. Text and standalone photos, videos, GIFs, documents, audio and stickers use a tap-to-reveal local cover; incoming previews are hidden in chat rows. Group typing labels use the hidden name. Photo/video grid tiles also use a local cover. Tap to reveal covered document album items. Changing the list may close fullscreen media."), false);
                button(tr("Настроить скрытых пользователей…", "Manage hidden users…"), () -> open(Page.MASK_USERS));
                label(tr("Полное скрытие пользователей (исчезновение)", "Fully hidden users (disappearance)"), true);
                label(tr("Исключает пользователя из обычного поиска профилей, автора и личный диалог из глобального поиска сообщений, основного списка чатов и обычных входящих уведомлений. В обычной истории скрывает отдельные входящие сообщения и загруженные цитаты скрытых авторов. Также скрывает участников во встроенном списке профиля группы, их входящие индикаторы набора текста и результаты поиска файлов, ссылок и музыки. Фото и видео в альбомах закрываются без удаления ячеек. Документы в альбомах закрыты без раскрытия. Строки участников скрыты в обычном списке и поиске по нему. Счётчики и экраны управления остаются без изменений.", "Excludes users from ordinary peer search, authors and private dialogs from global message search, the main chat list and ordinary incoming notifications. Ordinary history hides individual incoming messages and loaded replies to hidden authors. Also hides users in the inline group profile member list, their incoming typing indicators and file, link and music search results. Photo/video album tiles are covered without removing cells. Document album items stay covered. Ordinary member rows and member search results are hidden. Counts and management screens remain unchanged."), false);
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
                label(tr("Введите внутренние числовые ID из меню профиля: положительные для пользователей, отрицательные для чатов. Скрываются только результаты поиска по диалогу, не авторы внутри групп. История и серверные данные не изменяются.", "Enter internal numeric IDs from the profile menu: positive for users, negative for chats. Only search results belonging to those dialogs are hidden, not authors inside groups. History and server data are unchanged."), false);
                EditText dialogIds = field(tr("123, -456", "123, -456"), prefs.getString("hiddenDialogIds", ""), 16384);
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
                    if (!accountValid()) return;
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
            case APPEARANCE:
                button(tr("Сетка чатов","Chat grid"),()->MakuDialogs.grid(this,getCurrentAccount()));
                instant("disableNewsFeed",false,"Убрать ленту новостей и команды добавления каналов","Hide the news feed and add-to-feed actions");
                instant("disableReactionNotifications",false,"Скрыть индикаторы непросмотренных реакций","Hide unread reaction indicators");
                CheckBox compact = toggle(tr("Компактный список чатов", "Compact chat list"), prefs.getBoolean("compactChatList", false));
                label(tr("Уменьшает высоту диалогов в списке, папках и архиве, в том числе у форумов и сообществ. После сохранения перезапустите клиент.", "Compact rows in dialogs, folders, archive, forum and community summaries. Restart after saving."), false);
                CheckBox reactionEffects = toggle(tr("Отключить анимации реакций", "Disable reaction animations"), prefs.getBoolean("disableReactionAnimations", false));
                label(tr("Отключает большие эмодзи, эффекты частиц и обычные встроенные эффекты реакций в чатах. Реакции отправляются как обычно; эффекты платных реакций, тегов, викторин, кубиков и историй не меняются.", "Disables large emoji, particle overlays and ordinary inline chat reaction effects. Reactions are sent normally; paid reaction, tag, quiz, dice and story effects are unchanged."), false);
                button(tr("Сохранить", "Save"), () -> {
                    if (!accountValid()) return;
                    prefs.edit().putBoolean("compactChatList", compact.isChecked()).putBoolean("disableReactionAnimations", reactionEffects.isChecked()).apply();
                    finishFragment();
                });
                break;
            case MEDIA:
                label(tr("Просмотр и отправка медиа", "Media viewing and sending"), true);
                CheckBox mediaFit = toggle(tr("Всегда открывать медиа по размеру экрана", "Always open media fit to screen"), MakuSettings.alwaysZoomMediaToScreen(context, userId));
                label(tr("При выключении небольшие обычные фотографии открываются без увеличения сверх известного размера. Большие изображения вписываются в экран; ручной зум доступен. Видео и редактор работают штатно.", "When disabled, ordinary small photos do not upscale beyond their known dimensions. Large photos fit the screen; manual zoom remains available. Video and editor keep native behavior."), false);
                CheckBox mediaResolution = toggle(tr("Показывать разрешение медиа", "Show media resolution"), prefs.getBoolean("showMediaResolution", false));
                label(tr("Добавляет размер фото или метаданные видео в просмотрщике сообщений и предпросмотре неизменённых локальных медиа перед отправкой.", "Adds photo dimensions or video metadata to the message viewer and unedited local media preview before sending."), false);
                CheckBox mediaWheel = toggle(tr("Громкость колесом мыши", "Mouse wheel volume control"), prefs.getBoolean("videoVolumeWheel", false));
                label(tr("Внешняя мышь регулирует системную громкость медиа при просмотре обычного видео. Жесты пальцем не меняются.", "An external mouse adjusts system media volume while viewing ordinary video. Touch gestures are unchanged."), false);
                CheckBox fullscreenSelection = toggle(tr("Выделение медиа в просмотрщике", "Fullscreen media selection"), prefs.getBoolean("fullscreenMediaSelection", false));
                label(tr("В обычном просмотрщике можно выделять фото и видео. Для 2–100 разрешённых медиа, включая целые загруженные фото- и видеоальбомы, доступна штатная пересылка. Выбор сохраняется в чате. Неполные альбомы и смешанное выделение остаются штатными в чате.", "Select photos and videos in the ordinary viewer. For 2–100 eligible media items, including complete loaded photo/video albums, use native forwarding. Selection is retained in the chat. Partial albums and mixed selections remain native in the chat."), false);
                CheckBox mediaExpand = toggle(tr("Расширенный предпросмотр отправки", "Expanded send preview"), prefs.getBoolean("expandMediaSendDialog", false));
                label(tr("Расширяет предпросмотр и поле подписи до 6–8 строк при достаточном свободном месте, включая широкие альбомные окна. Учитывает клавиатуру, панель эмодзи и системные отступы. Лимит текста не меняется.", "Expands the preview and caption to 6–8 lines when enough free space is available, including wide landscape windows. Accounts for keyboard, emoji panel and system insets. The text limit is unchanged."), false);
                CheckBox mediaHd = toggle(tr("HD-фото по умолчанию", "HD photos by default"), prefs.getBoolean("sendMediaHighQuality", false));
                label(tr("Включает штатное HD для обычных фото и максимальный штатный пресет для нового обычного видео в предпросмотре чата. Ручной выбор сохраняется. Размер и ограничения определяет Telegram Android.", "Uses native HD for ordinary photos and the highest native preset for a new ordinary video in chat preview. Manual choices remain. Telegram Android determines output size and limits."), false);
                button(tr("Сохранить", "Save"), () -> {
                    if (!accountValid()) return;
                    prefs.edit().putBoolean("alwaysZoomMediaToScreen", mediaFit.isChecked()).putBoolean("showMediaResolution", mediaResolution.isChecked()).putBoolean("videoVolumeWheel", mediaWheel.isChecked()).putBoolean("sendMediaHighQuality", mediaHd.isChecked()).putBoolean("expandMediaSendDialog", mediaExpand.isChecked()).putBoolean("fullscreenMediaSelection", fullscreenSelection.isChecked()).apply();
                    finishFragment();
                });
                break;
            case GHOST:
                ghostControls(prefs);
                label(tr("Что остаётся видимым", "What stays visible"), true);
                label(tr("Отправка сообщений, другие устройства и сервер могут раскрыть активность. В секретных чатах и для исчезающих медиа действуют обычные отметки. После отключения режима чат может стать прочитанным.", "Sending messages, other devices and the server may reveal activity. Secret chats and disappearing media keep their usual read receipts. Turning the mode off may mark a chat as read."), false);
                label(tr("Последняя активность и время прочтения", "Last seen and read time"), true);
                label(tr("Откройте настройки Telegram, чтобы выбрать видимость последней активности и доступное скрытие времени прочтения. Это не отключает отметки о прочтении сообщений.", "Open Telegram settings to choose last-seen visibility and available read-time privacy. This does not disable read acknowledgements."), false);
                button(tr("Настройки приватности Telegram", "Telegram privacy settings"), () -> {
                    if (!accountValid() || UserConfig.selectedAccount != getCurrentAccount()) return;
                    getContactsController().loadPrivacySettings();
                    org.telegram.ui.PrivacyControlActivity nativePrivacy = new org.telegram.ui.PrivacyControlActivity(org.telegram.messenger.ContactsController.PRIVACY_RULES_TYPE_LASTSEEN);
                    nativePrivacy.setCurrentAccount(getCurrentAccount());
                    presentFragment(nativePrivacy);
                });
                label(tr("Истории", "Stories"), true);
                label(tr("Официальный режим скрытого просмотра действует по условиям Telegram Premium и с серверным ограничением времени. Не включается автоматически.", "Official story stealth mode follows Telegram Premium eligibility and server time limits. It is not activated automatically."), false);
                button(tr("Открыть режим историй Telegram", "Open Telegram story stealth mode"), () -> {
                    if (!accountValid() || UserConfig.selectedAccount != getCurrentAccount()
                            || getParentActivity() == null || getUserConfig().getCurrentUser() == null) return;
                    showDialog(new org.telegram.ui.Stories.StealthModeAlert(getParentActivity(), 0,
                            org.telegram.ui.Stories.StealthModeAlert.TYPE_FROM_DIALOGS, getResourceProvider()));
                });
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
                label(tr("Скрывает истории на поддерживаемых экранах, сохраняя настройку профиля. В настройках скрывает имя, @username и напоминание с номером телефона. В списке аккаунтов и стандартном окне выбора вместо имён показывает номера слотов. Скрывает телефон в шапке настроек и обычных строках профиля, ID профиля и аватары в списках чатов, поиске, обычной истории, шапках, поддерживаемых списках контактов и участников, основном профиле, окне пересылки, быстрых контактах и заявках на вступление (включая предпросмотр). Используются непрозрачные заглушки. Системные уведомления о сообщениях и историях заменяются общим уведомлением без текста и имени. В меню сообщения виден только счётчик прочтений. В обычном списке реакций скрыты имена и фотографии, переходы к профилям отключены. Контакты телефона и результаты поиска по номеру скрыты. Приглашения из телефонной книги и отправка карточек через меню вложений недоступны. Имена на других экранах, сообщения, открытые фото, старые записи системной истории уведомлений, другие виды уведомлений и переходы могут раскрывать данные. Перезапустите клиент после изменения. Не является полной защитой при трансляции.", "Hides stories on supported screens without changing the saved preference. Masks the settings name, username and phone reminder. Settings and the standard account picker use numbered aliases. Hides the phone in the settings header and ordinary profile rows, profile IDs, and avatars in chat lists, search rows, ordinary history, chat headers, supported contacts/member lists, main profile views, share picker, quick contacts and member requests (including preview). Uses opaque placeholders. System message and story notifications are replaced with a generic alert without message text or sender. Message read receipts show counts only. The standard reaction list hides names and images and disables profile shortcuts. Phonebook and phone search rows are hidden. Phonebook invitations and the contact attachment picker are unavailable. Names elsewhere, messages, opened photos, existing OS notification history, other notification types and transitions may expose data. Restart the client after changing. Not complete protection while streaming."), false);
                TextView streamerPreview = label(streamerPreviewText(prefs, streamer.isChecked()), false);
                streamerPreview.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
                streamer.setOnCheckedChangeListener((view, checked) -> {
                    if (!accountValid()) return;
                    streamerPreview.setText(streamerPreviewText(prefs, checked));
                });
                button(tr("Сохранить", "Save"), () -> {
                    if (!accountValid()) return;
                    boolean changed = repairStreamer || MakuSettings.streamerMode(context, userId) != streamer.isChecked();
                    prefs.edit().putBoolean("streamerMode", streamer.isChecked()).apply();
                    if (changed) getNotificationsController().showNotifications();
                    if (onSaved != null) onSaved.run();
                    finishFragment();
                });
                break;
            case CONTEXT:
                label(tr("Скрыть действия в меню сообщения", "Hide message actions"),true);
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
                instant("menuHide23",false,"Пожаловаться","Report");
                instant("menuHide27",false,"Просмотреть ответы или ветку","View replies or thread");
                instant("menuHide32",false,"Показать в теме","View in topic");
                label(tr("Скрыть при выделении сообщений","Hide when selecting messages"),true);
                instant("hideSelectionCopy",false,"Копировать","Copy");
                instant("hideSelectionShare",false,"Поделиться","Share");
                instant("hideSelectionDelete",false,"Удалить","Delete");
                instant("hideSelectionSave",false,"Сохранить","Save");
                instant("hideSelectionStar",false,"Добавить в избранное","Add to favorites");
                instant("hideSelectionEdit",false,"Редактировать","Edit");
                label(tr("Скрыть в меню чата","Hide in chat menu"),true);
                instant("hideMenuSearch",false,"Поиск","Search");
                instant("hideMenuReport",false,"Жалоба","Report");
                instant("hideMenuClear",false,"Очистить историю","Clear history");
                instant("hideMenuDelete",false,"Удалить чат или выйти","Delete chat or leave");
                instant("hideMenuBoost",false,"Поддержать группу или канал","Boost group or channel");
                instant("hideMenuDirect",false,"Личные сообщения канала","Channel direct messages");
                instant("hideMenuStories",false,"Архив историй","Story archive");
                instant("hideMenuTodo",false,"Создать список задач во вложениях","Create checklist in attachments");
                label(tr("Скрыть в списке чатов","Hide in chat list"),true);
                instant("hideMenuRead",false,"Отметить прочитанным или непрочитанным","Mark as read or unread");
                instant("hideMenuFolder",false,"Добавить в папку","Add to folder");
                instant("hideMenuBlock",false,"Заблокировать","Block");
                instant("hideMenuListClear",false,"Очистить историю или кеш","Clear history or cache");
                label(tr("Скрыть в меню редактирования текста","Hide in text editor"),true);
                instant("format_undo",false,"Отменить","Undo");
                instant("format_redo",false,"Повторить","Redo");
                instant("format_cut",false,"Вырезать","Cut");
                instant("format_copy",false,"Копировать","Copy");
                instant("format_paste",false,"Вставить","Paste");
                instant("format_delete",false,"Удалить выделенный текст","Delete selected text");
                instant("format_selectAll",false,"Выделить всё","Select all");
                label(tr("Форматирование текста","Text formatting"),true);
                instant("promoteFormattingMenu",false,"Форматирование в начале меню","Formatting at the top");
                label(tr("Скрыть в форматировании","Hide formatting actions"),true);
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
                button(tr("Вернуть все пункты","Restore all menu items"),()->{
                    if(!accountValid())return;
                    SharedPreferences.Editor restore=prefs.edit();
                    for(String key:prefs.getAll().keySet()) if(key.startsWith("menuHide")||key.startsWith("hideMenu")||key.startsWith("format_")||key.startsWith("hideSelection")||key.equals("promoteFormattingMenu"))restore.remove(key);
                    restore.apply();finishFragment();
                });
                label(tr("В меню сообщения нажмите «Скрытые действия», чтобы разово открыть остальные доступные пункты.","Tap Hidden actions in the message menu to access the remaining available commands once."),false);
                break;
            case NOTICES:
                instant("muteButton",false,"Кнопка «Тишина 30 минут»","Show mute for 30 minutes");
                instant("copyButton",false,"Копировать видимый текст уведомления","Copy visible notification text");
                instant("hideReplyButton",false,"Скрыть быстрый ответ","Hide quick reply");
                label(tr("Тишина действует на сообщения всех аккаунтов на этом устройстве. Для защищённых чатов, при блокировке и в режиме стримера копирование недоступно.","Mute applies to chat messages for all accounts here. Copy is unavailable for protected chats, while locked or in streamer mode."),false);
                button(tr("Включить уведомления сейчас","Resume notifications now"),()->{Port120.mute(false);finishFragment();});
                break;
            case RECENT:
                instant("recentReadPostsEnabled",false,"Сохранять историю на устройстве","Save history on device");
                label(tr("До 2000 постов. Сохраняются ссылки и первые 240 символов. Защищённые каналы пропускаются.","Up to 2,000 posts. Stores references and first 240 characters. Protected channels are skipped."),false);
                android.widget.RadioGroup period=new android.widget.RadioGroup(context);
                int retention=PortPolicy.hours(prefs.getInt("recentReadPostsRetentionHours",168));
                for (int h:new int[]{24,72,168}) {
                    android.widget.RadioButton item=new android.widget.RadioButton(context);
                    item.setText(h+tr(" ч"," h"));item.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
                    item.setMinHeight(AndroidUtilities.dp(48));item.setChecked(h==retention);period.addView(item);
                    item.setOnClickListener(v->{if(accountValid())prefs.edit().putInt("recentReadPostsRetentionHours",h).apply();});
                }
                content.addView(period);
                button(tr("Открыть историю","Open history"),()->RecentReads.show(this,getCurrentAccount()));
                button(tr("Очистить историю","Clear history"),()->showDialog(new android.app.AlertDialog.Builder(context)
                    .setMessage(tr("Удалить локальную историю прочитанных постов этого аккаунта?","Clear local post history for this account?"))
                    .setNegativeButton(android.R.string.cancel,null).setPositiveButton(android.R.string.ok,(d,w)->{if(accountValid())RecentReads.clear(userId);}).create()));
                break;
            case ABOUT:
                showAbout(context);
                break;
            case PROFILES: VentryProfiles.render(this); break;
            case DESIGN: design(prefs); break;
            case BACKUP: VentryBackup.render(this); break;
            case DOWNLOADS:
            case DIAGNOSTICS:
            case PERFORMANCE: VentryTools.render(this, page.name()); break;
            case UPDATES: updates(); break;
            case CLEAN:
                label(tr("Список чатов", "Chat list"), true);
                styleOption(prefs, "v3CleanStories", "Скрыть истории", "Hide stories", false);
                styleOption(prefs, "v3CleanCompose", "Скрыть кнопку нового чата", "Hide new chat button", false);
                styleOption(prefs, "v3CleanArchive", "Убрать архив из панели", "Remove archive shortcut", false);
                styleOption(prefs, "v3CleanSearch", "Скрыть подсказки поиска", "Hide search hints", false);
                label(tr("Изменения применятся при следующем открытии списка. Чаты и история поиска сохранятся.",
                         "Reopen the list to apply. Your chats and search history are preserved."), false);
                break;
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
    private VentryStyle style;
    private boolean motion;
    private String jumpTo;
    private boolean resumed;

    public static MakuSettingsActivity forSection(int account, long id, Runnable saved, String section) {
        return new MakuSettingsActivity(account, id, saved, Page.valueOf(section));
    }
    void openV3(String section) { open(Page.valueOf(section)); }

    void refreshV3State() {
        if (ghostRefresh != null) ghostRefresh.run();
        updateModeLabels();
        if (page == Page.PROFILES) refreshV3();
    }

    void refreshV3() {
        if (content == null || !accountValid() || !(content.getParent() instanceof ScrollView scroll)) return;
        int offset = scroll.getScrollY();
        VentryTools.pause(this);
        stopHiddenObservation();
        hiddenManagerRefresh = null;
        ghostRefresh = null;
        categoryRows.clear();
        groups.clear();
        pins.clear();
        scroll.removeAllViews();
        populate(scroll.getContext(), scroll);
        scroll.post(() -> scroll.scrollTo(0, offset));
        if (resumed) {
            startHiddenObservation();
            VentryTools.resume(this);
        }
    }

    @Override public int getThemedColor(int key) {
        if (style != null && style.black) {
            if (key == Theme.key_windowBackgroundGray) return Color.BLACK;
            if (key == Theme.key_windowBackgroundWhite) return 0xff101116;
            if (key == Theme.key_windowBackgroundWhiteBlackText) return 0xfff6f7fa;
            if (key == Theme.key_windowBackgroundWhiteGrayText || key == Theme.key_windowBackgroundWhiteGrayIcon)
                return 0xffb5bac7;
        }
        return super.getThemedColor(key);
    }

    private void feedback(View v) {
        if (style != null && style.haptics) v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
    }
    private void animateIcon(ImageView icon) {
        if (!motion) return;
        icon.animate().cancel();
        icon.setScaleX(0.82f);
        icon.setScaleY(0.82f);
        icon.setRotation(-8f);
        icon.animate().scaleX(1f).scaleY(1f).rotation(0).setDuration(225)
            .setInterpolator(new android.view.animation.OvershootInterpolator(1.25f)).start();
    }

    private FrameLayout shortcuts() {
        Context c = content.getContext();
        FrameLayout container = new FrameLayout(c);
        container.setTag("v3-quick");
        LinearLayout row = new LinearLayout(c);
        row.setBackground(round(surface(), 19, 19));
        int[] icons = {R.drawable.msg_speed, R.drawable.msg_contact, R.drawable.msg_colors, R.drawable.msg_download};
        String[] titles = {tr("Панель", "Actions"), tr("Режимы", "Modes"), tr("Стиль", "Style"), tr("Загрузки", "Files")};
        Page[] pages = {null, Page.PROFILES, Page.DESIGN, Page.DOWNLOADS};
        for (int i = 0; i < icons.length; i++) {
            Page target = pages[i];
            LinearLayout tile = new LinearLayout(c);
            tile.setGravity(Gravity.CENTER);
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setPadding(dp(1), dp(10), dp(1), dp(10));
            tile.setFocusable(true);
            tile.setBackground(press(Color.TRANSPARENT, 18, 18));
            ImageView icon = symbol(icons[i], accent());
            tile.addView(icon, new LinearLayout.LayoutParams(dp(28), dp(28)));
            TextView title = type(titles[i], 12, ink(), true);
            title.setGravity(Gravity.CENTER);
            title.setPadding(0, dp(4), 0, 0);
            tile.addView(title);
            tile.setOnClickListener(v -> {
                if (!accountValid()) return;
                feedback(v);
                animateIcon(icon);
                if (target == null) MakuDialogs.actions(this, getCurrentAccount());
                else open(target);
            });
            row.addView(tile, new LinearLayout.LayoutParams(0, -1, 1));
        }
        container.addView(row, new FrameLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(12);
        content.addView(container, lp);
        return container;
    }

    private int searchOptions(CharSequence query) {
        LinearLayout list = content.findViewWithTag("v3-search-results");
        list.removeAllViews();
        list.setVisibility(View.GONE);
        if (query.toString().trim().length() < 2) return 0;
        for (String[] hit : VentrySearch.hits(query.toString(), ru)) {
            Page section = Page.valueOf(hit[0]);
            TextView label = type(hit[1], 16, accent(), true);
            label.setTag("v3-hit-" + hit[0]);
            label.setFocusable(true);
            label.setMinHeight(dp(52));
            label.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            label.setPaddingRelative(dp(15), dp(12), dp(12), dp(12));
            label.setBackground(press(surface(), 14, 14));
            label.setOnClickListener(v -> {
                if (!accountValid()) return;
                feedback(v);
                if (section == Page.SIDE || section == Page.LIVE || section == Page.TOOLS || section == Page.FAVORITES) {
                    open(section);
                } else {
                    MakuSettingsActivity dest = forSection(getCurrentAccount(), userId, onSaved, hit[0]);
                    dest.jumpTo = hit[1];
                    presentFragment(dest);
                }
            });
            list.addView(label, controlLayout());
        }
        if (list.getChildCount() != 0) list.setVisibility(View.VISIBLE);
        return list.getChildCount();
    }

    private void reveal(ScrollView scroll) {
        if (jumpTo == null) return;
        String target = jumpTo;
        jumpTo = null;
        scroll.post(() -> {
            if (content == null || content.getParent() != scroll || !accountValid()) return;
            for (int i = 0; i < content.getChildCount(); i++) {
                if (!(content.getChildAt(i) instanceof TextView text) || !target.contentEquals(text.getText())) continue;
                scroll.scrollTo(0, Math.max(0, text.getTop() - dp(36)));
                text.setPressed(true);
                text.postDelayed(() -> text.setPressed(false), 850);
                text.announceForAccessibility(target);
                break;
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
            if ("v3Amoled".equals(key) || "v3Motion".equals(key) || "v3Glass".equals(key)) refreshV3();
            if (onSaved != null) onSaved.run();
        });
    }
    private void design(SharedPreferences prefs) {
        brand(tr("Оформление", "Appearance"));
        label(tr("Цвет акцента", "Accent color"), true);
        String[] names = {tr("Индиго", "Indigo"), tr("Ирис", "Iris"), tr("Ягода", "Berry"),
                tr("Янтарь", "Amber"), tr("Бирюза", "Teal")};
        LinearLayout row = new LinearLayout(content.getContext());
        row.setBackground(round(surface(), 17, 17));
        row.setPadding(0, dp(5), 0, dp(5));
        for (int i = 0; i < names.length; i++) {
            final int choice = i;
            FrameLayout box = new FrameLayout(content.getContext());
            box.setFocusable(true);
            box.setSelected(i == style.index);
            box.setContentDescription(names[i]);
            box.setTag("v3-accent-" + i);
            TextView chip = type(box.isSelected() ? "✓" : "", 20, dark() ? Color.BLACK : Color.WHITE, true);
            chip.setGravity(Gravity.CENTER);
            chip.setBackground(round((dark() ? VentryStyle.NIGHT : VentryStyle.DAY)[i], 18, 18));
            box.addView(chip, new FrameLayout.LayoutParams(dp(36), dp(36), Gravity.CENTER));
            box.setOnClickListener(v -> {
                if (accountValid() && UserConfig.selectedAccount == getCurrentAccount() && choice != style.index) {
                    feedback(v);
                    prefs.edit().putInt("v3Accent", choice).apply();
                    refreshV3();
                    if (onSaved != null) onSaved.run();
                }
            });
            row.addView(box, new LinearLayout.LayoutParams(0, dp(52), 1f));
        }
        content.addView(row, controlLayout());
        styleOption(prefs, "v3Amoled", "Чёрный фон AMOLED", "AMOLED black", false);
        styleOption(prefs, "v3Glass", "Матовое стекло", "Frosted glass", true);
        styleOption(prefs, "v3Motion", "Анимация значков", "Animate icons", true);
        styleOption(prefs, "v3Haptics", "Тактильный отклик", "Haptic feedback", true);
        label(tr("Чаты и профиль", "Chats and profile"), true);
        styleOption(prefs, "v3ChatStyle", "Стиль списка чатов", "Chat list style", false);
        styleOption(prefs, "v3ProfileStyle", "Стиль профиля", "Profile style", false);
        label(tr("Акцент выделяет закреплённые чаты, аватары становятся скруглёнными. Чёрный фон в Telegram применяется к тёмным темам при повторном открытии экрана.",
                "Pinned chats use the accent color and avatars gain rounded corners. Telegram applies black backgrounds to dark themes when screens reopen."), false);
        button(tr("Скрыть элементы интерфейса", "Hide interface elements"), () -> open(Page.CLEAN));
    }

    private void updates() {
        brand("3.0.0  ·  Telegram 13.5.0");
        label(tr("Что нового", "What's new"), true);
        label(tr("Режимы для работы и стримов, невидимка по таймеру и поиск отдельных настроек.",
                 "Privacy and streaming presets, timed ghost mode and search for individual settings."), false);
        label(tr("Чёрная тема, пять акцентов, настройка профиля и списка чатов.",
                 "Black theme, five accent colors, new profile and chat list styles."), false);
        label(tr("Очередь загрузок, диагностика, экономия энергии и перенос настроек.",
                 "Download queue, diagnostics, power saving and settings transfer."), false);
        label(tr("Обновления", "Updates"), true);
        instant("autoUpdate", false, "Проверять раз в сутки", "Check daily");
        button(tr("Проверить обновления", "Check for updates"), () -> PortUpdater.check(this, true));
        button(tr("Выбрать APK на устройстве", "Choose an APK on this device"), () -> PortUpdater.pick(this));
        label(tr("Проверка ищет доступные релизы на GitHub. Загрузка и установка требуют подтверждения.",
                 "Checks for accessible GitHub releases. Download and installation require confirmation."), false);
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
                            : tr("Если выключить опцию выше, набор текста снова будет виден.", "Typing will be visible again if you turn off the option above."));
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

    private CheckBox instant(String key,boolean fallback,String ruText,String enText) {
        SharedPreferences p=MakuSettings.prefs(content.getContext(),userId);
        CheckBox option=toggle(tr(ruText,enText),p.getBoolean(key,fallback));
        option.setOnCheckedChangeListener((view,checked)->{
            if(accountValid()) p.edit().putBoolean(key,checked).apply();
        });
        return option;
    }

    private void showAbout(Context context) {
        String version;
        try {
            android.content.pm.PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            long code = android.os.Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
            String name = info.versionName == null || info.versionName.isEmpty() ? "—" : info.versionName;
            version = name + tr("  ·  Сборка ", "  ·  Build ") + code;
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            version = tr("Версия недоступна", "Version unavailable");
        }
        brand(version);
        label(tr("Неофициальный клиент Telegram для Android.", "Unofficial Telegram client for Android."), false);
        label(tr("Обновления", "Updates"), true);
        instant("autoUpdate", false, "Проверять раз в сутки", "Check daily");
        label(tr("Загрузка начнётся только после подтверждения.", "Downloads require your confirmation."), false);
        action(R.drawable.msg_retry, tr("Проверить обновления", "Check for updates"), () -> PortUpdater.check(this,true));
        action(R.drawable.msg_download, tr("Выбрать APK на устройстве", "Choose an APK on this device"), () -> PortUpdater.pick(this));
        label(tr("Для обновления нужны тот же пакет и совместимая подпись. У тестовых сборок ключи могут отличаться. Не удаляйте приложение, чтобы не потерять локальные данные.",
                "Updates require the same package and a compatible signing identity. Test keys may differ. Do not uninstall the existing client or you may lose local data."), false);
        label(tr("О приложении", "About"), true);
        action(R.drawable.msg_info, tr("Лицензии и исходный код", "Licenses and source code"), () -> open(Page.CREDITS));
        action(R.drawable.msg_openin, tr("Релизы на GitHub", "Releases on GitHub"), () -> openAboutLink("https://github.com/lolokeksu09/MakuGram-Android/releases"));
        action(R.drawable.msg_openin, tr("Тестовые сборки", "Test builds"), () -> openAboutLink("https://github.com/lolokeksu09/MakuGram-Android/actions/workflows/android-debug.yml"));
        label(tr("Для доступа к GitHub может потребоваться вход. Тестовые сборки публикуются отдельно от релизов.",
                "You may need to sign in to GitHub. A CI build is not a release."), false);
    }

    private void showCredits() {
        brand(tr("Открытый код", "Open source"));
        label(tr("Лицензия", "License"), true);
        label(tr("Условия использования, изменения и распространения исходного кода доступны по ссылкам ниже.",
                "See the links below for terms of use, modification and distribution."), false);
        action(R.drawable.msg_openin, "GNU GPL v3", () -> openAboutLink("https://www.gnu.org/licenses/gpl-3.0.html"));
        label(tr("Исходный код", "Source code"), true);
        action(R.drawable.ventry_glyph, "VentryGram", () -> openAboutLink("https://github.com/lolokeksu09/MakuGram-Android"));
        action(R.drawable.msg_openin, "Telegram Android", () -> openAboutLink("https://github.com/TelegramMessenger/Telegram-Android"));
        label(tr("Сведения об авторах, лицензиях и сторонних компонентах приведены в репозиториях проектов.",
                "See the project repositories for contributors, licenses and third-party notices."), false);
    }

    private void openAboutLink(String url) {
        if ((page != Page.ABOUT && page != Page.CREDITS) || !accountValid() || isPaused() || getParentActivity() == null) return;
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
        label(tr("Добавляйте по @username или положительному ID. Изменения сохраняются сразу. Для нового глобального поиска повторите запрос.", "Add by @username or positive user ID. Changes save immediately. Restart a global search to refresh results."), false);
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
        label(tr("Неизвестный @username можно проверить через Telegram вручную. Отправляется только выбранный username, не весь список. Поиск по неизвестному числовому ID не выполняется.", "An unknown @username can be checked manually via Telegram. Only the chosen username is sent, not the full list. Unknown numeric IDs are not resolved."), false);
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
                return tr("Правило превышает 256 символов UTF-16 после нормализации.", "A rule exceeds 256 UTF-16 code units after normalization.");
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
        return tr("Предпросмотр: видимость после сохранения", "Preview: visibility after saving") + "\n"
                + tr("Истории: ", "Stories: ")
                + (streamer ? tr("скрыты", "hidden") : tr("по настройке профиля", "profile preference")) + "\n"
                + tr("Номер телефона в шапке настроек: ", "Phone number in settings header: ")
                + (phoneHidden ? tr("скрыт", "hidden") : tr("виден", "visible")) + "\n"
                + tr("ID в меню профиля: ", "ID in profile menu: ")
                + (profileIdVisible ? tr("виден", "visible") : tr("скрыт", "hidden")) + "\n"
                + tr("Телефонные строки профиля: ", "Profile phone rows: ")
                + (streamer ? tr("скрыты", "hidden") : tr("штатные", "native")) + "\n"
                + tr("Аватары в поддерживаемых списках: ", "Avatars in supported lists: ")
                + (streamer ? tr("заглушки", "placeholders") : tr("штатные", "native"));
    }
    private String title() {
        switch (page) {
            case MESSAGES: return tr("Сообщения", "Messages");
            case MODERATION: return tr("Модерация чатов", "Chat Moderation");
            case PRIVACY: return tr("Приватность и безопасность", "Privacy & Security");
            case PROFILE: return tr("Профиль и информация", "Profile & Info");
            case HIDDEN_DIALOGS: return tr("Скрытие пользователей", "Hidden Users");
            case MASK_USERS: return tr("Скрытые пользователи", "Hidden users");
            case FULL_USERS: return tr("Полностью скрытые", "Fully hidden users");
            case LEGACY_HIDDEN_DIALOGS: return tr("Фильтр диалогов", "Dialog filter");
            case APPEARANCE: return tr("Внешний вид", "Appearance");
            case MEDIA: return tr("Медиа", "Media");
            case GHOST: return tr("Режим невидимки", "Ghost Mode");
            case STREAMER: return tr("Режим стримера", "Streamer Mode");
            case LIVE: return tr("Живые обои", "Live wallpapers");
            case FAVORITES: return tr("Любимые каналы и чаты", "Favorite channels and chats");
            case SIDE: return tr("Боковое меню", "Side menu");
            case CONTEXT: return tr("Контекстное меню", "Context menu");
            case RECENT: return tr("Недавно прочитанные посты", "Recently read posts");
            case NOTICES: return tr("Уведомления", "Notifications");
            case TOOLS: return tr("Поиск переписок, постов и каналов", "Search chats, posts and channels");
            case ABOUT: return tr("О клиенте", "About VentryGram");
            case PROFILES: return tr("Режимы и таймер", "Modes and timer");
            case DESIGN: return tr("Стиль VentryGram", "VentryGram style");
            case CLEAN: return tr("Элементы интерфейса", "Interface elements");
            case BACKUP: return tr("Перенос настроек", "Transfer settings");
            case DOWNLOADS: return tr("Загрузки", "Downloads");
            case DIAGNOSTICS: return tr("Диагностика", "Diagnostics");
            case PERFORMANCE: return tr("Производительность", "Performance");
            case UPDATES: return tr("Обновления", "Updates");
            case CREDITS: return tr("Лицензии и исходный код", "Licenses and source code");
            default: return tr("Настройки клиента", "Client settings");
        }
    }
    private static int dp(int value) { return AndroidUtilities.dp(value); }
    private int surface() { return getThemedColor(Theme.key_windowBackgroundWhite); }
    private int ink() { return getThemedColor(Theme.key_windowBackgroundWhiteBlackText); }
    private int blend(int base, int tint, float proportion) {
        return android.graphics.Color.rgb(
                Math.round(Color.red(base) + (Color.red(tint) - Color.red(base)) * proportion),
                Math.round(Color.green(base) + (Color.green(tint) - Color.green(base)) * proportion),
                Math.round(Color.blue(base) + (Color.blue(tint) - Color.blue(base)) * proportion));
    }
    private int muted() { return blend(surface(), ink(), 0.65f); }
    private boolean dark() { return Color.green(surface()) < 128; }
    private int accent() { return (dark() ? VentryStyle.NIGHT : VentryStyle.DAY)[style == null ? 0 : style.index]; }

    private GradientDrawable round(int color, int top, int bottom) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        float t = dp(top), b = dp(bottom);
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
        identity.setMinimumHeight(dp(108));
        if (page == Page.HOME) {
            identity.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33ffffff),
                    banner, round(Color.WHITE, 22, 22)));
            identity.setOnClickListener(v -> open(Page.ABOUT));
            identity.setContentDescription("VentryGram. " + subtitle + ". " + tr("О клиенте", "About the app"));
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
        TextView byline = type(subtitle, 14, 0xffd9e7ff, false);
        byline.setPaddingRelative(0, dp(5), 0, 0);
        if (page == Page.HOME) {
            android.graphics.drawable.Drawable arrow = content.getContext().getDrawable(R.drawable.settings_arrow).mutate();
            arrow.setTint(0xffd9e7ff);
            arrow.setBounds(0, 0, dp(8), dp(12));
            arrow.setAutoMirrored(true);
            byline.setCompoundDrawablesRelative(null, null, arrow, null);
            byline.setCompoundDrawablePadding(dp(7));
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
        words.addView(name);
        words.addView(byline);
        LinearLayout column = new LinearLayout(content.getContext());
        column.addView(words, new LinearLayout.LayoutParams(0, -2, 0.72f));
        column.setWeightSum(1f);
        identity.addView(column, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_VERTICAL));
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-1, -2);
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
        button.setImageResource(compact ? R.drawable.msg_viewchats : R.drawable.msg_list);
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
                    on = mask != 0 || DesktopOptions.typingOnly(prefs, mask);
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

    private void group(String text) {
        TextView header = type(text, 15, accent(), true);
        header.setPaddingRelative(dp(7), dp(20), dp(7), dp(9));
        if (android.os.Build.VERSION.SDK_INT >= 28) header.setAccessibilityHeading(true);
        groups.add(header);
    }

    private void loadPins(SharedPreferences prefs) {
        pins.clear();
        for (String id : prefs.getString(PINS, "").split(",")) {
            for (CategoryRow row : categoryRows) {
                if (row.key.name().equals(id)) pins.add(row.key);
                if (pins.size() == PIN_LIMIT) return;
            }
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
        if (pins.isEmpty()) prefs.edit().remove(PINS).apply();
        else prefs.edit().putString(PINS, android.text.TextUtils.join(",", pins)).apply();
        arrange(prefs, status, search);
        android.widget.Toast.makeText(content.getContext(), adding
                ? tr("Раздел закреплён", "Section pinned") : tr("Раздел откреплён", "Section unpinned"),
                android.widget.Toast.LENGTH_SHORT).show();
    }

    // Reuse the same 17 views. Moving one never duplicates a search result or changes a feature flag.
    private void arrange(SharedPreferences prefs, TextView status, EditText search) {
        for (CategoryRow row : categoryRows) content.removeView(row);
        for (TextView header : groups) content.removeView(header);
        for (int i = 0; i < groups.size(); i++) {
            content.addView(groups.get(i), new LinearLayout.LayoutParams(-1, -2));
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
            hint = label(tr("Удерживайте раздел, чтобы закрепить или открепить его.", "Hold a section to pin or unpin it."), false);
            hint.setTag("pin-hint");
            hint.setTextSize(13);
        }
        hint.bringToFront();
        updateCategorySearch(categoryRows, status, search.getText());
    }
    private void updateCategorySearch(java.util.List<CategoryRow> rows, TextView status, CharSequence query) {
        if (content == null || status.getParent() != content) return;
        int visible = 0;
        int[] counts = new int[groups.size()];
        for (CategoryRow row : rows) {
            boolean matches = SettingsCategorySearch.matches(String.valueOf(row.getTag()), query);
            row.setVisibility(matches ? View.VISIBLE : View.GONE);
            if (matches) {
                counts[pins.contains(row.key) ? 0 : row.group]++;
                visible++;
            }
        }
        for (int i = 0; i < groups.size(); i++) {
            TextView header = groups.get(i);
            header.setVisibility(counts[i] > 0 ? View.VISIBLE : View.GONE);
            int position = 0;
            for (int j = content.indexOfChild(header) + 1; position < counts[i]; j++) {
                CategoryRow row = (CategoryRow) content.getChildAt(j);
                if (row.getVisibility() == View.GONE) continue;
                row.drawDivider = position < counts[i] - 1;
                row.setBackground(press(surface(), position == 0 ? 20 : 0, row.drawDivider ? 0 : 20));
                position++;
            }
        }
        int controls = searchOptions(query);
        View pinHint = content.findViewWithTag("pin-hint");
        pinHint.setVisibility(query.length() == 0 ? View.VISIBLE : View.GONE);
        status.setVisibility(query.length() == 0 ? View.GONE : View.VISIBLE);
        if (query.length() != 0) {
            if (controls > 0) status.setText(tr("Настройки", "Settings") + " · " + controls);
            else status.setText(visible == 0 ? tr("Ничего не найдено. Измените запрос.", "No results. Try another search.")
                    : tr("Найдено разделов: ", "Matching sections: ") + visible);
        }
    }

    private String categoryDetail(Page next) {
        if (next == null) return tr("В разработке", "Not ported");
        switch (next) {
            case MESSAGES: return tr("Время, пересылка, спам, валюты", "Time, forwarding, spam, currencies");
            case PRIVACY: return tr("Номер телефона и блокировки", "Phone number and blocked users");
            case MODERATION: return tr("Участники и заявки", "Members, requests, new users");
            case PROFILE: return tr("ID, истории, подписчики", "IDs, stories, subscribers");
            case HIDDEN_DIALOGS: return tr("Маскировка и фильтр диалогов", "Masking and dialog filter");
            case APPEARANCE: return tr("Список чатов и анимации", "Chat list and animations");
            case MEDIA: return tr("Качество фото и видео", "Quality, resolution, preview");
            case GHOST: return tr("Онлайн, прочтение и набор", "Presence, reads, stories and typing");
            case STREAMER: return tr("Скрытие личных данных", "Local data masking");
            case LIVE: return tr("Видео и GIF", "Video and GIF");
            case FAVORITES: return tr("Быстрый доступ и порядок", "Quick access and order");
            case SIDE: return tr("Кнопки и аккаунты", "Shortcuts and accounts");
            case CONTEXT: return tr("Действия с сообщением", "Message actions");
            case RECENT: return tr("Локальная история и поиск", "Local history and search");
            case NOTICES: return tr("Копирование, тишина, ответы", "Copy, mute, replies");
            case TOOLS: return tr("Медиа, статистика, очистка", "Media, ranking, cleanup");
            case PROFILES: return tr("Приватность и стримы", "Privacy and streaming");
            case DESIGN: return tr("AMOLED, акцент, стекло", "AMOLED, accent, glass");
            case CLEAN: return tr("Истории, кнопки и подсказки", "Stories, buttons and hints");
            case BACKUP: return tr("Экспорт и восстановление", "Export and restore");
            case DOWNLOADS: return tr("Скорость, очередь и трафик", "Speed, queue and data usage");
            case DIAGNOSTICS: return tr("Подключение и плавность", "Connection and rendering");
            case PERFORMANCE: return tr("Частота экрана и экономия энергии", "Refresh rate and power saving");
            case UPDATES: return tr("Версия и список изменений", "Version and changelog");
            case ABOUT: return tr("Версия, обновления, лицензии", "Version, updates, licenses");
            default: return "";
        }
    }

    private void category(String text, int iconRes, Page next, int tint) {
        Context context = content.getContext();
        ImageView end = symbol(R.drawable.settings_arrow, muted());
        CategoryRow row = new CategoryRow(context, next, groups.size() - 1, end);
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
        row.setTag(text + " " + description + " " + SettingsCategorySearch.aliases(next.name()));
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
    void button(String text, Runnable callback) {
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
    }
    private void action(int icon, String text, Runnable callback) {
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
    }

    CheckBox toggle(String text, boolean checked) {
        CheckBox s = new VentryToggle(content.getContext(), accent(), blend(surface(), ink(), 0.26f));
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
    private EditText field(String hint, String text, int limit) {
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
