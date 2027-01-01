/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.ventrygram;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Bounded local recognition; never sends message text to a rate provider. */
public final class CurrencyAmounts {
    public static final String DEFAULT_TARGETS = "USD,RUB,KZT";
    private static final String NUMBER = "(?:[0-9]{1,3}(?:[ \\u00a0\\u202f][0-9]{3})+(?:[.,][0-9]{1,2})?|[0-9]{1,3}(?:[.,][0-9]{3})+(?:[.,][0-9]{1,2})?|[0-9]{1,15}(?:[.,][0-9]{1,2})?)";
    private static final String MULT = "(?:kk|кк|млрд\\.?|млн\\.?|тыс(?:\\.|яч[а-я]*)?|миллиард[а-я]*|миллион[а-я]*|k|к|m|м|b)";
    private static final String CURRENCY = "(?:USD|RUB|RUR|EUR|KZT|UAH|BYN|TRY|GBP|CNY|JPY|IDR|PLN|THB|AED|GEL|AMD|CAD|AUD|CHF|INR|KRW|SGD|ILS|UZS|BRL|бел\\.?[ \\u00a0\\u202f]*руб(?:лей|ля|ль|ли|\\.)?|белруб|руб(?:лей|ля|ль|ли|\\.)?|доллар(?:ов|а|ы)?|долл\\.?|бакс(?:ов|а|ы)?|евро|тенге|тг\\.?|грив(?:ен|ны|на)|грн\\.?|рупи[йяи]|rp\\.?|(?:турецких[ \\u00a0\\u202f]+)?лир[ыа]?|фунт(?:ов|а|ы)?|юан(?:ей|я|и|ь)|[йи]ен(?:ей|а|ы|у|ах)?|злот(?:ых|ый|ые)|zł|zl|бат(?:ов|а|ы)?|дирхам(?:ов|а|ы)?|лари|драм(?:ов|а|ы)?|₽|\\$|€|₸|₴|£|₺|฿|₾|֏)";
    private static final String LEFT = "(?<![\\p{L}\\p{N}_.,+\\-])";
    private static final String RIGHT = "(?![\\p{L}\\p{N}_]|[.,][0-9])";
    private static final String SPACE = "[ \\t\\u00a0\\u202f]*";
    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    private static final Pattern SUFFIX = Pattern.compile(LEFT + "(" + NUMBER + ")" + SPACE + "(" + MULT + ")?" + SPACE + "(" + CURRENCY + ")" + RIGHT, FLAGS);
    private static final Pattern PREFIX = Pattern.compile(LEFT + "(\\$|€|₽|£|₸|₴|₺|฿|₾|֏|Rp\\.?)" + SPACE + "(" + NUMBER + ")" + "(?:" + SPACE + "(" + MULT + "))?" + RIGHT, FLAGS);
    private static final Pattern MANUAL_CODE = Pattern.compile("([A-Za-z]{3})" + SPACE + "(" + NUMBER + ")" + SPACE + "(" + MULT + ")?", FLAGS);
    private CurrencyAmounts() {}

    /** A calculator input must describe exactly one amount, never an embedded substring. */
    public static Amount manual(String raw) {
        if (raw == null || raw.length() > 128) return null;
        String input = raw.trim();
        List<Amount> amounts = find(input);
        if (amounts.size() == 1 && amounts.get(0).start == 0 && amounts.get(0).end == input.length())
            return amounts.get(0);
        Matcher prefix = MANUAL_CODE.matcher(input);
        if (!prefix.matches()) return null;
        String normalized = prefix.group(2) + (prefix.group(3) == null ? "" : prefix.group(3)) + " " + prefix.group(1);
        amounts = find(normalized);
        if (amounts.size() != 1 || amounts.get(0).start != 0 || amounts.get(0).end != normalized.length()) return null;
        Amount a = amounts.get(0);
        return new Amount(0, input.length(), a.value, a.code);
    }

    /** Preserve six significant digits for tiny positive conversions. */
    static String formatQuote(BigDecimal value, boolean ru) {
        java.text.NumberFormat format = java.text.NumberFormat.getNumberInstance(ru ? new Locale("ru") : Locale.ENGLISH);
        int places = value.compareTo(new BigDecimal("0.0001")) < 0
                ? Math.max(6, value.scale() - value.precision() + 6) : 6;
        format.setMaximumFractionDigits(places);
        return format.format(value);
    }

    public static final class Amount {
        public final int start, end;
        public final BigDecimal value;
        public final String code;
        Amount(int start, int end, BigDecimal value, String code) {
            this.start = start; this.end = end; this.value = value; this.code = code;
        }
        public String label() { return value.stripTrailingZeros().toPlainString() + " " + code; }
    }

