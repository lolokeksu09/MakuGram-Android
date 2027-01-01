# SPDX-License-Identifier: GPL-3.0-only
"""Exercise the Java inserted around delayed activity and live map callbacks on the JVM."""
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
import signals098


FIXTURE = '''
package org.telegram.ventrygram;
import java.util.*;
class UserConfig {
    static int selectedAccount;
    static UserConfig[] users = {new UserConfig(101), new UserConfig(202)};
    long clientUserId;
    UserConfig(long id) { clientUserId = id; }
    static UserConfig getInstance(int slot) { return users[slot]; }
    long getClientUserId() { return clientUserId; }
}
class Port120 {
    static boolean[] activity = new boolean[2], read = new boolean[2];
    static int[] taps = new int[2], reads = new int[2];
    static int activityGeneration(int slot) { return taps[slot]; }
    static int readGeneration(int slot) { return reads[slot]; }
    static boolean ghost(int slot, String key) {
        switch (key) {
            case "ghostMarkRead": return read[slot];
            case "hideActivity": return activity[slot];
            default: throw new AssertionError(key);
        }
    }
}
class AndroidUtilities {
    static Set<Runnable> jobs = new HashSet<>();
    static void runOnUIThread(Runnable job, int delay) { jobs.add(job); }
    static void cancelRunOnUIThread(Runnable job) { jobs.remove(job); }
    static void tick() {
        var due = new ArrayList<>(jobs);
        jobs.clear();
        due.forEach(Runnable::run);
    }
}
'''

EMOJI = '''
class Emoji {
    int currentAccount, lastTappedMsgId = -1, localAnimations;
    long dialogId = 303;
    ArrayList<Integer> batch = new ArrayList<>(), sent = new ArrayList<>();
    Runnable sentInteractionsRunnable;
    boolean attached = true;
    public void onDetachedFromWindow() {
        attached = false;
    }
    public void setAccount(int currentAccount) {
        this.currentAccount = currentAccount;
    }
    void tap(int viewId) {
        boolean sendTap = true, isPremiumSticker = false;
        localAnimations++;
                if (sendTap && !isPremiumSticker && UserConfig.getInstance(currentAccount).clientUserId != dialogId) {
                    if (lastTappedMsgId != 0 && lastTappedMsgId != viewId) {
                        if (sentInteractionsRunnable != null) {
                            AndroidUtilities.cancelRunOnUIThread(sentInteractionsRunnable);
                            sentInteractionsRunnable.run();
                        }
                    }
                    lastTappedMsgId = viewId;
                    batch.add(viewId);
                    if (sentInteractionsRunnable != null) {
                        AndroidUtilities.cancelRunOnUIThread(sentInteractionsRunnable);
                        sentInteractionsRunnable = null;
                    }
                    AndroidUtilities.runOnUIThread(sentInteractionsRunnable = () -> {
                        sendCurrentTaps();
                        sentInteractionsRunnable = null;
                    }, 500);
                }
    }
    private void sendCurrentTaps() {
        if (lastTappedMsgId == 0) {
            return;
        }
        sent.addAll(batch);
        clearSendingInfo();
    }
    private void clearSendingInfo() {
        lastTappedMsgId = 0;
        batch.clear();
    }
    public static void main(String[] args) {
        Emoji e = new Emoji();
        Port120.activity[0] = true;
        e.tap(1);
        assert e.localAnimations == 1 && e.batch.isEmpty() && AndroidUtilities.jobs.isEmpty();
        Port120.activity[0] = false;
        Port120.read[0] = true;
        e.tap(2);
        e.tap(2);
        e.tap(3);
        assert e.sent.equals(List.of(2, 2));
        AndroidUtilities.tick();
        assert e.sent.equals(List.of(2, 2, 3));
        e.sent.clear();
        e.tap(4);
        Port120.activity[0] = true;
        AndroidUtilities.tick();
        assert e.sent.isEmpty() && e.batch.isEmpty();
        Port120.activity[0] = false;
        e.tap(5);
        Port120.taps[0] += 2;  // A full hidden/unhidden cycle during the delay.
        AndroidUtilities.tick();
        assert e.sent.isEmpty() && e.batch.isEmpty();
        e.tap(6);
        Port120.activity[0] = true;
        e.tap(7);  // A different message normally flushes the previous batch immediately.
        Port120.activity[0] = false;
        AndroidUtilities.tick();
        assert e.sent.isEmpty() && e.localAnimations == 8;
        e.tap(8);
        UserConfig.getInstance(0).clientUserId = 404;
        e.tap(9);
        AndroidUtilities.tick();
        assert e.sent.equals(List.of(9));
        e.sent.clear();
        e.tap(10);
        Runnable stale = e.sentInteractionsRunnable;
        e.setAccount(1);
        UserConfig.selectedAccount = 1;
        e.tap(11);
        stale.run();
        assert e.sent.isEmpty() && e.batch.equals(List.of(11));
        AndroidUtilities.tick();
        assert e.sent.equals(List.of(11));
        e.tap(12);
        UserConfig.selectedAccount = 0;
        AndroidUtilities.tick();
        assert e.sent.equals(List.of(11)) && e.batch.isEmpty();
        UserConfig.selectedAccount = 1;
        e.tap(13);
        e.onDetachedFromWindow();
        assert AndroidUtilities.jobs.isEmpty() && e.batch.isEmpty();
    }
}
'''

