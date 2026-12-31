// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.makugram;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.view.View;
import android.widget.Toast;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.ref.WeakReference;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.WeakHashMap;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.UserConfig;

/** Account-scoped SAF transfer. The picker receives no file data, paths or account identifiers. */
public final class VentryBackup {
    private static final int EXPORT = 21824, IMPORT = 21825;
    // Access only on the main thread. An operation is bound to the exact page that started it.
    private static final WeakHashMap<MakuSettingsActivity, Session> pending = new WeakHashMap<>();
    private static final class Session {
        final long owner;
        final WeakReference<View> page;
        final int request;
        final byte[] bytes;
        boolean received;
        Session(MakuSettingsActivity host, int request, byte[] bytes) {
            this.owner = host.userId;
            this.page = new WeakReference<>(host.content);
            this.request = request;
            this.bytes = bytes;
        }
    }

    private VentryBackup() {}

    public static void render(MakuSettingsActivity host) {
        host.label(host.tr("Что сохраняется", "What gets saved"), true);
        host.label(host.tr("Тема Studio, быстрые кнопки, закреплённые разделы, настройки меню, медиа и производительности.",
                "Studio theme, shortcuts, pinned sections, menus, media and performance settings."), false);
        host.button(host.tr("Сохранить в файл", "Save to file"), () -> pick(host, EXPORT));
        host.button(host.tr("Восстановить из файла", "Restore from file"), () -> pick(host, IMPORT));
        host.label(host.tr("Приватность", "Privacy"), true);
        host.label(host.tr("Аккаунты, переписка и настройки приватности в копию не входят. Восстановление затронет только текущий аккаунт.",
                "Accounts, messages and privacy settings are excluded. Only this account will change."), false);
        host.label(host.tr("Файл не зашифрован. Храните его в надёжном месте и открывайте только свои копии.",
                "The file is unencrypted. Store it safely and open only your own backups."), false);
        host.button(host.tr("Проверить копию без сохранения", "Test backup without saving"), () -> {
            if (!active(host)) return;
            try {
                Map<String,Object> values = snapshot(host);
                byte[] bytes = VentryBackupData.encode(values);
                if (!VentryBackupData.decode(new ByteArrayInputStream(bytes)).equals(values)) throw new IOException();
                toast(host, host.tr("Проверено настроек: ", "Settings verified: ") + values.size());
            } catch (IOException | RuntimeException e) {
                toast(host, host.tr("Не удалось создать копию", "Could not create backup"));
            }
        });
    }

    private static Map<String,Object> snapshot(MakuSettingsActivity host) {
        return VentryBackupData.snapshot(MakuSettings.prefs(host.content.getContext(), host.userId).getAll());
    }

    private static boolean active(MakuSettingsActivity host) {
        Activity activity = host.getParentActivity();
        return host.accountValid() && UserConfig.selectedAccount == host.getCurrentAccount() && host.content != null
                && activity != null && !activity.isFinishing() && !activity.isDestroyed() && !host.isPaused();
    }

    private static boolean current(MakuSettingsActivity host, Session session) {
        return pending.get(host) == session && session.owner == host.userId && session.page.get() == host.content && active(host);
    }

    public static void close(MakuSettingsActivity host) {
        pending.remove(host);
    }

    private static void toast(MakuSettingsActivity host, String message) {
        if (active(host)) Toast.makeText(host.getParentActivity(), message, Toast.LENGTH_SHORT).show();
    }

    private static void pick(MakuSettingsActivity host, int request) {
        if (!active(host)) return;
        Session previous = pending.get(host);
        if (previous != null && current(host, previous)) {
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
            close(host);
            toast(host, host.tr("Не удалось открыть выбор файла", "Could not open document picker"));
        }
    }

