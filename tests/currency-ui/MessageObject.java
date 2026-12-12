/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.messenger;

public final class MessageObject {
    public final MessageObject messageOwner = this;
    public String message = "100 USD, 20 EUR";
    public int id = 42;
    public int getId() { return id; }
}
