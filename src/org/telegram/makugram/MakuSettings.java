/* MakuGram Android adaptation. SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

import android.content.Context;
import android.content.SharedPreferences;

/** Account-scoped local settings; no server mutations. */
public final class MakuSettings {
    private MakuSettings() {}
    private static final HistoryFilter.Cache HISTORY_SPAM_CACHE = new HistoryFilter.Cache();
    static SharedPreferences prefs(Context context, long userId) {
        SharedPreferences p=HiddenStore.prefs(context,userId);
        DesktopOptions.initialize(p);
        VentryProfiles.ensureTimer(userId,p);
        return p;
    }
    public static boolean hiddenUsersEnabled(Context context, long userId, HiddenUsers.Mode mode) {
        return HiddenStore.hiddenUsersEnabled(context, userId, mode);
    }
    public static HiddenUsers hiddenUsers(Context context, long userId, HiddenUsers.Mode mode) {
        return HiddenStore.hiddenUsers(context, userId, mode);
    }
    public static HiddenUsers activeHiddenUsers(Context context, long userId, HiddenUsers.Mode mode) {
        try {
            if (!hiddenUsersEnabled(context, userId, mode)) return HiddenUsers.empty();
            return hiddenUsers(context, userId, mode);
        }
        catch (IllegalArgumentException | ClassCastException invalid) {
            // Display paths must not crash on corrupted preferences. Do not write or erase them.
            // The manager explicitly reports the error and refuses edits.
            return HiddenUsers.empty();
        }
    }
    public static synchronized void setHiddenUsersEnabled(Context context, long userId, HiddenUsers.Mode mode, boolean enabled) {
        HiddenStore.setHiddenUsersEnabled(context, userId, mode, enabled);
    }
    private static void writeHiddenUsers(Context context, long userId, HiddenUsers.Mode mode, HiddenUsers users) {
        HiddenStore.writeHiddenUsers(context, userId, mode, users);
    }
    public static synchronized void editHiddenUser(Context context, long userId, HiddenUsers.Mode mode, String input, boolean add) {
        HiddenUsers old = hiddenUsers(context, userId, mode);
        String key = HiddenUsers.normalize(input);
        if (add && key.equals(Long.toString(userId))) throw new IllegalArgumentException("Cannot hide own account");
        writeHiddenUsers(context, userId, mode, add ? old.add(key, System.currentTimeMillis() / 1000L) : old.remove(key));
    }
    public static synchronized boolean removeHiddenUserIfUnchanged(Context context, long userId, HiddenUsers.Mode mode,
                                                                   String key, long expectedAddedAt) {
        if (context == null || userId <= 0 || streamerMode(context, userId)) return false;
        HiddenUsers old = hiddenUsers(context, userId, mode);
        HiddenUsers next = old.removeIfUnchanged(key, expectedAddedAt);
        if (next == old) return false;
        writeHiddenUsers(context, userId, mode, next);
        return true;
    }

    private static java.util.List<String> usernames(int account, long peerId) {
        if (peerId <= 0) return java.util.Collections.emptyList();
        return usernames(org.telegram.messenger.MessagesController.getInstance(account).getUser(peerId));
    }
    private static java.util.List<String> usernames(org.telegram.tlgen.TLGen_User user) {
        if (user == null) return java.util.Collections.emptyList();
        java.util.ArrayList<String> names = new java.util.ArrayList<>();
        if (user.username != null) names.add(user.username);
        if (user.usernames != null) for (org.telegram.tlgen.TLGen_Username name : user.usernames) {
            if (name != null && name.active && name.username != null) names.add(name.username);
        }
        return names;
    }
    public static boolean matchesHiddenPeer(HiddenUsers list, int account, long owner, long peer) {
        if (owner <= 0 || peer <= 0 || peer == owner || list.entries().isEmpty()) return false;
        if (list.matches(owner, peer, null)) return true;
        return list.containsUsernames() && list.matches(owner, peer, usernames(account, peer));
    }
    /** Ordinary incoming messages only. Security, service, story and reaction pushes retain native handling. */
    public static boolean muteHiddenMessage(HiddenUsers mask, HiddenUsers full, int account, long owner, org.telegram.messenger.MessageObject message) {
        if (message == null || message.currentAccount != account || message.messageOwner == null || message.isOutOwner() || message.isFcmMessage()
                || message.isOauthPush || message.isStoryPush || message.isStoryReactionPush || message.isReactionPush
                || (message.messageOwner.action != null && !(message.messageOwner.action instanceof org.telegram.tlgen.TLGen_MessageAction_messageActionEmpty))) return false;
        long dialog = message.getDialogId();
        long author = message.getFromChatId();
        if (dialog == 777000L || dialog == 489000L || dialog == 489001L
                || author == 777000L || author == 489000L || author == 489001L) return false;
        return matchesHiddenPeer(mask, account, owner, dialog) || matchesHiddenPeer(mask, account, owner, author)
                || matchesHiddenPeer(full, account, owner, dialog) || matchesHiddenPeer(full, account, owner, author);
    }
    /** One snapshot per notification batch. Rebuild it on restore, publish and popup delivery. */
    public static java.util.function.Predicate<org.telegram.messenger.MessageObject> notificationFilter(int account) {
        Context context = org.telegram.messenger.ApplicationLoader.applicationContext;
        long owner = org.telegram.messenger.UserConfig.getInstance(account).getClientUserId();
        java.util.Set<String> privateIds = MakuDialogs.secretIds(account);
        HiddenUsers mask = activeHiddenUsers(context, owner, HiddenUsers.Mode.MASK);
        HiddenUsers full = activeHiddenUsers(context, owner, HiddenUsers.Mode.FULL);
        boolean checkAuthor = !mask.entries().isEmpty() || !full.entries().isEmpty();
        return m -> m != null && ((!privateIds.isEmpty() && privateIds.contains(Long.toString(m.getDialogId())))
                || (checkAuthor && muteHiddenMessage(mask, full, account, owner, m)));
    }

