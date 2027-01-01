package org.telegram.ventrygram;

public final class CompactDialogPolicyTest {
    private static void require(boolean value) {
        if (!value) throw new AssertionError("Compact row invariant");
    }
    public static void main(String[] args) {
        for (int i = 0; i < 8; i++) {
            boolean enabled = (i & 1) != 0, main = (i & 2) != 0, special = (i & 4) != 0;
            require(CompactDialogPolicy.eligible(enabled, main, special) == (i == 3));
        }
        for (boolean three : new boolean[] {false, true}) {
            int height = CompactDialogPolicy.heightDp(three), avatar = CompactDialogPolicy.avatarDp(three);
            require(height >= 48);
            require(avatar + 12 <= height);
            require(CompactDialogPolicy.heightSavingDp(three) == 10);
            require((three ? 76 : 70) - height == 10);
            require((three ? 43 : 38) - 4 + 21 <= height);
            require((three ? 40 : 36) - 4 + 28 <= height);
        }
        System.out.println("PASS: 20 compact dialog policy assertions");
    }
}
