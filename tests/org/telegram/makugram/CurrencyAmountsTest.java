/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;
import java.math.BigDecimal;
import java.util.Map;
import java.util.List;

public final class CurrencyAmountsTest {
    private static void check(boolean value, String label) {
        if (!value) throw new AssertionError(label);
    }
    private static void amount(String text, String value, String code) {
        List<CurrencyAmounts.Amount> found = CurrencyAmounts.find(text);
        check(found.size() == 1, text + " count");
        check(found.get(0).value.compareTo(new BigDecimal(value)) == 0, text + " amount");
        check(found.get(0).code.equals(code), text + " code");
    }
    public static void main(String[] args) {
        amount("Цена 15 рублей", "15", "RUB");
        amount("10M IDR", "10000000", "IDR");
        amount("100$", "100", "USD");
        amount("$1,234.50", "1234.50", "USD");
        amount("1\u202f234,50 EUR", "1234.50", "EUR");
        amount("2.5k USD", "2500", "USD");
        amount("3 тыс. ₽", "3000", "RUB");
        amount("1.234,56 EUR", "1234.56", "EUR");
        check(CurrencyAmounts.find("abc100USD").isEmpty(), "embedded");
        check(CurrencyAmounts.find("-100 USD").isEmpty(), "negative");
        check(CurrencyAmounts.find("100 USDT").isEmpty(), "no stablecoin assumption");
        check(CurrencyAmounts.find("¥100").isEmpty(), "ambiguous symbol");
        check(CurrencyAmounts.find("10 USD, 20 EUR").size() == 2, "multiple");
        check(CurrencyAmounts.find("$100 USD").size() == 1, "overlap");
        check(CurrencyAmounts.find("1".repeat(9000)).isEmpty(), "bounded text");
        check(CurrencyAmounts.targets("usd, RUB,usd").equals(List.of("USD", "RUB")), "ordered unique");
        try { CurrencyAmounts.targets("USD, BAD-CODE"); throw new AssertionError("invalid target"); }
        catch (IllegalArgumentException expected) {}
        Map<String, BigDecimal> rates = Map.of("USD", BigDecimal.ONE, "EUR", new BigDecimal("0.8"), "RUB", new BigDecimal("80"));
        check(CurrencyAmounts.convert(new BigDecimal("10"), "EUR", "RUB", rates).compareTo(new BigDecimal("1000")) == 0, "cross rate");
        check(CurrencyAmounts.convert(BigDecimal.ONE, "USD", "ZZZ", rates) == null, "missing");
        String formatted = "10 USD, 20 EUR";
        check(CurrencyAmounts.findVisible(formatted, List.of()).size() == 2, "formatting only");
        check(CurrencyAmounts.findVisible(formatted, List.of(new CurrencyAmounts.Range(0, 6))).size() == 1, "hidden first amount");
        check(CurrencyAmounts.findVisible(formatted, List.of(new CurrencyAmounts.Range(0, 6))).get(0).code.equals("EUR"), "visible second amount");
        check(CurrencyAmounts.findVisible(formatted, List.of(new CurrencyAmounts.Range(5, 6))).size() == 1, "partial overlap");
        check(CurrencyAmounts.findVisible(formatted, List.of(new CurrencyAmounts.Range(6, 8))).size() == 2, "adjacent span");
        check(CurrencyAmounts.findVisible(formatted, List.of(new CurrencyAmounts.Range(-1, 6))).isEmpty(), "invalid range");
        check(CurrencyAmounts.findVisible(formatted, List.of(new CurrencyAmounts.Range(0, 99))).isEmpty(), "out of bounds");
        check(CurrencyAmounts.findVisible(formatted, null).isEmpty(), "missing ranges");
        System.out.println("CurrencyAmounts: 27 cases passed");
    }
}
