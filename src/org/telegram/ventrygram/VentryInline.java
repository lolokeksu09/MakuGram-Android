// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.ventrygram;

import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.view.View;
import android.widget.TextView;
import androidx.recyclerview.widget.RecyclerView;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.BooleanSupplier;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.ChatMessageCell;

import static org.telegram.messenger.AndroidUtilities.dp;

/**
 * Owned by one ChatActivity. Item decorations reserve actual layout space below the
 * source cell without changing its text, hit regions, links, reactions or copy actions.
 */
public final class VentryInline extends RecyclerView.ItemDecoration implements View.OnAttachStateChangeListener {
    private static final int LIMIT = 8;
    private final LinkedHashMap<Integer, Row> rows = new LinkedHashMap<>();
    private RecyclerView list;
    private final View.OnLayoutChangeListener resized = (v, l, t, r, b, oldL, oldT, oldR, oldB) -> {
        if (v == list && r - l != oldR - oldL && !rows.isEmpty()) refresh();
    };
    private SharedPreferences prefs;
    private long owner;
    private int account;
    private final SharedPreferences.OnSharedPreferenceChangeListener observer = (p, key) -> {
        if (VentryChatActions.Rules.privacyChanged(key) || "v30Work.translator".equals(key)
                || "v30Work.target".equals(key)) clear();
    };

    private final class Row {
        final MessageObject message;
        final Object source;
        final String original, heading;
        final int id, edit, accent;
        final BooleanSupplier allowed;
        final TextView text;
        final Runnable timeout = () -> complete(this, null);
        Runnable cancel;

        Row(MessageObject message, BaseFragment host, String language, BooleanSupplier allowed) {
            this.message = message;
            this.allowed = allowed;
            id = message.getId();
            source = message.messageOwner;
            original = message.messageOwner.message;
            edit = message.messageOwner.edit_date;
            accent = host.getThemedColor(Theme.key_windowBackgroundWhiteBlueText);
            heading = Port120.tr("Перевод", "Translation") + "  ·  " + language;
            text = new TextView(list.getContext());
            text.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
            text.setTextSize(15);
            text.setPaddingRelative(dp(12), dp(8), dp(12), dp(8));
            text.setTextColor(host.getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(14));
            bg.setColor(host.getThemedColor(Theme.key_windowBackgroundWhite));
            text.setBackground(bg);
            text.setText(Port120.tr("Перевод…", "Translating…"));
        }

        boolean current() {
            return message.messageOwner != null && message.messageOwner == source
                    && message.getId() == id && message.messageOwner.edit_date == edit
                    && message.messageOwner.ttl == 0 && message.messageOwner.ttl_period == 0
                    && message.messageOwner.destroyTime == 0 && message.messageOwner.destroyTimeMillis == 0
                    && !message.deleted && !message.translated && !message.messageOwner.noforwards
                    && TextUtils.equals(original, message.messageOwner.message)
                    && TextUtils.equals(original, message.messageText);
        }

        void stop() {
            list.removeCallbacks(timeout);
            if (cancel != null) cancel.run();
            cancel = null;
        }
    }

    boolean toggle(RecyclerView view, BaseFragment host, MessageObject message, SharedPreferences config,
                   String language, String name, BooleanSupplier allowed) {
        if (view == null || !view.isAttachedToWindow() || view.isComputingLayout()
                || message.messageOwner.ttl != 0 || message.messageOwner.ttl_period != 0
                || message.messageOwner.destroyTime != 0 || message.messageOwner.destroyTimeMillis != 0
                || !allowed.getAsBoolean()) return false;
        int a = host.getCurrentAccount();
        long user = Port120.owner(a);
        if (list != view || prefs != config || account != a || owner != user) {
            clear();
            list = view;
            account = a;
            owner = user;
            prefs = config;
            prefs.registerOnSharedPreferenceChangeListener(observer);
            view.addOnAttachStateChangeListener(this);
            view.addOnLayoutChangeListener(resized);
            view.addItemDecoration(this);
        }
        int id = message.getId();
        Row existing = rows.get(id);
        if (existing != null) {
            boolean same = existing.message == message && existing.current();
            remove(id);
            if (same) return true;
        }
        if (rows.size() >= LIMIT) remove(rows.keySet().iterator().next());
        Row row = new Row(message, host, name, allowed);
        rows.put(id, row);
        refresh();
        view.postDelayed(row.timeout, 20_000);
        row.cancel = VentryMessagePanel.request(account, message.getDialogId(), id, language,
                result -> complete(row, result));
        return true;
    }

