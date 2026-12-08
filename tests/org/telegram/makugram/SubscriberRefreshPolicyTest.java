/* MakuGram Android adaptation. SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

public final class SubscriberRefreshPolicyTest {
    private static void check(long actual, long expected, String message) {
        if (actual != expected) throw new AssertionError(message + ": " + actual + " != " + expected);
    }
    public static void main(String[] args) {
        SubscriberRefreshPolicy p = new SubscriberRefreshPolicy();
        check(p.delay(1, 2, 0, 0), 0, "first attempt");
        p.attempt(1, 2, 100, 1000);
        check(p.delay(1, 2, 100, 1000), 60000, "no new result");
        check(p.delay(1, 2, 10100, 1000), 50000, "backoff");
        check(p.delay(1, 2, 60100, 1000), 0, "retry boundary");
        check(p.delay(1, 2, 5100, 1001), 5000, "new result");
        check(p.delay(1, 2, 10100, 1001), 0, "normal boundary");
        check(p.delay(1, 2, 10100, 999), 0, "wall clock changed");
        check(p.delay(1, 2, 10100, 0), 50000, "missing result");
        check(p.delay(3, 2, 100, 1000), 0, "account changed");
        check(p.delay(1, 4, 100, 1000), 0, "channel changed");
        check(p.delay(0, 2, 100, 0), 60000, "invalid owner");
        check(p.delay(1, 0, 100, 0), 60000, "invalid channel");
        check(p.delay(1, 2, 99, 1001), 10000, "monotonic reset");
        p.attempt(1, 2, 60100, 1001);
        check(p.delay(1, 2, 70100, 1001), 50000, "new retry state");
        System.out.println("SubscriberRefreshPolicyTest passed");
    }
}
