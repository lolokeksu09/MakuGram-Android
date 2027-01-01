/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.ventrygram;

import android.app.Activity;
import android.os.Bundle;
import android.util.Log;
import java.util.List;
import static org.telegram.ventrygram.HiddenUsers.Mode.FULL;
import static org.telegram.ventrygram.HiddenUsers.Mode.MASK;

/** Isolated package with synthetic accounts. Never installed on a user's device. */
public final class UpgradeCheck extends Activity {
    private static final String MASK_DATA = "@example_a\t1700000000\n";
    private static final String FULL_DATA = "303\t1700000001\n";

    private void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }

    private void seed(long account, String mask, String full, boolean enabled) {
        check(getSharedPreferences("makugram_user_" + account, MODE_PRIVATE).edit()
                .putString("pinnedSettingsSections", enabled ? "STUDIO,DESIGN,APPEARANCE,CLEAN" : "FEEDS,FIND,TRANSLATE,MENU")
                .putString("v21Shortcuts", enabled ? "CONTROL,GHOST,STUDIO,ACTIONS" : "CONTROL,GHOST,STUDIO,FEED")
                .putInt("v30Work.color.74", enabled ? 2 : 5)
                .putString("hiddenUsersEntriesV1", mask).putString("fullHiddenUsersEntriesV1", full)
                .putBoolean("hiddenUsersEnabled", enabled).putBoolean("fullHiddenUsersEnabled", !enabled)
                .commit(), "write legacy preferences");
    }

    private void verify(boolean restart) throws Exception {
        for (long user : new long[]{101,202}) {
            android.content.SharedPreferences prefs = HiddenStore.prefs(this,user);
            java.util.Map<String,?> all = prefs.getAll();
            byte[] copy = VentryBackupData.encode(all);
            java.util.Map<String,Object> read = VentryBackupData.decode(new java.io.ByteArrayInputStream(copy));
            check((user==101 ? "STUDIO,DESIGN,APPEARANCE,CLEAN" : "FEEDS,FIND,TRANSLATE,MENU")
                    .equals(read.get("pinnedSettingsSections")), "pins after upgrade");
            check((user==101 ? "CONTROL,GHOST,STUDIO,ACTIONS" : "CONTROL,GHOST,STUDIO,FEED")
                    .equals(read.get("v21Shortcuts")), "quick buttons after upgrade");
            check(!read.containsKey("v30Work.color.74") && prefs.getInt("v30Work.color.74",0)==(user==101 ? 2:5), "local colors");
            VentryTuning.Recent journal = new VentryTuning.Recent();
            journal.open(user,all);
            java.util.Map<String,Object> proposed = new java.util.LinkedHashMap<>(read);
            proposed.putAll(VentryTuning.preset(1));
            journal.changed(user,proposed);
            check(journal.last(user).checkedDelta(user,proposed,true).size()==5
                    && journal.last(user+1)==null, "grouped profile undo");
        }
        Log.i("VentryUpgrade", "PASS legacy pins, feed, local styles, profile undo, restart=" + restart);
        String stored = getSharedPreferences("makugram_user_101", MODE_PRIVATE)
                .getString("hiddenUsersEntriesV1", "");
        String expected = MASK_DATA + (restart ? "404\t1700000002\n" : "");
        if (restart) {
            check(stored.equals(expected.substring(0, expected.length() - 1)), "canonical disk encoding");
        } else {
            check(stored.startsWith(expected) && stored.substring(expected.length()).matches(" *"),
                    "legacy data changed beyond trailing indentation");
            Log.i("VentryUpgrade", "legacy trailing spaces=" + (stored.length() - expected.length()));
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
        Log.i("VentryUpgrade", "Streamer phonebook OK");
        Log.i("VentryUpgrade", "Streamer preferences OK");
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
        Log.i("VentryUpgrade", "Streamer reaction row OK");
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
                        if (beforeStop == 1 && calls[0] == 1
                                && getSharedPreferences("fixture_progress",MODE_PRIVATE).edit()
                                    .putBoolean("restart_"+code,true).commit())
                            Log.i("VentryUpgrade", "PASS restart version=" + code);
                        else Log.e("VentryUpgrade", "FAIL restart watch delivery " + beforeStop + "/" + calls[0]);
                        finish();
                    });
                });
            } catch (Throwable failure) {
                watch.stop();
                Log.e("VentryUpgrade", "FAIL restart", failure);
                finish();
            }
        });
    }

    private void verifyEditor(){
        android.graphics.Bitmap avatar=android.graphics.Bitmap.createBitmap(10,10,android.graphics.Bitmap.Config.ARGB_8888);
        avatar.eraseColor(android.graphics.Color.MAGENTA);
        QuoteBoard.Layer layer = new QuoteBoard.Layer("Привет", "Я", "Alex", "12:04", true, null, avatar);
        QuoteBoard.Scene scene = new QuoteBoard.Scene(List.of(layer));
        scene.color = QuoteBoard.TRANSPARENT;
        android.graphics.Bitmap first = scene.png();
        check(first.getWidth()==1080 && first.getHeight()==1080 && first.getPixel(0,0)==0, "transparent export");
        scene.names=true;
        check(!scene.png().sameAs(first), "opt-in author details");
        scene.names=false;
        check(scene.select(840,540) && !scene.select(0,0), "select bubble");
        scene.move(-300,0);
        scene.rotate(10);
        android.graphics.Bitmap edited = scene.png();
        check(!edited.sameAs(first), "edited PNG");
        scene.reset();
        android.graphics.Bitmap reset = scene.png();
        check(reset.sameAs(first), "restore geometry");
        scene.photo = android.graphics.Bitmap.createBitmap(10,8,android.graphics.Bitmap.Config.ARGB_8888);
        scene.photo.eraseColor(android.graphics.Color.RED);
        scene.color = QuoteBoard.CUSTOM;
        check(scene.png().getPixel(0,0)==android.graphics.Color.RED, "custom background");
        Log.i("VentryUpgrade", "Verified quote drag, rotation, reset, photo and transparent PNG");
    }

    // Android may relaunch this activity for a configuration change while am start -W
    // is waiting. The completed step must now see the saved state, not the factory defaults.
    private void verifyReopen(String stage,long code) {
        android.content.SharedPreferences prefs=getSharedPreferences("desktopFixture", MODE_PRIVATE);
        DesktopOptions.initialize(prefs);
        check(prefs.getBoolean("quickBanInRequests",false), "default preserved after relaunch");
        check(prefs.getBoolean("massJoinRequests",false), "choice preserved after relaunch");
        check(DesktopOptions.mask(prefs)==(code==101?15:14), "visibility preserved after relaunch");
        check(HiddenStore.hiddenUsers(this,101,MASK).matches(101,555,List.of("Example_A")), "owner after relaunch");
        check(HiddenStore.hiddenUsers(this,202,MASK).encode().equals(FULL_DATA), "second owner after relaunch");
        Log.i("VentryUpgrade", "Verified reopened " + stage + " version=" + code);
    }

    private void verifyDesktop(String stage) throws Exception {
        android.content.SharedPreferences prefs = getSharedPreferences("desktopFixture", MODE_PRIVATE);
        DesktopOptions.initialize(prefs);
        check(prefs.getBoolean("quickBanInRequests", false), "desktop defaults");
        if ("seed".equals(stage)) {
            verifyEditor();
            check(!prefs.getBoolean("massJoinRequests",true), "batch defaults");
            for (int length : new int[]{0,3}) {
                try {
                    UpdatePackage.copy(new java.io.ByteArrayInputStream(new byte[length]), new java.io.ByteArrayOutputStream(),2);
                    throw new AssertionError("invalid length accepted");
                } catch (java.io.IOException expected) {}
            }
            DesktopOptions.setMask(prefs, DesktopOptions.ALL);
            check(prefs.edit().putBoolean("massJoinRequests",true).commit(), "persist selection");
            java.io.File apk = new java.io.File(getFilesDir(),"fixture.apk");
            try (java.io.InputStream in = getAssets().open("newer.apk");
                 java.io.FileOutputStream out = new java.io.FileOutputStream(apk)) {
                UpdatePackage.copy(in,out,UpdatePackage.LIMIT);
            }
            check(UpdatePackage.inspect(this,apk)==102,"new signed fixture");
            try (java.io.InputStream in = getAssets().open("untrusted.apk");
                 java.io.FileOutputStream out = new java.io.FileOutputStream(apk)) {
                UpdatePackage.copy(in,out,UpdatePackage.LIMIT);
            }
            android.content.pm.PackageInfo untrusted = getPackageManager().getPackageArchiveInfo(apk.getPath(),0);
            check(untrusted!=null && getPackageName().equals(untrusted.packageName)
                    && untrusted.getLongVersionCode()==102, "alternate fixture");
            try {
                UpdatePackage.inspect(this,apk);
                throw new AssertionError("different signer accepted");
            } catch (SecurityException expected) {
                Log.i("VentryUpgrade", "Verified rejection of a valid APK signed with a different key");
            }
            try (java.io.FileOutputStream out = new java.io.FileOutputStream(apk)) {
                out.write(42);
            }
            try {
                UpdatePackage.inspect(this,apk);
                throw new AssertionError("invalid archive accepted");
            } catch (SecurityException expected) {
                check(apk.delete(),"fixture cleanup");
            }
        } else {
            check(prefs.getBoolean("massJoinRequests", false), "user choice retained");
            check(DesktopOptions.mask(prefs)==("upgrade".equals(stage)?15:14),"reloaded ghost state");
            if ("upgrade".equals(stage)) {
                DesktopOptions.setMask(prefs,14);
                check(prefs.edit().putBoolean("flush",true).commit(),"flush ghost toggles");
            }
            check(!prefs.getBoolean("ghostMode",true) && !prefs.getBoolean("ghostHideOnline",true)
                    && prefs.getBoolean("hideTypingStatus",false), "separate toggles");
        }
        check(UpdatePackage.inspect(this,new java.io.File(getApplicationInfo().sourceDir))==0,"equal version");
        Log.i("VentryUpgrade", "Verified desktop settings and APK " + stage);
    }

    private void verifyLocalApi(String stage) throws Exception {
        String dummy="abababababababababababababababab";
        String[] bundled=TelegramAppConfig.bundled(this);
        check("seed".equals(stage) ? bundled==null : java.util.Arrays.equals(bundled,
                new String[]{"67890","cdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcd"}),"signed base configuration");
        check(!TelegramAppConfig.valid("4",dummy) && !TelegramAppConfig.valid("2147483648",dummy)
                && !TelegramAppConfig.valid("12345","12345"),"reject sample and malformed API pairs");
        if("seed".equals(stage)) {
            check(TelegramAppConfig.read(this)==null,"no automatic API override");
            TelegramAppConfig.save(this,"12345",dummy);
        }
        check(java.util.Arrays.equals(TelegramAppConfig.read(this),new String[]{"12345",dummy}),"local API pair");
        byte[] raw=TelegramAppConfig.file(this).readFully();
        check(!new String(raw,java.nio.charset.StandardCharsets.ISO_8859_1).contains(dummy),"no plaintext hash");
        Log.i("VentryUpgrade","Verified local developer settings "+stage);
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        String stage = getIntent().getStringExtra("stage");
        try {
            long code = getPackageManager().getPackageInfo(getPackageName(), 0).getLongVersionCode();
            android.content.SharedPreferences progress=getSharedPreferences("fixture_progress",MODE_PRIVATE);
            String key=stage+"_"+code;
            if (progress.getBoolean(key,false)) {
                verifyReopen(stage,code);
                finish();
                return;
            }
            verifyLocalApi(stage);
            verifyDesktop(stage);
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
            check(progress.edit().putBoolean(key,true).commit(), "stage marker");
            Log.i("VentryUpgrade", "PASS " + stage + " version=" + code);
        } catch (Throwable failure) {
            Log.e("VentryUpgrade", "FAIL " + stage, failure);
        }
        finish();
    }
}
