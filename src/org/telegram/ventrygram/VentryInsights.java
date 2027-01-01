// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.ventrygram;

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
import android.widget.HorizontalScrollView;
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
    private static final String MONTH_DATE = "v30Date", MONTH_TIME = "v30Time", MONTH_VIEWS = "v30Views", HOURS = "v30Hours";
    private static final int DAYS = VentryControlPolicy.HISTORY;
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
        retainWeek(p);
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

    private static boolean monthDay(SharedPreferences p, Calendar local) {
        return p.getInt(MONTH_DATE + VentryControlPolicy.historySlot(local), 0) == VentryControlPolicy.dayKey(local);
    }

    /** Move old daily aggregates into the month before a new week reuses their weekday slots. */
    private static void retainWeek(SharedPreferences p) {
        Calendar local = Calendar.getInstance();
        if (monthDay(p, local)) return;
        SharedPreferences.Editor editor = null;
        for (int day = 0; day < 7; day++, local.add(Calendar.DAY_OF_YEAR, -1)) {
            if (!sameDay(p, local) || monthDay(p, local)) continue;
            if (editor == null) editor = p.edit();
            int week = VentryControlPolicy.slot(local), slot = VentryControlPolicy.historySlot(local);
            editor.putInt(MONTH_DATE + slot, VentryControlPolicy.dayKey(local))
                    .putLong(MONTH_TIME + slot, p.getLong(TIME + week, 0))
                    .putInt(MONTH_VIEWS + slot, p.getInt(CHATS + week, 0))
                    .putString(HOURS + slot, "");
        }
        if (editor != null) editor.apply();
    }

    private static void add(SharedPreferences p, SharedPreferences.Editor editor, Calendar local, long start, long millis, int count) {
        int slot = VentryControlPolicy.slot(local), monthSlot = VentryControlPolicy.historySlot(local);
        boolean recorded = monthDay(p, local), legacy = !recorded && sameDay(p, local);
        long total = (recorded ? p.getLong(MONTH_TIME + monthSlot, 0) : legacy ? p.getLong(TIME + slot, 0) : 0) + millis;
        int visits = (recorded ? p.getInt(MONTH_VIEWS + monthSlot, 0) : legacy ? p.getInt(CHATS + slot, 0) : 0) + count;
        VentryControlPolicy.Hours hours = VentryControlPolicy.Hours.read(recorded ? p.getString(HOURS + monthSlot, "") : "");
        hours.add(local, start, millis, count);
        int date = VentryControlPolicy.dayKey(local);
        editor.putInt(MONTH_DATE + monthSlot, date).putLong(MONTH_TIME + monthSlot, total)
                .putInt(MONTH_VIEWS + monthSlot, visits).putString(HOURS + monthSlot, hours.encode());
        // Retain the former weekly summary format for existing installs and rollback.
        editor.putInt(DATE + slot, date).putLong(TIME + slot, total).putInt(CHATS + slot, visits);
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
            add(p, editor, before, start, hi - start, 0);
            spent = end - hi;
        }
        if (spent > 0 || views > 0) add(p, editor, today, end - spent, spent, views);
        editor.apply();
        started = now;
    }

    private static String duration(VentrySettingsActivity page, long millis) {
        long minutes = millis / 60_000;
        if (millis > 0 && millis < 1000) return page.tr("< 1 с", "< 1 s");
        if (minutes == 0) return millis / 1000 + page.tr(" с", " s");
        return (minutes >= 60 ? minutes / 60 + page.tr(" ч ", " h ") : "") + minutes % 60 + page.tr(" мин", " min");
    }

    private static void clear(VentrySettingsActivity page, SharedPreferences p) {
        if (!page.accountValid() || p != VentryControl.prefs(page.getCurrentAccount())) return;
        boolean restart = active == p;
        if (restart) stopTracking();
        SharedPreferences.Editor editor = p.edit();
        for (int i = 0; i < 7; i++) editor.remove(DATE + i).remove(TIME + i).remove(CHATS + i);
        for (int i = 0; i < DAYS; i++) editor.remove(MONTH_DATE + i).remove(MONTH_TIME + i)
                .remove(MONTH_VIEWS + i).remove(HOURS + i);
        editor.apply();
        if (restart) resume(page.getCurrentAccount());
        page.refreshV3();
    }

    static void render(VentrySettingsActivity page) {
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

        History history = new History(page, p);
        if (history.total >= 1000 || history.views > 0) {
            history.show();
            if (!enabled) page.label(page.tr("Учёт приостановлен. Данные можно удалить ниже.",
                    "Tracking paused. You can clear the saved totals below."), false);
        } else {
            page.label(page.tr("Сравнение недель", "Weekly comparison"), true).setTag("insights-compare");
            page.label(enabled
                    ? page.tr("Пока нет данных. Вернитесь после первого открытия чата или обновите статистику.",
                            "No activity yet. Return after opening a chat or refresh the statistics.")
                    : page.tr("Включите учёт, чтобы сравнить время в приложении и число открытий чатов по дням.",
                            "Enable tracking to compare app time and chat views by day."), false);
            if (!enabled && !history.any) {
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

    /** A local snapshot. Switching periods, metrics and days never changes stored data. */
    private static final class History {
        final VentrySettingsActivity page;
        final long[] times = new long[DAYS], counts = new long[DAYS];
        final String[] dates = new String[DAYS], labels = new String[DAYS], numbers = new String[DAYS], hours = new String[DAYS];
        final LinearLayout body;
        final int hour;
        final TextView[] tabs = new TextView[3];
        int period, day;
        boolean any, byViews;
        long total, views;

        History(VentrySettingsActivity host, SharedPreferences p) {
            page = host;
            body = new LinearLayout(page.content.getContext());
            body.setOrientation(LinearLayout.VERTICAL);
            Calendar local = Calendar.getInstance();
            hour = local.get(Calendar.HOUR_OF_DAY);
            Locale locale = Locale.forLanguageTag(page.tr("ru", "en"));
            SimpleDateFormat shortDay = new SimpleDateFormat("EEE", locale);
            SimpleDateFormat fullDay = new SimpleDateFormat(page.tr("d MMMM", "MMM d"), locale);
            for (int i = 0; i < DAYS; i++) {
                dates[i] = i == 0 ? page.tr("Сегодня", "Today") : fullDay.format(local.getTime());
                labels[i] = shortDay.format(local.getTime()).replace(".", "");
                numbers[i] = String.valueOf(local.get(Calendar.DAY_OF_MONTH));
                int week = VentryControlPolicy.slot(local), slot = VentryControlPolicy.historySlot(local);
                any |= p.contains(DATE + week) || p.contains(MONTH_DATE + slot);
                if (monthDay(p, local)) {
                    times[i] = Math.max(0, p.getLong(MONTH_TIME + slot, 0));
                    counts[i] = Math.max(0, p.getInt(MONTH_VIEWS + slot, 0));
                    hours[i] = p.getString(HOURS + slot, "");
                } else if (sameDay(p, local)) {
                    // Older summary data is still useful. Never fabricate its hourly distribution.
                    times[i] = Math.max(0, p.getLong(TIME + week, 0));
                    counts[i] = Math.max(0, p.getInt(CHATS + week, 0));
                }
                total += times[i];
                views += counts[i];
                local.add(Calendar.DAY_OF_YEAR, -1);
            }
        }

        private long sum(long[] data, int first, int end) {
            long sum = 0;
            for (int i = first; i < end; i++) sum += data[i];
            return sum;
        }

        private String summary(int offset) {
            return duration(page, sum(times, offset, offset + 7)) + page.tr("  ·  Открытий ", "  ·  Views ")
                    + sum(counts, offset, offset + 7);
        }

        void show() {
            LinearLayout strip = new LinearLayout(body.getContext());
            strip.setBaselineAligned(false);
            String[] names = {page.tr("7 дней", "7 days"), page.tr("30 дней", "30 days"), page.tr("Часы", "Hours")};
            for (int i = 0; i < names.length; i++) {
                int index = i;
                TextView tab = tabs[i] = new TextView(body.getContext());
                tab.setGravity(Gravity.CENTER);
                tab.setText(names[i]);
                tab.setTextSize(15);
                tab.setTypeface(Typeface.create("sans-serif-medium", 0));
                tab.setMinHeight(AndroidUtilities.dp(48));
                tab.setTextColor(page.accent());
                tab.setFocusable(true);
                tab.setTag("insights-period-" + i);
                tab.setOnClickListener(v -> {
                    if (period == index) return;
                    period = index;
                    if (period == 0 && day >= 7) day = 0;
                    graph();
                });
                strip.addView(tab, new LinearLayout.LayoutParams(0, -2, 1));
            }
            page.content.addView(strip, -1, -2);
            page.content.addView(body, -1, -2);
            graph();
            page.label(page.tr("Сравнение недель", "Weekly comparison"), true).setTag("insights-compare");
            page.label(page.tr("Последние 7 дней", "Last 7 days") + "   " + summary(0), false);
            long priorTime = sum(times, 7, 14), priorViews = sum(counts, 7, 14);
            if (priorTime > 0 || priorViews > 0) {
                page.label(page.tr("Предыдущие 7 дней", "Previous 7 days") + "   " + summary(7), false);
                long deltaTime = sum(times, 0, 7) - priorTime, deltaViews = sum(counts, 0, 7) - priorViews;
                page.label(page.tr("Разница   ", "Change   ") + (deltaTime < 0 ? "−" : deltaTime > 0 ? "+" : "")
                        + duration(page, Math.abs(deltaTime)) + page.tr("  ·  Открытий ", "  ·  Views ")
                        + (deltaViews > 0 ? "+" : "") + deltaViews, false);
            } else {
                page.label(page.tr("За предыдущие семь дней пока нет данных.", "No data for the previous seven days yet."), false);
            }
            page.label(page.tr("Выберите день и нажмите «Часы». В итогах учитываются только периоды с включённым учётом.",
                    "Select a day and tap Hours. Totals cover only periods with tracking enabled."), false);
        }

        private void graph() {
            for (int i = 0; i < tabs.length; i++) {
                boolean chosen = i == period;
                tabs[i].setSelected(chosen);
                GradientDrawable shape = new GradientDrawable();
                shape.setCornerRadius(AndroidUtilities.dp(15));
                shape.setColor(chosen ? (page.accent() & 0x00ffffff) | 0x22000000 : Color.TRANSPARENT);
                tabs[i].setBackground(shape);
            }
            body.removeAllViews();
            if (period != 2) {
                new Chart(this, period == 0 ? labels : numbers, dates, times, counts, period == 0 ? 7 : DAYS, day);
                return;
            }
            VentryControlPolicy.Hours h = VentryControlPolicy.Hours.read(hours[day]);
            String[] axis = new String[24], full = new String[24];
            long[] clockTimes = new long[24], clockViews = new long[24];
            for (int i = 0; i < 24; i++) {
                int t = 23 - i;
                axis[i] = String.valueOf(t);
                full[i] = dates[day] + String.format(Locale.ROOT, "  %02d:00", t);
                clockTimes[i] = h.time[t];
                clockViews[i] = h.views[t];
            }
            new Chart(this, axis, full, clockTimes, clockViews, 24, 23 - (day == 0 ? hour : 12));
        }
    }

    private static final class Chart {
        final History history;
        final VentrySettingsActivity page;
        final Context context;
        final int accent, ink, surface;
        final String[] dates;
        final long[] times, counts;
        final TextView time, views, detail, note;
        final LinearLayout[] columns;
        final View[] bars;
        int selected;
        boolean byViews;

        Chart(History history, String[] weekdays, String[] dates, long[] times, long[] counts,
              int length, int initial) {
            this.history = history;
            columns = new LinearLayout[length];
            bars = new View[length];
            selected = initial;
            byViews = history.byViews;
            long total = history.sum(times, 0, length), visits = history.sum(counts, 0, length);
            page = history.page;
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
            boolean wide = length > 7 || context.getResources().getConfiguration().fontScale > 1.25f;
            for (int i = length - 1; i >= 0; i--) {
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
                column.setOnClickListener(v -> {
                    selected = index;
                    if (history.period != 2) history.day = index;
                    update();
                });
                chart.addView(column, wide ? new LinearLayout.LayoutParams(dp(54), -2)
                        : new LinearLayout.LayoutParams(0, -2, 1));
            }
            if (wide) {
                HorizontalScrollView scroll = new HorizontalScrollView(context);
                scroll.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
                scroll.addView(chart, -2, -2);
                panel.addView(scroll, -1, -2);
                scroll.post(() -> scroll.scrollTo(columns[initial].getLeft() - (scroll.getWidth() - dp(54)) / 2, 0));
            } else panel.addView(chart, -1, -2);
            detail = text("", 15);
            detail.setTag("insights-detail");
            detail.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            panel.addView(detail, -1, -2);
            note = text("", 13);
            note.setPadding(0, dp(5), 0, 0);
            panel.addView(note, -1, -2);
            history.body.addView(panel, -1, -2);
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
            tab.setOnClickListener(v -> { history.byViews = byViews = views; update(); });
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
            for (int i = 0; i < columns.length; i++) peak = Math.max(peak, series[i]);
            for (int i = 0; i < columns.length; i++) {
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
            if (history.period == 2 && (history.hours[history.day] == null || history.hours[history.day].isEmpty())) {
                note.setText(page.tr("Почасовых данных за этот день нет", "No hourly data for this day"));
            } else if (history.period == 2 && (history.sum(times, 0, 24) < history.times[history.day]
                    || history.sum(counts, 0, 24) < history.counts[history.day])) {
                note.setText(page.tr("Для части дня доступен только общий итог", "Part of this day has daily totals only"));
            } else if (peak == 0) {
                note.setText(byViews ? page.tr("За этот период открытий нет", "No chat views for this period")
                        : page.tr("Время пока не накопилось", "No time recorded yet"));
            } else {
                note.setText(history.period == 2 ? page.tr("Выберите час на графике", "Select an hour on the chart")
                        : page.tr("Нажмите на день, чтобы увидеть значения", "Select a day to see its totals"));
            }
        }
    }
}
