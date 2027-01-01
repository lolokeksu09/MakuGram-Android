// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.makugram;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Build;
import android.text.TextUtils;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.Toast;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;

/** Reports are composed on this device. No account data, logs, attachments or network request. */
final class VentrySupport {
    private VentrySupport() {}

    static void render(MakuSettingsActivity page) {
        page.label(page.tr("Обратная связь", "Feedback"), true);
        page.label(page.tr("Опишите, что произошло и как это повторить. Не добавляйте имена, переписку и коды входа.",
                "Describe what happened and how to reproduce it. Keep names, messages and sign-in codes out of reports."), false);
        EditText steps = page.field(page.tr("Действия и результат", "Steps and result"), "", 1500);
        steps.setTag("support-text");
        steps.setSaveEnabled(false);
        page.track(steps);
        CheckBox diagnostics = page.toggle(page.tr("Добавить версию Android и приложения",
                "Include Android and app versions"), false);
        diagnostics.setTag("support-versions");
        CheckBox environment = page.toggle(page.tr("Добавить состояние подключения и режим производительности",
                "Include connection and performance mode"), false);
        environment.setTag("support-runtime");
        environment.setSaveEnabled(false);
        diagnostics.setSaveEnabled(false);
        page.action(R.drawable.msg_discussion, page.tr("Просмотреть отчёт", "Preview report"), () -> {
            if (!live(page, steps)) return;
            if (TextUtils.isEmpty(steps.getText().toString().trim())) {
                steps.setError(page.tr("Добавьте описание", "Add a description"));
                return;
            }
            String body = steps.getText().toString().trim();
            if (diagnostics.isChecked()) body += "\n\nVentryGram " + VentryRelease.VERSION
                    + " · Android API " + Build.VERSION.SDK_INT;
            if (environment.isChecked()) {
                boolean connected = org.telegram.tgnet.ConnectionsManager.getInstance(page.getCurrentAccount())
                        .getConnectionState() == org.telegram.tgnet.ConnectionsManager.ConnectionStateConnected;
                boolean lite = VentryTools.lite(page.getCurrentAccount());
                body += "\n\n" + page.tr("Соединение с Telegram · ", "Telegram connection · ")
                        + (connected ? page.tr("подключено", "connected") : page.tr("нет соединения", "not connected"))
                        + "\n" + page.tr("Режим · ", "Mode · ")
                        + (lite ? page.tr("облегчённый", "lite") : page.tr("обычный", "standard"));
            }
            final String preview = body;
            page.showDialog(new AlertDialog.Builder(page.getParentActivity())
                    .setTitle(page.tr("Проверьте текст перед копированием", "Review before copying"))
                    .setMessage(preview)
                    .setNegativeButton(page.tr("Изменить", "Edit"), null)
                    .setPositiveButton(page.tr("Скопировать", "Copy"), (dialog, which) -> {
                        if (!live(page, steps)) return;
                        ClipboardManager clipboard = (ClipboardManager) steps.getContext().getSystemService(Context.CLIPBOARD_SERVICE);
                        if (clipboard == null) return;
                        try {
                            clipboard.setPrimaryClip(ClipData.newPlainText("VentryGram", preview));
                            page.track(steps);
                            Toast.makeText(steps.getContext(), page.tr("Скопировано. Отчёт не отправлен.",
                                    "Copied. Your report hasn't been sent."), Toast.LENGTH_SHORT).show();
                        } catch (SecurityException unavailable) {
                            Toast.makeText(steps.getContext(), page.tr("Буфер обмена недоступен", "Clipboard unavailable"),
                                    Toast.LENGTH_SHORT).show();
                        }
                    }).create());
        }).setTag("support-preview");
        page.label(page.tr("Проверьте текст перед публикацией. Отчёт увидят участники репозитория.",
                "Review the text before posting. People with repository access can read your report."), false);
        page.action(R.drawable.msg_openin, page.tr("Открыть GitHub Issues", "Open GitHub Issues"), page::openIssues);
        page.label(page.tr("Ограничения", "Known limitations"), true);
        page.label(page.tr("Активность на другом устройстве может быть видна. Vault действует только в этом приложении. Для обновлений с 4PDA выберите скачанный APK.",
                "Activity from other devices may be visible. Vault only applies in this app. For 4PDA updates, select the downloaded APK."), false);
    }

