// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.makugram;

import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.MessagesController;
import org.telegram.tlgen.TLGen_Dialog;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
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
    private static final String MODE = "v21FocusMode", MINUTES = "v21FocusMinutes", DAYS = "v21FocusDays";
    private static final int ALL_DAYS = VentryControlPolicy.EVERY_DAY;
    private static final int[] DURATIONS = {15, 30, 60, 120, 240};
    private static final String ENABLED = "v20FocusEnabled", START = "v20FocusStart", END = "v20FocusEnd";
    private static final int[] FROM = {540, 1080, 1320, 720}, TO = {1080, 1320, 420, 780};
    private static final String OPTIONS = "v30FocusOptions";
    private static final String EXCEPTIONS = "v30FocusExceptions";

    private static int options(SharedPreferences p, int mode) {
        if (p == null || mode < 0 || mode >= FROM.length) return 0;
        int original = VentryControlPolicy.EFFECTS[mode];
        int value = p.getInt(OPTIONS + mode, original);
        return value >= 0 && value <= VentryControlPolicy.ALL_EFFECTS ? value : original;
    }

    private static int manual(SharedPreferences p, long now) {
        int mode = p.getInt(MODE, 0);
        return mode >= 0 && mode < FROM.length
                && VentryControlPolicy.temporary(now, p.getLong(UNTIL, 0), p.getInt(MINUTES, 30)) ? mode : -1;
    }

    private static int active(SharedPreferences p, long now) {
        if (p == null) return -1;
        int session = manual(p, now);
        if (session >= 0) return session;
        int minute = -1, day = -1;
        for (int i = 0; i < FROM.length; i++) {
            if (!p.getBoolean(ENABLED + i, false)) continue;
            if (minute < 0) {
                Calendar local = Calendar.getInstance();
                local.setTimeInMillis(now);
                day = (local.get(Calendar.DAY_OF_WEEK) + 5) % 7;
                minute = local.get(Calendar.HOUR_OF_DAY) * 60 + local.get(Calendar.MINUTE);
            }
            if (VentryControlPolicy.scheduled(day, minute, p.getInt(DAYS + i, ALL_DAYS),
                    p.getInt(START + i, FROM[i]), p.getInt(END + i, TO[i]))) return i;
        }
        return -1;
    }

    private static int current(int account) {
        try { return active(VentryControl.prefs(account), System.currentTimeMillis()); }
        catch (ClassCastException corrupted) { return -1; }
    }

    public static boolean hide(int account, int effect) {
        try {
            SharedPreferences p = VentryControl.prefs(account);
            return (options(p, active(p, System.currentTimeMillis())) & effect) != 0;
        } catch (ClassCastException corrupted) {
            return false;
        }
    }

    /** One callback per visible chat list or settings panel. Re-evaluate the wall clock on resume. */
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
                boolean wasManual = manual(p, System.currentTimeMillis()) >= 0;
                @Override public void run() {
                    if (tick != this || p != VentryControl.prefs(account)) return;
                    long now = System.currentTimeMillis();
                    int mode = current(account);
                    boolean isManual = manual(p, now) >= 0;
                    if (previous != mode || wasManual != isManual) {
                        previous = mode;
                        wasManual = isManual;
                        repaint.run();
                    }
                    long until = p.getLong(UNTIL, 0);
                    boolean scheduled = false;
                    for (int i = 0; i < FROM.length; i++) scheduled |= p.getBoolean(ENABLED + i, false);
                    long delay = scheduled ? 60_000L - now % 60_000L : Long.MAX_VALUE;
                    if (isManual) delay = until - now;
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
            case 3: return page.tr("Мой режим", "Custom");
            default: return page.tr("Выключен", "Off");
        }
    }

    /** Notification workers can process messages for a different account than the foreground one. */
    public static boolean silence(int account, long dialog, boolean personal, boolean mention) {
        if (dialog == 0 || dialog == 777000L || dialog == 489000L || dialog == 489001L) return false;
        long user = Port120.owner(account);
        if (user <= 0 || ApplicationLoader.applicationContext == null) return false;
        try {
            SharedPreferences p = HiddenStore.prefs(ApplicationLoader.applicationContext, user);
            int mode = active(p, System.currentTimeMillis());
            return VentryControlPolicy.silence(options(p, mode), personal, mention)
                    && !exceptions(p).contains(Long.toString(dialog)) && Port120.owner(account) == user;
        } catch (ClassCastException invalid) {
            return false;
        }
    }

    private static Set<String> exceptions(SharedPreferences p) {
        return p.getStringSet(EXCEPTIONS, Collections.emptySet());
    }

    private static boolean eligible(int account, long owner, long did) {
        if (did == owner || did == 777000L || did == 489000L || did == 489001L
                || (!DialogObject.isUserDialog(did) && !DialogObject.isChatDialog(did))
                || MakuDialogs.isSecret(account, did)) return false;
        if (did > 0) for (HiddenUsers.Mode mode : HiddenUsers.Mode.values()) {
            HiddenUsers hidden = MakuSettings.activeHiddenUsers(ApplicationLoader.applicationContext, owner, mode);
            if (MakuSettings.matchesHiddenPeer(hidden, account, owner, did)) return false;
        }
        return true;
    }

    private static void chooseExceptions(MakuSettingsActivity page, SharedPreferences p) {
        int account = page.getCurrentAccount();
        if (!live(page, p) || MakuSettings.streamerForAccount(page.content.getContext(), account)) return;
        Set<String> before = new HashSet<>(exceptions(p)), updated = new HashSet<>(before);
        Set<Long> known = new HashSet<>();
        ArrayList<String> names = new ArrayList<>();
        ArrayList<Long> peers = new ArrayList<>();
        MessagesController controller = MessagesController.getInstance(account);
        for (int folder = 0; folder <= 1; folder++) {
            for (TLGen_Dialog row : controller.getDialogs(folder)) {
                if (row == null || !known.add(row.id) || !eligible(account, page.userId, row.id)) continue;
                String name = DialogObject.getName(account, row.id);
                if (name == null || name.isEmpty()) continue;
                names.add(name);
                peers.add(row.id);
            }
        }
        AlertDialog.Builder chooser = new AlertDialog.Builder(page.getParentActivity())
                .setTitle(page.tr("Исключения для всех режимов", "Exceptions for all modes"))
                .setNegativeButton(android.R.string.cancel, null);
        if (!before.isEmpty()) {
            chooser.setNeutralButton(page.tr("Убрать все", "Clear all"), (d, index) -> {
                if (!live(page, p) || !before.equals(exceptions(p))) return;
                p.edit().remove(EXCEPTIONS).apply();
                page.refreshV3();
            });
        }
        if (names.isEmpty()) {
            chooser.setMessage(page.tr("Нет доступных чатов", "No chats available"));
        } else {
            boolean[] checked = new boolean[peers.size()];
            for (int i = 0; i < checked.length; i++) checked[i] = before.contains(peers.get(i).toString());
            chooser.setMultiChoiceItems(names.toArray(new String[0]), checked, (d, i, enabled) -> {
                String key = peers.get(i).toString();
                if (enabled) updated.add(key);
                else updated.remove(key);
            }).setPositiveButton(page.tr("Сохранить", "Save"), (d, index) -> {
                if (!live(page, p) || MakuSettings.streamerForAccount(page.content.getContext(), account)
                        || !before.equals(exceptions(p)) || updated.equals(before)) return;
                for (String id : updated) {
                    if (!before.contains(id) && !eligible(account, page.userId, Long.parseLong(id))) return;
                }
                if (updated.isEmpty()) p.edit().remove(EXCEPTIONS).apply();
                else p.edit().putStringSet(EXCEPTIONS, new HashSet<>(updated)).apply();
                page.refreshV3();
            });
        }
        page.showDialog(chooser.create());
    }

    private static void customize(MakuSettingsActivity page, SharedPreferences p, int mode) {
        if (!live(page, p)) return;
        String[] names = {
            page.tr("Скрыть истории", "Hide stories"),
            page.tr("Скрыть подсказки поиска", "Hide search hints"),
            page.tr("Скрыть кнопку нового чата", "Hide the new chat button"),
            page.tr("Доставлять сообщения без звука", "Deliver messages silently"),
            page.tr("Оставить звук личных чатов", "Keep private chat alerts"),
            page.tr("Оставить звук упоминаний", "Keep mention alerts")
        };
        boolean[] selected = new boolean[names.length];
        int value = options(p, mode);
        for (int i = 0; i < selected.length; i++) selected[i] = (value & (1 << i)) != 0;
        page.showDialog(new AlertDialog.Builder(page.getParentActivity())
                .setTitle(name(page, mode))
                .setMultiChoiceItems(names, selected, (picker, index, enabled) -> {
                    selected[index] = enabled;
                    android.widget.ListView items = ((AlertDialog) picker).getListView();
                    if (index >= 4 && enabled) items.setItemChecked(3, selected[3] = true);
                    if (index == 3 && !enabled) {
                        items.setItemChecked(4, selected[4] = false);
                        items.setItemChecked(5, selected[5] = false);
                    }
                })
                .setNegativeButton(page.tr("Отмена", "Cancel"), null)
                .setNeutralButton(page.tr("Сбросить", "Reset"), (d, index) -> {
                    if (!live(page, p)) return;
                    p.edit().remove(OPTIONS + mode).apply();
                    page.refreshV3();
                })
                .setPositiveButton(page.tr("Сохранить", "Save"), (d, index) -> {
                    if (!live(page, p)) return;
                    int mask = 0;
                    for (int i = 0; i < selected.length; i++) if (selected[i]) mask |= 1 << i;
                    p.edit().putInt(OPTIONS + mode, mask).apply();
                    page.refreshV3();
                }).create());
    }

    private static String overview(MakuSettingsActivity page, int mask) {
        String[] labels = {page.tr("без историй", "hide stories"), page.tr("без подсказок", "hide hints"),
                page.tr("без кнопки нового чата", "hide compose"), page.tr("без звука", "silent"),
                page.tr("кроме личных", "except private"), page.tr("кроме упоминаний", "except mentions")};
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < labels.length; i++) {
            if ((mask & (1 << i)) == 0) continue;
            if (text.length() > 0) text.append(" · ");
            text.append(labels[i]);
        }
        return text.length() == 0 ? page.tr("Без ограничений", "No restrictions") : text.toString();
    }

    private static boolean live(MakuSettingsActivity page, SharedPreferences p) {
        return page.content != null && page.getParentActivity() != null && !page.isPaused()
                && page.accountValid() && p == VentryControl.prefs(page.getCurrentAccount());
    }

    private static void chooseSession(MakuSettingsActivity page, SharedPreferences p) {
        if (!live(page, p)) return;
        String[] modes = {name(page, 0), name(page, 1), name(page, 2), name(page, 3)};
        page.showDialog(new AlertDialog.Builder(page.getParentActivity())
                .setTitle(page.tr("Режим фокуса", "Focus mode"))
                .setItems(modes, (dialog, mode) -> AndroidUtilities.runOnUIThread(() -> {
                    if (!live(page, p)) return;
                    String[] durations = new String[DURATIONS.length];
                    for (int i = 0; i < durations.length; i++) {
                        int minutes = DURATIONS[i];
                        durations[i] = minutes < 60 ? minutes + page.tr(" минут", " minutes")
                                : (minutes / 60) + page.tr(" ч", " h");
                    }
                    page.showDialog(new AlertDialog.Builder(page.getParentActivity())
                            .setTitle(modes[mode] + page.tr(" · длительность", " · duration"))
                            .setItems(durations, (picker, index) -> {
                                if (!live(page, p)) return;
                                int minutes = DURATIONS[index];
                                p.edit().putInt(MODE, mode).putInt(MINUTES, minutes)
                                        .putLong(UNTIL, System.currentTimeMillis() + minutes * 60_000L).apply();
                                page.refreshV3();
                            })
                            .setNegativeButton(page.tr("Отмена", "Cancel"), null).create());
                }))
                .setNegativeButton(page.tr("Отмена", "Cancel"), null).create());
    }

    static void quick(MakuSettingsActivity page, SharedPreferences p) {
        long now = System.currentTimeMillis();
        boolean timed = manual(p, now) >= 0;
        String status = name(page, active(p, now));
        if (timed) status += page.tr(" до ", " until ") +
                android.text.format.DateFormat.getTimeFormat(page.content.getContext()).format(new Date(p.getLong(UNTIL, 0)));
        TextView heading = page.label(page.tr("Фокус · ", "Focus · ") + status, true);
        // Keep both Control and Focus current when a timer expires over the same scheduled mode.
        heading.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            final Watch watch = new Watch();
            @Override public void onViewAttachedToWindow(View v) {
                watch.start(page.getCurrentAccount(), () -> {
                    if (live(page, p) && v.isAttachedToWindow()) page.refreshV3();
                });
            }
            @Override public void onViewDetachedFromWindow(View v) { watch.stop(); }
        });
        if (timed) {
            page.button(page.tr("Вернуться к расписанию", "Resume schedule"), () -> {
                if (!live(page, p)) return;
                p.edit().remove(UNTIL).remove(MODE).remove(MINUTES).apply();
                page.refreshV3();
            });
        } else {
            page.button(page.tr("Выбрать режим и время", "Choose mode and duration"), () -> chooseSession(page, p));
        }
    }

    private static String time(int minute) {
        return String.format(Locale.ROOT, "%02d:%02d", minute / 60, minute % 60);
    }

    private static boolean save(MakuSettingsActivity page, SharedPreferences p, int index, int start, int end,
                                int days, boolean enabled) {
        if (!live(page, p)) return false;
        if (days <= 0 || days > ALL_DAYS) {
            Toast.makeText(page.content.getContext(), page.tr("Выберите хотя бы один день",
                    "Select at least one day"), Toast.LENGTH_SHORT).show();
            return false;
        }
        if (!VentryControlPolicy.valid(start, end)) {
            Toast.makeText(page.content.getContext(), page.tr("Выберите разное время начала и окончания",
                    "Choose different start and end times"), Toast.LENGTH_SHORT).show();
            return false;
        }
        if (enabled) for (int i = 0; i < FROM.length; i++) {
            if (i != index && p.getBoolean(ENABLED + i, false)
                    && VentryControlPolicy.weeklyOverlap(days, start, end, p.getInt(DAYS + i, ALL_DAYS),
                        p.getInt(START + i, FROM[i]), p.getInt(END + i, TO[i]))) {
                Toast.makeText(page.content.getContext(), page.tr("Расписание пересекается с режимом «", "Overlaps with ")
                        + name(page, i) + page.tr("»", ""), Toast.LENGTH_LONG).show();
                return false;
            }
        }
        p.edit().putInt(START + index, start).putInt(END + index, end).putInt(DAYS + index, days)
                .putBoolean(ENABLED + index, enabled).apply();
        return true;
    }

    private static void editTime(MakuSettingsActivity page, SharedPreferences p, int i, int start, int end) {
        if (!live(page, p)) return;
        TimePickerDialog from = new TimePickerDialog(page.getParentActivity(), (picker, h, m) ->
                AndroidUtilities.runOnUIThread(() -> {
                    if (!live(page, p)) return;
                    TimePickerDialog to = new TimePickerDialog(page.getParentActivity(), (view, hh, mm) -> {
                        if (save(page, p, i, 60 * h + m, 60 * hh + mm, p.getInt(DAYS + i, ALL_DAYS),
                                p.getBoolean(ENABLED + i, false))) page.refreshV3();
                    }, end / 60, end % 60, true);
                    to.setTitle(name(page, i) + page.tr(" · окончание", " · end"));
                    page.showDialog(to);
                }), start / 60, start % 60, true);
        from.setTitle(name(page, i) + page.tr(" · начало", " · start"));
        page.showDialog(from);
    }

    private static void editDays(MakuSettingsActivity page, SharedPreferences p, int i, int days) {
        if (!live(page, p)) return;
        String[] names = page.tr("Понедельник Вторник Среда Четверг Пятница Суббота Воскресенье",
                "Monday Tuesday Wednesday Thursday Friday Saturday Sunday").split(" ");
        boolean[] selected = new boolean[7];
        for (int d = 0; d < 7; d++) selected[d] = (days & (1 << d)) != 0;
        AlertDialog dialog = new AlertDialog.Builder(page.getParentActivity())
                .setTitle(name(page, i) + page.tr(" · дни начала", " · start days"))
                .setMultiChoiceItems(names, selected, (picker, day, on) -> selected[day] = on)
                .setNegativeButton(page.tr("Отмена", "Cancel"), null)
                .setPositiveButton(page.tr("Сохранить", "Save"), null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (!live(page, p)) return;
            int mask = 0;
            for (int day = 0; day < 7; day++) if (selected[day]) mask |= 1 << day;
            if (save(page, p, i, p.getInt(START + i, FROM[i]), p.getInt(END + i, TO[i]), mask,
                    p.getBoolean(ENABLED + i, false))) {
                dialog.dismiss();
                page.refreshV3();
            }
        }));
        page.showDialog(dialog);
    }

    private static String summary(MakuSettingsActivity page, int days) {
        if (days == ALL_DAYS) return page.tr("Каждый день", "Every day");
        if (days == 31) return page.tr("Будни", "Weekdays");
        if (days == 96) return page.tr("Выходные", "Weekends");
        String[] shortNames = page.tr("Пн Вт Ср Чт Пт Сб Вс", "Mon Tue Wed Thu Fri Sat Sun").split(" ");
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 7; i++) if ((days & (1 << i)) != 0) {
            if (text.length() > 0) text.append(", ");
            text.append(shortNames[i]);
        }
        return text.toString();
    }

    private static void chip(MakuSettingsActivity page, LinearLayout row, String title, String hint, Runnable onClick) {
        Button b = new Button(row.getContext());
        b.setAllCaps(false);
        b.setText(title);
        b.setTextSize(14);
        b.setTextColor(page.accent());
        b.setLetterSpacing(0);
        b.setContentDescription(hint + ", " + title);
        b.setStateListAnimator(null);
        b.setElevation(0);
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(AndroidUtilities.dp(14));
        shape.setColor(0x16000000 | (page.accent() & 0x00ffffff));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x224d7aff), shape, null));
        int pad = AndroidUtilities.dp(8);
        b.setPadding(pad, pad, pad, pad);
        b.setMinHeight(AndroidUtilities.dp(48));
        b.setOnClickListener(v -> onClick.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        if (row.getChildCount() != 0) lp.setMarginStart(pad);
        row.addView(b, lp);
    }

    static void render(MakuSettingsActivity page) {
        SharedPreferences p = VentryControl.prefs(page.getCurrentAccount());
        if (p == null || !page.accountValid()) return;
        quick(page, p);
        page.label(page.tr("Настройка режимов", "Customize modes"), true).setTag("focus-options");
        page.label(page.tr("Для ночного режима укажите день начала. Тишина действует только на уведомления о сообщениях этого аккаунта. Исключения сохраняют обычные настройки звука.",
                "Choose the start day for overnight sessions. Silence affects only this account’s message alerts. Exceptions keep their usual settings."), false);
        if (!MakuSettings.streamerForAccount(page.content.getContext(), page.getCurrentAccount())) {
            page.button(page.tr("Исключения для всех режимов · ", "Exceptions for all modes · ") + exceptions(p).size(),
                    () -> chooseExceptions(page, p));
        }
        for (int i = 0; i < FROM.length; i++) {
            final int mode = i, start = p.getInt(START + i, FROM[i]), end = p.getInt(END + i, TO[i]);
            final int days = p.getInt(DAYS + i, ALL_DAYS);
            CheckBox sw = page.toggle(name(page, i), p.getBoolean(ENABLED + i, false));
            sw.setOnCheckedChangeListener((box, on) -> {
                if (!save(page, p, mode, start, end, days, on)) box.setChecked(!on);
                else page.refreshV3();
            });
            LinearLayout row = new LinearLayout(page.content.getContext());
            row.setBaselineAligned(false);
            row.setPadding(0, AndroidUtilities.dp(2), 0, 0);
            chip(page, row, time(start) + " – " + time(end) + (end < start ? page.tr("\nдо завтра", "\nnext day") : ""),
                    name(page, i) + page.tr(", изменить время", ", edit time"), () -> editTime(page, p, mode, start, end));
            chip(page, row, summary(page, days), name(page, i) + page.tr(", изменить дни", ", edit days"),
                    () -> editDays(page, p, mode, days));
            page.content.addView(row, new LinearLayout.LayoutParams(-1, -2));
            page.button(page.tr("Настроить  ·  ", "Edit  ·  ") + overview(page, options(p, mode)),
                    () -> customize(page, p, mode));
        }
    }
}
