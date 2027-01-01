// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.ventrygram;

import android.content.SharedPreferences;
import android.graphics.Rect;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.Toast;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.BaseFragment;

public final class VentryControl {
    private static final String GESTURE = "v20ControlGesture";
    private VentryControl() {}

    static SharedPreferences prefs(int account) {
        long owner = Port120.owner(account);
        if (owner <= 0 || ApplicationLoader.applicationContext == null || account != UserConfig.selectedAccount) return null;
        return VentrySettings.prefs(ApplicationLoader.applicationContext, owner);
    }

    /** Observe only presses starting on the title. Never claim moves, taps or long presses on toolbar actions. */
    public static final class HeaderPress {
        private final Rect bounds = new Rect();
        private float x, y;
        private int slop;
        private long owner;

        public boolean onTouch(BaseFragment host, View title, MotionEvent event, boolean enabled) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) owner = 0;
            if (!enabled || title == null || event.getPointerCount() != 1 || action == MotionEvent.ACTION_CANCEL) {
                owner = 0;
                return false;
            }
            if (action == MotionEvent.ACTION_DOWN) {
                x = event.getRawX();
                y = event.getRawY();
                if (title.isShown() && title.getAlpha() > .5f && title.getGlobalVisibleRect(bounds)
                        && bounds.contains((int) x, (int) y) && Port120.flag(host.getCurrentAccount(), GESTURE, true)) {
                    owner = Port120.owner(host.getCurrentAccount());
                    slop = ViewConfiguration.get(title.getContext()).getScaledTouchSlop();
                }
                return false;
            }
            if (owner == 0) return false;
            if (Math.abs(event.getRawX() - x) > slop || Math.abs(event.getRawY() - y) > slop) owner = 0;
            if (action != MotionEvent.ACTION_UP || owner == 0) return false;
            long pressed = owner;
            owner = 0;
            if (event.getEventTime() - event.getDownTime() < ViewConfiguration.getLongPressTimeout()
                    || !canOpen(host, pressed)) return false;
            title.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            return title.post(() -> {
                if (canOpen(host, pressed)) host.presentFragment(
                        VentrySettingsActivity.forSection(host.getCurrentAccount(), pressed, null, "CONTROL"));
            });
        }

        private boolean canOpen(BaseFragment host, long pressed) {
            return pressed > 0 && !host.isPaused() && host.getParentActivity() != null && host.getVisibleDialog() == null
                    && UserConfig.selectedAccount == host.getCurrentAccount() && Port120.owner(host.getCurrentAccount()) == pressed;
        }
    }

    static void render(VentrySettingsActivity page) {
        int account = page.getCurrentAccount();
        SharedPreferences p = prefs(account);
        if (!page.accountValid() || p == null) return;
        VentryGhost.status(page);
        if (DesktopOptions.mask(p) != DesktopOptions.ALL) {
            for (int minutes : new int[]{15, 30}) {
                String timer = page.tr("Невидимка на " + minutes + " минут", "Ghost for " + minutes + " minutes");
                page.button(timer, () -> {
                    if (!page.accountValid() || p != prefs(account) || DesktopOptions.mask(p) == DesktopOptions.ALL) return;
                    if (VentryProfiles.timer(account, page.userId, minutes)) page.refreshV3();
                    else Toast.makeText(page.content.getContext(), page.tr("Таймер недоступен", "Timer unavailable"), Toast.LENGTH_SHORT).show();
                });
            }
        }
        page.action(R.drawable.msg_stories_myhide, page.tr("Невидимка и исключения", "Ghost and exceptions"), () -> page.openV3("GHOST"));
        page.action(R.drawable.msg_secret, page.tr("Профили и таймер", "Profiles and timer"), () -> page.openV3("PROFILES"));
        VentryFocus.quick(page, p);
        page.action(R.drawable.msg_recent, page.tr("Расписание фокуса", "Focus schedule"), () -> page.openV3("FOCUS"));
        page.label(page.tr("Персональное", "Personal"), true);
        page.action(R.drawable.msg_list, page.tr("Переключить набор", "Quick switch"),
                () -> page.openSetting("BACKUP", page.tr("Мои наборы", "My presets"), "back-presets"));
        page.action(R.drawable.msg_discussion, page.tr("Ленты и папки", "Feeds and folders"), () -> page.openV3("FEEDS"));
        page.action(R.drawable.msg_download, page.tr("Загрузки и кеш", "Downloads and cache"), () -> page.openV3("DOWNLOADS"));
        page.action(R.drawable.msg_colors, "Ventry Studio", () -> page.openV3("STUDIO"));
        page.action(R.drawable.msg_secret, "Ventry Vault", () -> page.openV3("VAULT"));
        page.action(R.drawable.msg_stats, "Ventry Insights", () -> page.openV3("INSIGHTS"));
        page.toggle(page.tr("Удержание заголовка чатов", "Hold the chat list title"), p.getBoolean(GESTURE, true))
                .setOnCheckedChangeListener((box, on) -> {
                    if (page.accountValid() && p == prefs(account)) p.edit().putBoolean(GESTURE, on).apply();
                });
        page.label(page.tr("Удержите название приложения над чатами и отпустите, чтобы открыть панель. Короткое нажатие работает как обычно.",
                "Hold and release the app name above chats to open this panel. A short tap works as usual."), false);
    }
}
