// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.ventrygram;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.os.Bundle;
import android.text.InputFilter;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashSet;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationsController;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.DialogsActivity;

/** Channel actions use only loaded regular dialogs. Search uses Telegram's own filters. */
final class VentryDiscovery {
    private final VentrySettingsActivity host;
    private final int account;
    private final MessagesController mc;

    private static boolean available(VentrySettingsActivity page) {
        return page.accountValid() && !VentrySettings.streamerForAccount(page.content.getContext(), page.getCurrentAccount());
    }

    // Existing user-assigned Chat tools shortcuts still open all four actions.
    static void render(VentrySettingsActivity page) {
        if (!available(page)) return;
        page.label(page.tr("Поиск и подписки", "Search and subscriptions"), true);
        feeds(page);
        gallery(page);
        find(page);
    }

    static void gallery(VentrySettingsActivity page) {
        if (!available(page)) return;
        page.action(R.drawable.msg_search, page.tr("Медиагалерея", "Media gallery"),
                () -> VentryFeed.open(page, true)).setTag("v32-media");
    }

    static void find(VentrySettingsActivity page) {
        if (!available(page)) return;
        VentryDiscovery actions = new VentryDiscovery(page);
        page.action(R.drawable.msg_search, page.tr("Сообщения, файлы и ссылки", "Messages, files and links"),
                () -> actions.form(false)).setTag("v31-search");
    }

    static void feeds(VentrySettingsActivity page) {
        if (!available(page)) return;
        VentryDiscovery actions = new VentryDiscovery(page);
        page.action(R.drawable.msg_discussion, page.tr("Лента каналов", "Channel feed"),
                () -> VentryFeed.open(page, false)).setTag("v32-feed");
        page.action(R.drawable.msg_list, page.tr("Управление каналами", "Manage channels"),
                () -> actions.form(true)).setTag("v31-subscriptions");
        page.label(page.tr("Найдите каналы без новых публикаций и перенесите их в архив или отключите звук.",
                "Find inactive channels and archive or mute several at once."), false);
    }

