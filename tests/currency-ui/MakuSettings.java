/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

public final class MakuSettings {
    public static java.util.List<CurrencyAmounts.Amount> visibleCurrencyAmounts(org.telegram.messenger.MessageObject msg) {
        return CurrencyAmounts.find(msg.message);
    }
}
