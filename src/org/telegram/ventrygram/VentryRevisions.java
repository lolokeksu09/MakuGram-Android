// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.ventrygram;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

/** Only superseded text, never an archive of live messages. One instance per open chat. */
final class VentryRevisions {
    static final class Entry {
        final long owner, peer, sender;
        final int date, time;
        final String text;

        Entry(long owner, long peer, long sender, int date, int time, String text) {
            this.owner = owner;
            this.peer = peer;
            this.sender = sender;
            this.date = date;
            this.time = time;
            this.text = text;
        }

        boolean matches(long account, long dialog, long author, int sent) {
            return owner == account && peer == dialog && sender == author && date == sent;
        }
    }

    private final LinkedHashMap<Integer, List<Entry>> rows = new LinkedHashMap<>();

    void edit(long owner, long peer, int id, long sender, int date, int before, int after,
              String previous, String current) {
        if (owner <= 0 || peer == 0 || id <= 0 || date <= 0 || after < Math.max(date, before)
                || previous == null || current == null || previous.isEmpty() || current.isEmpty()
                || previous.length() > 4096 || current.length() > 4096 || previous.equals(current)) return;
        List<Entry> list = rows.remove(id);
        if (list == null || !list.get(0).matches(owner, peer, sender, date)) list = new ArrayList<>();
        if (list.isEmpty() || !list.get(0).text.equals(previous)) {
            list.add(0, new Entry(owner, peer, sender, date, Math.max(before, date), previous));
            if (list.size() > 5) list.remove(5);
        }
        rows.put(id, list);
        if (rows.size() > 40) rows.remove(rows.keySet().iterator().next());
    }

    List<Entry> get(long owner, long peer, int id, long sender, int date) {
        List<Entry> list = rows.get(id);
        return list != null && list.get(0).matches(owner, peer, sender, date)
                ? java.util.Collections.unmodifiableList(list) : java.util.Collections.emptyList();
    }

    void remove(int id) { rows.remove(id); }
    void clear() { rows.clear(); }
}
