/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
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
    private enum Page { HOME, MESSAGES, PRIVACY, MODERATION, PROFILE, HIDDEN_DIALOGS, MASK_USERS, FULL_USERS, LEGACY_HIDDEN_DIALOGS, APPEARANCE, MEDIA, GHOST, STREAMER, ABOUT, LIVE, FAVORITES, SIDE, CONTEXT, RECENT, NOTICES, TOOLS }
    private final long userId;
    private final Runnable onSaved;
    private final Page page;
    private final boolean ru;
    private LinearLayout content;
    private final java.util.ArrayList<View> categoryRows = new java.util.ArrayList<>();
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
    private String tr(String russian, String english) { return ru ? russian : english; }
    private boolean accountValid() {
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
        if (hiddenManagerRefresh != null && !accountValid()) hiddenManagerRefresh.run();
        if (ghostRefresh != null) ghostRefresh.run();
        startHiddenObservation();
    }

    private CurrencyDialogs calculatorDialogs;

    private void closeCalculator() {
        if (calculatorDialogs != null) calculatorDialogs.close();
        calculatorDialogs = null;
    }

    @Override public void onPause() {
        stopHiddenObservation();
        closeCalculator();
        super.onPause();
    }

    @Override public void clearViews() {
        stopHiddenObservation();
        closeCalculator();
        hiddenManagerRefresh = null;
        ghostRefresh = null;
        categoryRows.clear();
        content = null;
        super.clearViews();
    }

    @Override public void onFragmentDestroy() {
        stopHiddenObservation();
        closeCalculator();
        hiddenManagerRefresh = null;
        ghostRefresh = null;
        categoryRows.clear();
        super.onFragmentDestroy();
    }

    @Override public View createView(Context context) {
        stopHiddenObservation();
        hiddenManagerRefresh = null;
        ghostRefresh = null;
        categoryRows.clear();
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setTitle(title());
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) { if (id == -1) finishFragment(); }
        });
        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundWhite));
        content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        int p = AndroidUtilities.dp(16);
        content.setPadding(p, p, p, p);
        scroll.addView(content, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        fragmentView = scroll;
        if (!accountValid()) {
            label(tr("Аккаунт недоступен", "Account unavailable"), true);
            return fragmentView;
        }
        SharedPreferences prefs = MakuSettings.prefs(context, userId);
        try {
        switch (page) {
            case HOME:
                label(tr("Категории настроек", "Setting Categories"), true);
                EditText categorySearch = new EditText(context);
                categorySearch.setSingleLine(true);
                categorySearch.setTextSize(16);
                categorySearch.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
                categorySearch.setHintTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText));
                categorySearch.setHint(tr("Поиск по разделам", "Search categories"));
                categorySearch.setFilters(new InputFilter[]{new InputFilter.LengthFilter(120)});
                categorySearch.setSaveEnabled(false);
                categorySearch.setMinHeight(AndroidUtilities.dp(48));
                content.setFocusableInTouchMode(true);
                content.requestFocus();
                content.addView(categorySearch, new LinearLayout.LayoutParams(-1, -2));
                // Desktop v1.2 categories with Android adaptations.
                category(tr("Сообщения", "Messages"), R.drawable.maku_menu_chats, Page.MESSAGES);
                category(tr("Приватность и безопасность", "Privacy & Security"), R.drawable.maku_menu_lock, Page.PRIVACY);
                category(tr("Модерация чатов", "Chat Moderation"), R.drawable.maku_menu_admin, Page.MODERATION);
                category(tr("Профиль и информация", "Profile & Info"), R.drawable.maku_menu_profile, Page.PROFILE);
                category(tr("Скрытие пользователей", "Hidden Users"), R.drawable.maku_menu_spoiler_on, Page.HIDDEN_DIALOGS);
                category(tr("Внешний вид", "Appearance"), R.drawable.maku_menu_colors, Page.APPEARANCE);
                category(tr("Живые обои", "Live wallpapers"), R.drawable.maku_menu_image, Page.LIVE);
                category(tr("Любимые каналы и чаты", "Favorite channels and chats"), R.drawable.maku_menu_chats, Page.FAVORITES);
                category(tr("Боковое меню", "Side menu"), R.drawable.maku_menu_colors, Page.SIDE);
                category(tr("Контекстное меню", "Context menu"), R.drawable.maku_menu_permissions, Page.CONTEXT);
                category(tr("Недавно прочитанные посты", "Recently read posts"), R.drawable.maku_menu_info, Page.RECENT);
                category(tr("Медиа", "Media"), R.drawable.maku_menu_image, Page.MEDIA);
                category(tr("Уведомления", "Notifications"), R.drawable.maku_menu_spoiler_on, Page.NOTICES);
                category(tr("Поиск переписок, постов и каналов", "Search chats, posts and channels"), R.drawable.maku_menu_admin, Page.TOOLS);
                category(tr("Режим невидимки", "Ghost Mode"), R.drawable.maku_menu_stealth, Page.GHOST);
                category(tr("Режим стримера", "Streamer Mode"), R.drawable.maku_menu_permissions, Page.STREAMER);
                category(tr("О клиенте", "About MakuGram"), R.drawable.maku_menu_info, Page.ABOUT);
                TextView categoryStatus = label("", false);
                categoryStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
                final java.util.ArrayList<View> rows = new java.util.ArrayList<>(categoryRows);
                updateCategorySearch(rows, categoryStatus, "");
                categorySearch.addTextChangedListener(new TextWatcher() {
                    @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                    @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                        updateCategorySearch(rows, categoryStatus, s);
                    }
                    @Override public void afterTextChanged(Editable s) {}
                });
                break;
            case MESSAGES:
                instant("replyPrivatelyEnabled",false,"Ответить лично из группы","Reply privately from a group");
                CheckBox unread = toggle(tr("Кнопка непрочитанных чатов", "Unread chats button"), prefs.getBoolean("showUnreadFilterButton", true));
                label(tr("Кнопка в основном списке переключает все чаты и непрочитанные. Режим MakuGram временный; штатные настройки папок сохраняются.", "A main-list button switches between all chats and unread chats. MakuGram mode is temporary; native folder settings are retained."), false);
                CheckBox withoutAuthor = toggle(tr("Переслать без автора", "Forward without author"), prefs.getBoolean("forwardWithoutAuthor", true));
                label(tr("Одиночные сообщения, целые фото/видеоальбомы и выделение до 1000 допустимых сообщений при расширенном выделении. Для пакета выберите один обычный чат: откроется штатный черновик.", "Single messages, complete photo/video albums and selections of up to 1000 eligible messages with expanded selection. For a batch, choose one ordinary chat to open the native draft."), false);
                label(tr("Добавляет отдельное действие в меню обычного одиночного текста, фото или видео. Штатные запреты пересылки сохраняются.", "Adds a separate action to the menu of ordinary standalone text, photo or video. Native forwarding restrictions are retained."), false);
                CheckBox expandedSelection = toggle(tr("Выделение до 1000 сообщений", "Select up to 1000 messages"), prefs.getBoolean("increaseMessageSelectLimit", true));
                label(tr("В обычном чате можно переслать до 1000 отдельных сообщений в один чат или удалить их с подтверждением, если есть права. Для некоторых действий остаётся лимит 100.", "Forward up to 1000 individual messages to one chat or delete them with confirmation and permission. Some actions keep the limit of 100."), false);
                CheckBox exactTime = toggle(tr("Точное время сообщений (с секундами)", "Exact message time (with seconds)"), prefs.getBoolean("showExactTime", false));
                label(tr("Время отправки обычных сообщений в формате ЧЧ:ММ:СС. Применяется при повторном открытии чата. Особые метки времени сохраняются.", "Ordinary message send times use HH:mm:ss. Reopen the chat to apply. Special timestamp labels are preserved."), false);
                CheckBox periodDelete = toggle(tr("Удаление моих сообщений за период", "Delete my messages by period"), MakuSettings.quickMassDeleteMyMessages(getContext(), userId));
                label(tr("В меню обычной супергруппы: сегодня, 7 дней, 30 дней или вся загруженная история. До 1000 уже загруженных собственных сообщений за подтверждение. Удаление для всех; восстановление не гарантируется.", "In ordinary supergroup menus: today, 7 days, 30 days or all loaded history. Up to 1000 loaded messages of your own per confirmation. Deletes for everyone; recovery is not guaranteed."), false);
                CheckBox historySpam = toggle(tr("Скрывать спам в истории", "Hide spam in chat history"), prefs.getBoolean("spamFilterEnabled", false));
                label(tr("Локальная фильтрация входящих сообщений. Исходная история не удаляется.", "Filter incoming messages locally. Original history is retained."),false);
                CheckBox enabled = toggle(tr("Исключать спам из глобального поиска", "Exclude spam from global search"), prefs.getBoolean("filterSpamInSearch", false));
                label(tr("Локальный фильтр текста сообщений. Не удаляет историю и не меняет серверные данные. Применяется при новом поиске.", "Local message text filter. Does not delete history or change server data. Applies to a new search."), false);
                CheckBox currencies = toggle(tr("Конвертер валют", "Currency converter"), prefs.getBoolean("currencyConverter", false));
                label(tr("Нажмите на подчёркнутую сумму или откройте пункт конвертации в меню сообщения. Распознаются суммы в обычных и форматированных текстах, исключая скрытые и семантические фрагменты. По выбору суммы загружаются общие курсы ExchangeRate-API; текст и сумма не отправляются.", "Tap an underlined amount or use the message context menu. Recognizes amounts in ordinary and formatted text, excluding hidden or semantic spans. Selecting an amount fetches general ExchangeRate-API rates; text and amount are not sent."), false);
                EditText currencyTargets = field(tr("Целевые валюты (USD,RUB,KZT)", "Target currencies (USD,RUB,KZT)"), String.join(",", MakuSettings.currencyTargets(getContext(), userId)), 256);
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
                CheckBox newbieBadge = toggle(tr("Бейдж «Новичок» в чатах", "Newbie badge in chats"), MakuSettings.showNewbieBadge(getContext(), userId));
                label(tr("Показывает статус рядом с именем, если известна дата вступления. Применяется при повторном открытии чата; неизвестные даты не угадываются.", "Shows a badge next to the name when a join date is available. Reopen the chat to apply; unknown dates are not inferred."), false);
                instant("newbieIdEstimate",false,"«Новичок?» по ID при неизвестной дате","Estimate by ID when join date is unknown");
                label(tr("Знак вопроса указывает на приблизительную оценку из MakuGram 1.2.0. ID не подтверждает дату вступления.", "A question mark indicates the MakuGram 1.2.0 estimate. An ID cannot establish the date someone joined."),false);
                EditText newbieDays = field(tr("Период новичка (1–36500 дней)", "Newbie period (1–36500 days)"), Integer.toString(MakuSettings.newbiePeriodDays(getContext(), userId)), 5);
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
                CheckBox mediaFit = toggle(tr("Всегда открывать медиа по размеру экрана", "Always open media fit to screen"), MakuSettings.alwaysZoomMediaToScreen(getContext(), userId));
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
                label(tr("Границы невидимки", "Ghost mode limits"), true);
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
        }
        } catch (ClassCastException invalid) {
            // Do not display default values as if they were saved settings, or overwrite bad data.
            content.removeAllViews();
            label(tr("Ошибка типа сохранённых настроек. Данные не изменены.", "Stored settings have an invalid type. Data has not been changed."), true);
        }
        return fragmentView;
    }
    private TextView ghostHint(String text) {
        TextView hint = label(text, false);
        hint.setPaddingRelative(AndroidUtilities.dp(32), 0, 0, AndroidUtilities.dp(8));
        return hint;
    }

    private void ghostControls(SharedPreferences p) {
        CheckBox master = toggle(tr("Полная невидимка", "Full ghost mode"), false);
        ghostHint(tr("Управляет четырьмя настройками ниже. Изменения сохраняются сразу.",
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
        label("MakuGram Android", true);
        label(tr("Независимый Android-порт MakuGram. Не является официальным клиентом Telegram или оригинальным MakuGram.", "Independent Android port of MakuGram. Not the official Telegram client or original MakuGram."), false);
        try {
            android.content.pm.PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            long code = android.os.Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
            String name = info.versionName == null || info.versionName.isEmpty() ? "—" : info.versionName;
            label(tr("Установленная версия: ", "Installed version: ") + name + " (" + code + ")", false);
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            label(tr("Установленная версия недоступна", "Installed version unavailable"), false);
        }
        label(tr("Источник: MakuGram Desktop 1.2.0; база: Telegram Android 13.4.4.", "Source: MakuGram Desktop 1.2.0; base: Telegram Android 13.4.4."), false);
        label(tr("Автор оригинала: Mark Adderly. Благодарность за функции и улучшения: pon4ikisdonut (MakuGramR) и участники Telegram. GPLv3.", "Original author: Mark Adderly. Thanks for features and improvements: pon4ikisdonut (MakuGramR) and Telegram contributors. GPLv3."), false);
        button(tr("GitHub оригинала", "Original project on GitHub"), () -> openAboutLink("https://github.com/MarkAdderly/MakuGram"));
        button(tr("Telegram-канал автора", "Author's Telegram channel"), () -> openAboutLink("https://t.me/adderly324"));
        button(tr("YouTube-канал автора", "Author's YouTube channel"), () -> openAboutLink("https://youtube.com/@makuadarii"));
        button(tr("Поддержать автора оригинала", "Support the original author"), () -> openAboutLink("https://boosty.to/adderly"));
        label(tr("Обновления Android-порта", "Android port updates"), true);
        instant("autoUpdate",false,"Проверять GitHub раз в сутки","Check GitHub daily");
        label(tr("Загрузка после подтверждения. Android проверит пакет, версию и подпись.","Downloads require confirmation. Package, version and signature are checked."),false);
        button(tr("Проверить и установить обновление","Check and install update"),()->PortUpdater.check(this,true));
        button(tr("Проверить APK с устройства","Check APK from device"),()->PortUpdater.pick(this));
        button(tr("Все релизы Android", "All Android releases"), () -> openAboutLink("https://github.com/lolokeksu09/MakuGram-Android/releases"));
        button(tr("Проверить тестовые сборки", "Check test builds"), () -> openAboutLink("https://github.com/lolokeksu09/MakuGram-Android/actions/workflows/android-debug.yml"));
        label(tr("Откроется GitHub в браузере; может потребоваться вход с доступом к репозиторию. Если релизов нет, обновление не опубликовано. Сборка CI не является релизом.", "GitHub opens in the browser; signing in with repository access may be required. If no releases are listed, no update has been published. A CI build is not a release."), false);
        label(tr("Устанавливайте APK только из доверенного источника с тем же именем пакета и совместимой подписью. Тестовые сборки могут иметь разные ключи. Не удаляйте установленный клиент ради обновления: это может привести к потере локальных данных.", "Install APKs only from a trusted source with the same package name and compatible signing identity. Test builds may use different keys. Do not uninstall the existing client to update: local data may be lost."), false);
        button(tr("Репозиторий Android-порта (ограниченный доступ)", "Android port repository (restricted access)"), () -> openAboutLink("https://github.com/lolokeksu09/MakuGram-Android"));
    }

    private void openAboutLink(String url) {
        if (page != Page.ABOUT || !accountValid() || isPaused() || getParentActivity() == null) return;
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
                    org.telegram.tgnet.TLRPC.User user = cachedHiddenUser(key);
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

    private static boolean hiddenUsernameMatches(org.telegram.tgnet.TLRPC.User user, String key) {
        if (user == null || user.id <= 0 || !key.startsWith("@")) return false;
        String username = key.substring(1);
        if (user.username != null && username.equalsIgnoreCase(user.username)) return true;
        if (user.usernames != null) {
            for (org.telegram.tgnet.TLRPC.TL_username alias : user.usernames) {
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
        org.telegram.tgnet.TLRPC.TL_contacts_resolveUsername request = new org.telegram.tgnet.TLRPC.TL_contacts_resolveUsername();
        request.username = key.substring(1);
        lookup.requestId = getConnectionsManager().sendRequest(request, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            if (hiddenLookup != lookup) return;
            hiddenLookup = null;
            if (isPaused() || observedHiddenPrefs == null || !hiddenCardAvailable(context, mode, key, addedAt)) {
                hiddenLookupStatus = "";
                if (!isPaused() && hiddenManagerRefresh != null) hiddenManagerRefresh.run();
                return;
            }
            org.telegram.tgnet.TLRPC.User resolved = null;
            if (error == null && response instanceof org.telegram.tgnet.TLRPC.TL_contacts_resolvedPeer) {
                org.telegram.tgnet.TLRPC.TL_contacts_resolvedPeer result = (org.telegram.tgnet.TLRPC.TL_contacts_resolvedPeer) response;
                if (result.peer instanceof org.telegram.tgnet.TLRPC.TL_peerUser && result.users != null) {
                    for (org.telegram.tgnet.TLRPC.User candidate : result.users) {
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

    private org.telegram.tgnet.TLRPC.User cachedHiddenUser(String key) {
        org.telegram.messenger.MessagesController controller = org.telegram.messenger.MessagesController.getInstance(getCurrentAccount());
        if (!key.startsWith("@")) return controller.getUser(Long.parseLong(key));
        org.telegram.tgnet.TLRPC.User user = controller.getUser(key.substring(1));
        return hiddenUsernameMatches(user, key) && user.id != userId ? user : null;
    }

    private static String hiddenCardName(org.telegram.tgnet.TLRPC.User user) {
        return ((user.first_name == null ? "" : user.first_name) + " " + (user.last_name == null ? "" : user.last_name)).trim();
    }

    private static String hiddenCardUsername(org.telegram.tgnet.TLRPC.User user) {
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
        org.telegram.tgnet.TLRPC.User user = cachedHiddenUser(key);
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
            case ABOUT: return tr("О клиенте", "About MakuGram");
            default: return tr("Функции MakuGram", "MakuGram Features");
        }
    }
    private TextView label(String text, boolean heading) {
        TextView v = new TextView(content.getContext());
        v.setText(text);
        v.setTextSize(heading ? 18 : 14);
        v.setTextColor(getThemedColor(heading ? Theme.key_windowBackgroundWhiteBlackText : Theme.key_windowBackgroundWhiteGrayText));
        v.setPadding(0, AndroidUtilities.dp(10), 0, AndroidUtilities.dp(10));
        content.addView(v, new LinearLayout.LayoutParams(-1, -2));
        return v;
    }
    private void updateCategorySearch(java.util.List<View> rows, TextView status, CharSequence query) {
        int visible = 0;
        for (View row : rows) {
            boolean matches = SettingsCategorySearch.matches(String.valueOf(row.getTag()), query);
            row.setVisibility(matches ? View.VISIBLE : View.GONE);
            if (matches) visible++;
        }
        status.setText(visible == 0 ? tr("Разделы не найдены. Измените запрос.", "No categories found. Try another query.")
                : tr("Разделов: ", "Categories: ") + visible + " / " + rows.size());
    }

    private String categoryDetail(Page next) {
        if (next == null) return tr("В разработке", "Not ported");
        switch (next) {
            case MESSAGES: return tr("Время, пересылка, спам, валюты", "Time, forwarding, spam, currencies");
            case PRIVACY: return tr("Номер телефона и блокировки", "Phone number and blocked users");
            case MODERATION: return tr("Участники, заявки, новые пользователи", "Members, requests, new users");
            case PROFILE: return tr("ID, истории, подписчики", "IDs, stories, subscribers");
            case HIDDEN_DIALOGS: return tr("MASK, FULL, фильтр диалогов", "MASK, FULL, dialog filter");
            case APPEARANCE: return tr("Список чатов и анимации", "Chat list and animations");
            case MEDIA: return tr("Качество, разрешение, предпросмотр", "Quality, resolution, preview");
            case GHOST: return tr("Онлайн, прочтение, истории и набор", "Presence, reads, stories and typing");
            case STREAMER: return tr("Локальная маскировка данных", "Local data masking");
            case LIVE: return tr("Видео и GIF", "Video and GIF");
            case FAVORITES: return tr("Быстрый доступ и порядок", "Quick access and order");
            case SIDE: return tr("Кнопки и аккаунты", "Shortcuts and accounts");
            case CONTEXT: return tr("Действия с сообщением", "Message actions");
            case RECENT: return tr("Локальная история и поиск", "Local history and search");
            case NOTICES: return tr("Копирование, тишина, ответы", "Copy, mute, replies");
            case TOOLS: return tr("Медиа, статистика, очистка", "Media, ranking, cleanup");
            case ABOUT: return tr("Версия, исходники, сборки", "Version, source, builds");
            default: return "";
        }
    }

    private void category(String text, int iconRes, Page next) {
        Context context = content.getContext();
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(AndroidUtilities.dp(64));
        row.setPaddingRelative(AndroidUtilities.dp(8), AndroidUtilities.dp(10),
                AndroidUtilities.dp(8), AndroidUtilities.dp(10));
        ImageView icon = new ImageView(context);
        icon.setImageBitmap(desktopIcon(iconRes));
        icon.setColorFilter(getThemedColor(Theme.key_windowBackgroundWhiteGrayIcon));
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(AndroidUtilities.dp(24), AndroidUtilities.dp(24));
        iconParams.setMarginEnd(AndroidUtilities.dp(18));
        row.addView(icon, iconParams);
        LinearLayout words = new LinearLayout(context);
        words.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(context);
        title.setText(text);
        title.setTextSize(16);
        title.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
        words.addView(title, new LinearLayout.LayoutParams(-1, -2));
        String description = categoryDetail(next);
        TextView detail = new TextView(context);
        detail.setText(description);
        detail.setTextSize(13);
        detail.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText));
        words.addView(detail, new LinearLayout.LayoutParams(-1, -2));
        row.setTag(text + " " + description);
        if (next == null) {
            row.setAlpha(0.65f);
        } else {
            row.setBackground(Theme.createSelectorDrawable(getThemedColor(Theme.key_listSelector)));
            row.setOnClickListener(v -> open(next));
            row.setFocusable(true);
        }
        row.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
        content.addView(row, new LinearLayout.LayoutParams(-1, -2));
        categoryRows.add(row);
    }

    /** Qt's white-on-black icon masks become alpha masks before theme tinting. */
    private Bitmap desktopIcon(int iconRes) {
        Bitmap source = BitmapFactory.decodeResource(content.getResources(), iconRes);
        int width = source.getWidth(), height = source.getHeight();
        int[] pixels = new int[width * height];
        source.getPixels(pixels, 0, width, 0, 0, width, height);
        for (int i = 0; i < pixels.length; i++) {
            int p = pixels[i];
            int luminance = (Color.red(p) + Color.green(p) + Color.blue(p)) / 3;
            pixels[i] = Color.argb(Color.alpha(p) * luminance / 255, 255, 255, 255);
        }
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888);
    }
    private void button(String text, Runnable callback) {
        Button b = new Button(content.getContext());
        b.setAllCaps(false);
        b.setText(text);
        b.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteValueText));
        b.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        b.setBackground(Theme.createSelectorDrawable(getThemedColor(Theme.key_listSelector)));
        b.setMinHeight(AndroidUtilities.dp(48));
        b.setOnClickListener(v -> callback.run());
        content.addView(b, new LinearLayout.LayoutParams(-1, -2));
    }
    private CheckBox toggle(String text, boolean checked) {
        CheckBox s = new CheckBox(content.getContext());
        s.setText(text);
        s.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
        s.setChecked(checked);
        s.setTextSize(16);
        s.setButtonTintList(new ColorStateList(
                new int[][] {{android.R.attr.state_checked}, {}},
                new int[] {getThemedColor(Theme.key_windowBackgroundWhiteValueText),
                        getThemedColor(Theme.key_windowBackgroundWhiteGrayIcon)}));
        s.setMinHeight(AndroidUtilities.dp(48));
        content.addView(s, new LinearLayout.LayoutParams(-1, -2));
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
        content.addView(e, new LinearLayout.LayoutParams(-1, -2));
        return e;
    }
}