    public static boolean result(MakuSettingsActivity host, int request, int code, Intent data) {
        if (request != EXPORT && request != IMPORT) return false;
        Session session = pending.get(host);
        if (session == null || request != session.request || session.received) return true;
        session.received = true;
        Activity activity = host.getParentActivity();
        Uri uri = data == null ? null : data.getData();
        if (activity == null || code != Activity.RESULT_OK || uri == null) {
            close(host);
            return true;
        }
        // Android can dispatch the result immediately before resuming the activity.
        activity.getWindow().getDecorView().post(() -> {
            if (!current(host, session)) {
                if (pending.get(host) == session) close(host);
                return;
            }
            Context context = activity.getApplicationContext();
            new Thread(() -> transfer(context, host, session, uri), "VentrySettingsIO").start();
        });
        return true;
    }

    private static void transfer(Context context, MakuSettingsActivity host, Session session, Uri uri) {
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

    private static void finish(MakuSettingsActivity host, Session session, Map<String,Object> values, boolean success) {
        if (pending.get(host) != session) return;
        boolean valid = current(host, session);
        close(host);
        if (!valid) return;
        if (!success) {
            toast(host, session.request == IMPORT
                    ? host.tr("Файл недоступен или повреждён. Настройки не изменены.", "Invalid or inaccessible file. Settings unchanged.")
                    : host.tr("Не удалось записать файл", "Could not write file"));
            return;
        }
        if (session.request == EXPORT) {
            toast(host, host.tr("Копия сохранена", "Backup saved"));
            return;
        }
        Map<String,Object> before;
        try {
            before = snapshot(host);
        } catch (RuntimeException error) {
            toast(host, host.tr("Проверьте текущие настройки", "Check existing settings"));
            return;
        }
        Map<String,Object> changes = new LinkedHashMap<>();
        for (Map.Entry<String,Object> item : values.entrySet()) {
            if (!item.getValue().equals(before.get(item.getKey()))) changes.put(item.getKey(), item.getValue());
        }
        if (changes.isEmpty()) {
            toast(host, host.tr("Настройки уже совпадают", "Settings already match"));
            return;
        }
        String theme = "";
        if (values.get("studioPreset") instanceof Integer preset) {
            theme = host.tr("Тема Studio · ", "Studio theme · ") + VentryStudioData.NAMES[preset - 1] + "\n\n";
        }
        host.showDialog(new AlertDialog.Builder(host.getParentActivity())
                .setTitle(host.tr("Восстановить настройки?", "Restore settings?"))
                .setMessage(theme + host.tr("Количество изменений · ", "Changes · ") + changes.size()
                        + host.tr(". Остальные настройки останутся прежними. Некоторые изменения применятся после перезапуска.",
                        ". All other settings will stay the same. Some changes take effect after restart."))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(host.tr("Восстановить", "Restore"), (dialog, which) -> {
                    if (!active(host) || session.owner != host.userId || session.page.get() != host.content
                            || pending.containsKey(host)) return;
                    try {
                        if (!before.equals(snapshot(host))) {
                            toast(host, host.tr("Настройки изменились. Откройте копию ещё раз.", "Settings changed. Reopen the backup."));
                            return;
                        }
                        SharedPreferences.Editor editor = MakuSettings.prefs(host.content.getContext(), host.userId).edit();
                        for (Map.Entry<String,Object> item : changes.entrySet()) {
                            Object value = item.getValue();
                            if (value instanceof Boolean b) editor.putBoolean(item.getKey(), b);
                            else if (value instanceof Integer i) editor.putInt(item.getKey(), i);
                            else editor.putString(item.getKey(), (String) value);
                        }
                        editor.apply();
                    } catch (RuntimeException error) {
                        toast(host, host.tr("Не удалось применить копию", "Could not apply backup"));
                        return;
                    }
                    toast(host, host.tr("Настройки восстановлены", "Settings restored"));
                    VentryStyle.activate(host.getCurrentAccount());
                    org.telegram.ui.ActionBar.Theme.refreshVentryStyleIfChanged();
                    host.refreshV3();
                }).create());
    }
}
