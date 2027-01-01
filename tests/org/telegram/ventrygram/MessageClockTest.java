package org.telegram.ventrygram;
import java.time.ZoneId;

public final class MessageClockTest {
    private static int count;
    private static void check(int seconds, String zone, String expected) {
        String actual = MessageClock.format(seconds, ZoneId.of(zone));
        if (!expected.equals(actual)) throw new AssertionError(zone + ": " + actual + " != " + expected);
        count++;
    }
    public static void main(String[] args) {
        check(0, "UTC", "00:00:00");
        check(1, "UTC", "00:00:01");
        check(3661, "UTC", "01:01:01");
        check(86399, "UTC", "23:59:59");
        check(86400, "UTC", "00:00:00");
        check(0, "Asia/Kolkata", "05:30:00");
        check(0, "America/New_York", "19:00:00");
        check(-1, "UTC", "23:59:59");
        check(2147483647, "UTC", "03:14:07");
        System.out.println("PASS: " + count + " message clock cases");
    }
}
