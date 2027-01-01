/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.ventrygram;

import org.json.JSONException;
import org.json.JSONObject;
import java.math.BigDecimal;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/** One USD rate table. Disk, network and in-memory reads use the same validity interval. */
final class CurrencySnapshot {
    private static final long MAX_AGE = 48 * 60 * 60;
    private static final BigDecimal MAX_RATE = new BigDecimal("1000000000000");
    final long updated;
    private final long next;
    final Map<String, BigDecimal> rates;

    private CurrencySnapshot(long updated, long next, Map<String, BigDecimal> rates) {
        this.updated = updated;
        this.next = next;
        this.rates = Collections.unmodifiableMap(rates);
    }

    boolean current(long now) {
        return updated <= now && now < next;
    }

    private static long timestamp(JSONObject json, String key) throws JSONException {
        Object value = json.get(key);
        if (!(value instanceof Long || value instanceof Integer))
            throw new IllegalStateException("Invalid update time");
        return ((Number) value).longValue();
    }

    static CurrencySnapshot parse(String raw, long now) throws JSONException {
        JSONObject json = new JSONObject(raw);
        long updated = timestamp(json, "time_last_update_unix");
        long next = timestamp(json, "time_next_update_unix");
        if (!"success".equals(json.optString("result")) || !"USD".equals(json.optString("base_code"))
                || updated <= 0 || next <= updated || next - updated > MAX_AGE)
            throw new IllegalStateException("Invalid rate snapshot");
        JSONObject obj = json.getJSONObject("rates");
        Map<String, BigDecimal> values = new HashMap<>();
        Iterator<String> keys = obj.keys();
        while (keys.hasNext()) {
            String code = keys.next();
            if (!code.matches("[A-Z]{3}")) continue;
            Object number = obj.get(code);
            if (!(number instanceof Number || number instanceof String)) continue;
            String text = number.toString();
            if (text.length() > 64) continue;
            try {
                BigDecimal value = new BigDecimal(text);
                if (value.signum() > 0 && value.scale() >= -12 && value.scale() <= 20
                        && value.precision() <= 24 && value.compareTo(MAX_RATE) <= 0)
                    values.put(code, value);
            } catch (NumberFormatException ignored) {
                // A missing target must not invalidate unrelated rates.
            }
        }
        if (!values.containsKey("USD") || values.get("USD").compareTo(BigDecimal.ONE) != 0 || values.size() < 2)
            throw new IllegalStateException("Invalid base rates");
        CurrencySnapshot result = new CurrencySnapshot(updated, next, values);
        if (!result.current(now)) throw new IllegalStateException("Rates outside validity interval");
        return result;
    }
}
