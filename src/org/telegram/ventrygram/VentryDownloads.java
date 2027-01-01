/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.ventrygram;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.TextUtils;
import android.text.format.Formatter;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.DownloadController;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.ImageLoader;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.CacheControlActivity;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.DataAutoDownloadActivity;

/** Uses the Telegram download store and FileLoader. No filesystem enumeration, copying or deletion. */
final class VentryDownloads {
    private static final int PAGE = 10;
    private final VentrySettingsActivity host;
    private final Context context;
    private final int account;
    private final DownloadController controller;
    private final FileLoader loader;
    private final LinearLayout files;
    private final ArrayList<MessageObject> queue = new ArrayList<>();
    private final ArrayList<MessageObject> recent = new ArrayList<>();
    private VentryMetrics metrics = new VentryMetrics();
    private TextView speed, totals, empty;
    private static final String WIFI = "v30DownloadWifi";
    private Button filters, scanButton, budget;
    private TextView result;
    private Thread scan;
    private int page, filter;

    VentryDownloads(VentrySettingsActivity host) {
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
    private android.widget.CheckBox wifi;
    private final HashMap<String, Long> tracked = new HashMap<>();

    private boolean attached() {
        return host.accountValid() && UserConfig.selectedAccount == account && host.content != null
                && files.getParent() == host.content;
    }
    private boolean current() {
        return attached() && !VentrySettings.streamerForAccount(context, account);
    }
    int render() {
        host.label(tr("Скорость загрузки", "Download speed"), true);
        speed = host.label("—", false);
        speed.setTextSize(25);
        speed.setTextColor(host.getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
        totals = host.label("", false);
        host.label(tr("Управление загрузками", "Manage downloads"), true).setTag("downloads-actions");
        filters = host.action(R.drawable.msg_list, filterNames()[0], this::chooseFilter);
        host.button(tr("Действия с очередью", "Queue actions"), this::bulk);
        Button limit = host.action(R.drawable.msg_speed, limitTitle(), this::chooseLimit);
        limit.setTag("downloads-bandwidth");
        host.label(tr("Лимит не затрагивает стриминг, голосовые и миниатюры.",
                "Streaming, voice notes and thumbnails are exempt."), false);
        host.label(tr("Очередь и недавние файлы", "Queue and recent files"), true);
        empty = host.label("", false);
        host.content.addView(files, new LinearLayout.LayoutParams(-1, -2));
        int analysis = host.content.getChildCount();
        host.action(R.drawable.msg_search, tr("Медиагалерея", "Media gallery"),
                () -> VentryFeed.open(host, true)).setTag("downloads-gallery");
        scanButton = host.action(R.drawable.msg_stats, scanTitle(), this::inspect);
        result = host.label("", false);
        result.setVisibility(View.GONE);
        host.label(tr("Проверяется до 256 недавних файлов на устройстве. Для сравнения читается до 512 МБ. Ничего не удаляется.",
                "Checks up to 256 recent files on this device. Reads up to 512 MB for comparison. Nothing is deleted."), false);
        budget = host.action(R.drawable.msg_speed, budgetTitle(), () -> budget(budget));
        budget.setTag("downloads-budget");
        host.action(R.drawable.msg_settings, tr("Управление кешем", "Manage cache"), () -> open(new CacheControlActivity())).setTag("downloads-cache");
        host.fold(analysis, "downloads-storage", tr("Файлы и кеш", "Files and cache"));
        int network = host.content.getChildCount();
        wifi = host.toggle(tr("Продолжать только по Wi-Fi или кабелю", "Resume only on Wi-Fi or Ethernet"), wifiOnly());
        wifi.setOnCheckedChangeListener((view, on) -> {
            // This preference does not expose file information, even in streamer mode.
            if (attached() && !host.isPaused() && host.getParentActivity() != null && on != wifiOnly()) {
                VentrySettings.prefs(context, host.userId).edit().putBoolean(WIFI, on).apply();
            }
            boolean saved = wifiOnly();
            if (view.isChecked() != saved) view.setChecked(saved);
        });
        host.label(tr("Ограничение действует при запуске из этого раздела. Текущие загрузки продолжатся при смене сети.",
                "Applies when starting here. Ongoing transfers continue if your connection changes."), false);
        host.button(tr("Лимиты автозагрузки по сети", "Auto-download limits by network"), () -> {
            if (ready()) host.showDialog(new AlertDialog.Builder(host.getParentActivity())
                    .setTitle(tr("Автозагрузка", "Auto-download"))
                    .setItems(new String[]{tr("Мобильная сеть", "Mobile data"), "Wi-Fi", tr("Роуминг", "Roaming")},
                            (dialog, index) -> open(new DataAutoDownloadActivity(index))).create());
        });
        return network;
    }
    private static int cacheLimit() {
        return SharedConfig.getPreferences().getInt("cache_limit", Integer.MAX_VALUE);
    }

    private String cacheName(int limit) {
        if (limit == Integer.MAX_VALUE) return tr("без лимита", "unlimited");
        if (limit == 1) return tr("300 МБ", "300 MB");
        return limit + tr(" ГБ", " GB");
    }

    // StatFs only, off the UI thread, on the volume Telegram chose for its cache.
    // No directory walk. Telegram's existing daily job remains the only evictor.
    private void budget(Button button) {
        if (!ready() || !button.isEnabled()) return;
        final int prior = cacheLimit();
        final String volume = SharedConfig.storageCacheDir;
        button.setEnabled(false);
        org.telegram.messenger.Utilities.cacheClearQueue.postRunnable(() -> {
            long available = -1, capacity = 0;
            try {
                ArrayList<File> roots = AndroidUtilities.getRootDirs();
                File target = roots.get(0);
                if (!TextUtils.isEmpty(volume)) for (File root : roots) {
                    if (root.getAbsolutePath().startsWith(volume) && root.canWrite()) {
                        target = root;
                        break;
                    }
                }
                android.os.StatFs stat = new android.os.StatFs(target.getPath());
                available = stat.getAvailableBytes();
                capacity = stat.getTotalBytes();
            } catch (RuntimeException unavailable) { /* Detachable storage may be offline. */ }
            final long free = available;
            final int suggested = StorageBudget.suggest(capacity, free);
            AndroidUtilities.runOnUIThread(() -> {
                button.setEnabled(true);
                if (!ready() || host.content.findViewWithTag("downloads-budget") != button) return;
                if (suggested == 0 || cacheLimit() != prior || !TextUtils.equals(volume, SharedConfig.storageCacheDir)) {
                    android.widget.Toast.makeText(context, tr("Проверьте хранилище и повторите попытку",
                            "Check storage and try again"), android.widget.Toast.LENGTH_SHORT).show();
                    return;
                }
                boolean stricter = suggested < prior;
                String message = tr("Свободно  ·  ", "Available  ·  ") + size(free)
                        + tr("\nСейчас  ·  ", "\nCurrent  ·  ") + cacheName(prior)
                        + (stricter ? tr("\nРекомендуемый лимит  ·  ", "\nSuggested limit  ·  ") + cacheName(suggested)
                        : tr("\nТекущий лимит уже подходит.", "\nYour current limit is already suitable."))
                        + tr("\n\nЛимит общий для всех аккаунтов. При плановой очистке Telegram удаляет давно не открывавшиеся файлы из кеша. Повторная загрузка возможна, пока оригинал доступен. Изменить лимит можно в управлении кешем.",
                        "\n\nThis limit affects all accounts. Telegram periodically removes older cached files. You can download them again while the originals are available. Adjust the limit in Manage cache.");
                AlertDialog.Builder dialog = new AlertDialog.Builder(host.getParentActivity())
                        .setTitle(tr("Умная очистка кеша", "Smart cache cleanup"))
                        .setMessage(message).setNegativeButton(tr("Отмена", "Cancel"), null);
                if (stricter) dialog.setPositiveButton(tr("Установить ", "Set ") + cacheName(suggested), (d, w) -> {
                    if (!ready() || host.content.findViewWithTag("downloads-budget") != button || cacheLimit() != prior
                            || !TextUtils.equals(volume, SharedConfig.storageCacheDir)) return;
                    SharedConfig.getPreferences().edit().putInt("cache_limit", suggested).apply();
                    button.setText(budgetTitle());
                });
                else dialog.setPositiveButton(tr("Управление кешем", "Manage cache"), (d,w) -> open(new CacheControlActivity()));
                host.showDialog(dialog.create());
            });
        });
    }

    private String budgetTitle() {
        return tr("Умная очистка кеша  ·  ", "Smart cache cleanup  ·  ") + cacheName(cacheLimit());
    }

    private String speedLabel(int kb) {
        if (kb == 0) return tr("Без лимита", "Unlimited");
        return kb < 1024 ? kb + tr(" КиБ/с", " KiB/s") : (kb / 1024) + tr(" МиБ/с", " MiB/s");
    }
    private String limitTitle() {
        int value = VentryBandwidth.limit(VentrySettings.prefs(context, host.userId));
        return tr("Скорость файлов  ·  ", "File rate  ·  ") + speedLabel(value);
    }
    private void chooseLimit() {
        if (!ready()) return;
        String[] names = new String[TransferPace.LIMITS.length];
        for (int i = 0; i < names.length; i++) names[i] = speedLabel(TransferPace.LIMITS[i]);
        host.showDialog(new AlertDialog.Builder(host.getParentActivity())
                .setTitle(tr("Ограничение скорости", "Speed limit"))
                .setItems(names, (dialog, index) -> {
                    if (!ready() || index < 0 || index >= names.length) return;
                    VentrySettings.prefs(context, host.userId).edit().putInt(VentryBandwidth.KEY, TransferPace.LIMITS[index]).apply();
                    Button limit = host.content.findViewWithTag("downloads-bandwidth");
                    if (limit != null) limit.setText(limitTitle());
                }).create());
    }
    private boolean transferring;
    boolean transferring() { return transferring; }

    void clear() {
        transferring = false;
        tracked.clear();
        metrics = new VentryMetrics();
        cancelScan();
        queue.clear();
        recent.clear();
        files.removeAllViews();
        speed.setText("—");
        totals.setText("");
        empty.setVisibility(View.VISIBLE);
        empty.setText("");
    }
    void restart() {
        tracked.clear();
        metrics = new VentryMetrics();
        if (attached()) wifi.setChecked(wifiOnly());
        if (budget != null) budget.setText(budgetTitle());
    }
    private boolean allowed(MessageObject m) {
        if (m == null || m.currentAccount != account || m.messageOwner == null || m.getDocument() == null
                || m.isSecretMedia() || m.isEphemeral() || m.isSponsored() || m.isStory()) return false;
        long did = m.getDialogId();
        if (!DialogObject.isUserDialog(did) && !DialogObject.isChatDialog(did)) return false;
        return !VentryDialogs.isSecret(account, did) && !VentrySettings.shouldConcealMessage(context, account, m)
                && !VentrySettings.isFullyHiddenIncomingMessage(context, account, m)
                && !VentrySettings.hideOrdinaryHistoryMessage(context, account, did < 0, m);
    }
    private static void set(TextView text, String value) {
        if (!value.contentEquals(text.getText())) text.setText(value);
    }
    // Only track eligible files from this page and account. Queue notifications
    // let short transfers contribute even if they finish before the next UI tick.
    void event(int id, Object[] args) {
        if (id == NotificationCenter.onDownloadingFilesChanged) {
            if (!current()) return;
            for (MessageObject m : controller.downloadingFiles) {
                if (m == null || m.getDocument() == null) continue;
                String key = m.getFileName();
                if (TextUtils.isEmpty(key) || tracked.containsKey(key) || !loader.isLoadingFile(key)
                        || !allowed(m) || !matches(m,true)) continue;
                tracked.put(key, m.getSize());
                long[] progress = ImageLoader.getInstance().getFileProgressSizes(key);
                if (progress != null && progress.length > 0) metrics.progress(key, progress[0], false);
            }
            return;
        }
        if (args.length == 0 || !(args[0] instanceof String key) || !tracked.containsKey(key)) return;
        if (id == NotificationCenter.fileLoadProgressChanged && args.length > 1 && args[1] instanceof Number bytes) {
            metrics.progress(key, bytes.longValue(), false);
        } else if (id == NotificationCenter.fileLoaded) {
            metrics.progress(key, tracked.remove(key), true);
        } else if (id == NotificationCenter.fileLoadFailed) {
            tracked.remove(key);
            metrics.progress(key, 0, true);
        }
    }

    void refresh() {
        if (!current()) {
            clear();
            empty.setText(tr("Список скрыт в режиме стримера", "List hidden in streamer mode"));
            return;
        }
        queue.clear(); recent.clear(); tracked.clear();
        int active = 0;
        long bytes = 0;
        HashMap<String, Long> counters = new HashMap<>();
        for (MessageObject m : controller.downloadingFiles) if (allowed(m) && matches(m, true)) {
            queue.add(m);
            String key = m.getFileName();
            if (TextUtils.isEmpty(key) || !loader.isLoadingFile(key)) continue;
            active++;
            tracked.put(key, m.getSize());
            long[] p = ImageLoader.getInstance().getFileProgressSizes(key);
            if (p != null && p.length > 0) counters.put(key, p[0]);
        }
        for (MessageObject m : controller.recentDownloadingFiles) if (allowed(m) && matches(m, false)) {
            recent.add(m);
            bytes += Math.max(0, m.getSize());
        }
        transferring = active > 0;
        long rate = metrics.bytesPerSecond(SystemClock.elapsedRealtime(), counters);
        if (active > 0 && counters.isEmpty() && rate == 0) rate = -1;
        set(speed, rate < 0 && active != 0 ? tr("Измерение…", "Measuring…") : size(Math.max(0, rate)) + tr("/с", "/s"));
        set(totals, tr("Активно ", "Active ") + active + tr("  ·  На паузе ", "  ·  Paused ") + (queue.size() - active)
                + tr("\nНедавние файлы ", "\nRecent files ") + recent.size() + "  ·  " + size(bytes));
        int count = queue.size() + recent.size();
        empty.setVisibility(count == 0 ? View.VISIBLE : View.GONE);
        if (count == 0) set(empty, filter != 0 ? tr("По этому фильтру файлов нет", "No files match this filter") : tr("Здесь появятся документы и видео, которые вы загрузите из чатов.",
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
            String name = name(m);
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
                            if (!active && !canResume()) return;
                            transfer(m, active);
                            if (!active) controller.updateFilesLoadingPriority();
                        } else if (which == 2 && queue.indexOf(m) > 0 && valid(queue.get(0))) {
                            controller.swapLoadingPriority(m, queue.get(0));
                        }
                        refresh();
                    }
                }).create());
    }

    private boolean ready() {
        return current() && !host.isPaused() && host.getParentActivity() != null;
    }
    private void open(org.telegram.ui.ActionBar.BaseFragment page) {
        if (!ready()) return;
        page.setCurrentAccount(account);
        host.presentFragment(page);
    }
    private String name(MessageObject m) {
        String s = m.getDocumentName();
        if (TextUtils.isEmpty(s)) return tr("Файл", "File");
        if (s.length() > 128) s = s.substring(0, 127) + "…";
        return s.replace('\n', ' ').replace('\r', ' ');
    }
    private String[] filterNames() {
        return new String[]{tr("Все файлы", "All files"), tr("Очередь", "Queue"), tr("Недавние", "Recent"),
                tr("Видео и GIF", "Videos and GIFs"), tr("Аудио", "Audio"), tr("Другие документы", "Other documents"),
                tr("От 100 МБ", "100 MB or larger")};
    }
    private boolean matches(MessageObject m, boolean pending) {
        if (filter == 0) return true;
        if (filter == 1) return pending;
        if (filter == 2) return !pending;
        if (filter == 6) return m.getSize() >= 100L * 1024 * 1024;
        boolean video = m.isVideo() || m.isRoundVideo() || m.isGif();
        boolean audio = m.isVoice() || m.isMusic();
        return filter == 3 ? video : filter == 4 ? audio : !audio && !video;
    }
    private void chooseFilter() {
        if (!ready()) return;
        String[] names = filterNames();
        host.showDialog(new AlertDialog.Builder(host.getParentActivity())
                .setTitle(tr("Показывать", "Show"))
                .setItems(names, (dialog, index) -> {
                    if (!ready()) return;
                    filter = index;
                    filters.setText(names[index]);
                    page = 0;
                    restart();
                    refresh();
                }).create());
    }
    private boolean wifiOnly() {
        return VentrySettings.prefs(context, host.userId).getBoolean(WIFI, false);
    }
    private boolean canResume() {
        if (!wifiOnly() || ApplicationLoader.isConnectedToWiFi()) return true;
        info(tr("Для продолжения нужен Wi-Fi или кабель", "Connect to Wi-Fi or Ethernet to resume"));
        return false;
    }
    private void info(String text) {
        if (ready()) android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_SHORT).show();
    }
    private void transfer(MessageObject m, boolean pause) {
        if (pause) loader.cancelLoadFile(m.getDocument());
        else {
            m.putInDownloadsStore = true;
            loader.loadFile(m.getDocument(), m, FileLoader.PRIORITY_LOW, 0);
        }
    }
    private void bulk() {
        if (!ready()) return;
        refresh();
        ArrayList<MessageObject> active = new ArrayList<>(), paused = new ArrayList<>();
        for (MessageObject m : queue) {
            if (TextUtils.isEmpty(m.getFileName())) continue;
            (loader.isLoadingFile(m.getFileName()) ? active : paused).add(m);
        }
        if (active.isEmpty() && paused.isEmpty()) {
            info(tr("В выбранной очереди нет файлов", "There are no queued files for this filter"));
            return;
        }
        String pause = tr("Приостановить", "Pause"), resume = tr("Продолжить", "Resume");
        ArrayList<String> actions = new ArrayList<>();
        if (!active.isEmpty()) actions.add(pause + " · " + active.size());
        if (!paused.isEmpty()) actions.add(resume + " · " + paused.size());
        host.showDialog(new AlertDialog.Builder(host.getParentActivity())
                .setTitle(filterNames()[filter])
                .setItems(actions.toArray(new String[0]), (dialog, index) -> {
                    if (!ready()) return;
                    boolean stop = index == 0 && !active.isEmpty();
                    if (!stop && !canResume()) return;
                    ArrayList<MessageObject> batch = stop ? active : paused;
                    long bytes = 0;
                    for (MessageObject m : batch) bytes += Math.max(0, m.getSize());
                    String title = stop ? pause : resume;
                    host.showDialog(new AlertDialog.Builder(host.getParentActivity())
                            .setTitle(title + " · " + batch.size())
                            .setMessage(tr("Общий размер файлов ", "Total file size ") + size(bytes))
                            .setNegativeButton(tr("Отмена", "Cancel"), null)
                            .setPositiveButton(title, (d, n) -> applyBatch(batch, stop)).create());
                }).create());
    }
    private void applyBatch(ArrayList<MessageObject> batch, boolean pause) {
        if (!ready() || (!pause && !canResume())) return;
        int changed = 0;
        for (MessageObject m : batch) {
            if (!valid(m) || !controller.downloadingFiles.contains(m) || !matches(m, true)
                    || loader.isLoadingFile(m.getFileName()) != pause) continue;
            transfer(m, pause);
            changed++;
        }
        if (changed > 0 && !pause) controller.updateFilesLoadingPriority();
        info(tr("Файлов обработано ", "Files processed ") + changed);
        refresh();
    }
    private boolean readable(MessageObject m) {
        return allowed(m) && !m.messageOwner.noforwards && !m.isHiddenSensitive()
                && !host.getMessagesController().isPeerNoForwards(m.getDialogId());
    }
    private String scanTitle() { return tr("Найти дубликаты", "Find duplicates"); }
    private void cancelScan() {
        if (scan != null) scan.interrupt();
        scan = null;
        scanButton.setText(scanTitle());
        result.setText("");
        result.setVisibility(View.GONE);
        result.setOnClickListener(null);
        result.setClickable(false);
    }
    private void inspect() {
        if (!ready()) return;
        boolean scanning = scan != null;
        cancelScan();
        if (scanning) return;
        ArrayList<MessageObject> candidates = new ArrayList<>();
        for (MessageObject m : controller.recentDownloadingFiles) {
            if (readable(m)) candidates.add(m);
            if (candidates.size() == VentryMetrics.Storage.FILE_LIMIT) break;
        }
        if (candidates.isEmpty()) {
            info(tr("Нет недавних файлов для сравнения", "No recent files to compare"));
            return;
        }
        scanButton.setText(tr("Остановить поиск", "Stop scan"));
        scan = new Thread(() -> scanFiles(candidates), "VentryStorageCheck");
        scan.start();
    }

    private void scanFiles(ArrayList<MessageObject> candidates) {
        Thread worker = Thread.currentThread();
        try {
            ArrayList<File> roots = new ArrayList<>(), files = new ArrayList<>();
            for (int kind : new int[]{FileLoader.MEDIA_DIR_DOCUMENT, FileLoader.MEDIA_DIR_VIDEO,
                    FileLoader.MEDIA_DIR_VIDEO_PUBLIC, FileLoader.MEDIA_DIR_IMAGE, FileLoader.MEDIA_DIR_IMAGE_PUBLIC,
                    FileLoader.MEDIA_DIR_AUDIO}) roots.add(FileLoader.checkDirectory(kind));
            for (MessageObject m : candidates) {
                if (worker.isInterrupted()) return;
                files.add(loader.getPathToMessage(m.messageOwner, false, true));
            }
            VentryMetrics.Storage stats = VentryMetrics.Storage.inspect(files, roots, VentryMetrics.Storage.BYTE_LIMIT);
            AndroidUtilities.runOnUIThread(() -> finishScan(worker, candidates, stats));
        } catch (InterruptedException stopped) {
            worker.interrupt();
        } catch (RuntimeException unavailable) {
            AndroidUtilities.runOnUIThread(() -> finishScan(worker, candidates, null));
        }
    }
    private void finishScan(Thread worker, ArrayList<MessageObject> candidates, VentryMetrics.Storage stats) {
        if (scan != worker) return;
        scan = null;
        cancelScan();
        if (!ready()) return;
        if (stats == null) {
            info(tr("Не удалось проверить файлы", "Could not check these files"));
            return;
        }
        for (MessageObject m : candidates) {
            if (!controller.recentDownloadingFiles.contains(m) || !readable(m)) {
                info(tr("Список изменился. Повторите поиск", "List changed. Please run the scan again"));
                return;
            }
        }
        String summary = tr("Проверено файлов ", "Files checked ") + stats.available + "  ·  " + size(stats.bytes)
                + tr("\nГрупп дубликатов ", "\nDuplicate groups ") + stats.matches.size() + "  ·  " + size(stats.repeated);
        if (stats.notCompared > 0) summary += tr("\nНе удалось сравнить ", "\nNot compared ") + stats.notCompared;
        if (!stats.matches.isEmpty()) {
            summary += tr("\nПоказать совпадения", "\nShow matches");
            result.setOnClickListener(v -> showMatches(candidates, stats));
        }
        result.setText(summary);
        result.setVisibility(View.VISIBLE);
    }
    private void showMatches(ArrayList<MessageObject> candidates, VentryMetrics.Storage stats) {
        if (!ready()) return;
        ArrayList<String> names = new ArrayList<>();
        ArrayList<MessageObject> messages = new ArrayList<>();
        int number = 0;
        for (ArrayList<Integer> group : stats.matches) {
            number++;
            for (int index : group) {
                MessageObject m = candidates.get(index);
                if (!controller.recentDownloadingFiles.contains(m) || !readable(m)) {
                    cancelScan();
                    info(tr("Список изменился. Повторите поиск", "List changed. Please run the scan again"));
                    return;
                }
                names.add(number + "  ·  " + name(m));
                messages.add(m);
            }
        }
        host.showDialog(new AlertDialog.Builder(host.getParentActivity())
                .setTitle(tr("Группы дубликатов", "Duplicate groups"))
                .setItems(names.toArray(new String[0]), (d, index) -> {
                    MessageObject m = messages.get(index);
                    if (ready() && readable(m)) actions(m);
                }).create());
    }
}
