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
            }
            Log.i("MakuUpgrade", "PASS " + stage + " version=" + code);
        } catch (Throwable failure) {
            Log.e("MakuUpgrade", "FAIL " + stage, failure);
        } finally {
            finish();
        }
    }
}
