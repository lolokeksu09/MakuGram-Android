// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.makugram;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.TextUtils;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.Toast;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.IntConsumer;
import org.json.JSONArray;
import org.json.JSONException;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.tlgen.TLGen_Chat;
import org.telegram.tlgen.TLGen_Dialog;
import org.telegram.tlgen.TLGen_User;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ChatActivity;

/**
 * Local tools attached to an existing Telegram chat. Only the text explicitly
 * entered as a template is stored on disk. Optional revisions live only in the open chat.
 */
public final class VentryChatActions {
    private static final String PREFIX = "v30Work.";
    private static final String REPLIES = PREFIX + "templates", BOOKS = PREFIX + "bookmarks",
            FOLDERS = PREFIX + "filters", COLOR = PREFIX + "color.", TINT = PREFIX + "tints.", PROVIDER = PREFIX + "translator",
            LANGUAGE = PREFIX + "target", TAP = "v30Tap", SWIPE = "v30Swipe", HOLD = PREFIX + "hold";
    private static final String[] LANGUAGES = {"ru", "en", "ar", "de", "es", "fr", "it", "pt", "tr", "uk",
            "uz", "kk", "ka", "az", "zh", "ja", "ko", "hi", "fa", "id"};
    private static final String[] NAMES = {"Русский", "English", "العربية", "Deutsch", "Español",
            "Français", "Italiano", "Português", "Türkçe", "Українська", "Oʻzbekcha", "Қазақша",
            "ქართული", "Azərbaycan dili", "中文", "日本語", "한국어", "हिन्दी", "فارسی", "Bahasa Indonesia"};

    /** Callbacks are bound to one live ChatActivity, including its initial dialog and account. */
    public interface Bridge {
        boolean ready();
        boolean writable();
        int[] recentIds(int limit);
        MessageObject loaded(int id);
        boolean isPeerNoForwards();
        void insert(String text);
        void translate(String language, String text);
        void recolor();
        VentryEdits edits();
        VentryInline inline();
        androidx.recyclerview.widget.RecyclerView list();
    }

    private final BaseFragment host;
    private final Activity activity;
    private final int account;
    private final long owner;
    private final long peer;
    private final MessageObject message;
    private final Bridge bridge;
    private final SharedPreferences prefs;
    private final MessagesController mc;

    private VentryChatActions(BaseFragment host, MessageObject message, Bridge bridge) {
        this.host = host;
        activity = host.getParentActivity();
        account = host.getCurrentAccount();
        owner = Port120.owner(account);
        peer = host instanceof ChatActivity chat ? chat.getDialogId() : 0;
        this.message = message;
        this.bridge = bridge;
        prefs = owner <= 0 || activity == null ? null : MakuSettings.prefs(activity, owner);
        mc = MessagesController.getInstance(account);
    }

    static final class Rules {
        static boolean securityPeer(long did) {
            return did == 777000L || did == 489000L || did == 489001L;
        }

        static boolean privacyChanged(String key) {
            return key == null || key.equals("streamerMode") || key.startsWith("hiddenUsers")
                    || key.startsWith("fullHiddenUsers") || key.equals("hideDialogsInSearch")
                    || key.equals("hiddenDialogIds") || key.equals("localHidden120")
                    || key.equals("secretArchiveFoldersEnabled") || key.equals("ventryVaultPeers20");
        }

        static int index(int value, int max, int fallback) {
            return value >= 0 && value <= max ? value : fallback;
        }

        static String single(String value) {
            return value.replace('\n', ' ').replace('\r', ' ').replace('\t', ' ').trim();
        }

        static String[] words(String query) {
            return query.toLowerCase(Locale.ROOT).split("\\s+");
        }

        static boolean matches(String title, String[] tokens, int type, int requested, boolean unreadOnly,
                               boolean unread, boolean soundOnly, boolean muted) {
            if ((requested != 0 && type != requested) || (unreadOnly && !unread) || (soundOnly && muted)) return false;
            if (tokens.length == 0 || tokens.length == 1 && tokens[0].isEmpty()) return true;
            String candidate = title.toLowerCase(Locale.ROOT);
            for (String token : tokens) {
                if (!candidate.contains(token)) return false;
            }
            return true;
        }

        static boolean activity(int mode, long last, long now) {
            if (mode == 0) return true;
            if (last <= 0 || now <= 0) return false;
            long age = now - last;
            return switch (mode) {
                case 1 -> age < 86400L;
                case 2 -> age < 7L * 86400;
                case 3 -> age < 30L * 86400;
                case 4 -> age >= 30L * 86400;
                case 5 -> age >= 90L * 86400;
                default -> false;
            };
        }

        static Set<String> tags(String text) {
            Set<String> result = new LinkedHashSet<>();
            for (String token : text.toLowerCase(Locale.ROOT).split("[\\s,]+")) {
                if (token.startsWith("#")) token = token.substring(1);
                if (!token.isEmpty()) result.add(token);
            }
            return result;
        }

        static boolean deleted(long sourceChannel, long removedChannel, int id, Set<Integer> removed) {
            return id > 0 && sourceChannel >= 0 && sourceChannel == removedChannel && removed.contains(id);
        }

        static int limit(boolean bookmarks, boolean folders) { return bookmarks ? 200 : folders ? 12 : 32; }
    }

    private static int number(SharedPreferences p, String key, int max, int fallback) {
        try {
            return p == null ? fallback : Rules.index(p.getInt(key, fallback), max, fallback);
        } catch (ClassCastException invalid) {
            return fallback;
        }
    }

    public static int gesture(int account, boolean doubleTap) {
        return number(VentryControl.prefs(account), doubleTap ? TAP : SWIPE, 7, 0);
    }

    public static int theme(int account, long did) {
        if (did == 0 || DialogObject.isEncryptedDialog(did)
                || !DialogObject.isUserDialog(did) && !DialogObject.isChatDialog(did)) return 0;
        SharedPreferences p = VentryControl.prefs(account);
        if (p == null || StreamerPreferences.enabled(p)) return 0;
        int base = number(p, COLOR + did, VentryStudioData.NAMES.length, 0);
        return base == 0 ? 0 : VentryTuning.chat(base, number(p, TINT + did, 0x55, 0));
    }

    /** Called only by the local dialog's provider. No preferences, I/O or allocations in the draw path. */
    public static int paint(int preset, int key, int fallback, boolean dark) {
        int tints = preset >>> 4;
        preset &= 15;
        if (preset < 1 || preset > VentryStudioData.NAMES.length) return fallback;
        if (key == Theme.key_chat_outBubbleGradient1 || key == Theme.key_chat_outBubbleGradient2
                || key == Theme.key_chat_outBubbleGradient3 || key == Theme.key_chat_outBubbleGradientAnimated) return 0;
        final int index = preset - 1;
        final int accent = (dark ? VentryStyle.NIGHT : VentryStyle.DAY)[index];
        int color;
        boolean incoming = key == Theme.key_chat_inBubble || key == Theme.key_chat_inBubbleSelected;
        boolean outgoing = key == Theme.key_chat_outBubble || key == Theme.key_chat_outBubbleSelected;
        int choice = incoming ? tints & 15 : outgoing ? tints >>> 4 : 0;
        if (choice > 0 && choice <= VentryStyle.DAY.length) {
            int surface = VentryStyle.palette(preset, dark, VentryStyle.SURFACE, 100, index);
            boolean selected = key == Theme.key_chat_inBubbleSelected || key == Theme.key_chat_outBubbleSelected;
            color = androidx.core.graphics.ColorUtils.blendARGB(surface, (dark ? VentryStyle.NIGHT : VentryStyle.DAY)[choice-1],
                    selected ? (dark ? .29f : .23f) : (dark ? .18f : .12f));
        } else if (key == Theme.key_chat_inBubble || key == Theme.key_chat_messagePanelBackground) {
            color = VentryStyle.palette(preset, dark, VentryStyle.SURFACE, 100, index);
        } else if (key == Theme.key_chat_outBubble || key == Theme.key_chat_inBubbleSelected
                || key == Theme.key_chat_outBubbleSelected) {
            int surface = VentryStyle.palette(preset, dark, VentryStyle.SURFACE, 100, index);
            color = androidx.core.graphics.ColorUtils.blendARGB(surface, accent,
                    key == Theme.key_chat_outBubble ? (dark ? .16f : .10f) : (dark ? .27f : .21f));
        } else if (key == Theme.key_chat_messageTextIn || key == Theme.key_chat_messageTextOut
                || key == Theme.key_chat_messagePanelText || key == Theme.key_chat_outReplyMessageText
                || key == Theme.key_chat_inReplyMessageText) {
            color = VentryStyle.palette(preset, dark, VentryStyle.TEXT, 100, index);
        } else if (key == Theme.key_chat_messagePanelHint || key == Theme.key_chat_messagePanelIcons
                || key == Theme.key_chat_inTimeText || key == Theme.key_chat_outTimeText) {
            color = VentryStyle.palette(preset, dark, VentryStyle.MUTED, 100, index);
        } else if (key == Theme.key_chat_messageLinkIn || key == Theme.key_chat_messageLinkOut
                || key == Theme.key_chat_messagePanelSend || key == Theme.key_chat_messagePanelCursor
                || key == Theme.key_chat_outSentCheck || key == Theme.key_chat_outSentCheckRead
                || key == Theme.key_chat_inVoiceSeekbarFill || key == Theme.key_chat_outVoiceSeekbarFill
                || key == Theme.key_chat_inReplyLine || key == Theme.key_chat_outReplyLine
                || key == Theme.key_chat_inReplyNameText || key == Theme.key_chat_outReplyNameText) {
            color = accent;
        } else return fallback;
        return (fallback & 0xff000000) | (color & 0xffffff);
    }

