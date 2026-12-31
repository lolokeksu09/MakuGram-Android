/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.TextUtils;
import android.text.format.Formatter;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.HashMap;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.DownloadController;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.ImageLoader;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ChatActivity;

/** Uses the Telegram download store and FileLoader. No filesystem enumeration, copying or deletion. */
final class VentryDownloads {
    private static final int PAGE = 10;
    private final MakuSettingsActivity host;
    private final Context context;
    private final int account;
    private final DownloadController controller;
    private final FileLoader loader;
    private final LinearLayout files;
    private final ArrayList<MessageObject> queue = new ArrayList<>();
    private final ArrayList<MessageObject> recent = new ArrayList<>();
    private VentryMetrics metrics = new VentryMetrics();
    private TextView speed, totals, empty;
    private int page;

    VentryDownloads(MakuSettingsActivity host) {
        this.host = host;
        context = host.content.getContext();
        account = host.getCurrentAccount();
        controller = DownloadController.getInstance(account);
        loader = FileLoader.getInstance(account);
        files = new LinearLayout(context);
        files.setOrientation(LinearLayout.VERTICAL);
    }
    private String tr(String ru, String en) { return host.tr(ru, en); }
    private String size(long bytes) { return Formatter.formatShortFileSize(context, bytes); }
    private boolean current() {
        return host.accountValid() && UserConfig.selectedAccount == account && host.content != null
                && files.getParent() == host.content && !MakuSettings.streamerForAccount(context, account);
    }
    void render() {
        host.label(tr("Скорость загрузки", "Download speed"), true);
        speed = host.label("—", false);
        speed.setTextSize(25);
        speed.setTextColor(host.getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
        totals = host.label("", false);
        host.label(tr("Очередь и недавние файлы", "Queue and recent files"), true);
        empty = host.label("", false);
        host.content.addView(files, new LinearLayout.LayoutParams(-1, -2));
        host.label(tr("Сеть и хранилище", "Network and storage"), true);
    }
    void clear() {
        queue.clear();
        recent.clear();
        files.removeAllViews();
        speed.setText("—");
        totals.setText("");
        empty.setVisibility(View.VISIBLE);
        empty.setText("");
    }
    void restart() { metrics = new VentryMetrics(); }
    private boolean allowed(MessageObject m) {
        if (m == null || m.currentAccount != account || m.messageOwner == null || m.getDocument() == null
                || m.isSecretMedia() || m.isEphemeral() || m.isSponsored() || m.isStory()) return false;
        long did = m.getDialogId();
        if (!DialogObject.isUserDialog(did) && !DialogObject.isChatDialog(did)) return false;
        return !MakuDialogs.isSecret(account, did) && !MakuSettings.shouldConcealMessage(context, account, m)
                && !MakuSettings.isFullyHiddenIncomingMessage(context, account, m)
                && !MakuSettings.hideOrdinaryHistoryMessage(context, account, did < 0, m);
    }
    private static void set(TextView text, String value) {
        if (!value.contentEquals(text.getText())) text.setText(value);
    }
    void refresh() {
        if (!current()) {
            clear();
            empty.setText(tr("Список скрыт в режиме стримера", "List hidden in streamer mode"));
            return;
        }
        queue.clear(); recent.clear();
        int active = 0;
        long bytes = 0;
        HashMap<String, Long> counters = new HashMap<>();
        for (MessageObject m : controller.downloadingFiles) if (allowed(m)) {
            queue.add(m);
            String key = m.getFileName();
            if (TextUtils.isEmpty(key) || !loader.isLoadingFile(key)) continue;
            active++;
            long[] p = ImageLoader.getInstance().getFileProgressSizes(key);
            if (p != null && p.length > 0) counters.put(key, p[0]);
        }
        for (MessageObject m : controller.recentDownloadingFiles) if (allowed(m)) {
            recent.add(m);
            bytes += Math.max(0, m.getSize());
        }
        long rate = metrics.bytesPerSecond(SystemClock.elapsedRealtime(), counters);
        set(speed, rate < 0 && active != 0 ? tr("Измерение…", "Measuring…") : size(Math.max(0, rate)) + tr("/с", "/s"));
        set(totals, tr("Активно ", "Active ") + active + tr("  ·  На паузе ", "  ·  Paused ") + (queue.size() - active)
                + tr("\nНедавние файлы ", "\nRecent files ") + recent.size() + "  ·  " + size(bytes));
        int count = queue.size() + recent.size();
        empty.setVisibility(count == 0 ? View.VISIBLE : View.GONE);
        if (count == 0) set(empty, tr("Здесь появятся документы и видео, которые вы загрузите из чатов.",
                "Documents and videos downloaded from chats will appear here."));
        page = Math.min(page, Math.max(0, (count - 1) / PAGE));
        int child = 0;
        for (int i = page * PAGE; i < Math.min(count, page * PAGE + PAGE); i++) {
            boolean pending = i < queue.size();
            MessageObject m = pending ? queue.get(i) : recent.get(i - queue.size());
            TextView row = row(child++);
            if (row.getTag() != m) {
                row.setTag(m);
                row.setOnClickListener(v -> actions(m));
            }
            String name = m.getDocumentName();
            if (TextUtils.isEmpty(name)) name = tr("Файл", "File");
            String status = tr("Загружено", "Downloaded");
            if (pending) {
                String key = m.getFileName();
                Float progress = ImageLoader.getInstance().getFileProgress(key);
                status = loader.isLoadingFile(key) ? (progress == null ? tr("В очереди", "Queued") : Math.round(progress * 100) + "%")
                        : tr("На паузе", "Paused");
            }
            set(row, name.replace('\n', ' ') + "\n" + status + "  ·  " + size(m.getSize()));
        }
        if (page > 0) nav(child++, -1, tr("Назад", "Previous"));
        if ((page + 1) * PAGE < count) nav(child++, 1, tr("Далее", "Next"));
        if (files.getChildCount() > child) files.removeViews(child, files.getChildCount() - child);
    }
    private void nav(int index, int delta, String name) {
        TextView row = row(index);
        row.setTag(null);
        set(row, name);
        row.setOnClickListener(v -> { if (current()) { page += delta; refresh(); } });
    }
    private TextView row(int index) {
        if (index < files.getChildCount()) return (TextView) files.getChildAt(index);
        TextView line = new TextView(context);
        line.setTextColor(host.getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
        line.setTextSize(15);
        line.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        line.setMaxLines(3);
        line.setEllipsize(TextUtils.TruncateAt.END);
        line.setMinHeight(AndroidUtilities.dp(54));
        line.setFocusable(true);
        int p = AndroidUtilities.dp(15);
        line.setPadding(p, p, p, p);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(host.getThemedColor(Theme.key_windowBackgroundWhite));
        bg.setCornerRadius(p);
        line.setBackground(bg);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = AndroidUtilities.dp(4);
        files.addView(line, params);
        return line;
    }
    private boolean valid(MessageObject m) {
        return current() && !host.isPaused() && host.getParentActivity() != null && allowed(m)
                && (controller.downloadingFiles.contains(m) || controller.recentDownloadingFiles.contains(m));
    }
    private void actions(MessageObject m) {
        if (!valid(m)) return;
        boolean pending = controller.downloadingFiles.contains(m);
        boolean active = loader.isLoadingFile(m.getFileName());
        ArrayList<String> items = new ArrayList<>();
        items.add(tr("Открыть в чате", "Open in chat"));
        if (pending) {
            items.add(active ? tr("Приостановить", "Pause") : tr("Продолжить", "Resume"));
            if (queue.indexOf(m) > 0) items.add(tr("В начало очереди", "Move to front"));
        }
        host.showDialog(new AlertDialog.Builder(host.getParentActivity())
                .setTitle(tr("Действия с файлом", "File actions"))
                .setItems(items.toArray(new String[0]), (dialog, which) -> {
                    if (!valid(m)) return;
                    if (which == 0) {
                        long did = m.getDialogId();
                        Bundle args = new Bundle();
                        args.putLong(did > 0 ? "user_id" : "chat_id", Math.abs(did));
                        if (m.getId() > 0) args.putInt("message_id", m.getId());
                        if (!host.getMessagesController().checkCanOpenChat(args, host)) return;
                        ChatActivity chat = new ChatActivity(args);
                        chat.setCurrentAccount(account);
                        host.presentFragment(chat);
                    } else if (controller.downloadingFiles.contains(m)) {
                        if (which == 1 && active == loader.isLoadingFile(m.getFileName())) {
                            if (active) loader.cancelLoadFile(m.getDocument());
                            else {
                                m.putInDownloadsStore = true;
                                loader.loadFile(m.getDocument(), m, FileLoader.PRIORITY_LOW, 0);
                                controller.updateFilesLoadingPriority();
                            }
                        } else if (which == 2 && queue.indexOf(m) > 0 && valid(queue.get(0))) {
                            controller.swapLoadingPriority(m, queue.get(0));
                        }
                        refresh();
                    }
                }).create());
    }
}