    /** Shared-media search has no server mutation; do not hide service/security/secret content. */
    public static boolean hideMediaSearchResult(HiddenUsers full, int account, long owner, org.telegram.messenger.MessageObject message) {
        return !full.entries().isEmpty() && message != null && !message.isSecretMedia() && !message.preview && !message.isSponsored()
                && muteHiddenMessage(HiddenUsers.empty(), full, account, owner, message);
    }
    public static boolean isFullyHiddenIncomingMessage(Context context, int account, org.telegram.messenger.MessageObject message) {
        long owner = org.telegram.messenger.UserConfig.getInstance(account).getClientUserId();
        HiddenUsers full = activeHiddenUsers(context, owner, HiddenUsers.Mode.FULL);
        return !full.entries().isEmpty() && muteHiddenMessage(HiddenUsers.empty(), full, account, owner, message);
    }
    public static HiddenUsers.ViewState hiddenViewState(Context context, int account) {
        long owner = org.telegram.messenger.UserConfig.getInstance(account).getClientUserId();
        return new HiddenUsers.ViewState(owner, activeHiddenUsers(context, owner, HiddenUsers.Mode.MASK),
                activeHiddenUsers(context, owner, HiddenUsers.Mode.FULL));
    }

    /** Local presentation only; never change server flags or original messages. */
    private static boolean ordinaryHiddenPresentation(int account, org.telegram.messenger.MessageObject message) {
        if (message == null || message.currentAccount != account || message.messageOwner == null
                || message.preview || message.scheduled || message.isQuickReply() || message.isSponsored()
                || message.isSecretMedia() || message.isStory() || message.hasRevealedExtendedMedia()
                || message.isFcmMessage() || message.isOauthPush || message.isStoryPush
                || message.isStoryReactionPush || message.isReactionPush
                || (message.messageOwner.action != null && !(message.messageOwner.action instanceof org.telegram.tlgen.TLGen_MessageAction_messageActionEmpty))) return false;
        long dialog = message.getDialogId(), author = message.getFromChatId();
        return dialog != 777000L && dialog != 489000L && dialog != 489001L
                && author != 777000L && author != 489000L && author != 489001L;
    }

    /** Local display policy. Only explicit mention entities are considered. No message mutation or network resolution. */
    public static boolean shouldConcealMessage(Context context, int account, org.telegram.messenger.MessageObject message) {
        if (context == null || !ordinaryHiddenPresentation(account, message) || message.isOutOwner()) return false;
        long owner = org.telegram.messenger.UserConfig.getInstance(account).getClientUserId();
        HiddenUsers mask = activeHiddenUsers(context, owner, HiddenUsers.Mode.MASK);
        if (mask.entries().isEmpty()) return false;
        if (muteHiddenMessage(mask, HiddenUsers.empty(), account, owner, message)) return true;
        return containsHiddenMention(mask, account, owner, message.messageOwner.message, message.messageOwner.entities);
    }

