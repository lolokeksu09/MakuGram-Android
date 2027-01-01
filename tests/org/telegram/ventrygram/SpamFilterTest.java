package org.telegram.ventrygram;
public final class SpamFilterTest {
    private static int count;
    private static void check(boolean value, String label) {
        if (!value) throw new AssertionError(label);
        count++;
    }
    public static void main(String[] args) {
        SpamFilter f = SpamFilter.compile("спам; реклама; ёлка");
        check(f.matches("Это СПАМ!"), "case / punctuation");
        check(f.matches("нет рекламы"), "Russian stem");
        check(f.matches("елка"), "yo normalization");
        check(!f.matches("спамеры"), "whole word");
        check(!f.shouldHide(true, true, "спам"), "own message unaffected");
        check(!f.shouldHide(false, false, "спам"), "disabled filter");
        check(f.shouldHide(true, false, "спам"), "incoming message");
        check(f.shouldHideInSearch(true, "safe", "safe", "спам"), "translation search");
        check(!f.shouldHideInSearch(false, "спам", "спам", "спам"), "search disabled");
        check(SpamFilter.compile("рекл*").matches("рекламный"), "prefix");
        check(SpamFilter.compile("*бот").matches("робот"), "suffix");
        check(SpamFilter.compile("*рекл*").matches("суперреклама"), "contains");
        check(SpamFilter.compile("a?c").matches("ABC"), "glob question");
        check(!SpamFilter.compile("a?c").matches("zabc"), "anchored glob");
        check(SpamFilter.compile("a*b").matches("axxxb"), "glob star");
        check(!SpamFilter.compile("a*b").matches("a/x/b"), "glob path separator");
        check(!SpamFilter.compile("***").matches("anything"), "reject blanket rule");
        check(!SpamFilter.compile(null).matches("spam"), "null rules");
        check(!f.matches(null), "null message");
        check(SpamFilter.compile("спам\nреклама").matches("реклама"), "newline separator");
        check(SpamFilter.compile("спам реклама").matches("реклама"), "whitespace separator");
        check(!SpamFilter.compile("bot").matches("robot"), "Latin word boundary");
        boolean rejected = false;
        try { SpamFilter.compile("a".repeat(257)); } catch (IllegalArgumentException e) { rejected = true; }
        check(rejected, "rule length limit");
        int rawLimit = 128 * 1024;
        String atRawLimit = " ".repeat(rawLimit - "ЁЛКА".length()) + "ЁЛКА";
        check(SpamFilter.compile(atRawLimit).matches("елка"), "normalized padded rule at raw limit");
        rejected = false;
        try { SpamFilter.compile(" ".repeat(rawLimit + 1)); } catch (IllegalArgumentException e) { rejected = true; }
        check(rejected, "oversized whitespace-only rules rejected");
        rejected = false;
        try { SpamFilter.compile(", ".repeat(rawLimit / 2) + ";"); } catch (IllegalArgumentException e) { rejected = true; }
        check(rejected, "oversized separator input with no rules rejected");
        check(!f.shouldHide(false, true, "спам"), "disabled filter on outgoing message");
        check(!f.shouldHide(true, false, "safe"), "enabled filter keeps nonmatching incoming message");
        check(!f.shouldHide(true, false, null), "enabled filter keeps null incoming text");

        check(f.shouldHideInSearch(true, "спам", null, null), "original-only search hit");
        check(f.shouldHideInSearch(true, "safe", "спам", null), "notification-only search hit with null translation");
        check(f.shouldHideInSearch(true, "safe", null, "спам"), "translation-only search hit with null notification");
        check(!f.shouldHideInSearch(true, "safe", null, null), "nonmatching original with null optional fields");
        check(!f.shouldHideInSearch(true, null, null, null), "all search fields null");
        check(!f.shouldHideInSearch(false, "safe", "спам", null), "disabled search ignores a notification-only hit");
        check(!f.shouldHideInSearch(false, "safe", null, "спам"), "disabled search ignores a translation-only hit");
        check(f.shouldHideInSearch(true, "safe", new StringBuilder("СПАМ"), null), "rendered caption search hit");
        check(f.shouldHideInSearch(true, null, null, "СПАМ"), "cached translation without original");
        check(!f.shouldHideInSearch(true, "safe", new StringBuilder("safe"), "safe"), "identical clean texts");
        check(!f.shouldHideInSearch(true, "safe", new StringBuilder(" ").append("x".repeat(65536)).append("спам"), null), "oversized caption ignored");
        check(f.shouldHideInSearch(true, "safe", new StringBuilder("x".repeat(65537)), "спам"), "translation checked after oversized caption");

        check(f.matches("前—СПАМ！後"), "Unicode punctuation separates words");
        check(!f.matches("前спам"), "adjacent CJK letter is part of the word");
        check(!f.matches("спам٣"), "adjacent Arabic-Indic digit is part of the word");
        check(!f.matches("\uD801\uDC00спам"), "adjacent supplementary letter is part of the word");
        check(f.matches("\uD801\uDC00😀спам"), "supplementary non-letter separates words");

        SpamFilter question = SpamFilter.compile("a?c");
        check(!question.matches("a/c"), "glob question cannot consume slash");
        check(!question.matches("a\\c"), "glob question cannot consume backslash");
        check(!SpamFilter.compile("a*b").matches("a\\x\\b"), "glob star cannot cross backslash");
        check(SpamFilter.compile("a*/b").matches("axy/b"), "literal slash after glob star");
        check(SpamFilter.compile("a*\\b").matches("axy\\b"), "literal backslash after glob star");
        check(!SpamFilter.compile("a*/b").matches("ax/y/b"), "glob star cannot skip an earlier slash");
        check(!SpamFilter.compile("a*\\b").matches("ax\\y\\b"), "glob star cannot skip an earlier backslash");

        check(f.ruleCount() == 3, "compiled rule count excludes generated variants");
        check(SpamFilter.compile(null).ruleCount() == 0, "null input counts as zero rules");
        check(SpamFilter.compile(" \t\n").ruleCount() == 0, "blank input counts as zero rules");
        check(SpamFilter.compile(" , * ; ** ; *** ; \n").ruleCount() == 0, "empty and all-star parts are not counted");
        check(SpamFilter.compile("ЁЛКА, ; елка, ***\nрекл* *бот *ad* a?c").ruleCount() == 6,
                "rule count includes duplicates and all rule kinds");
        String atRuleLimit = "spam ".repeat(256);
        check(SpamFilter.compile(atRuleLimit).ruleCount() == 256, "rule count at the limit");
        rejected = false;
        try { SpamFilter.compile(atRuleLimit + "advert"); } catch (IllegalArgumentException e) { rejected = true; }
        check(rejected, "rule count above the limit is rejected");

        SpamFilter.PreviewSummary hit = f.preview("Нет РЕКЛАМЫ!");
        check(hit.ruleCount() == 3 && hit.matches(), "preview reports count and stemmed match");
        SpamFilter.PreviewSummary miss = f.preview("спамеры");
        check(miss.ruleCount() == 3 && !miss.matches(), "preview preserves word boundaries");
        check(hit.ruleCount() == 3 && hit.matches(), "later preview leaves earlier summary unchanged");
        SpamFilter.PreviewSummary noRules = SpamFilter.compile(" , *** ; ").preview("спам");
        check(noRules.ruleCount() == 0 && !noRules.matches(), "preview with zero compiled rules");
        SpamFilter.PreviewSummary nullSample = f.preview(null);
        check(nullSample.ruleCount() == 3 && !nullSample.matches(), "preview of null sample");
        SpamFilter.PreviewSummary emptySample = f.preview("");
        check(emptySample.ruleCount() == 3 && !emptySample.matches(), "preview of empty sample");
        SpamFilter.PreviewSummary duplicates = SpamFilter.compile("ЁЛКА, елка, ***").preview("елка");
        check(duplicates.ruleCount() == 2 && duplicates.matches(), "preview counts duplicates but not rejected rules");
        String atSampleLimit = "спам" + " ".repeat(65536 - "спам".length());
        check(f.preview(atSampleLimit).matches(), "preview accepts sample at matcher limit");
        SpamFilter.PreviewSummary oversized = f.preview(atSampleLimit + " ");
        check(oversized.ruleCount() == 3 && !oversized.matches(), "oversized sample retains count but cannot match");
        SpamFilter.DraftValidation validDraft = SpamFilter.validateDraft("ЁЛКА, spam");
        check(validDraft.isValid() && validDraft.error() == null, "valid draft has no error");
        check(validDraft.filter().ruleCount() == 2 && validDraft.filter().matches("елка"), "validated filter uses existing matching rules");
        SpamFilter.DraftValidation blankDraft = SpamFilter.validateDraft(" , *** ; ");
        check(blankDraft.isValid() && blankDraft.filter().ruleCount() == 0, "empty draft valid");
        check(SpamFilter.validateDraft(null).isValid(), "null draft valid");
        check(SpamFilter.validateDraft(atRawLimit).isValid(), "raw draft boundary accepted");
        check(SpamFilter.validateDraft(" ".repeat(rawLimit + 1)).error() == SpamFilter.DraftError.RAW_INPUT_TOO_LONG,
                "raw input overflow reported precisely");
        check(SpamFilter.validateDraft("a".repeat(256)).isValid(), "rule length boundary accepted");
        SpamFilter.DraftValidation invalidDraft = SpamFilter.validateDraft("spam, " + "a".repeat(257));
        check(!invalidDraft.isValid() && invalidDraft.error() == SpamFilter.DraftError.RULE_TOO_LONG,
                "rule overflow reported precisely");
        boolean partialRejected = false;
        try { invalidDraft.filter(); } catch (IllegalStateException e) { partialRejected = true; }
        check(partialRejected, "invalid draft cannot expose partial filter");
        check(SpamFilter.validateDraft(atRuleLimit).isValid(), "rule count boundary accepted");
        check(SpamFilter.validateDraft(atRuleLimit + "advert").error() == SpamFilter.DraftError.TOO_MANY_RULES,
                "rule count overflow reported precisely");
        check(validDraft.filter().matches("елка"), "invalid draft does not mutate prior validated filter");
        System.out.println("PASS: " + count + " cases");
    }
}
