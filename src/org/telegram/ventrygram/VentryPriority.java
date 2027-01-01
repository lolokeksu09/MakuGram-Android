// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.ventrygram;

import android.content.SharedPreferences;
import android.view.View;
import android.widget.Button;
import java.util.ArrayList;
import java.util.Set;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.AlertDialog;

/** Move one already available action, preserving Telegram's icon, command and click index. */
public final class VentryPriority {
    private static final String KEY = "v33MenuPriority";
    private static final int[] ACTIONS = {0, 8, 3, 2, 12, 19123};
    private VentryPriority() {}

    static String label(VentrySettingsActivity host, int mode) {
        return switch (mode) {
            case 1 -> host.tr("Ответить", "Reply");
            case 2 -> host.tr("Копировать", "Copy");
            case 3 -> host.tr("Переслать", "Forward");
            case 4 -> host.tr("Редактировать", "Edit");
            case 5 -> host.tr("Выделить", "Select");
            default -> host.tr("Как в Telegram", "Telegram default");
        };
    }

    private static int read(SharedPreferences p) {
        try {
            int value = p.getInt(KEY,0);
            return value >= 0 && value < ACTIONS.length ? value : 0;
        } catch (ClassCastException invalid) { return 0; }
    }

    static int preferredAction(SharedPreferences p) {
        return ACTIONS[read(p)];
    }

    static void render(VentrySettingsActivity host) {
        SharedPreferences p = VentrySettings.prefs(host.content.getContext(), host.userId);
        View page = host.content;
        String[] items = new String[ACTIONS.length];
        for (int i=0; i<items.length; i++) items[i] = label(host,i);
        String title = host.tr("Первое действие", "First action");
        Button button = host.action(R.drawable.msg_list, title + "  ·  " + items[read(p)], () -> {
            if (!valid(host,page)) return;
            host.showDialog(new AlertDialog.Builder(host.getParentActivity()).setTitle(title)
                    .setItems(items,(d,w) -> {
                        if (!valid(host,page) || w < 0 || w >= items.length) return;
                        p.edit().putInt(KEY, w).apply();
                        Button b = page.findViewWithTag("v33-menu-first");
                        if (b != null) b.setText(title + "  ·  " + items[w]);
                    }).setNegativeButton(host.tr("Отмена","Cancel"),null).create());
        });
        button.setTag("v33-menu-first");
        host.label(host.tr("Выбранная команда появится первой, если она доступна и не скрыта.",
                "Your chosen command moves to the top when available and not hidden."),false);
    }

    private static boolean valid(VentrySettingsActivity host, View page) {
        return host.accountValid() && host.content == page && !host.isPaused()
                && host.getCurrentAccount() == UserConfig.selectedAccount && host.getParentActivity() != null;
    }

    public static <T> void promote(int account, ArrayList<Integer> options, ArrayList<T> items,
                                   ArrayList<Integer> icons, Set<Integer> folded) {
        if (account != UserConfig.selectedAccount || ApplicationLoader.applicationContext == null) return;
        long user = Port120.owner(account);
        if (user <= 0) return;
        int choice = read(HiddenStore.prefs(ApplicationLoader.applicationContext, user));
        move(choice, options, items, icons, folded);
    }

    static <T> void move(int choice, ArrayList<Integer> options, ArrayList<T> items,
                          ArrayList<Integer> icons, Set<Integer> folded) {
        if (choice <= 0 || choice >= ACTIONS.length || options.size()!=items.size()
                || options.size()!=icons.size() || folded.contains(ACTIONS[choice])) return;
        int at = options.indexOf(ACTIONS[choice]);
        if (at <= 0) return;
        options.add(0, options.remove(at));
        items.add(0, items.remove(at));
        icons.add(0, icons.remove(at));
    }
}
