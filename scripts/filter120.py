"""Extend ordinary chat and search projections. Keep Telegram pagination and album spans intact."""
from pathlib import Path

JAVA = Path("TMessagesProj/src/main/java/org/telegram")
M = "org.telegram.ventrygram.VentrySettings."


def change(s, before, after, count=1):
    if s.count(before) != count:
        raise ValueError(f'filter120: anchor occurs {s.count(before)} times: {before[:80]}')
    return s.replace(before, after)


def settings(s):
    # The independent search switch remains independent of the history switch.
    s = change(s, 'spam, message.messageOwner.message);', '''spam, message.messageOwner.message)
                || (spam != null && spam.shouldHideInSearch(true, null, message.caption,
                    message.messageOwner.translatedText == null ? null : message.messageOwner.translatedText.text));''')
    s = change(s, '    /** Immutable cached filter also used as the search settings revision. */', '''
    public static boolean mediaFilters(Context context, int account) {
        long owner = org.telegram.messenger.UserConfig.getInstance(account).getClientUserId();
        if (context == null || owner <= 0) return false;
        if (hasActiveHiddenUsers(context, account) || hideMessagesFromBlocked(context, owner)) return true;
        try { return prefs(context, owner).getBoolean("spamFilterEnabled", false); }
        catch (ClassCastException malformed) { return false; }
    }

    /** Local projection only. Filtered Telegram lists may have a synthetic outgoing flag. */
    public static boolean rejectSearch(Context context, int account, org.telegram.messenger.MessageObject message) {
        if (context == null || !ordinaryHiddenPresentation(account, message)) return false;
        long owner = org.telegram.messenger.UserConfig.getInstance(account).getClientUserId();
        if (owner <= 0 || org.telegram.messenger.DialogObject.isEncryptedDialog(message.getDialogId())) return false;
        long did = message.getDialogId(), author = message.getFromChatId();
        if (VentryDialogs.isSecret(account, did) || hiddenDialogs(context, owner).contains(did)) return true;
        HiddenUsers full = activeHiddenUsers(context, owner, HiddenUsers.Mode.FULL);
        if (matchesHiddenPeer(full, account, owner, did) || matchesHiddenPeer(full, account, owner, author)) return true;
        if (!full.entries().isEmpty() && containsHiddenMention(full, account, owner,
                message.messageOwner.message, message.messageOwner.entities)) return true;
        if (did < 0 && hideMessagesFromBlocked(context, owner)) {
            org.telegram.messenger.MessagesController mc = org.telegram.messenger.MessagesController.getInstance(account);
            if (HistoryFilter.hides(true, true, author, message.messageOwner.via_bot_id, true,
                    id -> mc.blockePeers.indexOfKey(id) >= 0, null, null)) return true;
        }
        return hideSearchSpam(searchFilter(context, owner), account, message);
    }

    /** A single ineligible tile must never be treated as an ordinary incoming message. */
    public static boolean rejectRow(Context context, int account, org.telegram.messenger.MessageObject m, boolean search) {
        if (context == null || !ordinaryHiddenPresentation(account, m)
                || org.telegram.messenger.DialogObject.isEncryptedDialog(m.getDialogId())) return false;
        if (search) return rejectSearch(context, account, m);
        return isFullyHiddenIncomingMessage(context, account, m)
                || hideOrdinaryHistoryMessage(context, account, m.getDialogId() < 0, m);
    }

    /** Immutable cached filter also used as the search settings revision. */''')
    # Do not run keyword matching in the animated drawing loop. Chat cells cache it on bind.
    s = change(s, '    public static int galleryConcealment(', '''    public static int galleryConcealment(Context context, int account, org.telegram.messenger.MessageObject message) {
        if (rejectRow(context, account, message, false)) return 2;
        return tileConcealment(context, account, message);
    }
    public static int tileConcealment(''')
    return s


