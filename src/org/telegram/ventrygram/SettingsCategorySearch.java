/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.ventrygram;

import java.util.Locale;

/** Local feature names, independent of the interface language. Queries never leave the view. */
public final class SettingsCategorySearch {
    private SettingsCategorySearch() {}

    static String aliases(String page) {
        switch (page) {
            case "MENU": return "меню жесты свайп кнопки двойное нажатие удержание menu swipe buttons shortcuts gestures";
            case "FEEDS": return "ленты папки каналы подписки управление каналами feeds subscriptions channels folders";
            case "FIND": return "поиск очистка файлы ссылки messages search cleanup files links";
            case "TRANSLATE": return "перевод переводчик язык автоперевод translation translate language translator auto";
            case "HISTORY": return "что нового обновления история версий updates changes releases changelog version history";
            case "WORKSPACE": return "чаты папки шаблоны жесты свайп закладки перевод диалог chat tools folders templates replies gestures swipe bookmarks translation";
            case "SUPPORT": return "помощь поддержка ошибка версии журнал история feedback support bug report changelog version history";
            case "PROFILES": return "профили обычный приватный стример таймер минуты час быстрые действия profiles normal private streamer timer minutes quick actions";
            case "CONTROL": return "панель управление жест panel gesture shortcuts";
            case "STUDIO": return "студия палитра тема импорт экспорт скругление аватара hex темы themes import export rounding avatar";
            case "FOCUS": return "фокус сон работа отдых расписание sleep work schedule";
            case "VAULT": return "блокировка биометрия сейф пароль lock biometric passcode";
            case "INSIGHTS": return "статистика время активность usage statistics activity";
            case "DESIGN": return "дизайн чёрный черный amoled стекло матовое значки тактильный отклик стиль вид design black frosted glass icons haptic feedback style";
            case "CLEAN": return "чистый интерфейс убрать скрыть истории кнопка архив подсказки clean interface hide stories button archive search hints";
            case "BACKUP": return "резервная копия сохранение восстановление экспорт импорт настройки backup restore export import preferences";
            case "DOWNLOADS": return "загрузки файлы скорость очередь трафик сеть хранилище downloads files speed queue data usage storage";
            case "DIAGNOSTICS": return "диагностика показатели память нагрузка diagnostics readings memory performance";
            case "PERFORMANCE": return "производительность облегчённый режим энергосбережение батарея прокрутка частота performance lite power saving battery scroll refresh rate";
            case "UPDATES": return "обновления журнал изменений проверить файл updates changelog releases check daily file apk";
            case "GHOST": return "невидимка невидимки инкогнито онлайн прочтение галочки набор текста прослушивание просмотры историй ghost stealth online presence read receipts typing played stories";
            case "PRIVACY": return "приватность безопасность телефон номер блокировки заблокированные privacy security phone number blocked";
            case "HIDDEN_DIALOGS": return "скрытие пользователей фильтр диалогов маскировка hidden users mask full search filter";
            case "STREAMER": return "стример трансляция экран streamer mode stream screen mask";
            case "MESSAGES": return "сообщения спам антиспам валюты конвертер курс деньги время секунды пересылка без автора непрочитанные выделение messages time forward author spam currency converter unread select";
            case "NOTICES": return "уведомления звук тишина копирование ответы notifications mute copy replies";
            case "FAVORITES": return "любимые избранное каналы чаты favorites favourites starred channels chats";
            case "RECENT": return "недавно прочитанные история посты recent history posts read";
            case "MEDIA": return "медиа видео фото качество разрешение громкость предпросмотр media video photos quality resolution volume preview hd";
            case "APPEARANCE": return "внешний вид компактный список анимации реакции оформление appearance compact chat list animations reactions";
            case "LIVE": return "живые обои фон видео гиф live wallpaper background video gif";
            case "SIDE": return "боковое меню кнопки аккаунты side menu shortcuts accounts";
            case "CONTEXT": return "контекстное меню цитаты действия context menu quotes actions";
            case "PROFILE": return "профиль информация истории подписчики id profile info stories subscribers";
            case "MODERATION": return "модерация заявки бан участники группы администратор moderation members requests admin group ban";
            case "TOOLS": return "поиск переписок постов каналов медиа статистика очистка search chats posts channels media statistics cleanup";
            case "ABOUT": return "о клиенте версия обновления лицензии исходники about version updates licenses source github apk ventrygram";
            default: return "";
        }
    }