    private VentryDiscovery(VentrySettingsActivity page) {
        host = page;
        account = page.getCurrentAccount();
        mc = MessagesController.getInstance(account);
    }
    private String tr(String ru, String en) { return host.tr(ru, en); }
    private boolean ready() {
        return host.accountValid() && account == UserConfig.selectedAccount && !host.isPaused()
                && host.getParentActivity() != null && !SharedConfig.appLocked && !SharedConfig.isWaitingForPasscodeEnter
                && !VentrySettings.streamerForAccount(host.getParentActivity(), account);
    }
    private void show(AlertDialog dialog) {
        if (ready() && VentryChatActions.protectDialog(dialog, VentrySettings.prefs(host.getParentActivity(), host.userId)))
            host.showDialog(dialog);
    }
    private void later(Runnable action) {
        AndroidUtilities.runOnUIThread(() -> { if (ready()) action.run(); });
    }
    private Button field(LinearLayout list, String title) {
        Button button = new Button(list.getContext());
        button.setAllCaps(false);
        button.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        button.setText(title);
        list.addView(button, new LinearLayout.LayoutParams(-1, -2));
        return button;
    }
    private void form(boolean subscriptions) {
        if (!ready()) return;
        var activity = host.getParentActivity();
        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        int gutter = AndroidUtilities.dp(20);
        form.setPadding(gutter, AndroidUtilities.dp(6), gutter, 0);
        EditText query = new EditText(activity);
        query.setHint(subscriptions ? tr("Название канала", "Channel name") : tr("Текст или название файла", "Text or file name"));
        query.setFilters(new InputFilter[]{new InputFilter.LengthFilter(160)});
        query.setSingleLine(true);
        query.setSaveEnabled(false);
        form.addView(query, new LinearLayout.LayoutParams(-1, -2));
        String[] types = subscriptions ? new String[]{tr("Все подписки", "All subscriptions"),
                tr("Без публикаций 30 дней", "No posts for 30 days"), tr("Без публикаций 90 дней", "No posts for 90 days"),
                tr("Без публикаций 180 дней", "No posts for 180 days")} :
                new String[]{tr("Сообщения", "Messages"),tr("Фото и видео", "Photos and videos"),
                        tr("Ссылки", "Links"),tr("Файлы", "Files"),tr("Музыка", "Music"),
                        tr("Голосовые и видеосообщения", "Voice and video messages")};
        int[] kind = {0};
        Button type = field(form, types[0]);
        type.setOnClickListener(v -> {
            if (!ready()) return;
            new AlertDialog.Builder(activity).setSingleChoiceItems(types, kind[0], (dialog, index) -> {
                dialog.dismiss();
                if (ready()) type.setText(types[kind[0] = index]);
            }).show();
        });
        Calendar[] day = {null};
        if (!subscriptions) {
            String any = tr("Любая дата", "Any date");
            Button date = field(form, any);
            date.setOnClickListener(v -> {
                if (!ready()) return;
                if (day[0] != null) {
                    day[0] = null;
                    date.setText(any);
                    return;
                }
                Calendar now = Calendar.getInstance();
                DatePickerDialog picker = new DatePickerDialog(activity, (view, year, month, d) -> {
                    if (!ready()) return;
                    now.set(year, month, d);
                    day[0] = now;
                    date.setText(DateFormat.getDateInstance().format(now.getTime()) + tr("  ·  Сбросить", "  ·  Clear"));
                }, now.get(Calendar.YEAR), now.get(Calendar.MONTH), now.get(Calendar.DAY_OF_MONTH));
                picker.getDatePicker().setMaxDate(System.currentTimeMillis());
                picker.show();
            });
        }
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle(subscriptions ? tr("Мои каналы", "My channels") : tr("Поиск в Telegram", "Search Telegram"))
                .setView(form).setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(subscriptions ? tr("Показать", "Show") : tr("Найти", "Search"), null).create();
        show(dialog);
        if (!dialog.isShowing()) return;
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (!ready()) return;
            String value = query.getText().toString().trim();
            if (!DiscoveryPolicy.canSearch(subscriptions, value, kind[0], day[0] != null)) {
                query.setError(tr("Укажите текст, дату или тип медиа", "Enter a query or choose a date or media type"));
                query.requestFocus();
                return;
            }
            dialog.dismiss();
            later(() -> {
                if (subscriptions) channels(value, new int[]{0,30,90,180}[kind[0]]);
                else search(value, kind[0] - 1, day[0]);
            });
        });
    }

    private void search(String value, int filter, Calendar day) {
        Bundle args = new Bundle();
        args.putBoolean("ventryFilterOnly", value.isEmpty());
        if (day != null) {
            long[] times = DiscoveryPolicy.day(day);
            args.putLong("ventrySearchStart", times[0]);
            args.putLong("ventrySearchEnd", times[1]);
            args.putString("ventrySearchTitle", DateFormat.getDateInstance().format(day.getTime()));
        }
        DialogsActivity target = new DialogsActivity(args);
        target.setCurrentAccount(account);
        target.setSearchString(value);
        target.setInitialSearchType(filter);
        host.presentFragment(target);
    }

    private VentryChatActions.Visibility visibility() {
        return new VentryChatActions.Visibility(host.getParentActivity(), account, host.userId);
    }
    private boolean channel(long id, int days, VentryChatActions.Visibility visible) {
        if (id >= 0 || !visible.visible(id)) return false;
        var chat = mc.getChat(-id);
        var dialog = mc.getDialog(id);
        return chat != null && dialog != null && ChatObject.isChannelAndNotMegaGroup(chat)
                && !ChatObject.isNotInChat(chat) && !ChatObject.isMonoForum(chat)
                && DiscoveryPolicy.inactive(dialog.last_message_date, host.getConnectionsManager().getCurrentTime(), days);
    }

    private void channels(String query, int days) {
        var visible = visibility();
        var ids = new ArrayList<Long>();
        var labels = new ArrayList<String>();
        String[] words = VentryChatActions.Rules.words(query);
        for (var entry : LoadedDialogs.collect(mc).entrySet()) {
            long id = entry.getKey();
            var row = entry.getValue();
            if (!channel(id, days, visible)) continue;
            String name = VentryChatActions.Rules.single(mc.getChat(-id).title);
            if (name.isEmpty() || !DiscoveryPolicy.matches(name, words)) continue;
            ids.add(id);
            String date = row.last_message_date <= 0 ? "" : DateFormat.getDateInstance(DateFormat.SHORT)
                    .format(new java.util.Date(row.last_message_date * 1000L));
            labels.add(name + "\n" + date + (row.folder_id == 1 ? tr("  ·  Архив", "  ·  Archived") : "")
                    + (mc.isDialogMuted(id,0) ? tr("  ·  Без звука", "  ·  Muted") : ""));
        }
        AlertDialog.Builder box = new AlertDialog.Builder(host.getParentActivity())
                .setTitle(tr("Загруженные каналы", "Loaded channels") + "  ·  " + ids.size())
                .setNegativeButton(android.R.string.cancel, null);
        if (ids.isEmpty()) {
            show(box.setMessage(tr("Нет совпадений среди загруженных чатов и архива.",
                    "No matches in loaded chats or the archive.")).create());
            return;
        }
        var selected = new HashSet<Long>();
        box.setMultiChoiceItems(labels.toArray(new String[0]), null, (d,i,on) -> {
            if (on) selected.add(ids.get(i)); else selected.remove(ids.get(i));
        });
        box.setPositiveButton(tr("Действия", "Actions"),(d,i) -> later(() -> {
            if (!selected.isEmpty()) choose(selected, days);
            else Toast.makeText(host.getParentActivity(), tr("Каналы не выбраны", "No channels selected"), Toast.LENGTH_SHORT).show();
        }));
        show(box.create());
    }

    private void choose(HashSet<Long> selected, int days) {
        String[] options = {tr("В архив", "Archive"), tr("Вернуть из архива", "Unarchive"),
                tr("Отключить звук", "Mute"), tr("Включить звук", "Unmute")};
        show(new AlertDialog.Builder(host.getParentActivity()).setTitle(tr("Выбрано каналов", "Selected channels") + "  ·  " + selected.size())
                .setItems(options,(dialog,index) -> later(() -> show(new AlertDialog.Builder(host.getParentActivity())
                        .setTitle(options[index] + "  ·  " + selected.size())
                        .setMessage(tr("Изменения синхронизируются с Telegram. Подписки сохранятся.",
                                "Changes sync with Telegram. You will remain subscribed."))
                        .setNegativeButton(android.R.string.cancel, null)
                        .setPositiveButton(tr("Применить", "Apply"),(d,i) -> later(() -> apply(selected, days, index))).create())))
                .setNegativeButton(android.R.string.cancel, null).create());
    }
    private void apply(HashSet<Long> selected, int days, int action) {
        var visible = visibility();
        var targets = new ArrayList<Long>();
        for (long id : selected) {
            if (!channel(id,days,visible)) continue;
            if (action < 2 && mc.getDialog(id).folder_id != action) continue;
            if (action >= 2 && mc.isDialogMuted(id,0) == (action == 2)) continue;
            targets.add(id);
        }
        if (!targets.isEmpty() && action < 2) mc.addDialogToFolder(targets, 1 - action, -1, null, 0);
        if (action >= 2) for (long id : targets) {
            NotificationsController.getInstance(account).setDialogNotificationsSettings(id, 0,
                    action == 2 ? NotificationsController.SETTING_MUTE_FOREVER : NotificationsController.SETTING_MUTE_UNMUTE);
        }
        Toast.makeText(host.getParentActivity(), tr("Отправлено изменений", "Changes requested") + "  ·  " + targets.size(), Toast.LENGTH_SHORT).show();
    }
}
