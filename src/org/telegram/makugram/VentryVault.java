/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.SystemClock;
import android.view.View;
import android.widget.Toast;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.text.InputFilter;
import android.text.InputType;
import java.util.Arrays;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.NotificationsController;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.tlgen.TLGen_Chat;
import org.telegram.tlgen.TLGen_Dialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ChatActivity;

/** Device-local UI gate. Never copy messages, credentials, or biometric data. */
public final class VentryVault {
    private static final String IDS = "ventryVaultPeers20";
    private static final String RECENTS = "v31PrivateRecents";
    private static final int CREDENTIAL = 21941;
    // Main-thread only. Background projections read only the owner's SharedPreferences.
    private static VentryVault current;
    private static Challenge pending;
    private static VentryVaultPolicy.Grant<BaseFragment> grant;
    private final MakuSettingsActivity page;
    private final Activity host;
    private final int account;
    private final SharedPreferences prefs;
    private final View content;
    private final boolean choose;
    private AlertDialog dialog;
    private CancellationSignal prompt;

    private VentryVault(MakuSettingsActivity page, boolean choose) {
        this.page = page;
        this.choose = choose;
        host = page.getParentActivity();
        account = page.getCurrentAccount();
        prefs = MakuSettings.prefs(host, page.userId);
        content = page.content;
    }

    static Set<String> ids(SharedPreferences prefs) {
        return prefs == null ? Collections.emptySet() : prefs.getStringSet(IDS, Collections.emptySet());
    }

    static boolean contains(SharedPreferences prefs, long did) {
        return did != 0 && ids(prefs).contains(Long.toString(did));
    }

    static boolean canStay(BaseFragment target, int account, long did, SharedPreferences prefs) {
        return grant != null && account == UserConfig.selectedAccount && target.getCurrentAccount() == account
                && grant.permits(target, account, UserConfig.getInstance(account).getClientUserId(),
                        did, StreamerPreferences.enabled(prefs));
    }

    static void denied() {
        if (!ApplicationLoader.mainInterfacePaused) Toast.makeText(ApplicationLoader.applicationContext,
                MakuDialogs.tr("Откройте чат через Ventry Vault", "Open this chat in Ventry Vault"),
                Toast.LENGTH_SHORT).show();
    }

    static void lock() {
        if (grant != null) {
            BaseFragment target = grant.target.get();
            grant.revoke();
            grant = null;
            if (target != null && target.getFragmentView() != null)
                target.getFragmentView().setVisibility(View.INVISIBLE);
        }
        if (current != null) current.close();
        // ConfirmDeviceCredential itself pauses the activity. Only an unanswered challenge survives that pause.
        if (pending != null && pending.confirmed) pending = null;
    }

    static void cancelChallenge() { pending = null; }

    // A credential result may arrive on either side of onResume. Do not rebuild its
    // original view while Android is returning to it. Never rebind to another view.
    static boolean awaiting(MakuSettingsActivity page) {
        return pending != null && pending.matches(page);
    }

    public static void release(BaseFragment target) {
        if (grant != null && grant.target.get() == target) {
            grant.revoke();
            grant = null;
        }
    }

    static void pause(MakuSettingsActivity page) {
        if (current != null && current.page == page) current.close();
        if (pending != null && pending.page.get() == page && pending.confirmed) pending = null;
    }

    static void destroy(MakuSettingsActivity page) {
        pause(page);
        if (pending != null && pending.page.get() == page) pending = null;
    }

    private void close() {
        verified = null;
        if (current == this) current = null;
        if (prompt != null) prompt.cancel();
        prompt = null;
        if (dialog != null) dialog.dismiss();
        dialog = null;
    }

    private static boolean secure(Activity activity) {
        if (Build.VERSION.SDK_INT < 23 || activity == null) return false;
        KeyguardManager manager = (KeyguardManager) activity.getSystemService(Context.KEYGUARD_SERVICE);
        return manager != null && manager.isDeviceSecure();
    }

    private static boolean available(MakuSettingsActivity page) {
        Activity host = page.getParentActivity();
        return host != null && !host.isFinishing() && !host.isDestroyed() && !page.isPaused() &&
                page.content != null && page.accountValid() && UserConfig.selectedAccount == page.getCurrentAccount()
                && !SharedConfig.appLocked && !SharedConfig.isWaitingForPasscodeEnter
                && !MakuSettings.streamerMode(host, page.userId);
    }

