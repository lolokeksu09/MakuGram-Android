// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.makugram;

import android.app.TimePickerDialog;
import android.content.SharedPreferences;
import android.widget.CheckBox;
import android.widget.Toast;
import org.telegram.messenger.AndroidUtilities;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** Local presentation overlay. Never changes the underlying UI or notification preferences. */
public final class VentryFocus {
    private VentryFocus() {}
    public static final int STORIES = VentryControlPolicy.STORIES;
    public static final int HINTS = VentryControlPolicy.HINTS;
    public static final int COMPOSE = VentryControlPolicy.COMPOSE;
    private static final String UNTIL = "v20FocusUntil";
    private static final String ENABLED = "v20FocusEnabled", START = "v20FocusStart", END = "v20FocusEnd";
    private static final int[] FROM = {540, 1080, 1320}, TO = {1080, 1320, 420};

    private static int active(SharedPreferences p, long now) {
        if (p == null) return -1;
        if (VentryControlPolicy.temporary(now, p.getLong(UNTIL, 0))) return 0;
        int minute = -1;
        for (int i = 0; i < FROM.length; i++) {
            if (!p.getBoolean(ENABLED + i, false)) continue;
            if (minute < 0) {
                Calendar local = Calendar.getInstance();
                local.setTimeInMillis(now);
                minute = local.get(Calendar.HOUR_OF_DAY) * 60 + local.get(Calendar.MINUTE);
            }
            if (VentryControlPolicy.inWindow(minute, p.getInt(START + i, FROM[i]), p.getInt(END + i, TO[i]))) return i;
        }
        return -1;
    }

    private static int current(int account) {
        try { return active(VentryControl.prefs(account), System.currentTimeMillis()); }
        catch (ClassCastException corrupted) { return -1; }
    }

    public static boolean hide(int account, int effect) {
        int mode = current(account);
        return mode >= 0 && (VentryControlPolicy.EFFECTS[mode] & effect) != 0;
    }

    /** One foreground callback for a visible chat list. Re-evaluate the wall clock on resume. */
    public static final class Watch {
        private Runnable tick;

        public void stop() {
            if (tick != null) AndroidUtilities.cancelRunOnUIThread(tick);
            tick = null;
        }

        public void start(int account, Runnable repaint) {
            stop();
            SharedPreferences p = VentryControl.prefs(account);
            if (p == null) return;
            tick = new Runnable() {
                int previous = current(account);
                @Override public void run() {
                    if (tick != this || p != VentryControl.prefs(account)) return;
                    int mode = current(account);
                    if (previous != mode) {
                        previous = mode;
                        repaint.run();
                    }
                    long now = System.currentTimeMillis();
                    long until = p.getLong(UNTIL, 0);
                    boolean scheduled = false;
                    for (int i = 0; i < FROM.length; i++) scheduled |= p.getBoolean(ENABLED + i, false);
                    long delay = scheduled ? 60_000L - now % 60_000L : Long.MAX_VALUE;
                    if (VentryControlPolicy.temporary(now, until)) delay = Math.min(delay, until - now);
                    if (tick == this && delay != Long.MAX_VALUE) AndroidUtilities.runOnUIThread(this, delay + 30);
                }
            };
            tick.run();
        }
    }

    private static String name(MakuSettingsActivity page, int mode) {
        switch (mode) {
            case 0: return page.tr("Работа", "Work");
            case 1: return page.tr("Отдых", "Relax");
            case 2: return page.tr("Сон", "Sleep");
            default: return page.tr("Выключен", "Off");
        }
    }

    static void quick(MakuSettingsActivity page, SharedPreferences p) {
        long until = p.getLong(UNTIL, 0);
        long now = System.currentTimeMillis();
        boolean manual = VentryControlPolicy.temporary(now, until);
        String status = name(page, active(p, now));
        if (manual) status += page.tr(" до ", " until ") +
                android.text.format.DateFormat.getTimeFormat(page.content.getContext()).format(new Date(until));
        page.label(page.tr("Фокус · ", "Focus · ") + status, true);
        page.button(manual ? page.tr("Вернуться к расписанию", "Resume schedule")
                : page.tr("Работа на 30 минут", "Work for 30 minutes"), () -> {
            if (!page.accountValid() || p != VentryControl.prefs(page.getCurrentAccount())) return;
            if (manual) p.edit().remove(UNTIL).apply();
            else p.edit().putLong(UNTIL, System.currentTimeMillis() + 30 * 60_000L).apply();
            page.refreshV3();
        });
    }

