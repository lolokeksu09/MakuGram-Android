package org.telegram.makugram;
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
        System.out.println("HiddenUsersTest passed");
    }
}
