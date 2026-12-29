# SPDX-License-Identifier: GPL-3.0-only
"""Android chat grid, panel, favorites and local archive folders on the pinned base."""
from pathlib import Path

CLASS = 'org.telegram.makugram.MakuDialogs'


def _replace(source, original, replacement):
    if source.count(original) != 1:
        raise ValueError(f'Unsupported MakuDialogs anchor: {original[:90]}')
    return source.replace(original, replacement)


def _dialogs(text):
    text = _replace(text, '    private ActionBarMenuItem makuUnreadItem;', '''
    private ActionBarMenuItem makuArchiveItem;
    private ActionBarMenuItem makuUnreadItem;''')
    text = _replace(text, '        makuUnreadItem = null;', f'''
        makuArchiveItem = null;
        if (makuMainUnreadScope() && searchString == null) {{
            makuArchiveItem = menu.addItem(19121, R.drawable.msg_archive);
            makuArchiveItem.setContentDescription(getString(R.string.ArchivedChats));
            makuArchiveItem.setVisibility(View.GONE);
            makuArchiveItem.setOnClickListener(v -> {CLASS}.archive(this, currentAccount));
        }}
        makuUnreadItem = null;''')
    text = _replace(text, '        makuUnreadItem.setVisibility(visible ? View.VISIBLE : View.GONE);', f'''
        if (makuArchiveItem != null) {{
            makuArchiveItem.setVisibility(mainPage && !searching && !searchIsShowed
                    && (filterTabsView == null || !filterTabsView.isEditing())
                    && {CLASS}.option(currentAccount, "archiveShortcut") ? View.VISIBLE : View.GONE);
        }}
        makuUnreadItem.setVisibility(visible ? View.VISIBLE : View.GONE);''')
    text = _replace(text, '            optionsItem.setOnLongClickListener(v -> {', f'''
            optionsItem.setOnLongClickListener(v -> {{
                if (makuMainUnreadScope() && searchString == null && {CLASS}.option(currentAccount, "quickSwitch")) {{
                    {CLASS}.quick(this, currentAccount);
                    return true;
                }}''')
    # Only ordinary top-level and archive overflow menus. Selection and community menus are unchanged.
    text = _replace(text, '            io.add(R.drawable.msg_customize, getString(R.string.ArchiveSettings)', f'''
            if (!onlySelect && searchString == null) {{
                io.add(R.drawable.outline_header_lock_24, {CLASS}.tr("Секретные папки", "Secret folders"),
                    () -> {CLASS}.folders(this, currentAccount));
            }}
            io.add(R.drawable.msg_customize, getString(R.string.ArchiveSettings)''')
    marker = '        final boolean isCurrentThemeDark;'
    text = _replace(text, marker, f'''
        final boolean makuPanel = makuMainUnreadScope() && searchString == null;
        if (makuPanel) {{
            io.add(R.drawable.msg_customize, "MakuGram", () -> {CLASS}.panel(this,currentAccount));
            io.add(R.drawable.msg_folders, {CLASS}.tr("Плитки чатов", "Chat grid"),
                    () -> {CLASS}.grid(this,currentAccount));
            io.addGap();
        }}
{marker}''')
    for key, anchor in (
        ('nativeNight', 'io.add(isCurrentThemeDark ? R.drawable.menu_day_mode_24'),
        ('nativeContacts', 'io.add(R.drawable.msg_contacts, getString(R.string.Contacts)'),
        ('nativeCalls', 'io.add(R.drawable.msg_calls, getString(R.string.Calls)'),
        ('nativeNewGroup', 'io.add(R.drawable.outline_groups_24, getString(R.string.NewGroup)'),
        ('nativeSaved', 'io.add(R.drawable.outline_saved_24, getString(R.string.SavedMessages)'),
        ('nativeWallet', 'io.add(R.drawable.ic_gram, LocaleController.getString(R.string.WalletAttachMoney)'),
    ):
        text = _replace(text, anchor, f'if (!makuPanel || {CLASS}.option(currentAccount, "{key}")) ' + anchor)
    return text


