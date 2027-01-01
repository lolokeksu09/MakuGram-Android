// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.ventrygram;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.view.View;
import android.widget.Toast;
import android.widget.EditText;
import android.text.InputFilter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Date;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Locale;
import org.telegram.messenger.ApplicationLoader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.WeakHashMap;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.UserConfig;

/** Account-scoped SAF transfer. The picker receives no file data, paths or account identifiers. */
public final class VentryBackup {
    private static final int EXPORT = 21824, IMPORT = 21825, VERIFY = 21826, LOCAL = -1, RESET = -2;
    private static final String AUTO = "v30AutoBackup", COPY = "v30Snapshot", STAMP = "v30SnapshotDate";
    private static final String TITLE = "v30PresetTitle";
    private static final int PRESETS = 3, NEWEST = 3, OLDER = 4, RECOVERY = 5;
    private static final long DAILY = 86_400_000L;
    // Access only on the main thread. An operation is bound to the exact page that started it.
    private static final WeakHashMap<VentrySettingsActivity, Session> pending = new WeakHashMap<>();
    private static final VentryTuning.Recent recent = new VentryTuning.Recent();
    private static WeakReference<VentrySettingsActivity> watching = new WeakReference<>(null);
    private static SharedPreferences observed;
    private static boolean restoring;
    private static final SharedPreferences.OnSharedPreferenceChangeListener listener = (p, key) -> {
        VentrySettingsActivity host = watching.get();
        if (host == null || p != observed || restoring || !host.accountValid()
                || host.getCurrentAccount() != UserConfig.selectedAccount) return;
        try {
            if (key == null) { forget(); return; }
            if (!VentryBackupData.portable(key)) return;
            // Each apply() has already updated all keys when its first callback fires.
            VentryBackupData.Edit last = recent.last(host.userId);
            if (last != null) {
                Object expected = last.after.get(key);
                if (expected == null && !p.contains(key)) return;
                if (expected instanceof Boolean b && p.getBoolean(key, !b) == b) return;
                if (expected instanceof Integer n && p.getInt(key, ~n) == n) return;
                if (expected instanceof String s && s.equals(p.getString(key,null))) return;
            }
            recent.changed(host.userId, p.getAll());
        } catch (RuntimeException invalid) { forget(); }
    };

    static void watch(VentrySettingsActivity host) {
        VentrySettingsActivity old = watching.get();
        if (old != null) unwatch(old);
        if (observed != null) observed.unregisterOnSharedPreferenceChangeListener(listener);
        observed = null;
        if (!host.accountValid() || host.content == null || host.getCurrentAccount() != UserConfig.selectedAccount) return;
        try {
            SharedPreferences p = HiddenStore.prefs(host.content.getContext(), host.userId);
            recent.open(host.userId, p.getAll());
            watching = new WeakReference<>(host);
            observed = p;
            p.registerOnSharedPreferenceChangeListener(listener);
        } catch (RuntimeException invalid) { forget(); }
    }

    static void unwatch(VentrySettingsActivity host) {
        if (watching.get() != host) return;
        if (observed != null) observed.unregisterOnSharedPreferenceChangeListener(listener);
        observed = null;
        watching = new WeakReference<>(null);
    }

    static void forget() { recent.reset(); }

    static void forget(long owner) {
        VentrySettingsActivity host = watching.get();
        if (host != null && host.userId == owner) unwatch(host);
        if (recent.last(owner) != null) forget();
    }

    private static final class Session {
        final long owner;
        final WeakReference<View> page;
        final int request;
        final byte[] bytes;
        boolean received;
        Session(VentrySettingsActivity host, int request, byte[] bytes) {
            this.owner = host.userId;
            this.page = new WeakReference<>(host.content);
            this.request = request;
            this.bytes = bytes;
        }
    }

    private VentryBackup() {}

    public static void render(VentrySettingsActivity host) {
        SharedPreferences p = VentrySettings.prefs(host.content.getContext(), host.userId);
        host.button(host.tr("Готовые профили", "Built-in profiles"), () -> profiles(host)).setTag("back-options");
        host.button(host.tr("Недавние изменения", "Recent changes"), () -> history(host)).setTag("back-recent");
        host.label(host.tr("В памяти остаются до восьми изменений настроек из копии. История очищается при смене аккаунта или перезапуске.",
                "The last eight portable settings changes stay in memory until account switch or restart."), false);
        int start = host.content.getChildCount();
        host.label(host.tr("Тема Studio, быстрые кнопки, закрепления, меню, медиа и производительность.",
                "Studio theme, shortcuts, pins, menus, media and performance."), false);
        host.button(host.tr("Сохранить в файл", "Save to file"), () -> pick(host, EXPORT));
        host.button(host.tr("Восстановить из файла", "Restore from file"), () -> pick(host, IMPORT));
        host.button(host.tr("Проверить копию без сохранения", "Test backup without saving"), () -> pick(host, VERIFY));
        host.label(host.tr("Файл не зашифрован. Храните его в надёжном месте и открывайте только свои копии.",
                "The file is unencrypted. Store it safely and open only your own backups."), false);
        host.fold(start, "back-files", host.tr("Экспорт и импорт", "Export and import"));
        start = host.content.getChildCount();
        host.label(host.tr("До трёх наборов с просмотром изменений перед применением.",
                "Up to three presets. Review changes before applying."), false);
        for (int i = 0; i < PRESETS; i++) {
            int slot = i;
            host.button((slot + 1) + "   " + (p.contains(COPY + slot)
                    ? title(host, p, slot) : host.tr("Сохранить текущие настройки", "Save current settings")),
                    () -> slot(host, p, slot));
        }
        host.fold(start, "back-presets", host.tr("Мои наборы", "My presets"));
        start = host.content.getChildCount();
        host.toggle(host.tr("Копировать раз в сутки", "Back up daily"), p.getBoolean(AUTO, false))
                .setOnCheckedChangeListener((box, on) -> {
                    if (!active(host)) return;
                    p.edit().putBoolean(AUTO, on).apply();
                    if (on) checkpoint(host.getCurrentAccount());
                    host.refreshV3();
                });
        host.label(host.tr("При сворачивании приложения сохраняются два последних разных набора на этом устройстве.",
                "When the app moves to the background, the two latest distinct snapshots are kept on this device."), false);
        for (int i = NEWEST; i <= OLDER; i++) {
            if (!p.contains(COPY + i)) continue;
            int slot = i;
            host.button(title(host, p, slot), () -> slot(host, p, slot));
        }
        host.fold(start, "back-auto", host.tr("Автокопии", "Automatic backups"));
        start = host.content.getChildCount();
        host.label(host.tr("Перед восстановлением или сбросом на устройстве сохраняется одна предыдущая конфигурация. Её можно вернуть даже после перезапуска.",
                "The last configuration is saved on this device before a restore or reset. You can recover it even after restarting."), false);
        if (p.contains(COPY + RECOVERY)) host.button(title(host,p,RECOVERY), () -> slot(host,p,RECOVERY));
        host.label(host.tr("Сброс настроек", "Reset settings"), true).setTag("back-reset");
        host.button(host.tr("Выбрать разделы для сброса", "Choose sections to reset"), () -> {
            if (!active(host) || pending.containsKey(host)) return;
            preview(host, new Session(host, RESET, null), VentryBackupData.defaults());
        });
        host.fold(start, "back-recovery", host.tr("Восстановление и сброс", "Restore and reset"));
        host.label(host.tr("Аккаунты, переписка, статистика, расписания и настройки приватности в копию не входят. Восстановление затронет только текущий аккаунт.",
                "Accounts, messages, usage data, schedules and privacy settings are excluded. Only this account will change."), false);
    }