    // Home matches names of retired sections, including pins created in 3.3.
    static String sectionTerms(String page) {
        String extra = switch (page) {
            case "GHOST" -> "режим невидимки режимы и таймер ghost mode modes and timer " + aliases("PROFILES");
            case "VAULT" -> "ventry vault локальные секретные папки в архиве pin secret archive folders";
            case "HIDDEN_DIALOGS" -> "скрытие пользователей hidden users";
            case "PRIVACY" -> "безопасность security";
            case "STUDIO" -> "ventrygram стиль внешний вид элементы интерфейса interface elements ventrygram style "
                    + aliases("DESIGN") + " " + aliases("APPEARANCE") + " " + aliases("CLEAN") + " " + aliases("LIVE");
            case "MENU" -> "ventry control контекстное боковое меню " + aliases("CONTROL") + " " + aliases("CONTEXT") + " " + aliases("SIDE");
            case "FEEDS" -> "инструменты чатов chat tools любимые чаты и каналы прочитанные посты favorite chats and channels recently read posts "
                    + aliases("RECENT") + " " + aliases("FAVORITES");
            case "FIND" -> "поиск по чатам и каналам search chats and channels " + aliases("TOOLS");
            case "NOTICES" -> "ventry focus " + aliases("FOCUS");
            case "INSIGHTS" -> "ventry insights";
            case "BACKUP" -> "перенос настроек копии настроек профили недавние изменения transfer settings settings backups profiles recent changes";
            case "PERFORMANCE" -> aliases("DIAGNOSTICS");
            case "ABOUT" -> "помощь и обратная связь help and feedback about ventrygram " + aliases("UPDATES") + " " + aliases("SUPPORT");
            default -> "";
        };
        return aliases(page) + " " + extra;
    }

    static String normalize(String value) {
        return value.toLowerCase(Locale.ROOT).replace('ё', 'е').replace("кэш", "кеш").replace("’", "'");
    }

    private static String swapLayout(String word) {
        if (word.length() < 3) return null;
        String en = "qwertyuiop[]asdfghjkl;'zxcvbnm,.";
        String ru = "йцукенгшщзхъфывапролджэячсмитьбю";
        String from = en.indexOf(word.charAt(0)) >= 0 ? en : ru;
        String to = from == en ? ru : en;
        StringBuilder translated = new StringBuilder(word.length());
        for (int i = 0; i < word.length(); i++) {
            int key = from.indexOf(word.charAt(i));
            if (key < 0) return null;
            translated.append(to.charAt(key));
        }
        return translated.toString();
    }

    /** At most one insertion, deletion, substitution or adjacent transposition in a whole word. */
    private static boolean near(String token, int offset, String text, int start, int end) {
        int n = token.length() - offset, len = end - start;
        if (Math.abs(n - len) > 1) return false;
        int i = 0;
        while (i < n && i < len && token.charAt(offset + i) == text.charAt(start + i)) i++;
        if (i == n || i == len) return true;
        if (n == len && i + 1 < n && token.charAt(offset + i) == text.charAt(start + i + 1)
                && token.charAt(offset + i + 1) == text.charAt(start + i)
                && token.regionMatches(offset + i + 2, text, start + i + 2, n - i - 2)) return true;
        int tail = i + (n >= len ? 1 : 0);
        return token.regionMatches(offset + tail, text, start + i + (len >= n ? 1 : 0), n - tail);
    }