def chat(s):
    start = s.index('        private boolean makuHiddenHistoryRow(MessageObject message) {')
    end = s.index('\n        }', start)
    if 'message.getGroupId() == 0' not in s[start:end]:
        raise ValueError('unexpected ordinary history filter')
    s = s[:start] + '''        private boolean makuHiddenHistoryRow(MessageObject message) {
            return (chatMode == MODE_DEFAULT || chatMode == MODE_SEARCH) && !isFrozen && !inPreviewMode
                    && currentEncryptedChat == null && message != null && message.messageOwner != null
                    && message.contentType == ChatItemType.MESSAGE && getValidGroupedMessage(message) == null && !isReport()
                    && org.telegram.ventrygram.VentrySettings.rejectRow(mContext, currentAccount, message, isFiltered || chatMode == MODE_SEARCH);''' + s[end:]
    anchor = '        public boolean makuCurrencyLinks(MessageObject message) {'
    s = change(s, anchor, '''        public boolean makuBlockAlbum(MessageObject message, MessageObject.GroupedMessages group) {
            return makuRejectAlbum(message, group);
        }

        @Override
''' + anchor)
    anchor = '    public MessageObject.GroupedMessages getValidGroupedMessage(MessageObject message) {'
    s = change(s, anchor, '''    public boolean makuRejectAlbum(MessageObject message, MessageObject.GroupedMessages group) {
        if (group == null || message == null || message.messageOwner == null || getContext() == null
                || (chatMode != MODE_DEFAULT && chatMode != MODE_SEARCH) || currentEncryptedChat != null
                || inPreviewMode || isReport() || message.isOutOwner() && !isFiltered() && chatMode != MODE_SEARCH) return false;
        boolean search = isFiltered() || chatMode == MODE_SEARCH;
        // A shared album caption can be drawn by another cell. Conceal every loaded tile together.
        for (MessageObject part : group.messages) {
            if (part != null && part.messageOwner != null && part.currentAccount == currentAccount
                    && part.getDialogId() == message.getDialogId() && part.getGroupId() == message.getGroupId()
                    && org.telegram.ventrygram.VentrySettings.rejectRow(getContext(), currentAccount, part, search)) return true;
        }
        return false;
    }

''' + anchor)
    return change(s, M+'hasActiveHiddenUsers(getContext(), currentAccount);',
                  M+'mediaFilters(getContext(), currentAccount);')


def cell(s):
    a = '        default boolean makuCurrencyLinks(MessageObject message) { return false; }'
    s = change(s, a, a + '''
        default boolean makuBlockAlbum(MessageObject m, MessageObject.GroupedMessages group) { return false; }''')
    a = '    private MessageObject makuRevealedMessage;'
    s = change(s, a, '    private boolean makuAlbumRejected;\n' + a)
    a = '        if (makuRevealedMessage != messageObject) makuRevealedMessage = null;'
    s = change(s, a, '''        makuAlbumRejected = groupedMessages != null && delegate != null
                && delegate.makuBlockAlbum(messageObject, groupedMessages);
        if (makuAlbumRejected) makuRevealedMessage = null;
''' + a)
    a = '        if (m == null || currentMessagesGroup == null || m.richLayout != null) return 0;'
    s = change(s, a, a + '\n        if (makuAlbumRejected) return 2;')
    return change(s, M+'galleryConcealment(getContext(), m.currentAccount, m);',
                  M+'tileConcealment(getContext(), m.currentAccount, m);')


def viewer(s):
    s = change(s, M+'hasActiveHiddenUsers(parentActivity, selected.currentAccount);',
               M+'mediaFilters(parentActivity, selected.currentAccount);')
    a = 'if (candidate.getId() == selected.getId()) {'
    return change(s, a, '''if (chatActivity.makuRejectAlbum(candidate, chatActivity.getValidGroupedMessage(candidate))) {
                if (candidate.getId() == selected.getId()) return false;
                continue;
            }
            ''' + a)


def grid(s):
    # Check expensive keyword rules once when binding. Recycled cells always reset.
    a = '    private boolean makuGalleryEnabled;'
    s = change(s, a, a + '\n    private boolean makuGalleryRejected;')
    a = '        if (currentMessageObject != messageObject) makuGalleryRevealed = null;'
    s = change(s, a, a + """
        makuGalleryRejected = makuGalleryEnabled && messageObject != null
                && org.telegram.ventrygram.VentrySettings.rejectRow(getContext(), currentAccount, messageObject, false);
        if (makuGalleryRejected) makuGalleryRevealed = null;""")
    return change(s, 'return ' + M + 'galleryConcealment(getContext(), currentAccount, currentMessageObject);',
                  'return makuGalleryRejected ? 2 : ' + M + 'tileConcealment(getContext(), currentAccount, currentMessageObject);')


def shared(s):
    i = s.index('        private org.telegram.ventrygram.HiddenUsers.ViewState makuMediaState;')
    j = s.index('            searchResult = org.telegram.ventrygram.HiddenUsers.project(makuRawLocal, show);', i)
    s = s[:i] + """        private void makuProjectMediaSearch() {
            int account = profileActivity.getCurrentAccount();
            java.util.function.Predicate<MessageObject> show = message ->
                !org.telegram.ventrygram.VentrySettings.rejectSearch(mContext, account, message);
""" + s[j:]
    s = change(s, '            makuMediaState = org.telegram.ventrygram.VentrySettings.hiddenViewState(mContext, account);\n', '')
    # Block lists, legacy search filters and local folders can change without altering the spam object.
    return change(s, '''            org.telegram.ventrygram.HiddenUsers.ViewState next = org.telegram.ventrygram.VentrySettings.hiddenViewState(mContext, profileActivity.getCurrentAccount());
            org.telegram.ventrygram.SpamFilter spam = org.telegram.ventrygram.VentrySettings.searchFilter(mContext, profileActivity.getUserConfig().getClientUserId());
            if (!next.sameAs(makuMediaState) || spam != makuMediaSpam) {
                makuProjectMediaSearch();
                notifyDataSetChanged();
            }''', '''            makuProjectMediaSearch();
            notifyDataSetChanged();''')


