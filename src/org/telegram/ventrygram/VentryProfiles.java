/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.ventrygram;

import android.content.Context;
import android.content.SharedPreferences;
import android.widget.Toast;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.NotificationsController;
import org.telegram.messenger.UserConfig;
import java.lang.ref.WeakReference;
import java.util.Date;
import java.util.concurrent.ConcurrentHashMap;

/** Per-owner privacy presets. UI actions are main-thread only. No wake lock or permanent service. */
public final class VentryProfiles {
    private VentryProfiles() {}

    private static final String BASE = "v3ProfileBaseline";
    private static final String UNTIL = "v3GhostUntil";
    private static final String RESTORE = "v3GhostRestore";
    private static final String ACTIVE = DesktopOptions.TIMER_ACTIVE;
    private static final String STREAM = "streamerMode";
    private static final int ALL = DesktopOptions.ALL;
    private static final int STREAM_BIT = 16, TYPING_BIT = 32;
    private static final int[] DURATIONS = {15, 30, 60, 120};
    private static final ConcurrentHashMap<Long, Expiry> scheduled = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Long, Boolean> posted = new ConcurrentHashMap<>();
    private static WeakReference<VentrySettingsActivity> visible = new WeakReference<>(null);

    private static SharedPreferences current(int account, long owner) {
        Context context = ApplicationLoader.applicationContext;
        if (context == null || owner <= 0 || account != UserConfig.selectedAccount
                || account < 0 || account >= UserConfig.MAX_ACCOUNT_COUNT || Port120.owner(account) != owner) return null;
        return VentrySettings.prefs(context, owner);
    }

    private static int snapshot(SharedPreferences prefs, int mask) {
        return mask | (prefs.getBoolean(STREAM, false) ? STREAM_BIT : 0)
                | (DesktopOptions.typingOnly(prefs, mask) ? TYPING_BIT : 0);
    }

    private static int validSnapshot(SharedPreferences prefs, String key) {
        int value = prefs.getInt(key, -1);
        if (value < 0 || value > (ALL | STREAM_BIT | TYPING_BIT))
            throw new ClassCastException("Invalid stored profile");
        return value;
    }

    private static void cancel(long owner) {
        Expiry old = scheduled.remove(owner);
        if (old != null) AndroidUtilities.cancelRunOnUIThread(old);
    }

    private static SharedPreferences.Editor clearTimer(SharedPreferences.Editor editor) {
        return editor.remove(ACTIVE).remove(UNTIL).remove(RESTORE);
    }

