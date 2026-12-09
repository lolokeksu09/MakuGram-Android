/* Android/JVM adaptation of MakuGram v1.1.0's local spam matcher.
 * Original project: MarkAdderly/MakuGram, GPL-3.0 with OpenSSL exception.
 * See README.md for source references and intentional differences.
 * SPDX-License-Identifier: GPL-3.0-only
 */
package org.telegram.makugram;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class SpamFilter {
    private enum Kind { EXACT, PREFIX, SUFFIX, CONTAINS, GLOB }
    private static final String CONSONANTS = "бвгджзклмнпрстфхцчшщ";
    private static final String[] ENDINGS = ("ами ями ою ею ейте уйте иями ьями ого его ому ему ыми ими ишь ешь ете ите ыла ила ыли или ыло ило ных ной ные ой ей ем им ом ым ам ям ах ях ов ев ая яя ое ее ые ие ый ий ую юю ся сь ть ти ла ло ли а е и о у ы э ю я").split(" ");
    private static final int MAX_RULE_LENGTH = 256;
    private static final int MAX_RULES = 256;
    // Raw UTF-16 code units: room for 256 maximum-length rules plus separators and padding.
    // Check before trimming or splitting: empty parts do not count toward MAX_RULES.
    private static final int MAX_RAW_RULE_INPUT_LENGTH = 128 * 1024;
    private static final int MAX_INPUT_LENGTH = 65536;
    private final List<Rule> rules;

    private static final class Rule {
        final Kind kind;
        final String clean;
        final Set<String> variants;
        Rule(Kind kind, String clean) {
            this.kind = kind;
            this.clean = clean;
            this.variants = variants(clean);
        }
    }

    private SpamFilter(List<Rule> rules) {
        this.rules = Collections.unmodifiableList(new ArrayList<>(rules));
    }

    /** Stable validation codes for the editor; do not expose exception text to users. */
    public enum DraftError { RAW_INPUT_TOO_LONG, RULE_TOO_LONG, TOO_MANY_RULES }

    private static final class InvalidRulesException extends IllegalArgumentException {
        final DraftError error;
        InvalidRulesException(DraftError error, String message) {
            super(message);
            this.error = error;
        }
    }

    /** A validated, immutable draft; invalid input never produces a partial filter. */
    public static final class DraftValidation {
        private final SpamFilter filter;
        private final DraftError error;

        private DraftValidation(SpamFilter filter, DraftError error) {
            this.filter = filter;
            this.error = error;
        }

        public boolean isValid() { return error == null; }
        public DraftError error() { return error; }

        public SpamFilter filter() {
            if (!isValid()) throw new IllegalStateException("Invalid filter draft");
            return filter;
        }
    }

    public static DraftValidation validateDraft(String raw) {
        try {
            return new DraftValidation(compile(raw), null);
        } catch (InvalidRulesException e) {
            return new DraftValidation(null, e.error);
        }
    }

    public static SpamFilter compile(String raw) {
        if (raw != null && raw.length() > MAX_RAW_RULE_INPUT_LENGTH) {
            throw new InvalidRulesException(DraftError.RAW_INPUT_TOO_LONG, "Filter rule input is too long");
        }
        List<Rule> rules = new ArrayList<>();
        if (raw == null || raw.trim().isEmpty()) return new SpamFilter(rules);
        for (String line : raw.split("[\\r\\n]+")) {
            line = line.trim();
            if (line.isEmpty()) continue;
            String delimiter = line.indexOf(',') >= 0 || line.indexOf(';') >= 0 ? "[,;]+" : "\\s+";
            for (String part : line.split(delimiter)) {
                String s = normalize(part.trim());
                if (s.isEmpty()) continue;
                if (s.length() > MAX_RULE_LENGTH) {
                    throw new InvalidRulesException(DraftError.RULE_TOO_LONG, "Too many or too long filter rules");
                }
                if (rules.size() >= MAX_RULES) {
                    throw new InvalidRulesException(DraftError.TOO_MANY_RULES, "Too many or too long filter rules");
                }
                boolean left = s.startsWith("*"), right = s.endsWith("*");
                Kind kind;
                String clean = s;
                if (left && right && s.length() > 2) {
                    kind = Kind.CONTAINS;
                    clean = trimStars(s, true, true);
                } else if (right && !left) {
                    kind = Kind.PREFIX;
                    clean = trimStars(s, false, true);
                } else if (left && !right) {
                    kind = Kind.SUFFIX;
                    clean = trimStars(s, true, false);
                } else if (s.indexOf('*') >= 0 || s.indexOf('?') >= 0) {
                    kind = Kind.GLOB;
                } else {
                    kind = Kind.EXACT;
                }
                // Reject empty/all-star rules instead of accidentally hiding everything.
                if (!clean.isEmpty() && !clean.chars().allMatch(c -> c == '*')) rules.add(new Rule(kind, clean));
            }
        }
        return new SpamFilter(rules);
    }

    /** Returns the number of compiled rules, counting duplicates but not generated variants. */
    public int ruleCount() {
        return rules.size();
    }

    /** Summarizes the compiled rule count and match status without retaining the sample. */
    public PreviewSummary preview(String sample) {
        return new PreviewSummary(ruleCount(), matches(sample));
    }

    public static final class PreviewSummary {
        private final int ruleCount;
        private final boolean match;

        private PreviewSummary(int ruleCount, boolean match) {
            this.ruleCount = ruleCount;
            this.match = match;
        }

        public int ruleCount() {
            return ruleCount;
        }

        public boolean matches() {
            return match;
        }
    }

    public boolean shouldHide(boolean enabled, boolean outgoing, String text) {
        return enabled && !outgoing && matches(text);
    }

    public boolean shouldHideInSearch(boolean enabled, String original, CharSequence secondary, String translation) {
        if (!enabled) return false;
        if (matches(original)) return true;
        if (secondary != null && secondary.length() <= MAX_INPUT_LENGTH) {
            String text = secondary.toString();
            if (!text.equals(original) && matches(text)) return true;
        }
        return translation != null && !translation.equals(original) && matches(translation);
    }

    public boolean matches(String text) {
        if (text == null || text.isEmpty() || rules.isEmpty()) return false;
        if (text.length() > MAX_INPUT_LENGTH) return false;
        String normalized = normalize(text);
        List<String> words = null;
        for (Rule rule : rules) {
            if (rule.kind == Kind.GLOB) {
                if (glob(rule.clean, normalized)) return true;
                continue;
            }
            boolean contains = false;
            for (String variant : rule.variants) if (normalized.contains(variant)) { contains = true; break; }
            if (!contains) continue;
            if (rule.kind == Kind.CONTAINS) return true;
            if (words == null) words = words(normalized);
            for (String word : words) {
                String stem = stem(word);
                for (String variant : rule.variants) {
                    switch (rule.kind) {
                        case PREFIX: if (word.startsWith(variant) || stem.startsWith(variant)) return true; break;
                        case SUFFIX: if (word.endsWith(variant) || stem.endsWith(variant)) return true; break;
                        case EXACT: if (word.equals(variant) || stem.equals(variant) || word.equals(rule.clean)) return true; break;
                        default: break;
                    }
                }
            }
        }
        return false;
    }

    static String normalize(String text) { return text.toLowerCase(Locale.ROOT).replace('ё', 'е'); }
    private static boolean consonant(char c) { return CONSONANTS.indexOf(c) >= 0; }
    static String stem(String word) {
        String s = normalize(word);
        for (String ending : ENDINGS) {
            if (s.length() >= ending.length() + 3 && s.endsWith(ending)) {
                s = s.substring(0, s.length() - ending.length());
                break;
            }
        }
        int n = s.length();
        if (n >= 4 && s.endsWith("к") && (s.charAt(n - 2) == 'о' || s.charAt(n - 2) == 'е') && consonant(s.charAt(n - 3))) {
            s = s.substring(0, n - 2) + "к";
        }
        return s;
    }
    private static Set<String> variants(String clean) {
        String norm = normalize(clean), stem = stem(norm);
        Set<String> result = new LinkedHashSet<>();
        result.add(norm); result.add(stem);
        for (String word : new String[] { norm, stem }) {
            int n = word.length();
            if (n >= 3 && word.endsWith("к") && consonant(word.charAt(n - 2))) {
                String base = word.substring(0, n - 1);
                result.add(base + "ок"); result.add(base + "ек"); result.add(base);
            } else if (n >= 4 && word.endsWith("к") && (word.charAt(n - 2) == 'о' || word.charAt(n - 2) == 'е') && consonant(word.charAt(n - 3))) {
                String base = word.substring(0, n - 2);
                result.add(base + "к"); result.add(base);
            }
        }
        result.remove(""); return result;
    }
    private static List<String> words(String s) {
        List<String> result = new ArrayList<>();
        int start = -1;
        for (int i = 0; i < s.length();) {
            int cp = s.codePointAt(i);
            if (Character.isLetterOrDigit(cp)) { if (start < 0) start = i; }
            else if (start >= 0) { result.add(s.substring(start, i)); start = -1; }
            i += Character.charCount(cp);
        }
        if (start >= 0) result.add(s.substring(start));
        return result;
    }
    private static String trimStars(String s, boolean left, boolean right) {
        int a = 0, b = s.length();
        if (left) while (a < b && s.charAt(a) == '*') a++;
        if (right) while (a < b && s.charAt(b - 1) == '*') b--;
        return s.substring(a, b);
    }
    // Anchored wildcard matching, no untrusted regex compilation or exponential backtracking.
    private static boolean glob(String pattern, String text) {
        int p = 0, t = 0, star = -1, retry = -1;
        while (t < text.length()) {
            if (p < pattern.length() && (pattern.charAt(p) == '?' && text.charAt(t) != '/' && text.charAt(t) != '\\' || pattern.charAt(p) != '*' && pattern.charAt(p) == text.charAt(t))) { p++; t++; }
            else if (p < pattern.length() && pattern.charAt(p) == '*') { star = p++; retry = t; }
            else if (star >= 0 && retry < text.length() && text.charAt(retry) != '/' && text.charAt(retry) != '\\') { p = star + 1; t = ++retry; }
            else return false;
        }
        while (p < pattern.length() && pattern.charAt(p) == '*') p++;
        return p == pattern.length();
    }
}
