package org.telegram.ventrygram;
import java.util.*;
public final class HiddenUsersTest {
    private static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    private static void reject(String value) {
        try { HiddenUsers.normalize(value); throw new AssertionError("accepted " + value); }
        catch (IllegalArgumentException expected) {}
    }
    public static void main(String[] args) {
        HiddenUsers mask = HiddenUsers.empty().add("@Alice", 100).add("0022", 101);
        HiddenUsers full = HiddenUsers.empty().add("33", 102);
        check(mask.matches(1, 44, Arrays.asList("ALICE")));
        check(mask.matches(1, 22, Collections.emptyList()));
        check(!mask.matches(1, -22, Collections.emptyList()));
        check(!mask.matches(22, 22, Collections.emptyList()));
        check(!mask.matches(0, 22, Collections.emptyList()));
        check(!full.matches(1, 22, Collections.emptyList()));
        check(full.matches(1, 33, Collections.emptyList()));
        check(mask.add("alice", 500).entries().get("@alice") == 100L);
        check(HiddenUsers.decode(mask.encode()).entries().equals(mask.entries()));
        check(mask.removePeer(1, 22, Arrays.asList("Alice")).entries().isEmpty());
        check(mask.entries().size() == 2);
        check(mask.remove("@alice").entries().size() == 1);
        reject("-22"); reject("0"); reject("foo bar"); reject("9223372036854775808"); reject("@"); reject("");
        try { HiddenUsers.decode("invalid"); throw new AssertionError(); } catch (IllegalArgumentException expected) {}
        check(HiddenUsers.empty() == HiddenUsers.empty());
        check(mask.containsUsernames());
        check(!full.containsUsernames());
        check(full.remove("999") == full);
        check(HiddenUsers.decode("alice\t100\n@Alice\t200\n").entries().get("@alice") == 100L);
        StringBuilder bulk = new StringBuilder();
        for (int i = 1; i <= 1000; i++) bulk.append(i).append('\t').append(i).append('\n');
        check(HiddenUsers.decode(bulk.toString()).entries().size() == 1000);
        try { HiddenUsers.decode(bulk + "1001\t1\n"); throw new AssertionError("limit"); }
        catch (IllegalArgumentException expected) {}
        HiddenUsers.ParseCache cache = new HiddenUsers.ParseCache(2);
        String legacy = "@example_a\t1700000000\n404\t1700000002\n";
        check(HiddenUsers.decode(legacy).encode().equals(legacy));
        check(HiddenUsers.decode(legacy + "    ").encode().equals(legacy));
        check(HiddenUsers.decode(legacy + "  ").encode().equals(legacy));
        check(HiddenUsers.decode(legacy.trim()).encode().equals(legacy));
        for (String invalid : List.of("user\t1 ", "user\t1\n    \nother\t2", "user\t1\t2", "user\t", "user\nsecond\t1", "user\t0")) {
            try { HiddenUsers.decode(invalid); throw new AssertionError("invalid row"); }
            catch (IllegalArgumentException expected) {}
        }
        String raw = mask.encode();
        HiddenUsers first = cache.read(1, HiddenUsers.Mode.MASK, raw);
        check(first == cache.read(1, HiddenUsers.Mode.MASK, new String(raw)));
        check(first != cache.read(1, HiddenUsers.Mode.FULL, raw));
        check(first != cache.read(2, HiddenUsers.Mode.MASK, raw));
        check(first != cache.read(1, HiddenUsers.Mode.MASK, raw));
        check(cache.read(1, HiddenUsers.Mode.MASK, full.encode()).matches(1, 33, null));
        check(!cache.read(1, HiddenUsers.Mode.MASK, full.encode()).matches(1, 22, null));
        for (int i = 0; i < 2; i++) {
            try { cache.read(1, HiddenUsers.Mode.MASK, "corrupt"); throw new AssertionError("bad cache"); }
            catch (IllegalArgumentException expected) {}
        }
        check(cache.read(1, HiddenUsers.Mode.MASK, raw).matches(1, 22, null));
        check(cache.read(0, HiddenUsers.Mode.MASK, "corrupt") == HiddenUsers.empty());
        check(mask.matchesMention("Hi @ALICE!", 3, 6));
        check(!mask.matchesMention("Hi @ALICE2!", 3, 7));
        check(!mask.matchesMention("Hi ALICE!", 3, 5));
        check(!mask.matchesMention("@alice", -1, 6));
        check(!mask.matchesMention("@alice", 1, Integer.MAX_VALUE));
        check(!full.matchesMention("@33", 0, 3));
        HiddenUsers.ViewState snapshot = new HiddenUsers.ViewState(1, mask, full);
        check(snapshot.sameAs(new HiddenUsers.ViewState(1, HiddenUsers.decode(mask.encode()), full)));
        check(!snapshot.sameAs(new HiddenUsers.ViewState(2, mask, full)));
        check(!snapshot.sameAs(new HiddenUsers.ViewState(1, full, mask)));
        check(!snapshot.sameAs(new HiddenUsers.ViewState(1, HiddenUsers.empty(), full)));
        check(!snapshot.sameAs(null));
        check(mask.matchingKeys("@AL").equals(Arrays.asList("@alice")));
        check(mask.matchingKeys("22").equals(Arrays.asList("22")));
        check(mask.matchingKeys("missing").isEmpty());
        check(mask.matchingKeys("").size() == 2);
        java.util.function.Function<String, String> metadata = key -> key.equals("@alice") ? "Алиса Иванова @alice 44" : null;
        check(mask.matchingKeys("АЛИСА", metadata).equals(Arrays.asList("@alice")));
        check(mask.matchingKeys("44", metadata).equals(Arrays.asList("@alice")));
        check(mask.matchingKeys("22", metadata).equals(Arrays.asList("22")));
        check(mask.matchingKeys("missing", metadata).isEmpty());
        check(mask.matchingKeys("ИВАНОВА @ALICE 44", metadata).equals(Arrays.asList("@alice")));
        check(mask.matchingKeys("44   алиса", metadata).equals(Arrays.asList("@alice")));
        check(mask.matchingKeys("22 алиса", metadata).isEmpty());
        check(mask.matchingKeys("@alice nonexistent", metadata).isEmpty());
        check(mask.matchingKeys("  ", key -> { throw new AssertionError("unnecessary metadata lookup"); }).size() == 2);
        check(mask.matchingKeys("", key -> { throw new AssertionError("unnecessary metadata lookup"); }).size() == 2);
        check(mask.entries().get("@alice") == 100L);
        HiddenUsers ordered = HiddenUsers.empty().add("@zeta", 30).add("22", 10).add("@alpha", 30).add("99", 20);
        String originalOrder = ordered.encode();
        java.util.function.Function<String, String> names = key -> key.equals("@zeta") ? "Алиса" : key.equals("@alpha") ? "Beta" : null;
        check(ordered.sortedKeys("", HiddenUsers.Sort.INSERTION, names).equals(Arrays.asList("@zeta", "22", "@alpha", "99")));
        check(ordered.sortedKeys("", HiddenUsers.Sort.NEWEST, names).equals(Arrays.asList("@alpha", "@zeta", "99", "22")));
        check(ordered.sortedKeys("", HiddenUsers.Sort.OLDEST, names).equals(Arrays.asList("22", "99", "@alpha", "@zeta")));
        check(ordered.sortedKeys("", HiddenUsers.Sort.NAME, names).equals(Arrays.asList("22", "99", "@alpha", "@zeta")));
        check(ordered.sortedKeys("АЛИС", HiddenUsers.Sort.NAME, names).equals(Arrays.asList("@zeta")));
        check(ordered.encode().equals(originalOrder));
        check(ordered.removeIfUnchanged("@alpha", 29) == ordered);
        check(ordered.removeIfUnchanged("@missing", 30) == ordered);
        check(!ordered.removeIfUnchanged("@ALPHA", 30).entries().containsKey("@alpha"));
        check(ordered.entries().containsKey("@alpha"));
        HiddenUsers newer = ordered.remove("@alpha").add("@alpha", 31);
        check(newer.removeIfUnchanged("@alpha", 30) == newer);
        java.util.Map<String, Integer> reads = new HashMap<>();
        ordered.sortedKeys("a", HiddenUsers.Sort.NAME, key -> {
            reads.merge(key, 1, Integer::sum);
            return names.apply(key);
        });
        check(reads.values().stream().allMatch(n -> n == 1));
        List<String> source = new ArrayList<>(Arrays.asList("a", "hidden", "b", "hidden"));
        List<String> visible = HiddenUsers.project(source, value -> !"hidden".equals(value));
        check(visible.equals(Arrays.asList("a", "b")));
        check(source.size() == 4);
        check(HiddenUsers.project(source, value -> true).equals(source));
        check(HiddenUsers.project(source, value -> false).isEmpty());
        visible.clear();
        check(source.size() == 4);
        List<String> album = Arrays.asList("hidden", "a", "hidden", "b", "c");
        HiddenUsers.IndexedProjection<String> projected = HiddenUsers.projectSelected(album, 3, v -> !"hidden".equals(v));
        check(projected.items.equals(Arrays.asList("a", "b", "c")));
        check(projected.selectedIndex == 1);
        projected = HiddenUsers.projectSelected(album, 2, v -> !"hidden".equals(v));
        check(projected.items.equals(Arrays.asList("a", "hidden", "b", "c")));
        check(projected.selectedIndex == 1);
        projected = HiddenUsers.projectSelected(album, 4, v -> false);
        check(projected.items.equals(Arrays.asList("c")) && projected.selectedIndex == 0);
        check(album.size() == 5);
        try { HiddenUsers.projectSelected(album, -1, v -> true); throw new AssertionError("index"); }
        catch (IllegalArgumentException expected) {}
        String astral = "A\uD83D\uDE00@alice";
        check(HiddenUsers.validEntityRange(astral, 1, 2));
        check(!HiddenUsers.validEntityRange(astral, 1, 1));
        check(!HiddenUsers.validEntityRange(astral, 2, 1));
        check(HiddenUsers.validEntityRange(astral, 3, 6));
        check(mask.matchesMention(astral, 3, 6));
        check(!HiddenUsers.validEntityRange(astral, 3, Integer.MAX_VALUE));
        check(!HiddenUsers.validEntityRange(null, 0, 1));
        check(!HiddenUsers.validEntityRange(astral, -1, 1));
        System.out.println("HiddenUsersTest passed");
    }
}
