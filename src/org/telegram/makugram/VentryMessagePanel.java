// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.makugram;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.provider.CalendarContract;
import android.text.TextUtils;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;
import java.util.Calendar;
import java.util.function.BooleanSupplier;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessagesController;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tlgen.TLMethod_messages_translateText;

/** Text in this view never replaces MessageObject.messageText or the user's draft. */
final class VentryMessagePanel {
    private VentryMessagePanel() {}

    static void translate(int account, long peer, int id, String language, TextView label,
                          BooleanSupplier allowed, Runnable fallback) {
        if (!allowed.getAsBoolean() || !label.isAttachedToWindow()) return;
        TLMethod_messages_translateText request = new TLMethod_messages_translateText();
        request.flags = 1;
        request.peer = MessagesController.getInstance(account).getInputPeer(peer);
        if (request.peer == null) {
            fallback.run();
            return;
        }
        request.id = new java.util.ArrayList<>();
        request.id.add(id);
        request.to_lang = language;
        ConnectionsManager network = ConnectionsManager.getInstance(account);
        class Pending implements View.OnAttachStateChangeListener, Runnable {
            int token;
            boolean finished;
            boolean finish(boolean cancel) {
                if (finished) return false;
                finished = true;
                label.removeOnAttachStateChangeListener(this);
                label.removeCallbacks(this);
                if (cancel && token != 0) network.cancelRequest(token, true);
                return label.isAttachedToWindow() && allowed.getAsBoolean();
            }
            @Override public void run() { if (finish(true)) fallback.run(); }
            @Override public void onViewAttachedToWindow(View view) {}
            @Override public void onViewDetachedFromWindow(View view) { finish(true); }
        }
        Pending pending = new Pending();
        label.addOnAttachStateChangeListener(pending);
        label.postDelayed(pending, 20_000);
        pending.token = network.sendRequestTyped(request, AndroidUtilities::runOnUIThread, (response, error) -> {
            if (!pending.finish(false)) return;
            if (error != null || response == null || response.result == null || response.result.isEmpty()
                    || response.result.get(0) == null || TextUtils.isEmpty(response.result.get(0).text)) {
                fallback.run();
                return;
            }
            label.setText(response.result.get(0).text);
        });
    }

    /** Opens the calendar editor. No silent calendar writes, message contents or names. */
    static void calendar(Activity activity, long peer, int id, int choice) {
        Calendar clock = Calendar.getInstance();
        if (choice == 0) {
            clock.add(Calendar.HOUR_OF_DAY, 1);
        } else {
            clock.add(Calendar.DAY_OF_YEAR, choice == 1 ? 1 : 7);
            clock.set(Calendar.HOUR_OF_DAY, 9);
            clock.set(Calendar.MINUTE, 0);
        }
        String link = "tg://openmessage?" + (peer > 0 ? "user_id=" + peer : "chat_id=" + (-peer)) + "&message_id=" + id;
        Intent intent = new Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
                .putExtra(CalendarContract.Events.TITLE, Port120.tr("Вернуться к сообщению", "Revisit message"))
                .putExtra(CalendarContract.Events.DESCRIPTION, link)
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, clock.getTimeInMillis())
                .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, clock.getTimeInMillis() + 15 * 60_000L);
        try {
            activity.startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            Toast.makeText(activity, Port120.tr("Установите приложение календаря", "No calendar app available"),
                    Toast.LENGTH_SHORT).show();
        }
    }
}
