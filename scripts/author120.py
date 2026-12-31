"""Use Telegram's own topic search and verified ordinary-member join dates."""
from pathlib import Path

JAVA = Path("TMessagesProj/src/main/java/org/telegram")


def change(src, before, after):
    if src.count(before) != 1:
        raise ValueError(f'author120: expected a unique anchor: {before[:80]}')
    return src.replace(before, after)


SCOPE = '''    private static boolean makuAuthorScope(boolean topic, boolean forum, boolean thread,
            boolean comments, long threadId, long selectedTopic, long messageTopic, long mergeId) {
        if (comments) return false;
        if (!topic) return !thread && threadId == 0 && selectedTopic == 0;
        // The native API serializes top_msg_id as int. Never widen a topic to a whole chat.
        return forum && threadId > 0 && threadId <= Integer.MAX_VALUE && mergeId == 0
                && threadId == selectedTopic && threadId == messageTopic;
    }

'''


def chat(src):
    start = src.index('    private TLGen_User makuSearchableAuthor(MessageObject message) {')
    end = src.index('\n    }', start)
    method = src[start:end]
    if ('searchMessagesInChat(searchingQuery = "", dialog_id, mergeDialogId, classGuid, 0, threadMessageId, searchingUserMessages,' not in src
            or 'TLGen_User author = makuSearchableAuthor(selectedObject);' not in src):
        raise ValueError("author120: native search scope or menu revalidation changed")
    method = change(method, '|| isThreadChat() || ChatObject.isMonoForum(currentChat) || ChatObject.isForum(currentChat)', '''|| currentAccount != UserConfig.selectedAccount || getUserConfig().getClientUserId() <= 0
                || currentChat.id <= 0 || dialog_id != -currentChat.id || ChatObject.isNotInChat(currentChat)
                || ChatObject.isMonoForum(currentChat) || currentChat.broadcast
                || (savedMessagesHint != null && savedMessagesHint.shown())
                || (savedMessagesSearchHint != null && savedMessagesSearchHint.shown())''')
    method = change(method, '|| message.messageOwner == null || !message.isFromUser()', '''|| message.messageOwner == null || message.deleted || messagesDict[0].get(message.getId()) != message
                || !message.isFromUser() || !(message.messageOwner.from_id instanceof TLGen_Peer_peerUser)
                || !makuAuthorScope(isTopic, ChatObject.isForum(currentChat) && currentChat.megagroup,
                       isThreadChat(), isComments, threadMessageId, getTopicId(),
                       isTopic ? MessageObject.getTopicId(currentAccount, message.messageOwner, true) : 0L, mergeDialogId)
                || message.preview || message.scheduled || message.isQuickReply() || message.isStory()
                || message.isSecretMedia() || message.customName != null
                || org.telegram.makugram.MakuDialogs.isSecret(currentAccount, dialog_id)
                || org.telegram.makugram.MakuSettings.streamerForAccount(getContext(), currentAccount)
                || org.telegram.makugram.MakuSettings.rejectSearch(getContext(), currentAccount, message)
                || makuRejectAlbum(message, getValidGroupedMessage(message))''')
    method = change(method, 'if (author <= 0)', 'if (author <= 0 || UserObject.isService(author))')
    src = src[:start] + SCOPE + method + src[end:]
    src = change(src, '    private Boolean makuCurrencyViewState;', '''    private Boolean makuCurrencyViewState;
    private boolean makuNewbieWasVisible;''')
    anchor = '            boolean currency = org.telegram.makugram.MakuSettings.currencyConverter(getContext(), getUserConfig().getClientUserId());'
    return change(src, anchor, '''            // A member list may have been opened while this screen was paused.
            boolean makuBadges = currentChat != null && chatMode == MODE_DEFAULT
                    && org.telegram.makugram.MakuSettings.showNewbieBadge(getContext(), getUserConfig().getClientUserId());
            if ((makuBadges || makuNewbieWasVisible) && chatListView != null && chatAdapter != null
                    && chatLayoutManager != null && !chatListView.isComputingLayout()) {
                updateVisibleRows(msg -> msg != null && msg.messageOwner != null && !msg.deleted
                        && msg.getDialogId() == dialog_id && !msg.isOutOwner());
            }
            makuNewbieWasVisible = makuBadges;
''' + anchor)