    // Two edits only in long words. Consume one mismatch, then use the bounded one-edit matcher.
    // No substring allocation or edit-distance matrix while scrolling through the search index.
    private static boolean second(String token, String text, int start, int end) {
        int n = token.length(), len = end - start;
        if (n < 8 || len < 7 || Math.abs(n - len) > 2) return false;
        int i = 0;
        while (i < n && i < len && token.charAt(i) == text.charAt(start + i)) i++;
        if (i == n || i == len) return true;
        return near(token, i+1, text, start+i+1, end)
                || near(token, i+1, text, start+i, end)
                || near(token, i, text, start+i+1, end)
                || i+1 < n && i+1 < len && token.charAt(i) == text.charAt(start+i+1)
                    && token.charAt(i+1) == text.charAt(start+i) && near(token, i+2, text, start+i+2, end);
    }

    // Build word offsets once for the static settings index. A candidate for a
    // five-letter query cannot be shorter than four letters. Do not retain user input.
    static int[] words(String text) {
        if (text.length() > 65535) return null;
        int[] ranges = new int[text.length()/5 + 1];
        int start = 0, count = 0;
        for (int i = 0; i <= text.length(); i++) {
            if (i < text.length() && Character.isLetterOrDigit(text.charAt(i))) continue;
            if (i-start >= 4) ranges[count++] = start << 16 | i;
            start = i+1;
        }
        return java.util.Arrays.copyOf(ranges, count);
    }

    private static int typo(String text, String token, int[] words) {
        if (token == null || token.length() < 5 || token.length() > 48) return -1;
        int start = 0, rank = -1;
        if (words != null) {
            for (int pair : words) {
                start = pair >>> 16;
                int end = pair & 65535;
                if (Math.abs(end-start-token.length()) > 2) continue;
                if (near(token, 0, text, start, end)) return 3;
                if (rank == -1 && second(token, text, start, end)) rank = 4;
            }
            return rank;
        }
        // Dynamic rows use the same matcher without retaining a second index.
        for (int i = 0; i <= text.length(); i++) {
            if (i < text.length() && Character.isLetterOrDigit(text.charAt(i))) continue;
            if (near(token, 0, text, start, i)) return 3;
            if (rank == -1 && second(token, text, start, i)) rank = 4;
            start = i + 1;
        }
        return rank;
    }

    // One query per keystroke for the complete toggle index. No user data is indexed.
    static final class Query {
        final String text;
        final String[] tokens, layouts;

        Query(CharSequence query) {
            text = query == null ? "" : normalize(query.toString()).trim();
            tokens = text.isEmpty() || text.length() > 256 ? new String[0] : text.split("[\\s\\-–—/]+");
            layouts = new String[tokens.length];
            for (int i = 0; i < tokens.length; i++) layouts[i] = swapLayout(tokens[i]);
        }

        // Category words may refine a hit, but at least one token must match the setting.
        int rank(String label, String category) { return rank(label, category, null); }

        int rank(String label, String category, int[] words) {
            if (tokens.length == 0) return -1;
            int rank = 0;
            boolean found = false;
            for (int i = 0; i < tokens.length; i++) {
                String token = tokens[i], layout = layouts[i];
                if (token.isEmpty()) continue;
                if (label.contains(token)) {
                    found = true;
                } else if (layout != null && label.contains(layout)) {
                    found = true;
                    rank = Math.max(rank, 1);
                } else if (category != null && (category.contains(token) || (layout != null && category.contains(layout)))) {
                    rank = Math.max(rank, 2);
                } else {
                    int distance = typo(label, token, words);
                    if (distance == -1) distance = typo(label, layout, words);
                    if (distance == -1) return -1;
                    found = true;
                    rank = Math.max(rank, distance);
                }
            }
            return found ? rank : -1;
        }
    }

    public static boolean matches(String label, CharSequence query) {
        return matchesQuery(label, new Query(query));
    }

    static boolean matchesQuery(String label, Query parsed) {
        if (parsed.text.isEmpty()) return true;
        return label != null && parsed.rank(normalize(label), null) >= 0;
    }
}
