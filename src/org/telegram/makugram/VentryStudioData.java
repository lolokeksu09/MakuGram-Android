// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.makugram;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Only bounded style settings cross the SAF boundary. No account data or arbitrary preferences. */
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
    private static final Pattern EXTRA = Pattern.compile("hex=(-|[0-9A-Fa-f]{6})\\r?\\nshape=([0-2])\\r?\\ntabs=([0-2])\\r?\\n"
            + "density=([0-2])\\r?\\nin=([0-9]|1[0-7])\\r?\\nout=([0-9]|1[0-7])\\r?\\n"
            + "spacing=([0-6])\\r?\\nmini=([01])\\r?\\nclock=([0-2])\\r?\\n?");
    private static final Pattern TINTS = Pattern.compile("inTint=(-|[0-9A-Fa-f]{6})\\r?\\noutTint=(-|[0-9A-Fa-f]{6})\\r?\\n"
            + "navTint=(-|[0-9A-Fa-f]{6})\\r?\\npreviewSize=([0-3])\\r?\\nrowGap=([0-4])\\r?\\n?");
    private static final Pattern TABS = Pattern.compile("order=([0-9]|1[0-9]|2[0-4])\\r?\\nicons=([01])\\r?\\n?");
    private static final Pattern GLASS = Pattern.compile("glass=([0-2])\\r?\\n?");
    final int preset, accent;
    int navOrder, navIcons, glassMode;
    int inTint = -1, outTint = -1, navTint = -1, previewSize, rowGap;
    int hex = -1, shape, navigation, density, inBubble = 12, outBubble = 12, spacing, clock;
    boolean mini;
    boolean legacy; // v1 documents never owned the global compact-list preference.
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
        return copyOptions(new VentryStudioData(preset, accent, values));
    }

    VentryStudioData copyOptions(VentryStudioData next) {
        next.hex = hex;
        next.shape = shape;
        next.navigation = navigation;
        next.density = density;
        next.inBubble = inBubble;
        next.outBubble = outBubble;
        next.spacing = spacing;
        next.mini = mini;
        next.clock = clock;
        next.inTint = inTint;
        next.outTint = outTint;
        next.navTint = navTint;
        next.previewSize = previewSize;
        next.rowGap = rowGap;
        next.navOrder = navOrder;
        next.navIcons = navIcons;
        next.glassMode = glassMode;
        return next;
    }

    int geometry(int axis) {
        switch (axis) {
            case 0: return inBubble;
            case 1: return outBubble;
            case 2: return spacing;
            default: throw new IllegalArgumentException();
        }
    }

    void geometry(int axis, int value) {
        if (value < 0 || value > (axis == 2 ? 6 : 17)) throw new IllegalArgumentException();
        switch (axis) {
            case 0: inBubble = value; break;
            case 1: outBubble = value; break;
            case 2: spacing = value; break;
            default: throw new IllegalArgumentException();
        }
    }

    static int parseHex(String text) {
        String code = text.trim();
        if (code.startsWith("#")) code = code.substring(1);
        return code.matches("[A-Fa-f0-9]{6}") ? Integer.parseInt(code, 16) : -1;
    }

    String hexLabel() {
        return hexLabel(hex);
    }

    static String hexLabel(int hex) {
        return hex < 0 ? "-" : String.format(java.util.Locale.ROOT, "%06X", hex);
    }

    boolean matches(VentryStudioData other) {
        return preset == other.preset && accent == other.accent && java.util.Arrays.equals(values, other.values)
                && hex == other.hex && shape == other.shape && navigation == other.navigation
                && density == other.density && inBubble == other.inBubble && outBubble == other.outBubble
                && spacing == other.spacing && mini == other.mini && clock == other.clock
                && inTint == other.inTint && outTint == other.outTint && navTint == other.navTint
                && previewSize == other.previewSize && rowGap == other.rowGap
                && navOrder == other.navOrder && navIcons == other.navIcons && glassMode == other.glassMode;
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
        // Original documents remain byte-for-byte compatible with Studio 1.
        boolean v5 = glassMode != 0;
        boolean v4 = v5 || navOrder != 0 || navIcons != 0;
        boolean v3 = v4 || inTint >= 0 || outTint >= 0 || navTint >= 0 || previewSize != 0 || rowGap != 0;
        boolean v2 = v3 || hex >= 0 || shape != 0 || navigation != 0 || density != 0
                || inBubble != 12 || outBubble != 12 || spacing != 0 || mini || clock != 0;
        String extra = v2 ? "hex=" + hexLabel() + "\nshape=" + shape + "\ntabs=" + navigation
                + "\ndensity=" + density + "\nin=" + inBubble + "\nout=" + outBubble
                + "\nspacing=" + spacing + "\nmini=" + (mini ? "1" : "0") + "\nclock=" + clock + "\n" : "";
        if (v3) extra += "inTint=" + hexLabel(inTint) + "\noutTint=" + hexLabel(outTint) + "\nnavTint=" + hexLabel(navTint)
                + "\npreviewSize=" + previewSize + "\nrowGap=" + rowGap + "\n";
        if (v4) extra += "order=" + navOrder + "\nicons=" + navIcons + "\n";
        if (v5) extra += "glass=" + glassMode + "\n";
        return ("VentryGram Theme " + (v5 ? "5" : v4 ? "4" : v3 ? "3" : v2 ? "2" : "1") + "\npreset=" + preset + "\naccent=" + accent
                + "\nradius=" + values[0] + "\nopacity=" + values[1] + "\navatar=" + values[2]
                + "\nmotion=" + values[3] + "\n" + extra).getBytes(StandardCharsets.US_ASCII);
    }

    static VentryStudioData decode(InputStream input) throws IOException {
        if (input == null) throw new IOException();
        byte[] buffer = new byte[384];
        int size = 0;
        while (size < buffer.length) {
            int read = input.read(buffer, size, buffer.length - size);
            if (read < 0) break;
            if (read == 0) throw new IOException();
            size += read;
        }
        if (size == buffer.length) throw new IOException();
        String source = new String(buffer, 0, size, StandardCharsets.US_ASCII);
        Matcher glass = null, tabs = null, tints = null, extra = null;
        if (source.startsWith("VentryGram Theme 5")) {
            int split = source.indexOf("\nglass=");
            if (split < 0) throw new IOException();
            glass = GLASS.matcher(source.substring(split + 1));
            if (!glass.matches()) throw new IOException();
            source = source.substring(0, split + 1).replace("Theme 5", "Theme 4");
        }
        if (source.startsWith("VentryGram Theme 4")) {
            int split = source.indexOf("\norder=");
            if (split < 0) throw new IOException();
            tabs = TABS.matcher(source.substring(split + 1));
            if (!tabs.matches()) throw new IOException();
            source = source.substring(0, split + 1).replace("Theme 4", "Theme 3");
        }
        if (source.startsWith("VentryGram Theme 3")) {
            int split = source.indexOf("\ninTint=");
            if (split < 0) throw new IOException();
            tints = TINTS.matcher(source.substring(split + 1));
            if (!tints.matches()) throw new IOException();
            source = source.substring(0, split + 1).replace("Theme 3", "Theme 2");
        }
        if (source.startsWith("VentryGram Theme 2")) {
            int split = source.indexOf("\nhex=");
            if (split < 0) throw new IOException();
            extra = EXTRA.matcher(source.substring(split + 1));
            if (!extra.matches()) throw new IOException();
            source = source.substring(0, split + 1).replace("Theme 2", "Theme 1");
        }
        Matcher m = FILE.matcher(source);
        if (!m.matches()) throw new IOException();
        try {
            VentryStudioData result = new VentryStudioData(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)),
                    Integer.parseInt(m.group(3)), Integer.parseInt(m.group(4)),
                    Integer.parseInt(m.group(5)), Integer.parseInt(m.group(6)));
            result.legacy = extra == null;
            if (extra != null) {
                result.hex = parseHex(extra.group(1));
                result.shape = Integer.parseInt(extra.group(2));
                result.navigation = Integer.parseInt(extra.group(3));
                result.density = Integer.parseInt(extra.group(4));
                result.inBubble = Integer.parseInt(extra.group(5));
                result.outBubble = Integer.parseInt(extra.group(6));
                result.spacing = Integer.parseInt(extra.group(7));
                result.mini = extra.group(8).equals("1");
                result.clock = Integer.parseInt(extra.group(9));
            }
            if (glass != null) result.glassMode = Integer.parseInt(glass.group(1));
            if (tabs != null) {
                result.navOrder = Integer.parseInt(tabs.group(1));
                result.navIcons = Integer.parseInt(tabs.group(2));
            }
            if (tints != null) {
                result.inTint = parseHex(tints.group(1));
                result.outTint = parseHex(tints.group(2));
                result.navTint = parseHex(tints.group(3));
                result.previewSize = Integer.parseInt(tints.group(4));
                result.rowGap = Integer.parseInt(tints.group(5));
            }
            return result;
        } catch (IllegalArgumentException invalid) {
            throw new IOException(invalid);
        }
    }
}
