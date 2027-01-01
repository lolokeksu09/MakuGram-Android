/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.ventrygram;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Predicate;

/** Separate pagination input from rendered results. Mutated by the UI thread only. */
public final class SearchProjection<T> {
    private final ArrayList<T> raw = new ArrayList<>();
    private final ArrayList<T> visible = new ArrayList<>();
    private final List<T> rawView = Collections.unmodifiableList(raw);
    private final List<T> visibleView = Collections.unmodifiableList(visible);
    public List<T> raw() { return rawView; }
    public List<T> visible() { return visibleView; }
    public void clear() { raw.clear(); visible.clear(); }
    public void add(T item, Predicate<T> include) {
        boolean keep = include.test(item);
        raw.add(item);
        if (keep) visible.add(item);
    }
}
