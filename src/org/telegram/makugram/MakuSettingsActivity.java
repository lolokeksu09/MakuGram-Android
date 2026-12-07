/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.InputFilter;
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
    private enum Page { HOME, MESSAGES, PRIVACY, PROFILE, ABOUT }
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
                pending(tr("Скрытие пользователей", "Hidden Users"));
                pending(tr("Внешний вид", "Appearance"));
                pending(tr("Медиа", "Media"));
                pending(tr("Режим невидимки", "Ghost Mode"));
                pending(tr("Режим стримера", "Streamer Mode"));
                category(tr("О клиенте", "About MakuGram"), Page.ABOUT);
                label(tr("Доступные категории работают; остальные ещё переносятся.", "Available categories work; others are being ported."), false);
                break;
            case MESSAGES:
                Switch enabled = toggle(tr("Исключать спам из глобального поиска", "Exclude spam from global search"), prefs.getBoolean("filterSpamInSearch", false));
                label(tr("Локальный фильтр текста сообщений. Не удаляет историю и не меняет серверные данные. Применяется при новом поиске.", "Local message text filter. Does not delete history or change server data. Applies to a new search."), false);
                EditText rules = field(tr("Правила: спам*, *реклама*", "Rules: spam*, *advert*"), prefs.getString("spamKeywords", ""), 65536);
                EditText sample = field(tr("Текст для проверки", "Sample text"), "", 4096);
                TextView result = label("", false);
                result.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
                button(tr("Проверить", "Test"), () -> {
                    try {
                        result.setText(SpamFilter.compile(rules.getText().toString()).matches(sample.getText().toString()) ? tr("Совпадение найдено", "Match found") : tr("Совпадений нет", "No match"));
                    } catch (IllegalArgumentException e) { rules.setError(tr("Недопустимые правила", "Invalid rules")); }
                });
                button(tr("Сохранить", "Save"), () -> {
                    if (!accountValid()) return;
                    try {
                        String raw = rules.getText().toString();
                        SpamFilter.compile(raw);
                        prefs.edit().putString("spamKeywords", raw).putBoolean("filterSpamInSearch", enabled.isChecked()).apply();
                        finishFragment();
                    } catch (IllegalArgumentException e) { rules.setError(tr("Недопустимые правила", "Invalid rules")); }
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
            case ABOUT:
                label("MakuGram Android", true);
                label(tr("Независимая адаптация MakuGram 1.1.0. Основа: Telegram Android. Авторы оригинала: Mark Adderly, pon4ikisdonut и участники Telegram. GPLv3.", "Independent adaptation of MakuGram 1.1.0. Based on Telegram Android. Original authors: Mark Adderly, pon4ikisdonut and Telegram contributors. GPLv3."), false);
                break;
        }
        return fragmentView;
    }
    private String title() {
        switch (page) {
            case MESSAGES: return tr("Сообщения", "Messages");
            case PRIVACY: return tr("Приватность и безопасность", "Privacy & Security");
            case PROFILE: return tr("Профиль и информация", "Profile & Info");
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
