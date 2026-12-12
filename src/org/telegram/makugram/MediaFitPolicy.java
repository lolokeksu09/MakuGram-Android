/* MakuGram Android adaptation. SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

/** Conservative fit cap using known source geometry; never enlarge the native fit. */
public final class MediaFitPolicy {
    private MediaFitPolicy() {}

    public static float cap(float nativeFit, float bitmapWidth, float bitmapHeight, int sourceWidth, int sourceHeight) {
        if (!(nativeFit > 0f) || !Float.isFinite(nativeFit) || !(bitmapWidth > 0f) || !(bitmapHeight > 0f)
                || !Float.isFinite(bitmapWidth) || !Float.isFinite(bitmapHeight)
                || sourceWidth <= 0 || sourceHeight <= 0) return nativeFit;
        double ratio = (double) bitmapWidth / bitmapHeight;
        double sourceRatio = (double) sourceWidth / sourceHeight;
        if (!matches(ratio, sourceRatio)) {
            if (!matches(ratio, 1d / sourceRatio)) return nativeFit;
            int temp = sourceWidth;
            sourceWidth = sourceHeight;
            sourceHeight = temp;
        }
        return Math.min(nativeFit, Math.min(sourceWidth / bitmapWidth, sourceHeight / bitmapHeight));
    }

    /** Display geometry for a stored photo; mirrors native quarter-turn orientation. */
    public static String resolution(int width, int height, int rotationDegrees) {
        if (width <= 0 || height <= 0) return null;
        if (rotationDegrees % 90 == 0 && Math.floorMod(rotationDegrees, 180) == 90) {
            return height + " × " + width;
        }
        return width + " × " + height;
    }

    /** Prefer the largest positive pixel area; keep the first candidate on ties. */
    public static boolean preferDimensions(int width, int height, int currentWidth, int currentHeight) {
        if (width <= 0 || height <= 0) return false;
        return currentWidth <= 0 || currentHeight <= 0
                || (long) width * height > (long) currentWidth * currentHeight;
    }

    private static boolean matches(double a, double b) {
        return Math.abs(a / b - 1d) <= 0.05d;
    }
}
