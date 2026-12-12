/* SPDX-License-Identifier: GPL-3.0-only */
// Isolated test adapter for the three Telegram services used by the dialogs.
package org.telegram.messenger;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;

public final class AndroidUtilities {
    public static Context app;
    public static int dp(float value) {
        return Math.round(value * app.getResources().getDisplayMetrics().density);
    }
    public static void runOnUIThread(Runnable task) {
        new android.os.Handler(app.getMainLooper()).post(task);
    }
    public static void addToClipboard(CharSequence text) {
        app.getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("test", text));
    }
}
