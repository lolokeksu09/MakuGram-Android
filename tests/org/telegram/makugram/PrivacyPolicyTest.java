/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

import java.util.Set;

public final class PrivacyPolicyTest {
    private static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    private static void invalid(String raw) {
        try { PrivacyPolicy.hiddenDialogs(raw); }
        catch (IllegalArgumentException expected) { return; }
        throw new AssertionError("Expected invalid input");
    }
    public static void main(String[] args) {
        check(!PrivacyPolicy.hidePhone(false, false));
        check(PrivacyPolicy.hidePhone(true, false));
        check(PrivacyPolicy.hidePhone(false, true));
        check(PrivacyPolicy.hidePhone(true, true));
        check(PrivacyPolicy.showProfileDetails(true, false));
        check(!PrivacyPolicy.showProfileDetails(true, true));
        check(!PrivacyPolicy.showProfileDetails(false, false));
        check(!PrivacyPolicy.showProfileDetails(false, true));
        check(PrivacyPolicy.hiddenDialogs(null).isEmpty());
        check(PrivacyPolicy.hiddenDialogs("  , ; ").isEmpty());
        check(PrivacyPolicy.hiddenDialogs("123, -456; 123\n789").equals(Set.of(123L, -456L, 789L)));
        check(!PrivacyPolicy.hiddenDialogs("123").contains(-123L));
        invalid("0"); invalid("@username"); invalid("9223372036854775808");
        invalid("-9223372036854775808"); invalid(" ".repeat(16385));
        StringBuilder many = new StringBuilder();
        for (int i = 1; i <= 513; i++) many.append(i).append(',');
        invalid(many.toString());
        try { PrivacyPolicy.hiddenDialogs("123").add(456L); throw new AssertionError(); }
        catch (UnsupportedOperationException expected) { }
        System.out.println("PrivacyPolicy checks passed");
    }
}