    private boolean valid() {
        return current == this && content == page.content && page.getParentActivity() == host
                && page.getCurrentAccount() == account && available(page) && secure(host)
                && prefs == VentryControl.prefs(account);
    }

    private static boolean hideRecents(SharedPreferences prefs) {
        try { return prefs == null || prefs.getBoolean(RECENTS, true); }
        catch (ClassCastException damaged) { return true; }
    }

    // On older systems use Telegram's composite secure-window reason during pause.
    // Never clear a passcode, secret chat, protected media or other secure-window flag.
    public static boolean recents(Activity activity, int account, boolean pausing) {
        boolean hide = hideRecents(VentryControl.prefs(account));
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                activity.setRecentsScreenshotEnabled(!hide);
                return false;
            } catch (RuntimeException unavailable) {
                // Some system builds do not implement per-task screenshot preferences.
            }
        }
        return pausing && hide;
    }

    private static void recentsControl(MakuSettingsActivity page) {
        int account = page.getCurrentAccount();
        SharedPreferences p = VentryControl.prefs(account);
        if (p == null || !page.accountValid()) return;
        android.widget.CheckBox hide = page.toggle(page.tr("Скрывать в недавних приложениях",
                "Hide in recent apps"), hideRecents(p));
        hide.setTag(RECENTS);
        hide.setOnCheckedChangeListener((box, on) -> {
            if (!page.accountValid() || p != VentryControl.prefs(account)) return;
            p.edit().putBoolean(RECENTS, on).apply();
            if (page.getParentActivity() != null) recents(page.getParentActivity(), account, false);
        });
        page.label(page.tr("При сворачивании содержимое окна скрыто. Настройка действует для этого аккаунта.",
                "Hide window contents when switching apps. This setting applies to this account."), false);
    }

    static void render(MakuSettingsActivity page) {
        if (page.content == null || !page.accountValid()) return;
        recentsControl(page);
        page.label(page.tr("Доступ к чатам", "Chat access"), true);
        page.label(page.tr("Выбранные чаты скрыты из списка, поиска и уведомлений. При выходе из приложения доступ закрывается.",
                "Selected chats are hidden from the chat list, search and notifications. Leaving the app locks them."), false);
        if (Build.VERSION.SDK_INT < 23) {
            page.label(page.tr("Нужен Android 6 или новее.", "Requires Android 6 or later."), false);
            return;
        }
        if (MakuSettings.streamerMode(page.content.getContext(), page.userId)) {
            page.label(page.tr("Доступ закрыт, пока включён режим стримера. Остановите трансляцию перед его отключением.",
                    "Access is locked during Streamer mode. End screen sharing before turning it off."), false);
            page.button(page.tr("Настройки стримера", "Streamer settings"), () -> page.openV3("STREAMER"));
            return;
        }
        int account = page.getCurrentAccount();
        boolean biometric = Biometrics.supported(page.getParentActivity());
        if (biometric) {
            page.action(R.drawable.outline_header_lock_24, page.tr("Открыть по биометрии", "Unlock with biometrics"),
                    () -> start(page, true, false));
        }
        page.action(R.drawable.outline_header_lock_24, page.tr("Открыть кодом устройства", "Use device screen lock"),
                () -> start(page, false, false));
        page.action(R.drawable.msg_secret, page.tr("Выбрать защищённые чаты", "Choose protected chats"),
                () -> start(page, biometric, true)).setTag("vault-choose");
        page.label(VentryVaultPin.enabled(MakuSettings.prefs(page.content.getContext(), page.userId))
                ? page.tr("Дополнительный PIN включён. Для изменения откройте хранилище и нажмите «PIN».",
                        "Additional PIN is on. Open the vault and tap PIN to change it.")
                : page.tr("Чтобы задать отдельный PIN, откройте хранилище и нажмите «PIN».",
                        "To set a separate PIN, open the vault and tap PIN."), false).setTag("v32-pin-policy");
        page.label(page.tr("Другие способы скрытия", "Other privacy options"), true);
        page.action(R.drawable.msg_mask, page.tr("Скрытые пользователи и диалоги", "Hidden users and chats"),
                () -> { if (available(page)) page.openV3("HIDDEN_DIALOGS"); });
        page.action(R.drawable.msg_secret, page.tr("Локальные папки с PIN", "Local folders with PIN"),
                () -> { if (available(page)) MakuDialogs.folders(page, account); }).setTag("vault-folders");
        page.label(page.tr("На этом устройстве", "On this device"), true);
        page.label(page.tr("Для доступа нужен PIN, пароль или графический ключ Android. Блокировка действует только в этом приложении. Шифрование Telegram не меняется.",
                "Set a PIN, password or pattern in Android. The lock applies only in this app and does not change Telegram encryption."), false);
    }

    private static void start(MakuSettingsActivity page, boolean biometric, boolean choose) {
        if (!available(page)) {
            if (page.getParentActivity() != null) Toast.makeText(page.getParentActivity(),
                    page.tr("Проверьте аккаунт и отключите режим стримера", "Check your account and disable streamer mode"),
                    Toast.LENGTH_SHORT).show();
            return;
        }
        lock();
        pending = null;
        VentryVault session = current = new VentryVault(page, choose);
        if (!secure(session.host)) {
            session.failure(page.tr("Настройте блокировку экрана в Android", "Set up your Android screen lock"));
            return;
        }
        try {
            if (biometric && Build.VERSION.SDK_INT >= 28) Biometrics.authenticate(session);
            else session.credential();
        } catch (RuntimeException unavailable) {
            session.failure(page.tr("Проверка недоступна", "Authentication unavailable"));
        }
    }

    private void failure(String message) {
        if (current != this) return;
        close();
        Toast.makeText(host, message, Toast.LENGTH_SHORT).show();
    }

    private static final class Biometrics {
        static boolean supported(Activity host) {
            if (host == null || Build.VERSION.SDK_INT < 28) return false;
            if (Build.VERSION.SDK_INT == 28) return host.getPackageManager().hasSystemFeature("android.hardware.fingerprint");
            try {
                BiometricManager manager = host.getSystemService(BiometricManager.class);
                if (manager == null) return false;
                int status = Build.VERSION.SDK_INT >= 30 ?
                        manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) : manager.canAuthenticate();
                return status == BiometricManager.BIOMETRIC_SUCCESS;
            } catch (RuntimeException unavailable) { return false; }
        }

        static void authenticate(VentryVault session) {
            Activity host = session.host;
            BiometricPrompt.Builder builder = new BiometricPrompt.Builder(host).setTitle("Ventry Vault")
                    .setNegativeButton(host.getString(android.R.string.cancel), host.getMainExecutor(),
                            (d, w) -> session.close());
            if (Build.VERSION.SDK_INT >= 30)
                builder.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG);
            session.prompt = new CancellationSignal();
            builder.build().authenticate(session.prompt, host.getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
                @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                    if (session.prompt == null || !session.valid()) return;
                    session.prompt = null;
                    session.granted();
                }
                @Override public void onAuthenticationError(int code, CharSequence error) {
                    if (session.prompt != null) {
                        session.prompt = null;
                        session.close();
                    }
                }
            });
        }
    }

    private static final class Challenge {
        final WeakReference<MakuSettingsActivity> page;
        final WeakReference<View> content;
        final int account;
        final boolean choose;
        final long started = SystemClock.elapsedRealtime();
        boolean confirmed;

        Challenge(VentryVault session) {
            page = new WeakReference<>(session.page);
            content = new WeakReference<>(session.content);
            account = session.account;
            choose = session.choose;
        }

        boolean matches(MakuSettingsActivity host) {
            return page.get() == host && content.get() == host.content && account == host.getCurrentAccount()
                    && host.accountValid() && account == UserConfig.selectedAccount
                    && VentryVaultPolicy.fresh(started, SystemClock.elapsedRealtime());
        }
    }

    @SuppressWarnings("deprecation")
    private void credential() {
        KeyguardManager manager = (KeyguardManager) host.getSystemService(Context.KEYGUARD_SERVICE);
        Intent intent = manager.createConfirmDeviceCredentialIntent("Ventry Vault", null);
        if (intent == null) {
            failure(page.tr("Проверка недоступна", "Authentication unavailable"));
            return;
        }
        pending = new Challenge(this);
        close();
        try { page.startActivityForResult(intent, CREDENTIAL); }
        catch (RuntimeException unavailable) {
            pending = null;
            Toast.makeText(host, page.tr("Проверка недоступна", "Authentication unavailable"), Toast.LENGTH_SHORT).show();
        }
    }

    static boolean result(MakuSettingsActivity page, int request, int code) {
        if (request != CREDENTIAL) return false;
        Challenge challenge = pending;
        if (challenge == null || challenge.page.get() != page || challenge.confirmed) return true;
        if (code != Activity.RESULT_OK || !challenge.matches(page)) pending = null;
        else {
            challenge.confirmed = true;
            resume(page);
        }
        return true;
    }

    static void resume(MakuSettingsActivity page) {
        Challenge challenge = pending;
        if (challenge == null || challenge.page.get() != page || !challenge.confirmed) return;
        AndroidUtilities.runOnUIThread(() -> {
            if (challenge != pending || page.isPaused()) return;
            pending = null;
            if (!challenge.matches(page) || !available(page) || !secure(page.getParentActivity())) return;
            VentryVault session = current = new VentryVault(page, challenge.choose);
            session.granted();
        });
    }

    private void granted() {
        if (choose) manage();
        else browse();
    }

    private void show(AlertDialog.Builder builder) {
        if (!valid()) { close(); return; }
        AlertDialog next = builder.create();
        if (!VentryChatActions.protectDialog(next, prefs)) { close(); return; }
        AlertDialog previous = dialog;
        dialog = next;
        if (previous != null) previous.dismiss();
        // Keep Telegram's own dismissal listener. A closed dialog must not retain this session.
        next.getWindow().getDecorView().addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {}
            @Override public void onViewDetachedFromWindow(View v) {
                if (dialog == next) {
                    dialog = null;
                    close();
                }
            }
        });
        page.showDialog(next);
        if (!next.isShowing()) close();
    }

    // Reaching either of these flows already required a fresh Android credential or strong biometric.
    // The verified generation is held only by this transient, owner-bound foreground session.
    private String verified;
    private boolean pinCurrent() {
        return java.util.Objects.equals(verified, VentryVaultPin.read(prefs));
    }

    private boolean pinReady(Runnable next) {
        if (!valid()) { close(); return false; }
        if (pinCurrent()) return true;
        pinDialog(false, next);
        return false;
    }

    private EditText pinInput(String hint) {
        EditText input = new EditText(host);
        input.setSingleLine(true);
        input.setHint(hint);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(12)});
        input.setSaveEnabled(false);
        input.setLongClickable(false);
        if (Build.VERSION.SDK_INT >= 26) {
            input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
            input.setImeOptions(input.getImeOptions() | android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        }
        return input;
    }

    private void configurePin() {
        if (!valid() || !pinCurrent()) return;
        if (verified == null) { pinDialog(true, null); return; }
        show(new AlertDialog.Builder(host).setTitle(page.tr("PIN хранилища", "Vault PIN"))
                .setItems(new String[]{page.tr("Изменить PIN", "Change PIN"), page.tr("Отключить PIN", "Disable PIN")},
                        (d,i) -> {
                            if (!valid() || !pinCurrent()) return;
                            if (i == 0) pinDialog(true, null);
                            else show(new AlertDialog.Builder(host)
                                    .setTitle(page.tr("Отключить PIN?", "Disable PIN?"))
                                    .setMessage(page.tr("Для доступа останется проверка Android.",
                                            "Android authentication will still be required."))
                                    .setPositiveButton(page.tr("Отключить", "Disable"), (d2,w) -> savePin(null))
                                    .setNegativeButton(android.R.string.cancel, null));
                        })
                .setNegativeButton(android.R.string.cancel, null));
    }

    private void savePin(String next) {
        if (!valid() || !pinCurrent() || !VentryVaultPin.replace(prefs, verified, next)) { close(); return; }
        close();
        Toast.makeText(host, next == null ? page.tr("PIN отключён", "PIN disabled")
                : page.tr("PIN сохранён", "PIN saved"), Toast.LENGTH_SHORT).show();
        page.refreshV3();
    }

    private void pinDialog(boolean create, Runnable next) {
        if (!valid() || create && !pinCurrent()) { close(); return; }
        String stored = VentryVaultPin.read(prefs);
        if (stored != null && stored.isEmpty() || !create && stored == null) {
            failure(page.tr("Не удалось проверить PIN", "Could not verify the PIN"));
            return;
        }
        LinearLayout form = new LinearLayout(host);
        form.setOrientation(LinearLayout.VERTICAL);
        int space = AndroidUtilities.dp(20);
        form.setPadding(space, 0, space, 0);
        EditText code = pinInput(create ? page.tr("Новый PIN", "New PIN") : "PIN");
        form.addView(code);
        EditText repeat = create ? pinInput(page.tr("Повторите PIN", "Repeat PIN")) : null;
        if (create) form.addView(repeat);
        AlertDialog.Builder sheet = new AlertDialog.Builder(host)
                .setTitle(page.tr("PIN хранилища", "Vault PIN"))
                .setView(form)
                .setPositiveButton(create ? page.tr("Сохранить", "Save") : page.tr("Открыть", "Open"), null)
                .setNegativeButton(android.R.string.cancel, null);
        if (create) sheet.setMessage(page.tr("Введите от 6 до 12 цифр. Для открытия чатов после проверки Android понадобится этот PIN. Восстановить его нельзя.",
                "Enter 6 to 12 digits. This PIN will be required after Android authentication. It cannot be recovered."));
        show(sheet);
        AlertDialog challenge = dialog;
        if (challenge == null || !challenge.isShowing()) return;
        View submit = challenge.getButton(AlertDialog.BUTTON_POSITIVE);
        if (submit == null) { close(); return; }
        submit.setOnClickListener(v -> {
            if (!valid() || dialog != challenge || !challenge.isShowing() || !v.isEnabled()
                    || !java.util.Objects.equals(stored, VentryVaultPin.read(prefs))) return;
            long wait = VentryVaultPin.waitMs(prefs, System.currentTimeMillis());
            if (wait > 0) {
                code.setError(page.tr("Повторите через ", "Try again in ") + ((wait+999)/1000) + page.tr(" с", " s"));
                return;
            }
            char[] digits = new char[code.length()];
            code.getText().getChars(0, digits.length, digits, 0);
            if (!VentryVaultPin.valid(digits) || create && !android.text.TextUtils.equals(code.getText(), repeat.getText())) {
                Arrays.fill(digits, (char)0);
                code.setError(page.tr("Проверьте PIN (6–12 цифр)", "Check PIN (6–12 digits)"));
                return;
            }
            code.getText().clear();
            if (create) repeat.getText().clear();
            submit.setEnabled(false);
            new Thread(() -> {
                String token = null;
                try {
                    token = create ? MakuDialogPolicy.enroll(digits)
                            : MakuDialogPolicy.matches(digits, stored) ? stored : "";
                } catch (java.security.GeneralSecurityException | RuntimeException unavailable) {
                    // A missing security provider never downgrades the existing verifier.
                } finally {
                    Arrays.fill(digits, (char)0);
                }
                String result = token;
                AndroidUtilities.runOnUIThread(() -> {
                    if (!valid() || dialog != challenge || !challenge.isShowing()
                            || !java.util.Objects.equals(stored, VentryVaultPin.read(prefs))) return;
                    if (result == null) {
                        failure(page.tr("PIN недоступен на этом устройстве", "PIN unsupported on this device"));
                    } else if (create) {
                        savePin(result);
                    } else if (result.isEmpty()) {
                        VentryVaultPin.failed(prefs, System.currentTimeMillis());
                        submit.setEnabled(true);
                        code.setError(page.tr("Неверный PIN", "Incorrect PIN"));
                    } else {
                        VentryVaultPin.passed(prefs);
                        verified = result;
                        next.run();
                    }
                });
            }, "VentryVault").start();
        });
        code.requestFocus();
        challenge.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
    }

    private Set<Long> selected() {
        Set<Long> result = new LinkedHashSet<>();
        for (String id : ids(prefs)) {
            try { result.add(Long.parseLong(id)); }
            catch (NumberFormatException ignored) { /* Leave unfamiliar entries untouched. */ }
        }
        return result;
    }

    private boolean masked(long did) {
        if (did > 0) for (HiddenUsers.Mode mode : HiddenUsers.Mode.values()) {
            if (MakuSettings.matchesHiddenPeer(MakuSettings.activeHiddenUsers(host, page.userId, mode),
                    account, page.userId, did)) return true;
        }
        return false;
    }

    private String title(long did) {
        if (masked(did)) return "";
        String name = DialogObject.getName(account, did);
        return name == null ? "" : name;
    }

    private void browse() {
        if (!pinReady(this::browse)) return;
        ArrayList<Long> peers = new ArrayList<>();
        ArrayList<String> labels = new ArrayList<>();
        for (long id : selected()) {
            String name = title(id);
            if (!name.isEmpty()) {
                labels.add(name);
                peers.add(id);
            }
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(host).setTitle("Ventry Vault")
                .setNeutralButton("PIN", (d,w) -> configurePin())
                .setNegativeButton(page.tr("Закрыть", "Close"), null)
                .setPositiveButton(page.tr("Выбрать чаты", "Choose chats"), (d, w) -> manage());
        if (peers.isEmpty()) {
            builder.setMessage(ids(prefs).isEmpty()
                    ? page.tr("Выберите чаты, которые хотите открывать после проверки.",
                            "Choose which chats should require authentication.")
                    : page.tr("Защищённые чаты скрыты или ещё не загружены.",
                            "Protected chats are hidden or have not loaded yet."));
        } else builder.setItems(labels.toArray(new String[0]), (d, i) -> open(peers.get(i)));
        show(builder);
    }

    private void open(long did) {
        if (!valid() || !pinCurrent() || !contains(prefs, did) || masked(did)) return;
        Bundle args = new Bundle();
        args.putLong(did > 0 ? "user_id" : "chat_id", Math.abs(did));
        if (!MessagesController.getInstance(account).checkCanOpenChat(args, page)) return;
        ChatActivity target = new ChatActivity(args);
        target.setCurrentAccount(account);
        close();
        grant = new VentryVaultPolicy.Grant<>(target, account, page.userId, did);
        if (!page.presentFragment(target)) lock();
    }

    private void manage() {
        if (!pinReady(this::manage)) return;
        Set<String> before = new HashSet<>(ids(prefs));
        Set<String> edited = new HashSet<>(before);
        Set<String> folders = prefs.getStringSet("localHidden120", Collections.emptySet());
        Set<Long> candidates = selected();
        MessagesController mc = MessagesController.getInstance(account);
        for (int folder = 0; folder <= 1; folder++)
            for (TLGen_Dialog row : mc.getDialogs(folder)) if (row != null) candidates.add(row.id);
        ArrayList<String> keys = new ArrayList<>();
        ArrayList<String> labels = new ArrayList<>();
        int unavailable = 0;
        for (long did : candidates) {
            String key = Long.toString(did);
            if (!before.contains(key)) {
                if (!DialogObject.isUserDialog(did) && !DialogObject.isChatDialog(did)) continue;
                TLGen_Chat chat = did < 0 ? mc.getChat(-did) : null;
                boolean joined = did > 0 || (chat != null && !ChatObject.isNotInChat(chat));
                if (!MakuDialogPolicy.folderCandidate(page.userId, did, joined, folders.contains(key))) continue;
            }
            String name = title(did);
            if (name.isEmpty()) {
                if (!before.contains(key)) continue;
                name = page.tr("Недоступный чат ", "Unavailable chat ") + (++unavailable);
            }
            keys.add(key);
            labels.add(name);
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(host).setTitle(page.tr("Защищённые чаты", "Protected chats"))
                .setNegativeButton(android.R.string.cancel, null);
        if (keys.isEmpty()) {
            show(builder.setMessage(page.tr("Нет доступных чатов. Откройте список чатов и попробуйте снова.",
                    "No chats available. Open your chat list and try again.")));
            return;
        }
        boolean[] checked = new boolean[keys.size()];
        for (int i = 0; i < keys.size(); i++) checked[i] = before.contains(keys.get(i));
        builder.setMultiChoiceItems(labels.toArray(new String[0]), checked, (d, i, enabled) -> {
            if (enabled) edited.add(keys.get(i));
            else edited.remove(keys.get(i));
        });
        show(builder.setPositiveButton(page.tr("Сохранить", "Save"), (d, w) -> save(before, edited)));
    }

    private void save(Set<String> before, Set<String> edited) {
        if (!valid() || !pinCurrent() || !before.equals(ids(prefs)) || before.equals(edited)) return;
        if (!Collections.disjoint(edited, prefs.getStringSet("localHidden120", Collections.emptySet()))) {
            failure(page.tr("Проверьте секретные папки", "Check your secret folders"));
            return;
        }
        prefs.edit().putStringSet(IDS, new HashSet<>(edited)).apply();
        MakuDialogs.lockFolders();
        NotificationsController notifications = NotificationsController.getInstance(account);
        notifications.hideNotifications();
        notifications.showNotifications();
        NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.dialogsNeedReload, true);
        Toast.makeText(host, page.tr("Список чатов обновлён", "Chat list updated"), Toast.LENGTH_SHORT).show();
    }
}
