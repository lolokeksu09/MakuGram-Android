// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.makugram;

import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.os.SystemClock;
import android.widget.LinearLayout;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;
import org.telegram.ui.ActionBar.Theme;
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
    private static boolean foreground;
    private static final Runnable CHECKPOINT = new Runnable() {
        @Override public void run() {
            if (active == null) return;
            if (active != VentryControl.prefs(UserConfig.selectedAccount) || !active.getBoolean(ENABLED, false)) {
                stopTracking();
                return;
            }
            flush();
            AndroidUtilities.runOnUIThread(this, 60_000L);
        }
    };

    /** Main thread. Called after resume and on an account switch while resumed. */
    public static void resume(int account) {
        stopTracking();
        foreground = true;
        SharedPreferences p = VentryControl.prefs(account);
        if (p == null || !p.getBoolean(ENABLED, false)) return;
        active = p;
        started = SystemClock.elapsedRealtime();
        AndroidUtilities.runOnUIThread(CHECKPOINT, 60_000L);
    }

    public static void pause() {
        foreground = false;
        stopTracking();
    }

    private static void stopTracking() {
        if (active == null) return;
        AndroidUtilities.cancelRunOnUIThread(CHECKPOINT);
        flush();
        active = null;
    }

    public static void chatVisible(int account) {
        if (active == null || active != VentryControl.prefs(account)) return;
        // Commit the count to its date now. A later pause may follow a clock or time-zone change.
        flush(1);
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

    private static void flush() { flush(0); }

    private static void flush(int views) {
        SharedPreferences p = active;
        if (p == null || !p.getBoolean(ENABLED, false)) return;
        long now = SystemClock.elapsedRealtime();
        long spent = VentryControlPolicy.elapsed(started, now);
        if (spent == 0 && views == 0) return;
        Calendar today = Calendar.getInstance();
        Calendar before = (Calendar) today.clone();
        long end = today.getTimeInMillis(), start = end - spent;
        before.setTimeInMillis(start);
        SharedPreferences.Editor editor = p.edit();
        if (VentryControlPolicy.dayKey(before) != VentryControlPolicy.dayKey(today)) {
            // Search only on a date change. Local 00:00 may be ambiguous or skipped by DST.
            long lo = start, hi = end;
            int key = VentryControlPolicy.dayKey(today);
            while (hi - lo > 1) {
                long mid = lo + (hi - lo) / 2;
                before.setTimeInMillis(mid);
                if (VentryControlPolicy.dayKey(before) == key) hi = mid;
                else lo = mid;
            }
            before.setTimeInMillis(lo);
            add(p, editor, before, hi - start, 0);
            spent = end - hi;
        }
        if (spent > 0 || views > 0) add(p, editor, today, spent, views);
        editor.apply();
        started = now;
    }

    private static String duration(MakuSettingsActivity page, long millis) {
        long minutes = millis / 60_000;
        if (millis > 0 && millis < 1000) return page.tr("< 1 с", "< 1 s");
        if (minutes == 0) return millis / 1000 + page.tr(" с", " s");
        return (minutes >= 60 ? minutes / 60 + page.tr(" ч ", " h ") : "") + minutes % 60 + page.tr(" мин", " min");
    }

    private static void clear(MakuSettingsActivity page, SharedPreferences p) {
        if (!page.accountValid() || p != VentryControl.prefs(page.getCurrentAccount())) return;
        boolean restart = active == p;
        if (restart) stopTracking();
        SharedPreferences.Editor editor = p.edit();
        for (int i = 0; i < 7; i++) editor.remove(DATE + i).remove(TIME + i).remove(CHATS + i);
        editor.apply();
        if (restart) resume(page.getCurrentAccount());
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
            if (active == p) stopTracking();
            p.edit().putBoolean(ENABLED, on).apply();
            if (on && foreground) resume(account);
            page.refreshV3();
        });
        page.label(page.tr("Только на этом устройстве. Учитываются время на экране и показы чата, включая возвраты. Имена, номера чатов и сообщения не сохраняются.",
                "On this device only. Counts foreground time and chat views, including returns. No names, chat IDs or messages are stored."), false);

        Calendar local = Calendar.getInstance();
        Locale locale = Locale.forLanguageTag(page.tr("ru", "en"));
        SimpleDateFormat shortDay = new SimpleDateFormat("EEE", locale);
        SimpleDateFormat day = new SimpleDateFormat(page.tr("d MMMM", "MMM d"), locale);
        long[] times = new long[7], counts = new long[7];
        String[] days = new String[7], dates = new String[7];
        boolean any = false;
        long total = 0, visits = 0;
        for (int i = 0; i < days.length; i++) {
            days[i] = shortDay.format(local.getTime()).replace(".", "");
            dates[i] = i == 0 ? page.tr("Сегодня", "Today") : day.format(local.getTime());
            int slot = VentryControlPolicy.slot(local);
            any |= p.contains(DATE + slot);
            if (sameDay(p, local)) {
                times[i] = Math.max(0, p.getLong(TIME + slot, 0));
                counts[i] = Math.max(0, p.getInt(CHATS + slot, 0));
                total += times[i];
                visits += counts[i];
            }
            local.add(Calendar.DAY_OF_YEAR, -1);
        }
        page.label(page.tr("Последние 7 дней", "Last 7 days"), true);
        if (total >= 1000 || visits > 0) {
            new Week(page, days, dates, times, counts, total, visits);
            if (!enabled) page.label(page.tr("Учёт приостановлен. Данные можно удалить ниже.",
                    "Tracking paused. You can clear the saved totals below."), false);
        } else {
            page.label(enabled
                    ? page.tr("Пока нет данных. Вернитесь после первого открытия чата или обновите статистику.",
                            "No activity yet. Return after opening a chat or refresh the statistics.")
                    : page.tr("Включите учёт, чтобы сравнить время в приложении и число открытий чатов по дням.",
                            "Enable tracking to compare app time and chat views by day."), false);
            if (!enabled && !any) {
                page.label(page.tr("Учёт можно остановить, а сохранённые данные удалить в любой момент.",
                        "You can stop tracking and clear your local data at any time."), false);
                return;
            }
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

    /** A local snapshot. Switching metrics and inspecting a day never changes stored data. */
    private static final class Week {
        final MakuSettingsActivity page;
        final Context context;
        final int accent, ink, surface;
        final String[] dates;
        final long[] times, counts;
        final TextView time, views, detail, note;
        final LinearLayout[] columns = new LinearLayout[7];
        final View[] bars = new View[7];
        int selected;
        boolean byViews;

        Week(MakuSettingsActivity host, String[] weekdays, String[] dates, long[] times, long[] counts,
             long total, long visits) {
            page = host;
            this.times = times;
            this.counts = counts;
            this.dates = dates;
            context = page.content.getContext();
            int account = page.getCurrentAccount();
            accent = page.accent();
            surface = VentryStyle.surface(account, page.getThemedColor(Theme.key_windowBackgroundWhite));
            ink = VentryStyle.text(account, page.getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
            LinearLayout panel = new LinearLayout(context);
            panel.setOrientation(LinearLayout.VERTICAL);
            panel.setBackground(shape(surface, VentryStyle.radius(account, 18)));
            panel.setPadding(dp(6), dp(6), dp(6), dp(12));
            LinearLayout metrics = new LinearLayout(context);
            if (context.getResources().getConfiguration().fontScale > 1.25f ||
                    context.getResources().getConfiguration().screenWidthDp < 335) {
                metrics.setOrientation(LinearLayout.VERTICAL);
            }
            time = metric(metrics, page.tr("Время", "Time"), duration(page, total), false);
            views = metric(metrics, page.tr("Открытия", "Views"), String.valueOf(visits), true);
            panel.addView(metrics, -1, -2);
            LinearLayout chart = new LinearLayout(context);
            chart.setPadding(0, dp(12), 0, dp(10));
            chart.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            for (int i = 6; i >= 0; i--) {
                int index = i;
                LinearLayout column = columns[i] = new LinearLayout(context);
                column.setOrientation(LinearLayout.VERTICAL);
                column.setGravity(Gravity.CENTER_HORIZONTAL);
                column.setTag("insights-day-" + i);
                column.setPadding(0, dp(8), 0, dp(6));
                FrameLayout track = new FrameLayout(context);
                track.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                View bar = bars[i] = new View(context);
                track.addView(bar, new FrameLayout.LayoutParams(-1, 0, Gravity.BOTTOM));
                column.addView(track, dp(18), dp(108));
                TextView label = text(weekdays[i], 12);
                label.setPadding(0, dp(8), 0, 0);
                label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                column.addView(label, -1, -2);
                column.setFocusable(true);
                column.setOnClickListener(v -> { selected = index; update(); });
                chart.addView(column, new LinearLayout.LayoutParams(0, -2, 1));
            }
            panel.addView(chart, -1, -2);
            detail = text("", 15);
            detail.setTag("insights-detail");
            detail.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            panel.addView(detail, -1, -2);
            note = text("", 13);
            note.setPadding(0, dp(5), 0, 0);
            panel.addView(note, -1, -2);
            page.content.addView(panel, -1, -2);
            update();
        }

        private int dp(int n) { return AndroidUtilities.dp(n); }

        private GradientDrawable shape(int color, int radius) {
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(radius));
            bg.setColor(color);
            return bg;
        }

        private void selectable(View v, boolean on) {
            v.setSelected(on);
            int tint = (accent & 0x00ffffff) | 0x21000000;
            v.setBackground(new RippleDrawable(ColorStateList.valueOf(tint),
                    shape(on ? tint : Color.TRANSPARENT, 12), shape(Color.WHITE, 12)));
        }

        private TextView text(String title, int size) {
            TextView t = new TextView(context);
            t.setText(title);
            t.setGravity(Gravity.CENTER);
            t.setTextColor(ink);
            t.setTextSize(size);
            t.setTypeface(Typeface.create("sans-serif-medium", 0));
            return t;
        }

        private TextView metric(LinearLayout row, String name, String value, boolean views) {
            TextView tab = text(name + "\n" + value, 15);
            tab.setTag(views ? "insights-views" : "insights-time");
            tab.setFocusable(true);
            tab.setMinHeight(dp(52));
            tab.setPadding(dp(4), dp(8), dp(4), dp(8));
            tab.setOnClickListener(v -> { byViews = views; update(); });
            row.addView(tab, row.getOrientation() == LinearLayout.VERTICAL
                    ? new LinearLayout.LayoutParams(-1, -2) : new LinearLayout.LayoutParams(0, -2, 1));
            return tab;
        }

        private void update() {
            selectable(time, !byViews);
            selectable(views, byViews);
            time.setTextColor(byViews ? ink : accent);
            views.setTextColor(byViews ? accent : ink);
            long[] series = byViews ? counts : times;
            long peak = 0;
            for (long value : series) peak = Math.max(peak, value);
            for (int i = 0; i < 7; i++) {
                selectable(columns[i], selected == i);
                int height = series[i] == 0 ? dp(2) : Math.max(dp(4), Math.round(dp(108) * ((float) series[i] / peak)));
                bars[i].setLayoutParams(new FrameLayout.LayoutParams(-1, height, Gravity.BOTTOM));
                bars[i].setBackground(shape(series[i] == 0 ? ink : accent, 8));
                bars[i].setAlpha(series[i] == 0 ? .25f : selected == i ? 1f : .76f);
                String summary = dates[i] + "  ·  " + duration(page, times[i])
                        + page.tr("  ·  Открытий ", "  ·  Views ") + counts[i];
                columns[i].setContentDescription(summary);
                if (selected == i) detail.setText(summary);
            }
            if (peak == 0) {
                note.setText(byViews ? page.tr("За эти дни открытий нет", "No chat views in the last seven days")
                        : page.tr("Время пока не накопилось", "No time recorded yet"));
            } else {
                note.setText(page.tr("Нажмите на день, чтобы увидеть значения", "Select a day to see its totals"));
            }
        }
    }
}
