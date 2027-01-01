/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.ventrygram;

/** Reporting only. A sent but unconfirmed mutation may have succeeded on the server. */
public final class ModerationResult {
    public final int confirmed, skipped, unconfirmed, notAttempted;
    private ModerationResult(int confirmed, int skipped, int unconfirmed, int notAttempted) {
        this.confirmed = confirmed;
        this.skipped = skipped;
        this.unconfirmed = unconfirmed;
        this.notAttempted = notAttempted;
    }

    public static ModerationResult of(int total, int attempted, int confirmed, int skipped) {
        if (total < 0 || attempted < 0 || confirmed < 0 || skipped < 0
                || confirmed > attempted || (long) attempted + skipped > total) {
            throw new IllegalArgumentException("Invalid moderation counts");
        }
        return new ModerationResult(confirmed, skipped, attempted - confirmed, total - attempted - skipped);
    }
}
