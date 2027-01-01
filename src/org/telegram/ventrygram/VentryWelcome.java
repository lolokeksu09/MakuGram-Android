// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.ventrygram;

import org.telegram.messenger.R;

/** Native ViewPager uses physical positions, including when a language is RTL. */
public final class VentryWelcome {
    public final String title;
    public final String message;
    public final int image;

    private VentryWelcome(int image, String title, String message) {
        this.image = image;
        this.title = title;
        this.message = message;
    }

    public static VentryWelcome[] pages(boolean ru, boolean rtl) {
        VentryWelcome start = new VentryWelcome(R.drawable.ventry_mark, "VentryGram",
                ru ? "Выберите тему, настройте жесты и оформите чаты по своему вкусу."
                   : "Choose a theme, customize gestures and make your chats your own.");
        VentryWelcome feed = new VentryWelcome(R.drawable.ventry_feed,
                ru ? "Лента каналов" : "Channel feed",
                ru ? "Выберите каналы и читайте новые публикации в одной ленте."
                   : "Choose your channels and read their latest posts in one feed.");
        VentryWelcome translate = new VentryWelcome(R.drawable.ventry_translate,
                ru ? "Перевод в чате" : "In-chat translation",
                ru ? "Читайте перевод под сообщением. Оригинал останется на виду."
                   : "Read the translation below a message while keeping the original in view.");
        return rtl ? new VentryWelcome[]{translate, feed, start} : new VentryWelcome[]{start, feed, translate};
    }
}