def projection(s):
    a = '    public void add(T item, Predicate<T> include) {'
    return change(s, a, '''    public void refilter(Predicate<T> include) {
        visible.clear();
        for (T item : raw) if (include.test(item)) visible.add(item);
    }
''' + a)


def global_search(s):
    a = '    private final ArrayList<MessageObject> searchForumResultMessages = new ArrayList<>();'
    s = change(s, a, '''    private final org.telegram.ventrygram.SearchProjection<MessageObject> makuForum = new org.telegram.ventrygram.SearchProjection<>();
    private final java.util.List<MessageObject> searchForumResultMessages = makuForum.visible();
    private int makuForumOffset;
    private void makuClearForum() {
        makuForum.clear();
        makuForumOffset = 0;
    }
    private boolean makuVisibleResult(MessageObject msg) {
        return !org.telegram.ventrygram.VentrySettings.rejectSearch(mContext, currentAccount, msg);
    }
    public void makuRefreshSearch() {
        if (makuForum.raw().isEmpty() && makuSearchProjection.raw().isEmpty()) return;
        makuSearchProjection.refilter(this::makuVisibleResult);
        makuForum.refilter(this::makuVisibleResult);
        notifyDataSetChanged();
    }''')
    s = change(s, 'searchForumResultMessages.clear();', 'makuClearForum();', 3)
    s = change(s, '''if (query.equals(lastMessagesSearchString) && !searchForumResultMessages.isEmpty()) {
            req.add_offset = searchForumResultMessages.size();''', '''if (query.equals(lastMessagesSearchString) && makuForumOffset > 0) {
            req.add_offset = makuForumOffset;''')
    s = change(s, 'searchForumResultMessages.add(messageObjects.get(a));','makuForum.add(messageObjects.get(a), this::makuVisibleResult);')
    a = 'localMessagesSearchEndReached = res.messages.size() != 20;'
    s = change(s, a, 'makuForumOffset = req.add_offset + res.messages.size();\n                        ' + a)
    s = change(s, 'return !searchResultMessages.isEmpty() && makuVisibleMessages.isEmpty();',
               '''return makuVisibleMessages.isEmpty() && (!searchResultMessages.isEmpty()
                || makuForumOffset > 0 && searchForumResultMessages.isEmpty());''')
    s = change(s, 'hidden.setText(messagesSearchEndReached', '''boolean makuMoreForum = delegate != null && delegate.getSearchForumDialogId() != 0
                        && !localMessagesSearchEndReached && makuForumOffset > 0;
                hidden.setText(!makuMoreForum && messagesSearchEndReached''')
    s = change(s, 'hidden.setOnClickListener(messagesSearchEndReached ? null : v -> {',
               '''hidden.setOnClickListener(!makuMoreForum && messagesSearchEndReached ? null : v -> {
                    if (makuMoreForum && reqForumId == 0 && lastMessagesSearchId == lastSearchId) {
                        searchForumMessagesInternal(lastMessagesSearchString, lastMessagesSearchId);
                        return;
                    }''')
    # New projections resolve the current account and options, with no stale first-page snapshot.
    i = s.index('    private org.telegram.ventrygram.SpamFilter makuSearchFilter;')
    j = s.index('    private boolean makuHiddenOnly()', i)
    s = s[:i] + s[j:]
    i = s.index('                            makuSearchFilter = ')
    j = s.index('                        }', i)
    s = s[:i] + s[j:]
    start = s.index('                            makuSearchProjection.add(msg, value ->')
    end = s.index('\n', start)
    return s[:start] + '                            makuSearchProjection.add(msg, this::makuVisibleResult);' + s[end:]


def dialogs(s):
    a = '    public void onResume() {\n        super.onResume();'
    return change(s, a, a+'''
        if (searchViewPager != null && searchViewPager.dialogsSearchAdapter != null)
            searchViewPager.dialogsSearchAdapter.makuRefreshSearch();''')


def apply(root):
    outputs = {}
    for rel, transform in (
        ('ventrygram/VentrySettings', settings), ('ventrygram/SearchProjection', projection),
        ('ui/ChatActivity', chat), ('ui/Cells/ChatMessageCell', cell), ('ui/PhotoViewer', viewer),
        ('ui/Components/SharedMediaLayout', shared), ('ui/Adapters/DialogsSearchAdapter', global_search),
        ('ui/DialogsActivity', dialogs), ('ui/Cells/SharedPhotoVideoCell2', grid),
    ):
        f = Path(root) / JAVA / (rel + '.java')
        outputs[f] = transform(f.read_text(encoding="utf-8"))
    for path, content in outputs.items():
        path.write_text(content, encoding="utf-8")
