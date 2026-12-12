/* MakuGram Android adaptation. SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

/** UI-thread scheduler state, scoped to an owner and channel. No network ownership. */
public final class SubscriberRefreshPolicy {
    public static final long NORMAL_MS = 10_000L;
    public static final long RETRY_MS = 60_000L;
    private long owner, channel, attemptedAt, resultAtAttempt;
    private boolean attempted;

    public long delay(long owner, long channel, long now, long result) {
        if (owner <= 0 || channel <= 0 || now < 0) return RETRY_MS;
        if (!attempted || this.owner != owner || this.channel != channel) return 0L;
        long interval = result != 0 && result != resultAtAttempt ? NORMAL_MS : RETRY_MS;
        // elapsedRealtime is monotonic. A reset is handled conservatively.
        if (now < attemptedAt) return interval;
        return Math.max(0L, interval - (now - attemptedAt));
    }

    public void attempt(long owner, long channel, long now, long result) {
        if (owner <= 0 || channel <= 0 || now < 0) return;
        this.owner = owner;
        this.channel = channel;
        attemptedAt = now;
        resultAtAttempt = result;
        attempted = true;
    }
}
