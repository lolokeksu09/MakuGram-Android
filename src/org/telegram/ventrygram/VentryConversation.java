// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.ventrygram;

import java.util.Calendar;
import java.util.HashSet;
import org.telegram.messenger.MessageObject;

/** An on-demand snapshot. No text, names, account, chat or message IDs are retained here. */
final class VentryConversation {
    static final int LIMIT = 500;
    private final Calendar local = Calendar.getInstance();
    private final HashSet<Integer> activeDays = new HashSet<>();
    private final int[] hours = new int[24];
    long first, last;
    int sent, received, photos, video, round, voice, files;

    void add(long seconds, boolean outgoing, int type) {
        if (seconds <= 0) return;
        if (first == 0 || seconds < first) first = seconds;
        if (seconds > last) last = seconds;
        if (outgoing) sent++; else received++;
        local.setTimeInMillis(seconds * 1000L);
        activeDays.add(local.get(Calendar.YEAR) * 1000 + local.get(Calendar.DAY_OF_YEAR));
        hours[local.get(Calendar.HOUR_OF_DAY)]++;
        if (type == MessageObject.TYPE_PHOTO) photos++;
        else if (type == MessageObject.TYPE_VIDEO) video++;
        else if (type == MessageObject.TYPE_VOICE) voice++;
        else if (type == MessageObject.TYPE_ROUND_VIDEO) round++;
        else if (type == MessageObject.TYPE_FILE) files++;
    }

    int total() { return sent + received; }
    int days() { return activeDays.size(); }

    int peak() {
        int best = 0;
        for (int i = 1; i < hours.length; i++) if (hours[i] > hours[best]) best = i;
        return best;
    }

    int peakCount() { return hours[peak()]; }
}
