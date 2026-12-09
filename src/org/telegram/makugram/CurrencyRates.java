/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

import android.app.Activity;
import android.content.Intent;
import android.content.Context;
import java.util.ArrayList;
import java.util.function.Predicate;
import android.net.Uri;
import org.telegram.messenger.AndroidUtilities;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.math.BigDecimal;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.NumberFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.net.ssl.HttpsURLConnection;

/** Rates only; the fixed URL never includes message content, amount, account or target. */
public final class CurrencyRates {
    private static final String ENDPOINT = "https://open.er-api.com/v6/latest/USD";
    private static final String PROVIDER = "https://www.exchangerate-api.com/";
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private static final long MAX_AGE = 48 * 60 * 60;
    private static Snapshot cache;
    private static long retryAfter;
    private CurrencyRates() {}

    private static final class Snapshot {
        final long updated, next;
        final Map<String, BigDecimal> rates;
        Snapshot(long updated, long next, Map<String, BigDecimal> rates) {
            this.updated = updated; this.next = next; this.rates = rates;
        }
    }

    private static Snapshot fetch(Context context) throws Exception {
        long now = System.currentTimeMillis() / 1000;
        if (cache == null) {
            try {
                String saved = context.getSharedPreferences("maku_currency_rates_v1", Context.MODE_PRIVATE).getString("snapshot", "");
                if (!saved.isEmpty() && saved.length() <= 131072) cache = parseSnapshot(saved, now);
            } catch (Exception ignored) { /* Invalid/expired disk cache is never a quote. */ }
        }
        if (cache != null && now >= cache.updated && now < cache.next && now - cache.updated <= MAX_AGE) return cache;
        if (now < retryAfter) throw new IllegalStateException("Retry later");
        retryAfter = now + 1200;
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
            cache = parseSnapshot(raw, now);
            context.getSharedPreferences("maku_currency_rates_v1", Context.MODE_PRIVATE).edit().putString("snapshot", raw).apply();
            retryAfter = 0;
            return cache;
        } finally {
            connection.disconnect();
        }
    }

    private static Snapshot parseSnapshot(String raw, long now) throws Exception {
            JSONObject json = new JSONObject(raw);
            long updated = json.getLong("time_last_update_unix"), next = json.getLong("time_next_update_unix");
            if (!"success".equals(json.optString("result")) || !"USD".equals(json.optString("base_code"))
                    || updated <= 0 || updated > now || now - updated > MAX_AGE || next <= updated || next - updated > MAX_AGE)
                throw new IllegalStateException("Invalid rate snapshot");
            JSONObject obj = json.getJSONObject("rates");
            Map<String, BigDecimal> values = new HashMap<>();
            java.util.Iterator<String> keys = obj.keys();
            while (keys.hasNext()) {
                String code = keys.next();
                if (!code.matches("[A-Z]{3}")) continue;
                try {
                    BigDecimal value = new BigDecimal(obj.getString(code));
                    if (value.signum() > 0 && value.scale() <= 20 && value.precision() <= 24
                            && value.compareTo(new BigDecimal("1000000000000")) <= 0) values.put(code, value);
                } catch (NumberFormatException ignored) {}
            }
            if (values.get("USD") == null || values.get("USD").compareTo(BigDecimal.ONE) != 0 || values.size() < 2)
                throw new IllegalStateException("Invalid base rates");
            return new Snapshot(updated, next, values);
    }

    public static void show(Activity activity, List<CurrencyAmounts.Amount> amounts, List<String> targets,
                            boolean ru, Predicate<CurrencyAmounts.Amount> valid, Runnable configure) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed() || amounts.isEmpty()) return;
        String[] choices = new String[amounts.size()];
        for (int i = 0; i < choices.length; i++) choices[i] = amounts.get(i).label();
        if (amounts.size() == 1) {
            showAmount(activity, amounts.get(0), targets, ru, valid, configure);
            return;
        }
        new android.app.AlertDialog.Builder(activity)
                .setTitle(ru ? "Выберите сумму" : "Choose amount")
                .setItems(choices, (dialog, index) -> showAmount(activity, amounts.get(index), targets, ru, valid, configure))
                .setNegativeButton(android.R.string.cancel, null).show();
    }

    public static void showAmount(Activity activity, CurrencyAmounts.Amount amount, List<String> targets,
                            boolean ru, Predicate<CurrencyAmounts.Amount> valid, Runnable configure) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed() || !valid.test(amount)) return;
        android.app.ProgressDialog progress = new android.app.ProgressDialog(activity);
        progress.setMessage(ru ? "Получение курсов…" : "Loading exchange rates…");
        progress.setCancelable(true);
        final java.util.concurrent.atomic.AtomicBoolean cancelled = new java.util.concurrent.atomic.AtomicBoolean();
        progress.setOnCancelListener(d -> cancelled.set(true));
        progress.show();
        Context app = activity.getApplicationContext();
        WORKER.execute(() -> {
            List<String> rows = new ArrayList<>();
            List<String> copy = new ArrayList<>();
            rows.add((ru ? "Копировать: " : "Copy: ") + amount.label());
            copy.add(amount.label());
            String detail;
            try {
                Snapshot data = fetch(app);
                NumberFormat format = NumberFormat.getNumberInstance(ru ? new Locale("ru") : Locale.ENGLISH);
                format.setMaximumFractionDigits(6);
                for (String target : targets) {
                    if (target.equals(amount.code)) continue;
                    BigDecimal value = CurrencyAmounts.convert(amount.value, amount.code, target, data.rates);
                    String row = value == null ? target + (ru ? ": нет курса" : ": unavailable") : format.format(value) + " " + target;
                    rows.add(row);
                    copy.add(value == null ? null : row);
                }
                detail = (ru ? "Справочные курсы. Обновлено: " : "Indicative rates. Updated: ")
                        + java.text.DateFormat.getDateTimeInstance().format(new Date(data.updated * 1000));
            } catch (Exception e) {
                detail = ru ? "Актуальные курсы недоступны. Повторите позже." : "Current rates unavailable. Try again later.";
            }
            final String result = detail;
            AndroidUtilities.runOnUIThread(() -> {
                if (progress.isShowing() && !activity.isFinishing() && !activity.isDestroyed()) progress.dismiss();
                if (cancelled.get() || activity.isFinishing() || activity.isDestroyed() || !valid.test(amount)) return;
                new android.app.AlertDialog.Builder(activity)
                        .setTitle(amount.label() + "\n" + result)
                        .setItems(rows.toArray(new String[0]), (d, index) -> {
                            if (!valid.test(amount) || copy.get(index) == null) return;
                            AndroidUtilities.addToClipboard(copy.get(index));
                        })
                        .setNeutralButton("ExchangeRate-API", (d, w) -> {
                            if (!valid.test(amount)) return;
                            try { activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(PROVIDER))); }
                            catch (android.content.ActivityNotFoundException ignored) {}
                        })
                        .setNegativeButton(ru ? "Валюты" : "Currencies", (d, w) -> {
                            if (valid.test(amount)) configure.run();
                        })
                        .setPositiveButton(android.R.string.ok, null).show();
            });
        });
    }
}