    private static boolean containsHiddenMention(HiddenUsers mask, int account, long owner, String text,
            java.util.List<org.telegram.tgnet.TLRPC.MessageEntity> entities) {
        if (owner <= 0 || mask.entries().isEmpty() || text == null || entities == null) return false;
        for (org.telegram.tgnet.TLRPC.MessageEntity entity : entities) {
            if (entity == null || !HiddenUsers.validEntityRange(text, entity.offset, entity.length)) continue;
            if (entity instanceof org.telegram.tgnet.TLRPC.TL_messageEntityMentionName) {
                long id = ((org.telegram.tgnet.TLRPC.TL_messageEntityMentionName) entity).user_id;
                if (matchesHiddenPeer(mask, account, owner, id)) return true;
            } else if (entity instanceof org.telegram.tgnet.TLRPC.TL_messageEntityMention) {
                if (mask.matchesMention(text, entity.offset, entity.length)) return true;
                String token = text.substring(entity.offset, entity.offset + entity.length);
                if (token.length() > 1 && token.charAt(0) == '@') {
                    org.telegram.tlgen.TLGen_User user = org.telegram.messenger.MessagesController.getInstance(account).getUser(token.substring(1).toLowerCase(java.util.Locale.ROOT));
                    if (user != null && matchesHiddenPeer(mask, account, owner, user.id)) return true;
                }
            }
        }
        return false;
    }
    /** Conceal only the reply preview, not the surrounding reply or its stored message. */
    public static boolean hideReplyPreview(Context context, int account, org.telegram.messenger.MessageObject message) {
        if (context == null || !ordinaryHiddenPresentation(account, message)) return false;
        org.telegram.messenger.MessageObject reply = message.replyMessageObject;
        if (ordinaryHiddenPresentation(account, reply)
                && (isFullyHiddenIncomingMessage(context, account, reply) || shouldConcealMessage(context, account, reply))) return true;
        if (message.messageOwner.reply_to == null || message.messageOwner.reply_to.story_id != 0) return false;
        long owner = org.telegram.messenger.UserConfig.getInstance(account).getClientUserId();
        return containsHiddenMention(activeHiddenUsers(context, owner, HiddenUsers.Mode.MASK), account, owner,
                message.messageOwner.reply_to.quote_text, message.messageOwner.reply_to.quote_entities);
    }

    public static boolean isMaskedIncomingMessage(Context context, int account, org.telegram.messenger.MessageObject message) {
        long owner = org.telegram.messenger.UserConfig.getInstance(account).getClientUserId();
        HiddenUsers mask = activeHiddenUsers(context, owner, HiddenUsers.Mode.MASK);
        return !mask.entries().isEmpty() && muteHiddenMessage(mask, HiddenUsers.empty(), account, owner, message);
    }
    public static String hiddenContentLabel(boolean reveal) {
        boolean ru = "ru".equals(org.telegram.messenger.LocaleController.getInstance().getCurrentLocale().getLanguage());
        return reveal ? (ru ? "Нажмите, чтобы показать" : "Tap to reveal") : (ru ? "Скрытое сообщение" : "Hidden message");
    }
    public static String hiddenUserLabel() {
        return "ru".equals(org.telegram.messenger.LocaleController.getInstance().getCurrentLocale().getLanguage())
                ? "Скрытый пользователь" : "Hidden user";
    }
    public static boolean isFullyHiddenUser(Context context, int account, org.telegram.tlgen.TLGen_User user) {
        if (user == null || user.id <= 0 || user.self || org.telegram.messenger.UserObject.isService(user.id)
                || user.id == 489000L || user.id == 489001L) return false;
        long owner = org.telegram.messenger.UserConfig.getInstance(account).getClientUserId();
        HiddenUsers full = activeHiddenUsers(context, owner, HiddenUsers.Mode.FULL);
        if (owner <= 0 || owner == user.id || full.entries().isEmpty()) return false;
        if (full.matches(owner, user.id, null)) return true;
        return full.containsUsernames() && full.matches(owner, user.id, usernames(user));
    }

