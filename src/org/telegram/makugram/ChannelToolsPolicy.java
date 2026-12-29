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

    /** CPU-only equivalent of MakuGram 1.2's two directional hashes, luminance and colour comparison. */
    static final class Frame {
        private long horizontal, vertical;
        private final double[] luma = new double[256];
        private final int[] colors = new int[192];
        private final double deviation;
        Frame(int[] pixels) {
            if (pixels == null || pixels.length != 256) throw new IllegalArgumentException("16 x 16");
            double mean = 0;
            for (int i = 0; i < pixels.length; i++) {
                int rgb = pixels[i];
                luma[i] = (11 * ((rgb >>> 16) & 255) + 16 * ((rgb >>> 8) & 255) + 5 * (rgb & 255)) / 32;
                mean += luma[i] / 256;
            }
            double variance = 0;
            for (int i = 0; i < pixels.length; i++) {
                luma[i] -= mean;
                variance += luma[i] * luma[i] / 256;
            }
            deviation = Math.sqrt(variance);
            if (deviation < 5) return;
            for (int i = 0; i < pixels.length; i++) luma[i] /= deviation;
            for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) {
                int index = y * 8 + x;
                if (sample(x,y,9,8) > sample(x+1,y,9,8)) horizontal |= 1L << index;
                if (sample(x,y,8,9) > sample(x,y+1,8,9)) vertical |= 1L << index;
                int a = y * 32 + x * 2;
                for (int c = 0; c < 3; c++) {
                    int shift = c * 8;
                    colors[index * 3 + c] = (((pixels[a] >>> shift) & 255) + ((pixels[a+1] >>> shift) & 255)
                            + ((pixels[a+16] >>> shift) & 255) + ((pixels[a+17] >>> shift) & 255)) / 4;
                }
            }
        }

        private double sample(int x, int y, int w, int h) {
            double u = (x + 0.5) * 16 / w - 0.5, v = (y + 0.5) * 16 / h - 0.5;
            int base = (int) v * 16 + (int) u;
            u -= (int) u;
            v -= (int) v;
            return (1-v) * ((1-u)*luma[base] + u*luma[base+1]) + v*((1-u)*luma[base+16] + u*luma[base+17]);
        }

        boolean useful() { return deviation >= 5; }

        int similarity(Frame other) {
            if (other == null || deviation < 5 || other.deviation < 5) return 0;
            int h = Long.bitCount(horizontal ^ other.horizontal);
            int v = Long.bitCount(vertical ^ other.vertical);
            if (h > 16 || v > 16) return 0;
            double correlation = 0, distance = 0;
            for (int i = 0; i < luma.length; i++) correlation += luma[i] * other.luma[i] / luma.length;
            if (correlation < 0.68) return 0;
            for (int i = 0; i < colors.length; i++) distance += Math.abs(colors[i] - other.colors[i]);
            distance /= colors.length;
            if (distance > 40) return 0;
            return (int) Math.round((64 - h) * 20.0 / 64 + (64 - v) * 15.0 / 64
                    + Math.min(1, correlation) * 50 + (1 - distance / 128) * 15);
        }
    }

    static boolean exactDimensions(int w, int h, int cw, int ch) {
        return w > 0 && h > 0 && ((w == cw && h == ch) || (w == ch && h == cw));
    }

    static boolean similar(int w, int h, long ms, int cw, int ch, long cms, boolean scaled) {
        if (w <= 0 || h <= 0 || cw <= 0 || ch <= 0 || ms < 0 || cms < 0) return false;
        if ((ms == 0) != (cms == 0) || Math.abs(ms - cms) > 1500L
                && Math.abs(Math.round(ms / 1000.0) - Math.round(cms / 1000.0)) > 1L) return false;
        if (exactDimensions(w, h, cw, ch)) return true;
        if (!scaled) return false;
        double aspect = (double) w / h;
        return Math.min(Math.abs((double)cw/ch - aspect), Math.abs((double)ch/cw - aspect)) <= 0.25 * Math.max(0.1, aspect);
    }

    /** Bound text kept in memory per chat, even for long multi-keyword server searches. */
    static final class KeywordHits {
        final java.util.BitSet tags = new java.util.BitSet();
        final ArrayList<String> preview = new ArrayList<>();
        private final ArrayList<Integer> ids = new ArrayList<>();
        private final ArrayList<Integer> dates = new ArrayList<>();
        void accept(int tag, int id, int date, String text) {
            if (tag < 0 || id <= 0 || date <= 0 || text == null) return;
            tags.set(tag);
            if (ids.contains(id)) return;
            int pos = 0;
            while (pos < dates.size() && (dates.get(pos) > date || dates.get(pos) == date && ids.get(pos) > id)) pos++;
            if (pos >= 3) return;
            ids.add(pos, id);
            dates.add(pos, date);
            preview.add(pos, text);
            if (preview.size() > 3) { ids.remove(3); dates.remove(3); preview.remove(3); }
        }
        boolean matches(int required, boolean all) { return required > 0 && !preview.isEmpty() && (!all || tags.cardinality() == required); }
        int firstId() { return ids.get(0); }
        int firstDate() { return dates.get(0); }
    }

    static boolean botReply(String message, boolean media) {
        String text = message == null ? "" : message.trim();
        return media || !text.equals("/start") && !text.startsWith("/start ");
    }

    static String emojiKey(String value) {
        return value == null ? "" : value.trim().replace("\ufe0f", "").replace("\ufe0e", "");
    }

    static boolean staleBot(int now, int lastDate, int firstUnread, int days, boolean deleted, boolean unread, boolean replied) {
        return (deleted || unread || !replied)
                && (lastDate <= 0 || stale(now, lastDate, days) || unread && stale(now, firstUnread, days));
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
