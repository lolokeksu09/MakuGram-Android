// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.ventrygram;

/** Millisecond budget shared by the document requests of one account on stageQueue. */
final class TransferPace {
    static final int[] LIMITS = {0, 256, 512, 1024, 2048, 4096, 8192};
    private long owner, next;
    private int limit;

    static int valid(int value) {
        for (int limit : LIMITS) if (limit == value) return value;
        return 0;
    }
    long remaining(long user, int kb, long now) {
        if (owner != user || kb != limit) {
            limit = kb;
            owner = user;
            next = 0;
        }
        // Recheck long waits so streaming, pause and preference changes stay responsive.
        return limit <= 0 ? 0 : Math.min(500, Math.max(0L, next - now));
    }
    void sent(int bytes, long now) {
        if (limit <= 0 || bytes <= 0) return;
        long rate = limit * 1024L;
        next = now + (1000L * bytes + rate - 1) / rate;
    }
}
