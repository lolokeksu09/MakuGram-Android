/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.ventrygram;

import java.lang.ref.WeakReference;
import java.util.Objects;
import org.telegram.messenger.MessageObject;

/** An amount belongs to one loaded message revision, even if the edited text is identical. */
public final class CurrencySource {
    private final WeakReference<MessageObject> message;
    private final WeakReference<Object> owner;
    private final int account, id, revision;
    private final long dialogId;
    private final String original;

    public CurrencySource(MessageObject source) {
        message = new WeakReference<>(source);
        owner = new WeakReference<>(source.messageOwner);
        id = source.getId();
        account = source.currentAccount;
        dialogId = source.getDialogId();
        original = source.messageOwner.message;
        revision = source.messageOwner.edit_date;
    }

    public boolean matches(MessageObject current) {
        // Telegram's getId and getDialogId both dereference messageOwner.
        return current != null && message.get() == current && !current.deleted
                && current.messageOwner != null && owner.get() == current.messageOwner
                && current.currentAccount == account && current.getId() == id
                && current.getDialogId() == dialogId && current.messageOwner.edit_date == revision
                && Objects.equals(original, current.messageOwner.message);
    }
}