    static void profiles(VentrySettingsActivity host) {
        if (!active(host)) return;
        Session session = new Session(host, LOCAL, null);
        String[] names = {host.tr("Баланс", "Balanced"), host.tr("Экономия заряда", "Battery saver"),
                host.tr("Плавная прокрутка", "Smooth scrolling")};
        int count = android.os.Build.VERSION.SDK_INT >= 35 ? 3 : 2;
        host.showDialog(new AlertDialog.Builder(host.getParentActivity())
                .setTitle(host.tr("Готовые профили", "Built-in profiles"))
                .setItems(java.util.Arrays.copyOf(names, count), (d, i) -> AndroidUtilities.runOnUIThread(() -> {
                    if (!owns(host,session) || i < 0 || i >= count) return;
                    try {
                        Map<String,Object> before = snapshot(host);
                        Map<String,Object> profile = VentryTuning.preset(i);
                        if (count < 3) profile.remove("v3HighRefresh");
                        VentryBackupData.Edit edit = new VentryBackupData.Edit(host.userId, before, profile,
                                EnumSet.allOf(VentryBackupData.Group.class));
                        Map<String,Object> delta = edit.checkedDelta(host.userId, before, false);
                        if (delta.isEmpty()) {
                            toast(host, host.tr("Профиль уже применён", "Profile already applied"));
                            return;
                        }
                        host.showDialog(new AlertDialog.Builder(host.getParentActivity())
                                .setTitle(names[i]).setMessage(summary(host, edit, delta))
                                .setPositiveButton(host.tr("Применить", "Apply"), (v,w) -> commit(host,session,edit,false))
                                .setNegativeButton(android.R.string.cancel,null).create());
                    } catch (RuntimeException invalid) {
                        toast(host, host.tr("Проверьте текущие настройки", "Check existing settings"));
                    }
                })).setNegativeButton(android.R.string.cancel,null).create());
    }

    private static String summary(VentrySettingsActivity host, VentryBackupData.Edit edit, Map<String,Object> changes) {
        ArrayList<VentryBackupData.Group> groups = new ArrayList<>();
        for (String key : changes.keySet()) {
            VentryBackupData.Group group = VentryBackupData.group(key);
            if (!groups.contains(group)) groups.add(group);
        }
        boolean[] show = new boolean[groups.size()];
        java.util.Arrays.fill(show, true);
        return comparison(host, edit.before, changes, groups, show);
    }

    private static void history(VentrySettingsActivity host) {
        if (!active(host)) return;
        Session page = new Session(host, LOCAL, null);
        VentryBackupData.Edit latest = recent.last(host.userId);
        StringBuilder text = new StringBuilder();
        for (VentryBackupData.Edit edit : recent.items(host.userId)) {
            if (text.length() > 0) text.append("\n\n");
            if (edit == latest) text.append(host.tr("Последнее изменение\n", "Last change\n"));
            text.append(summary(host, edit, VentryBackupData.differences(edit.before, edit.after, true)));
        }
        AlertDialog.Builder dialog = new AlertDialog.Builder(host.getParentActivity())
                .setTitle(host.tr("Недавние изменения","Recent changes"))
                .setMessage(latest == null ? host.tr("Изменений пока нет", "No changes yet") : text.toString())
                .setNegativeButton(host.tr("Закрыть", "Close"), null);
        if (latest != null) dialog.setPositiveButton(host.tr("Отменить последнее изменение", "Undo last change"),
                (v,i) -> commit(host,page,latest,true));
        host.showDialog(dialog.create());
    }

    /** At most two local, versioned snapshots, scoped to this owner. No service or wake lock. */
    public static void checkpoint(int account) {
        long user = Port120.owner(account);
        if (user <= 0 || ApplicationLoader.applicationContext == null || account != UserConfig.selectedAccount) return;
        try {
            SharedPreferences p = HiddenStore.prefs(ApplicationLoader.applicationContext, user);
            if (!p.getBoolean(AUTO, false)) return;
            long now = System.currentTimeMillis(), last = p.getLong(STAMP + NEWEST, 0);
            if (last > 0 && now >= last && now - last < DAILY) return;
            String data = new String(VentryBackupData.encode(p.getAll()), StandardCharsets.US_ASCII);
            String current = p.getString(COPY + NEWEST, null);
            if (data.equals(current) || user != Port120.owner(account)) return;
            SharedPreferences.Editor editor = p.edit();
            if (current != null) editor.putString(COPY + OLDER, current).putLong(STAMP + OLDER, last);
            editor.putString(COPY + NEWEST, data).putLong(STAMP + NEWEST, now).apply();
        } catch (RuntimeException invalid) {
            // Invalid or incomplete preferences must not replace the previous good snapshot.
        }
    }

