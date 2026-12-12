/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

public final class SettingsCategorySearchTest {
    private static void check(boolean value) {
        if (!value) throw new AssertionError("Category search");
    }
    public static void main(String[] args) {
        check(SettingsCategorySearch.matches("Медиа Качество Разрешение", "МЕДИА"));
        check(SettingsCategorySearch.matches("Медиа Качество Разрешение", "разреш  кач"));
        check(!SettingsCategorySearch.matches("Медиа Качество", "медиа телефон"));
        check(SettingsCategorySearch.matches("Hidden Users MASK FULL", "full mask"));
        check(!SettingsCategorySearch.matches("Hidden Users", "spam"));
        check(SettingsCategorySearch.matches("Media", ""));
        check(SettingsCategorySearch.matches("Media", "   "));
        check(SettingsCategorySearch.matches("Media", null));
        check(!SettingsCategorySearch.matches(null, "media"));
        System.out.println("SettingsCategorySearchTest passed");
    }
}
