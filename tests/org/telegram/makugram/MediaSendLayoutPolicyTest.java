/* MakuGram Android adaptation. SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

public final class MediaSendLayoutPolicyTest {
    private static void check(int actual, int expected, String message) {
        if (actual != expected) throw new AssertionError(message + ": " + actual + " != " + expected);
    }
    public static void main(String[] args) {
        check(MediaSendLayoutPolicy.availableHeight(900, 24, 56, 300, 20), 500, "keyboard and emoji");
        check(MediaSendLayoutPolicy.availableHeight(400, 24, 56, 350, 20), 0, "no remaining room");
        check(MediaSendLayoutPolicy.availableHeight(800, -1, 56, -1, -1), 744, "negative insets ignored");
        check(MediaSendLayoutPolicy.availableHeight(100, Integer.MAX_VALUE, Integer.MAX_VALUE, 0, 0), 0, "overflow");
        check(MediaSendLayoutPolicy.captionLines(false, false, 400, 900, 420, 600), 4, "disabled");
        check(MediaSendLayoutPolicy.captionLines(true, false, 400, 419, 420, 600), 4, "compact");
        check(MediaSendLayoutPolicy.captionLines(true, false, 400, 420, 420, 600), 8, "portrait boundary");
        check(MediaSendLayoutPolicy.captionLines(true, true, 599, 450, 420, 600), 4, "narrow landscape");
        check(MediaSendLayoutPolicy.captionLines(true, true, 900, 420, 420, 600), 6, "landscape boundary");
        check(MediaSendLayoutPolicy.captionLines(true, true, 900, 600, 420, 600), 8, "large landscape");
        check(MediaSendLayoutPolicy.previewPadding(200, 400, 700, 419, false, 420, 600), 200, "keyboard preserves native");
        check(MediaSendLayoutPolicy.previewPadding(250, 900, 500, 420, true, 420, 600), 100, "wide landscape preview");
        check(MediaSendLayoutPolicy.previewPadding(50, 900, 500, 420, true, 420, 600), 50, "never increases padding");
        check(MediaSendLayoutPolicy.previewPadding(250, 599, 500, 450, true, 420, 600), 250, "narrow landscape preview");
        System.out.println("MediaSendLayoutPolicyTest passed");
    }
}
