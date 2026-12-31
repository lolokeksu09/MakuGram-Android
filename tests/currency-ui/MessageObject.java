/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.messenger;

public final class MessageObject {
    public MessageObject messageOwner = this;
    public String message = "100 USD, 20 EUR";
    public int id = 42, currentAccount, edit_date;
    public long dialogId = 99L;
    public boolean deleted;
    public int getId() { return messageOwner.id; }
    public long getDialogId() { return messageOwner.dialogId; }
}
