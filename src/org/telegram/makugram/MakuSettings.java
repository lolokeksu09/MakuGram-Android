/* MakuGram Android adaptation. SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.text.InputFilter;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import org.telegram.ui.ActionBar.Theme;

/** Account-scoped local settings. Does not modify server data or intercept messages. */
public final class MakuSettings {
    private MakuSettings() {}
    private static SharedPreferences prefs(Context context, long userId) {
        if (userId <= 0) throw new IllegalArgumentException("Invalid user ID");
        return context.getSharedPreferences("makugram_user_" + userId, Context.MODE_PRIVATE);
    }
    public static boolean hidePhoneInSettings(Context context, long userId) {
        return userId > 0 && prefs(context, userId).getBoolean("hidePhoneNumberInSettings", false);
    }
    public static void show(Activity activity, long userId, boolean russian, Runnable onSaved) {
        if (activity == null || activity.isFinishing() || userId <= 0) return;
        SharedPreferences preferences = prefs(activity, userId);
        int style = Theme.isCurrentThemeDark() ? android.R.style.Theme_Material_Dialog_Alert : android.R.style.Theme_Material_Light_Dialog_Alert;
        AlertDialog.Builder builder = new AlertDialog.Builder(activity, style);
        Context context = builder.getContext();
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        int padding = Math.round(20 * context.getResources().getDisplayMetrics().density);
        content.setPadding(padding, padding / 2, padding, padding);
        CheckBox hide = new CheckBox(context);
        hide.setText(tr(russian, "Скрывать номер в шапке настроек", "Hide phone in settings header"));
        hide.setChecked(preferences.getBoolean("hidePhoneNumberInSettings", false));
        content.addView(hide);
        TextView label = new TextView(context);
        label.setText(tr(russian, "Локальный спам-фильтр — проверка правил (чаты пока не фильтруются)", "Local spam filter — rule preview (chat filtering not connected yet)"));
        content.addView(label);
        EditText rules = new EditText(context);
        rules.setHint(tr(russian, "Правила: спам*, *реклама*", "Rules: spam*, *advert*"));
        rules.setFilters(new InputFilter[]{new InputFilter.LengthFilter(65536)});
        rules.setText(preferences.getString("spamKeywords", ""));
        rules.setMinLines(2);
        rules.setMaxLines(5);
        content.addView(rules);
        EditText sample = new EditText(context);
        sample.setHint(tr(russian, "Текст для проверки", "Sample text"));
        sample.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4096)});
        sample.setMaxLines(4);
        content.addView(sample);
        TextView result = new TextView(context);
        result.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
        content.addView(result);
        ScrollView scroll = new ScrollView(context);
        scroll.addView(content, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        AlertDialog dialog = builder.setTitle(tr(russian, "Функции MakuGram", "MakuGram Features"))
            .setView(scroll)
            .setNegativeButton(android.R.string.cancel, null)
            .setNeutralButton(tr(russian, "Проверить", "Test"), null)
            .setPositiveButton(tr(russian, "Сохранить", "Save"), null).create();
        dialog.setOnShowListener(ignored -> {
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                try {
                    boolean matched = SpamFilter.compile(rules.getText().toString()).matches(sample.getText().toString());
                    result.setText(matched ? tr(russian,"Совпадение найдено","Match found") : tr(russian,"Совпадений нет","No match"));
                } catch (IllegalArgumentException e) {
                    rules.setError(tr(russian,"Слишком много правил или слишком длинное правило","Too many or too long rules"));
                }
            });
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                try {
                    SpamFilter.compile(rules.getText().toString());
                    preferences.edit().putBoolean("hidePhoneNumberInSettings", hide.isChecked())
                        .putString("spamKeywords", rules.getText().toString()).apply();
                    dialog.dismiss();
                    onSaved.run();
                } catch (IllegalArgumentException e) {
                    rules.setError(tr(russian,"Слишком много правил или слишком длинное правило","Too many or too long rules"));
                }
            });
        });
        dialog.show();
    }
    private static String tr(boolean ru, String russian, String english) { return ru ? russian : english; }
}
