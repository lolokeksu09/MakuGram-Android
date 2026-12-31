// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.makugram;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Only these six bounded numbers cross the SAF boundary. No account data or arbitrary preferences. */
final class VentryStudioData {
    static final String[] NAMES = {"Graphite", "Midnight", "Obsidian", "Glacier", "Ventry Glass"};
    static final int[] MIN = {4, 55, 40, 0}, MAX = {28, 100, 56, 150};
    private static final int[][] DEFAULTS = {
        {12, 100, 48, 80}, {18, 88, 52, 100}, {8, 100, 46, 60},
        {24, 94, 52, 95}, {20, 64, 54, 110}
    };
    private static final Pattern FILE = Pattern.compile("VentryGram Theme 1\\r?\\n"
            + "preset=([1-5])\\r?\\naccent=([0-4])\\r?\\nradius=([0-9]{1,2})\\r?\\n"
            + "opacity=([0-9]{1,3})\\r?\\navatar=([0-9]{1,2})\\r?\\nmotion=([0-9]{1,3})\\r?\\n?");
    final int preset, accent;
    final int[] values;

    VentryStudioData(int preset, int accent, int... settings) {
        if (preset < 1 || preset > NAMES.length || accent < 0 || accent > 4 || settings.length != MIN.length)
            throw new IllegalArgumentException();
        for (int i = 0; i < settings.length; i++) {
            if (settings[i] < MIN[i] || settings[i] > MAX[i]) throw new IllegalArgumentException();
        }
        this.preset = preset;
        this.accent = accent;
        this.values = settings.clone();
    }

    static VentryStudioData defaults(int preset, int accent) {
        return new VentryStudioData(preset, accent, DEFAULTS[preset - 1]);
    }

    VentryStudioData copy() {
        return new VentryStudioData(preset, accent, values);
    }

    boolean matches(VentryStudioData other) {
        return preset == other.preset && accent == other.accent && java.util.Arrays.equals(values, other.values);
    }

    // Same sRGB interpolation as the native chat_outBubble in design20.py.
    static int outgoing(int surface, int accent, boolean dark) {
        float amount = dark ? 0.14f : 0.09f;
        int result = 0xff000000;
        for (int shift = 0; shift <= 16; shift += 8) {
            int from = surface >>> shift & 255, to = accent >>> shift & 255;
            result |= (int) (from * (1f - amount) + to * amount) << shift;
        }
        return result;
    }

    byte[] encode() {
        return ("VentryGram Theme 1\npreset=" + preset + "\naccent=" + accent
                + "\nradius=" + values[0] + "\nopacity=" + values[1] + "\navatar=" + values[2]
                + "\nmotion=" + values[3] + "\n").getBytes(StandardCharsets.US_ASCII);
    }

    static VentryStudioData decode(InputStream input) throws IOException {
        if (input == null) throw new IOException();
        byte[] buffer = new byte[256];
        int size = 0;
        while (size < buffer.length) {
            int read = input.read(buffer, size, buffer.length - size);
            if (read < 0) break;
            if (read == 0) throw new IOException();
            size += read;
        }
        if (size == buffer.length) throw new IOException();
        Matcher m = FILE.matcher(new String(buffer, 0, size, StandardCharsets.US_ASCII));
        if (!m.matches()) throw new IOException();
        try {
            return new VentryStudioData(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)),
                    Integer.parseInt(m.group(3)), Integer.parseInt(m.group(4)),
                    Integer.parseInt(m.group(5)), Integer.parseInt(m.group(6)));
        } catch (IllegalArgumentException invalid) {
            throw new IOException(invalid);
        }
    }
}