def period(src):
    anchor = '    public static boolean valid(int days)'
    return change(src, anchor, '''    /** One recent member-list page. Only the exact account, owner and group may read it. */
    static final class Recent {
        private int account;
        private long owner, group, at;
        private final java.util.HashMap<Long,Integer> dates = new java.util.HashMap<>();

        void reset(int account, long owner, long group, long now) {
            dates.clear();
            this.account = account;
            this.owner = owner;
            this.group = group;
            this.at = now;
        }

        void record(long user, int joined) {
            if (user <= 0 || user == owner) return;
            if (dates.containsKey(user)) {
                dates.put(user, 0); // ambiguous response
            } else if (dates.size() < 200) {
                dates.put(user, joined > 0 && joined <= at ? joined : 0);
            }
        }

        int joined(int account, long owner, long group, long user, long now) {
            if (this.account != account || this.owner != owner || this.group != group
                    || owner <= 0 || group <= 0 || at <= 0 || now < at || now - at >= 120) {
                dates.clear();
                return 0;
            }
            Integer result = dates.get(user);
            return result == null ? 0 : result;
        }

        boolean seen(long user) { return dates.containsKey(user); }

        int resolve(int account, long owner, long group, long user, long now, boolean found, int nativeDate) {
            int recent = joined(account, owner, group, user, now);
            if (!found) return recent;
            return dates.containsKey(user) && nativeDate != recent ? 0 : nativeDate;
        }
    }

''' + anchor)


def members(src):
    anchor = '            final ArrayList<TLMethod_channels_getParticipants> requests = loadChatParticipantsRequests(offset, count, reset);'
    src = change(src, anchor, '''            final long makuRequestOwner = getUserConfig().getClientUserId();
''' + anchor)
    anchor = '''                    getMessagesController().putChats(res.chats, false);
                    long selfId = getUserConfig().getClientUserId();'''
    return change(src, anchor, anchor + '''
                    if (type == TYPE_USERS && selectType == SELECT_TYPE_MEMBERS && req.channel != null
                            && req.channel.channel_id == chatId && req.filter instanceof TLGen_ChannelParticipantsFilter_channelParticipantsRecent
                            && selfId == makuRequestOwner) {
                        org.telegram.makugram.MakuSettings.rememberMembership(
                                getContext(), currentAccount, makuRequestOwner, chatId, res.participants);
                    }''')


