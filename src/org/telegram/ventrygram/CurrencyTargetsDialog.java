/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.ventrygram;

import android.app.Activity;
import android.app.AlertDialog;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.text.InputFilter;
import org.telegram.messenger.AndroidUtilities;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Common Desktop choices and custom codes, with explicit Save and Cancel. */
public final class CurrencyTargetsDialog {
    private static final String[] COMMON = {"USD", "RUB", "UAH", "EUR", "KZT", "BYN", "TRY", "CNY", "JPY", "IDR"};
    private CurrencyTargetsDialog() {}

    public static void show(Activity activity, List<String> current, boolean ru,
                            BooleanSupplier valid, Consumer<List<String>> save) {
        show(activity, current, ru, valid, save, new CurrencyDialogs());
    }

    public static void show(Activity activity, List<String> current, boolean ru,
                            BooleanSupplier valid, Consumer<List<String>> save, CurrencyDialogs dialogs) {
        if (!dialogs.isOpen() || activity == null || activity.isFinishing() || activity.isDestroyed() || !valid.getAsBoolean()) return;
        ScrollView scroll = new ScrollView(activity);
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(AndroidUtilities.dp(20), AndroidUtilities.dp(8), AndroidUtilities.dp(20), AndroidUtilities.dp(8));
        scroll.addView(body);
        CheckBox[] checks = new CheckBox[COMMON.length];
        Locale locale = ru ? new Locale("ru") : Locale.ENGLISH;
        for (int i = 0; i < COMMON.length; i++) {
            CheckBox check = new CheckBox(activity);
            check.setText(java.util.Currency.getInstance(COMMON[i]).getDisplayName(locale) + " (" + COMMON[i] + ")");
            check.setChecked(current.contains(COMMON[i]));
            check.setMinHeight(AndroidUtilities.dp(48));
            body.addView(check);
            checks[i] = check;
        }
        TextView caption = new TextView(activity);
        caption.setText(ru ? "Другие валюты через запятую (GBP, PLN, THB, AED)" : "Other currencies, comma-separated (GBP, PLN, THB, AED)");
        body.addView(caption);
        EditText extra = new EditText(activity);
        extra.setId(android.view.View.generateViewId());
        caption.setLabelFor(extra.getId());
        extra.setHint("GBP, PLN, THB");
        extra.setSingleLine(true);
        extra.setFilters(new InputFilter[]{new InputFilter.LengthFilter(256)});
        List<String> custom = new ArrayList<>();
        for (String code : current) if (!Arrays.asList(COMMON).contains(code)) custom.add(code);
        extra.setText(String.join(",", custom));
        body.addView(extra);
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle(ru ? "Выбор валют" : "Choose currencies").setView(scroll)
                .setPositiveButton(ru ? "Сохранить" : "Save", null)
                .setNegativeButton(android.R.string.cancel, null).create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (!dialogs.showing(dialog) || !valid.getAsBoolean() || activity.isFinishing() || activity.isDestroyed()) { dialog.dismiss(); return; }
            ArrayList<String> selected = new ArrayList<>();
            for (int i = 0; i < COMMON.length; i++) if (checks[i].isChecked()) selected.add(COMMON[i]);
            try {
                List<String> result = CurrencyAmounts.mergeTargets(current, selected, extra.getText().toString());
                save.accept(result);
                dialog.dismiss();
            } catch (IllegalArgumentException invalid) {
                extra.setError(ru ? "Укажите до 12 действующих кодов валют, например GBP, PLN" : "Enter up to 12 valid currency codes, e.g. GBP, PLN");
            }
        }));
        dialogs.present(dialog);
    }
}
