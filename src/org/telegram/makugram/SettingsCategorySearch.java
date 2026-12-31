/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

import java.util.Locale;

/** Local feature names, independent of the interface language. Queries never leave the view. */
public final class SettingsCategorySearch {
    private SettingsCategorySearch() {}

    static String aliases(String page) {
        switch (page) {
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
            case "ABOUT": return "о клиенте версия обновления авторы лицензии исходники сборки about version updates credits licenses source builds github apk ventrygram";
            default: return "";
        }
    }

    private static String normalize(String value) {
        return value.toLowerCase(Locale.ROOT).replace('ё', 'е');
    }

    private static boolean contains(String haystack, String word) {
        if (haystack.contains(word)) return true;
        if (word.length() < 3) return false;
        String en = "qwertyuiop[]asdfghjkl;'zxcvbnm,.";
        String ru = "йцукенгшщзхъфывапролджэячсмитьбю";
        String from = en.indexOf(word.charAt(0)) >= 0 ? en : ru;
        String to = from == en ? ru : en;
        StringBuilder translated = new StringBuilder(word.length());
        for (int i = 0; i < word.length(); i++) {
            int key = from.indexOf(word.charAt(i));
            if (key < 0) return false;
            translated.append(to.charAt(key));
        }
        return haystack.contains(translated);
    }

    public static boolean matches(String label, CharSequence query) {
        if (query == null) return true;
        String normalized = normalize(query.toString()).trim();
        if (normalized.isEmpty()) return true;
        if (label == null) return false;
        String haystack = normalize(label);
        for (String token : normalized.split("[\\s\\-–—/]+")) {
            if (!contains(haystack, token)) return false;
        }
        return true;
    }
}