    private static String time(int minute) {
        return String.format(Locale.ROOT, "%02d:%02d", minute / 60, minute % 60);
    }

    private static boolean save(MakuSettingsActivity page, SharedPreferences p, int index, int start, int end, boolean enabled) {
        if (!page.accountValid() || p != VentryControl.prefs(page.getCurrentAccount())) return false;
        if (!VentryControlPolicy.valid(start, end)) {
            Toast.makeText(page.content.getContext(), page.tr("Выберите разное время начала и окончания",
                    "Choose different start and end times"), Toast.LENGTH_SHORT).show();
            return false;
        }
        if (enabled) for (int i = 0; i < FROM.length; i++) {
            if (i != index && p.getBoolean(ENABLED + i, false)
                    && VentryControlPolicy.overlap(start, end, p.getInt(START + i, FROM[i]), p.getInt(END + i, TO[i]))) {
                Toast.makeText(page.content.getContext(), page.tr("Уже включён режим «", "Already scheduled · ")
                        + name(page, i) + page.tr("» в это время", ""), Toast.LENGTH_LONG).show();
                return false;
            }
        }
        p.edit().putInt(START + index, start).putInt(END + index, end).putBoolean(ENABLED + index, enabled).apply();
        return true;
    }

    private static void edit(MakuSettingsActivity page, SharedPreferences p, int i, int start, int end) {
        if (!page.accountValid() || page.getParentActivity() == null) return;
        TimePickerDialog from = new TimePickerDialog(page.getParentActivity(), (picker, h, m) ->
                AndroidUtilities.runOnUIThread(() -> {
                    if (page.content == null || page.getParentActivity() == null || !page.accountValid() || page.isPaused()) return;
                    TimePickerDialog to = new TimePickerDialog(page.getParentActivity(), (view, hh, mm) -> {
                        if (save(page, p, i, 60 * h + m, 60 * hh + mm, p.getBoolean(ENABLED + i, false))) page.refreshV3();
                    }, end / 60, end % 60, true);
                    to.setTitle(name(page, i) + page.tr(" · окончание", " · end"));
                    page.showDialog(to);
                }), start / 60, start % 60, true);
        from.setTitle(name(page, i) + page.tr(" · начало", " · start"));
        page.showDialog(from);
    }

    static void render(MakuSettingsActivity page) {
        SharedPreferences p = VentryControl.prefs(page.getCurrentAccount());
        if (p == null || !page.accountValid()) return;
        quick(page, p);
        page.label(page.tr("Ежедневно по местному времени. Меняется только вид списка чатов. Уведомления и ваши настройки сохраняются.",
                "Daily in local time. Only the chat list changes. Notifications and your preferences stay as they are."), false);
        String[] detail = {
            page.tr("Скрывает истории и подсказки поиска.", "Hides stories and search suggestions."),
            page.tr("Скрывает подсказки поиска.", "Hides search suggestions."),
            page.tr("Скрывает истории, подсказки поиска и кнопку нового чата.", "Hides stories, search suggestions and the new chat button.")
        };
        for (int i = 0; i < FROM.length; i++) {
            final int mode = i, start = p.getInt(START + i, FROM[i]), end = p.getInt(END + i, TO[i]);
            CheckBox sw = page.toggle(name(page, i), p.getBoolean(ENABLED + i, false));
            sw.setOnCheckedChangeListener((box, on) -> {
                if (!save(page, p, mode, start, end, on)) box.setChecked(!on);
                else page.refreshV3();
            });
            page.button(time(start) + " – " + time(end) + (end < start ? page.tr(" · до завтра", " · next day") : ""),
                    () -> edit(page, p, mode, start, end));
            page.label(detail[i], false);
        }
    }
}