    static void recentHistory(MakuSettingsActivity page) {
        page.label(page.tr("3.6 · Приватность и стабильность", "3.6 · Privacy and stability"), true).setTag("v36-version");
        page.label(page.tr("Исправлены история чтения, поиск настроек и разбор сумм. Напоминания привязаны к аккаунту. В уведомлениях можно проверить фоновое соединение Telegram. Для карт больше не нужны сервисы Google.",
                "Fixed reading history, settings search and amount detection. Reminders belong to one account. Check the Telegram background connection in Notifications. Maps no longer require Google Play services."), false);
        page.label(page.tr("3.5 · Профили и цвета чатов", "3.5 · Profiles and chat colors"), true).setTag("v35-version");
        page.label(page.tr("В «Копиях и профилях» можно выбрать готовый профиль и отменить недавние изменения. В «Производительности» есть проверка конфликтов. В Studio для каждого чата можно раздельно настроить цвета входящих и исходящих сообщений.",
                "Choose a preset or undo recent changes in Backups and profiles. Check for conflicts in Performance. Studio can now set incoming and outgoing colors separately for each chat."), false);
        page.label(page.tr("3.4 · Настройки", "3.4 · Settings"), true).setTag("v34-version");
        page.label(page.tr("Пять групп вместо семи. Оформление собрано в Studio. Поиск показывает путь и понимает старые названия. Валюты и правила спама сохраняются независимо.",
                "Settings now have five groups. Appearance is in Studio. Search shows paths and recognizes earlier names. Currencies and spam rules save independently."), false);
        page.label(page.tr("3.3 · Ленты и инструменты чата", "3.3 · Feeds and chat tools"), true).setTag("v33-version");
        page.label(page.tr("Разделите каналы по темам и включите автоперевод в доступных чатах. В личном чате можно посмотреть статистику загруженных сообщений.",
                "Group channels by topic, enable automatic translation in eligible chats and see local statistics for loaded messages in a private conversation."), false);
        page.label(page.tr("В Studio меняйте оформление сообщений и стекло панели. Выбирайте первую команду в меню. В загрузках можно подобрать лимит кеша, а при восстановлении настроек сохраняется предыдущий набор.",
                "Edit message appearance and the tab bar finish in Studio. Pick the first menu action and a cache limit. A restore point is saved before settings change during recovery."), false);
        page.label(page.tr("3.2 · Лента каналов", "3.2 · Channel feed"), true).setTag("v32-version");
        page.label(page.tr("Соберите публикации из выбранных каналов в одной ленте. Находите фото, видео и документы по размеру и дате. Перевод можно читать прямо под сообщением.",
                "Read selected channels in a single feed. Find photos, videos and files by size and date. Read translations below the original message."), false);
        page.label(page.tr("Настройте порядок вкладок, жесты и папки по активности. В Ghost появились отдельные правила для чатов, в Vault можно добавить PIN.",
                "Reorder tabs, choose gestures and filter folders by activity. Ghost has per-chat rules, and Vault can require an extra PIN."), false);
        page.label(page.tr("3.1 · Свои цвета и быстрые действия", "3.1 · Colors and shortcuts"), true);
        page.label(page.tr("В Studio выбирайте цвета сообщений и вкладок, размер превью и расстояние между чатами. В инструментах чатов появились фильтры по дате и типу, управление каналами и выбор команды при удержании. В загрузках можно ограничить скорость.",
                "Choose bubble and tab colors, preview size and row spacing in Studio. Chat tools now include date and type filters, channel management and a long-press action. Downloads support a speed limit."), false);
    }

    static void history(MakuSettingsActivity page) {
        page.label(page.tr("История версий", "Version history"), true).setTag("support-history");
        recentHistory(page);
        page.label(page.tr("3.0.4 · Читаемость", "3.0.4 · Readability"), true);
        page.label(page.tr("В компактном списке снова видны последние сообщения. В ночном режиме AMOLED исправлены цвета постов и панелей. Обновлены конвертер валют и списки исключений.",
                "Restored message previews in compact lists. Fixed post and panel colors in AMOLED night mode. Updated currency conversion and privacy exceptions."), false);
        page.label(page.tr("3.0 · Чаты и оформление", "3.0 · Chats and design"), true);
        page.label(page.tr("Умные папки, шаблоны, закладки и жесты. Предпросмотр профиля и собственный цвет темы. Группы настроек и восстановление по разделам.",
                "Smart folders, replies, bookmarks and gestures. Profile preview and custom accent. Settings groups and selective restore."), false);
        page.label(page.tr("2.1 · Персонализация", "2.1 · Personalization"), true);
        page.label(page.tr("Быстрые кнопки, расписание по дням недели и графики активности.",
                "Custom shortcuts, weekly schedules and activity charts."), false);
        page.label(page.tr("2.0 · Инструменты", "2.0 · Tools"), true);
        page.label("Control, Studio, Focus, Vault, Insights.", false);
        page.label(page.tr("1.0 · Первый выпуск", "1.0 · First release"), true);
        page.label(page.tr("Оформление чатов, профиля и установка обновлений из файла.",
                "Chat and profile styling, updates from local APK files."), false);
    }

    private static boolean live(MakuSettingsActivity page, EditText steps) {
        return page.content != null && steps.getParent() == page.content && page.accountValid()
                && page.getCurrentAccount() == UserConfig.selectedAccount && !page.isPaused() && page.getParentActivity() != null;
    }
}