    /** One snapshot per list. A selection always rechecks against live settings. */
    static final class Visibility {
        private final int account;
        private final long owner;
        private final HiddenUsers masked, excluded;
        private final Set<String> secret, vault;
        private final Set<Long> dialogs;

        Visibility(Context c, int account, long owner) {
            this.account = account;
            this.owner = owner;
            masked = users(c, owner, HiddenUsers.Mode.MASK);
            excluded = users(c, owner, HiddenUsers.Mode.FULL);
            Set<Long> legacy = null;
            Set<String> secretIds = null, vaultIds = null;
            try {
                SharedPreferences p = MakuSettings.prefs(c, owner);
                legacy = p.getBoolean("hideDialogsInSearch", false)
                        ? PrivacyPolicy.hiddenDialogs(p.getString("hiddenDialogIds", "")) : java.util.Collections.emptySet();
                secretIds = MakuDialogs.secretIds(account);
                vaultIds = VentryVault.ids(p);
            } catch (ClassCastException | IllegalArgumentException invalid) {
                // Refuse to list peers when a protection list cannot be read.
            }
            dialogs = legacy;
            secret = secretIds;
            vault = vaultIds;
        }

        private static HiddenUsers users(Context c, long owner, HiddenUsers.Mode mode) {
            try {
                return HiddenStore.hiddenUsersEnabled(c, owner, mode)
                        ? HiddenStore.hiddenUsers(c, owner, mode) : HiddenUsers.empty();
            } catch (ClassCastException | IllegalArgumentException invalid) {
                return null;
            }
        }

        boolean hidden(long did) {
            String id = Long.toString(did);
            return dialogs == null || secret == null || vault == null || masked == null || excluded == null
                    || secret.contains(id) || vault.contains(id) || dialogs.contains(did)
                    || Rules.securityPeer(did) || UserObject.isService(did)
                    || did == UserObject.VERIFY || did == UserObject.OAUTH
                    || MakuSettings.matchesHiddenPeer(masked, account, owner, did)
                    || MakuSettings.matchesHiddenPeer(excluded, account, owner, did);
        }

        boolean visible(long did) {
            return did != 0 && !DialogObject.isEncryptedDialog(did)
                    && (DialogObject.isUserDialog(did) || DialogObject.isChatDialog(did)) && !hidden(did);
        }

        private boolean protectedSource(long did) {
            return did != 0 && (hidden(did) || MessagesController.getInstance(account).isPeerNoForwards(did));
        }

        boolean safeForward(MessageObject message) {
            var source = message.messageOwner.fwd_from;
            return source == null || !protectedSource(MessageObject.getPeerId(source.from_id))
                    && !protectedSource(MessageObject.getPeerId(source.saved_from_id))
                    && !protectedSource(MessageObject.getPeerId(source.saved_from_peer));
        }
    }

    public static boolean canUse(ChatActivity chat, MessageObject m) {
        int a = chat.getCurrentAccount();
        long owner = Port120.owner(a), did = chat.getDialogId();
        Context c = ApplicationLoader.applicationContext;
        if (a != UserConfig.selectedAccount || owner <= 0 || c == null || SharedConfig.appLocked
                || SharedConfig.isWaitingForPasscodeEnter || MakuSettings.streamerMode(c, owner)) return false;
        Visibility visibility = new Visibility(c, a, owner);
        if (!visibility.visible(did)) return false;
        return m == null || usableMessage(chat, m, c, a, did, visibility);
    }

    private static boolean usableMessage(ChatActivity chat, MessageObject m, Context c, int a,
                                         long did, Visibility visibility) {
        return m.currentAccount == a && m.messageOwner != null && m.getDialogId() == did && m.getId() > 0
                && (m.messageOwner.action == null || m.messageOwner.action instanceof org.telegram.tlgen.TLGen_MessageAction_messageActionEmpty)
                && !m.deleted && !m.preview && !m.isRepostPreview && !m.isEditing()
                && !m.isBotPendingDraft && !m.scheduled && !m.isSending() && !m.isSendError()
                && !m.isSponsored() && !m.isQuickReply() && !m.isStory() && !m.isEphemeral()
                && !m.isSecret() && !m.isSecretMedia() && !m.isHiddenSensitive() && !m.isRestrictedMessage
                && !m.hasMediaSpoilers() && !m.isPaid() && !m.isPaidSuggestedPostProtected()
                && m.type != MessageObject.TYPE_PAID_MEDIA && !m.hasExtendedMedia() && !m.hasRevealedExtendedMedia()
                && !m.isVoiceOnce() && !m.isRoundOnce()
                && !m.messageOwner.noforwards && !chat.isPeerNoForwards() && m.canForwardMessage()
                && !MessagesController.getInstance(a).isPeerNoForwards(did)
                && !visibility.hidden(m.getFromChatId()) && visibility.safeForward(m)
                && !MakuSettings.shouldConcealMessage(c, a, m) && !MakuSettings.isFullyHiddenIncomingMessage(c, a, m)
                && !MakuSettings.hideReplyPreview(c, a, m)
                && !MakuSettings.hideOrdinaryHistoryMessage(c, a, did < 0, m);
    }

    private boolean valid() {
        return prefs != null && owner > 0 && host.getCurrentAccount() == account && account == UserConfig.selectedAccount
                && Port120.owner(account) == owner && host.getParentActivity() == activity
                && !host.isPaused() && !activity.isFinishing() && !activity.isDestroyed()
                && !SharedConfig.appLocked && !SharedConfig.isWaitingForPasscodeEnter
                && !MakuSettings.streamerMode(activity, owner)
                && (bridge == null || bridge.ready());
    }

    private static String tr(String ru, String en) { return Port120.tr(ru, en); }

    private void toast(String text) {
        if (valid()) Toast.makeText(activity, text, Toast.LENGTH_SHORT).show();
    }

    private void dialog(AlertDialog.Builder builder) {
        if (!valid()) return;
        showPrivate(builder.create());
    }

    private void showPrivate(AlertDialog d) {
        if (valid() && protectDialog(d, prefs)) host.showDialog(d);
    }

