/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.ventrygram;

import android.app.Activity;
import android.content.ClipboardManager;
import android.os.Bundle;
import android.os.Handler;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.URLSpan;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.inspector.WindowInspector;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;
import java.util.List;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessageObject;

/** Self-contained fixture APK. No Telegram service, network permission or user data. */
public final class CurrencyUiCheck extends Activity {
    private final Handler ui = new Handler(android.os.Looper.getMainLooper());
    private final List<String> initial = List.of("USD", "RUB");
    private CurrencyDialogs flow = new CurrencyDialogs();
    private List<String> saved;
    private boolean valid = true;
    private final MessageObject live = new MessageObject();
    private int step, attempts;
    private static final String TAG = "VentryCurrencyCheck";

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }

    private static void spans() {
        MessageObject msg = new MessageObject();
        SpannableString display = new SpannableString(msg.message);
        display.setSpan(new URLSpan("https://example.invalid"), 0, 7, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        Spanned decorated = (Spanned) CurrencyInlineSpan.decorate(msg, display);
        CurrencyInlineSpan[] links = decorated.getSpans(0, decorated.length(), CurrencyInlineSpan.class);
        check(links.length == 1 && links[0].amount().code.equals("EUR"), "semantic link");
        CurrencyInlineSpan link = links[0];
        check(link.matches(msg, decorated), "valid span");
        check(!link.matches(new MessageObject(), decorated), "recycled message");
        msg.id++;
        check(!link.matches(msg, decorated), "reassigned id");
        msg.id--;
        msg.message += " edited";
        check(!link.matches(msg, decorated), "same amount after edit");
        msg.message = display.toString();
        check(!link.matches(msg, CurrencyInlineSpan.strip(decorated)), "old layout");
        msg.edit_date++;
        check(!link.matches(msg, decorated), "revision with identical amount and text");
        Spanned resumed = (Spanned) CurrencyInlineSpan.decorate(msg, display);
        CurrencyInlineSpan fresh = resumed.getSpans(0, resumed.length(), CurrencyInlineSpan.class)[0];
        check(fresh.matches(msg, resumed) && !link.matches(msg, resumed), "rebind on return");
        msg.messageOwner = null;
        check(!fresh.matches(msg, resumed), "owner detached");
        msg.messageOwner = new MessageObject();
        msg.messageOwner.edit_date = msg.edit_date;
        check(!fresh.matches(msg, resumed), "owner replaced with same id, revision and amount");
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        AndroidUtilities.app = getApplicationContext();
        setContentView(new TextView(this));
        long now = System.currentTimeMillis() / 1000;
        String raw = "{\"result\":\"success\",\"base_code\":\"USD\",\"time_last_update_unix\":" + (now - 60)
                + ",\"time_next_update_unix\":" + (now + 3600) + ",\"rates\":{\"USD\":1,\"EUR\":0.8,\"RUB\":80}}";
        getSharedPreferences("maku_currency_rates_v1", MODE_PRIVATE).edit().putString("snapshot", raw).apply();
        ui.postDelayed(this::tick, 400);
    }

    private <T extends View> T find(View v, Class<T> type, int id) {
        if (type.isInstance(v) && (id == 0 || v.getId() == id)) return type.cast(v);
        if (v instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) v;
            for (int i = 0; i < group.getChildCount(); i++) {
                T child = find(group.getChildAt(i), type, id);
                if (child != null) return child;
            }
        }
        return null;
    }

    private <T extends View> T visible(Class<T> type, int id) {
        for (View root : WindowInspector.getGlobalWindowViews()) {
            if (!root.hasWindowFocus()) continue;
            T result = find(root, type, id);
            if (result != null) return result;
        }
        return null;
    }

    private void picker() {
        CurrencyTargetsDialog.show(this, initial, false, () -> valid, values -> saved = values, flow);
    }

    private void convert() {
        CurrencyRates.show(this, CurrencyAmounts.find("100 USD, 20 EUR"), List.of("RUB", "JPY"),
                false, amount -> valid, () -> { throw new AssertionError("unexpected configure"); }, flow);
    }

    private boolean advance() throws Exception {
        EditText edit = visible(EditText.class, 0);
        Button save = visible(Button.class, android.R.id.button1);
        ListView list = visible(ListView.class, 0);
        switch (step) {
            case 0:
                if (!hasWindowFocus()) return false;
                CurrencyAmountsTest.main(new String[0]);
                CurrencySnapshotTest.main(new String[0]);
                Log.i(TAG, "PASS CurrencyAmountsTest CurrencySnapshotTest");
                CurrencySourceCheck.main(new String[0]);
                spans();
                picker();
                break;
            case 1:
                if (edit == null || save == null) return false;
                edit.setText("ZZZ");
                save.performClick();
                check(edit.getError() != null && saved == null, "unknown ISO");
                edit.setText("GBP");
                visible(Button.class, android.R.id.button2).performClick();
                break;
            case 2:
                if (!hasWindowFocus()) return false;
                check(saved == null, "cancel saved changes");
                picker();
                break;
            case 3:
                if (edit == null || save == null) return false;
                edit.setText("gbp, PLN, GBP");
                save.performClick();
                check(List.of("USD", "RUB", "GBP", "PLN").equals(saved), "save order");
                break;
            case 4:
                if (!hasWindowFocus()) return false;
                convert();
                break;
            case 5:
                if (list == null || list.getChildCount() < 2) return false;
                check("20 EUR".equals(list.getItemAtPosition(1).toString()), "amount selection");
                list.performItemClick(list.getChildAt(1), 1, 1);
                break;
            case 6:
                if (list == null || list.getChildCount() < 2 || list.getCount() != 3) return false;
                check("2,000 RUB".equals(list.getItemAtPosition(1).toString()), "cached conversion");
                check("JPY: unavailable".equals(list.getItemAtPosition(2).toString()), "missing rate");
                list.performItemClick(list.getChildAt(1), 1, 1);
                break;
            case 7:
                if (!hasWindowFocus()) return false;
                check("2,000 RUB".contentEquals(getSystemService(ClipboardManager.class)
                        .getPrimaryClip().getItemAt(0).getText()), "clipboard");
                picker();
                break;
            case 8:
                if (edit == null || save == null) return false;
                valid = false;
                edit.setText("JPY");
                save.performClick();
                check(!saved.contains("JPY"), "invalidated account");
                valid = true;
                break;
            case 9:
                if (!hasWindowFocus()) return false;
                CurrencyRates.showAmount(this, CurrencyAmounts.find("10 USD").get(0), initial,
                        false, a -> valid, () -> {}, flow);
                flow.close();
                convert();
                break;
            case 10:
                check(hasWindowFocus() && list == null && !flow.isOpen(), "late dialog");
                flow = new CurrencyDialogs();
                CurrencyRates.calculator(this, initial, false, () -> valid, flow);
                break;
            case 11:
                if (edit == null || save == null) return false;
                edit.setText("100 USD and 5 EUR");
                save.performClick();
                check(edit.getError() != null, "partial calculator input");
                edit.setText("EUR 20");
                save.performClick();
                break;
            case 12:
                if (list == null || list.getCount() != 3) return false;
                check("25 USD".equals(list.getItemAtPosition(1).toString()), "manual cross rate");
                check("2,000 RUB".equals(list.getItemAtPosition(2).toString()), "manual second target");
                visible(Button.class, android.R.id.button2).performClick();
                break;
            case 13:
                if (edit == null || save == null) return false;
                edit.setText("JPY");
                save.performClick();
                break;
            case 14:
                if (list == null || list.getCount() != 4) return false;
                check("JPY: unavailable".equals(list.getItemAtPosition(3).toString()), "recalculated missing target");
                check(initial.equals(List.of("USD", "RUB")), "calculator mutated settings");
                flow.close();
                Log.i(TAG, "PASS standalone calculator validation conversion and recalculation");
                flow = new CurrencyDialogs();
                CurrencySource revision = new CurrencySource(live);
                AndroidUtilities.holdResult = true;
                CurrencyRates.showAmount(this, CurrencyAmounts.find(live.message).get(0), initial,
                        false, a -> revision.matches(live), () -> {}, flow);
                live.edit_date++;
                break;
            case 15:
                if (!AndroidUtilities.deliverResult()) return false;
                break;
            case 16:
                if (!hasWindowFocus()) return false;
                check(list == null, "previous revision reopened result");
                AndroidUtilities.holdResult = true;
                CurrencyRates.showAmount(this, CurrencyAmounts.find(live.message).get(0), initial,
                        false, a -> valid, () -> {}, flow);
                picker();
                break;
            case 17:
                if (edit == null || !AndroidUtilities.deliverResult()) return false;
                break;
            case 18:
                if (edit == null || save == null) return false;
                check(list == null, "old result replaced newer picker");
                flow.close();
                flow = new CurrencyDialogs();
                CurrencySource reopened = new CurrencySource(live);
                CurrencyRates.showAmount(this, CurrencyAmounts.find(live.message).get(0), initial,
                        false, a -> reopened.matches(live), () -> {}, flow);
                break;
            case 19:
                if (list == null || list.getCount() != 2) return false;
                check("8,000 RUB".equals(list.getItemAtPosition(1).toString()), "rebound amount");
                live.deleted = true;
                list.performItemClick(list.getChildAt(1), 1, 1);
                break;
            case 20:
                if (!hasWindowFocus()) return false;
                check("2,000 RUB".contentEquals(getSystemService(ClipboardManager.class)
                        .getPrimaryClip().getItemAt(0).getText()), "deleted source modified clipboard");
                flow.close();
                Log.i(TAG, "PASS identical edit, new picker, return and deletion");
                Log.i(TAG, "PASS spans picker cache copy cancellation");
                finish();
                return true;
            default: throw new AssertionError("unexpected stage");
        }
        return true;
    }

    private void tick() {
        try {
            if (advance()) { step++; attempts = 0; }
            else if (++attempts > 60) throw new AssertionError("timeout");
            if (step <= 20) ui.postDelayed(this::tick, step == 10 ? 1000 : 200);
        } catch (Throwable failure) {
            Log.e(TAG, "FAIL step " + step, failure);
            finish();
        }
    }
}
