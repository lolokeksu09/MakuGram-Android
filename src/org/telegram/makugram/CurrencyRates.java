/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

import android.app.Activity;
import android.content.Intent;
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

    private static Snapshot fetch() throws Exception {
        long now = System.currentTimeMillis() / 1000;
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
            JSONObject json = new JSONObject(new String(body.toByteArray(), StandardCharsets.UTF_8));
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
            cache = new Snapshot(updated, next, values);
            retryAfter = 0;
            return cache;
        } finally {
            connection.disconnect();
        }
    }

    public static void show(Activity activity, List<CurrencyAmounts.Amount> amounts, List<String> targets,
                            boolean ru, java.util.function.BooleanSupplier valid) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed() || !valid.getAsBoolean() || amounts.isEmpty()) return;
        String[] choices = new String[amounts.size()];
        for (int i = 0; i < choices.length; i++) choices[i] = amounts.get(i).label();
        new android.app.AlertDialog.Builder(activity)
                .setTitle(ru ? "Выберите сумму" : "Choose amount")
                .setItems(choices, (dialog, index) -> request(activity, amounts.get(index), targets, ru, valid))
                .setNegativeButton(android.R.string.cancel, null).show();
    }

    private static void request(Activity activity, CurrencyAmounts.Amount amount, List<String> targets,
                                boolean ru, java.util.function.BooleanSupplier valid) {
        if (activity.isFinishing() || activity.isDestroyed() || !valid.getAsBoolean()) return;
        android.app.ProgressDialog progress = new android.app.ProgressDialog(activity);
        progress.setMessage(ru ? "Получение курсов…" : "Loading exchange rates…");
        progress.setCancelable(true);
        final java.util.concurrent.atomic.AtomicBoolean cancelled = new java.util.concurrent.atomic.AtomicBoolean();
        progress.setOnCancelListener(d -> cancelled.set(true));
        progress.show();
        WORKER.execute(() -> {
            String message;
            try {
                Snapshot data = fetch();
                NumberFormat format = NumberFormat.getNumberInstance(ru ? new Locale("ru") : Locale.ENGLISH);
                format.setMaximumFractionDigits(6);
                StringBuilder rows = new StringBuilder(amount.label()).append("\n\n");
                for (String target : targets) {
                    if (target.equals(amount.code)) continue;
                    BigDecimal value = CurrencyAmounts.convert(amount.value, amount.code, target, data.rates);
                    rows.append(target).append(": ").append(value == null ? (ru ? "нет курса" : "unavailable") : format.format(value)).append('\n');
                }
                rows.append('\n').append(ru ? "Справочные курсы, не цена сделки. Обновлено: " : "Indicative rates, not transaction prices. Updated: ")
                        .append(java.text.DateFormat.getDateTimeInstance().format(new Date(data.updated * 1000)));
                message = rows.toString();
            } catch (Exception e) {
                message = ru ? "Актуальные курсы недоступны. Повторите позже." : "Current rates unavailable. Try again later.";
            }
            final String result = message;
            AndroidUtilities.runOnUIThread(() -> {
                if (progress.isShowing() && !activity.isFinishing() && !activity.isDestroyed()) progress.dismiss();
                if (cancelled.get() || activity.isFinishing() || activity.isDestroyed() || !valid.getAsBoolean()) return;
                new android.app.AlertDialog.Builder(activity)
                        .setTitle(ru ? "Конвертация валют" : "Currency conversion")
                        .setMessage(result)
                        .setNeutralButton("Rates By Exchange Rate API", (d, w) -> {
                            if (!valid.getAsBoolean()) return;
                            try { activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(PROVIDER))); }
                            catch (android.content.ActivityNotFoundException ignored) {}
                        })
                        .setPositiveButton(android.R.string.ok, null).show();
            });
        });
    }
}