def _adapter(source):
    source = _compact_adapter(source)
    marker = '        dialogsCount = array.size();'
    source = _replace(source, marker, f'''
        if (makuProjectionScope()) {{
            final java.util.Set<String> makuSecret = {CLASS}.secretIds(currentAccount);
            if (!makuSecret.isEmpty()) {{
                array = new ArrayList<>(array);
                array.removeIf(d -> d != null && makuSecret.contains(Long.toString(d.id)));
            }}
        }}
{marker}''')
    marker = '    public void moveDialogs(RecyclerListView recyclerView, int fromPosition, int toPosition) {'
    source = _replace(source, marker, '''
    private boolean makuProjectionScope() {
        return !isOnlySelect && communityId == 0 &&
            (dialogsType == DialogsActivity.DIALOGS_TYPE_DEFAULT ||
             dialogsType == DialogsActivity.DIALOGS_TYPE_FOLDER1 || dialogsType == DialogsActivity.DIALOGS_TYPE_FOLDER2);
    }

''' + marker)
    # Position changes must resolve through peer ids when hidden rows precede a dragged item.
    marker = '''        if (!isOnlySelect && !collapsedView && !isTransitionSupport && dialogsType == DialogsActivity.DIALOGS_TYPE_DEFAULT && folderId == 0) {
            Object fromItem = getItem(fromPosition);'''
    return _replace(source, marker, '''        if (makuProjectionScope()) {
            Object fromItem = getItem(fromPosition);''')


def _launch(source):
    anchor = '        switchingAccount = true;\n\n        ConnectionsManager.getInstance(currentAccount).setAppPaused(true, false);'
    return _replace(source, anchor, f'        {CLASS}.switched(UserConfig.selectedAccount, account);\n' + anchor)


def apply(root):
    ui = Path(root) / 'TMessagesProj/src/main/java/org/telegram/ui'
    changed = {}
    for name, patch in [('DialogsActivity.java', _dialogs), ('Adapters/DialogsAdapter.java', _adapter),
                        ('LaunchActivity.java', _launch), ('Cells/DialogCell.java', _cell),
                        ('ProfileActivity.java', _profile), ('Adapters/DialogsSearchAdapter.java', _search),
                        ('../messenger/NotificationsController.java', _notifications)]:
        path = ui / name
        before = path.read_text(encoding='utf-8')
        if (name == 'DialogsActivity.java' and 'private ActionBarMenuItem makuArchiveItem;' in before
                or name == 'LaunchActivity.java' and CLASS + '.switched(' in before):
            raise ValueError(f'Chat overlay already applied to {name}')
        changed[path] = patch(before)
    for path, text in changed.items():
        path.write_text(text, encoding='utf-8')


def _compact_adapter(source):
    begin = source.index('        MessagesController controller = MessagesController.getInstance(currentAccount);',
                         source.index('private boolean makuCompactFor('))
    end = source.index('        return org.telegram.makugram.CompactDialogPolicy.eligible',begin)
    source = source[:begin] + '''        // Forum and community summaries use the same compact height as peers.
        boolean special = item.isFolder || item.dialog instanceof TLRPC.TL_dialogFolder;
''' + source[end:]
    source = _replace(source, 'boolean ordinaryList = communityId == 0 && !isOnlySelect', 'boolean ordinaryList = !isOnlySelect')
    for idx in ('i', 'position'):
        marker = f'if (itemInternals.get({idx}).isForumCell && !collapsedView) {{'
        source = _replace(source, marker,
            f'if (itemInternals.get({idx}).isForumCell && !collapsedView && !makuCompactFor(itemInternals.get({idx}))) {{')
    return source