    // All peer name pickers must close when their visibility snapshot expires.
    static boolean protectDialog(AlertDialog d, SharedPreferences prefs) {
        if (d.getWindow() == null || prefs == null || SharedConfig.appLocked
                || SharedConfig.isWaitingForPasscodeEnter || StreamerPreferences.enabled(prefs)) return false;
        d.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        View root = d.getWindow().getDecorView();
        if (android.os.Build.VERSION.SDK_INT >= 30)
            root.setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS);
        // A picker is a snapshot. Close it if a peer on it may have just been concealed.
        root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            final SharedPreferences.OnSharedPreferenceChangeListener watch = (p, key) -> {
                if (Rules.privacyChanged(key) && d.isShowing()) d.dismiss();
            };
            public void onViewAttachedToWindow(View v) { prefs.registerOnSharedPreferenceChangeListener(watch); }
            public void onViewDetachedFromWindow(View v) { prefs.unregisterOnSharedPreferenceChangeListener(watch); }
        });
        return true;
    }

    private AlertDialog.Builder box(String title) {
        return new AlertDialog.Builder(activity).setTitle(title).setNegativeButton(android.R.string.cancel, null);
    }

    private void later(Runnable action) {
        AndroidUtilities.runOnUIThread(() -> { if (valid()) action.run(); });
    }

    private void choose(String title, List<String> labels, IntConsumer pick) {
        dialog(box(title).setItems(labels.toArray(new String[0]), (d, i) -> later(() -> pick.accept(i))));
    }

    private void confirm(String title, String detail, String accept, Runnable action) {
        dialog(box(title).setMessage(detail).setPositiveButton(accept, (d, i) -> later(action)));
    }

    static String[] gestures(boolean ru) {
        return ru ? new String[]{"Как в Telegram", "Добавить закладку", "Шаблоны ответов", "Инструменты чата",
                    "Перевод", "Напомнить", "История правок", "Открыть закладки"}
                : new String[]{"Telegram default", "Add bookmark", "Reply templates", "Chat tools",
                    "Translate", "Remind me", "Edit history", "Open bookmarks"};
    }

    static String[] shortcuts(boolean ru) {
        return ru ? new String[]{"Только обычное меню", "Добавить закладку", "Перевести", "Напомнить", "История правок", "Шаблоны ответов", "Открыть закладки", "Умные папки"}
                : new String[]{"Default menu only", "Add bookmark", "Translate", "Remind me", "Edit history", "Reply templates", "Open bookmarks", "Smart folders"};
    }

    public static int shortcut(int account) {
        return number(VentryControl.prefs(account), HOLD, 7, 0);
    }

    public static String shortcutLabel(int choice) {
        return shortcuts(tr("ru", "en").equals("ru"))[Rules.index(choice, 7, 0)];
    }

    private static String[] providers(boolean ru) {
        return new String[]{"Telegram", ru ? "Выбрать приложение" : "Choose another app"};
    }

    private static void option(MakuSettingsActivity page, int icon, String title, String key, String[] choices, int fallback) {
        SharedPreferences p = MakuSettings.prefs(page.content.getContext(), page.userId);
        int selected = number(p, key, choices.length - 1, fallback);
        page.action(icon, title, () -> {
            if (!page.accountValid() || page.isPaused() || page.getParentActivity() == null
                    || page.getCurrentAccount() != UserConfig.selectedAccount) return;
            page.showDialog(new AlertDialog.Builder(page.getParentActivity()).setTitle(title)
                    .setSingleChoiceItems(choices, selected, (d, i) -> {
                        if (page.accountValid() && !page.isPaused() && page.getCurrentAccount() == UserConfig.selectedAccount) {
                            p.edit().putInt(key, i).apply();
                            d.dismiss();
                            page.refreshV3();
                        }
                    }).setNegativeButton(android.R.string.cancel, null).create());
        }).setTag(key);
        page.label(choices[selected], false);
    }

    private static void launch(MakuSettingsActivity page, java.util.function.Consumer<VentryChatActions> action) {
        if (!page.accountValid() || page.getParentActivity() == null || page.isPaused()
                || page.getCurrentAccount() != UserConfig.selectedAccount) return;
        VentryChatActions session = new VentryChatActions(page, null, null);
        if (session.valid()) action.accept(session);
    }

    // Legacy workspace is only reachable by old links and user-selected shortcuts.
    public static void render(MakuSettingsActivity page) {
        if (page.userId <= 0) return;
        page.label(page.tr("В чатах", "In your chats"), true);
        foldersRow(page);
        messages(page);
        themesRow(page);
        gestures(page);
        translation(page);
    }

    private static boolean personal(MakuSettingsActivity page) {
        return page.accountValid() && !MakuSettings.streamerMode(page.content.getContext(), page.userId);
    }

    static void foldersRow(MakuSettingsActivity page) {
        if (!personal(page)) {
            page.label(page.tr("Личные инструменты скрыты в режиме стримера.", "Personal tools are hidden in streamer mode."), false);
            return;
        }
        page.action(R.drawable.msg_list, page.tr("Умные папки", "Smart folders"), () -> launch(page, VentryChatActions::folders)).setTag(FOLDERS);
        page.label(page.tr("Папки, шаблоны, закладки и темы хранятся на устройстве до выхода из аккаунта.",
                "Folders, templates, bookmarks and themes stay on this device until you log out."), false);
    }

    static void messages(MakuSettingsActivity page) {
        if (!personal(page)) return;
        page.action(R.drawable.msg_discussion, page.tr("Шаблоны ответов", "Reply templates"), () -> launch(page, VentryChatActions::templates)).setTag(REPLIES);
        page.action(R.drawable.msg_saved, page.tr("Закладки сообщений", "Message bookmarks"), () -> launch(page, VentryChatActions::bookmarks)).setTag(BOOKS);
        page.action(R.drawable.msg_list, page.tr("История правок", "Edit history"), () ->
                launch(page, tools -> tools.changeHistory(page))).setTag(VentryEdits.KEY);
        page.label(editSummary(page), false).setTag("edits-summary");
    }

    private static String editSummary(MakuSettingsActivity page) {
        return VentryEdits.enabled(MakuSettings.prefs(page.content.getContext(), page.userId)) ? page.tr("Включена до закрытия каждого чата. Хранятся до пяти предыдущих версий текста.",
                "Up to five earlier versions of each text are kept while its chat is open.")
                : page.tr("Выключена. Предыдущие версии сообщений не записываются.",
                "Off. Earlier versions are not recorded.");
    }

    static void themesRow(MakuSettingsActivity page) {
        if (!personal(page)) return;
        page.action(R.drawable.msg_colors, page.tr("Темы отдельных чатов", "Individual chat themes"), () -> launch(page, VentryChatActions::themes)).setTag(COLOR);
    }

    static void gestures(MakuSettingsActivity page) {
        boolean ru = page.tr("ru", "en").equals("ru");
        page.label(page.tr("Жесты для сообщений", "Message gestures"), true);
        option(page, R.drawable.msg_discussion, page.tr("Свайп для ответа", "Reply swipe"), SWIPE, gestures(ru), 0);
        option(page, R.drawable.msg_fave, page.tr("Двойное касание", "Double tap"), TAP, gestures(ru), 0);
        option(page, R.drawable.msg_list, page.tr("Команда при удержании", "Long-press shortcut"), HOLD, shortcuts(ru), 0);
        page.label(page.tr("Добавляет выбранную команду в меню сообщения.", "Adds your chosen action to the message menu."), false);
    }

    static void translation(MakuSettingsActivity page) {
        boolean ru = page.tr("ru", "en").equals("ru");
        if (personal(page)) {
            page.action(R.drawable.msg_translate, page.tr("Автоперевод чатов", "Auto-translate chats"),
                    () -> launch(page, VentryChatActions::automaticChats)).setTag("v33AutoTranslate");
            page.label(page.tr("Автоперевод доступен в чатах, для которых Telegram определил язык и разрешил перевод. В личном чате откройте «Инструменты чата» для просмотра статистики переписки.",
                    "Auto-translation is available where Telegram detects a language and allows full chat translation. Open Chat tools in a private chat for conversation statistics."), false);
        }
        page.label(page.tr("Перевод по запросу", "Translate on demand"), true);
        option(page, R.drawable.msg_translate, page.tr("Переводчик", "Translator"), PROVIDER, providers(ru), 0);
        option(page, R.drawable.msg_list, page.tr("Язык перевода", "Translation language"), LANGUAGE, NAMES, ru ? 0 : 1);
        page.label(page.tr("Перевод Telegram появится под сообщением. Повторите команду, чтобы скрыть перевод. Передача текста в другое приложение требует подтверждения.",
                "Telegram translations appear below the message. Repeat the action to hide them. Sharing text with another app requires confirmation."), false);
    }

    public static void open(ChatActivity chat, MessageObject message, int action, Bridge bridge) {
        if (chat.getParentActivity() == null || !bridge.ready()) return;
        VentryChatActions tools = new VentryChatActions(chat, message, bridge);
        if (!tools.valid()) return;
        if (action >= 11 && action <= 17 && message != null) {
            if (shortcut(tools.account) == action - 10) tools.direct(action - 10);
            return;
        }
        if (action == 1 && message != null) tools.mark();
        else if (action == 2 && bridge.writable()) tools.templates();
        else if (action >= 4 && action <= 6 && message != null) tools.direct(action - 2);
        else if (action == 7) tools.bookmarks();
        else tools.menu();
    }

    private void direct(int command) {
        switch (command) {
            case 1: mark(); return;
            case 2:
                if (!translatable()) {
                    toast(tr("Перевод недоступен для этого сообщения", "Translation unavailable for this message"));
                    return;
                }
                translate(message.messageOwner, message.messageOwner.edit_date, message.messageOwner.message,
                        number(prefs, PROVIDER, 1, 0));
                return;
            case 3: reminder(); return;
            case 4: history(); return;
            case 5: templates(); return;
            case 6: bookmarks(); return;
            case 7: folders(); return;
            default: menu();
        }
    }

    private void changeHistory(MakuSettingsActivity page) {
        boolean next = !VentryEdits.enabled(prefs);
        LinearLayout form = page.content;
        Runnable change = () -> {
            if (form == null || page.content != form || !valid() || !page.accountValid() || next == VentryEdits.enabled(prefs)) return;
            prefs.edit().putBoolean(VentryEdits.KEY, next).apply();
            TextView summary = form.findViewWithTag("edits-summary");
            if (summary != null) summary.setText(editSummary(page));
        };
        if (!next) change.run();
        else confirm(tr("Запоминать правки?", "Remember edits?"),
                tr("Только пока открыт чат. До пяти редакций последних 40 изменённых сообщений в памяти. При уходе из чата или удалении сообщения его история стирается. Секретные, защищённые и временные сообщения исключены.",
                   "Only while a chat is open. Up to five revisions of the last 40 edited messages stay in memory. Leaving the chat or deleting a message clears its history. Secret, protected and temporary messages are excluded."),
                tr("Включить", "Enable"), change);
    }

    private void history() {
        if (!valid() || message == null) return;
        if (!VentryEdits.enabled(prefs)) {
            toast(tr("Включите историю правок в инструментах чатов", "Enable edit history in Chat tools"));
            return;
        }
        List<VentryRevisions.Entry> versions = bridge.edits().versions(owner, message);
        if (versions.isEmpty()) {
            toast(tr("С момента открытия чата доступных правок нет", "No available edits since opening this chat"));
            return;
        }
        java.text.DateFormat time = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.MEDIUM);
        LinearLayout form = form();
        for (VentryRevisions.Entry entry : versions) {
            paragraph(form, time.format(new java.util.Date(entry.time * 1000L)), true);
            paragraph(form, entry.text, false);
        }
        int id = message.getId();
        AlertDialog d = box(tr("Предыдущие версии", "Previous versions")).setView((View) form.getParent())
                .setNeutralButton(tr("Очистить", "Clear"), (ignored, which) -> bridge.edits().removed(Arrays.asList(id)))
                .create();
        bridge.edits().track(d, id);
        showPrivate(d);
    }

    private void reminder() {
        if (!valid() || message == null) return;
        String[] times = {tr("Через час", "In one hour"), tr("Завтра в 09:00", "Tomorrow at 09:00"),
                tr("Через неделю в 09:00", "In a week at 09:00")};
        choose(tr("Напомнить о сообщении", "Message reminder"), Arrays.asList(times), choice ->
                confirm(tr("Добавить в календарь?", "Add to calendar?"),
                        tr("Календарь получит ссылку с номерами чата и сообщения. Текст и имя не передаются. Проверьте время, включите уведомление и сохраните событие в календаре.",
                           "Calendar receives a link with the chat and message IDs. No name or message text. Check the time, add an alert and save in Calendar."),
                        tr("Открыть календарь", "Open Calendar"),
                        () -> { if (valid()) VentryMessagePanel.calendar(activity, peer, message.getId(), choice); }));
    }

    private TextView paragraph(LinearLayout form, String text, boolean heading) {
        TextView view = new TextView(activity);
        view.setText(text);
        view.setTextSize(heading ? 13 : 16);
        view.setTypeface(heading ? android.graphics.Typeface.DEFAULT_BOLD : android.graphics.Typeface.DEFAULT);
        view.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        view.setPaddingRelative(0, AndroidUtilities.dp(heading ? 12 : 4), 0, AndroidUtilities.dp(4));
        form.addView(view, new LinearLayout.LayoutParams(-1, -2));
        return view;
    }

    private void parallelText(Object source, int edited, String text, int provider, int target, Runnable nativeSheet) {
        if (mc.getTranslateController().isTranslatingDialog(peer)) {
            toast(tr("Сначала отключите автоперевод чата", "Turn off chat auto-translation first"));
            return;
        }
        // Screen readers need selectable text and focusable controls in a real window.
        var accessibility = (android.view.accessibility.AccessibilityManager)
                activity.getSystemService(Context.ACCESSIBILITY_SERVICE);
        if ((accessibility == null || !accessibility.isTouchExplorationEnabled())
                && bridge.inline().toggle(bridge.list(), host, message, prefs, LANGUAGES[target], NAMES[target],
                    () -> sameTranslation(source, edited, text, provider))) return;
        LinearLayout form = form();
        paragraph(form, text, false);
        paragraph(form, NAMES[target], true);
        TextView translated = paragraph(form, tr("Перевод…", "Translating…"), false);
        translated.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        AlertDialog d = box(tr("Перевод", "Translation")).setView((View) form.getParent())
                .setNeutralButton(tr("Открыть переводчик", "Open translator"), (ignored, which) -> later(() -> {
                    if (sameTranslation(source, edited, text, provider)) nativeSheet.run();
                })).create();
        bridge.edits().track(d, message.getId());
        var panel = new java.lang.ref.WeakReference<>(d);
        bridge.inline().trackPanel(() -> {
            AlertDialog shown = panel.get();
            if (shown != null && shown.isShowing()) shown.dismiss();
        });
        d.setOnShowListener(ignored -> VentryMessagePanel.translate(account, peer, message.getId(),
                LANGUAGES[target], translated, () -> d.isShowing() && sameTranslation(source, edited, text, provider),
                () -> translated.setText(tr("Не удалось перевести. Попробуйте открыть переводчик.",
                        "Translation unavailable. Try opening the translator."))));
        showPrivate(d);
    }

    // Keep a single source of truth. Telegram owns access checks, target language, persistence,
    // message updates, and cancellation of whole-chat translation when it is turned off.
    private boolean autoEligible(long did, Visibility visibility) {
        if (did == owner || did == 0 || (bridge != null && (did != peer || bridge.isPeerNoForwards()))) return false;
        var controller = mc.getTranslateController();
        return controller.isFeatureAvailable(did)
                && (controller.isDialogTranslatable(did) || controller.isTranslatingDialog(did))
                && !controller.isTranslateDialogHidden(did) && !mc.isPeerNoForwards(did)
                && !title(did, visibility).isEmpty();
    }

    private void changeAutomatic(long did, boolean wasOn) {
        if (!valid()) return;
        var controller = mc.getTranslateController();
        if (!autoEligible(did, new Visibility(activity, account, owner))
                || controller.isTranslatingDialog(did) != wasOn) return;
        String language = controller.getDialogTranslateTo(did);
        if (!wasOn && (language == null || language.isEmpty())) return;
        String detail = wasOn
                ? tr("В этом чате снова будут показаны исходные сообщения.",
                     "Show the original messages in this chat again.")
                : tr("Telegram будет автоматически переводить входящие сообщения в этом чате. Язык можно изменить в панели перевода Telegram.",
                     "Telegram will automatically translate incoming messages in this chat. The language can be changed in Telegram’s translation bar.")
                        + "\n\n" + tr("Язык перевода · ", "Target language · ") + language.toUpperCase(Locale.ROOT);
        confirm(title(did), detail, wasOn ? tr("Выключить", "Turn off") : tr("Включить", "Turn on"), () -> {
            if (!valid() || !autoEligible(did, new Visibility(activity, account, owner))
                    || wasOn != controller.isTranslatingDialog(did)
                    || (!wasOn && !language.equals(controller.getDialogTranslateTo(did)))) return;
            if (bridge != null) bridge.inline().clear();
            if (controller.toggleTranslatingDialog(did, !wasOn)) {
                toast(wasOn ? tr("Автоперевод выключен", "Auto-translation off")
                        : tr("Автоперевод включён", "Auto-translation on"));
            }
        });
    }

    private void automaticChats() {
        if (!valid()) return;
        List<String> names = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        Visibility visibility = new Visibility(activity, account, owner);
        Set<Long> added = new HashSet<>();
        var controller = mc.getTranslateController();
        for (int section = 0; section <= 1; section++) for (TLGen_Dialog row : mc.getDialogs(section)) {
            if (row == null) continue;
            final long did = row.id;
            if (!added.add(did) || !autoEligible(did, visibility)) continue;
            boolean enabled = controller.isTranslatingDialog(did);
            names.add(title(did, visibility) + "  ·  " + (enabled ? tr("Вкл.", "On") : tr("Выкл.", "Off")));
            actions.add(() -> changeAutomatic(did, enabled));
        }
        if (names.isEmpty()) {
            explainAutomatic();
            return;
        }
        choose(tr("Автоперевод чатов", "Auto-translate chats"), names, choice -> actions.get(choice).run());
    }

    private void explainAutomatic() {
        dialog(box(tr("Автоперевод чатов", "Auto-translate chats"))
                .setMessage(tr("Откройте чат на другом языке и дождитесь появления панели перевода Telegram. Перевод всего чата доступен с Telegram Premium и в некоторых каналах. Проверьте настройки перевода в разделе «Язык».",
                        "Open a chat in another language and wait for Telegram’s translation bar. Full chat translation is available with Telegram Premium and in some channels. Check translation under Language settings.")));
    }

    private boolean personal() {
        if (peer == owner || !DialogObject.isUserDialog(peer) || bridge == null
                || bridge.isPeerNoForwards() || mc.isPeerNoForwards(peer)) return false;
        TLGen_User user = mc.getUser(peer);
        return user != null && !user.deleted && !user.bot && !title(peer).isEmpty();
    }

    private void statistics() {
        if (!valid() || !personal() || !(host instanceof ChatActivity chat)) return;
        final int[] ids = bridge.recentIds(VentryConversation.LIMIT);
        LinearLayout form = form();
        TextView result = paragraph(form, tr("Подсчёт сообщений…", "Counting messages…"), false);
        result.setSaveEnabled(false);
        result.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        paragraph(form, tr("Учитываются только доступные сообщения из последних 500 загруженных записей этого чата. Подсчёт выполняется на устройстве.",
                "Only available messages in the latest 500 loaded entries of this chat are counted. The calculation runs on this device."), true);
        AlertDialog d = new AlertDialog.Builder(activity).setTitle(tr("Статистика переписки", "Conversation statistics"))
                .setView((View) form.getParent()).setPositiveButton(android.R.string.ok, null).create();
        // Keep Telegram's mutable message objects on the UI thread, but yield between short batches.
        class Count implements Runnable {
            final VentryConversation stats = new VentryConversation();
            int at;
            public void run() {
                if (!d.isShowing() || !result.isAttachedToWindow()) return;
                if (!valid() || !personal()) {
                    d.dismiss();
                    return;
                }
                Visibility visibility = new Visibility(activity, account, owner);
                long until = System.nanoTime() + 2_500_000L;
                do {
                    if (at == ids.length) {
                        result.setText(summary(stats));
                        return;
                    }
                    MessageObject m = bridge.loaded(ids[at++]);
                    if (m == null || m.messageOwner == null || m.messageOwner.ttl != 0
                            || m.messageOwner.ttl_period != 0 || m.messageOwner.destroyTime != 0
                            || m.messageOwner.destroyTimeMillis != 0 || m.type < 0
                            || !usableMessage(chat, m, activity, account, peer, visibility)) continue;
                    stats.add(m.messageOwner.date, m.isOut(), m.type);
                } while (System.nanoTime() < until);
                result.postOnAnimation(this);
            }
        }
        Count job = new Count();
        d.setOnShowListener(ignored -> result.postOnAnimation(job));
        d.setOnDismissListener(ignored -> result.removeCallbacks(job));
        showPrivate(d);
    }

    private String summary(VentryConversation stats) {
        if (stats.total() == 0) return tr("Среди загруженных сообщений нет доступных для подсчёта.",
                "There are no eligible messages among the loaded items.");
        var dates = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT);
        String top = String.format(Locale.getDefault(), "%02d:00–%02d:59", stats.peak(), stats.peak());
        return tr("Всего сообщений", "Messages") + "   " + stats.total()
                + "\n" + tr("Получено", "Received") + "   " + stats.received
                + "\n" + tr("Отправлено", "Sent") + "   " + stats.sent
                + "\n\n" + dates.format(new java.util.Date(stats.first * 1000L))
                + " – " + dates.format(new java.util.Date(stats.last * 1000L))
                + "\n" + tr("Дней с сообщениями", "Active days") + "   " + stats.days()
                + (stats.peakCount() > 1 ? "\n" + tr("Самое активное время", "Busiest hour") + "   " + top : "")
                + "\n\n" + tr("Фото", "Photos") + "   " + stats.photos
                + "\n" + tr("Видео", "Videos") + "   " + stats.video
                + "\n" + tr("Голосовые", "Voice messages") + "   " + stats.voice
                + "\n" + tr("Кружки", "Video messages") + "   " + stats.round
                + "\n" + tr("Файлы", "Files") + "   " + stats.files;
    }

    private void additionalActions(List<String> rows, List<Runnable> actions) {
        if (message == null) {
            if (personal()) {
                rows.add(tr("Статистика переписки", "Conversation statistics"));
                actions.add(this::statistics);
            }
            if (peer != owner && !mc.isPeerNoForwards(peer) && !bridge.isPeerNoForwards()) {
                boolean available = autoEligible(peer, new Visibility(activity, account, owner));
                boolean on = available && mc.getTranslateController().isTranslatingDialog(peer);
                rows.add(tr("Автоперевод", "Auto-translation") + "  ·  " + (!available ? tr("Условия", "Availability")
                        : on ? tr("Вкл.", "On") : tr("Выкл.", "Off")));
                actions.add(available ? () -> changeAutomatic(peer, on) : this::explainAutomatic);
            }
            return;
        }
        rows.add(tr("Напомнить о сообщении", "Message reminder"));
        actions.add(this::reminder);
        if (VentryEdits.enabled(prefs) && VentryEdits.plain(message)) {
            rows.add(tr("История правок", "Edit history"));
            actions.add(this::history);
        }
    }

    private void menu() {
        List<String> rows = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        if (message != null) {
            rows.add(tr("Закладка и теги", "Bookmark and tags"));
            actions.add(this::mark);
            if (translatable()) {
                int provider = number(prefs, PROVIDER, 1, 0);
                rows.add(provider == 0 ? tr("Показать или скрыть перевод", "Show or hide translation")
                        : tr("Перевести в приложении…", "Translate in another app…"));
                final var source = message.messageOwner;
                final int edited = source.edit_date;
                final String text = source.message;
                actions.add(() -> translate(source, edited, text, provider));
            }
        }
        additionalActions(rows, actions);
        if (bridge.writable()) {
            rows.add(tr("Вставить шаблон", "Insert a template"));
            actions.add(this::templates);
        }
        rows.add(tr("Закладки сообщений", "Message bookmarks"));
        actions.add(this::bookmarks);
        rows.add(tr("Умные папки", "Smart folders"));
        actions.add(this::folders);
        rows.add(tr("Тема этого чата", "Theme for this chat"));
        actions.add(() -> chooseTheme(peer));
        choose(tr("Инструменты чата", "Chat tools"), rows, i -> actions.get(i).run());
    }

    private boolean translatable() {
        if (message == null || message.messageOwner == null || message.translated) return false;
        if (message.messageOwner.entities != null) for (Object entity : message.messageOwner.entities) {
            if (entity instanceof org.telegram.tgnet.TLRPC.TL_messageEntitySpoiler) return false;
        }
        return message.type == MessageObject.TYPE_TEXT
                && message.messageOwner.rich_message == null && !TextUtils.isEmpty(message.messageOwner.message)
                && TextUtils.equals(message.messageText, message.messageOwner.message)
                && message.messageOwner.message.length() <= 4096;
    }

    private boolean sameTranslation(Object source, int edited, String text, int provider) {
        return valid() && translatable() && message.messageOwner == source
                && message.messageOwner.edit_date == edited && text.equals(message.messageOwner.message)
                && number(prefs, PROVIDER, 1, 0) == provider;
    }

    private void translate(Object source, int edited, String text, int provider) {
        if (!sameTranslation(source, edited, text, provider)) return;
        if (provider == 0) {
            int target = number(prefs, LANGUAGE, LANGUAGES.length - 1, tr("ru", "en").equals("ru") ? 0 : 1);
            parallelText(source, edited, text, provider, target, () -> bridge.translate(LANGUAGES[target], text));
            return;
        }
        confirm(tr("Передать текст?", "Share this text?"),
                tr("Выбранное приложение получит текст этого сообщения. Оно может использовать интернет.",
                   "The app you choose will receive this message text and may use the internet."),
                tr("Выбрать приложение", "Choose app"), () -> {
                    if (!sameTranslation(source, edited, text, provider)) return;
                    Intent process = new Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain")
                            .putExtra(Intent.EXTRA_PROCESS_TEXT, text).putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true);
                    try {
                        activity.startActivity(Intent.createChooser(process, tr("Перевести через", "Translate using")));
                    } catch (ActivityNotFoundException | SecurityException unavailable) {
                        toast(tr("Нет доступного приложения", "No compatible application"));
                    }
                });
    }

    private static int limit(String key) {
        return Rules.limit(BOOKS.equals(key), FOLDERS.equals(key));
    }

    /** Bounded local arrays. A stale editor never silently replaces newer edits. */
    private static final class Store {
        private final String key, original;
        private final SharedPreferences p;
        final JSONArray rows;

        Store(SharedPreferences p, String key) throws JSONException {
            this.key = key;
            this.p = p;
            original = p.getString(key, "[]");
            if (original.length() > 262144) throw new JSONException("List too long");
            rows = new JSONArray(original);
            if (rows.length() > limit(key)) throw new JSONException("Too many items");
            for (int i = 0; i < rows.length(); i++) {
                JSONArray item = rows.getJSONArray(i);
                int width = BOOKS.equals(key) ? 7 : FOLDERS.equals(key) ? 5 : 2;
                // 3.0 and 3.1 have no last-activity filter. Read their five fields unchanged.
                if (item.length() != width && !(FOLDERS.equals(key) && item.length() == 6)) throw new JSONException("Invalid item");
            }
        }

        boolean current() {
            try {
                return original.equals(p.getString(key, "[]"));
            } catch (ClassCastException invalid) {
                return false;
            }
        }

        int size() { return rows.length(); }
        JSONArray get(int index) { return rows.optJSONArray(index); }

        boolean replace(int index, JSONArray row) {
            synchronized (VentryChatActions.class) {
                if (!current() || index < -1 || index >= size() || (index == -1 && size() == limit(key))) return false;
                JSONArray result = new JSONArray();
                if (row != null) result.put(row);
                for (int i = 0; i < size(); i++) if (i != index) result.put(get(i));
                p.edit().putString(key, result.toString()).apply();
                return true;
            }
        }
    }

    private Store store(String key) {
        try {
            return new Store(prefs, key);
        } catch (ClassCastException | JSONException error) {
            toast(tr("Список недоступен. Данные не изменены.", "List unavailable. Data left intact."));
            return null;
        }
    }

    private boolean fresh(Store store) {
        if (!valid()) return false;
        if (store.current()) return true;
        toast(tr("Список изменился. Откройте его снова.", "The list changed. Please reopen it."));
        return false;
    }

    private boolean save(Store store, int index, JSONArray row) {
        if (!fresh(store)) return false;
        if (!store.replace(index, row)) {
            toast(tr("Лимит записей · ", "Item limit · ") + limit(store.key));
            return false;
        }
        toast(row == null ? tr("Удалено", "Removed") : tr("Сохранено", "Saved"));
        return true;
    }

    private void remove(AlertDialog.Builder builder, Store store, int index, String title) {
        if (index >= 0) builder.setNeutralButton(tr("Удалить", "Remove"), (dialog, button) ->
                later(() -> confirm(title, tr("Удалить только эту запись с устройства?", "Remove only this local entry?"),
                        tr("Удалить", "Remove"), () -> save(store, index, null))));
    }

    private LinearLayout form() {
        ScrollView scroll = new ScrollView(activity);
        LinearLayout l = new LinearLayout(activity);
        l.setOrientation(LinearLayout.VERTICAL);
        int inset = AndroidUtilities.dp(20);
        l.setPaddingRelative(inset, AndroidUtilities.dp(8), inset, AndroidUtilities.dp(6));
        scroll.addView(l, new ScrollView.LayoutParams(-1, -2));
        return l;
    }

    private EditText input(LinearLayout form, String hint, String content, int maxLength) {
        EditText field = new EditText(activity);
        field.setMinHeight(AndroidUtilities.dp(48));
        field.setSingleLine(true);
        field.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        if (android.os.Build.VERSION.SDK_INT >= 26) field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        field.setTextSize(16);
        field.setHint(hint);
        field.setContentDescription(hint);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(maxLength)});
        field.setText(content);
        field.setSelection(field.length());
        form.addView(field, new LinearLayout.LayoutParams(-1, -2));
        return field;
    }

    private CheckBox checkbox(LinearLayout form, String label, boolean value) {
        CheckBox field = new CheckBox(activity);
        field.setMinHeight(AndroidUtilities.dp(48));
        field.setText(label);
        field.setChecked(value);
        form.addView(field, new LinearLayout.LayoutParams(-1, -2));
        return field;
    }

    private static String value(EditText input) {
        return Rules.single(input.getText().toString());
    }

    private boolean required(EditText field) {
        if (!value(field).isEmpty()) return true;
        field.requestFocus();
        field.setError(tr("Заполните поле", "Enter a value"));
        return false;
    }

    private void editor(AlertDialog.Builder builder, LinearLayout form, java.util.function.BooleanSupplier commit) {
        if (!valid()) return;
        AlertDialog d = builder.setView((View) form.getParent()).setPositiveButton(tr("Сохранить", "Save"), null).create();
        d.setOnShowListener(ignored -> d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (!valid() || commit.getAsBoolean()) d.dismiss();
        }));
        showPrivate(d);
    }

    private void templates() {
        Store data = store(REPLIES);
        if (data == null) return;
        if (data.size() == 0) {
            editTemplate(data, -1);
            return;
        }
        List<String> names = new ArrayList<>();
        names.add(tr("Создать шаблон", "Create template"));
        for (int i = 0; i < data.size(); i++) names.add(data.get(i).optString(0));
        choose(tr("Шаблоны ответов", "Reply templates"), names, choice -> {
            if (!fresh(data)) return;
            int index = choice - 1;
            if (index < 0 || bridge == null || !bridge.writable()) {
                editTemplate(data, index);
                return;
            }
            JSONArray row = data.get(index);
            String content = Rules.single(row.optString(1));
            dialog(box(row.optString(0)).setMessage(content)
                    .setNeutralButton(tr("Изменить", "Edit"), (d, i) -> later(() -> editTemplate(data, index)))
                    .setPositiveButton(tr("Вставить", "Insert"), (d, i) -> later(() -> {
                        if (fresh(data) && bridge.writable() && !content.isEmpty() && content.length() <= 1000)
                            bridge.insert(content);
                    })));
        });
    }

    private void editTemplate(Store data, int index) {
        if (!fresh(data)) return;
        JSONArray row = index < 0 ? new JSONArray() : data.get(index);
        LinearLayout form = form();
        EditText name = input(form, tr("Название", "Title"), row.optString(0, ""), 48);
        EditText body = input(form, tr("Текст ответа", "Reply text"), row.optString(1, ""), 1000);
        AlertDialog.Builder builder = box(tr("Шаблон ответа", "Reply template"));
        remove(builder, data, index, row.optString(0));
        editor(builder, form, () -> {
            if (!required(name) || !required(body)) return false;
            if (!save(data, index, new JSONArray().put(value(name)).put(value(body)))) return false;
            if (bridge != null) later(this::templates);
            return true;
        });
    }

    // A folder is evaluated against Telegram's current local dialog cache each time it opens.
    private void folders() {
        Store data = store(FOLDERS);
        if (data == null) return;
        List<String> names = new ArrayList<>();
        names.add(tr("Создать папку", "Create folder"));
        names.add(tr("Непрочитанные со звуком", "Unread and unmuted"));
        names.add(tr("Личные без ботов", "People without bots"));
        names.add(tr("Непрочитанные каналы", "Unread channels"));
        names.add(tr("За последние сутки", "Last 24 hours"));
        names.add(tr("Без сообщений 30 дней", "Quiet for 30 days"));
        for (int i = 0; i < data.size(); i++) names.add(data.get(i).optString(0));
        choose(tr("Умные папки", "Smart folders"), names, i -> {
            if (!fresh(data)) return;
            if (i == 0) editFolder(data, -1);
            else if (i <= 3) {
                int type = i == 1 ? 0 : i == 2 ? 1 : 3;
                browseFolder(new JSONArray().put(names.get(i)).put("").put(type).put(i != 2).put(i == 1), data, -1);
            } else if (i <= 5) {
                browseFolder(new JSONArray().put(names.get(i)).put("").put(0).put(false).put(false)
                        .put(i == 4 ? 1 : 4), data, -1);
            } else browseFolder(data.get(i - 6), data, i - 6);
        });
    }

    private void editFolder(Store data, int index) {
        if (!fresh(data)) return;
        JSONArray row = index < 0 ? new JSONArray() : data.get(index);
        LinearLayout form = form();
        EditText title = input(form, tr("Название папки", "Folder name"), row.optString(0, ""), 36);
        EditText contains = input(form, tr("Слова в названии чата", "Words in chat name"), row.optString(1, ""), 64);
        Spinner type = new Spinner(activity);
        type.setContentDescription(tr("Тип чата", "Chat type"));
        type.setMinimumHeight(AndroidUtilities.dp(48));
        String[] types = {tr("Все чаты", "All chats"), tr("Личные", "People"), tr("Группы", "Groups"),
                tr("Каналы", "Channels"), tr("Боты", "Bots")};
        type.setAdapter(new ArrayAdapter<>(activity, android.R.layout.simple_spinner_dropdown_item, types));
        type.setSelection(Rules.index(row.optInt(2, 0), 4, 0));
        form.addView(type, new LinearLayout.LayoutParams(-1, -2));
        String[] times = {tr("Любая дата", "Any date"), tr("За 24 часа", "Within 24 hours"),
                tr("За 7 дней", "Within 7 days"), tr("За 30 дней", "Within 30 days"),
                tr("30 дней и более", "30 days or earlier"), tr("90 дней и более", "90 days or earlier")};
        String label = tr("Последнее сообщение", "Last message");
        paragraph(form, label, true);
        Spinner period = new Spinner(activity);
        period.setContentDescription(label);
        period.setMinimumHeight(AndroidUtilities.dp(48));
        period.setAdapter(new ArrayAdapter<>(activity, android.R.layout.simple_spinner_dropdown_item, times));
        period.setSelection(Rules.index(row.optInt(5, 0), times.length - 1, 0));
        form.addView(period, new LinearLayout.LayoutParams(-1, -2));
        CheckBox unread = checkbox(form, tr("Только непрочитанные", "Only unread"), row.optBoolean(3));
        CheckBox sound = checkbox(form, tr("Только со звуком", "Only unmuted"), row.optBoolean(4));
        AlertDialog.Builder builder = box(tr("Правила папки", "Folder rules"));
        remove(builder, data, index, row.optString(0));
        editor(builder, form, () -> {
            if (!required(title)) return false;
            return save(data, index, new JSONArray().put(value(title)).put(value(contains)).put(type.getSelectedItemPosition())
                    .put(unread.isChecked()).put(sound.isChecked()).put(period.getSelectedItemPosition()));
        });
    }

    private String title(long did) {
        return title(did, new Visibility(activity, account, owner));
    }

    private String title(long did, Visibility visibility) {
        if (!visibility.visible(did)) return "";
        if (did > 0) {
            TLGen_User user = mc.getUser(did);
            if (user == null || user.deleted) return "";
        } else {
            TLGen_Chat chat = mc.getChat(-did);
            if (chat == null || ChatObject.isNotInChat(chat) || ChatObject.isMonoForum(chat)) return "";
        }
        String text = DialogObject.getName(account, did);
        return text == null ? "" : Rules.single(text);
    }

    private void browseFolder(JSONArray rule, Store data, int index) {
        List<TLGen_Dialog> rows = new ArrayList<>();
        int period = rule.optInt(5, 0);
        long now = org.telegram.tgnet.ConnectionsManager.getInstance(account).getCurrentTime();
        java.util.Map<Long,String> labels = new java.util.HashMap<>();
        Visibility visibility = new Visibility(activity, account, owner);
        String[] tokens = Rules.words(rule.optString(1));
        for (int section = 0; section <= 1; section++) {
            for (TLGen_Dialog row : mc.getDialogs(section)) {
                if (row == null || !Rules.activity(period, row.last_message_date, now)) continue;
                long did = row.id;
                if (labels.containsKey(did)) continue;
                boolean unread = row.unread_count > 0 || row.unread_mark;
                if (rule.optBoolean(3) && !unread) continue;
                String name = title(did, visibility);
                if (name.isEmpty()) continue;
                int type = did > 0 ? (mc.getUser(did).bot ? 4 : 1)
                        : ChatObject.isChannelAndNotMegaGroup(mc.getChat(-did)) ? 3 : 2;
                if (!Rules.matches(name, tokens, type, rule.optInt(2, 0),
                        rule.optBoolean(3), unread, rule.optBoolean(4), rule.optBoolean(4) && mc.isDialogMuted(did, 0))) continue;
                rows.add(row);
                labels.put(did, name + (unread ? "  ·  " + (row.unread_count > 0 ? row.unread_count : "●") : ""));
            }
        }
        // Recent folders show newest first. Inactive folders show the oldest chats first.
        rows.sort((a,b) -> period >= 4 ? Integer.compare(a.last_message_date,b.last_message_date)
                : Integer.compare(b.last_message_date,a.last_message_date));
        List<String> names = new ArrayList<>();
        java.text.DateFormat format = java.text.DateFormat.getDateInstance(java.text.DateFormat.SHORT);
        for (var row : rows) {
            String date = period == 0 ? "" : "  ·  " + format.format(new java.util.Date(row.last_message_date * 1000L));
            names.add(labels.get(row.id) + date);
        }
        AlertDialog.Builder builder = box(rule.optString(0) + "  ·  " + rows.size());
        if (index >= 0) builder.setNeutralButton(tr("Изменить", "Edit"), (d, i) -> later(() -> editFolder(data, index)));
        if (names.isEmpty()) builder.setMessage(tr("Среди загруженных чатов совпадений пока нет.", "No matches in the chats loaded so far."));
        else builder.setItems(names.toArray(new String[0]), (d, i) -> later(() -> {
            if (fresh(data)) go(rows.get(i).id, 0);
        }));
        dialog(builder);
    }

    private void go(long did, int mid) {
        if (!valid() || title(did).isEmpty() || (mid > 0 && mc.isPeerNoForwards(did))) return;
        if (did == peer && host instanceof ChatActivity chat) {
            if (mid > 0) chat.scrollToMessageId(mid, 0, true, 0, true, 0);
            return;
        }
        Bundle args = new Bundle();
        args.putLong(did > 0 ? "user_id" : "chat_id", Math.abs(did));
        if (mid > 0) args.putInt("message_id", mid);
        if (!mc.checkCanOpenChat(args, host)) return;
        ChatActivity destination = new ChatActivity(args);
        destination.setCurrentAccount(account);
        host.presentFragment(destination);
    }

    private void mark() {
        if (!valid() || message == null) return;
        Store data = store(BOOKS);
        if (data == null) return;
        for (int i = 0; i < data.size(); i++) {
            JSONArray row = data.get(i);
            if (row.optLong(0) == peer && row.optInt(1) == message.getId()) {
                editBookmark(data, i, row);
                return;
            }
        }
        long channel = peer < 0 && ChatObject.isChannel(mc.getChat(-peer)) ? -peer : 0L;
        JSONArray row = new JSONArray().put(peer).put(message.getId()).put("").put("")
                .put(message.getFromChatId()).put(channel).put((long) message.messageOwner.date * 1000L);
        editBookmark(data, -1, row);
    }

    private boolean accessible(JSONArray row) {
        return accessible(row, new Visibility(activity, account, owner));
    }

    private boolean accessible(JSONArray row, Visibility visibility) {
        long did = row.optLong(0);
        return row.optInt(1) > 0 && !title(did, visibility).isEmpty()
                && !mc.isPeerNoForwards(did) && !visibility.hidden(row.optLong(4));
    }

    private void editBookmark(Store data, int index, JSONArray row) {
        if (!fresh(data) || !accessible(row)) return;
        LinearLayout form = form();
        EditText folder = input(form, tr("Папка (по желанию)", "Folder (optional)"), row.optString(2), 36);
        EditText tags = input(form, tr("Теги через пробел", "Tags separated by spaces"), row.optString(3), 96);
        AlertDialog.Builder builder = box(tr("Закладка", "Bookmark"));
        remove(builder, data, index, tr("Удалить закладку?", "Remove bookmark?"));
        editor(builder, form, () -> {
            if (!accessible(row)) return true;
            return save(data, index, new JSONArray().put(row.optLong(0)).put(row.optInt(1)).put(value(folder))
                    .put(value(tags)).put(row.optLong(4)).put(row.optLong(5)).put(row.optLong(6)));
        });
    }

    private void bookmarks() {
        Store data = store(BOOKS);
        if (data == null) return;
        Set<String> folders = new LinkedHashSet<>(), tags = new LinkedHashSet<>();
        List<Integer> shown = new ArrayList<>();
        Visibility visibility = new Visibility(activity, account, owner);
        for (int i = 0; i < data.size(); i++) {
            JSONArray row = data.get(i);
            if (!accessible(row, visibility)) continue;
            shown.add(i);
            if (!row.optString(2).isEmpty()) folders.add(row.optString(2));
            tags.addAll(Rules.tags(row.optString(3)));
        }
        if (shown.isEmpty()) {
            dialog(box(tr("Закладки сообщений", "Message bookmarks"))
                    .setMessage(tr("Доступных закладок пока нет. Удерживайте сообщение и выберите «Инструменты чата».",
                            "No available bookmarks yet. Hold a message and select Chat tools.")));
            return;
        }

        List<String> names = new ArrayList<>();
        names.add(tr("Все закладки", "All bookmarks") + "  ·  " + shown.size());
        names.add(tr("Поиск по закладкам", "Search bookmarks"));
        for (String f : folders) names.add(tr("Папка · ", "Folder · ") + f);
        for (String t : tags) names.add("#" + t);
        choose(tr("Закладки сообщений", "Message bookmarks"), names, choice -> {
            if (choice == 1) {
                filterBookmarks(data, shown);
                return;
            }
            int position = choice - 2;
            String folder = position >= 0 && position < folders.size() ? new ArrayList<>(folders).get(position) : null;
            String tag = position >= folders.size() ? new ArrayList<>(tags).get(position - folders.size()) : null;
            browseBookmarks(data, shown, folder, tag, "");
        });
    }

    private void filterBookmarks(Store data, List<Integer> shown) {
        if (!fresh(data)) return;
        LinearLayout form = form();
        EditText query = input(form, tr("Чат, папка, тег или дата", "Chat, folder, tag or date"), "", 128);
        dialog(box(tr("Поиск по закладкам", "Search bookmarks")).setView((View) form.getParent())
                .setPositiveButton(tr("Найти", "Search"), (d, i) -> later(() ->
                        browseBookmarks(data, shown, null, null, value(query)))));
    }

    private void browseBookmarks(Store data, List<Integer> keys, String folder, String tag, String query) {
        if (!fresh(data)) return;
        List<Integer> positions = new ArrayList<>();
        List<String> names = new ArrayList<>();
        Visibility visibility = new Visibility(activity, account, owner);
        java.text.DateFormat when = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT);
        String[] tokens = Rules.words(query);
        for (int i : keys) {
            JSONArray row = data.get(i);
            if (folder != null && !folder.equals(row.optString(2)) || tag != null && !Rules.tags(row.optString(3)).contains(tag)) continue;
            if (!accessible(row, visibility)) continue;
            String display = title(row.optLong(0), visibility) + "  ·  " + when.format(new java.util.Date(row.optLong(6)));
            String meta = (row.optString(2) + "  " + row.optString(3)).trim();
            if (!Rules.matches(display + " " + meta + " #" + TextUtils.join(" #", Rules.tags(row.optString(3))),
                    tokens, 0, 0, false, false, false, false)) continue;
            positions.add(i);
            names.add(meta.isEmpty() ? display : display + "\n" + meta);
        }
        if (names.isEmpty()) {
            toast(tr("Закладок не найдено", "No matching bookmarks"));
            return;
        }
        String heading = folder != null ? folder : tag != null ? "#" + tag : tr("Закладки", "Bookmarks");
        choose(heading, names, selection -> {
            if (!fresh(data)) return;
            int index = positions.get(selection);
            JSONArray row = data.get(index);
            if (!accessible(row)) return;
            dialog(box(title(row.optLong(0))).setMessage(names.get(selection))
                    .setPositiveButton(tr("К сообщению", "Go to message"), (d, i) -> later(() -> {
                        if (fresh(data) && accessible(row)) go(row.optLong(0), row.optInt(1));
                    }))
                    .setNeutralButton(tr("Изменить", "Edit"), (d, i) -> later(() -> editBookmark(data, index, row))));
        });
    }

    public static synchronized void forgetDeleted(int account, long channel, List<?> deleted) {
        long owner = Port120.owner(account);
        if (owner <= 0 || deleted == null || deleted.isEmpty() || channel < 0) return;
        SharedPreferences p = HiddenStore.prefs(ApplicationLoader.applicationContext, owner);
        if (!p.contains(BOOKS)) return;
        try {
            Store data = new Store(p, BOOKS);
            Set<Integer> ids = new HashSet<>();
            for (Object value : deleted) if (value instanceof Integer id && id > 0) ids.add(id);
            if (ids.isEmpty()) return;
            JSONArray remaining = new JSONArray();
            for (int i = 0; i < data.size(); i++) {
                JSONArray row = data.get(i);
                if (!Rules.deleted(row.optLong(5, -1), channel, row.optInt(1), ids)) remaining.put(row);
            }
            if (remaining.length() != data.size() && data.current()) p.edit().putString(BOOKS, remaining.toString()).apply();
        } catch (ClassCastException | JSONException ignored) {
            // A damaged local index must never interrupt Telegram's deletion observer.
        }
    }

    public static synchronized void logout(long owner) {
        if (owner <= 0 || ApplicationLoader.applicationContext == null) return;
        AndroidUtilities.runOnUIThread(() -> VentryBackup.forget(owner));
        SharedPreferences p = HiddenStore.prefs(ApplicationLoader.applicationContext, owner);
        SharedPreferences.Editor change = p.edit();
        for (String key : p.getAll().keySet()) if (key.startsWith(PREFIX) || TAP.equals(key) || SWIPE.equals(key)) change.remove(key);
        change.apply();
    }

    private void themes() {
        List<Long> peers = new ArrayList<>();
        List<String> names = new ArrayList<>();
        Visibility snapshot = new Visibility(activity, account, owner);
        for (String key : prefs.getAll().keySet()) if (key.startsWith(COLOR)) {
            long did;
            try { did = Long.parseLong(key.substring(COLOR.length())); }
            catch (NumberFormatException invalid) { continue; }
            int preset = number(prefs, key, VentryStudioData.NAMES.length, 0);
            String name = title(did, snapshot);
            if (preset == 0 || name.isEmpty()) continue;
            names.add(name + "  ·  " + VentryStudioData.NAMES[preset - 1]);
            peers.add(did);
        }
        names.add(0, tr("Выбрать чат", "Choose chat"));
        choose(tr("Темы отдельных чатов", "Individual chat themes"), names, i -> {
            if (i > 0) {
                chooseTheme(peers.get(i - 1));
                return;
            }
            List<String> labels = new ArrayList<>();
            List<Long> loaded = new ArrayList<>();
            Visibility visibility = new Visibility(activity, account, owner);
            for (int section = 0; section <= 1; section++) for (TLGen_Dialog row : mc.getDialogs(section)) {
                if (row == null) continue;
                String name = title(row.id, visibility);
                if (!name.isEmpty()) {
                    labels.add(name);
                    loaded.add(row.id);
                }
            }
            if (loaded.isEmpty()) toast(tr("Нет доступных чатов", "No chats available"));
            else choose(tr("Выбрать чат", "Choose chat"), labels, which -> chooseTheme(loaded.get(which)));
        });
    }

    private Spinner styleField(LinearLayout form, String label, String[] choices, int current) {
        TextView caption = paragraph(form, label, true);
        Spinner field = new Spinner(activity);
        field.setId(View.generateViewId());
        caption.setLabelFor(field.getId());
        field.setSaveEnabled(false);
        field.setMinimumHeight(AndroidUtilities.dp(48));
        ArrayAdapter<String> adapter = new ArrayAdapter<>(activity, android.R.layout.simple_spinner_item, choices);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        field.setAdapter(adapter);
        field.setSelection(current);
        form.addView(field, new LinearLayout.LayoutParams(-1,-2));
        return field;
    }

    private void chooseTheme(long did) {
        if (!valid()) return;
        String name = title(did);
        if (name.isEmpty()) return;
        int original = theme(account, did);
        LinearLayout form = form();
        List<String> choices = new ArrayList<>(Arrays.asList(VentryStudioData.NAMES));
        choices.add(0, tr("Общая тема", "App default"));
        Spinner base = styleField(form, tr("Тема чата", "Chat theme"), choices.toArray(new String[0]), original & 15);
        String[] shades = tr("Как в теме|Индиго|Ирис|Ягода|Янтарь|Бирюза", "Theme default|Indigo|Iris|Berry|Amber|Teal").split("[|]");
        Spinner incoming = styleField(form, tr("Входящие", "Incoming"), shades, (original >>> 4) & 15);
        Spinner outgoing = styleField(form, tr("Исходящие", "Outgoing"), shades, (original >>> 8) & 15);
        TextView sampleIn = paragraph(form, tr("Когда встречаемся?", "When shall we meet?"),false);
        TextView sampleOut = paragraph(form, tr("В семь у метро", "At seven by the station"),false);
        paragraph(form, tr("Выберите отдельную тему для настройки цветов. Общая тема сбросит их. Изменения видны только на этом устройстве. Тема Telegram и режим AMOLED имеют приоритет.",
                "Choose a local theme to change colors. App default resets them. Only this device changes. Telegram themes and AMOLED take priority."),true);
        Runnable preview = () -> {
            int selected = base.getSelectedItemPosition();
            boolean enabled = selected > 0;
            incoming.setEnabled(enabled);
            outgoing.setEnabled(enabled);
            int packed = VentryTuning.chat(selected, VentryTuning.tint(incoming.getSelectedItemPosition(), outgoing.getSelectedItemPosition()));
            bubbleSample(sampleIn, packed, false);
            bubbleSample(sampleOut, packed, true);
        };
        android.widget.AdapterView.OnItemSelectedListener listen = new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> v, View row, int pos, long id) { preview.run(); }
            @Override public void onNothingSelected(android.widget.AdapterView<?> v) { preview.run(); }
        };
        for (Spinner field : new Spinner[]{base, incoming, outgoing}) field.setOnItemSelectedListener(listen);
        preview.run();
        editor(box(name), form, () -> {
            if (!valid() || title(did).isEmpty()) return true;
            if (original != theme(account,did)) {
                toast(tr("Тема уже изменилась. Откройте настройки снова.", "Theme changed. Reopen this chat's settings."));
                return true;
            }
            int selected = base.getSelectedItemPosition();
            if (selected < 0 || selected > VentryStudioData.NAMES.length) return false;
            int tones = VentryTuning.tint(incoming.getSelectedItemPosition(), outgoing.getSelectedItemPosition());
            SharedPreferences.Editor edit = prefs.edit();
            if (selected == 0) edit.remove(COLOR + did);
            else edit.putInt(COLOR + did, selected);
            if (selected == 0 || tones == 0) edit.remove(TINT + did);
            else edit.putInt(TINT + did, tones);
            edit.apply();
            if (bridge != null && did == peer) bridge.recolor();
            toast(tr("Сохранено на этом устройстве", "Saved on this device"));
            return true;
        });
    }

    private static void bubbleSample(TextView row, int packed, boolean out) {
        int bubble = out ? Theme.key_chat_outBubble : Theme.key_chat_inBubble;
        int ink = out ? Theme.key_chat_messageTextOut : Theme.key_chat_messageTextIn;
        boolean dark = Theme.isCurrentThemeDark();
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setCornerRadius(AndroidUtilities.dp(15));
        bg.setColor(paint(packed, bubble, Theme.getColor(bubble), dark) | 0xff000000);
        row.setBackground(bg);
        row.setTextColor(paint(packed, ink, Theme.getColor(ink), dark) | 0xff000000);
        int inset = AndroidUtilities.dp(12);
        row.setPaddingRelative(inset, inset, inset, inset);
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-2,-2);
        layout.gravity = out ? android.view.Gravity.END : android.view.Gravity.START;
        layout.topMargin = AndroidUtilities.dp(6);
        row.setLayoutParams(layout);
    }
}
