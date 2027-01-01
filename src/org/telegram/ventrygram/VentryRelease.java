/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.ventrygram;

import java.util.regex.Pattern;

/** Only the stable Android distribution has the permanent update identity. */
final class VentryRelease {
    private VentryRelease() {}
    static final String VERSION = "1.0v";
    static final String PACKAGE = "dev.ventry.gram.web";
    private static final String DOWNLOAD = "https://github.com/lolokeksu09/VentryGram/releases/download/";
    private static final String PART = "(?:0|[1-9][0-9]{0,8})";
    private static final String REST = "\\." + PART + "(?:\\." + PART + ")?";
    private static final Pattern LEGACY = Pattern.compile("v?" + PART + REST);
    private static final Pattern CURRENT = Pattern.compile("[1-9][0-9]{0,8}" + REST + "v");

    static String version(String tag) {
        if (tag == null) return "";
        if (CURRENT.matcher(tag).matches()) return tag;
        if (!LEGACY.matcher(tag).matches()) return "";
        return tag.startsWith("v") ? tag.substring(1) : tag;
    }

    private static int[] order(String tag) {
        String value = version(tag);
        if (value.isEmpty()) return null;
        // A trailing v starts a distinct series. Historical v1.0 and 1.0 must stay older than 1.0v.
        boolean current = value.endsWith("v");
        if (current) value = value.substring(0, value.length() - 1);
        String[] parts = value.split("\\.");
        int major = Integer.parseInt(parts[0]);
        int minor = Integer.parseInt(parts[1]);
        int patch = parts.length == 3 ? Integer.parseInt(parts[2]) : 0;
        // The four signed previews 3.0.0–3.0.3 preceded the 1.0 numbering reset.
        // Keep their order, but never offer them to a stable installation.
        boolean preview = parts.length == 3 && major == 3 && minor == 0 && patch <= 3;
        int series = current ? 3 : major == 0 ? 0 : preview ? 1 : 2;
        return new int[]{series, major, minor, patch};
    }

    static boolean newer(String current, String next) {
        int[] a = order(current), b = order(next);
        if (a == null || b == null) return false;
        for (int i = 0; i < a.length; i++) {
            if (a[i] != b[i]) return b[i] > a[i];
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