def _cell(source):
    source = _replace(source, '''                && currentDialogFolderId == 0 && currentDialogCommunityId == 0
                && !isTopic && !isForumCell() && !isTransitionSupport && !inPreviewMode
                && !collapsed && !hasTags() && !insideCommunityList && !insideCommunityListNoDialog''',
        '''                && currentDialogFolderId == 0 && !isTopic && !isTransitionSupport && !inPreviewMode
                && !collapsed && !insideCommunityListNoDialog''')
    source = _replace(source, '    private int computeHeight() {',
                      '    private int computeHeight() {\n        if (makuCompactLayout) return getCollapsedHeight();')
    # A collapsed preview must not leave the original forum button clickable.
    source = _replace(source, 'if (buttonLayout != null) {\n                canvas.save();',
                      'if (!makuCompactLayout && buttonLayout != null) {\n                canvas.save();')
    source = _replace(source, 'if (lastTopicMessageUnread && canvasButton != null && buttonLayout != null',
                      'if (!makuCompactLayout && lastTopicMessageUnread && canvasButton != null && buttonLayout != null')
    # Archive preview and top message may otherwise expose folder member names.
    for marker in ('ArrayList<TLRPC.Dialog> dialogs = messagesController.getDialogs(currentDialogFolderId);',
                   'ArrayList<TLRPC.Dialog> dialogs = messagesController.getDialogsByCommunity(-currentDialogId);',
                   'ArrayList<TLRPC.Dialog> dialogs = parentFragment.getDialogsArray(currentAccount, dialogsType, currentDialogFolderId, false);'):
        source = _replace(source,marker,marker+f'''
        final java.util.Set<String> makuProtectedIds = {CLASS}.secretIds(currentAccount);
        if (dialogs != null && !makuProtectedIds.isEmpty()) {{
            dialogs = new ArrayList<>(dialogs);
            dialogs.removeIf(peer -> peer != null && makuProtectedIds.contains(Long.toString(peer.id)));
        }}''')
    source = _replace(source, '''        if (!isDialogCell || customDialog != null || currentDialogFolderId != 0
                || currentDialogCommunityId != 0 || isTopic || isShareToStoryCell || useFromUserAsAvatar
                || currentDialogId == 0 || (user == null && chat == null)
                || (user != null && user.linked_community_id != 0)
                || (chat != null && chat.linked_community_id != 0)) return false;''',
        '''        if (!isDialogCell || customDialog != null || isTopic || isShareToStoryCell || useFromUserAsAvatar
                || currentDialogId == 0) return false;''')
    marker='if (MessagesController.getInstance(currentAccount).storiesController.getTotalStoriesCount(true) > 0) {'
    return _replace(source,marker,'if (!makuHideStoryRing() && MessagesController.getInstance(currentAccount).storiesController.getTotalStoriesCount(true) > 0) {')


def _profile(source):
    source = _replace(source, 'if (owner <= 0 || did == 0 || did == owner || myProfile || isTopic || initialStoryAlbum >= 0',
        'if (owner <= 0 || did == 0 || isTopic || initialStoryAlbum >= 0')
    return _replace(source, '''        if (did < 0) {
            TLRPC.Chat chat = getMessagesController().getChat(-did);
            if (chat == null || chat.creator || ChatObject.hasAdminRights(chat)) return false;
        }
        return !getMessagesController().getStoriesController().hasLiveStory(did);''',
        '''        return !getMessagesController().getStoriesController().hasLiveStory(did);''')


def _search(source):
    anchor = '    private boolean filter(Object obj) {'
    source = _replace(source, anchor, anchor+f'''
        if (dialogsType == DialogsActivity.DIALOGS_TYPE_DEFAULT) {{
            long makuPeerId = obj instanceof TLRPC.Chat ? -((TLRPC.Chat) obj).id
                : obj instanceof TLRPC.User ? ((TLRPC.User) obj).id : 0;
            if ({CLASS}.isSecret(currentAccount, makuPeerId)) return false;
        }}''')
    source = _replace(source, 'makuSearchProjection.add(msg, value -> !makuHiddenDialogs.contains(value.getDialogId())',
        f'makuSearchProjection.add(msg, value -> !{CLASS}.isSecret(currentAccount, value.getDialogId()) && !makuHiddenDialogs.contains(value.getDialogId())')
    source = _replace(source, 'publicPosts.add(new MessageObject(currentAccount, msg, false, true));',
        f'''MessageObject makuPost = new MessageObject(currentAccount, msg, false, true);
                                if (!{CLASS}.isSecret(currentAccount, makuPost.getDialogId())) publicPosts.add(makuPost);''')
    # Never edit MediaDataController's hints list; map adapter positions onto a filtered copy.
    marker = '        public int getItemCount() {\n            return MediaDataController.getInstance(currentAccount).hints.size();'
    source = _replace(source, marker, '''        public int getItemCount() {
            return makuHints(currentAccount).size();''')
    source = _replace(source, 'TLRPC.TL_topPeer peer = MediaDataController.getInstance(currentAccount).hints.get(position);',
                      'TLRPC.TL_topPeer peer = makuHints(currentAccount).get(position);')
    return _replace(source, '    private boolean hasHints() {\n        return !searchWas && !MediaDataController.getInstance(currentAccount).hints.isEmpty()',
        f'''    private static java.util.List<TLRPC.TL_topPeer> makuHints(int account) {{
        java.util.List<TLRPC.TL_topPeer> source = MediaDataController.getInstance(account).hints;
        java.util.Set<String> excluded = {CLASS}.secretIds(account);
        if (excluded.isEmpty()) return source;
        java.util.ArrayList<TLRPC.TL_topPeer> visible = new java.util.ArrayList<>();
        for (TLRPC.TL_topPeer p : source) {{
            if (p != null && p.peer != null && !excluded.contains(Long.toString(DialogObject.getPeerDialogId(p.peer)))) visible.add(p);
        }}
        return visible;
    }}

    private boolean hasHints() {{
        return !searchWas && !makuHints(currentAccount).isEmpty()''')