    private static String code(String raw) {
        String s = raw.toLowerCase(Locale.ROOT).trim();
        if (s.endsWith(".")) s = s.substring(0, s.length() - 1);
        if (s.startsWith("бел")) return "BYN";
        if (s.equals("rp") || s.startsWith("рупи")) return "IDR";
        if (s.startsWith("лир") || s.startsWith("турецких")) return "TRY";
        if (s.startsWith("фунт")) return "GBP";
        if (s.startsWith("юан")) return "CNY";
        if (s.startsWith("йен") || s.startsWith("иен")) return "JPY";
        if (s.startsWith("бат")) return "THB";
        if (s.startsWith("дирхам")) return "AED";
        if (s.equals("лари")) return "GEL";
        if (s.startsWith("драм")) return "AMD";
        if (s.equals("₽") || s.equals("rur") || s.startsWith("руб")) return "RUB";
        if (s.equals("$") || s.startsWith("долл") || s.startsWith("бакс")) return "USD";
        if (s.equals("€") || s.equals("евро")) return "EUR";
        if (s.equals("₸") || s.equals("тенге") || s.equals("тг")) return "KZT";
        if (s.equals("₴") || s.startsWith("гр")) return "UAH";
        if (s.equals("£")) return "GBP";
        if (s.equals("₺")) return "TRY";
        if (s.equals("฿")) return "THB";
        if (s.equals("₾")) return "GEL";
        if (s.equals("֏")) return "AMD";
        if (s.equals("zł") || s.equals("zl") || s.startsWith("злот")) return "PLN";
        return raw.toUpperCase(Locale.ROOT);
    }

    private static BigDecimal number(String raw, String multiplier) {
        String s = raw.replace(" ", "").replace("\u00a0", "").replace("\u202f", "");
        int last = Math.max(s.lastIndexOf('.'), s.lastIndexOf(','));
        if (last >= 0 && s.length() - last - 1 <= 2) {
            s = s.substring(0, last).replace(".", "").replace(",", "") + "." + s.substring(last + 1);
        } else {
            s = s.replace(".", "").replace(",", "");
        }
        BigDecimal v = new BigDecimal(s);
        String m = multiplier == null ? "" : multiplier.toLowerCase(Locale.ROOT);
        if (m.equals("k") || m.equals("к") || m.startsWith("тыс")) v = v.movePointRight(3);
        else if (m.equals("b") || m.startsWith("млрд") || m.startsWith("миллиард")) v = v.movePointRight(9);
        else if (!m.isEmpty()) v = v.movePointRight(6);
        return v;
    }

    private static int beforeSpaces(String text, int start) {
        while (start > 0) {
            char c = text.charAt(start - 1);
            if (c != ' ' && c != '\t' && c != '\u00a0' && c != '\u202f') break;
            start--;
        }
        return start;
    }

    // A failed match at "-1" must not restart at "250" in "-1 250 ₽".
    // Also cover a suffix match overlapping a signed symbol prefix such as "−$20 USD".
    private static boolean partialOrNegative(String text, int start, boolean prefix) {
        int i = beforeSpaces(text, start);
        if (!prefix && i > 0) {
            if (Character.isDigit(text.charAt(i - 1))) return true;
            if ("$€₽£₸₴₺฿₾֏".indexOf(text.charAt(i - 1)) >= 0) i = beforeSpaces(text, i - 1);
            else if (text.regionMatches(true, i - 3, "Rp.", 0, 3)) i = beforeSpaces(text, i - 3);
            else if (text.regionMatches(true, i - 2, "Rp", 0, 2)) i = beforeSpaces(text, i - 2);
        }
        return i > 0 && (text.charAt(i - 1) == '-' || text.charAt(i - 1) == '\u2212');
    }

    private static void collect(String text, Pattern pattern, boolean prefix, List<Amount> out) {
        Matcher m = pattern.matcher(text);
        int examined = 0;
        while (examined++ < 64 && m.find()) {
            if (partialOrNegative(text, m.start(), prefix)) continue;
            try {
                String multiplier = m.group(prefix ? 3 : 2);
                int end = m.end();
                // In "$20 к оплате" the separate Russian preposition belongs to
                // the sentence. Keep "$20к" and a terminal "$20 к" as thousands.
                if (prefix && "к".equalsIgnoreCase(multiplier) && m.start(3) > m.end(2)
                        && end < text.length() && (Character.isSpaceChar(text.charAt(end))
                        || Character.isWhitespace(text.charAt(end)))) {
                    multiplier = null;
                    end = m.end(2);
                }
                BigDecimal value = number(m.group(prefix ? 2 : 1), multiplier);
                if (value.signum() > 0 && value.compareTo(new BigDecimal("1000000000000000")) <= 0)
                    out.add(new Amount(m.start(), end, value, code(m.group(prefix ? 1 : 3))));
            } catch (NumberFormatException ignored) {}
        }
    }