    /** Gallery-only presentation: never override native secret, paid or story restrictions. */
    public static boolean hasActiveHiddenUsers(Context context, int account) {
        long owner = org.telegram.messenger.UserConfig.getInstance(account).getClientUserId();
        return !activeHiddenUsers(context, owner, HiddenUsers.Mode.MASK).entries().isEmpty()
                || !activeHiddenUsers(context, owner, HiddenUsers.Mode.FULL).entries().isEmpty();
    }
    public static boolean ordinaryViewerMedia(org.telegram.messenger.MessageObject message) {
        return message != null && message.messageOwner != null && !message.preview && !message.scheduled
                && !message.isQuickReply() && !message.isSponsored() && !message.isSecretMedia() && !message.isStory()
                && !message.hasRevealedExtendedMedia()
                && (message.messageOwner.action == null || message.messageOwner.action instanceof org.telegram.tlgen.TLGen_MessageAction_messageActionEmpty)
                && (message.type == org.telegram.messenger.MessageObject.TYPE_PHOTO || message.type == org.telegram.messenger.MessageObject.TYPE_VIDEO);
    }
    public static int documentAlbumConcealment(Context context, int account, org.telegram.messenger.MessageObject message) {
        if (context == null || !ordinaryHiddenPresentation(account, message)
                || (message.type != org.telegram.messenger.MessageObject.TYPE_FILE
                && message.type != org.telegram.messenger.MessageObject.TYPE_MUSIC
                && message.type != org.telegram.messenger.MessageObject.TYPE_VOICE)) return 0;
        if (isFullyHiddenIncomingMessage(context, account, message)) return 2;
        return shouldConcealMessage(context, account, message) ? 1 : 0;
    }
    public static int galleryConcealment(Context context, int account, org.telegram.messenger.MessageObject message) {
        if (context == null || !ordinaryHiddenPresentation(account, message)
                || (message.type != org.telegram.messenger.MessageObject.TYPE_PHOTO && message.type != org.telegram.messenger.MessageObject.TYPE_VIDEO)) return 0;
        if (isFullyHiddenIncomingMessage(context, account, message)) return 2;
        return shouldConcealMessage(context, account, message) ? 1 : 0;
    }
    public static boolean isMaskedUser(Context context, int account, org.telegram.tlgen.TLGen_User user) {
        if (user == null || user.id <= 0 || user.self || org.telegram.messenger.UserObject.isService(user.id)
                || user.id == 489000L || user.id == 489001L) return false;
        long owner = org.telegram.messenger.UserConfig.getInstance(account).getClientUserId();
        HiddenUsers mask = activeHiddenUsers(context, owner, HiddenUsers.Mode.MASK);
        if (owner <= 0 || owner == user.id || mask.entries().isEmpty()) return false;
        if (mask.matches(owner, user.id, null)) return true;
        return mask.containsUsernames() && mask.matches(owner, user.id, usernames(user));
    }
    public static boolean isListed(Context context, int account, long owner, long peer, HiddenUsers.Mode mode) {
        if (context == null || owner <= 0 || org.telegram.messenger.UserConfig.getInstance(account).getClientUserId() != owner) return false;
        try { return matchesHiddenPeer(hiddenUsers(context, owner, mode), account, owner, peer); }
        catch (IllegalArgumentException | ClassCastException invalid) { return false; }
    }
    public static synchronized void toggleHiddenPeer(Context context, int account, long owner, long peer, HiddenUsers.Mode mode) {
        if (owner <= 0 || peer <= 0 || owner == peer || org.telegram.messenger.UserConfig.getInstance(account).getClientUserId() != owner) return;
        HiddenUsers list = hiddenUsers(context, owner, mode);
        java.util.List<String> names = usernames(account, peer);
        HiddenUsers changed = list.matches(owner, peer, names) ? list.removePeer(owner, peer, names) : list.add(Long.toString(peer), System.currentTimeMillis() / 1000L);
        writeHiddenUsers(context, owner, mode, changed);
    }
    public static boolean disableReactionAnimations(Context context, long userId) {
        if (VentryTools.lite(context, userId)) return true;
        try { return userId > 0 && prefs(context, userId).getBoolean("disableReactionAnimations", false); }
        catch (ClassCastException invalid) { return false; }
    }
    public static boolean compactChatList(Context context, long userId) {
        try { return userId > 0 && prefs(context, userId).getBoolean("compactChatList", false); }
        catch (ClassCastException invalid) { return false; }
    }
    public static String messageTime(Context context, long userId, int seconds, String upstreamTime) {
        try {
            if (userId <= 0 || !prefs(context, userId).getBoolean("showExactTime", false)) return upstreamTime;
            return MessageClock.format(seconds, java.time.ZoneId.systemDefault());
        } catch (ClassCastException invalid) { return upstreamTime; }
    }
    public static boolean streamerMode(Context context, long owner) {
        if (context == null || owner <= 0) return false;
        return StreamerPreferences.enabled(prefs(context, owner));
    }

    public static boolean streamerForAccount(Context context, int account) {
        return streamerMode(context, org.telegram.messenger.UserConfig.getInstance(account).getClientUserId());
    }

    public static <T> java.util.List<T> visiblePhonebook(Context context, int account, java.util.List<T> source) {
        return StreamerPreferences.phonebook(streamerForAccount(context, account), source);
    }

    public static boolean streamerGlobalRow(int position, int localCount, int globalCount) {
        return StreamerPreferences.globalRow(position, localCount, globalCount);
    }

    public static boolean blockPhonebookAction(Context context, int account) {
        if (context == null) context = org.telegram.messenger.ApplicationLoader.applicationContext;
        if (!streamerForAccount(context, account)) return false;
        boolean ru = "ru".equals(org.telegram.messenger.LocaleController.getInstance().getCurrentLocale().getLanguage());
        android.widget.Toast.makeText(context, ru
                ? "Режим стримера скрывает контакты телефона. Для приглашения или отправки контакта отключите режим."
                : "Streamer Mode hides phone contacts. Turn it off to invite friends or share a contact.",
                android.widget.Toast.LENGTH_LONG).show();
        return true;
    }

    public static boolean maskAccount(Context context, int active, int target) {
        long owner = org.telegram.messenger.UserConfig.getInstance(active).getClientUserId();
        long peer = org.telegram.messenger.UserConfig.getInstance(target).getClientUserId();
        if (context == null || owner <= 0 || peer <= 0) return true;
        return StreamerPreferences.maskAccount(prefs(context, owner), prefs(context, peer));
    }

    public static String accountAlias(int account) {
        return ("ru".equals(org.telegram.messenger.LocaleController.getInstance().getCurrentLocale().getLanguage())
                ? "Аккаунт " : "Account ") + (account + 1);
    }