    private static String title(VentrySettingsActivity host, SharedPreferences p, int slot) {
        Date date = new Date(p.getLong(STAMP + slot, 0));
        Context context = host.content.getContext();
        return (slot == RECOVERY ? host.tr("До изменения", "Before change") :
                p.getString(TITLE + slot, host.tr("Автокопия", "Automatic backup"))) + "  ·  "
                + android.text.format.DateFormat.getDateFormat(context).format(date) + "  "
                + android.text.format.DateFormat.getTimeFormat(context).format(date);
    }

    private static void slot(VentrySettingsActivity host, SharedPreferences p, int slot) {
        if (!active(host) || pending.containsKey(host)) return;
        String old = p.getString(COPY + slot, null);
        if (old == null) {
            if (slot < PRESETS) saveSlot(host, p, slot, null);
            return;
        }
        String apply = host.tr("Сравнить и применить", "Compare and apply");
        String erase = host.tr("Удалить копию", "Delete copy");
        String[] items = slot < PRESETS ? new String[]{apply, host.tr("Заменить текущими настройками", "Replace with current settings"), erase}
                : new String[]{apply, erase};
        host.showDialog(new AlertDialog.Builder(host.getParentActivity()).setTitle(title(host, p, slot))
                .setItems(items, (dialog, index) -> AndroidUtilities.runOnUIThread(() -> {
                    if (!active(host) || pending.containsKey(host) || !old.equals(p.getString(COPY + slot, null))) return;
                    if (index == 0) {
                        try {
                            Map<String,Object> values = VentryBackupData.decode(
                                    new ByteArrayInputStream(old.getBytes(StandardCharsets.US_ASCII)));
                            preview(host, new Session(host, LOCAL, null), values);
                        } catch (IOException bad) {
                            toast(host, host.tr("Копия повреждена", "The backup is damaged"));
                        }
                    } else if (index == items.length - 1) {
                        host.showDialog(new AlertDialog.Builder(host.getParentActivity())
                                .setTitle(host.tr("Удалить копию?", "Delete this copy?")).setMessage(title(host, p, slot))
                                .setNegativeButton(android.R.string.cancel, null)
                                .setPositiveButton(host.tr("Удалить", "Delete"), (d, action) -> {
                                    if (!active(host) || !old.equals(p.getString(COPY + slot, null))) return;
                                    p.edit().remove(COPY + slot).remove(TITLE + slot).remove(STAMP + slot).apply();
                                    host.refreshV3();
                                }).create());
                    } else saveSlot(host, p, slot, old);
                }))
                .setNegativeButton(android.R.string.cancel, null).create());
    }