    public static List<Amount> find(String text) {
        if (text == null || text.length() > 8192) return Collections.emptyList();
        List<Amount> found = new ArrayList<>();
        collect(text, SUFFIX, false, found);
        collect(text, PREFIX, true, found);
        found.sort(Comparator.comparingInt((Amount a) -> a.start).thenComparingInt(a -> -a.end));
        List<Amount> result = new ArrayList<>();
        int end = -1;
        for (Amount a : found) {
            if (a.start >= end) {
                result.add(a);
                end = a.end;
                if (result.size() == 12) break;
            }
        }
        return result;
    }

    /** Half-open UTF-16 span of content that must not be interpreted as a visible amount. */
    public static final class Range {
        public final int start, end;
        public Range(int start, int end) { this.start = start; this.end = end; }
    }

    public static List<Amount> findVisible(String text, List<Range> excluded) {
        if (text == null || excluded == null || excluded.size() > 1024) return Collections.emptyList();
        for (Range range : excluded)
            if (range == null || range.start < 0 || range.end <= range.start || range.end > text.length())
                return Collections.emptyList();
        List<Amount> visible = new ArrayList<>();
        for (Amount amount : find(text)) {
            boolean overlaps = false;
            for (Range range : excluded) {
                if (amount.start < range.end && range.start < amount.end) { overlaps = true; break; }
            }
            if (!overlaps) visible.add(amount);
        }
        return visible;
    }

    /** Match a previously displayed amount against the current eligible text. */
    public static boolean containsAmount(List<Amount> amounts, Amount selected) {
        if (amounts == null || selected == null) return false;
        for (Amount amount : amounts) {
            if (amount.start == selected.start && amount.end == selected.end
                    && amount.code.equals(selected.code) && amount.value.compareTo(selected.value) == 0) return true;
        }
        return false;
    }

    /** Preserve existing order; append newly selected codes; default to USD when empty. */
    public static List<String> mergeTargets(List<String> previous, List<String> selected, String extra) {
        if (previous == null || selected == null || extra == null || extra.length() > 256)
            throw new IllegalArgumentException("Invalid target list");
        LinkedHashSet<String> requested = new LinkedHashSet<>(selected);
        if (!extra.trim().isEmpty()) requested.addAll(targets(extra));
        LinkedHashSet<String> ordered = new LinkedHashSet<>();
        for (String code : previous) if (requested.contains(code)) ordered.add(code);
        ordered.addAll(requested);
        if (ordered.isEmpty()) ordered.add("USD");
        return validatedTargets(String.join(",", ordered));
    }

    /** Validate new selections using the platform ISO list. Legacy reads retain their exact order. */
    public static List<String> validatedTargets(String raw) {
        List<String> codes = targets(raw);
        // Android ICU may construct an object even for an unassigned code.
        // Match against the enumerated currency data, never a successful lookup alone.
        java.util.Set<String> available = new java.util.HashSet<>();
        for (java.util.Currency currency : java.util.Currency.getAvailableCurrencies()) {
            if (currency.getDefaultFractionDigits() >= 0 && !"XXX".equals(currency.getCurrencyCode()))
                available.add(currency.getCurrencyCode());
        }
        if (!available.containsAll(codes))
            throw new IllegalArgumentException("Not a payment currency");
        return codes;
    }

    public static List<String> targets(String raw) {
        if (raw == null || raw.length() > 256) throw new IllegalArgumentException("Invalid target list");
        LinkedHashSet<String> result = new LinkedHashSet<>();
        for (String part : raw.split(",", -1)) {
            String s = part.trim().toUpperCase(Locale.ROOT);
            if (!s.matches("[A-Z]{3}")) throw new IllegalArgumentException("Invalid currency code");
            result.add(s);
            if (result.size() > 12) throw new IllegalArgumentException("Too many targets");
        }
        return new ArrayList<>(result);
    }

    public static BigDecimal convert(BigDecimal amount, String from, String to, Map<String, BigDecimal> rates) {
        BigDecimal a = rates.get(from), b = rates.get(to);
        if (amount == null || amount.signum() <= 0 || a == null || b == null || a.signum() <= 0 || b.signum() <= 0) return null;
        return amount.multiply(b).divide(a, MathContext.DECIMAL128);
    }
}
