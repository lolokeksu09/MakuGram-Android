/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.ventrygram;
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
        for (String sign : List.of("-", "−")) {
            for (String space : List.of(" ", "\u00a0", "\u202f")) {
                String group = "10" + space + "500,25 USD";
                amount(group, "10500.25", "USD");
                for (String value : List.of(sign + group, sign + space + group, sign + "100 USD",
                        sign + "1" + space + "250 ₽", sign + "$1" + space + "250 USD", sign + "€ 15", sign + "Rp. 15000 IDR")) {
                    check(CurrencyAmounts.manual(value) == null, "signed manual " + value);
                    check(CurrencyAmounts.findVisible(value, List.of()).isEmpty(), "signed visible " + value);
                    amount(value + ", 240 EUR", "240", "EUR");
                }
            }
        }
        check(CurrencyAmounts.find("1 250 ₽ и 50 USD, €20").size() == 3, "positive prices");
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
        amount("20 баксов", "20", "USD");
        amount("Rp. 15000", "15000", "IDR");
        amount("3 тысячи рублей", "3000", "RUB");
        amount("2 миллиона тенге", "2000000", "KZT");
        amount("5 бел. руб.", "5", "BYN");
        amount("30 турецких лир", "30", "TRY");
        amount("12 юаней", "12", "CNY");
        amount("5 фунтов", "5", "GBP");
        amount("30 драмов", "30", "AMD");
        amount("10 дирхамов", "10", "AED");
        check(CurrencyAmounts.mergeTargets(List.of("RUB", "USD"), List.of("USD", "EUR", "RUB"), "GBP,USD")
                .equals(List.of("RUB", "USD", "EUR", "GBP")), "picker preserves saved order");
        check(CurrencyAmounts.mergeTargets(List.of("RUB"), List.of(), "").equals(List.of("USD")), "empty picker defaults to USD");
        check(CurrencyAmounts.containsAmount(CurrencyAmounts.find("10 USD"), CurrencyAmounts.find("10 USD").get(0)), "exact selected range");
        check(!CurrencyAmounts.containsAmount(CurrencyAmounts.find("20 USD"), CurrencyAmounts.find("10 USD").get(0)), "edited amount");
        check(!CurrencyAmounts.containsAmount(CurrencyAmounts.find("x 10 USD"), CurrencyAmounts.find("10 USD").get(0)), "moved amount");
        try {
            CurrencyAmounts.mergeTargets(List.of("USD"), List.of("USD"), "ZZZ");
            throw new AssertionError("unknown ISO code saved");
        } catch (IllegalArgumentException expected) {}
        check(CurrencyAmounts.targets("ZZZ,USD").equals(List.of("ZZZ", "USD")), "legacy reads preserve codes");
        check(CurrencyAmounts.mergeTargets(List.of("GBP"), List.of("USD"), "gbp,PLN")
                .equals(List.of("GBP", "USD", "PLN")), "custom order");
        check(CurrencyAmounts.manual("  3 тысячи рублей  ").label().equals("3000 RUB"), "single input");
        check(CurrencyAmounts.manual("USD 12.50").label().equals("12.5 USD"), "ISO prefix");
        for (String invalid : List.of("", "0 USD", "-20 EUR", "5 USD и 10 RUB", "abc 3 USD", "¥10", "15 USDT", "100 USD extra"))
            check(CurrencyAmounts.manual(invalid) == null, "reject partial input " + invalid);
        check(CurrencyAmounts.formatQuote(new BigDecimal("0.000000123456"), false).equals("0.000000123456"), "tiny rate");
        check(CurrencyAmounts.formatQuote(new BigDecimal("1234.56789123"), false).equals("1,234.567891"), "normal rate");
        System.out.println("CurrencyAmounts: recognition, boundaries and currency selection passed");
    }
}
