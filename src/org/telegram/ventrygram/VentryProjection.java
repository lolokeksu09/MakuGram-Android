// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.ventrygram;

/** Normalized Web Mercator for Telegram static maps. Wrap only the horizontal axis. */
final class VentryProjection {
    private VentryProjection() {}
    static double wrap(double x) { return x - Math.floor(x); }
    static double delta(double x) { return wrap(x + .5) - .5; }
    static double x(double lon) { return wrap((lon + 180) / 360); }
    static double lon(double x) { return wrap(x) * 360 - 180; }
    static double y(double lat) {
        double phi = Math.toRadians(Math.max(-85.05112878, Math.min(85.05112878, lat)));
        return .5 - Math.log(Math.tan(Math.PI / 4 + phi / 2)) / (2 * Math.PI);
    }
    static double lat(double y) {
        return Math.toDegrees(Math.atan(Math.sinh(Math.PI * (1 - 2 * Math.max(0, Math.min(1, y))))));
    }
    static int zoom(int zoom) { return Math.min(19, Math.max(2, zoom)); }
    static double world(int zoom) { return 256L << zoom(zoom); }
}
