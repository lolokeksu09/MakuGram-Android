/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

import android.app.Activity;
import android.content.Intent;
import android.content.Context;
import java.util.ArrayList;
import java.util.function.Predicate;
import android.net.Uri;
import org.telegram.messenger.AndroidUtilities;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.math.BigDecimal;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.net.ssl.HttpsURLConnection;

/** Rates only; the fixed URL never includes message content, amount, account or target. */
public final class CurrencyRates {
    private static final String ENDPOINT = "https://open.er-api.com/v6/latest/USD";
    private static final String PROVIDER = "https://www.exchangerate-api.com/";
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private static CurrencySnapshot cache;
    private static long retryAfter;
    private CurrencyRates() {}

    private static long nowSeconds() {
        return System.currentTimeMillis() / 1000;
    }

    private static CurrencySnapshot fetch(Context context) throws Exception {
        long now = nowSeconds();
        if (cache == null) {
            try {
                String saved = context.getSharedPreferences("maku_currency_rates_v1", Context.MODE_PRIVATE).getString("snapshot", "");
                if (!saved.isEmpty() && saved.length() <= 131072) cache = CurrencySnapshot.parse(saved, now);
            } catch (Exception ignored) { /* Invalid/expired disk cache is never a quote. */ }
        }
        if (cache != null && cache.current(nowSeconds())) return cache;
        long elapsed = android.os.SystemClock.elapsedRealtime();
        if (elapsed < retryAfter) throw new IllegalStateException("Retry later");
        retryAfter = elapsed + 20 * 60_000L;
        HttpsURLConnection connection = (HttpsURLConnection) new URL(ENDPOINT).openConnection();
        try {
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(6000);
            connection.setReadTimeout(6000);
            if (connection.getResponseCode() != 200) throw new IllegalStateException("Rate provider unavailable");
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            try (InputStream input = connection.getInputStream()) {
                byte[] buffer = new byte[4096];
                int n;
                while ((n = input.read(buffer)) != -1) {
                    if (body.size() + n > 131072) throw new IllegalStateException("Response too large");
                    body.write(buffer, 0, n);
                }
            }
            String raw = new String(body.toByteArray(), StandardCharsets.UTF_8);
            cache = CurrencySnapshot.parse(raw, nowSeconds());
            context.getSharedPreferences("maku_currency_rates_v1", Context.MODE_PRIVATE).edit().putString("snapshot", raw).apply();
            retryAfter = 0;
            return cache;
        } finally {
            connection.disconnect();
        }
    }

