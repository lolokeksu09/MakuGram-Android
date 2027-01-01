// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.ventrygram;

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
        class Pending implements View.OnAttachStateChangeListener, Runnable {
            Runnable cancelRequest;
            boolean finished;
            boolean finish(boolean cancel) {
                if (finished) return false;
                finished = true;
                label.removeOnAttachStateChangeListener(this);
                label.removeCallbacks(this);
                if (cancel && cancelRequest != null) cancelRequest.run();
                return label.isAttachedToWindow() && allowed.getAsBoolean();
            }
            @Override public void run() { if (finish(true)) fallback.run(); }
            @Override public void onViewAttachedToWindow(View view) {}
            @Override public void onViewDetachedFromWindow(View view) { finish(true); }
        }
        Pending pending = new Pending();
        label.addOnAttachStateChangeListener(pending);
        label.postDelayed(pending, 20_000);
        pending.cancelRequest = request(account, peer, id, language, value -> {
            if (!pending.finish(false)) return;
            if (value == null) fallback.run();
            else label.setText(value);
        });
    }

    /** The translated text stays in memory. All callbacks and cancellation run on the UI thread. */
    static Runnable request(int account, long peer, int id, String language,
                            java.util.function.Consumer<String> result) {
        final boolean[] done = {false};
        TLMethod_messages_translateText request = new TLMethod_messages_translateText();
        request.flags = 1;
        request.peer = MessagesController.getInstance(account).getInputPeer(peer);
        if (request.peer == null) {
            result.accept(null);
            return () -> {};
        }
        request.id = new java.util.ArrayList<>();
        request.id.add(id);
        request.to_lang = language;
        ConnectionsManager network = ConnectionsManager.getInstance(account);
        int token = network.sendRequestTyped(request, AndroidUtilities::runOnUIThread, (response, error) -> {
            if (done[0]) return;
            done[0] = true;
            if (error != null || response == null || response.result == null || response.result.isEmpty()
                    || response.result.get(0) == null || TextUtils.isEmpty(response.result.get(0).text)) {
                result.accept(null);
                return;
            }
            result.accept(response.result.get(0).text);
        });
        return () -> {
            if (done[0]) return;
            done[0] = true;
            if (token != 0) network.cancelRequest(token, true);
        };
    }

    /** Opens the calendar editor. No silent calendar writes, message contents or names. */
    static void calendar(Activity activity, int account, long owner, long peer, int id, int choice) {
        if (owner <= 0 || owner != Port120.owner(account) || peer == 0 || id <= 0 || choice < 0 || choice > 2) return;
        Calendar clock = Calendar.getInstance();
        if (choice == 0) {
            clock.add(Calendar.HOUR_OF_DAY, 1);
        } else {
            clock.add(Calendar.DAY_OF_YEAR, choice == 1 ? 1 : 7);
            clock.set(Calendar.HOUR_OF_DAY, 9);
            clock.set(Calendar.MINUTE, 0);
        }
        clock.set(Calendar.SECOND, 0);
        clock.set(Calendar.MILLISECOND, 0);
        String link = VentryReminder.create(activity, account, owner, peer, id, clock.getTimeInMillis());
        if (link == null) return;
        Intent intent = new Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
                .putExtra(CalendarContract.Events.TITLE, Port120.tr("Вернуться к сообщению", "Revisit message"))
                .putExtra(CalendarContract.Events.DESCRIPTION, link)
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, clock.getTimeInMillis())
                .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, clock.getTimeInMillis() + 15 * 60_000L);
        try {
            activity.startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            VentryReminder.discard(activity, owner, link);
            Toast.makeText(activity, Port120.tr("Установите приложение календаря", "No calendar app available"),
                    Toast.LENGTH_SHORT).show();
        }
    }
}
