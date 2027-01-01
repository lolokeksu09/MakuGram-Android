/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.ventrygram;

/** Normalized pan and zoom survive orientation changes without stretching the image. */
final class LiveCrop {
    private static final String SHARE = "/ventrygram_wallpaper ";
    private static final String LEGACY_SHARE = "/makugram_wallpaper ";
    int zoom, x, y, dim;
    LiveCrop(int zoom, int x, int y, int dim) {
        this.zoom = zoom; this.x = x; this.y = y; this.dim = dim;
    }

    String encode(String name) { return name + "|" + zoom + "|" + x + "|" + y + "|" + dim; }
    static String caption(String raw) {
        return SHARE + raw.substring(raw.indexOf('|') + 1);
    }

    static LiveCrop parseCaption(String name, String caption) {
        if (caption == null) return null;
        String prefix = caption.startsWith(SHARE) ? SHARE : LEGACY_SHARE;
        if (!caption.startsWith(prefix)) return null;
        return parse(name + "|" + caption.substring(prefix.length()).trim());
    }

    static LiveCrop parse(String raw) {
        if (raw == null || raw.length() > 60) return null;
        String[] parts = raw.split("\\|", -1);
        if (parts.length != 5 || !parts[0].matches("[a-f0-9-]{36}\\.(mp4|gif)")) return null;
        int[] values = new int[4];
        try {
            for (int i = 0; i < 4; i++) {
                values[i] = Integer.parseInt(parts[i+1]);
                if (values[i] < 0 || values[i] > (i == 3 ? 75 : 100)) return null;
            }
        } catch (NumberFormatException ignored) { return null; }
        return new LiveCrop(values[0], values[1], values[2], values[3]);
    }

    float[] fit(int width, int height, int mediaWidth, int mediaHeight) {
        float s = Math.max(width/(float)mediaWidth, height/(float)mediaHeight) * (1f + zoom / 50f);
        float w = mediaWidth*s, h = mediaHeight*s;
        return new float[]{w, h, (width-w)*x/100f, (height-h)*y/100f};
    }
}
