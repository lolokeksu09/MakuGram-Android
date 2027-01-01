/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.ventrygram;

import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ClickableSpan;
import android.text.style.ReplacementSpan;
import android.view.View;
import org.telegram.messenger.MessageObject;

/** Presentation-only span, no URL or direct click action. ChatActivity revalidates the message. */
public final class CurrencyInlineSpan extends ClickableSpan {
    private final CurrencyAmounts.Amount amount;
    private final CurrencySource source;

    private CurrencyInlineSpan(CurrencySource source, CurrencyAmounts.Amount amount) {
        this.amount = amount;
        this.source = source;
    }

    public boolean matches(MessageObject message, CharSequence display) {
        if (!source.matches(message) || !(display instanceof Spanned)
                || !TextUtils.equals(message.messageOwner.message, display)) return false;
        Spanned spans = (Spanned) display;
        return spans.getSpanStart(this) == amount.start && spans.getSpanEnd(this) == amount.end;
    }

    public CurrencyAmounts.Amount amount() { return amount; }
    @Override public void onClick(View widget) { /* Only the scoped chat delegate may convert. */ }

    public static CharSequence strip(CharSequence text) {
        if (!(text instanceof Spanned)) return text;
        Spanned original = (Spanned) text;
        CurrencyInlineSpan[] spans = original.getSpans(0, text.length(), CurrencyInlineSpan.class);
        if (spans.length == 0) return text;
        SpannableStringBuilder copy = new SpannableStringBuilder(text);
        for (CurrencyInlineSpan span : spans) copy.removeSpan(span);
        return copy;
    }

    public static CharSequence decorate(MessageObject message, CharSequence display) {
        if (message == null || message.deleted || message.messageOwner == null || display == null
                || !TextUtils.equals(display, message.messageOwner.message)) return display;
        java.util.List<CurrencyAmounts.Amount> amounts = VentrySettings.visibleCurrencyAmounts(message);
        if (amounts.isEmpty()) return display;
        CurrencySource source = new CurrencySource(message);
        SpannableStringBuilder copy = null;
        for (CurrencyAmounts.Amount amount : amounts) {
            if (display instanceof Spanned) {
                Spanned spans = (Spanned) display;
                if (spans.getSpans(amount.start, amount.end, ClickableSpan.class).length != 0
                        || spans.getSpans(amount.start, amount.end, ReplacementSpan.class).length != 0
                        || spans.getSpans(amount.start, amount.end, org.telegram.ui.Components.URLSpanMono.class).length != 0)
                    continue;
            }
            if (copy == null) copy = new SpannableStringBuilder(display);
            copy.setSpan(new CurrencyInlineSpan(source, amount), amount.start, amount.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return copy == null ? display : copy;
    }
}
