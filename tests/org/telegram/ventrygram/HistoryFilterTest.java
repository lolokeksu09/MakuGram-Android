package org.telegram.ventrygram;

public final class HistoryFilterTest {
    private static int count;
    private static void check(boolean value, String name) {
        if (!value) throw new AssertionError(name);
        count++;
    }
    public static void main(String[] args) {
        SpamFilter spam = SpamFilter.compile("*advert*");
        check(HistoryFilter.hides(true, false, 1, 0, false, id -> false, spam, "advertising"), "private incoming spam");
        check(!HistoryFilter.hides(false, true, 2, 0, true, id -> true, spam, "advertising"), "ineligible outgoing or service");
        check(!HistoryFilter.hides(true, true, 2, 0, false, id -> true, null, "advertising"), "both switches off");
        check(!HistoryFilter.hides(true, false, 2, 0, true, id -> true, null, "ordinary"), "private blocked preserved");
        check(HistoryFilter.hides(true, true, 2, 0, true, id -> id == 2, null, ""), "blocked group author");
        check(HistoryFilter.hides(true, true, 1, 2, true, id -> id == 2, null, ""), "blocked via bot");
        check(!HistoryFilter.hides(true, true, -2, 0, true, id -> true, null, ""), "non-user author");
        check(!HistoryFilter.hides(true, true, 1, 0, false, id -> false, spam, "ordinary"), "nonmatch");
        check(!HistoryFilter.hides(true, true, 1, 0, false, id -> false, spam, null), "null text");
        HistoryFilter.Cache cache = new HistoryFilter.Cache();
        SpamFilter a = cache.read(1, "*advert*");
        check(a == cache.read(1, "*advert*"), "same raw reused");
        check(a != cache.read(2, "*advert*"), "account isolation");
        check(!cache.read(1, "*other*").matches("advertising"), "rule change");
        check(cache.read(0, "*advert*") == null, "invalid owner");
        for (long i = 3; i <= 12; i++) cache.read(i, "*other*");
        check(a != cache.read(1, "*advert*"), "bounded cache");
        System.out.println("HistoryFilter: " + count + " checks passed");
    }
}
