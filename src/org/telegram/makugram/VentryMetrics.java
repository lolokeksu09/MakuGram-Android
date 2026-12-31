/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

import java.util.HashMap;
import java.util.Map;

/** UI-thread measurements. No data or file identifiers survive the page. */
final class VentryMetrics {
    private Map<String, Long> previous = new HashMap<>();
    private long lastTime = -1;
    private static final int WINDOW = 120;
    private final long[] nanos = new long[WINDOW];
    private final boolean[] over = new boolean[WINDOW];
    private long total;
    private int count, slow, index;

    long bytesPerSecond(long nowMs, Map<String, Long> current) {
        long elapsed = nowMs - lastTime;
        long bytes = 0;
        for (Map.Entry<String, Long> entry : current.entrySet()) {
            Long before = previous.get(entry.getKey());
            long value = entry.getValue();
            if (before != null && before >= 0 && value > before) bytes += value - before;
        }
        boolean valid = lastTime >= 0 && elapsed > 0;
        previous = new HashMap<>(current);
        lastTime = nowMs;
        return valid ? Math.round(bytes * 1000d / elapsed) : -1;
    }

    void frame(long duration, long deadline) {
        if (duration <= 0 || deadline <= 0) return;
        total -= nanos[index];
        if (over[index]) slow--;
        nanos[index] = duration;
        over[index] = duration > deadline;
        if (over[index]) slow++;
        total += duration;
        index = (index + 1) % WINDOW;
        count = Math.min(count + 1, WINDOW);
    }
    int count() { return count; }
    int slow() { return slow; }
    double meanMs() { return count == 0 ? 0 : total / 1e6 / count; }
    static boolean lite(boolean manual, boolean automatic, boolean saver, int thermal) {
        // Android THERMAL_STATUS_MODERATE is 2. A missing sensor is represented by -1.
        return manual || (automatic && (saver || thermal >= 2));
    }
}
