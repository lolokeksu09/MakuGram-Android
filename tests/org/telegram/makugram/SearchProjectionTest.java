package org.telegram.makugram;
import java.util.List;
public final class SearchProjectionTest {
    private static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    public static void main(String[] args) {
        SearchProjection<String> p = new SearchProjection<>();
        SpamFilter filter = SpamFilter.compile("*спам*");
        p.add("спам один", x -> !filter.matches(x));
        p.add("спам два", x -> !filter.matches(x));
        check(p.raw().size() == 2 && p.visible().isEmpty());
        check(p.raw().get(p.raw().size()-1).equals("спам два"));
        p.add("нормальное сообщение", x -> !filter.matches(x));
        check(p.visible().equals(List.of("нормальное сообщение")));
        p.add("спам три", x -> !filter.matches(x));
        check(p.raw().get(3).equals("спам три") && p.visible().size() == 1);
        p.clear(); check(p.raw().isEmpty() && p.visible().isEmpty());
        p.add("спам", x -> true); check(p.raw().equals(p.visible()));
        System.out.println("6 search projection checks passed");
    }
}
