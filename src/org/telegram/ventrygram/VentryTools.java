/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.ventrygram;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.text.format.Formatter;
import android.view.FrameMetrics;
import android.view.View;
import android.view.Window;
import android.widget.CheckBox;
import android.widget.TextView;
import java.util.Locale;
import java.util.WeakHashMap;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.DataSettingsActivity;
import org.telegram.ui.DataUsage2Activity;
import org.telegram.ui.LiteModeSettingsActivity;

/** Page-owned sampling. No service, periodic worker, logs, network probes or account identifiers. */
public final class VentryTools extends View implements Runnable, NotificationCenter.NotificationCenterDelegate {
    private static final String MANUAL = "v3Lite", AUTO = "v3AutoPower", FAST = "v3HighRefresh";
    private static final WeakHashMap<View, Float> originalRates = new WeakHashMap<>();
    private final VentrySettingsActivity host;
    private final String page;
    private final int account;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private boolean running;
    private int errors;
    private TextView network, memory, battery, frames, failures, policy, windowStats, measureButton;
    private VentryDownloads downloads;
    private FrameProbe probe;
    private VentryPowerWatch powerWatch;
    private android.widget.Button conflicts;

    private VentryTools(VentrySettingsActivity host, String page) {
        super(host.content.getContext());
        this.host = host;
        this.page = page;
        account = host.getCurrentAccount();
        setVisibility(GONE);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }
    private String tr(String ru, String en) { return host.tr(ru, en); }
    private boolean current() {
        return host.accountValid() && account == UserConfig.selectedAccount && getParent() != null
                && getParent() == host.content;
    }
    private static volatile long firstDrawMs = -1;
    // Do not start a widget renderer in background-only processes, during a slow first
    // frame, or on memory-constrained devices. The first widget still initializes normally.
    public static boolean canPrewarm(Context context, int account) {
        if (context == null || firstDrawMs < 0 || firstDrawMs > 700 || account != UserConfig.selectedAccount
                || ApplicationLoader.mainInterfacePaused || !ApplicationLoader.isScreenOn || lite(account)) return false;
        PowerManager pm = power(context);
        if ((pm != null && pm.isPowerSaveMode()) || thermal(pm) >= 2) return false;
        android.app.ActivityManager manager = (android.app.ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        if (manager == null || manager.isLowRamDevice()) return false;
        android.app.ActivityManager.MemoryInfo info = new android.app.ActivityManager.MemoryInfo();
        manager.getMemoryInfo(info);
        return !info.lowMemory && info.availMem > info.threshold;
    }
    private static int sampledAccount = -1;
    public static void switchedTo(int account) {
        leaveWindow();
        for (VentryPowerWatch watch : screens.values()) watch.close();
        screens.clear();
        VentryBackup.forget();
        lastCapture = null;
        sessionAccount = -1;
        sessionOwner = 0;
        sampledAccount = -1;
        VentryStyle.activate(account);
    }
    private static long nextSample;
    private static boolean spare;

    // UI thread only. Avoid preferences and power-service calls for each thumbnail.
    public static boolean spareMedia(int account) {
        long now = android.os.SystemClock.uptimeMillis();
        if (sampledAccount != account || now >= nextSample) {
            sampledAccount = account;
            nextSample = now + 1500;
            spare = lite(account);
        }
        return spare;
    }

    /** Time to first pre-draw of LaunchActivity in this process, without retaining its view. */
    public static void observeStart(View root, long started) {
        if (root == null || firstDrawMs >= 0) return;
        root.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                if (root.getViewTreeObserver().isAlive()) root.getViewTreeObserver().removeOnPreDrawListener(this);
                if (firstDrawMs < 0) firstDrawMs = Math.max(0, android.os.SystemClock.uptimeMillis() - started);
                return true;
            }
        });
    }

    private static PowerManager power(Context context) {
        return (PowerManager) context.getSystemService(Context.POWER_SERVICE);
    }
    private static int thermal(PowerManager pm) {
        if (Build.VERSION.SDK_INT < 29 || pm == null) return -1;
        try { return pm.getCurrentThermalStatus(); }
        catch (RuntimeException unavailable) { return -1; }
    }

    public static boolean lite(int account) {
        return lite(ApplicationLoader.applicationContext, Port120.owner(account));
    }
    static boolean watchPower(int account) {
        return account >= 0 && account == UserConfig.selectedAccount && Port120.flag(account, AUTO, false);
    }
    static boolean lite(Context context, long owner) {
        if (context == null || owner <= 0) return false;
        try {
            SharedPreferences p = HiddenStore.prefs(context, owner);
            if (p.getBoolean(MANUAL, false)) return true;
            if (!p.getBoolean(AUTO, false)) return false;
            PowerManager pm = power(context);
            return VentryMetrics.lite(false, true, pm != null && pm.isPowerSaveMode(), thermal(pm));
        } catch (ClassCastException invalid) { return false; }
    }

    // A resumed screen needs an observer even if its wallpaper was skipped at entry.
    private static final java.util.Map<BaseFragment, VentryPowerWatch> screens = new java.util.IdentityHashMap<>();

    public static void stopWatching(BaseFragment page) {
        VentryPowerWatch old = screens.remove(page);
        if (old != null) old.close();
    }

    public static void watchScreen(BaseFragment page, boolean wallpaper, View... lists) {
        stopWatching(page);
        int account = page.getCurrentAccount();
        long owner = Port120.owner(account);
        if (!watchPower(account) || owner <= 0 ||
                (!wallpaper && (Build.VERSION.SDK_INT < 35 || !Port120.flag(account, FAST, false)))) return;
        screens.put(page, new VentryPowerWatch(ApplicationLoader.applicationContext, () -> {
            if (page.isPaused() || page.getParentActivity() == null || page.getCurrentAccount() != account
                    || UserConfig.selectedAccount != account || Port120.owner(account) != owner) return;
            nextSample = 0;
            for (View list : lists) rate(list, account);
            if (wallpaper && page instanceof org.telegram.ui.ChatActivity chat && !lite(account)) {
                LiveWallpaper.attach(chat);
            }
        }));
    }

    /** Per-view preference only. Restores the original value and never forces a display mode. */
    public static void rate(View view, int account) {
        if (view == null || Build.VERSION.SDK_INT < 35) return;
        boolean fast = account == UserConfig.selectedAccount && Port120.flag(account, FAST, false)
                && !lite(account);
        if (fast) {
            if (!originalRates.containsKey(view)) originalRates.put(view, view.getRequestedFrameRate());
            if (view.getRequestedFrameRate() != View.REQUESTED_FRAME_RATE_CATEGORY_HIGH)
                view.setRequestedFrameRate(View.REQUESTED_FRAME_RATE_CATEGORY_HIGH);
        } else {
            Float original = originalRates.remove(view);
            if (original != null && view.getRequestedFrameRate() == View.REQUESTED_FRAME_RATE_CATEGORY_HIGH)
                view.setRequestedFrameRate(original);
        }
    }

    static void render(VentrySettingsActivity host, String page) {
        VentryTools tools = new VentryTools(host, page);
        host.content.addView(tools, 0, 0);
        switch (page) {
            case "DOWNLOADS":
                tools.downloads = new VentryDownloads(host);
                int networkStart = tools.downloads.render();
                host.button(host.tr("Статистика трафика", "Data usage"), () -> tools.open(new DataUsage2Activity()));
                host.button(host.tr("Данные и память", "Data and storage"), () -> tools.open(new DataSettingsActivity()));
                host.fold(networkStart,"downloads-network", host.tr("Сеть и хранилище", "Network and storage"));
                break;
            case "DIAGNOSTICS": tools.diagnostics(); break;
            case "PERFORMANCE": tools.performance(); break;
            default: throw new IllegalArgumentException(page);
        }
        if (!host.isPaused() && tools.isAttachedToWindow()) tools.start();
        else tools.refresh();
    }

    private void open(BaseFragment fragment) {
        if (!current() || host.isPaused() || host.getParentActivity() == null) return;
        fragment.setCurrentAccount(account);
        host.presentFragment(fragment);
    }

    static void resume(VentrySettingsActivity host) {
        if (host.content == null) return;
        rate(host.getFragmentView(), host.getCurrentAccount());
        for (int i = 0; i < host.content.getChildCount(); i++)
            if (host.content.getChildAt(i) instanceof VentryTools tools) tools.start();
    }
    static void pause(VentrySettingsActivity host) {
        if (host.content == null) return;
        for (int i = 0; i < host.content.getChildCount(); i++)
            if (host.content.getChildAt(i) instanceof VentryTools tools) tools.stop();
    }
    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!host.isPaused()) start();
    }
    @Override protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }
    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (host == null) return;
        if (visibility != VISIBLE) stop();
        else if (!host.isPaused() && isAttachedToWindow()) start();
    }
    private static final int[] transferEvents = {NotificationCenter.fileLoadProgressChanged,
            NotificationCenter.fileLoaded, NotificationCenter.fileLoadFailed, NotificationCenter.onDownloadingFilesChanged};

    private void start() {
        if (running || !current() || !isAttachedToWindow() || getWindowVisibility() != VISIBLE) return;
        running = true;
        if ("DIAGNOSTICS".equals(page)) {
            NotificationCenter.getInstance(account).addObserver(this, NotificationCenter.fileLoadFailed);
            NotificationCenter.getInstance(account).addObserver(this, NotificationCenter.fileUploadFailed);
            Activity activity = host.getParentActivity();
            if (Build.VERSION.SDK_INT >= 24 && activity != null) {
                try { probe = new FrameProbe(activity.getWindow(), ui); }
                catch (RuntimeException unavailable) { probe = null; }
            }
        }
        if (downloads != null) {
            downloads.restart();
            for (int id : transferEvents) NotificationCenter.getInstance(account).addObserver(this,id);
        }
        if (policy != null) {
            // The options screen is static. Power Saver and thermal changes already have callbacks.
            syncOptions();
            watchPolicy();
            refreshConflicts();
            refresh();
            return;
        }
        run();
    }
    private void watchPolicy() {
        boolean listen = running && policy != null && watchPower(account);
        if (!listen && powerWatch != null) {
            powerWatch.close();
            powerWatch = null;
        }
        if (listen && powerWatch == null) powerWatch = new VentryPowerWatch(getContext(), () -> {
            if (!running || !current() || host.isPaused()) return;
            nextSample = 0;
            refresh();
        });
    }

    private void stop() {
        if (!running) return;
        running = false;
        watchPolicy();
        ui.removeCallbacks(this);
        if ("DIAGNOSTICS".equals(page)) {
            NotificationCenter.getInstance(account).removeObserver(this, NotificationCenter.fileLoadFailed);
            NotificationCenter.getInstance(account).removeObserver(this, NotificationCenter.fileUploadFailed);
            if (probe != null) { probe.close(); probe = null; }
        }
        if (downloads != null) {
            for (int id : transferEvents) NotificationCenter.getInstance(account).removeObserver(this,id);
            downloads.clear();
        }
    }
    @Override public void run() {
        if (!running || !current() || host.isPaused() || !isAttachedToWindow() || getWindowVisibility() != VISIBLE) {
            stop();
            return;
        }
        refresh();
        ui.postDelayed(this, downloads == null || !downloads.transferring() || lite(account) ? 3000L : 1000L);
    }
    @Override public void didReceivedNotification(int id, int slot, Object... args) {
        if (!running || slot != account || !current()) return;
        if (downloads != null) { downloads.event(id,args); return; }
        if (id == NotificationCenter.fileLoadFailed && args.length > 1 && Integer.valueOf(1).equals(args[1])) return;
        errors++;
    }

    private boolean syncingOptions;

    private void syncOptions() {
        SharedPreferences prefs = VentrySettings.prefs(getContext(), host.userId);
        syncingOptions = true;
        try {
            for (String key : new String[]{MANUAL, AUTO, FAST}) {
                CheckBox view = host.content.findViewWithTag(key);
                if (view != null) view.setChecked(prefs.getBoolean(key, false));
            }
        } finally {
            syncingOptions = false;
        }
    }

    private void option(String key, String ru, String en) {
        SharedPreferences prefs = VentrySettings.prefs(getContext(), host.userId);
        CheckBox option = host.toggle(tr(ru, en), prefs.getBoolean(key, false));
        option.setTag(key);
        option.setOnCheckedChangeListener((box, on) -> {
            if (syncingOptions || !current()) return;
            prefs.edit().putBoolean(key, on).apply();
            watchPolicy();
            refreshConflicts();
            nextSample = 0;
            refresh();
        });
    }

    private int conflicts() {
        SharedPreferences p = HiddenStore.prefs(getContext(), host.userId);
        int flags = VentryTuning.conflicts(p.getAll(), VentryPriority.preferredAction(p));
        return Build.VERSION.SDK_INT >= 35 ? flags : flags & ~1;
    }

    private void refreshConflicts() {
        if (conflicts == null || !current()) return;
        int n = Integer.bitCount(conflicts());
        conflicts.setText(tr("Конфликты настроек", "Settings conflicts") + "  ·  "
                + (n == 0 ? tr("нет", "none") : n));
    }

    private void explainConflicts() {
        if (!current() || host.isPaused() || host.getParentActivity() == null) return;
        int flags = conflicts();
        android.app.AlertDialog.Builder box = new android.app.AlertDialog.Builder(host.getParentActivity())
                .setTitle(tr("Конфликты настроек", "Settings conflicts"))
                .setNegativeButton(android.R.string.cancel,null);
        if (flags == 0) {
            box.setMessage(tr("Проверены частота, архив, первое действие и стиль списка. Конфликтов не найдено.",
                    "Checked refresh rate, archive, first action and list styling. No conflicts found."));
        } else {
            java.util.List<String> rows = new java.util.ArrayList<>();
            java.util.List<Runnable> links = new java.util.ArrayList<>();
            if ((flags & 1) != 0) {
                rows.add(tr("Облегчённый режим отключает высокую частоту", "Lite mode overrides high refresh"));
                links.add(() -> {
                    View toggle = host.content.findViewWithTag(MANUAL);
                    if (toggle != null) toggle.post(() -> {
                        if (!current() || host.isPaused() || !toggle.isAttachedToWindow()) return;
                        toggle.requestRectangleOnScreen(new android.graphics.Rect(0,0,toggle.getWidth(),toggle.getHeight()));
                        toggle.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_FOCUSED);
                    });
                });
            }
            if ((flags & 2) != 0) {
                rows.add(tr("Включённый ярлык архива скрыт в Studio", "Studio hides the enabled archive shortcut"));
                links.add(() -> host.openSetting("CLEAN", tr("Убрать архив из панели","Remove archive shortcut"), "v3CleanArchive"));
            }
            if ((flags & 4) != 0) {
                rows.add(tr("Первое действие скрыто в меню сообщений", "Your preferred action is hidden in the message menu"));
                links.add(() -> host.openSetting("CONTEXT", tr("Первое действие","First action"), "v33-menu-first"));
            }
            if ((flags & 8) != 0) {
                rows.add(tr("Стиль списка выключен. Размер превью или интервал не применяется", "Preview size or spacing is inactive while chat list styling is off"));
                links.add(() -> host.openSetting("STUDIO", tr("Стиль списка чатов","Chat list style"), "v3ChatStyle"));
            }
            box.setItems(rows.toArray(new String[0]), (d,i) -> {
                if (!current() || host.isPaused() || i < 0 || i >= links.size()) return;
                if (conflicts() != flags) { refreshConflicts(); return; }
                links.get(i).run();
            });
        }
        host.showDialog(box.create());
    }

    private void performance() {
        conflicts = host.button(tr("Конфликты настроек", "Settings conflicts"), this::explainConflicts);
        conflicts.setTag("check-options");
        refreshConflicts();
        host.label(tr("Нагрузка", "Resource use"), true);
        option(MANUAL, "Облегчённый режим", "Lite mode");
        host.label(tr("Приостанавливает живые обои и анимации реакций. В списке чатов загружает небольшие превью и статичные аватары.",
                "Pauses live wallpapers and reaction animations. Uses smaller previews and static avatars in the chat list."), false);
        option(AUTO, "Автоматическое энергосбережение", "Automatic power saving");
        host.label(tr("Включает облегчённый режим при нагреве устройства или экономии заряда в Android.",
                "Uses lite mode when the device heats up or Android Battery Saver is active."), false);
        policy = host.label("", false);
        host.label(tr("Плавность", "Motion"), true);
        if (Build.VERSION.SDK_INT >= 35) {
            option(FAST, "Высокая частота прокрутки", "High refresh rate while scrolling");
            host.label(tr("Частоту выбирает Android. В облегчённом режиме функция отключена.",
                    "Android chooses the rate. Disabled in lite mode."), false);
        } else {
            host.label(tr("Управление частотой отдельных списков доступно с Android 15.",
                    "Per-list refresh preferences require Android 15."), false);
        }
        host.button(tr("Энергосбережение Telegram", "Telegram power saving"), () -> open(new LiteModeSettingsActivity()));
    }
    // Opt-in window measurement survives navigation within this Activity for at most 20 s.
    // No names, messages, screen identifiers, frame history or persistent storage.
    private static FrameProbe session;
    private static final Runnable finish = VentryTools::finishCapture;
    private static int sessionAccount = -1;
    private static long sessionOwner;
    private static VentryMetrics.Capture lastCapture;
    private static void finishCapture() {
        if (session == null || Build.VERSION.SDK_INT < 24) return;
        org.telegram.messenger.AndroidUtilities.cancelRunOnUIThread(finish);
        session.close();
        lastCapture = session.capture;
        session = null;
    }
    public static void leaveWindow() {
        if (Build.VERSION.SDK_INT >= 24) finishCapture();
    }

    private void measure() {
        if (!current() || host.isPaused() || host.getParentActivity() == null || Build.VERSION.SDK_INT < 24) return;
        if (session != null) {
            finishCapture();
        } else {
            try {
                session = new FrameProbe(host.getParentActivity().getWindow(), ui);
            } catch (RuntimeException unavailable) {
                android.widget.Toast.makeText(getContext(), tr("Замеры недоступны", "Measurements unavailable"),
                        android.widget.Toast.LENGTH_SHORT).show();
                return;
            }
            sessionAccount = account;
            sessionOwner = host.userId;
            lastCapture = null;
            org.telegram.messenger.AndroidUtilities.runOnUIThread(finish, 20_000L);
        }
        refresh();
    }
    private void displayCapture() {
        if (measureButton == null || Build.VERSION.SDK_INT < 24) return;
        boolean active = session != null;
        set(measureButton, active ? tr("Завершить замер", "Finish measurement")
                : tr("Измерить плавность за 20 секунд", "Measure for 20 seconds"));
        VentryMetrics.Capture sample = active ? session.capture : lastCapture;
        String help = tr("Запустите замер, прокрутите чат и вернитесь сюда. Учитываются кадры основного окна, включая переходы. При сворачивании замер завершится.",
                "Start a measurement, scroll in a chat and return. This includes transitions in the main window. Leaving the app ends the measurement.");
        if (account != sessionAccount || sessionOwner != host.userId || sample == null || sample.count == 0) {
            set(windowStats, help);
            return;
        }
        set(windowStats, (active ? tr("Идёт замер", "Measuring") : tr("Последний замер", "Last run"))
                + tr("\nКадры с задержкой  ·  ", "\nLate frames  ·  ") + sample.late + " / " + sample.count
                + tr("\nКадров с лимитом до 8,4 мс  ·  ", "\nFrames with a budget ≤ 8.4 ms  ·  ") + sample.highRate
                + tr("\nСамый долгий кадр  ·  ", "\nLongest frame  ·  ") + Math.round(sample.max / 1e6)
                + tr(" мс\nПропущено замеров  ·  ", " ms\nDropped samples  ·  ") + sample.dropped);
    }

    private void diagnostics() {
        host.label(tr("Соединение", "Connection"), true);
        network = host.label("", false);
        host.label(tr("Память и плавность", "Memory and smoothness"), true);
        memory = host.label("", false);
        frames = host.label("", false);
        if (Build.VERSION.SDK_INT >= 24) {
            measureButton = host.action(org.telegram.messenger.R.drawable.msg_speed,
                    tr("Измерить плавность за 20 секунд", "Measure for 20 seconds"), this::measure);
            measureButton.setTag("diagnostics-measure");
            windowStats = host.label("", false);
        }
        host.label(tr("Заряд и нагрев", "Battery and heat"), true);
        battery = host.label("", false);
        host.label(tr("Ошибки передачи", "Transfer errors"), true);
        failures = host.label("", false);
        host.button(tr("Обновить показатели", "Refresh readings"), () -> { if (current()) refresh(); });
        host.button(tr("Подготовить отчёт", "Prepare report"), () -> host.openV3("SUPPORT"));
    }
    private static void set(TextView view, String text) {
        if (!text.contentEquals(view.getText())) view.setText(text);
    }
    private void refresh() {
        if (!current()) return;
        if (downloads != null) { downloads.refresh(); return; }
        if (policy != null) {
            set(policy, lite(account) ? tr("Сейчас включён облегчённый режим", "Lite mode is active")
                    : tr("Сейчас включён обычный режим", "Standard mode is active"));
            rate(host.getFragmentView(), account);
            return;
        }
        if (network == null) return;
        set(network, "Telegram  ·  " + connection() + "\n" + transport());
        Runtime vm = Runtime.getRuntime();
        String used = tr("Память приложения  ·  ", "App memory  ·  ")
                + bytes(vm.totalMemory() - vm.freeMemory()) + " / " + bytes(vm.maxMemory());
        ActivityManager am = (ActivityManager) getContext().getSystemService(Context.ACTIVITY_SERVICE);
        if (am != null) {
            ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(info);
            used += tr("\nСвободно в системе  ·  ", "\nAvailable RAM  ·  ") + bytes(info.availMem);
        }
        if (firstDrawMs >= 0) used += tr("\nДо первой отрисовки  ·  ", "\nTime to first pre-draw  ·  ") + firstDrawMs + tr(" мс", " ms");
        set(memory, used);
        String display = getDisplay() == null ? "" : Math.round(getDisplay().getRefreshRate()) + tr(" Гц\n", " Hz\n");
        if (probe != null && probe.samples.count() > 0) {
            VentryMetrics m = probe.samples;
            display += tr("Среднее время кадра  ·  ", "Mean frame time  ·  ")
                    + String.format(Locale.ROOT, "%.1f", m.meanMs()) + tr(" мс\nЗадержаны  ·  ", " ms\nLate frames  ·  ")
                    + m.slow() + " / " + m.count()
                    + tr("\n95% кадров до  ·  ", "\n95% of frames within  ·  ")
                    + String.format(Locale.ROOT, "%.1f", m.p95Ms()) + tr(" мс", " ms")
                    + tr("\nДольше 250 мс  ·  ", "\nOver 250 ms  ·  ") + m.stalls()
                    + tr("\nПотеряно замеров  ·  ", "\nDropped samples  ·  ") + probe.droppedSamples;
        } else display += Build.VERSION.SDK_INT < 24 ? tr("Нет данных о плавности", "Frame metrics unavailable")
                : tr("Прокрутите экран, чтобы оценить плавность", "Scroll to sample frames");
        set(frames, display);
        displayCapture();
        set(battery, battery());
        set(failures, tr("Сбои загрузки и отправки при открытом экране  ·  ", "Download and upload failures while this page is open  ·  ") + errors);
    }
    private String bytes(long value) { return Formatter.formatShortFileSize(getContext(), value); }
    private String connection() {
        return switch (host.getConnectionsManager().getConnectionState()) {
            case ConnectionsManager.ConnectionStateConnected -> tr("Подключено", "Connected");
            case ConnectionsManager.ConnectionStateConnecting -> tr("Подключение", "Connecting");
            case ConnectionsManager.ConnectionStateConnectingToProxy -> tr("Подключение к прокси", "Connecting to proxy");
            case ConnectionsManager.ConnectionStateWaitingForNetwork -> tr("Ожидание сети", "Waiting for network");
            case ConnectionsManager.ConnectionStateUpdating -> tr("Синхронизация", "Updating");
            default -> tr("Состояние неизвестно", "Unknown state");
        };
    }
    private String transport() {
        try {
            ConnectivityManager cm = (ConnectivityManager)getContext().getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null && Build.VERSION.SDK_INT >= 23) {
                NetworkCapabilities c = cm.getNetworkCapabilities(cm.getActiveNetwork());
                if (c == null) return tr("Нет активной сети", "No active network");
                String kind = c.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ? "VPN"
                        : c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ? "Wi-Fi"
                        : c.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ? tr("Мобильная сеть", "Cellular")
                        : tr("Сеть", "Network");
                return kind + (c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                        ? tr("  ·  Интернет доступен", "  ·  Internet validated")
                        : tr("  ·  Интернет не подтверждён", "  ·  Internet not validated"));
            }
        } catch (RuntimeException unavailable) { /* Network state is optional. */ }
        return tr("Сведения о сети недоступны", "Network information unavailable");
    }
    private String battery() {
        PowerManager pm = power(getContext());
        StringBuilder text = new StringBuilder();
        try {
            Intent i = getContext().registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (i != null) {
                int level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 0);
                if (scale > 0 && level >= 0) text.append(Math.round(100f * level / scale)).append("%  ·  ");
                int t = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE);
                if (t != Integer.MIN_VALUE) text.append(tr("Аккумулятор ", "Battery ")).append(t / 10f).append(" °C\n");
            }
            BatteryManager bm = (BatteryManager)getContext().getSystemService(Context.BATTERY_SERVICE);
            int current = bm == null ? Integer.MIN_VALUE : bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
            if (current != Integer.MIN_VALUE && current != 0) text.append(tr("Ток батареи  ·  ", "Battery current  ·  "))
                    .append(Math.round(current / 1000f)).append(tr(" мА\n", " mA\n"));
        } catch (RuntimeException unavailable) { /* Some vendors restrict battery telemetry. */ }
        int heat = thermal(pm);
        if (heat >= 0) text.append(tr("Нагрев  ·  ", "Thermal status  ·  "))
                .append(heat == 0 ? tr("В норме", "Normal") : heat < 3 ? tr("Повышен", "Elevated") : tr("Высокий", "High")).append('\n');
        text.append(pm != null && pm.isPowerSaveMode() ? tr("Экономия заряда включена", "Battery Saver on")
                : tr("Экономия заряда выключена", "Battery Saver off"));
        return text.toString();
    }

    /** Isolated so that API 23 never loads Window.OnFrameMetricsAvailableListener. */
    private static final class FrameProbe implements Window.OnFrameMetricsAvailableListener {
        final Window window;
        boolean closed;
        final VentryMetrics.Capture capture = new VentryMetrics.Capture();
        long droppedSamples;
        final VentryMetrics samples = new VentryMetrics();
        FrameProbe(Window window, Handler ui) {
            this.window = window;
            window.addOnFrameMetricsAvailableListener(this, ui);
        }
        @Override public void onFrameMetricsAvailable(Window window, FrameMetrics metrics, int dropped) {
            if (closed) return;
            droppedSamples += Math.max(0, dropped);
            long deadline = Build.VERSION.SDK_INT >= 31 ? metrics.getMetric(FrameMetrics.DEADLINE) : -1;
            if (deadline <= 0) {
                View decor = window.getDecorView();
                float hz = decor.getDisplay() == null ? 60 : decor.getDisplay().getRefreshRate();
                deadline = Math.round(1_000_000_000d / Math.max(1f, hz));
            }
            long duration = metrics.getMetric(FrameMetrics.TOTAL_DURATION);
            samples.frame(duration, deadline);
            capture.add(duration, deadline, dropped);
        }
        void close() {
            closed = true;
            try { window.removeOnFrameMetricsAvailableListener(this); }
            catch (IllegalArgumentException alreadyRemoved) { /* Window was destroyed. */ }
        }
    }
}
