/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.ventrygram;

import java.util.ArrayList;
import java.util.List;

/** Local, bilingual setting labels only. No account or view references. */
final class VentrySearch {
    private VentrySearch() {}

    private static final class Entry {
        final int[] words;
        final String page, ru, en, exactRu, exactEn, label, category, target, displayRu, displayEn;

        Entry(String page, String ru, String en) {
            this(page, ru, en, null);
        }

        Entry(String page, String ru, String en, String target) {
            this.page = page;
            this.target = target;
            this.ru = ru;
            this.en = en;
            exactRu = SettingsCategorySearch.normalize(ru);
            exactEn = SettingsCategorySearch.normalize(en);
            displayRu = display(page, target, ru, true);
            displayEn = display(page, target, en, false);
            String variants = target == null ? "" : switch (target) {
                case "v30Work.color." -> "цвета сообщений в чате входящие исходящие incoming outgoing bubble colors per chat";
                case "v32-media" -> "медиа по размеру и дате галерея по размеру и дате media by size and date gallery by size and date";
                case "studio-density" -> "компактный список чатов compact chat list row density";
                case "vault-folders" -> "секретные папки в архиве secret archive folders";
                case "back-recent" -> "история изменений отмена отменить последнее изменение history undo last change";
                case "back-options" -> "наборы баланс экономия заряда плавность плавная прокрутка режимы balanced battery saver smooth scrolling presets";
                case "check-options" -> "проверка конфликты диагностика несовместимые настройки conflicts check diagnostics";
                case "downloads-cache" -> "хранилище storage";
                case "streamerShortcut" -> "показывать переключатель в боковом меню show shortcut in side menu";
                case "support-history" -> "история версий список изменений version history changelog";
                default -> "";
            };
            label = SettingsCategorySearch.normalize(ru + " " + en + " " + variants + (en.contains("AMOLED") ? " амолед" : "")
                    + (ru.equals(displayRu) ? "" : " " + displayRu + " " + displayEn));
            words = SettingsCategorySearch.words(label);
            category = SettingsCategorySearch.normalize(SettingsCategorySearch.aliases(page));
        }
    }

