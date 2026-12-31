/* MakuGram Android adaptation. SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

/** Conservative mobile adaptation of the desktop compact row (42px, 32px avatar). */
public final class CompactDialogPolicy {
    private CompactDialogPolicy() {}
    public static boolean eligible(boolean enabled, boolean mainList, boolean specialRow) {
        return enabled && mainList && !specialRow;
    }
    public static int heightDp(boolean threeLines) { return threeLines ? 66 : 60; }
    public static int heightDp(boolean threeLines, boolean tight) {
        return heightDp(threeLines) - (tight ? 6 : 0);
    }
    public static int avatarDp(boolean threeLines) { return threeLines ? 48 : 44; }
    public static int heightSavingDp(boolean threeLines) {
        return (threeLines ? 76 : 70) - heightDp(threeLines);
    }
}