    private static void saveSlot(VentrySettingsActivity host, SharedPreferences p, int slot, String old) {
        EditText name = new EditText(host.getParentActivity());
        name.setSingleLine(true);
        name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(32)});
        String fallback = host.tr("Набор ", "Preset ") + (slot + 1);
        name.setHint(fallback);
        name.setText(p.getString(TITLE + slot, ""));
        host.showDialog(new AlertDialog.Builder(host.getParentActivity())
                .setTitle(old == null ? host.tr("Новый набор", "New preset") : host.tr("Заменить набор?", "Replace preset?"))
                .setView(name).setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(old == null ? host.tr("Сохранить", "Save") : host.tr("Заменить", "Replace"), (d, w) -> {
                    if (!active(host) || pending.containsKey(host)
                            || !java.util.Objects.equals(old, p.getString(COPY + slot, null))) return;
                    String label = name.getText().toString().trim();
                    try {
                        String data = new String(VentryBackupData.encode(snapshot(host)), StandardCharsets.US_ASCII);
                        p.edit().putString(COPY + slot, data).putLong(STAMP + slot, System.currentTimeMillis())
                                .putString(TITLE + slot, label.isEmpty() ? fallback : label).apply();
                        host.refreshV3();
                    } catch (RuntimeException invalid) {
                        toast(host, host.tr("Не удалось сохранить набор", "Could not save preset"));
                    }
                }).create());
    }

    private static Map<String,Object> snapshot(VentrySettingsActivity host) {
        return VentryBackupData.snapshot(VentrySettings.prefs(host.content.getContext(), host.userId).getAll());
    }

    private static boolean active(VentrySettingsActivity host) {
        Activity activity = host.getParentActivity();
        return host.accountValid() && UserConfig.selectedAccount == host.getCurrentAccount() && host.content != null
                && activity != null && !activity.isFinishing() && !activity.isDestroyed() && !host.isPaused();
    }

    private static boolean current(VentrySettingsActivity host, Session session) {
        return pending.get(host) == session && session.owner == host.userId && session.page.get() == host.content && active(host);
    }

    public static void close(VentrySettingsActivity host) {
        pending.remove(host);
    }

    private static void toast(VentrySettingsActivity host, String message) {
        if (active(host)) Toast.makeText(host.getParentActivity(), message, Toast.LENGTH_SHORT).show();
    }

    private static void pick(VentrySettingsActivity host, int request) {
        if (!active(host)) return;
        Session running = pending.get(host);
        if (running != null && current(host, running)) {
            toast(host, host.tr("Операция уже выполняется", "Transfer already in progress"));
            return;
        }
        try {
            boolean save = request == EXPORT;
            Intent intent = new Intent(save ? Intent.ACTION_CREATE_DOCUMENT : Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .putExtra(Intent.EXTRA_LOCAL_ONLY, true)
                    .setType("text/plain");
            if (save) intent.putExtra(Intent.EXTRA_TITLE, "VentryGram-settings.txt");
            pending.put(host, new Session(host, request, save ? VentryBackupData.encode(snapshot(host)) : null));
            host.startActivityForResult(intent, request);
        } catch (RuntimeException e) {
            pending.remove(host);
            toast(host, host.tr("Не удалось открыть выбор файла", "Could not open document picker"));
        }
    }

    public static boolean result(VentrySettingsActivity host, int request, int code, Intent data) {
        if (request != EXPORT && request != IMPORT && request != VERIFY) return false;
        Session session = pending.get(host);
        if (session == null || request != session.request || session.received) return true;
        session.received = true;
        Activity activity = host.getParentActivity();
        Uri uri = data == null ? null : data.getData();
        if (activity == null || code != Activity.RESULT_OK || uri == null) {
            pending.remove(host);
            return true;
        }
        // Android can dispatch the result immediately before resuming the activity.
        activity.getWindow().getDecorView().post(() -> {
            if (!current(host, session)) {
                if (pending.get(host) == session) pending.remove(host);
                return;
            }
            Context context = activity.getApplicationContext();
            new Thread(() -> transfer(context, host, session, uri), "VentrySettingsIO").start();
        });
        return true;
    }

    private static void transfer(Context context, VentrySettingsActivity host, Session session, Uri uri) {
        try {
            if (!"content".equals(uri.getScheme()) || !DocumentsContract.isDocumentUri(context, uri)
                    || AndroidUtilities.isInternalUri(uri)) throw new IOException();
            Map<String,Object> values;
            if (session.request == EXPORT) {
                try (OutputStream out = context.getContentResolver().openOutputStream(uri, "wt")) {
                    if (out == null) throw new IOException();
                    out.write(session.bytes);
                }
                values = null;
            } else {
                try (InputStream input = context.getContentResolver().openInputStream(uri)) {
                    values = VentryBackupData.decode(input);
                }
            }
            AndroidUtilities.runOnUIThread(() -> finish(host,session,values,true));
        } catch (IOException | RuntimeException error) {
            AndroidUtilities.runOnUIThread(() -> finish(host,session,null,false));
        }
    }

    private static void finish(VentrySettingsActivity host, Session session, Map<String,Object> values, boolean success) {
        if (pending.get(host) != session) return;
        boolean valid = current(host, session);
        pending.remove(host);
        if (!valid) return;
        if (!success) {
            toast(host, session.request != EXPORT
                    ? host.tr("Файл недоступен или повреждён. Настройки не изменены.", "Invalid or inaccessible file. Settings unchanged.")
                    : host.tr("Не удалось записать файл", "Could not write file"));
            return;
        }
        if (session.request == EXPORT) {
            toast(host, host.tr("Копия сохранена", "Backup saved"));
            return;
        }
        preview(host, session, values);
    }

    private static boolean owns(VentrySettingsActivity host, Session session) {
        return active(host) && session.owner == host.userId && session.page.get() == host.content && !pending.containsKey(host);
    }

    private static void preview(VentrySettingsActivity host, Session session, Map<String,Object> values) {
        Map<String,Object> before, changes;
        try {
            before = snapshot(host);
            changes = VentryBackupData.differences(before, values, session.request == LOCAL || session.request == RESET);
        } catch (RuntimeException error) {
            toast(host, host.tr("Проверьте текущие настройки", "Check existing settings"));
            return;
        }
        if (changes.isEmpty()) {
            toast(host, session.request == RESET ? host.tr("Нет настроек для сброса", "No settings to reset")
                    : host.tr("Копия проверена. Настройки уже совпадают", "Backup verified. Settings already match"));
            return;
        }
        EnumMap<VentryBackupData.Group,Integer> groups = new EnumMap<>(VentryBackupData.Group.class);
        for (String key : changes.keySet()) {
            VentryBackupData.Group group = VentryBackupData.group(key);
            groups.put(group, groups.containsKey(group) ? groups.get(group) + 1 : 1);
        }
        ArrayList<VentryBackupData.Group> order = new ArrayList<>(groups.keySet());
        boolean[] selected = new boolean[order.size()];
        java.util.Arrays.fill(selected, session.request != RESET);
        String[] labels = new String[order.size()];
        for (int i = 0; i < order.size(); i++) labels[i] = groupName(host, order.get(i)) + "  ·  " + groups.get(order.get(i));
        if (session.request == VERIFY) {
            host.showDialog(new AlertDialog.Builder(host.getParentActivity())
                    .setTitle(host.tr("Копия проверена", "Backup verified"))
                    .setMessage(comparison(host, before, changes, order, selected))
                    .setPositiveButton(android.R.string.ok, null).create());
            return;
        }
        choose(host, session, before, changes, order, selected, labels);
    }

    private static void choose(VentrySettingsActivity host, Session session, Map<String,Object> before,
                               Map<String,Object> changes, ArrayList<VentryBackupData.Group> order,
                               boolean[] selected, String[] labels) {
        if (!owns(host, session)) return;
        host.showDialog(new AlertDialog.Builder(host.getParentActivity())
                .setTitle(session.request == RESET ? host.tr("Что сбросить?", "Choose what to reset")
                        : host.tr("Что восстановить?", "Choose what to restore"))
                .setMultiChoiceItems(labels, selected, (d, i, enabled) -> selected[i] = enabled)
                .setNegativeButton(android.R.string.cancel, null)
                .setNeutralButton(host.tr("Сравнить", "Compare"), (d, i) -> AndroidUtilities.runOnUIThread(() -> {
                    if (!owns(host, session)) return;
                    host.showDialog(new AlertDialog.Builder(host.getParentActivity())
                            .setTitle(host.tr("До и после", "Before and after"))
                            .setMessage(comparison(host, before, changes, order, selected))
                            .setPositiveButton(host.tr("К выбору", "Back to selection"), (v, index) ->
                                    AndroidUtilities.runOnUIThread(() -> choose(host, session, before, changes, order, selected, labels)))
                            .setNegativeButton(android.R.string.cancel, null).create());
                }))
                .setPositiveButton(session.request == RESET ? host.tr("Далее", "Next") : host.tr("Применить", "Apply"),
                        (dialog, which) -> {
                    if (!owns(host, session)) return;
                    EnumSet<VentryBackupData.Group> enabled = EnumSet.noneOf(VentryBackupData.Group.class);
                    for (int i = 0; i < order.size(); i++) if (selected[i]) enabled.add(order.get(i));
                    if (enabled.isEmpty()) {
                        toast(host, host.tr("Ничего не выбрано", "No sections selected"));
                        return;
                    }
                    VentryBackupData.Edit edit;
                    try {
                        edit = new VentryBackupData.Edit(host.userId, before, changes, enabled);
                    } catch (IllegalArgumentException invalid) {
                        toast(host, host.tr("Проверьте выбранные настройки", "Check the selected settings"));
                        return;
                    }
                    if (session.request != RESET) {
                        commit(host, session, edit, false);
                        return;
                    }
                    AndroidUtilities.runOnUIThread(() -> {
                        if (!owns(host, session)) return;
                        host.showDialog(new AlertDialog.Builder(host.getParentActivity())
                                .setTitle(host.tr("Сбросить выбранные настройки?", "Reset selected settings?"))
                                .setMessage(comparison(host, before, changes, order, selected))
                                .setNegativeButton(android.R.string.cancel, null)
                                .setPositiveButton(host.tr("Сбросить", "Reset"), (d, w) -> commit(host, session, edit, false))
                                .create());
                    });
                }).create());
    }

    private static void commit(VentrySettingsActivity host, Session session, VentryBackupData.Edit edit, boolean undo) {
        if (!owns(host, session) || (undo && recent.last(host.userId) != edit)) return;
        try {
            SharedPreferences p = VentrySettings.prefs(host.content.getContext(), host.userId);
            Map<String,Object> delta = edit.checkedDelta(host.userId, p.getAll(), undo);
            if (delta == null) {
                toast(host, host.tr("Настройки изменились. Операция отменена.", "Settings changed. Operation cancelled."));
                if (undo) {
                    forget();
                    host.refreshV3();
                }
                return;
            }
            if (delta.isEmpty()) return;
            SharedPreferences.Editor editor = p.edit();
            // One SharedPreferences transaction: a restore point cannot lag behind the imported values.
            if (!undo && !edit.before.isEmpty()) {
                String recovery = new String(VentryBackupData.encode(edit.before), StandardCharsets.US_ASCII);
                editor.putString(COPY + RECOVERY, recovery).putLong(STAMP + RECOVERY, System.currentTimeMillis());
            }
            for (Map.Entry<String,Object> item : delta.entrySet()) {
                Object value = item.getValue();
                if (value == null) editor.remove(item.getKey());
                else if (value instanceof Boolean b) editor.putBoolean(item.getKey(), b);
                else if (value instanceof Integer i) editor.putInt(item.getKey(), i);
                else editor.putString(item.getKey(), (String) value);
            }
            if (!owns(host, session)) return;
            restoring = true;
            try { editor.apply(); } finally { restoring = false; }
            if (undo) recent.undone(host.userId, edit);
            else {
                recent.open(host.userId, edit.before);
                recent.changed(host.userId, edit.after);
            }
        } catch (RuntimeException error) {
            toast(host, host.tr("Не удалось изменить настройки", "Could not change settings"));
            return;
        }
        toast(host, undo ? host.tr("Изменение отменено", "Change undone") : session.request == RESET
                ? host.tr("Выбранные настройки сброшены", "Selected settings reset")
                : host.tr("Настройки применены. Для части изменений нужен перезапуск.",
                        "Settings applied. Some changes take effect after restart."));
        VentryStyle.activate(host.getCurrentAccount());
        org.telegram.ui.ActionBar.Theme.refreshVentryStyleIfChanged();
        host.refreshV3();
        if (!undo && host.content != null && host.content.getParent() instanceof android.widget.ScrollView scroll) {
            scroll.post(() -> {
                if (active(host) && host.content.getParent() == scroll && recent.last(host.userId) != null) scroll.scrollTo(0, 0);
            });
        }
    }

    private static String comparison(VentrySettingsActivity host, Map<String,Object> before, Map<String,Object> changes,
                                     ArrayList<VentryBackupData.Group> order, boolean[] selected) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < order.size(); i++) {
            if (!selected[i]) continue;
            if (text.length() > 0) text.append("\n");
            text.append(groupName(host, order.get(i))).append("\n");
            for (Map.Entry<String,Object> entry : changes.entrySet()) {
                String key = entry.getKey();
                if (order.get(i) != VentryBackupData.group(key)) continue;
                text.append(label(host, key)).append("   ").append(format(host, key, before.get(key)))
                        .append(" → ").append(format(host, key, entry.getValue())).append("\n");
            }
        }
        return text.length() == 0 ? host.tr("Ничего не выбрано", "No sections selected") : text.toString().trim();
    }

    private static String groupName(VentrySettingsActivity host, VentryBackupData.Group group) {
        switch (group) {
            case STYLE: return host.tr("Оформление", "Appearance");
            case MENU: return host.tr("Меню", "Menus");
            case LAYOUT: return host.tr("Кнопки и разделы", "Shortcuts and sections");
            case SYSTEM: return host.tr("Производительность", "Performance");
            case MEDIA: return host.tr("Медиа", "Media");
            default: return host.tr("Чаты", "Chats");
        }
    }

    private static String format(VentrySettingsActivity host, String key, Object value) {
        if (value == null) return host.tr("по умолчанию", "default");
        if (value instanceof Boolean b) return b ? host.tr("вкл.", "on") : host.tr("выкл.", "off");
        if (value instanceof Integer i) {
            if ("v30Tap".equals(key) || "v30Swipe".equals(key)) return VentryChatActions.gestures(host.tr("ru","en").equals("ru"))[i];
            if ("v30Work.hold".equals(key)) return VentryChatActions.shortcuts(host.tr("ru","en").equals("ru"))[i];
            if ("studioInTint".equals(key) || "studioOutTint".equals(key) || "studioNavTint".equals(key))
                return i < 0 ? host.tr("как в теме", "theme default") : String.format(Locale.ROOT, "#%06X", i);
            if ("v33MenuPriority".equals(key)) return VentryPriority.label(host,i);
            if ("studioGlassMode".equals(key)) return i == 0 ? "Liquid Glass" :
                    i == 1 ? host.tr("Матовое", "Frosted") : host.tr("Сплошной фон", "Solid");
            if ("studioPreset".equals(key)) return VentryStudioData.NAMES[i - 1];
            if ("studioHex".equals(key)) return i < 0 ? host.tr("палитра", "palette") : String.format(Locale.ROOT, "#%06X", i);
            if ("studioOpacity".equals(key) || "studioMotion".equals(key)) return i + "%";
            if ("studioShape".equals(key)) return i == 0 ? host.tr("как карточки", "match cards")
                    : i == 1 ? host.tr("круг", "circle") : host.tr("квадрат", "square");
            if ("studioTabs".equals(key)) return i == 0 ? host.tr("с подписями", "labels")
                    : i == 1 ? host.tr("значки", "icons") : host.tr("подпись активной", "active label");
            if ("studioClock".equals(key)) return i == 0 ? host.tr("как в теме", "theme")
                    : i == 1 ? host.tr("акцент", "accent") : host.tr("контрастные", "high contrast");
            if ("studioTight".equals(key)) return i == 0 ? host.tr("компактная", "compact") : host.tr("плотная", "dense");
            if ("studioProfileMini".equals(key)) return i == 0 ? host.tr("выкл.", "off") : host.tr("вкл.", "on");
            if ("v3Accent".equals(key)) return host.tr("Индиго Ирис Ягода Янтарь Бирюза", "Indigo Iris Berry Amber Teal").split(" ")[i];
        }
        if (value instanceof String text) {
            StringBuilder result = new StringBuilder();
            for (String part : text.split(",")) {
                if (result.length() > 0) result.append(", ");
                result.append(section(host, part));
            }
            return result.toString();
        }
        return String.valueOf(value);
    }

    private static String label(VentrySettingsActivity host, String key) {
        switch (key) {
            case "alwaysZoomMediaToScreen": return host.tr("Открывать по размеру экрана", "Fit media to screen");
            case "archiveShortcut": return host.tr("Кнопка архива", "Archive shortcut");
            case "compactChatList": return host.tr("Компактные чаты", "Compact chat list");
            case "compactSettingsSections": return host.tr("Компактные настройки", "Compact settings");
            case "disableNewsFeed": return host.tr("Убрать ленту новостей и команды добавления каналов", "Hide the news feed and add-to-feed actions");
            case "disableReactionAnimations": return host.tr("Без анимации реакций", "Disable reaction animations");
            case "disableReactionNotifications": return host.tr("Скрыть индикаторы непросмотренных реакций", "Hide unread reaction indicators");
            case "expandMediaSendDialog": return host.tr("Предпросмотр отправки", "Sending preview");
            case "format_bold": return host.tr("В редакторе скрыть · Жирный", "Hide in editor · Bold");
            case "format_copy": return host.tr("В редакторе скрыть · Копировать", "Hide in editor · Copy");
            case "format_cut": return host.tr("В редакторе скрыть · Вырезать", "Hide in editor · Cut");
            case "format_date": return host.tr("В редакторе скрыть · Дата", "Hide in editor · Date");
            case "format_delete": return host.tr("В редакторе скрыть · Удалить выделенный текст", "Hide in editor · Delete selected text");
            case "format_italic": return host.tr("В редакторе скрыть · Курсив", "Hide in editor · Italic");
            case "format_link": return host.tr("В редакторе скрыть · Ссылка", "Hide in editor · Link");
            case "format_mono": return host.tr("В редакторе скрыть · Моноширинный", "Hide in editor · Monospace");
            case "format_paste": return host.tr("В редакторе скрыть · Вставить", "Hide in editor · Paste");
            case "format_quote": return host.tr("В редакторе скрыть · Цитата", "Hide in editor · Quote");
            case "format_redo": return host.tr("В редакторе скрыть · Повторить", "Hide in editor · Redo");
            case "format_regular": return host.tr("В редакторе скрыть · Очистить форматирование", "Hide in editor · Clear formatting");
            case "format_selectAll": return host.tr("В редакторе скрыть · Выделить всё", "Hide in editor · Select all");
            case "format_spoiler": return host.tr("В редакторе скрыть · Спойлер", "Hide in editor · Spoiler");
            case "format_strike": return host.tr("В редакторе скрыть · Зачёркнутый", "Hide in editor · Strike");
            case "format_underline": return host.tr("В редакторе скрыть · Подчёркнутый", "Hide in editor · Underline");
            case "format_undo": return host.tr("В редакторе скрыть · Отменить", "Hide in editor · Undo");
            case "fullscreenMediaSelection": return host.tr("Выбор в просмотрщике", "Fullscreen selection");
            case "ghostShortcut": return host.tr("Кнопка невидимки", "Ghost shortcut");
            case "gridDivider": return host.tr("Разделители", "Dividers");
            case "gridTyping": return host.tr("Показывать набор текста", "Typing indicators");
            case "hideMenuBlock": return host.tr("Скрыть · Заблокировать", "Hide · Block");
            case "hideMenuBoost": return host.tr("Скрыть · Поддержать группу или канал", "Hide · Boost group or channel");
            case "hideMenuClear": return host.tr("Скрыть · Очистить историю", "Hide · Clear history");
            case "hideMenuDelete": return host.tr("Скрыть · Удалить чат или выйти", "Hide · Delete chat or leave");
            case "hideMenuDirect": return host.tr("Скрыть · Личные сообщения канала", "Hide · Channel direct messages");
            case "hideMenuFolder": return host.tr("Скрыть · Добавить в папку", "Hide · Add to folder");
            case "hideMenuListClear": return host.tr("Скрыть · Очистить историю или кеш", "Hide · Clear history or cache");
            case "hideMenuRead": return host.tr("Скрыть · Отметить прочитанным или непрочитанным", "Hide · Mark as read or unread");
            case "hideMenuReport": return host.tr("Скрыть · Жалоба", "Hide · Report");
            case "hideMenuSearch": return host.tr("Скрыть · Поиск", "Hide · Search");
            case "hideMenuStories": return host.tr("Скрыть · Архив историй", "Hide · Story archive");
            case "hideMenuTodo": return host.tr("Скрыть · Создать список задач во вложениях", "Hide · Create checklist in attachments");
            case "hideSelectionCopy": return host.tr("При выделении скрыть · Копировать", "Hide on selection · Copy");
            case "hideSelectionDelete": return host.tr("При выделении скрыть · Удалить", "Hide on selection · Delete");
            case "hideSelectionEdit": return host.tr("При выделении скрыть · Редактировать", "Hide on selection · Edit");
            case "hideSelectionSave": return host.tr("При выделении скрыть · Сохранить", "Hide on selection · Save");
            case "hideSelectionShare": return host.tr("При выделении скрыть · Поделиться", "Hide on selection · Share");
            case "hideSelectionStar": return host.tr("При выделении скрыть · Добавить в избранное", "Hide on selection · Add to favorites");
            case "increaseMessageSelectLimit": return host.tr("Выделение до 1000 сообщений", "Select up to 1000 messages");
            case "menuHide1": return host.tr("Скрыть · Удалить", "Hide · Delete");
            case "menuHide10": return host.tr("Скрыть · Сохранить в загрузки или музыку", "Hide · Save to downloads or music");
            case "menuHide12": return host.tr("Скрыть · Редактировать", "Hide · Edit");
            case "menuHide13": return host.tr("Скрыть · Закрепить", "Hide · Pin");
            case "menuHide14": return host.tr("Скрыть · Открепить", "Hide · Unpin");
            case "menuHide19012": return host.tr("Скрыть · Переслать без автора", "Hide · Forward without author");
            case "menuHide19013": return host.tr("Скрыть · Конвертер валют", "Hide · Currency converter");
            case "menuHide19014": return host.tr("Скрыть · Поиск по автору", "Hide · Search by author");
            case "menuHide19122": return host.tr("Скрыть · Ответить лично", "Hide · Reply privately");
            case "menuHide19123": return host.tr("Скрыть · Выделить сообщение", "Hide · Select message");
            case "menuHide2": return host.tr("Скрыть · Переслать", "Hide · Forward");
            case "menuHide22": return host.tr("Скрыть · Копировать ссылку на сообщение", "Hide · Copy message link");
            case "menuHide23": return host.tr("Скрыть · Пожаловаться", "Hide · Report");
            case "menuHide27": return host.tr("Скрыть · Просмотреть ответы или ветку", "Hide · View replies or thread");
            case "menuHide3": return host.tr("Скрыть · Копировать", "Hide · Copy");
            case "menuHide32": return host.tr("Скрыть · Показать в теме", "Hide · View in topic");
            case "menuHide4": return host.tr("Скрыть · Сохранить в галерею", "Hide · Save to gallery");
            case "menuHide6": return host.tr("Скрыть · Поделиться", "Hide · Share");
            case "menuHide7": return host.tr("Скрыть · Сохранить медиа в галерею", "Hide · Save media to gallery");
            case "menuHide8": return host.tr("Скрыть · Ответить", "Hide · Reply");
            case "nativeCalls": return host.tr("Звонки", "Calls");
            case "nativeContacts": return host.tr("Контакты", "Contacts");
            case "nativeNewGroup": return host.tr("Создать группу", "New group");
            case "nativeNight": return host.tr("Ночной режим", "Night mode");
            case "nativeSaved": return host.tr("Избранное", "Saved Messages");
            case "nativeWallet": return host.tr("Кошелёк", "Wallet");
            case "newChannel": return host.tr("Создать канал", "New channel");
            case "panelAddAccount": return host.tr("Добавить аккаунт", "Add account");
            case "panelProfile": return host.tr("Мой профиль", "My profile");
            case "panelProxy": return host.tr("Прокси", "Proxy");
            case "panelSettings": return host.tr("Настройки", "Settings");
            case "pinnedSettingsSections": return host.tr("Закреплённые разделы", "Pinned sections");
            case "promoteFormattingMenu": return host.tr("Форматирование в начале меню", "Formatting at the top");
            case "quickSwitch": return host.tr("Смена аккаунта", "Switch accounts");
            case "sendMediaHighQuality": return host.tr("Медиа в HD", "HD media");
            case "showAdminLogButtonInTopBar": return host.tr("Журнал действий в шапке чата", "Admin log in chat header");
            case "showChannelForwards": return host.tr("Число пересылок на постах", "Show forward counts on posts");
            case "showExactTime": return host.tr("Время с секундами", "Exact message time");
            case "showMediaResolution": return host.tr("Разрешение медиа", "Media resolution");
            case "showUnreadFilterButton": return host.tr("Фильтр непрочитанных", "Unread filter");
            case "streamerShortcut": return host.tr("Кнопка стримера", "Streamer shortcut");
            case "v30Tap": return host.tr("Двойное касание", "Double tap");
            case "v30Swipe": return host.tr("Свайп для ответа", "Reply swipe");
            case "v30Work.hold": return host.tr("Команда при удержании", "Long-press shortcut");
            case "studioInTint": return host.tr("Фон входящих", "Incoming background");
            case "studioOutTint": return host.tr("Фон исходящих", "Outgoing background");
            case "studioNavTint": return host.tr("Цвет панели", "Bar color");
            case "studioRowGap": return host.tr("Интервал чатов", "Chat spacing");
            case "studioPreviewSize": return host.tr("Текст превью", "Preview text");
            case "studioNavOrder": return host.tr("Порядок вкладок", "Tab order");
            case "studioNavIcons": return host.tr("Значки панели", "Tab icons");
            case "studioAvatar": return host.tr("Размер аватара", "Avatar size");
            case "studioClock": return host.tr("Время и галочки", "Time and ticks");
            case "studioHex": return host.tr("Свой цвет", "Custom colour");
            case "studioInBubble": return host.tr("Скругление входящих", "Incoming message radius");
            case "studioMotion": return host.tr("Длительность анимаций", "Motion duration");
            case "studioOpacity": return host.tr("Непрозрачность", "Opacity");
            case "studioOutBubble": return host.tr("Скругление исходящих", "Outgoing message radius");
            case "studioPreset": return host.tr("Тема", "Theme");
            case "studioProfileMini": return host.tr("Компактный профиль", "Compact profile");
            case "studioRadius": return host.tr("Скругление", "Corner radius");
            case "studioShape": return host.tr("Форма аватара", "Avatar shape");
            case "studioSpacing": return host.tr("Интервал сообщений", "Message spacing");
            case "studioTabs": return host.tr("Нижняя панель", "Tab bar");
            case "studioTight": return host.tr("Плотность списка", "List density");
            case "v21Shortcuts": return host.tr("Быстрые кнопки", "Shortcuts");
            case "v21UnreadMark": return host.tr("Полоска у непрочитанных чатов", "Mark unread chats at the edge");
            case "v33MenuPriority": return host.tr("Первое действие", "First action");
            case "studioGlassMode": return host.tr("Стиль стекла", "Glass style");
            case "v30DownloadWifi": return host.tr("Загрузка по Wi-Fi или кабелю", "Wi-Fi or Ethernet downloads");
            case "v3Accent": return host.tr("Акцент", "Accent");
            case "v3Amoled": return host.tr("Чёрный фон AMOLED", "AMOLED black");
            case "v3AutoPower": return host.tr("Энергосбережение", "Power saving");
            case "v3ChatStyle": return host.tr("Стиль списка чатов", "Chat list style");
            case "v3CleanArchive": return host.tr("Убрать архив из панели", "Remove archive shortcut");
            case "v3CleanCompose": return host.tr("Скрыть кнопку нового чата", "Hide new chat button");
            case "v3CleanSearch": return host.tr("Скрыть подсказки поиска", "Hide search hints");
            case "v3CleanStories": return host.tr("Скрыть истории", "Hide stories");
            case "v3Glass": return host.tr("Матовое стекло", "Frosted glass");
            case "v3Haptics": return host.tr("Тактильный отклик", "Haptic feedback");
            case "v3HighRefresh": return host.tr("Высокая частота прокрутки", "High refresh rate");
            case "v3Lite": return host.tr("Облегчённый режим", "Lite mode");
            case "v3Motion": return host.tr("Анимация значков", "Animate icons");
            case "v3ProfileStyle": return host.tr("Стиль профиля", "Profile style");
            case "videoVolumeWheel": return host.tr("Громкость колесом мыши", "Volume with mouse wheel");
            default: return host.tr("Параметр", "Option");
        }
    }
    private static String section(VentrySettingsActivity host, String key) {
        switch (key) {
            case "FEED": return host.tr("Лента", "Feed");
            case "FEEDS": return host.tr("Ленты и папки", "Feeds and folders");
            case "FIND": return host.tr("Поиск и очистка", "Search and cleanup");
            case "MENU": return host.tr("Меню и жесты", "Menus and gestures");
            case "TRANSLATE": return host.tr("Перевод", "Translation");
            case "ABOUT": return host.tr("О клиенте", "About VentryGram");
            case "ACTIONS": return host.tr("Действия", "Actions");
            case "APPEARANCE": return host.tr("Внешний вид", "Appearance");
            case "BACKUP": return host.tr("Копии и профили", "Backups and profiles");
            case "CLEAN": return host.tr("Элементы интерфейса", "Interface elements");
            case "CONTEXT": return host.tr("Контекстное меню", "Context menu");
            case "CONTROL": return host.tr("Ventry Control", "Ventry Control");
            case "DESIGN": return host.tr("Стиль VentryGram", "VentryGram style");
            case "DIAGNOSTICS": return host.tr("Диагностика", "Diagnostics");
            case "DOWNLOADS": return host.tr("Загрузки", "Downloads");
            case "FAVORITES": return host.tr("Любимые чаты и каналы", "Favorite chats and channels");
            case "FOCUS": return host.tr("Ventry Focus", "Ventry Focus");
            case "GHOST": return host.tr("Режим невидимки", "Ghost mode");
            case "HIDDEN_DIALOGS": return host.tr("Скрытие пользователей", "Hidden users");
            case "INSIGHTS": return host.tr("Ventry Insights", "Ventry Insights");
            case "LIVE": return host.tr("Живые обои", "Live wallpapers");
            case "MEDIA": return host.tr("Медиа", "Media");
            case "MESSAGES": return host.tr("Сообщения", "Messages");
            case "MODERATION": return host.tr("Модерация", "Moderation");
            case "NOTICES": return host.tr("Уведомления", "Notifications");
            case "PERFORMANCE": return host.tr("Производительность", "Performance");
            case "PRIVACY": return host.tr("Безопасность", "Security");
            case "PROFILE": return host.tr("Профиль", "Profile");
            case "PROFILES": return host.tr("Режимы и таймер", "Modes and timer");
            case "RECENT": return host.tr("Прочитанные посты", "Recently read posts");
            case "SIDE": return host.tr("Боковое меню", "Side menu");
            case "STREAMER": return host.tr("Режим стримера", "Streamer mode");
            case "STUDIO": return host.tr("Ventry Studio", "Ventry Studio");
            case "SUPPORT": return host.tr("Поддержка", "Support");
            case "TOOLS": return host.tr("Поиск по чатам и каналам", "Search chats and channels");
            case "UPDATES": return host.tr("Обновления", "Updates");
            case "VAULT": return host.tr("Ventry Vault", "Ventry Vault");
            case "WORKSPACE": return host.tr("Инструменты чата", "Chat tools");
            default: return host.tr("Параметр", "Option");
        }
    }
}
