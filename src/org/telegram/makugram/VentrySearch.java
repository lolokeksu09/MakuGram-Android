/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

import java.util.ArrayList;
import java.util.List;

/** Local, bilingual setting labels only. No account or view references. */
final class VentrySearch {
    private VentrySearch() {}

    private static final class Entry {
        final String page, ru, en, label, category;

        Entry(String page, String ru, String en) {
            this.page = page;
            this.ru = ru;
            this.en = en;
            label = SettingsCategorySearch.normalize(ru + " " + en);
            category = SettingsCategorySearch.normalize(SettingsCategorySearch.aliases(page));
        }
    }

    private static final Entry[] INDEX = {
        new Entry("GHOST", "Полная невидимка", "Full ghost mode"),
        new Entry("GHOST", "Не передавать статус «В сети»", "Hide online status"),
        new Entry("GHOST", "Скрывать прочтение и прослушивание", "Hide read and played receipts"),
        new Entry("GHOST", "Скрывать просмотры историй", "Hide story views"),
        new Entry("GHOST", "Скрывать набор, запись и загрузку", "Hide typing, recording and uploads"),
        new Entry("GHOST", "Скрывать только набор текста", "Hide typing only"),
        new Entry("GHOST", "Переключатель невидимки в боковом меню", "Ghost mode shortcut in side menu"),
        new Entry("DESIGN", "Чёрный фон AMOLED", "AMOLED black"),
        new Entry("DESIGN", "Матовое стекло", "Frosted glass"),
        new Entry("DESIGN", "Анимация значков", "Animate icons"),
        new Entry("DESIGN", "Тактильный отклик", "Haptic feedback"),
        new Entry("DESIGN", "Стиль списка чатов", "Chat list style"),
        new Entry("DESIGN", "Полоска у непрочитанных чатов", "Mark unread chats at the edge"),
        new Entry("DESIGN", "Стиль профиля", "Profile style"),
        new Entry("CLEAN", "Скрыть истории", "Hide stories"),
        new Entry("CLEAN", "Скрыть кнопку нового чата", "Hide new chat button"),
        new Entry("CLEAN", "Убрать архив из панели", "Remove archive shortcut"),
        new Entry("CLEAN", "Скрыть подсказки поиска", "Hide search hints"),
        new Entry("PERFORMANCE", "Облегчённый режим", "Lite mode"),
        new Entry("PERFORMANCE", "Автоматическое энергосбережение", "Automatic power saving"),
        new Entry("PERFORMANCE", "Высокая частота прокрутки", "High refresh rate while scrolling"),
        new Entry("PROFILES", "Обычный", "Normal"),
        new Entry("PROFILES", "Приватный", "Private"),
        new Entry("PROFILES", "Стример", "Streamer"),
        new Entry("PROFILES", "Таймер невидимки", "Ghost timer"),
        new Entry("BACKUP", "Сохранить в файл", "Save to file"),
        new Entry("BACKUP", "Восстановить из файла", "Restore from file"),
        new Entry("BACKUP", "Проверить копию без сохранения", "Test backup without saving"),
        new Entry("DOWNLOADS", "Скорость загрузки", "Download speed"),
        new Entry("DOWNLOADS", "Очередь и недавние файлы", "Queue and recent files"),
        new Entry("DOWNLOADS", "Статистика трафика", "Data usage"),
        new Entry("DOWNLOADS", "Данные и память", "Data and storage"),
        new Entry("DIAGNOSTICS", "Память и плавность", "Memory and smoothness"),
        new Entry("DIAGNOSTICS", "Заряд и нагрев", "Battery and heat"),
        new Entry("DIAGNOSTICS", "Ошибки передачи", "Transfer errors"),
        new Entry("DIAGNOSTICS", "Соединение", "Connection"),
        new Entry("UPDATES", "Бета-версии", "Beta releases"),
        new Entry("CONTROL", "Быстрые действия", "Quick actions"),
        new Entry("STUDIO", "Темы, форма и анимация", "Themes, shape and motion"),
        new Entry("FOCUS", "Режимы и расписание", "Modes and schedule"),
        new Entry("VAULT", "Блокировка чатов", "Chat lock"),
        new Entry("INSIGHTS", "Статистика на устройстве", "On-device statistics"),
        new Entry("UPDATES", "Проверять раз в сутки", "Check daily"),
        new Entry("MESSAGES", "Ответить лично из группы", "Reply privately from a group"),
        new Entry("MESSAGES", "Кнопка непрочитанных чатов", "Unread chats button"),
        new Entry("MESSAGES", "Переслать без автора", "Forward without author"),
        new Entry("MESSAGES", "Выделение до 1000 сообщений", "Select up to 1000 messages"),
        new Entry("MESSAGES", "Точное время сообщений (с секундами)", "Exact message time (with seconds)"),
        new Entry("MESSAGES", "Удаление моих сообщений за период", "Delete my messages by period"),
        new Entry("MESSAGES", "Скрывать спам в истории", "Hide spam in chat history"),
        new Entry("MESSAGES", "Исключать спам из глобального поиска", "Exclude spam from global search"),
        new Entry("MESSAGES", "Конвертер валют", "Currency converter"),
        new Entry("MODERATION", "Журнал действий в шапке чата", "Admin log in chat header"),
        new Entry("MODERATION", "Бейдж «Новичок» в чатах", "Newbie badge in chats"),
        new Entry("MODERATION", "«Новичок?» по ID при неизвестной дате", "Estimate by ID when join date is unknown"),
        new Entry("MODERATION", "Блокировка заявителя", "Ban applicant"),
        new Entry("MODERATION", "Блокировка авторов выделенных сообщений", "Ban selected message authors"),
        new Entry("MODERATION", "Принять всех / Отклонить всех", "Accept all / Decline all"),
        new Entry("MODERATION", "Найти сообщения этого автора", "Find messages from this user"),
        new Entry("PRIVACY", "Скрывать сообщения заблокированных в группах и каналах", "Hide blocked users' messages in groups and channels"),
        new Entry("PRIVACY", "Скрывать номер в шапке настроек", "Hide phone in settings header"),
        new Entry("PROFILE", "Показывать оценку года регистрации рядом с ID", "Estimate registration year alongside ID"),
        new Entry("PROFILE", "Число пересылок на постах", "Show forward counts on posts"),
        new Entry("PROFILE", "Показывать числовой ID в профиле", "Show numeric ID in profile"),
        new Entry("PROFILE", "Скрывать истории", "Hide stories"),
        new Entry("PROFILE", "Автообновление подписчиков в канале и профиле", "Auto-refresh subscribers in chat and profile"),
        new Entry("LEGACY_HIDDEN_DIALOGS", "Скрывать диалоги в глобальном поиске", "Hide dialogs in global search"),
        new Entry("APPEARANCE", "Убрать ленту новостей и команды добавления каналов", "Hide the news feed and add-to-feed actions"),
        new Entry("APPEARANCE", "Скрыть индикаторы непросмотренных реакций", "Hide unread reaction indicators"),
        new Entry("APPEARANCE", "Компактный список чатов", "Compact chat list"),
        new Entry("APPEARANCE", "Отключить анимации реакций", "Disable reaction animations"),
        new Entry("MEDIA", "Всегда открывать медиа по размеру экрана", "Always open media fit to screen"),
        new Entry("MEDIA", "Показывать разрешение медиа", "Show media resolution"),
        new Entry("MEDIA", "Громкость колесом мыши", "Mouse wheel volume control"),
        new Entry("MEDIA", "Выделение медиа в просмотрщике", "Fullscreen media selection"),
        new Entry("MEDIA", "Расширенный предпросмотр отправки", "Expanded send preview"),
        new Entry("MEDIA", "HD-фото по умолчанию", "HD photos by default"),
        new Entry("STREAMER", "Режим стримера", "Streamer Mode"),
        new Entry("CONTEXT", "Ответить", "Reply"),
        new Entry("CONTEXT", "Копировать", "Copy"),
        new Entry("CONTEXT", "Переслать", "Forward"),
        new Entry("CONTEXT", "Переслать без автора", "Forward without author"),
        new Entry("CONTEXT", "Редактировать", "Edit"),
        new Entry("CONTEXT", "Удалить", "Delete"),
        new Entry("CONTEXT", "Закрепить", "Pin"),
        new Entry("CONTEXT", "Открепить", "Unpin"),
        new Entry("CONTEXT", "Сохранить в галерею", "Save to gallery"),
        new Entry("CONTEXT", "Сохранить медиа в галерею", "Save media to gallery"),
        new Entry("CONTEXT", "Сохранить в загрузки или музыку", "Save to downloads or music"),
        new Entry("CONTEXT", "Поделиться", "Share"),
        new Entry("CONTEXT", "Конвертер валют", "Currency converter"),
        new Entry("CONTEXT", "Поиск по автору", "Search by author"),
        new Entry("CONTEXT", "Ответить лично", "Reply privately"),
        new Entry("CONTEXT", "Выделить сообщение", "Select message"),
        new Entry("CONTEXT", "Копировать ссылку на сообщение", "Copy message link"),
        new Entry("CONTEXT", "Пожаловаться", "Report"),
        new Entry("CONTEXT", "Просмотреть ответы или ветку", "View replies or thread"),
        new Entry("CONTEXT", "Показать в теме", "View in topic"),
        new Entry("CONTEXT", "Сохранить", "Save"),
        new Entry("CONTEXT", "Добавить в избранное", "Add to favorites"),
        new Entry("CONTEXT", "Поиск", "Search"),
        new Entry("CONTEXT", "Жалоба", "Report"),
        new Entry("CONTEXT", "Очистить историю", "Clear history"),
        new Entry("CONTEXT", "Удалить чат или выйти", "Delete chat or leave"),
        new Entry("CONTEXT", "Поддержать группу или канал", "Boost group or channel"),
        new Entry("CONTEXT", "Личные сообщения канала", "Channel direct messages"),
        new Entry("CONTEXT", "Архив историй", "Story archive"),
        new Entry("CONTEXT", "Создать список задач во вложениях", "Create checklist in attachments"),
        new Entry("CONTEXT", "Отметить прочитанным или непрочитанным", "Mark as read or unread"),
        new Entry("CONTEXT", "Добавить в папку", "Add to folder"),
        new Entry("CONTEXT", "Заблокировать", "Block"),
        new Entry("CONTEXT", "Очистить историю или кеш", "Clear history or cache"),
        new Entry("CONTEXT", "Отменить", "Undo"),
        new Entry("CONTEXT", "Повторить", "Redo"),
        new Entry("CONTEXT", "Вырезать", "Cut"),
        new Entry("CONTEXT", "Вставить", "Paste"),
        new Entry("CONTEXT", "Удалить выделенный текст", "Delete selected text"),
        new Entry("CONTEXT", "Выделить всё", "Select all"),
        new Entry("CONTEXT", "Форматирование в начале меню", "Formatting at the top"),
        new Entry("CONTEXT", "Цитата", "Quote"),
        new Entry("CONTEXT", "Спойлер", "Spoiler"),
        new Entry("CONTEXT", "Жирный", "Bold"),
        new Entry("CONTEXT", "Курсив", "Italic"),
        new Entry("CONTEXT", "Зачёркнутый", "Strike"),
        new Entry("CONTEXT", "Моноширинный", "Monospace"),
        new Entry("CONTEXT", "Подчёркнутый", "Underline"),
        new Entry("CONTEXT", "Ссылка", "Link"),
        new Entry("CONTEXT", "Дата", "Date"),
        new Entry("CONTEXT", "Очистить форматирование", "Clear formatting"),
        new Entry("NOTICES", "Кнопка «Тишина 30 минут»", "Show mute for 30 minutes"),
        new Entry("NOTICES", "Копировать видимый текст уведомления", "Copy visible notification text"),
        new Entry("NOTICES", "Скрыть быстрый ответ", "Hide quick reply"),
        new Entry("RECENT", "Сохранять историю на устройстве", "Save history on device"),
        new Entry("STREAMER", "Показывать переключатель в боковом меню", "Show shortcut in side menu"),
        new Entry("MASK_USERS", "Включено", "Enabled"),
        new Entry("FULL_USERS", "Включено", "Enabled"),
        new Entry("SIDE", "Открывать чаты плитками", "Use grid as default chat view"),
        new Entry("SIDE", "Архив над чатами", "Archive above chats"),
        new Entry("SIDE", "Смена аккаунта", "Switch account"),
        new Entry("SIDE", "Мой профиль", "My profile"),
        new Entry("SIDE", "Добавить аккаунт", "Add account"),
        new Entry("SIDE", "Настройки VentryGram", "VentryGram settings"),
        new Entry("SIDE", "Прокси", "Proxy"),
        new Entry("SIDE", "Недавно прочитанные", "Recently read"),
        new Entry("SIDE", "Любимые чаты", "Favorite chats"),
        new Entry("SIDE", "Любимые каналы", "Favorite channels"),
        new Entry("SIDE", "Переключатель стримера", "Streamer shortcut"),
        new Entry("SIDE", "Переключатель невидимки", "Ghost shortcut"),
        new Entry("SIDE", "Создать канал", "Create channel"),
        new Entry("SIDE", "Ночной режим", "Night mode"),
        new Entry("SIDE", "Контакты", "Contacts"),
        new Entry("SIDE", "Звонки", "Calls"),
        new Entry("SIDE", "Создать группу", "Create group"),
        new Entry("SIDE", "Избранное", "Saved Messages"),
        new Entry("SIDE", "Кошелёк", "Wallet"),
        new Entry("SIDE", "Подчеркнуть закреплённые", "Underline pinned chats"),
        new Entry("SIDE", "Показывать набор текста", "Show typing"),
        new Entry("HIDDEN_DIALOGS", "Настроить скрытых пользователей…", "Manage hidden users…"),
        new Entry("HIDDEN_DIALOGS", "Настроить полностью скрытых…", "Manage fully hidden users…"),
        new Entry("HIDDEN_DIALOGS", "Прежний фильтр диалогов", "Legacy dialog filter"),
        new Entry("LIVE", "Живые обои", "Live wallpapers"),
        new Entry("LIVE", "Продолжать при сворачивании", "Keep playing when minimized"),
        new Entry("LIVE", "Размер и очистка кэша", "Storage and cache cleanup"),
        new Entry("LIVE", "Выбрать MP4 или GIF", "Pick MP4 or GIF"),
        new Entry("FAVORITES", "Добавить чат", "Add chat"),
        new Entry("FAVORITES", "Добавить канал", "Add channel"),
        new Entry("TOOLS", "Запоминать выбранные чаты", "Remember selected chats"),
        new Entry("TOOLS", "Учитывать другие разрешения", "Allow resized copies"),
        new Entry("TOOLS", "Все слова в одной переписке", "All keywords in one chat"),
        new Entry("TOOLS", "Комментарии вместо пересылок", "Rank comments instead of forwards"),
        new Entry("TOOLS", "Только входящие", "Only incoming messages"),
        new Entry("TOOLS", "Быстрый поиск · отправить ключевые слова в Telegram", "Fast search · send keywords to Telegram"),
        new Entry("TOOLS", "Где я владелец", "Where I am an owner"),
        new Entry("TOOLS", "Где я администратор", "Where I am an administrator"),
        new Entry("TOOLS", "Только давно непрочитанные", "Only long-unread channels"),
        new Entry("TOOLS", "Без новых постов или давно не читали", "No new posts or long unread"),
        new Entry("UPDATES", "Что нового", "What's new"),
    };

    static List<String[]> hits(String query, boolean ru) {
        SettingsCategorySearch.Query parsed = new SettingsCategorySearch.Query(query);
        List<String[]> result = new ArrayList<>(5);
        if (parsed.tokens.length == 0) return result;
        int[] scores = new int[5];
        for (Entry entry : INDEX) {
            int rank = parsed.rank(entry.label, entry.category);
            if (rank < 0) continue;
            if (rank == 0 && (entry.ru.equalsIgnoreCase(parsed.text) || entry.en.equalsIgnoreCase(parsed.text))) rank = -1;
            int pos = 0;
            while (pos < result.size() && scores[pos] <= rank) pos++;
            if (pos == scores.length) continue;
            if (result.size() == scores.length) result.remove(scores.length - 1);
            System.arraycopy(scores, pos, scores, pos + 1, result.size() - pos);
            scores[pos] = rank;
            result.add(pos, new String[]{entry.page, ru ? entry.ru : entry.en});
        }
        return result;
    }
}
