/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.ventrygram;

import android.app.Dialog;

/** A single UI-thread conversion flow. Never reopen a flow after the chat has paused. */
public final class CurrencyDialogs {
    private Dialog current;
    private boolean closed;

    public boolean isOpen() { return !closed; }

    /** A dismissed progress dialog can still have queued work on the UI thread. */
    boolean showing(Dialog dialog) {
        return !closed && current == dialog && dialog.isShowing();
    }

    void present(Dialog dialog) {
        if (closed) return;
        if (current != null && current.isShowing()) current.dismiss();
        current = dialog;
        dialog.setOnDismissListener(ignored -> {
            if (current == dialog) current = null;
        });
        dialog.show();
    }

    public void close() {
        closed = true;
        Dialog previous = current;
        current = null;
        if (previous != null && previous.isShowing()) previous.cancel();
    }
}
