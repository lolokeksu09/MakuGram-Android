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
        if (!MediaFitPolicy.preferDimensions(4000, 3000, 640, 480)
                || !MediaFitPolicy.preferDimensions(100, 50, 0, 0)
                || !MediaFitPolicy.preferDimensions(Integer.MAX_VALUE, Integer.MAX_VALUE, 4000, 3000)
                || MediaFitPolicy.preferDimensions(0, 100, 0, 0)
                || MediaFitPolicy.preferDimensions(-100, -100, 0, 0)
                || MediaFitPolicy.preferDimensions(640, 480, 4000, 3000)
                || MediaFitPolicy.preferDimensions(300, 400, 400, 300)) {
            throw new AssertionError("positive pixel area, overflow and stable ties");
        }
        if (!"4000 × 3000".equals(MediaFitPolicy.resolution(4000, 3000, 0))
                || !"3000 × 4000".equals(MediaFitPolicy.resolution(4000, 3000, 90))
                || !"4000 × 3000".equals(MediaFitPolicy.resolution(4000, 3000, 180))
                || !"3000 × 4000".equals(MediaFitPolicy.resolution(4000, 3000, 270))
                || !"3000 × 4000".equals(MediaFitPolicy.resolution(4000, 3000, -90))
                || !"4000 × 3000".equals(MediaFitPolicy.resolution(4000, 3000, 45))
                || MediaFitPolicy.resolution(0, 3000, 90) != null) {
            throw new AssertionError("source resolution and orientation");
        }
        System.out.println("MediaFitPolicyTest passed");
    }
}
