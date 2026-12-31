// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.makugram;

import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.os.SystemClock;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.UserConfig;

/** Opt-in, per-account, local aggregates. No chat identifiers, names, message data, or event log. */
public final class VentryInsights {
    private VentryInsights() {}
    private static final String ENABLED = "v20Insights";
    private static final String DATE = "v20Day", TIME = "v20Time", CHATS = "v20ChatViews";
    private static SharedPreferences active;
    private static long started;
    private static int opens;
    private static final Runnable CHECKPOINT = new Runnable() {
        @Override public void run() {
            if (active == null) return;
            if (active != VentryControl.prefs(UserConfig.selectedAccount) || !active.getBoolean(ENABLED, false)) {
                pause();
                return;
            }
            flush();
            AndroidUtilities.runOnUIThread(this, 60_000L);
        }
    };

    /** Main thread. Called after resume and on an account switch while resumed. */
    public static void resume(int account) {
        pause();
        SharedPreferences p = VentryControl.prefs(account);
        if (p == null || !p.getBoolean(ENABLED, false)) return;
        active = p;
        started = SystemClock.elapsedRealtime();
        AndroidUtilities.runOnUIThread(CHECKPOINT, 60_000L);
    }

    public static void pause() {
        if (active == null) return;
        AndroidUtilities.cancelRunOnUIThread(CHECKPOINT);
        flush();
        active = null;
        opens = 0;
    }

    public static void chatVisible(int account) {
        if (active == null || active != VentryControl.prefs(account)) return;
        // Reserve only daily totals. Split any elapsed time before a midnight crossing.
        flush();
        opens++;
    }

    private static boolean sameDay(SharedPreferences p, Calendar local) {
        return p.getInt(DATE + VentryControlPolicy.slot(local), 0) == VentryControlPolicy.dayKey(local);
    }

    private static void add(SharedPreferences p, SharedPreferences.Editor editor, Calendar local, long millis, int count) {
        int slot = VentryControlPolicy.slot(local);
        boolean same = sameDay(p, local);
        long total = (same ? p.getLong(TIME + slot, 0) : 0) + millis;
        int visits = (same ? p.getInt(CHATS + slot, 0) : 0) + count;
        editor.putInt(DATE + slot, VentryControlPolicy.dayKey(local))
                .putLong(TIME + slot, total).putInt(CHATS + slot, visits);
    }

    private static void flush() {
        SharedPreferences p = active;
        if (p == null || !p.getBoolean(ENABLED, false)) return;
        long now = SystemClock.elapsedRealtime();
        long spent = VentryControlPolicy.elapsed(started, now);
        Calendar today = Calendar.getInstance();
        Calendar midnight = (Calendar) today.clone();
        midnight.set(Calendar.HOUR_OF_DAY, 0);
        midnight.set(Calendar.MINUTE, 0);
        midnight.set(Calendar.SECOND, 0);
        midnight.set(Calendar.MILLISECOND, 0);
        long after = Math.min(spent, Math.max(0, today.getTimeInMillis() - midnight.getTimeInMillis()));
        SharedPreferences.Editor editor = p.edit();
        if (spent > after) {
            midnight.add(Calendar.DAY_OF_YEAR, -1);
            add(p, editor, midnight, spent - after, opens);
            opens = 0;
        }
        add(p, editor, today, after, opens);
        editor.apply();
        opens = 0;
        started = now;
    }

    private static String duration(MakuSettingsActivity page, long millis) {
        long minutes = millis / 60_000;
        if (minutes == 0) return millis / 1000 + page.tr(" с", " s");
        return (minutes >= 60 ? minutes / 60 + page.tr(" ч ", " h ") : "") + minutes % 60 + page.tr(" мин", " min");
    }

    private static void clear(MakuSettingsActivity page, SharedPreferences p) {
        if (!page.accountValid() || p != VentryControl.prefs(page.getCurrentAccount())) return;
        pause();
        SharedPreferences.Editor editor = p.edit();
        for (int i = 0; i < 7; i++) editor.remove(DATE + i).remove(TIME + i).remove(CHATS + i);
        editor.apply();
        resume(page.getCurrentAccount());
        page.refreshV3();
    }