    private void complete(Row row, String value) {
        if (rows.get(row.id) != row) return;
        row.stop();
        if (!active() || !row.current() || !row.allowed.getAsBoolean()) {
            remove(row.id);
            return;
        }
        if (TextUtils.isEmpty(value) || value.length() > 16384) {
            value = Port120.tr("Не удалось перевести. Повторите команду, чтобы скрыть перевод.",
                    "Translation failed. Repeat the command to hide it.");
        }
        SpannableString display = new SpannableString(row.heading + "\n" + value);
        int h = row.heading.length();
        display.setSpan(new StyleSpan(Typeface.BOLD), 0, h, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        display.setSpan(new RelativeSizeSpan(.85f), 0, h, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        display.setSpan(new ForegroundColorSpan(row.accent),
                0, h, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        row.text.setText(display);
        refresh();
    }

    private boolean active() {
        return list != null && list.isAttachedToWindow() && account == UserConfig.selectedAccount
                && owner > 0 && Port120.owner(account) == owner
                && !SharedConfig.appLocked && !SharedConfig.isWaitingForPasscodeEnter;
    }

    private void refresh() {
        RecyclerView target = list;
        if (target == null) return;
        if (target.isComputingLayout()) target.post(() -> { if (list == target) refresh(); });
        else target.invalidateItemDecorations();
    }

    private Row match(View child) {
        if (!(child instanceof ChatMessageCell cell) || cell.getCurrentMessagesGroup() != null) return null;
        MessageObject message = cell.getMessageObject();
        if (message == null || message.messageOwner == null) return null;
        Row row = rows.get(message.getId());
        return row != null && message == row.message && row.current() ? row : null;
    }

    @Override public void getItemOffsets(Rect out, View child, RecyclerView parent, RecyclerView.State state) {
        out.setEmpty();
        if (rows.isEmpty() || parent != list || !active()) return;
        Row row = match(child);
        if (row == null || !row.allowed.getAsBoolean()) return;
        int width = Math.max(1, Math.min(dp(432), parent.getWidth() - dp(60)));
        row.text.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        row.text.layout(0, 0, width, row.text.getMeasuredHeight());
        out.bottom = row.text.getMeasuredHeight() + dp(8);
    }

    @Override public void onDraw(Canvas canvas, RecyclerView parent, RecyclerView.State state) {
        if (rows.isEmpty() || parent != list || !active()) return;
        for (int i = 0; i < parent.getChildCount(); i++) {
            View child = parent.getChildAt(i);
            Row row = match(child);
            if (row == null || child.getAlpha() == 0 || row.text.isLayoutRequested()) continue;
            // RecyclerView can pre-layout an old cell while its new offsets are pending.
            // Never paint a translation over the next message.
            if (parent.getLayoutManager() == null
                    || parent.getLayoutManager().getBottomDecorationHeight(child) < row.text.getHeight()) continue;
            float y = child.getY() + child.getHeight() + dp(3);
            int width = row.text.getWidth();
            if (width <= 0 || y > parent.getHeight() || y + row.text.getHeight() < 0) continue;
            float x = row.message.isOutOwner() ? parent.getWidth() - width - dp(10)
                    : Math.min(dp(46), Math.max(dp(10), ((ChatMessageCell) child).getBackgroundDrawableLeft()));
            canvas.save();
            canvas.translate(x + child.getTranslationX(), y);
            row.text.draw(canvas);
            canvas.restore();
        }
    }

    public void remove(int id) {
        Row row = rows.remove(id);
        if (row == null) return;
        row.stop();
        refresh();
    }

    public void removed(List<Integer> ids) {
        if (rows.isEmpty() || ids == null) return;
        for (Integer id : ids) if (id != null) remove(id);
    }

    @Override public void onViewAttachedToWindow(View view) {}
    @Override public void onViewDetachedFromWindow(View view) { if (view == list) clear(); }

    // TalkBack uses a real dialog instead of a decoration. Dismissal cancels its request on detach.
    private Runnable dismissPanel;

    void trackPanel(Runnable dismiss) {
        if (dismissPanel != null) dismissPanel.run();
        dismissPanel = dismiss;
    }

    public void clear() {
        if (dismissPanel != null) {
            dismissPanel.run();
            dismissPanel = null;
        }
        if (list == null) return;
        for (Row row : rows.values()) row.stop();
        rows.clear();
        prefs.unregisterOnSharedPreferenceChangeListener(observer);
        prefs = null;
        RecyclerView old = list;
        list = null;
        old.removeOnAttachStateChangeListener(this);
        old.removeOnLayoutChangeListener(resized);
        if (old.isComputingLayout()) old.post(() -> old.removeItemDecoration(this));
        else old.removeItemDecoration(this);
    }
}
