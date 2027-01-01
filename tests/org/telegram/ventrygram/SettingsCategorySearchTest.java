/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.ventrygram;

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
        String ghost = SettingsCategorySearch.aliases("GHOST");
        check(SettingsCategorySearch.matches(ghost, "ИНКОГНИТО ghost"));
        check(SettingsCategorySearch.matches(ghost, "ghjxntybt"));
        check(SettingsCategorySearch.matches(ghost, "прщые"));
        check(!SettingsCategorySearch.matches(ghost, "голосом"));
        check(SettingsCategorySearch.matches("Счёт", "счет"));
        check(SettingsCategorySearch.matches(SettingsCategorySearch.aliases("MESSAGES"), "без-автора валют"));
        check(SettingsCategorySearch.matches(SettingsCategorySearch.aliases("ABOUT"), "apk обнов"));
        check(SettingsCategorySearch.aliases("UNKNOWN").isEmpty());
        System.out.println("SettingsCategorySearchTest passed");
    }
}
