/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.ventrygram;

public final class ModerationResultTest {
    private static void check(int total, int sent, int confirmed, int skipped, int unknown, int unsent) {
        ModerationResult result = ModerationResult.of(total, sent, confirmed, skipped);
        if (result.confirmed != confirmed || result.skipped != skipped
                || result.unconfirmed != unknown || result.notAttempted != unsent) {
            throw new AssertionError("Moderation result classification");
        }
    }

    public static void main(String[] args) {
        check(3, 0, 0, 0, 0, 3);
        check(3, 3, 3, 0, 0, 0);
        check(5, 2, 1, 1, 1, 2);
        check(5, 2, 2, 3, 0, 0);
        check(1, 1, 0, 0, 1, 0);
        check(2, 0, 0, 1, 0, 1);
        for (int[] input : new int[][] {{1,2,0,0},{1,0,1,0},{1,1,0,1},{-1,0,0,0},{1,0,0,-1}}) {
            try {
                ModerationResult.of(input[0], input[1], input[2], input[3]);
                throw new AssertionError("Invalid counts accepted");
            } catch (IllegalArgumentException expected) {}
        }
        System.out.println("ModerationResultTest passed");
    }
}
