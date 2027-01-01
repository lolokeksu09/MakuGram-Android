/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.ventrygram;

import org.telegram.messenger.MessageObject;

/** Exercise the same source guard on the host JVM and the isolated Android fixture. */
public final class CurrencySourceCheck {
    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }

    public static void main(String[] args) {
        MessageObject msg = new MessageObject();
        CurrencySource initial = new CurrencySource(msg);
        check(initial.matches(msg), "initial message");
        check(!initial.matches(null) && !initial.matches(new MessageObject()), "recycled message");
        msg.messageOwner = null;
        check(!initial.matches(msg), "detached owner");
        msg.messageOwner = new MessageObject();
        check(!initial.matches(msg), "replacement with same id and text");
        CurrencySource next = new CurrencySource(msg);
        check(next.matches(msg), "fresh binding after replacement");
        msg.messageOwner.message += " edited";
        check(!next.matches(msg), "edit outside amount");
        msg.messageOwner.message = msg.message;
        msg.messageOwner.edit_date++;
        check(!next.matches(msg), "edited back to identical text");
        CurrencySource live = new CurrencySource(msg);
        check(live.matches(msg), "new revision");
        msg.currentAccount++;
        check(!live.matches(msg), "account change");
        msg.currentAccount--;
        msg.messageOwner.dialogId++;
        check(!live.matches(msg), "dialog change");
        msg.messageOwner.dialogId--;
        msg.messageOwner.id++;
        check(!live.matches(msg), "id reassigned");
        msg.messageOwner.id--;
        msg.deleted = true;
        check(!live.matches(msg), "deleted");
    }
}
