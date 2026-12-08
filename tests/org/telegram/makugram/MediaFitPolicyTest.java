/* MakuGram Android adaptation. SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

public final class MediaFitPolicyTest {
    private static void check(float actual, float expected, String message) {
        if (Math.abs(actual - expected) > 0.0001f || !Float.isFinite(actual)) {
            throw new AssertionError(message + ": " + actual + " != " + expected);
        }
    }

    public static void main(String[] args) {
        check(MediaFitPolicy.cap(3, 100, 50, 100, 50), 1, "small photo");
        check(MediaFitPolicy.cap(.5f, 2000, 1000, 2000, 1000), .5f, "large photo");
        check(MediaFitPolicy.cap(10, 100, 50, 400, 200), 4, "decoded thumbnail");
        check(MediaFitPolicy.cap(10, 50, 100, 400, 200), 4, "rotated decoded photo");
        check(MediaFitPolicy.cap(2, 100, 100, 100, 50), 2, "unknown crop");
        check(MediaFitPolicy.cap(2, 100, 50, 0, 0), 2, "unknown source size");
        check(MediaFitPolicy.cap(2, 0, 50, 100, 50), 2, "empty bitmap");
        check(MediaFitPolicy.cap(2, Float.NaN, 50, 100, 50), 2, "invalid bitmap");
        check(MediaFitPolicy.cap(1, 200, 100, 100, 50), .5f, "upscaled decoder");
        check(MediaFitPolicy.cap(1, 100, 50, 100, 50), 1, "same size");
        System.out.println("MediaFitPolicyTest passed");
    }
}
