package org.telegram.makugram;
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
        System.out.println("PASS: " + count + " cases");
    }
}
