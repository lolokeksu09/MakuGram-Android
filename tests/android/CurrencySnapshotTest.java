/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.ventrygram;

import java.math.BigDecimal;

/** Runs on Android with the platform JSON parser, without a login or network. */
public final class CurrencySnapshotTest {
    private static final String VALID = "{\"result\":\"success\",\"base_code\":\"USD\","
            + "\"time_last_update_unix\":200000,\"time_next_update_unix\":210000,"
            + "\"rates\":{\"USD\":1,\"EUR\":0.8,\"RUB\":80,\"BAD\":-1,\"XYZ\":0}}";

    private static void reject(String raw, long now) throws Exception {
        try {
            CurrencySnapshot.parse(raw, now);
        } catch (IllegalStateException | org.json.JSONException expected) {
            return;
        }
        throw new AssertionError("Invalid snapshot accepted at " + now);
    }

    public static void main(String[] args) throws Exception {
        reject(VALID, 210000);
        reject(VALID, 210001);
        reject(VALID, 199999);
        reject(VALID, 400000);
        reject(VALID.replace("210000", "200000"), 200000);
        reject(VALID.replace("210000", "400000"), 200000);
        reject(VALID.replace("200000", "200000.5"), 200001);
        reject(VALID.replace("success", "error"), 200001);
        reject(VALID.replace("USD", "GBP"), 200001);
        reject(VALID.replace(":1,", ":2,"), 200001);
        reject("{}", 200001);
        CurrencySnapshot book = CurrencySnapshot.parse(VALID, 200000);
        if (!book.current(209999) || book.current(210000) || book.current(199999))
            throw new AssertionError("Disk and memory validity differ");
        if (book.rates.size() != 3 || book.rates.containsKey("BAD") || book.rates.containsKey("XYZ"))
            throw new AssertionError("Invalid rates retained");
        BigDecimal value = CurrencyAmounts.convert(BigDecimal.TEN, "EUR", "RUB", book.rates);
        if (value.compareTo(new BigDecimal("1000")) != 0
                || CurrencyAmounts.convert(BigDecimal.ONE, "EUR", "JPY", book.rates) != null)
            throw new AssertionError("Incorrect cross rate or missing quote");
        System.out.println("CurrencySnapshot PASS");
    }
}
