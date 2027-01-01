/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.ventrygram;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Page-scoped measurements. No data or file identifiers survive the page. */
final class VentryMetrics {
    private final Map<String, Long> previous = new HashMap<>();
    private long lastTime = -1;
    private static final int WINDOW = 120;
    private final long[] nanos = new long[WINDOW];
    private final boolean[] over = new boolean[WINDOW];
    private long total;
    private int count, slow, index;

    private long transferred;
    private boolean comparable;

    // File progress is cumulative and may begin at a resumed offset. Never count that
    // initial offset, or treat a file that has already left the queue as a zero sample.
    void progress(String key, long bytes, boolean finished) {
        if (bytes < 0) return;
        Long before = finished ? previous.remove(key) : previous.put(key, bytes);
        if (before != null && bytes >= before) {
            transferred += bytes - before;
            comparable = true;
        }
    }

    long bytesPerSecond(long nowMs, Map<String, Long> current) {
        long elapsed = nowMs - lastTime;
        for (Map.Entry<String, Long> entry : current.entrySet()) {
            progress(entry.getKey(), entry.getValue(), false);
        }
        boolean valid = lastTime >= 0 && elapsed > 0 && (comparable || current.isEmpty());
        long rate = valid ? Math.round(transferred * 1000d / elapsed) : -1;
        previous.keySet().retainAll(current.keySet());
        lastTime = nowMs;
        transferred = 0;
        comparable = false;
        return rate;
    }

    /** A manual, read-only scan of known downloaded files. No directory walks, no paths in the result. */
    static final class Storage {
        static final int FILE_LIMIT = 256;
        static final long BYTE_LIMIT = 512L * 1024 * 1024;
        int available, notCompared;
        long bytes, repeated;
        final List<ArrayList<Integer>> matches = new ArrayList<>();

        static Storage inspect(List<File> candidates, List<File> roots, long budget) throws InterruptedException {
            Storage result = new Storage();
            HashSet<File> folders = new HashSet<>(), known = new HashSet<>();
            for (File root : roots) {
                try { if (root != null) folders.add(root.getCanonicalFile()); }
                catch (SecurityException | IOException ignored) {}
            }
            LinkedHashMap<Long,ArrayList<Integer>> bySize = new LinkedHashMap<>();
            File[] files = new File[Math.min(candidates.size(), FILE_LIMIT)];
            for (int i = 0; i < files.length; i++) {
                if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
                File file = candidates.get(i);
                if (file == null) continue;
                try {
                    File exact = file.getCanonicalFile();
                    if (!folders.contains(exact.getParentFile()) || !exact.getName().equals(file.getName())
                            || !exact.isFile() || !exact.canRead() || !known.add(exact)) continue;
                    long size = exact.length();
                    if (size <= 0) continue;
                    files[i] = exact;
                    result.available++;
                    result.bytes += size;
                    ArrayList<Integer> indices = bySize.get(size);
                    if (indices == null) bySize.put(size, indices = new ArrayList<>());
                    indices.add(i);
                } catch (SecurityException | IOException ignored) {}
            }

            // Only collisions by size need reads. Never sample partial content as a match.
            byte[] buffer = new byte[64 * 1024];
            for (Map.Entry<Long,ArrayList<Integer>> group : bySize.entrySet()) {
                ArrayList<Integer> indices = group.getValue();
                if (indices.size() < 2) continue;
                long length = group.getKey();
                LinkedHashMap<String, ArrayList<Integer>> buckets = new LinkedHashMap<>();
                for (int index : indices) {
                    if (length > budget) { result.notCompared++; continue; }
                    budget -= length;
                    File file = files[index];
                    try {
                        if (!file.equals(file.getCanonicalFile()) || !file.isFile() || file.length() != length)
                            throw new IOException();
                        long modified = file.lastModified();
                        MessageDigest hash = MessageDigest.getInstance("SHA-256");
                        try (FileInputStream in = new FileInputStream(file)) {
                            long left = length;
                            while (left > 0) {
                                if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
                                int n = in.read(buffer, 0, (int) Math.min(left, buffer.length));
                                if (n <= 0) throw new IOException();
                                left -= n;
                                hash.update(buffer, 0, n);
                            }
                            if (in.read() != -1 || file.lastModified() != modified) throw new IOException();
                        }
                        String fingerprint = java.util.Arrays.toString(hash.digest());
                        ArrayList<Integer> exact = buckets.get(fingerprint);
                        if (exact == null) buckets.put(fingerprint, exact = new ArrayList<>());
                        exact.add(index);
                    } catch (SecurityException | IOException | NoSuchAlgorithmException ignored) {
                        result.notCompared++;
                    }
                }
                for (ArrayList<Integer> same : buckets.values()) {
                    if (same.size() < 2) continue;
                    result.matches.add(same);
                    result.repeated += length * (same.size() - 1);
                }
            }
            return result;
        }
    }

    static final class Capture {
        long count, highRate, max, late, dropped;
        void add(long duration, long deadline, int missed) {
            dropped += Math.max(0, missed);
            if (duration <= 0 || deadline <= 0) return;
            count++;
            if (duration > deadline) late++;
            if (deadline <= 8_400_000L) highRate++;
            max = Math.max(duration,max);
        }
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
    double p95Ms() {
        if (count == 0) return 0;
        long[] view = java.util.Arrays.copyOf(nanos, count);
        java.util.Arrays.sort(view);
        return view[(95 * count - 1) / 100] / 1e6;
    }
    int stalls() {
        int result = 0;
        for (int i = 0; i < count; i++) if (nanos[i] > 250_000_000L) result++;
        return result;
    }
    int count() { return count; }
    int slow() { return slow; }
    double meanMs() { return count == 0 ? 0 : total / 1e6 / count; }
    static boolean lite(boolean manual, boolean automatic, boolean saver, int thermal) {
        // Android THERMAL_STATUS_MODERATE is 2. A missing sensor is represented by -1.
        return manual || (automatic && (saver || thermal >= 2));
    }
}