    public static boolean hidePhoneInSettings(Context context, long userId) {
        if (userId <= 0) return false;
        if (context == null) return true;
        SharedPreferences p = prefs(context, userId);
        try { return PrivacyPolicy.hidePhone(p.getBoolean("hidePhoneNumberInSettings", false), streamerMode(context, userId)); }
        catch (ClassCastException invalid) { return true; }
    }
    public static boolean showProfileDetails(Context context, long userId) {
        if (context == null || userId <= 0) return false;
        SharedPreferences p = prefs(context, userId);
        try { return PrivacyPolicy.showProfileDetails(p.getBoolean("showProfileDetails", true), streamerMode(context, userId)); }
        catch (ClassCastException invalid) { return false; }
    }
    public static java.util.Set<Long> hiddenDialogs(Context context, long userId) {
        if (userId <= 0) return java.util.Collections.emptySet();
        SharedPreferences p = prefs(context, userId);
        try {
            if (!p.getBoolean("hideDialogsInSearch", false)) return java.util.Collections.emptySet();
            return PrivacyPolicy.hiddenDialogs(p.getString("hiddenDialogIds", ""));
        } catch (IllegalArgumentException | ClassCastException invalid) { return java.util.Collections.emptySet(); }
    }
    public static java.util.List<Object> historyFilterState(Context context, long owner) {
        if (owner <= 0) return java.util.Arrays.asList(owner, false, false, "");
        try {
            SharedPreferences p = prefs(context, owner);
            boolean spam = p.getBoolean("spamFilterEnabled", false);
            return java.util.Arrays.asList(owner, spam, p.getBoolean("hideMessagesFromBlocked", false),
                    spam ? p.getString("spamKeywords", "") : "");
        } catch (ClassCastException invalid) {
            return java.util.Arrays.asList(owner, false, false, "");
        }
    }

    public static boolean quickBanInRequests(Context context, long owner) {
        if (context == null || owner <= 0) return false;
        try { return prefs(context, owner).getBoolean("quickBanInRequests", false); }
        catch (ClassCastException invalid) { return false; }
    }

    public static boolean showNewbieBadge(Context context, long owner) {
        if (context == null || owner <= 0) return false;
        try { return prefs(context, owner).getBoolean("showNewbieBadge", false); }
        catch (ClassCastException invalid) { return false; }
    }

    public static int newbiePeriodDays(Context context, long owner) {
        if (context == null || owner <= 0) return NewbiePeriod.DEFAULT_DAYS;
        try {
            int days = prefs(context, owner).getInt("newbiePeriodDays", NewbiePeriod.DEFAULT_DAYS);
            return NewbiePeriod.valid(days) ? days : NewbiePeriod.DEFAULT_DAYS;
        } catch (ClassCastException invalid) { return NewbiePeriod.DEFAULT_DAYS; }
    }

    /** Read only native cached membership; no requests from a message cell and no guessed dates. */
    public static String newbieBadgeLabel(Context context, int account,
            org.telegram.messenger.MessageObject message, org.telegram.tlgen.TLGen_User user) {
        if (context == null || message == null || message.messageOwner == null || user == null
                || message.currentAccount != account || user.id <= 0 || user.bot || user.self
                || user.id != message.getFromChatId() || message.getDialogId() >= 0
                || message.isOutOwner() || message.preview || message.scheduled || message.isQuickReply()
                || message.isSponsored() || message.isSecretMedia() || message.isStory()
                || message.messageOwner.fwd_from != null || message.customName != null
                || (message.messageOwner.action != null && !(message.messageOwner.action instanceof org.telegram.tlgen.TLGen_MessageAction_messageActionEmpty))) return null;
        long owner = org.telegram.messenger.UserConfig.getInstance(account).getClientUserId();
        if (owner == user.id || !showNewbieBadge(context, owner)
                || shouldConcealMessage(context, account, message)
                || isFullyHiddenIncomingMessage(context, account, message)) return null;
        final org.telegram.messenger.MessagesController controller = org.telegram.messenger.MessagesController.getInstance(account);
        org.telegram.tlgen.TLGen_Chat chat = controller.getChat(-message.getDialogId());
        if (chat == null || org.telegram.messenger.ChatObject.isNotInChat(chat)
                || !(chat instanceof org.telegram.tlgen.TLGen_Chat_chat || chat.megagroup)) return null;
        org.telegram.tlgen.TLGen_ChatFull full = controller.getChatFull(chat.id);
        if (full == null || full.participants == null || full.participants.participants == null) return null;
        int joined = 0;
        for (org.telegram.tgnet.TLRPC.ChatParticipant p : full.participants.participants) {
            if (p == null || p.user_id != user.id) continue;
            if (chat.megagroup && p instanceof org.telegram.tgnet.TLRPC.TL_chatChannelParticipant) {
                org.telegram.tgnet.TLRPC.ChannelParticipant member = ((org.telegram.tgnet.TLRPC.TL_chatChannelParticipant) p).channelParticipant;
                if (member instanceof org.telegram.tgnet.TLRPC.TL_channelParticipant && !member.left) joined = member.date;
            } else if (!chat.megagroup && p instanceof org.telegram.tgnet.TLRPC.TL_chatParticipant) {
                joined = p.date;
            }
            break;
        }
        int now = org.telegram.tgnet.ConnectionsManager.getInstance(account).getCurrentTime();
        if (!NewbiePeriod.isNewbie(joined, message.messageOwner.date, now, newbiePeriodDays(context, owner))) return null;
        return "ru".equals(org.telegram.messenger.LocaleController.getInstance().getCurrentLocale().getLanguage())
                ? "Новичок" : "Newbie";
    }