LOCATION = '''
class DialogObject { static boolean isEncryptedDialog(long did) { return did == 9; } }
class Location {
    int currentAccount, now, renders;
    boolean isPaused, isFinished;
    long dialogId = 33;
    Runnable markAsReadRunnable;
    Map<Long,Integer> cooldown = new HashMap<>();
    List<Long> sent = new ArrayList<>();
    UserConfig getUserConfig() { return UserConfig.getInstance(currentAccount); }
    Location getLocationController() { return this; }
    public void markLiveLoactionsAsRead(long dialogId) {
        if (DialogObject.isEncryptedDialog(dialogId)) {
            return;
        }
        if (now < cooldown.getOrDefault(dialogId, -60) + 60) return;
        cooldown.put(dialogId, now);
        sent.add(dialogId);
    }
    Location messageObject = this;
    long getDialogId() { return dialogId; }
    Runnable load() {
        final long dialog_id = messageObject.getDialogId();
        return () -> {
                    renders++;
                    getLocationController().markLiveLoactionsAsRead(dialogId);
                    if (markAsReadRunnable == null) {
                        markAsReadRunnable = () -> {
                            getLocationController().markLiveLoactionsAsRead(dialogId);
                            if (isPaused || markAsReadRunnable == null) {
                                return;
                            }
                            AndroidUtilities.runOnUIThread(markAsReadRunnable, 5000);
                        };
                        AndroidUtilities.runOnUIThread(markAsReadRunnable, 5000);
                    }
        };
    }
    public static void main(String[] args) {
        Location m = new Location();
        Port120.read[0] = true;
        for (long did : new long[]{33L, -22L, 9L}) m.markLiveLoactionsAsRead(did);
        assert m.sent.isEmpty() && m.cooldown.isEmpty();
        Runnable pending = m.load();
        Port120.read[0] = false;
        pending.run();
        assert m.renders == 1 && m.sent.isEmpty() && AndroidUtilities.jobs.isEmpty();
        Port120.activity[0] = true;
        for (long did : new long[]{-22L, -22L, 9L}) m.markLiveLoactionsAsRead(did);
        assert m.sent.equals(List.of(-22L));
        pending = m.load();
        Port120.reads[0] += 2;
        pending.run();
        assert m.sent.size() == 1 && AndroidUtilities.jobs.isEmpty();
        m.load().run();
        assert m.sent.equals(List.of(-22L, 33L));
        m.now = 60;
        m.isPaused = true;
        AndroidUtilities.tick();
        assert m.sent.size() == 2 && AndroidUtilities.jobs.isEmpty();
        m.isPaused = false;
        m.markAsReadRunnable.run();  // Simulate the native resume schedule.
        assert m.sent.size() == 3;
        m.now = 120;
        Port120.reads[0] += 2;
        AndroidUtilities.tick();
        assert m.sent.size() == 3 && AndroidUtilities.jobs.isEmpty();
        pending = m.load();
        UserConfig.getInstance(0).clientUserId = 404;
        pending.run();
        assert m.sent.size() == 3 && AndroidUtilities.jobs.isEmpty();
        m.load().run();
        assert m.sent.size() == 4;
        m.now = 180;
        UserConfig.selectedAccount = 1;
        AndroidUtilities.tick();
        assert m.sent.size() == 4 && AndroidUtilities.jobs.isEmpty();
        UserConfig.selectedAccount = 0;
        m.load().run();
        assert m.sent.size() == 5;
        m.now = 240;
        m.isFinished = true;
        AndroidUtilities.tick();
        assert m.sent.size() == 5 && AndroidUtilities.jobs.isEmpty();
    }
}
'''


class SignalTests(unittest.TestCase):
    def test_native_callbacks(self):
        source = FIXTURE + signals098.emoji(EMOJI) + signals098.map_screen(signals098.location(LOCATION))
        with tempfile.TemporaryDirectory() as work:
            path = Path(work) / 'Signals.java'
            path.write_text(source.replace('org.telegram.messenger.UserConfig', 'UserConfig'))
            subprocess.run(['javac', '--release', '17', '-d', work, str(path)], check=True)
            for name in ('Emoji', 'Location'):
                with self.subTest(name=name):
                    subprocess.run(['java', '-ea', '-cp', work, 'org.telegram.ventrygram.' + name], check=True)

    def test_missing_or_ambiguous_upstream(self):
        for edit, source, needle in (
            (signals098.location, LOCATION, 'markLiveLoactionsAsRead(long'),
            (signals098.map_screen, LOCATION, 'final long dialog_id ='),
            (signals098.map_screen, LOCATION, 'markAsReadRunnable = () ->'),
            (signals098.emoji, EMOJI, 'if (sendTap &&'),
            (signals098.emoji, EMOJI, 'private void sendCurrentTaps'),
            (signals098.emoji, EMOJI, 'void setAccount('),
        ):
            for bad in (source + source, source.replace(needle, 'changed')):
                with self.subTest(needle=needle), self.assertRaises(ValueError):
                    edit(bad)


if __name__ == '__main__':
    unittest.main()
