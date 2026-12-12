/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

import android.app.Activity;
import android.os.Bundle;
import android.util.Log;
import java.util.List;
import static org.telegram.makugram.HiddenUsers.Mode.FULL;
import static org.telegram.makugram.HiddenUsers.Mode.MASK;

/** Isolated package with synthetic accounts. Never installed on a user's device. */
public final class UpgradeCheck extends Activity {
    private static final String MASK_DATA = "@example_a\t1700000000\n";
    private static final String FULL_DATA = "303\t1700000001\n";

    private void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }

    private void seed(long account, String mask, String full, boolean enabled) {
        check(getSharedPreferences("makugram_user_" + account, MODE_PRIVATE).edit()
                .putString("hiddenUsersEntriesV1", mask).putString("fullHiddenUsersEntriesV1", full)
                .putBoolean("hiddenUsersEnabled", enabled).putBoolean("fullHiddenUsersEnabled", !enabled)
                .commit(), "write legacy preferences");
    }

    private void verify(boolean restart) {
        String stored = getSharedPreferences("makugram_user_101", MODE_PRIVATE)
                .getString("hiddenUsersEntriesV1", "");
        String expected = MASK_DATA + (restart ? "404\t1700000002\n" : "");
        if (restart) {
            check(stored.equals(expected.substring(0, expected.length() - 1)), "canonical disk encoding");
        } else {
            check(stored.startsWith(expected) && stored.substring(expected.length()).matches(" *"),
                    "legacy data changed beyond trailing indentation");
            Log.i("MakuUpgrade", "legacy trailing spaces=" + (stored.length() - expected.length()));
        }
        check(HiddenUsers.decode(stored).encode().equals(expected), "direct decode");
        HiddenUsers mask = HiddenStore.hiddenUsers(this, 101, MASK);
        check(mask.matches(101, 555, List.of("Example_A")), "username");
        check(mask.encode().equals(MASK_DATA + (restart ? "404\t1700000002\n" : "")), "mask dates");
        check(HiddenStore.hiddenUsers(this, 101, FULL).encode().equals(FULL_DATA), "full id/date");
        check(HiddenStore.hiddenUsers(this, 202, MASK).encode().equals(FULL_DATA), "second mask");
        check(HiddenStore.hiddenUsers(this, 202, FULL).encode().equals(MASK_DATA), "second full");
        check(HiddenStore.hiddenUsersEnabled(this, 101, MASK) != restart, "first toggle");
        check(!HiddenStore.hiddenUsersEnabled(this, 101, FULL), "first full toggle");
        check(!HiddenStore.hiddenUsersEnabled(this, 202, MASK), "second mask toggle");
        check(HiddenStore.hiddenUsersEnabled(this, 202, FULL), "second full toggle");
        check(HiddenStore.hiddenUsers(this, 505, FULL).entries().isEmpty(), "new owner");
        if (!restart) {
            HiddenStore.writeHiddenUsers(this, 101, MASK, mask.add("404", 1700000002L));
            HiddenStore.setHiddenUsersEnabled(this, 101, MASK, false);
            check(HiddenStore.hiddenUsers(this, 101, MASK).matches(101, 404, null), "cache refresh");
            check(HiddenStore.prefs(this, 101).edit().putBoolean("fixtureBarrier", true).commit(), "disk flush");
        }
    }

    private void verifyStreamer() {
        android.content.SharedPreferences a = HiddenStore.prefs(this, 707);
        android.content.SharedPreferences b = HiddenStore.prefs(this, 808);
        check(!StreamerPreferences.maskAccount(a, b), "default aliases");
        for (boolean configured : new boolean[]{false, true}) {
            a.edit().putBoolean("disableStories", configured).putBoolean("streamerMode", true).apply();
            check(StreamerPreferences.storiesHidden(a), "forced story cover");
            check(!StreamerPreferences.storiesHidden(b), "separate owner");
            check(StreamerPreferences.maskAccount(a, b) && StreamerPreferences.maskAccount(b, a), "both directions");
            a.edit().putBoolean("streamerMode", false).apply();
            check(StreamerPreferences.storiesHidden(a) == configured, "restore stories");
            check(!StreamerPreferences.maskAccount(a, b), "restore accounts");
        }
        a.edit().putString("streamerMode", "invalid").putBoolean("disableStories", false).apply();
        check(StreamerPreferences.maskAccount(b, a) && StreamerPreferences.storiesHidden(a), "invalid preference");
        check("invalid".equals(a.getString("streamerMode", "")), "read only");
        java.util.ArrayList<String> contacts = new java.util.ArrayList<>(List.of("Alice", "Bob"));
        check(StreamerPreferences.phonebook(StreamerPreferences.enabled(a), contacts).isEmpty(), "invalid mode hides phonebook");
        check(StreamerPreferences.phonebook(StreamerPreferences.enabled(b), contacts) == contacts, "separate contacts");
        a.edit().putBoolean("streamerMode", true).apply();
        check(StreamerPreferences.phonebook(StreamerPreferences.enabled(a), contacts).isEmpty(), "hidden phonebook");
        contacts.add("Charlie");
        check(StreamerPreferences.phonebook(StreamerPreferences.enabled(a), contacts).isEmpty(), "late result");
        a.edit().putBoolean("streamerMode", false).apply();
        check(StreamerPreferences.phonebook(StreamerPreferences.enabled(a), contacts).equals(List.of("Alice", "Bob", "Charlie")),
                "restore phonebook without data loss");
        for (int local : new int[]{0, 3}) {
            for (int global : new int[]{0, 1, 4}) {
                int first = local + 1;
                check(!StreamerPreferences.globalRow(local, local, global), "header");
                check(StreamerPreferences.globalRow(first, local, global) == (global > 0), "first");
                if (global > 0) check(StreamerPreferences.globalRow(local + global, local, global), "last");
                check(!StreamerPreferences.globalRow(first + global, local, global), "past end");
            }
        }
        Log.i("MakuUpgrade", "Streamer phonebook OK");
        Log.i("MakuUpgrade", "Streamer preferences OK");
        android.view.View row = new android.view.View(this);
        android.view.View avatar = new android.view.View(this);
        android.view.View preview = new android.view.View(this);
        row.setContentDescription("Alice");
        StreamerIdentity.bind(row, avatar, preview, true, true);
        check(row.getContentDescription() == null && row.getVisibility() == android.view.View.VISIBLE, "old description");
        check(avatar.getVisibility() == android.view.View.INVISIBLE && preview.getVisibility() == android.view.View.INVISIBLE, "images");
        check("Hidden".equals(StreamerIdentity.label(true, "Alice", "Hidden")), "private label");
        StreamerIdentity.bind(row, avatar, null, false, false);
        check(row.getVisibility() == android.view.View.INVISIBLE, "missing peer");
        StreamerIdentity.bind(row, avatar, preview, false, true);
        check(row.getVisibility() == android.view.View.VISIBLE && preview.getVisibility() == android.view.View.VISIBLE
                && avatar.getVisibility() == android.view.View.VISIBLE, "restore row");
        check("Bob".equals(StreamerIdentity.label(false, "Bob", "Hidden")), "normal label");
        Log.i("MakuUpgrade", "Streamer reaction row OK");
    }

    private void verifyWatch(long code) {
        HiddenStore.Watch watch = new HiddenStore.Watch();
        android.os.Handler handler = new android.os.Handler(getMainLooper());
        int[] calls = {0};
        watch.start(this, 101, () -> calls[0]++);
        HiddenStore.setHiddenUsersEnabled(this, 202, MASK, true);
        HiddenStore.prefs(this, 101).edit().putBoolean("unrelated", true).apply();
        handler.post(() -> {
            try {
                check(calls[0] == 0, "wrong account or key");
                HiddenStore.setHiddenUsersEnabled(this, 101, MASK, true);
                HiddenStore.setHiddenUsersEnabled(this, 101, FULL, true);
                handler.post(() -> {
                    int beforeStop = calls[0];
                    HiddenStore.setHiddenUsersEnabled(this, 101, MASK, false);
                    watch.stop();
                    HiddenStore.setHiddenUsersEnabled(this, 101, FULL, false);
                    handler.post(() -> {
                        if (beforeStop == 1 && calls[0] == 1)
                            Log.i("MakuUpgrade", "PASS restart version=" + code);
                        else Log.e("MakuUpgrade", "FAIL restart watch delivery " + beforeStop + "/" + calls[0]);
                        finish();
                    });
                });
            } catch (Throwable failure) {
                watch.stop();
                Log.e("MakuUpgrade", "FAIL restart", failure);
                finish();
            }
        });
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        String stage = getIntent().getStringExtra("stage");
        try {
            long code = getPackageManager().getPackageInfo(getPackageName(), 0).getLongVersionCode();
            if ("seed".equals(stage)) {
                check(code == 101, "first version");
                seed(101, MASK_DATA, FULL_DATA, true);
                seed(202, FULL_DATA, MASK_DATA, false);
            } else {
                check(code == 102 && ("upgrade".equals(stage) || "restart".equals(stage)), "updated version");
                verify("restart".equals(stage));
                if ("restart".equals(stage)) {
                    verifyStreamer();
                    verifyWatch(code);
                    return;
                }
            }
            Log.i("MakuUpgrade", "PASS " + stage + " version=" + code);
        } catch (Throwable failure) {
            Log.e("MakuUpgrade", "FAIL " + stage, failure);
        }
        finish();
    }
}