def _notifications(source):
    # Work on local projections. Never mark Telegram messages read when the user hides a folder.
    anchor = 'final ArrayList<MessageObject> makuVisible = new ArrayList<>(messageObjects);'
    source = _replace(source, anchor, anchor+f'''
            final java.util.Set<String> makuPrivate = {CLASS}.secretIds(currentAccount);
            if (!makuPrivate.isEmpty()) makuVisible.removeIf(m -> m != null && makuPrivate.contains(Long.toString(m.getDialogId())));''')
    a = source.index('    public void processLoadedUnreadMessages(')
    b = source.index('            int pushDialogsCount = pushDialogs.size();', a)
    section = source[a:b]
    for line, did in (
        ('MessageObject messageObject = new MessageObject(currentAccount, message, false, false);','messageObject.getDialogId()'),
        ('MessageObject messageObject = push.get(a);','messageObject.getDialogId()'),
        ('long dialog_id = dialogs.keyAt(a);','dialog_id'),
        ('long dialogId = notification.dialogId;','dialogId'),
    ):
        section = _replace(section, line, line+f'\n                    if ({CLASS}.isSecret(currentAccount, {did})) continue;')
    source = source[:a]+section+source[b:]
    marker = '    private void showOrUpdateNotification(boolean notifyAboutLast) {'
    source = _replace(source, marker, f'''
    private ArrayList<MessageObject> makuPublicPushes() {{
        java.util.Set<String> excluded = {CLASS}.secretIds(currentAccount);
        if (excluded.isEmpty()) return pushMessages;
        ArrayList<MessageObject> rows = new ArrayList<>(pushMessages);
        rows.removeIf(m -> m != null && excluded.contains(Long.toString(m.getDialogId())));
        return rows;
    }}

    private ArrayList<StoryNotification> makuPublicStories() {{
        java.util.Set<String> excluded = {CLASS}.secretIds(currentAccount);
        if (excluded.isEmpty()) return storyPushMessages;
        ArrayList<StoryNotification> rows = new ArrayList<>(storyPushMessages);
        rows.removeIf(story -> story != null && excluded.contains(Long.toString(story.dialogId)));
        return rows;
    }}

{marker}
        final ArrayList<MessageObject> pushMessages = makuPublicPushes();
        final ArrayList<StoryNotification> storyPushMessages = makuPublicStories();
        if (pushMessages.isEmpty() && storyPushMessages.isEmpty()
                && (!this.pushMessages.isEmpty() || !this.storyPushMessages.isEmpty())) {{
            hideNotifications();
            return;
        }}''')
    marker = '        FileLog.d("showExtraNotifications pushMessages.size()=" + pushMessages.size());'
    source = _replace(source, marker, '''        final ArrayList<MessageObject> pushMessages = makuPublicPushes();
        final ArrayList<StoryNotification> storyPushMessages = makuPublicStories();
''' + marker)
    marker = '    private Pair<Integer, Boolean> parseStoryPushes(ArrayList<String> names, ArrayList<Object> avatars) {'
    return _replace(source, marker, marker + '\n        final ArrayList<StoryNotification> storyPushMessages = makuPublicStories();')