    /** Only optional outgoing text-typing presence is affected; other native actions remain intact. */
    public static boolean hideTypingStatus(Context context, long owner) {
        if (context == null || owner <= 0) return false;
        try { return prefs(context, owner).getBoolean("hideTypingStatus", false); }
        catch (ClassCastException invalid) { return false; }
    }

    public static boolean quickMassDeleteMyMessages(Context context, long owner) {
        if (context == null || owner <= 0) return false;
        try { return prefs(context, owner).getBoolean("quickMassDeleteMyMessages", false); }
        catch (ClassCastException invalid) { return false; }
    }

    public static boolean massBanSelectedMessages(Context context, long owner) {
        if (context == null || owner <= 0) return false;
        try { return prefs(context, owner).getBoolean("massBanSelectedMessages", true); }
        catch (ClassCastException invalid) { return false; }
    }

    public static boolean massJoinRequests(Context context, long owner) {
        if (context == null || owner <= 0) return false;
        try { return prefs(context, owner).getBoolean("massJoinRequests", true); }
        catch (ClassCastException invalid) { return false; }
    }

    public static boolean searchUserMessagesInChat(Context context, long owner) {
        if (context == null || owner <= 0) return false;
        try { return prefs(context, owner).getBoolean("searchUserMessagesInChat", true); }
        catch (ClassCastException invalid) { return false; }
    }

    public static boolean currencyConverter(Context context, long owner) {
        if (context == null || owner <= 0) return false;
        try { return prefs(context, owner).getBoolean("currencyConverter", false); }
        catch (ClassCastException invalid) { return false; }
    }

    /** Currency recognition stays local; formatting is allowed, hidden or semantic entity spans are excluded. */
    public static java.util.List<CurrencyAmounts.Amount> visibleCurrencyAmounts(org.telegram.messenger.MessageObject message) {
        if (message == null || message.messageOwner == null || message.messageOwner.message == null)
            return java.util.Collections.emptyList();
        String text = message.messageOwner.message;
        java.util.ArrayList<CurrencyAmounts.Range> excluded = new java.util.ArrayList<>();
        if (message.messageOwner.entities != null) {
            for (org.telegram.tgnet.TLRPC.MessageEntity entity : message.messageOwner.entities) {
                if (entity == null || !HiddenUsers.validEntityRange(text, entity.offset, entity.length))
                    return java.util.Collections.emptyList();
                if (entity instanceof org.telegram.tgnet.TLRPC.TL_messageEntityBold
                        || entity instanceof org.telegram.tgnet.TLRPC.TL_messageEntityItalic
                        || entity instanceof org.telegram.tgnet.TLRPC.TL_messageEntityUnderline
                        || entity instanceof org.telegram.tgnet.TLRPC.TL_messageEntityStrike) continue;
                excluded.add(new CurrencyAmounts.Range(entity.offset, entity.offset + entity.length));
            }
        }
        return CurrencyAmounts.findVisible(text, excluded);
    }

    public static java.util.List<String> currencyTargets(Context context, long owner) {
        try {
            if (context != null && owner > 0)
                return CurrencyAmounts.targets(prefs(context, owner).getString("currencyConverterTargets", CurrencyAmounts.DEFAULT_TARGETS));
        } catch (IllegalArgumentException | ClassCastException invalid) {}
        return CurrencyAmounts.targets(CurrencyAmounts.DEFAULT_TARGETS);
    }

    public static boolean saveCurrencyTargets(Context context, int account, long owner, java.util.List<String> targets) {
        if (context == null || owner <= 0 || org.telegram.messenger.UserConfig.getInstance(account).getClientUserId() != owner)
            return false;
        java.util.List<String> validated = CurrencyAmounts.targets(String.join(",", targets));
        prefs(context, owner).edit().putString("currencyConverterTargets", String.join(",", validated)).apply();
        return true;
    }

    public static boolean increaseMessageSelectLimit(Context context, long owner) {
        if (context == null || owner <= 0) return false;
        try { return prefs(context, owner).getBoolean("increaseMessageSelectLimit", true); }
        catch (ClassCastException invalid) { return false; }
    }

    public static boolean forwardWithoutAuthor(Context context, long owner) {
        if (context == null || owner <= 0) return false;
        try { return prefs(context, owner).getBoolean("forwardWithoutAuthor", true); }
        catch (ClassCastException invalid) { return false; }
    }

    public static boolean fullscreenMediaSelection(Context context, long owner) {
        if (context == null || owner <= 0) return false;
        try { return prefs(context, owner).getBoolean("fullscreenMediaSelection", false); }
        catch (ClassCastException invalid) { return false; }
    }

