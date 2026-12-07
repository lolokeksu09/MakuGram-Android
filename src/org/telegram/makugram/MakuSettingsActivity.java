/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.InputFilter;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;

/** Native mobile adaptation of the MakuGram v1.1.0 settings categories. */
public final class MakuSettingsActivity extends BaseFragment {
    private enum Page { HOME, MESSAGES, PRIVACY, PROFILE, HIDDEN_DIALOGS, STREAMER, ABOUT }
    private final long userId;
    private final Runnable onSaved;
    private final Page page;
    private final boolean ru;
    private LinearLayout content;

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
        if (accountValid()) presentFragment(new MakuSettingsActivity(getCurrentAccount(), userId, onSaved, next));
    }
    @Override public View createView(Context context) {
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
        switch (page) {
            case HOME:
                label(tr("Категории настроек", "Setting Categories"), true);
                category(tr("Сообщения", "Messages"), Page.MESSAGES);
                category(tr("Приватность и безопасность", "Privacy & Security"), Page.PRIVACY);
                pending(tr("Модерация чатов", "Chat Moderation"));
                category(tr("Профиль и информация", "Profile & Info"), Page.PROFILE);
                category(tr("Скрытие пользователей", "Hidden Users"), Page.HIDDEN_DIALOGS);
                pending(tr("Внешний вид", "Appearance"));
                pending(tr("Медиа", "Media"));
                pending(tr("Режим невидимки", "Ghost Mode"));
                category(tr("Режим стримера", "Streamer Mode"), Page.STREAMER);
                category(tr("О клиенте", "About MakuGram"), Page.ABOUT);
                label(tr("Доступные категории работают; остальные ещё переносятся.", "Available categories work; others are being ported."), false);
                break;
            case MESSAGES:
                Switch enabled = toggle(tr("Исключать спам из глобального поиска", "Exclude spam from global search"), prefs.getBoolean("filterSpamInSearch", false));
                label(tr("Локальный фильтр текста сообщений. Не удаляет историю и не меняет серверные данные. Применяется при новом поиске.", "Local message text filter. Does not delete history or change server data. Applies to a new search."), false);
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
                    prefs.edit().putString("spamKeywords", raw).putBoolean("filterSpamInSearch", enabled.isChecked()).apply();
                    finishFragment();
                });
                break;
            case PRIVACY:
                Switch phone = toggle(tr("Скрывать номер в шапке настроек", "Hide phone in settings header"), prefs.getBoolean("hidePhoneNumberInSettings", false));
                button(tr("Сохранить", "Save"), () -> {
                    if (!accountValid()) return;
                    prefs.edit().putBoolean("hidePhoneNumberInSettings", phone.isChecked()).apply();
                    if (onSaved != null) onSaved.run();
                    finishFragment();
                });
                break;
            case PROFILE:
                Switch ids = toggle(tr("Показывать ID в меню профиля", "Show ID in profile menu"), prefs.getBoolean("showProfileDetails", true));
                button(tr("Сохранить", "Save"), () -> {
                    if (!accountValid()) return;
                    prefs.edit().putBoolean("showProfileDetails", ids.isChecked()).apply();
                    finishFragment();
                });
                break;
            case HIDDEN_DIALOGS:
                Switch hideDialogs = toggle(tr("Скрывать диалоги в глобальном поиске", "Hide dialogs in global search"), prefs.getBoolean("hideDialogsInSearch", false));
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
            case STREAMER:
                Switch streamer = toggle(tr("Режим стримера", "Streamer Mode"), prefs.getBoolean("streamerMode", false));
                label(tr("Скрывает номер телефона в шапке настроек и ID в меню профиля. Не скрывает аватары, переписку или остальные персональные данные. Не является полной защитой при трансляции.", "Hides the phone number in settings header and ID in the profile menu. Does not hide avatars, messages or other personal data. Not complete protection while streaming."), false);
                TextView streamerPreview = label(streamerPreviewText(prefs, streamer.isChecked()), false);
                streamerPreview.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
                streamer.setOnCheckedChangeListener((view, checked) -> {
                    if (!accountValid()) return;
                    streamerPreview.setText(streamerPreviewText(prefs, checked));
                });
                button(tr("Сохранить", "Save"), () -> {
                    if (!accountValid()) return;
                    prefs.edit().putBoolean("streamerMode", streamer.isChecked()).apply();
                    if (onSaved != null) onSaved.run();
                    finishFragment();
                });
                break;
            case ABOUT:
                label("MakuGram Android", true);
                label(tr("Независимая адаптация MakuGram 1.1.0. Основа: Telegram Android. Авторы оригинала: Mark Adderly, pon4ikisdonut и участники Telegram. GPLv3.", "Independent adaptation of MakuGram 1.1.0. Based on Telegram Android. Original authors: Mark Adderly, pon4ikisdonut and Telegram contributors. GPLv3."), false);
                break;
        }
        return fragmentView;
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
        int visibility = PrivacyPolicy.effectiveLocalVisibility(
                prefs.getBoolean("hidePhoneNumberInSettings", false),
                prefs.getBoolean("showProfileDetails", true), streamer);
        boolean phoneHidden = (visibility & PrivacyPolicy.PHONE_HEADER_HIDDEN) != 0;
        boolean profileIdVisible = (visibility & PrivacyPolicy.PROFILE_ID_VISIBLE) != 0;
        return tr("Предпросмотр: видимость после сохранения", "Preview: visibility after saving") + "\n"
                + tr("Номер телефона в шапке настроек: ", "Phone number in settings header: ")
                + (phoneHidden ? tr("скрыт", "hidden") : tr("виден", "visible")) + "\n"
                + tr("ID в меню профиля: ", "ID in profile menu: ")
                + (profileIdVisible ? tr("виден", "visible") : tr("скрыт", "hidden"));
    }
    private String title() {
        switch (page) {
            case MESSAGES: return tr("Сообщения", "Messages");
            case PRIVACY: return tr("Приватность и безопасность", "Privacy & Security");
            case PROFILE: return tr("Профиль и информация", "Profile & Info");
            case HIDDEN_DIALOGS: return tr("Скрытие пользователей", "Hidden Users");
            case STREAMER: return tr("Режим стримера", "Streamer Mode");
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
    private void category(String text, Page next) {
        button(text, () -> open(next));
    }
    private void pending(String text) {
        label(text + " · " + tr("В разработке", "Not ported"), false);
    }
    private void button(String text, Runnable callback) {
        Button b = new Button(content.getContext());
        b.setAllCaps(false);
        b.setText(text);
        b.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
        b.setBackground(Theme.createSelectorDrawable(getThemedColor(Theme.key_listSelector)));
        b.setMinHeight(AndroidUtilities.dp(48));
        b.setOnClickListener(v -> callback.run());
        content.addView(b, new LinearLayout.LayoutParams(-1, -2));
    }
    private Switch toggle(String text, boolean checked) {
        Switch s = new Switch(content.getContext());
        s.setText(text);
        s.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
        s.setChecked(checked);
        s.setMinHeight(AndroidUtilities.dp(56));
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
