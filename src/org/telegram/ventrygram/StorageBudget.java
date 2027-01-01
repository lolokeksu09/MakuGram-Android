// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.ventrygram;

/** Sizes follow Telegram's CacheControlActivity and AutoDeleteMediaTask (1000 MiB). */
final class StorageBudget {
    private static final long MIB = 1024L * 1024L;
    private static final long UNIT = 1000L * MIB;

    static int suggest(long total, long available) {
        if (total <= 0 || available < 0 || available > total) return 0;
        // Never suggest a limit which Telegram's slider would show as unlimited.
        // Leave at least two thirds of the current free space outside the target.
        long capacity = total / MIB;
        long budget = available / UNIT / 3;
        if (budget >= 32 && capacity > 32000) return 32;
        if (budget >= 16 && capacity > 16000) return 16;
        if (capacity > 5000 && (capacity > 17000 || budget >= 5)) return 5;
        return 2;
    }
    private StorageBudget() {}
}