    public static boolean expandMediaSendDialog(Context context, long owner) {
        if (context == null || owner <= 0) return false;
        try { return prefs(context, owner).getBoolean("expandMediaSendDialog", false); }
        catch (ClassCastException invalid) { return false; }
    }

    public static CharSequence localMediaResolutionSubtitle(Context context, int account,
            org.telegram.messenger.MediaController.PhotoEntry entry, CharSequence nativeSubtitle) {
        if (context == null || entry == null || entry.width <= 0 || entry.height <= 0
                || entry.isCropped || entry.isPainted || entry.isFiltered || entry.editedInfo != null) return nativeSubtitle;
        long owner = org.telegram.messenger.UserConfig.getInstance(account).getClientUserId();
        if (owner <= 0) return nativeSubtitle;
        try { if (!prefs(context, owner).getBoolean("showMediaResolution", false)) return nativeSubtitle; }
        catch (ClassCastException invalid) { return nativeSubtitle; }
        // PhotoViewer applies PhotoEntry.orientation to the displayed photo.
        // Video dimensions remain stored source dimensions, not encoded output geometry.
        String resolution = MediaFitPolicy.resolution(entry.width, entry.height,
                entry.isVideo ? 0 : entry.orientation);
        return android.text.TextUtils.isEmpty(nativeSubtitle) ? resolution : android.text.TextUtils.concat(nativeSubtitle, " · ", resolution);
    }

    public static boolean sendMediaHighQuality(Context context, long owner) {
        if (context == null || owner <= 0) return false;
        try { return prefs(context, owner).getBoolean("sendMediaHighQuality", false); }
        catch (ClassCastException invalid) { return false; }
    }

    public static boolean alwaysZoomMediaToScreen(Context context, long owner) {
        if (context == null || owner <= 0) return true;
        try { return prefs(context, owner).getBoolean("alwaysZoomMediaToScreen", true); }
        catch (ClassCastException invalid) { return true; }
    }

    /** Preserve native fit when original dimensions are absent or the mode is not supported. */
    public static float photoFitScale(Context context, int account,
            org.telegram.messenger.MessageObject message, float bitmapWidth, float bitmapHeight, float nativeFit) {
        if (context == null || message == null || message.currentAccount != account
                || !ordinaryViewerMedia(message) || message.type != org.telegram.messenger.MessageObject.TYPE_PHOTO
                || message.isLivePhoto()) return nativeFit;
        long owner = org.telegram.messenger.UserConfig.getInstance(account).getClientUserId();
        if (alwaysZoomMediaToScreen(context, owner)) return nativeFit;
        org.telegram.tgnet.TLRPC.PhotoSize size = largestDisplayPhotoSize(message.getPhoto());
        if (size == null) return nativeFit;
        int w = size.w, h = size.h;
        return MediaFitPolicy.cap(nativeFit, bitmapWidth, bitmapHeight, w, h);
    }

    /** Shared source geometry: stripped/vector/empty placeholders are not image dimensions. */
    private static org.telegram.tgnet.TLRPC.PhotoSize largestDisplayPhotoSize(org.telegram.tgnet.TLRPC.Photo photo) {
        if (photo == null || photo.sizes == null) return null;
        org.telegram.tgnet.TLRPC.PhotoSize best = null;
        for (org.telegram.tgnet.TLRPC.PhotoSize size : photo.sizes) {
            if (size == null || size instanceof org.telegram.tgnet.TLRPC.TL_photoSizeEmpty
                    || size instanceof org.telegram.tgnet.TLRPC.TL_photoStrippedSize
                    || size instanceof org.telegram.tgnet.TLRPC.TL_photoPathSize) continue;
            if (MediaFitPolicy.preferDimensions(size.w, size.h, best == null ? 0 : best.w, best == null ? 0 : best.h))
                best = size;
        }
        return best;
    }

    public static boolean videoVolumeWheel(Context context, int account) {
        if (context == null) return false;
        long owner = org.telegram.messenger.UserConfig.getInstance(account).getClientUserId();
        if (owner <= 0) return false;
        try { return prefs(context, owner).getBoolean("videoVolumeWheel", false); }
        catch (ClassCastException invalid) { return false; }
    }

    public static CharSequence mediaResolutionSubtitle(Context context, int account, org.telegram.messenger.MessageObject message, CharSequence nativeSubtitle) {
        if (context == null || !ordinaryViewerMedia(message) || message.currentAccount != account) return nativeSubtitle;
        long owner = org.telegram.messenger.UserConfig.getInstance(account).getClientUserId();
        if (owner <= 0) return nativeSubtitle;
        try { if (!prefs(context, owner).getBoolean("showMediaResolution", false)) return nativeSubtitle; }
        catch (ClassCastException invalid) { return nativeSubtitle; }
        int w = 0, h = 0;
        if (message.isVideo() && !message.isLivePhoto()) {
            org.telegram.tgnet.TLRPC.Document document = message.getDocument();
            if (document != null && document.attributes != null) {
                for (org.telegram.tgnet.TLRPC.DocumentAttribute attribute : document.attributes) {
                    if (attribute instanceof org.telegram.tgnet.TLRPC.TL_documentAttributeVideo
                            && attribute.w > 0 && attribute.h > 0) {
                        w = attribute.w;
                        h = attribute.h;
                        break;
                    }
                }
            }
        } else {
            org.telegram.tgnet.TLRPC.PhotoSize size = largestDisplayPhotoSize(message.getPhoto());
            if (size != null) {
                w = size.w;
                h = size.h;
            }
        }
        if (w <= 0 || h <= 0) return nativeSubtitle;
        String resolution = w + " × " + h;
        return android.text.TextUtils.isEmpty(nativeSubtitle) ? resolution : android.text.TextUtils.concat(nativeSubtitle, " · ", resolution);
    }

