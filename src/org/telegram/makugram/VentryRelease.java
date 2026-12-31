/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

import java.util.regex.Pattern;

/** Only the stable Android distribution has the permanent update identity. */
final class VentryRelease {
    private VentryRelease() {}
    static final String VERSION = "3.0.3";
    static final String PACKAGE = "dev.ventry.gram.web";
    private static final String DOWNLOAD = "https://github.com/lolokeksu09/MakuGram-Android/releases/download/";
    private static final String PART = "(?:0|[1-9][0-9]{0,8})";
    private static final Pattern STABLE = Pattern.compile("v?" + PART + "\\." + PART + "\\." + PART);

    static String version(String tag) {
        if (tag == null || !STABLE.matcher(tag).matches()) return "";
        return tag.startsWith("v") ? tag.substring(1) : tag;
    }

    static boolean newer(String current, String next) {
        String before = version(current), after = version(next);
        if (before.isEmpty() || after.isEmpty()) return false;
        String[] a = before.split("\\."), b = after.split("\\.");
        for (int i = 0; i < 3; i++) {
            int diff = Integer.parseInt(b[i]) - Integer.parseInt(a[i]);
            if (diff != 0) return diff > 0;
        }
        return false;
    }

    static boolean candidate(String current, String actual, String expected) {
        return newer(current, actual)
                && (expected == null || version(expected).equals(version(actual)));
    }

    static boolean asset(String tag, String name, String url, boolean arm64) {
        String release = version(tag);
        if (release.isEmpty() || name == null) return false;
        String stem = "VentryGram-" + release;
        boolean compatible = name.equals(stem + ".apk") || name.equals(stem + "-universal.apk")
                || arm64 && (name.equals(stem + "-arm64.apk") || name.equals(stem + "-arm64-v8a.apk"));
        return compatible && (DOWNLOAD + tag + "/" + name).equals(url);
    }

    // Display as a plain string, never as HTML or linkified Markdown. Avoid directional
    // controls, invisible formatting and surrogate pairs split by the length bound.
    static String notes(String body) {
        if (body == null || body.isEmpty()) return "";
        StringBuilder text = new StringBuilder();
        int i = 0, lines = 0;
        while (i < body.length() && text.length() < 1197 && lines < 18) {
            int c = body.codePointAt(i);
            i += Character.charCount(c);
            if (c == '\n') {
                text.append('\n');
                lines++;
            } else if (c == '\t') {
                text.append(' ');
            } else if (!Character.isISOControl(c) && Character.getType(c) != Character.FORMAT
                    && Character.getType(c) != Character.SURROGATE
                    && c != 0x2028 && c != 0x2029) {
                text.appendCodePoint(c);
            }
        }
        if (i < body.length()) text.append('…');
        return text.toString().trim();
    }
}
