package org.telegram.ventrygram;
import java.util.List;
public final class SearchProjectionTest {
    private static void check(boolean ok) { if (!ok) throw new AssertionError(); }

    private static void checkUnmodifiable(Runnable mutation) {
        try {
            mutation.run();
        } catch (UnsupportedOperationException expected) {
            return;
        }
        throw new AssertionError("Projection view allowed mutation");
    }

    public static void main(String[] args) {
        SearchProjection<String> p = new SearchProjection<>();
        SpamFilter filter = SpamFilter.compile("*спам*");
        List<String> rawView = p.raw();
        List<String> visibleView = p.visible();
        p.add("спам один", x -> !filter.matches(x));
        p.add("спам два", x -> !filter.matches(x));
        check(p.raw().size() == 2 && p.visible().isEmpty());
        check(p.raw().get(p.raw().size()-1).equals("спам два"));
        check(rawView.equals(List.of("спам один", "спам два")));
        check(visibleView.isEmpty());

        p.add("нормальное сообщение", x -> !filter.matches(x));
        check(p.visible().equals(List.of("нормальное сообщение")));
        p.add("спам три", x -> !filter.matches(x));
        check(p.raw().get(3).equals("спам три") && p.visible().size() == 1);
        check(rawView.equals(List.of("спам один", "спам два", "нормальное сообщение", "спам три")));

        // A later mixed page repeats both a kept item and a filtered item.
        p.add("ещё сообщение", x -> !filter.matches(x));
        p.add("спам один", x -> !filter.matches(x));
        p.add("нормальное сообщение", x -> !filter.matches(x));
        List<String> expectedRaw = List.of("спам один", "спам два", "нормальное сообщение",
                "спам три", "ещё сообщение", "спам один", "нормальное сообщение");
        List<String> expectedVisible = List.of("нормальное сообщение", "ещё сообщение", "нормальное сообщение");
        check(rawView.equals(expectedRaw));
        check(visibleView.equals(expectedVisible));

        for (List<String> view : List.of(rawView, visibleView)) {
            checkUnmodifiable(() -> view.add("unexpected"));
            checkUnmodifiable(() -> view.set(0, "unexpected"));
            checkUnmodifiable(() -> view.remove(0));
        }
        check(p.raw().equals(expectedRaw));
        check(p.visible().equals(expectedVisible));

        IllegalStateException failure = new IllegalStateException("predicate failed");
        try {
            p.add("failed item", x -> { throw failure; });
            throw new AssertionError("Predicate exception was swallowed");
        } catch (IllegalStateException actual) {
            check(actual == failure);
        }
        check(p.raw().equals(expectedRaw));
        check(p.visible().equals(expectedVisible));

        p.clear(); check(p.raw().isEmpty() && p.visible().isEmpty());
        check(rawView.isEmpty() && visibleView.isEmpty());
        p.add("спам", x -> true); check(p.raw().equals(p.visible()));
        check(rawView.equals(List.of("спам")));
        check(visibleView.equals(List.of("спам")));
        System.out.println("6 search projection checks passed");
    }
}