def settings(src):
    anchor = '    /** Read only native cached membership; no requests from a message cell and no guessed dates. */'
    src = change(src, anchor, '''    private static final NewbiePeriod.Recent RECENT_MEMBERS = new NewbiePeriod.Recent();

    private static int membershipDate(org.telegram.tgnet.TLRPC.ChannelParticipant member, long user) {
        return member instanceof org.telegram.tgnet.TLRPC.TL_channelParticipant && !member.left
                && member.peer instanceof org.telegram.tlgen.TLGen_Peer_peerUser && member.peer.user_id == user
                ? member.date : 0;
    }

    /** Only consume a successful native recent-members page. No network calls or persistent copy. */
    public static void rememberMembership(Context context, int account, long owner, long group,
            java.util.List<org.telegram.tgnet.TLRPC.ChannelParticipant> page) {
        if (context == null || owner <= 0 || group <= 0 || page == null
                || account != org.telegram.messenger.UserConfig.selectedAccount
                || org.telegram.messenger.UserConfig.getInstance(account).getClientUserId() != owner
                || !showNewbieBadge(context, owner) || streamerForAccount(context, account)
                || MakuDialogs.isSecret(account, -group) || hiddenDialogs(context, owner).contains(-group)) return;
        org.telegram.messenger.MessagesController controller = org.telegram.messenger.MessagesController.getInstance(account);
        org.telegram.tlgen.TLGen_Chat chat = controller.getChat(group);
        org.telegram.tlgen.TLGen_ChatFull full = controller.getChatFull(group);
        if (chat == null || chat.id != group || !chat.megagroup || chat.broadcast
                || org.telegram.messenger.ChatObject.isNotInChat(chat) || org.telegram.messenger.ChatObject.isMonoForum(chat)
                || full == null || full.id != group || full.participants_hidden) return;
        synchronized (RECENT_MEMBERS) {
            RECENT_MEMBERS.reset(account, owner, group, org.telegram.tgnet.ConnectionsManager.getInstance(account).getCurrentTime());
            if (page.size() > 200) return;
            for (org.telegram.tgnet.TLRPC.ChannelParticipant member : page) {
                if (member == null || !(member.peer instanceof org.telegram.tlgen.TLGen_Peer_peerUser)) continue;
                long uid = member.peer.user_id;
                RECENT_MEMBERS.record(uid, membershipDate(member, uid));
            }
        }
    }

''' + anchor)
    src = change(src, 'if (owner == user.id || !showNewbieBadge(context, owner)', '''if (owner == user.id || !showNewbieBadge(context, owner)
                || account != org.telegram.messenger.UserConfig.selectedAccount || message.deleted
                || !(message.messageOwner.from_id instanceof org.telegram.tlgen.TLGen_Peer_peerUser)
                || message.messageOwner.from_id.user_id != user.id || org.telegram.messenger.UserObject.isService(user.id)
                || org.telegram.messenger.UserObject.isDeleted(user) || streamerForAccount(context, account)
                || MakuDialogs.isSecret(account, message.getDialogId()) || hiddenDialogs(context, owner).contains(message.getDialogId())
                || hideOrdinaryHistoryMessage(context, account, true, message)''')
    start = src.index('        if (full == null || full.participants == null', src.index('public static String newbieBadgeLabel('))
    end = src.index('        if (!NewbiePeriod.isNewbie(', start)
    return src[:start] + '''        if (chat.id != -message.getDialogId() || chat.broadcast || org.telegram.messenger.ChatObject.isMonoForum(chat)
                || full == null || full.id != chat.id || full.participants_hidden) return null;
        int now = org.telegram.tgnet.ConnectionsManager.getInstance(account).getCurrentTime();
        int joined = 0;
        boolean found = false;
        if (full.participants != null && full.participants.participants != null) {
            for (org.telegram.tgnet.TLRPC.ChatParticipant p : full.participants.participants) {
                if (p == null || p.user_id != user.id) continue;
                if (found) return null;
                found = true;
                if (chat.megagroup && p instanceof org.telegram.tgnet.TLRPC.TL_chatChannelParticipant) {
                    joined = membershipDate(((org.telegram.tgnet.TLRPC.TL_chatChannelParticipant) p).channelParticipant, user.id);
                } else if (!chat.megagroup && p instanceof org.telegram.tgnet.TLRPC.TL_chatParticipant) {
                    joined = p.date;
                }
            }
        }
        // Conflicting records, including a ban or promotion, suppress the label.
        if (chat.megagroup) {
            synchronized (RECENT_MEMBERS) {
                joined = RECENT_MEMBERS.resolve(account, owner, chat.id, user.id, now, found, joined);
                found |= RECENT_MEMBERS.seen(user.id);
            }
        }
        if (!found && joined == 0 && NewbiePeriod.estimateById(user.id, message.messageOwner.date, now)
                && Port120.flag(account, "newbieIdEstimate", false)) {
            return "ru".equals(org.telegram.messenger.LocaleController.getInstance().getCurrentLocale().getLanguage())
                    ? "Новичок?" : "Newbie?";
        }
''' + src[end:]


def labels(src):
    src = change(src, 'Добавляет поиск по автору в меню обычного сообщения группы. Использует штатный поиск Telegram; анонимные авторы и скрытые сообщения исключены.', 'Поиск по автору в группах и форумах. В открытой теме поиск ограничен этой темой. Для анонимных авторов и скрытых сообщений недоступен.')
    src = change(src, 'Adds author search to ordinary group-message menus. Uses native Telegram search; anonymous authors and hidden messages are excluded.', 'Search by author in groups and forums. In a topic, results stay within that topic. Hidden messages and anonymous authors are excluded.')
    src = change(src, 'Показывает статус рядом с именем, если известна дата вступления. Применяется при повторном открытии чата; неизвестные даты не угадываются.', 'Метка появится, если Telegram передал дату вступления участника. Список участников можно открыть в профиле группы.')
    return change(src, 'Shows a badge next to the name when a join date is available. Reopen the chat to apply; unknown dates are not inferred.', 'The badge requires a join date from Telegram. You can open the member list from the group profile.')


def apply(root):
    root = Path(root) / JAVA
    files = {'ui/ChatActivity.java': chat, 'ui/ChatUsersActivity.java': members,
             'makugram/NewbiePeriod.java': period, 'makugram/MakuSettings.java': settings,
             'makugram/MakuSettingsActivity.java': labels}
    patches = {root / path: fn((root / path).read_text(encoding="utf-8")) for path, fn in files.items()}
    for path, src in patches.items():
        path.write_text(src, encoding="utf-8")