    private static void changed(int account, long owner, int before, int next, boolean streamChanged) {
        Port120.ghostChanged(account, owner, before, next);
        if (streamChanged) NotificationsController.getInstance(account).showNotifications();
        NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.dialogsNeedReload, true);
    }

    /** Applying a different preset does not overwrite the original personal choices. */
    public static boolean apply(int account, long owner, String profile) {
        SharedPreferences p = current(account, owner);
        if (p == null) return false;
        boolean normal = "normal".equals(profile), stream = "streamer".equals(profile);
        if (!normal && !stream && !"private".equals(profile)) return false;
        try {
            int before = DesktopOptions.mask(p);
            int saved = snapshot(p, before);
            int base = saved;
            if (p.contains(BASE)) base = validSnapshot(p, BASE);
            else if (p.getBoolean(ACTIVE, false) && before == ALL)
                base = (saved & ~ALL) | restoreMask(p);
            int next = normal ? (base & ALL) : ALL;
            boolean streamer = normal ? (base & STREAM_BIT) != 0 : stream;
            SharedPreferences.Editor editor = clearTimer(DesktopOptions.stageMask(p, next));
            if (normal) {
                boolean typing = (base & TYPING_BIT) != 0;
                editor.remove(BASE).putBoolean("typingBeforeActivity", typing)
                        .putBoolean("hideTypingStatus", typing || (next & DesktopOptions.HIDE_ACTIVITY) != 0);
            } else {
                editor.putInt(BASE, base);
            }
            cancel(owner);
            editor.putBoolean(STREAM, streamer).apply();
            changed(account, owner, before, next, ((saved & STREAM_BIT) != 0) != streamer);
            return true;
        } catch (ClassCastException invalid) {
            return false;
        }
    }

    private static int restoreMask(SharedPreferences p) {
        int value = p.getInt(RESTORE, -1);
        if (value < 0 || value > ALL) throw new ClassCastException("Invalid stored timer");
        return value;
    }

    /** A zero duration cancels the future change, keeping the present privacy state. */
    public static boolean timer(int account, long owner, int minutes) {
        return startTimer(account, owner, minutes, false);
    }

    // Only the explicit, confirmed "turn off later" action may retire all four.
    static boolean turnOffLater(int account, long owner, int minutes) {
        return minutes > 0 && startTimer(account, owner, minutes, true);
    }

    private static boolean startTimer(int account, long owner, int minutes, boolean off) {
        SharedPreferences p = current(account, owner);
        if (p == null) return false;
        if (minutes == 0) {
            cancel(owner);
            clearTimer(p.edit()).apply();
            return true;
        }
        boolean found = false;
        for (int value : DURATIONS) found |= value == minutes;
        if (!found) return false;
        try {
            int before = DesktopOptions.mask(p);
            if (off && (before != ALL || end(p) > 0)) return false;
            int restore = off ? 0 : before == ALL && p.getBoolean(ACTIVE, false) ? restoreMask(p) : before;
            long until = System.currentTimeMillis() + minutes * 60_000L;
            DesktopOptions.stageMask(p, ALL).putInt(RESTORE, restore)
                    .putLong(UNTIL, until).putBoolean(ACTIVE, true).apply();
            schedule(account, owner, p, until);
            changed(account, owner, before, ALL, false);
            return true;
        } catch (ClassCastException invalid) {
            return false;
        }
    }

    private static long end(SharedPreferences p) {
        return p.getBoolean(ACTIVE, false) ? p.getLong(UNTIL, 0) : 0;
    }

    static boolean timerValid(SharedPreferences p) {
        try {
            if (!p.getBoolean(ACTIVE, false)) return true;
            return end(p) > 0 && restoreMask(p) >= 0;
        } catch (ClassCastException malformed) {
            return false;
        }
    }

    public static long deadline(int account, long owner) {
        SharedPreferences p = current(account, owner);
        try { return p == null || !timerValid(p) ? 0 : end(p); }
        catch (ClassCastException invalid) { return 0; }
    }

    private static final class Expiry implements Runnable {
        final int account;
        final long owner;
        final SharedPreferences prefs;
        final long until;

        Expiry(int account, long owner, SharedPreferences prefs, long until) {
            this.account = account;
            this.owner = owner;
            this.prefs = prefs;
            this.until = until;
        }

        @Override public void run() {
            if (!scheduled.remove(owner, this) || Port120.owner(account) != owner) return;
            try {
                if (end(prefs) != until) return;
                if (System.currentTimeMillis() < until) {
                    schedule(account, owner, prefs, until);
                    return;
                }
                int before = DesktopOptions.mask(prefs);
                if (before != ALL) {
                    clearTimer(prefs.edit()).apply();
                    return;
                }
                int next = restoreMask(prefs);
                clearTimer(DesktopOptions.stageMask(prefs, next)).apply();
                changed(account, owner, before, next, false);
                VentrySettingsActivity host = visible.get();
                if (host != null && host.content != null && host.userId == owner && host.getCurrentAccount() == account
                        && UserConfig.selectedAccount == account && host.accountValid()) host.refreshV3State();
            } catch (ClassCastException invalid) {
                // Incomplete or damaged settings must never silently remove protection.
            }
        }
    }

    private static void schedule(int account, long owner, SharedPreferences p, long until) {
        cancel(owner);
        Expiry next = new Expiry(account, owner, p, until);
        scheduled.put(owner, next);
        long delay = until - System.currentTimeMillis();
        if (delay <= 0) next.run();
        else AndroidUtilities.runOnUIThread(next, delay);
    }

    // Preference reads may come from any Telegram queue. Reconcile on the UI thread after
    // process death, clock changes or deep sleep without rescheduling on each message.
    static void ensureTimer(long owner, SharedPreferences p) {
        try {
            long until = end(p);
            if (until <= 0 || !timerValid(p)) return;
            Expiry job = scheduled.get(owner);
            if (job != null && job.until == until && until > System.currentTimeMillis()) return;
            if (posted.putIfAbsent(owner, true) != null) return;
            AndroidUtilities.runOnUIThread(() -> {
                try {
                    if (end(p) != until) return;
                    for (int slot = 0; slot < UserConfig.MAX_ACCOUNT_COUNT; slot++) {
                        if (Port120.owner(slot) == owner) {
                            schedule(slot, owner, p, until);
                            break;
                        }
                    }
                } catch (ClassCastException invalid) {
                    // A concurrently restored profile no longer has a usable timer.
                } finally {
                    posted.remove(owner);
                }
            });
        } catch (ClassCastException invalid) {
            // Preserve all unrelated settings if a stored deadline is damaged.
        }
    }

    static void watch(VentrySettingsActivity host) {
        visible = new WeakReference<>(host);
        if (host.accountValid()) current(host.getCurrentAccount(), host.userId);
    }

    static void unwatch(VentrySettingsActivity host) {
        if (visible.get() == host) visible.clear();
    }

    private static void report(VentrySettingsActivity host, boolean success) {
        if (host.content == null || !host.accountValid()) return;
        if (success) host.refreshV3();
        else Toast.makeText(host.content.getContext(), host.tr("Не удалось изменить профиль", "Profile change failed"),
                Toast.LENGTH_SHORT).show();
    }

    /** The panel can outlive a slot swap or a timer. Never apply a stale choice. */
    static void quick(VentrySettingsActivity host) {
        int account = host.getCurrentAccount();
        long owner = host.userId;
        android.view.View source = host.content;
        host.button(host.tr("Сменить режим приватности", "Switch privacy mode"), () -> {
            SharedPreferences p = current(account, owner);
            if (!canSwitch(host, source, p)) return;
            if (!timerValid(p)) {
                host.openV3("PROFILES");
                return;
            }
            int before = snapshot(p, DesktopOptions.mask(p));
            long until = end(p);
            boolean saved = p.contains(BASE);
            String[] labels = {
                    host.tr("Приватный · все опции Ghost", "Private · all Ghost options"),
                    host.tr("Стример · Ghost и маскировка", "Streamer · Ghost and masking"),
                    saved || until > 0 ? host.tr("Вернуть мои настройки", "Restore my settings")
                            : host.tr("Настроить таймер", "Set timer")
            };
            android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(host.getParentActivity())
                    .setTitle(host.tr("Приватность этого аккаунта", "This account’s privacy"))
                    .setItems(labels, (ignored, index) -> {
                        if (!canSwitch(host, source, p)) return;
                        if (index == 2 && !saved && until == 0) {
                            host.openV3("PROFILES");
                            return;
                        }
                        String mode = index == 0 ? "private" : index == 1 ? "streamer" : "normal";
                        requestProfile(host, source, p, before, until, saved, mode, labels[index], true);
                    }).setNegativeButton(android.R.string.cancel, null).create();
            host.showDialog(dialog);
        });
    }

    /** Both the quick panel and the full settings page must confirm removal of masking. */
    private static void requestProfile(VentrySettingsActivity host, android.view.View source,
                                       SharedPreferences p, int before, long until, boolean saved,
                                       String mode, String label, boolean quickPanel) {
        if (!canSwitch(host, source, p)) return;
        int account = host.getCurrentAccount();
        long owner = host.userId;
        Runnable change = () -> {
            if (!canSwitch(host, source, p)) return;
            if (!timerValid(p) || until != end(p) || saved != p.contains(BASE)
                    || before != snapshot(p, DesktopOptions.mask(p))) {
                report(host, false);
                return;
            }
            boolean applied = apply(account, owner, mode);
            report(host, applied);
            if (applied && quickPanel && "streamer".equals(mode) && host.content != null) {
                Toast.makeText(host.content.getContext(),
                        host.tr("Перед трансляцией перезапустите приложение и проверьте экран.",
                                "Restart the app and check the screen before sharing."),
                        Toast.LENGTH_LONG).show();
            }
        };
        boolean leaveStream = (before & STREAM_BIT) != 0 && !"streamer".equals(mode);
        if (leaveStream || (quickPanel && until > 0)) {
            String detail = leaveStream ? host.tr("Маскировка может отключиться. Сначала остановите трансляцию.",
                    "Masking may turn off. Stop screen sharing first.") : "";
            if (until > 0) detail += host.tr(" Таймер будет отменён.", " The timer will be canceled.");
            host.showDialog(new android.app.AlertDialog.Builder(host.getParentActivity())
                    .setTitle(label).setMessage(detail.trim())
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(host.tr("Применить", "Apply"), (d, w) -> change.run()).create());
        } else change.run();
    }

    private static boolean canSwitch(VentrySettingsActivity host, android.view.View source, SharedPreferences prefs) {
        return prefs != null && host.content == source && host.accountValid() && !host.isPaused()
                && host.getParentActivity() != null && !org.telegram.messenger.SharedConfig.appLocked
                && !org.telegram.messenger.SharedConfig.isWaitingForPasscodeEnter
                && prefs == current(host.getCurrentAccount(), host.userId);
    }

    static void render(VentrySettingsActivity host) {
        int account = host.getCurrentAccount();
        long owner = host.userId;
        SharedPreferences p = current(account, owner);
        if (p == null) {
            host.label(host.tr("Выберите текущий аккаунт", "Select the current account"), false);
            return;
        }
        if (!timerValid(p)) {
            host.label(host.tr("Не удалось прочитать таймер. Настройки невидимки сохранены.",
                    "The timer could not be read. Your Ghost settings are unchanged."), false);
            host.button(host.tr("Сбросить таймер", "Reset timer"),
                    () -> report(host, timer(account, owner, 0)));
            return;
        }
        boolean active = p.contains(BASE);
        boolean stream = p.getBoolean(STREAM, false);
        int mask = DesktopOptions.mask(p);
        String normal = host.tr("Обычный", "Normal");
        String privacy = host.tr("Приватный", "Private");
        String streamer = host.tr("Стример", "Streamer");
        long until = end(p);
        String status = until > 0 ? host.tr("По таймеру", "Timed")
                : !active ? normal : mask == ALL ? (stream ? streamer : privacy) : host.tr("Свой набор", "Custom");
        host.label(host.tr("Текущий профиль · ", "Current profile · ") + status, true);
        android.view.View source = host.content;
        int before = snapshot(p, mask);
        host.button(normal, () -> requestProfile(host, source, p, before, until, active, "normal", normal, false));
        host.label(host.tr("Восстановить личные настройки, сохранённые до смены профиля.",
                "Restore the personal settings saved before switching profiles."), false);
        host.button(privacy, () -> requestProfile(host, source, p, before, until, active, "private", privacy, false));
        host.label(host.tr("Все четыре опции невидимки. Маскировка стримера выключится.",
                "All four ghost options. Streamer masking turns off."), false);
        host.button(streamer, () -> requestProfile(host, source, p, before, until, active, "streamer", streamer, false));
        host.label(host.tr("Невидимка и маскировка личных данных. Перед трансляцией перезапустите клиент и проверьте экран.",
                "Ghost mode and local masking. Restart the app and check the screen before sharing."), false);
        host.label(host.tr("Таймер невидимки", "Ghost timer"), true);
        if (until > 0) {
            String time = android.text.format.DateFormat.getTimeFormat(host.content.getContext()).format(new Date(until));
            int after = restoreMask(p);
            String outcome = after == ALL ? host.tr("все четыре останутся включены", "all four stay on")
                    : after == 0 ? host.tr("четыре опции выключатся", "all four turn off")
                    : host.tr("вернутся прежние настройки", "previous settings will return");
            host.label(host.tr("Полная невидимка до ", "Full ghost mode until ") + time + " · " + outcome, false);
            host.button(host.tr("Отменить таймер и оставить невидимку", "Cancel timer and keep ghost mode"),
                    () -> report(host, timer(account, owner, 0)));
        }
        boolean full = until == 0 && mask == ALL;
        host.label(full
                ? host.tr("Все четыре опции уже включены. Можно запланировать отключение с подтверждением.",
                        "All four options are already on. Schedule a switch-off with confirmation.")
                : host.tr("По окончании таймера вернутся прежние настройки. Если приложение закрыто, таймер проверяется при запуске.",
                        "Your previous choices return at expiry. If the app is closed, the timer is checked at launch."), false);
        for (int minutes : DURATIONS) {
            String duration = minutes < 60 ? minutes + host.tr(" минут", " minutes")
                    : minutes == 60 ? host.tr("1 час", "1 hour") : host.tr("2 часа", "2 hours");
            if (full) {
                String title = host.tr("Выключить через ", "Turn off in ") + duration;
                host.button(title, () -> {
                    if (host.isPaused() || host.getParentActivity() == null || !host.accountValid()) return;
                    host.showDialog(new android.app.AlertDialog.Builder(host.getParentActivity())
                            .setTitle(title + "?")
                            .setMessage(host.tr("Все четыре опции невидимки выключатся. Отдельная настройка набора текста сохранится.",
                                    "All four ghost options will turn off. Your typing-only choice will be preserved."))
                            .setNegativeButton(android.R.string.cancel, null)
                            .setPositiveButton(host.tr("Запланировать", "Schedule"), (dialog, which) -> {
                                if (host.accountValid() && !host.isPaused()) report(host, turnOffLater(account, owner, minutes));
                            }).create());
                });
            } else {
                host.button(duration, () -> report(host, timer(account, owner, minutes)));
            }
        }
        host.label(host.tr("Ручное изменение опций невидимки или смена профиля отменяет таймер.",
                "Changing a ghost option or applying a profile cancels the timer."), false);
    }
}