    // Keep the original label for exact view lookup, even when search needs a more specific verb.
    private static String display(String page, String target, String label, boolean ru) {
        if ("menuHide23".equals(target)) return ru ? "Пожаловаться на сообщение" : "Report a message";
        if ("hideMenuReport".equals(target)) return ru ? "Жалоба на чат" : "Report a chat";
        if (page.equals("MASK_USERS")) return ru ? "Маскировать пользователей" : "Mask users";
        if (page.equals("FULL_USERS")) return ru ? "Полностью скрывать пользователей" : "Fully hide users";
        if (label.equals(ru ? "Конвертер валют" : "Currency converter"))
            return page.equals("CONTEXT") ? (ru ? "Скрыть конвертер из меню" : "Hide converter from menu")
                    : (ru ? "Включить конвертер валют" : "Enable currency converter");
        if (label.equals(ru ? "Переслать без автора" : "Forward without author"))
            return page.equals("CONTEXT") ? (ru ? "Скрыть из меню «Переслать без автора»" : "Hide Forward without author from menu")
                    : (ru ? "Разрешить пересылку без автора" : "Enable forwarding without author");
        return label;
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
        new Entry("DESIGN", "Стиль списка чатов", "Chat list style", "v3ChatStyle"),
        new Entry("DESIGN", "Полоска у непрочитанных чатов", "Mark unread chats at the edge", "v21UnreadMark"),
        new Entry("DESIGN", "Стиль профиля", "Profile style", "v3ProfileStyle"),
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
        new Entry("VAULT", "Выбрать защищённые чаты", "Choose protected chats", "vault-choose"),
        new Entry("INSIGHTS", "Статистика на устройстве", "On-device statistics"),
        new Entry("UPDATES", "Проверять раз в сутки", "Check daily"),
        new Entry("STUDIO", "Скругление карточек", "Card corner radius", "studio-slider-0"),
        new Entry("STUDIO", "Непрозрачность", "Opacity", "studio-slider-1"),
        new Entry("STUDIO", "Размер аватара", "Avatar size", "studio-slider-2"),
        new Entry("STUDIO", "Длительность анимаций", "Animation duration", "studio-slider-3"),
        new Entry("STUDIO", "Свой цвет HEX", "Custom HEX accent", "studio-hex"),
        new Entry("STUDIO", "Нижняя панель", "Bottom bar", "studio-tabs"),
        new Entry("STUDIO", "Плотность списка", "Chat list density", "studio-density"),
        new Entry("STUDIO", "Форма аватара", "Avatar shape", "studio-avatar-shape"),
        new Entry("STUDIO", "Скругление входящих", "Incoming bubble radius", "studio-in-radius"),
        new Entry("STUDIO", "Скругление исходящих", "Outgoing bubble radius", "studio-out-radius"),
        new Entry("STUDIO", "Интервал сообщений", "Message gap", "studio-spacing"),
        new Entry("STUDIO", "Шапка профиля", "Profile header", "studio-compact-profile"),
        new Entry("STUDIO", "Цвет времени и галочек", "Time and check colors", "studio-clock"),
        new Entry("BACKUP", "Переключить набор", "Quick switch", "back-presets"),
        new Entry("SUPPORT", "Состояние подключения и режим производительности", "Connection and performance mode", "support-runtime"),
        new Entry("BACKUP", "Мои наборы", "My presets", "back-presets"),
        new Entry("BACKUP", "Недавние изменения", "Recent changes", "back-recent"),
        new Entry("BACKUP", "Готовые профили", "Built-in profiles", "back-options"),
        new Entry("PERFORMANCE", "Конфликты настроек", "Settings conflicts", "check-options"),
        new Entry("BACKUP", "Автокопии", "Automatic backups", "back-auto"),
        new Entry("BACKUP", "Сброс настроек", "Reset settings", "back-reset"),
        new Entry("FOCUS", "Настройка режимов", "Customize modes", "focus-options"),
        new Entry("INSIGHTS", "Сравнение недель", "Weekly comparison", "insights-compare"),
        new Entry("DOWNLOADS", "Управление загрузками", "Manage downloads", "downloads-actions"),
        new Entry("DOWNLOADS", "Анализ файлов", "File analysis", "downloads-storage"),
        new Entry("TRANSLATE", "Автоперевод чатов", "Auto-translate chats", "v33AutoTranslate"),
        new Entry("STUDIO", "Стекло панели", "Liquid Glass", "studio-glass-mode"),
        new Entry("STUDIO", "Редактор сообщений", "Message appearance", "studio-message-editor"),
        new Entry("BACKUP", "Точка восстановления", "Restore point", "back-recovery"),
        new Entry("CONTEXT", "Первое действие", "First action", "v33-menu-first"),
        new Entry("CONTEXT", "Только скрытые действия", "Hidden actions only", "menu-only-hidden"),
        new Entry("DOWNLOADS", "Умная очистка кеша", "Smart cache cleanup", "downloads-budget"),
        new Entry("FEEDS", "Лента каналов", "Channel feed", "v32-feed"),
        new Entry("MEDIA", "Медиагалерея", "Media gallery", "v32-media"),
        new Entry("STUDIO", "Порядок вкладок", "Tab order", "studio-nav-order"),
        new Entry("STUDIO", "Значки панели", "Bar icons", "studio-nav-icons"),
        new Entry("GHOST", "Невидимка по чатам", "Ghost by chat", "v32-ghost-peers"),
        new Entry("VAULT", "PIN хранилища", "Vault PIN", "v32-pin-policy"),
        new Entry("FEEDS", "Умные папки", "Smart folders", "v30Work.filters"),
        new Entry("MESSAGES", "Шаблоны ответов", "Reply templates", "v30Work.templates"),
        new Entry("MESSAGES", "Закладки сообщений", "Message bookmarks", "v30Work.bookmarks"),
        new Entry("MENU", "Свайп для ответа", "Reply swipe", "v30Swipe"),
        new Entry("MENU", "Двойное касание", "Double tap", "v30Tap"),
        new Entry("TRANSLATE", "Переводчик", "Translator", "v30Work.translator"),
        new Entry("TRANSLATE", "Язык перевода", "Translation language", "v30Work.target"),
        new Entry("STUDIO", "Темы отдельных чатов", "Individual chat themes", "v30Work.color."),
        new Entry("SUPPORT", "Сообщить об ошибке", "Report a problem", "support-text"),
        new Entry("SUPPORT", "Добавить версию Android и приложения", "Include Android and app versions", "support-versions"),
        new Entry("SUPPORT", "Просмотреть отчёт", "Preview report", "support-preview"),
        new Entry("HISTORY", "Текущая версия", "Current release", "support-history"),
        new Entry("UPDATES", "Обновить из файла", "Update from file", "update-local"),
        new Entry("UPDATES", "Открыть форум 4PDA", "Open the 4PDA forum", "update-forum"),
        new Entry("UPDATES", "Проверить обновления", "Check for updates", "ventry-check-updates"),
        new Entry("CONTEXT", "Копировать выделенные сообщения", "Copy selected messages", "hideSelectionCopy"),
        new Entry("CONTEXT", "Удалить выделенные сообщения", "Delete selected messages", "hideSelectionDelete"),
        new Entry("CONTEXT", "Поделиться выделенными сообщениями", "Share selected messages", "hideSelectionShare"),
        new Entry("CONTEXT", "Редактировать выделенное сообщение", "Edit selected message", "hideSelectionEdit"),
        new Entry("CONTEXT", "Копировать в редакторе", "Copy in editor", "format_copy"),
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
        new Entry("APPEARANCE", "Отключить анимации реакций", "Disable reaction animations"),
        new Entry("MEDIA", "Всегда открывать медиа по размеру экрана", "Always open media fit to screen"),
        new Entry("MEDIA", "Показывать разрешение медиа", "Show media resolution"),
        new Entry("MEDIA", "Громкость колесом мыши", "Mouse wheel volume control"),
        new Entry("MEDIA", "Выделение медиа в просмотрщике", "Fullscreen media selection"),
        new Entry("MEDIA", "Расширенный предпросмотр отправки", "Expanded send preview"),
        new Entry("MEDIA", "HD-фото по умолчанию", "HD photos by default"),
        new Entry("STREAMER", "Режим стримера", "Streamer Mode"),
        new Entry("CONTEXT", "Ответить", "Reply", "menuHide8"),
        new Entry("CONTEXT", "Копировать", "Copy", "menuHide3"),
        new Entry("CONTEXT", "Переслать", "Forward", "menuHide2"),
        new Entry("CONTEXT", "Переслать без автора", "Forward without author", "menuHide19012"),
        new Entry("CONTEXT", "Редактировать", "Edit", "menuHide12"),
        new Entry("CONTEXT", "Удалить", "Delete", "menuHide1"),
        new Entry("CONTEXT", "Закрепить", "Pin", "menuHide13"),
        new Entry("CONTEXT", "Открепить", "Unpin", "menuHide14"),
        new Entry("CONTEXT", "Сохранить в галерею", "Save to gallery", "menuHide4"),
        new Entry("CONTEXT", "Сохранить медиа в галерею", "Save media to gallery", "menuHide7"),
        new Entry("CONTEXT", "Сохранить в загрузки или музыку", "Save to downloads or music", "menuHide10"),
        new Entry("CONTEXT", "Поделиться", "Share", "menuHide6"),
        new Entry("CONTEXT", "Конвертер валют", "Currency converter", "menuHide19013"),
        new Entry("CONTEXT", "Поиск по автору", "Search by author", "menuHide19014"),
        new Entry("CONTEXT", "Ответить лично", "Reply privately", "menuHide19122"),
        new Entry("CONTEXT", "Выделить сообщение", "Select message", "menuHide19123"),
        new Entry("CONTEXT", "Копировать ссылку на сообщение", "Copy message link", "menuHide22"),
        new Entry("CONTEXT", "Пожаловаться", "Report", "menuHide23"),
        new Entry("CONTEXT", "Просмотреть ответы или ветку", "View replies or thread", "menuHide27"),
        new Entry("CONTEXT", "Показать в теме", "View in topic", "menuHide32"),
        new Entry("CONTEXT", "Сохранить", "Save", "hideSelectionSave"),
        new Entry("CONTEXT", "Добавить в избранное", "Add to favorites", "hideSelectionStar"),
        new Entry("CONTEXT", "Поиск", "Search", "hideMenuSearch"),
        new Entry("CONTEXT", "Жалоба", "Report", "hideMenuReport"),
        new Entry("CONTEXT", "Очистить историю", "Clear history", "hideMenuClear"),
        new Entry("CONTEXT", "Удалить чат или выйти", "Delete chat or leave", "hideMenuDelete"),
        new Entry("CONTEXT", "Поддержать группу или канал", "Boost group or channel", "hideMenuBoost"),
        new Entry("CONTEXT", "Личные сообщения канала", "Channel direct messages", "hideMenuDirect"),
        new Entry("CONTEXT", "Архив историй", "Story archive", "hideMenuStories"),
        new Entry("CONTEXT", "Создать список задач во вложениях", "Create checklist in attachments", "hideMenuTodo"),
        new Entry("CONTEXT", "Отметить прочитанным или непрочитанным", "Mark as read or unread", "hideMenuRead"),
        new Entry("CONTEXT", "Добавить в папку", "Add to folder", "hideMenuFolder"),
        new Entry("CONTEXT", "Заблокировать", "Block", "hideMenuBlock"),
        new Entry("CONTEXT", "Очистить историю или кеш", "Clear history or cache", "hideMenuListClear"),
        new Entry("CONTEXT", "Отменить", "Undo", "format_undo"),
        new Entry("CONTEXT", "Повторить", "Redo", "format_redo"),
        new Entry("CONTEXT", "Вырезать", "Cut", "format_cut"),
        new Entry("CONTEXT", "Вставить", "Paste", "format_paste"),
        new Entry("CONTEXT", "Удалить выделенный текст", "Delete selected text", "format_delete"),
        new Entry("CONTEXT", "Выделить всё", "Select all", "format_selectAll"),
        new Entry("CONTEXT", "Форматирование в начале меню", "Formatting at the top", "promoteFormattingMenu"),
        new Entry("CONTEXT", "Цитата", "Quote", "format_quote"),
        new Entry("CONTEXT", "Спойлер", "Spoiler", "format_spoiler"),
        new Entry("CONTEXT", "Жирный", "Bold", "format_bold"),
        new Entry("CONTEXT", "Курсив", "Italic", "format_italic"),
        new Entry("CONTEXT", "Зачёркнутый", "Strike", "format_strike"),
        new Entry("CONTEXT", "Моноширинный", "Monospace", "format_mono"),
        new Entry("CONTEXT", "Подчёркнутый", "Underline", "format_underline"),
        new Entry("CONTEXT", "Ссылка", "Link", "format_link"),
        new Entry("CONTEXT", "Дата", "Date", "format_date"),
        new Entry("CONTEXT", "Очистить форматирование", "Clear formatting", "format_regular"),
        new Entry("NOTICES", "Фоновое соединение Telegram", "Telegram background connection", "v36-background-connection"),
        new Entry("NOTICES", "Кнопка «Тишина 30 минут»", "Show mute for 30 minutes"),
        new Entry("NOTICES", "Копировать видимый текст уведомления", "Copy visible notification text"),
        new Entry("NOTICES", "Скрыть быстрый ответ", "Hide quick reply"),
        new Entry("RECENT", "Сохранять историю на устройстве", "Save history on device"),
        new Entry("MASK_USERS", "Включено", "Enabled"),
        new Entry("FULL_USERS", "Включено", "Enabled"),
        new Entry("SIDE", "Открывать чаты плитками", "Use grid as default chat view", "gridDefault120"),
        new Entry("SIDE", "Архив над чатами", "Archive above chats", "archiveShortcut"),
        new Entry("SIDE", "Смена аккаунта", "Switch account", "quickSwitch"),
        new Entry("SIDE", "Мой профиль", "My profile", "panelProfile"),
        new Entry("SIDE", "Добавить аккаунт", "Add account", "panelAddAccount"),
        new Entry("SIDE", "Настройки VentryGram", "VentryGram settings", "panelSettings"),
        new Entry("SIDE", "Прокси", "Proxy", "panelProxy"),
        new Entry("SIDE", "Недавно прочитанные", "Recently read", "panelRecent"),
        new Entry("SIDE", "Любимые чаты", "Favorite chats", "panelChats"),
        new Entry("SIDE", "Любимые каналы", "Favorite channels", "panelChannels"),
        new Entry("SIDE", "Переключатель стримера", "Streamer shortcut", "streamerShortcut"),
        new Entry("SIDE", "Переключатель невидимки", "Ghost shortcut", "ghostShortcut"),
        new Entry("SIDE", "Создать канал", "Create channel", "newChannel"),
        new Entry("SIDE", "Ночной режим", "Night mode", "nativeNight"),
        new Entry("SIDE", "Контакты", "Contacts", "nativeContacts"),
        new Entry("SIDE", "Звонки", "Calls", "nativeCalls"),
        new Entry("SIDE", "Создать группу", "Create group", "nativeNewGroup"),
        new Entry("SIDE", "Избранное", "Saved Messages", "nativeSaved"),
        new Entry("SIDE", "Кошелёк", "Wallet", "nativeWallet"),
        new Entry("SIDE", "Подчеркнуть закреплённые", "Underline pinned chats", "gridDivider"),
        new Entry("SIDE", "Показывать набор текста", "Show typing", "gridTyping"),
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
        new Entry("ABOUT", "Что нового", "What’s new", "about-history"),
        new Entry("FIND", "Сообщения, файлы и ссылки", "Messages, files and links", "v31-search"),
        new Entry("FEEDS", "Управление каналами", "Manage channels", "v31-subscriptions"),
        new Entry("MENU", "Команда при удержании", "Long-press shortcut", "v30Work.hold"),
        new Entry("MESSAGES", "История правок", "Edit history", "v30Work.edits"),
        new Entry("VAULT", "Локальные папки с PIN", "Local folders with PIN", "vault-folders"),
        new Entry("DOWNLOADS", "Управление кешем", "Manage cache", "downloads-cache"),
        new Entry("DIAGNOSTICS", "Измерить плавность за 20 секунд", "Measure for 20 seconds", "diagnostics-measure"),
        new Entry("DIAGNOSTICS", "Обновить показатели", "Refresh readings"),
        new Entry("DIAGNOSTICS", "Подготовить отчёт", "Prepare report"),
        new Entry("NOTICES", "Включить уведомления сейчас", "Resume notifications now"),
        new Entry("APPEARANCE", "Сетка чатов", "Chat grid"),
        new Entry("STUDIO", "Цвет акцента", "Accent color", "studio-accent-0"),
        new Entry("MESSAGES", "Выбрать валюты", "Choose currencies"),
        new Entry("MESSAGES", "Рассчитать сумму", "Convert an amount"),
        new Entry("MESSAGES", "Сохранить валюты", "Save currencies"),
        new Entry("MESSAGES", "Сохранить правила", "Save rules"),
        new Entry("MENU", "Быстрая панель", "Quick panel"),
        new Entry("MENU", "Быстрые кнопки", "Quick shortcuts"),
        new Entry("CONTROL", "Ventry Control", "Ventry Control"),
        new Entry("PROFILES", "Режимы и таймер", "Modes and timer"),
        new Entry("FOCUS", "Ventry Focus", "Ventry Focus"),
        new Entry("CONTEXT", "Контекстное меню", "Context menu"),
        new Entry("SIDE", "Боковое меню", "Side menu"),
        new Entry("TOOLS", "Поиск по чатам и каналам", "Search chats and channels"),
        new Entry("FAVORITES", "Любимые чаты и каналы", "Favorite chats and channels"),
        new Entry("RECENT", "Прочитанные посты", "Recently read posts"),
        new Entry("SUPPORT", "Помощь и обратная связь", "Help and feedback"),
        new Entry("DIAGNOSTICS", "Диагностика", "Diagnostics"),
        new Entry("DESIGN", "Стиль VentryGram", "VentryGram style"),
        new Entry("APPEARANCE", "Внешний вид", "Appearance"),
        new Entry("CLEAN", "Элементы интерфейса", "Interface elements", "v3CleanStories"),
        new Entry("WORKSPACE", "Инструменты чатов", "Chat tools"),
    };

    static List<String[]> hits(String query, boolean ru) {
        return ranked(new SettingsCategorySearch.Query(query), ru);
    }

    static List<String[]> ranked(SettingsCategorySearch.Query parsed, boolean ru) {
        List<String[]> result = new ArrayList<>(5);
        if (parsed.tokens.length == 0) return result;
        int[] scores = new int[5];
        for (Entry entry : INDEX) {
            int rank = parsed.rank(entry.label, entry.category, entry.words);
            if (rank < 0) continue;
            if (rank == 0 && (entry.exactRu.equals(parsed.text) || entry.exactEn.equals(parsed.text))) rank = -1;
            int pos = 0;
            while (pos < result.size() && scores[pos] <= rank) pos++;
            if (pos == scores.length) continue;
            if (result.size() == scores.length) result.remove(scores.length - 1);
            System.arraycopy(scores, pos, scores, pos + 1, result.size() - pos);
            scores[pos] = rank;
            result.add(pos, new String[]{entry.page, ru ? entry.ru : entry.en, entry.target, ru ? entry.displayRu : entry.displayEn});
        }
        return result;
    }
}