    /** Standalone preview uses the unsaved target list and never writes an account preference. */
    public static void calculator(Activity activity, List<String> draft, boolean ru,
                                  java.util.function.BooleanSupplier valid, CurrencyDialogs dialogs) {
        if (!dialogs.isOpen() || activity == null || activity.isFinishing() || activity.isDestroyed()
                || !valid.getAsBoolean()) return;
        List<String> targets = new ArrayList<>(draft);
        android.widget.EditText input = new android.widget.EditText(activity);
        input.setSingleLine(true);
        input.setSaveEnabled(false);
        input.setHint(ru ? "100 USD или 3 тысячи рублей" : "100 USD or 20 EUR");
        input.setContentDescription(ru ? "Сумма и валюта" : "Amount and currency");
        input.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE
                | android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(activity)
                .setTitle(ru ? "Конвертер валют" : "Currency converter")
                .setMessage((ru ? "Валюты расчёта: " : "Convert to: ") + String.join(", ", targets)
                        + (ru ? "\nExchangeRate-API получит только запрос курсов." : "\nOnly the rates request goes to ExchangeRate-API."))
                .setView(input)
                .setPositiveButton(ru ? "Рассчитать" : "Convert", null)
                .setNegativeButton(android.R.string.cancel, null).create();
        dialog.setOnShowListener(ignored -> {
            android.widget.Button button = dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE);
            button.setOnClickListener(v -> {
                if (!dialogs.isOpen() || !valid.getAsBoolean()) { dialog.dismiss(); return; }
                CurrencyAmounts.Amount amount = CurrencyAmounts.manual(input.getText().toString());
                if (amount == null) {
                    input.setError(ru ? "Введите одну сумму, например 100 USD" : "Enter one amount, e.g. 100 USD");
                    return;
                }
                if (targets.size() == 1 && targets.contains(amount.code)) {
                    input.setError(ru ? "Выберите другую исходную валюту" : "Choose another source currency");
                    return;
                }
                dialog.dismiss();
                preview(activity, amount, targets, ru, valid, dialogs);
            });
            input.setOnEditorActionListener((view, action, event) ->
                    action == android.view.inputmethod.EditorInfo.IME_ACTION_DONE && button.performClick());
        });
        dialogs.present(dialog);
    }

    private static void preview(Activity activity, CurrencyAmounts.Amount amount, List<String> targets,
                                boolean ru, java.util.function.BooleanSupplier valid, CurrencyDialogs dialogs) {
        showAmount(activity, amount, targets, ru, a -> valid.getAsBoolean(),
                () -> CurrencyTargetsDialog.show(activity, targets, ru, valid,
                        changed -> preview(activity, amount, changed, ru, valid, dialogs), dialogs), dialogs);
    }

    public static void show(Activity activity, List<CurrencyAmounts.Amount> amounts, List<String> targets,
                            boolean ru, Predicate<CurrencyAmounts.Amount> valid, Runnable configure, CurrencyDialogs dialogs) {
        if (!dialogs.isOpen() || activity == null || activity.isFinishing() || activity.isDestroyed() || amounts.isEmpty()) return;
        String[] choices = new String[amounts.size()];
        for (int i = 0; i < choices.length; i++) choices[i] = amounts.get(i).label();
        if (amounts.size() == 1) {
            showAmount(activity, amounts.get(0), targets, ru, valid, configure, dialogs);
            return;
        }
        dialogs.present(new android.app.AlertDialog.Builder(activity)
                .setTitle(ru ? "Выберите сумму" : "Choose amount")
                .setItems(choices, (dialog, index) -> showAmount(activity, amounts.get(index), targets, ru, valid, configure, dialogs))
                .setNegativeButton(android.R.string.cancel, null).create());
    }

    public static void showAmount(Activity activity, CurrencyAmounts.Amount amount, List<String> targets,
                            boolean ru, Predicate<CurrencyAmounts.Amount> valid, Runnable configure, CurrencyDialogs dialogs) {
        if (!dialogs.isOpen() || activity == null || activity.isFinishing() || activity.isDestroyed() || !valid.test(amount)) return;
        android.app.ProgressDialog progress = new android.app.ProgressDialog(activity);
        progress.setMessage(ru ? "Получение курсов…" : "Loading exchange rates…");
        progress.setCancelable(true);
        final java.util.concurrent.atomic.AtomicBoolean cancelled = new java.util.concurrent.atomic.AtomicBoolean();
        progress.setOnCancelListener(d -> cancelled.set(true));
        dialogs.present(progress);
        Context app = activity.getApplicationContext();
        WORKER.execute(() -> {
            if (cancelled.get()) return;
            List<String> rows = new ArrayList<>();
            List<String> copy = new ArrayList<>();
            rows.add((ru ? "Копировать: " : "Copy: ") + amount.label());
            copy.add(amount.label());
            String detail;
            CurrencySnapshot loaded = null;
            String unavailable = ru ? "Актуальные курсы недоступны. Повторите позже." : "Current rates unavailable. Try again later.";
            try {
                CurrencySnapshot data = fetch(app);
                for (String target : targets) {
                    if (target.equals(amount.code)) continue;
                    BigDecimal value = CurrencyAmounts.convert(amount.value, amount.code, target, data.rates);
                    String row = value == null ? target + (ru ? ": нет курса" : ": unavailable") : CurrencyAmounts.formatQuote(value, ru) + " " + target;
                    rows.add(row);
                    copy.add(value == null ? null : row);
                }
                detail = (ru ? "Справочные курсы. Обновлено: " : "Indicative rates. Updated: ")
                        + java.text.DateFormat.getDateTimeInstance().format(new Date(data.updated * 1000));
                loaded = data;
            } catch (Exception e) {
                detail = unavailable;
            }
            final CurrencySnapshot quote = loaded;
            final String result = detail;
            AndroidUtilities.runOnUIThread(() -> {
                if (progress.isShowing() && !activity.isFinishing() && !activity.isDestroyed()) progress.dismiss();
                if (!dialogs.isOpen() || cancelled.get() || activity.isFinishing() || activity.isDestroyed() || !valid.test(amount)) return;
                boolean fresh = quote != null && quote.current(nowSeconds());
                if (!fresh) {
                    rows.subList(1, rows.size()).clear();
                    copy.subList(1, copy.size()).clear();
                }
                dialogs.present(new android.app.AlertDialog.Builder(activity)
                        .setTitle(amount.label() + "\n" + (fresh ? result : unavailable))
                        .setItems(rows.toArray(new String[0]), (d, index) -> {
                            if (!dialogs.isOpen() || !valid.test(amount) || copy.get(index) == null) return;
                            if (index != 0 && (quote == null || !quote.current(nowSeconds()))) {
                                android.widget.Toast.makeText(activity, unavailable, android.widget.Toast.LENGTH_SHORT).show();
                                return;
                            }
                            AndroidUtilities.addToClipboard(copy.get(index));
                        })
                        .setNeutralButton("ExchangeRate-API", (d, w) -> {
                            if (!dialogs.isOpen() || !valid.test(amount)) return;
                            try { activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(PROVIDER))); }
                            catch (android.content.ActivityNotFoundException ignored) {}
                        })
                        .setNegativeButton(ru ? "Валюты" : "Currencies", (d, w) -> {
                            if (dialogs.isOpen() && valid.test(amount)) configure.run();
                        })
                        .setPositiveButton(android.R.string.ok, null).create());
            });
        });
    }
}
