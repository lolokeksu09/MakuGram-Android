/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

import java.util.ArrayList;
import java.util.Locale;

final class ChannelToolsPolicy {
    private ChannelToolsPolicy() {}

    static String safeName(String name) {
        if (name == null) return "";
        StringBuilder safe = new StringBuilder();
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (Character.isISOControl(c) || Character.getType(c) == Character.FORMAT
                    || Character.getType(c) == Character.LINE_SEPARATOR || Character.getType(c) == Character.PARAGRAPH_SEPARATOR) {
                safe.append(' ');
            } else safe.append(c);
        }
        return safe.toString().trim();
    }

    static boolean similar(int w, int h, long ms, int cw, int ch, long cms, boolean scaled) {
        if (w <= 0 || h <= 0 || cw <= 0 || ch <= 0 || ms < 0 || cms < 0) return false;
        if ((ms == 0) != (cms == 0) || Math.abs(ms - cms) > 1000L) return false;
        if (w == cw && h == ch) return true;
        if (!scaled) return false;
        double a = (double) w * ch, b = (double) cw * h;
        return Math.abs(a - b) <= 0.01 * Math.max(a, b);
    }

    static String[] terms(String raw) {
        ArrayList<String> result = new ArrayList<>();
        for (String part : raw.split(",")) {
            String term = part.trim().toLowerCase(Locale.ROOT);
            if (!term.isEmpty() && !result.contains(term)) result.add(term);
        }
        return result.toArray(new String[0]);
    }

    static boolean matches(String[] terms, String text) {
        if (text == null) return false;
        String lower = text.toLowerCase(Locale.ROOT);
        for (String term : terms) if (lower.contains(term)) return true;
        return false;
    }

    static boolean inScope(String[] terms, String title, long id) {
        if (terms.length == 0) return true;
        String lower = title.toLowerCase(Locale.ROOT);
        for (String term : terms) {
            if (term.matches("-?[0-9]+")) {
                if (term.equals(Long.toString(id))) return true;
            } else if (lower.contains(term)) return true;
        }
        return false;
    }

    static boolean stale(int now, int timestamp, int days) {
        return days > 0 && timestamp > 0 && now - (long) timestamp >= 86400L * days;
    }

    static boolean unchanged(long owner, long currentOwner, long target, long current, int top, int latest,
                             int localTop, boolean adminOrDraft) {
        return owner > 0 && currentOwner == owner && target != 0 && target != owner && target != 777000L
                && current == target && top > 0 && top == latest && (localTop == 0 || localTop == top)
                && !adminOrDraft;
    }
}
