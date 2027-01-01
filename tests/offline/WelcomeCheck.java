// SPDX-License-Identifier: GPL-3.0-only
package dev.ventry.gram.welcomecheck;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.net.ConnectivityManager;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Base64;
import android.view.MotionEvent;
import android.view.InputDevice;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/** CI only. A real foreground Activity and compositor frames, before any login or fixtures. */
public final class WelcomeCheck extends Instrumentation {
    private static final String[] TITLES = {"VentryGram","Лента каналов","Перевод в чате"};
    private Activity activity;
    private static final String TARGET = "dev.ventry.gram.web";

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        start();
    }

    private static View find(View view, String title) {
        if (title == null && view.getClass().getName().equals("androidx.viewpager.widget.ViewPager")) return view;
        if (title != null && view instanceof TextView text && title.contentEquals(text.getText())) {
            Rect r = new Rect();
            if (view.isShown() && view.getGlobalVisibleRect(r) && r.width() > view.getWidth() * .94f) return view;
        }
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                View result = find(group.getChildAt(i), title);
                if (result != null) return result;
            }
        }
        return null;
    }

    private void page(int index) throws Exception {
        long until = SystemClock.elapsedRealtime() + 18000;
        while (SystemClock.elapsedRealtime() < until) {
            FutureTask<Boolean> ready = new FutureTask<>(() -> {
                View root = activity.getWindow().getDecorView();
                if (!root.hasWindowFocus() || find(root, "Начать общение") == null) return false;
                View pager = find(root, null);
                if (pager == null) return false;
                var adapter = pager.getClass().getMethod("getAdapter");
                int count = (int) adapter.getReturnType().getMethod("getCount").invoke(adapter.invoke(pager));
                if (count != TITLES.length) throw new AssertionError("Page count " + count);
                int selected = (int) pager.getClass().getMethod("getCurrentItem").invoke(pager);
                return selected == index && find(pager, TITLES[index]) != null;
            });
            runOnMainSync(ready);
            if (ready.get(3, TimeUnit.SECONDS)) return;
            SystemClock.sleep(350);
        }
        throw new IllegalStateException("Missing visible welcome page " + (index + 1));
    }

    // Route a complete gesture through the foreground window, without forcing a pager index.
    private void swipe(boolean forward) throws Exception {
        offline();
        FutureTask<Rect> bounds = new FutureTask<>(() -> {
            Rect visible = new Rect();
            View pager = find(activity.getWindow().getDecorView(), null);
            if (!activity.hasWindowFocus() || pager == null || !pager.getGlobalVisibleRect(visible)) {
                throw new AssertionError("Pager not visible");
            }
            return visible;
        });
        runOnMainSync(bounds);
        Rect r = bounds.get(3, TimeUnit.SECONDS);
        long down = SystemClock.uptimeMillis();
        for (int step = 0; step <= 16; step++) {
            float fraction = (forward ? step : 16 - step) / 16f;
            float x = r.left + r.width() * (.85f - .70f * fraction);
            int action = step == 0 ? MotionEvent.ACTION_DOWN :
                    step == 16 ? MotionEvent.ACTION_UP : MotionEvent.ACTION_MOVE;
            MotionEvent event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action,
                    x, r.top + .38f * r.height(), 0);
            event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            try {
                sendPointerSync(event);
            } finally {
                event.recycle();
            }
            SystemClock.sleep(20);
        }
        SystemClock.sleep(850);
    }

    private void offline() {
        if (!TARGET.equals(getTargetContext().getPackageName()) ||
                Settings.Global.getInt(getTargetContext().getContentResolver(), "airplane_mode_on", 0) != 1 ||
                getTargetContext().getSystemService(ConnectivityManager.class).getActiveNetwork() != null) {
            throw new IllegalStateException("Only a disconnected Preview is allowed");
        }
    }

    @Override public void onStart() {
        Bundle report = new Bundle();
        try {
            offline();
            Intent launch = getTargetContext().getPackageManager().getLaunchIntentForPackage(TARGET);
            if (launch == null) throw new IllegalStateException("Missing Preview launcher");
            activity = startActivitySync(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            for (int i = 0; i < TITLES.length; i++) {
                if (i > 0) swipe(true);
                page(i);
                SystemClock.sleep(i == 0 ? 2500 : 600);
                offline();
                page(i);
                Bitmap shot = getUiAutomation().takeScreenshot();
                if (shot == null) throw new IllegalStateException("Missing compositor frame");
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                if (!shot.compress(Bitmap.CompressFormat.PNG, 100, output)) throw new IllegalStateException("PNG");
                shot.recycle();
                page(i);
                String encoded = Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP);
                for (int offset = 0; offset < encoded.length(); offset += 16384) {
                    Bundle part = new Bundle();
                    part.putString("frame", (i + 1) + "/" + offset + "/" +
                            encoded.substring(offset, Math.min(encoded.length(), offset + 16384)));
                    sendStatus(1, part);
                }
            }
            for (int i = TITLES.length - 2; i >= 0; i--) {
                swipe(false);
                page(i);
            }
            offline();
            new FeedCheck(this).run();
            offline();
            report.putString("feedPicker", "PASS");
            report.putString("welcome", "PASS");
            finish(Activity.RESULT_OK, report);
        } catch (Throwable t) {
            report.putString("problem", android.util.Log.getStackTraceString(t));
            finish(Activity.RESULT_CANCELED, report);
        }
    }
}
