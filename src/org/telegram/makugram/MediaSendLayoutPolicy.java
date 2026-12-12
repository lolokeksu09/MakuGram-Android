/* MakuGram Android adaptation. SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

/** Conservative layout bounds in pixels. Thresholds supplied by the Android dp adapter. */
public final class MediaSendLayoutPolicy {
    private MediaSendLayoutPolicy() {}

    public static int availableHeight(int height, int top, int header, int bottom, int emoji) {
        long room = (long) Math.max(0, height) - Math.max(0, top) - Math.max(0, header)
                - Math.max(0, bottom) - Math.max(0, emoji);
        return (int) Math.max(0, room);
    }

    public static int captionLines(boolean enabled, boolean landscape, int width, int room,
                                   int minimumRoom, int wideThreshold) {
        if (!enabled || width <= 0 || minimumRoom <= 0 || wideThreshold < minimumRoom
                || room < minimumRoom) return 4;
        if (!landscape) return 8;
        if (width < wideThreshold) return 4;
        return room >= wideThreshold ? 8 : 6;
    }

    public static int previewPadding(int nativePadding, int width, int height, int room,
                                     boolean landscape, int minimumRoom, int wideThreshold) {
        if (nativePadding <= 0 || height <= 0
                || captionLines(true, landscape, width, room, minimumRoom, wideThreshold) == 4) {
            return nativePadding;
        }
        // Never increase the native padding, even when the measured preview is constrained.
        return Math.min(nativePadding, height / 5);
    }
}