    static void render(MakuSettingsActivity page) {
        int account = page.getCurrentAccount();
        SharedPreferences p = VentryControl.prefs(account);
        if (p == null || !page.accountValid()) return;
        if (active == p) flush();
        boolean enabled = p.getBoolean(ENABLED, false);
        page.toggle(page.tr("Считать активность", "Track activity"), enabled).setOnCheckedChangeListener((box, on) -> {
            if (!page.accountValid() || p != VentryControl.prefs(account)) return;
            pause();
            p.edit().putBoolean(ENABLED, on).apply();
            if (on) resume(account);
            page.refreshV3();
        });
        page.label(page.tr("Только на этом устройстве. Учитываются время на экране и показы чата, включая возвраты. Имена, номера чатов и сообщения не сохраняются.",
                "On this device only. Counts foreground time and chat views, including returns. No names, chat IDs or messages are stored."), false);

        Calendar local = Calendar.getInstance();
        String[] days = new String[7];
        long[] times = new long[7];
        int[] counts = new int[7];
        long total = 0, peak = 1;
        int visits = 0;
        boolean any = false;
        SimpleDateFormat day = new SimpleDateFormat("EEE d", Locale.forLanguageTag(page.tr("ru", "en")));
        for (int i = 0; i < days.length; i++) {
            days[i] = i == 0 ? page.tr("Сегодня", "Today") : day.format(local.getTime());
            int slot = VentryControlPolicy.slot(local);
            any |= p.contains(DATE + slot);
            if (sameDay(p, local)) {
                times[i] = p.getLong(TIME + slot, 0);
                counts[i] = p.getInt(CHATS + slot, 0);
                total += times[i];
                visits += counts[i];
                peak = Math.max(peak, times[i]);
            }
            local.add(Calendar.DAY_OF_YEAR, -1);
        }
        if (!enabled && !any) {
            page.label(page.tr("Обзор недели", "Weekly overview"), true);
            page.label(page.tr("Включите статистику, чтобы сравнить время в приложении по дням за последнюю неделю. Данные появятся с момента включения.",
                    "Enable tracking to compare time in the app across the last seven days. The chart starts when you turn this on."), false);
            page.label(page.tr("Управление данными", "Data controls"), true);
            page.label(page.tr("Сбор можно остановить в любой момент. После включения здесь появится кнопка очистки.",
                    "Stop tracking at any time. A button to clear your history appears here once tracking starts."), false);
            return;
        }
        page.label(page.tr("За 7 дней · ", "Last 7 days · ") + duration(page, total), true);
        page.label(page.tr("Показы чатов · ", "Chat views · ") + visits, false);
        for (int i = 0; i < days.length; i++) {
            page.label(days[i] + "   " + duration(page, times[i]) + page.tr("   Показов · ", "   Views · ") + counts[i], false);
            ProgressBar bar = new ProgressBar(page.content.getContext(), null, android.R.attr.progressBarStyleHorizontal);
            bar.setIndeterminate(false);
            bar.setProgressTintList(ColorStateList.valueOf(page.accent()));
            bar.setMax(1000);
            bar.setProgress((int) (times[i] * 1000L / peak));
            bar.setImportantForAccessibility(ProgressBar.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, AndroidUtilities.dp(8));
            params.setMargins(AndroidUtilities.dp(16), 0, AndroidUtilities.dp(16), AndroidUtilities.dp(6));
            page.content.addView(bar, params);
        }
        if (enabled) page.button(page.tr("Обновить", "Refresh"), page::refreshV3);
        page.button(page.tr("Очистить статистику", "Clear statistics"), () -> {
            if (page.getParentActivity() == null || !page.accountValid()) return;
            page.showDialog(new AlertDialog.Builder(page.getParentActivity())
                    .setMessage(page.tr("Удалить данные за все дни для этого аккаунта? Настройка сбора сохранится.",
                            "Delete all days for this account? The tracking setting stays unchanged."))
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(page.tr("Удалить", "Delete"), (dialog, which) -> clear(page, p)).create());
        });
    }
}