    public static boolean disableStories(Context context, long owner) {
        return context != null && owner > 0 && StreamerPreferences.storiesHidden(prefs(context, owner));
    }

    public static boolean autoRefreshChannelSubscribers(Context context, long owner) {
        if (context == null || owner <= 0) return false;
        try { return prefs(context, owner).getBoolean("autoRefreshChannelSubscribers", true); }
        catch (ClassCastException invalid) { return false; }
    }

    public static boolean showUnreadFilterButton(Context context, long owner) {
        if (owner <= 0) return false;
        try { return prefs(context, owner).getBoolean("showUnreadFilterButton", true); }
        catch (ClassCastException invalid) { return false; }
    }

    public static boolean hideMessagesFromBlocked(Context context, long owner) {
        if (owner <= 0) return false;
        try { return prefs(context, owner).getBoolean("hideMessagesFromBlocked", false); }
        catch (ClassCastException invalid) { return false; }
    }

    public static boolean hideOrdinaryHistoryMessage(Context context, int account, boolean nonPrivateChat,
                                                      org.telegram.messenger.MessageObject message) {
        if (message == null || message.messageOwner == null || message.isOutOwner() || message.isFcmMessage()
                || message.isOauthPush || message.isStoryPush || message.isStoryReactionPush || message.isReactionPush
                || message.preview || message.isSponsored() || message.isSecretMedia() || message.isStory()
                || (message.messageOwner.action != null && !(message.messageOwner.action instanceof org.telegram.tlgen.TLGen_MessageAction_messageActionEmpty))) return false;
        long dialog = message.getDialogId(), author = message.getFromChatId();
        if (dialog == 777000L || dialog == 489000L || dialog == 489001L
                || author == 777000L || author == 489000L || author == 489001L) return false;
        long owner = org.telegram.messenger.UserConfig.getInstance(account).getClientUserId();
        if (owner <= 0 || message.currentAccount != account) return false;
        SpamFilter spam = null;
        try {
            SharedPreferences p = prefs(context, owner);
            if (p.getBoolean("spamFilterEnabled", false)) spam = HISTORY_SPAM_CACHE.read(owner, p.getString("spamKeywords", ""));
        } catch (ClassCastException invalid) { /* Do not overwrite malformed preferences. */ }
        final org.telegram.messenger.MessagesController controller = org.telegram.messenger.MessagesController.getInstance(account);
        return HistoryFilter.hides(true, nonPrivateChat, author, message.messageOwner.via_bot_id,
                hideMessagesFromBlocked(context, owner), id -> controller.blockePeers.indexOfKey(id) >= 0,
                spam, message.messageOwner.message);
    }

    /** Immutable cached filter also used as the search settings revision. */
    public static SpamFilter searchFilter(Context context, long userId) {
        if (context == null || userId <= 0) return null;
        try {
            SharedPreferences p = prefs(context, userId);
            if (!p.getBoolean("filterSpamInSearch", false)) return null;
            return HISTORY_SPAM_CACHE.read(userId, p.getString("spamKeywords", ""));
        } catch (ClassCastException invalid) { return null; }
    }

    /** Ordinary search presentation only; never hide service/security/secret content. */
    public static boolean hideSearchSpam(SpamFilter filter, int account, org.telegram.messenger.MessageObject message) {
        if (filter == null || message == null || message.currentAccount != account || message.messageOwner == null
                || message.isSecretMedia() || message.preview || message.scheduled || message.isSponsored()
                || message.isStory() || message.isFcmMessage() || message.isOauthPush
                || message.isStoryPush || message.isStoryReactionPush || message.isReactionPush
                || (message.messageOwner.action != null && !(message.messageOwner.action instanceof org.telegram.tlgen.TLGen_MessageAction_messageActionEmpty))) return false;
        long dialog = message.getDialogId(), author = message.getFromChatId();
        if (dialog == 777000L || dialog == 489000L || dialog == 489001L
                || author == 777000L || author == 489000L || author == 489001L) return false;
        // Use already available original/caption/translation text only.
        // Never request a translation or use synthesized service/media labels.
        String translation = message.messageOwner.translatedText != null
                ? message.messageOwner.translatedText.text : null;
        return filter.shouldHideInSearch(true, message.messageOwner.message,
                message.caption, translation);
    }
}
