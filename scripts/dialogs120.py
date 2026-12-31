# SPDX-License-Identifier: GPL-3.0-only
"""Android chat grid, panel, favorites and local archive folders on the pinned base."""
from pathlib import Path

CLASS = 'org.telegram.makugram.MakuDialogs'


def _replace(source, original, replacement):
    if source.count(original) != 1:
        raise ValueError(f'Unsupported MakuDialogs anchor: {original[:90]}')
    return source.replace(original, replacement)


def _dialogs(text):
    # Match the pull threshold to the measured archive and the offset to its new row height.
    text = _replace(text, 'dp(SharedConfig.useThreeLinesLayout ? 76 : 70) * PullForegroundDrawable.SNAP_HEIGHT',
                    'Math.max(1, view.getMeasuredHeight() - 1) * PullForegroundDrawable.SNAP_HEIGHT')
    text = _replace(text, 'parentPage.listView.smoothScrollBy(0, -dp(SharedConfig.useThreeLinesLayout ? 76 : 70));',
                    'parentPage.listView.smoothScrollBy(0, -parentPage.dialogsAdapter.makuRowHeight());')
    # Keep Telegram's self-only strip when it provides access to one's own stories.
    text = _replace(text, '''            onlySelfStories = false;
            newVisibility = false;
        } else if (communityId != 0) {''', '''            onlySelfStories = onlySelfStories && communityId == 0;
            newVisibility = false;
        } else if (communityId != 0) {''')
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
            io.add(R.drawable.msg_customize, "VentryGram", () -> {CLASS}.panel(this,currentAccount));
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
    return _temporary_menu(_grid_lifecycle(text))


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
                        ('Cells/ProfileSearchCell.java', _profile_search), ('Cells/UserCell.java', _contact),
                        ('Components/ChatAvatarContainer.java', _chat_header),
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
    source = source[:begin] + '''        // Archive, forum and community summaries use the same compact height as peers.
        boolean special = item.isFolder && !(item.dialog instanceof TLGen_Dialog_dialogFolder);
''' + source[end:]
    source = _replace(source, '''    private boolean makuCompactFor(ItemInternal item) {
        if (item.dialog == null || item.viewType != VIEW_TYPE_DIALOG) return false;
        boolean ordinaryList = communityId == 0 && !isOnlySelect''', '''    public int makuRowHeight() {
        int dp = makuCompactList() ? org.telegram.makugram.CompactDialogPolicy.heightDp(SharedConfig.useThreeLinesLayout)
                : (SharedConfig.useThreeLinesLayout ? 76 : 70);
        return AndroidUtilities.dp(dp);
    }

    private boolean makuCompactList() {
        boolean ordinaryList = !isOnlySelect''')
    source = _replace(source, '''        if (!ordinaryList) return false;
        if (!org.telegram.makugram.MakuSettings.compactChatList(mContext,
                UserConfig.getInstance(currentAccount).getClientUserId())) return false;''',
        '''        return ordinaryList && org.telegram.makugram.MakuSettings.compactChatList(mContext,
                UserConfig.getInstance(currentAccount).getClientUserId());
    }

    private boolean makuCompactFor(ItemInternal item) {
        if (item.dialog == null || item.viewType != VIEW_TYPE_DIALOG) return false;
        boolean ordinaryList = makuCompactList();''')
    source = _replace(source, 'int archiveHeight = (hasArchive ? cellHeight + 1 : 0);',
                      'int archiveHeight = (hasArchive ? makuRowHeight() + 1 : 0);')
    source = _replace(source, 'if (hasHiddenArchive) {\n            top += cellHeight;',
                      'if (hasHiddenArchive) {\n            top += makuRowHeight();')
    for idx in ('i', 'position'):
        marker = f'if (itemInternals.get({idx}).isForumCell && !collapsedView) {{'
        source = _replace(source, marker,
            f'if (itemInternals.get({idx}).isForumCell && !collapsedView && !makuCompactFor(itemInternals.get({idx}))) {{')
    return source


def _compact_preview(source):
    # A compact row has room for one preview line. Keep the original text paint,
    # spoiler clipping and typing crossfade. Evaluate privacy when binding the
    # layout, including reuse of a cell whose message did not change.
    marker = '    public void buildLayout() {'
    source = _replace(source, marker, '''    private boolean makuCompactPrivate;

    private boolean makuProtectPreview() {
        if (!makuCompactLayout) return false;
        if (encryptedChat != null || makuMaskedDialogUser()
                || org.telegram.makugram.MakuSettings.streamerForAccount(getContext(), currentAccount)
                || org.telegram.makugram.MakuDialogs.isSecret(currentAccount, currentDialogId)) return true;
        return message != null && (message.isSecretMedia()
                || org.telegram.makugram.MakuSettings.shouldConcealMessage(getContext(), currentAccount, message)
                || org.telegram.makugram.MakuSettings.isFullyHiddenIncomingMessage(getContext(), currentAccount, message)
                || org.telegram.makugram.MakuSettings.hideOrdinaryHistoryMessage(getContext(), currentAccount, currentDialogId < 0, message));
    }

''' + marker + '''
        if (!isDialogCell) makuCompactPrivate = false;''')
    marker = '            boolean needUpdate = updateHelper.update();'
    source = _replace(source, marker, marker + '''
            boolean protectPreview = makuProtectPreview();
            if (makuCompactPrivate != protectPreview) {
                makuCompactPrivate = protectPreview;
                needUpdate = true;
            }''')
    source = _replace(source, '            if (!makuCompactLayout && messageLayout != null) {',
                      '            if (!makuCompactPrivate && messageLayout != null) {')
    source = _replace(source, '            if (!makuCompactLayout && thumbsCount > 0 && updateHelper.typingProgres != 1f) {',
                      '            if (!makuCompactPrivate && (!makuCompactLayout || !isForumCell()) && thumbsCount > 0 && updateHelper.typingProgres != 1f) {')
    source = _replace(source, '                float typingAnimationOffset = dp(14);',
                      '                float typingAnimationOffset = makuCompactLayout ? 0 : dp(14);')
    source = _replace(source, 'if (!useForceThreeLines && !SharedConfig.useThreeLinesLayout || hasTags() || messageNameString != null) {',
                      'if (makuCompactLayout || !useForceThreeLines && !SharedConfig.useThreeLinesLayout || hasTags() || messageNameString != null) {')
    return _replace(source, 'messageWidth, messageNameString != null ? 1 : 2);',
                    'messageWidth, makuCompactLayout || messageNameString != null ? 1 : 2);')


def _cell(source):
    source = _replace(source, '''                && currentDialogFolderId == 0 && currentDialogCommunityId == 0
                && !isTopic && !isForumCell() && !isTransitionSupport && !inPreviewMode
                && !collapsed && !hasTags() && !insideCommunityList && !insideCommunityListNoDialog''',
        '''                && !isTopic && !isTransitionSupport && !inPreviewMode
                && !collapsed && !hasTags() && !insideCommunityListNoDialog''')
    source = _replace(source, '    private int computeHeight() {',
                      '    private int computeHeight() {\n        if (makuCompactLayout) return getCollapsedHeight();')
    # A collapsed preview must not leave the original forum button clickable.
    source = _replace(source, 'if (buttonLayout != null) {\n                canvas.save();',
                      'if (!makuCompactLayout && buttonLayout != null) {\n                canvas.save();')
    source = _replace(source, 'if (lastTopicMessageUnread && canvasButton != null && buttonLayout != null',
                      'if (!makuCompactLayout && lastTopicMessageUnread && canvasButton != null && buttonLayout != null')
    source = _compact_preview(source)
    source = _replace(source, '        if (twoLinesForName) {\n            messageTop += dp(20);\n        }',
                      '''        if (twoLinesForName) {
            messageTop += dp(20);
        }
        if (makuCompactLayout) messageTop = dp(useForceThreeLines || SharedConfig.useThreeLinesLayout ? 36 : 34);''')
    # Archive preview and top message may otherwise expose folder member names.
    for marker in ('ArrayList<TLGen_Dialog> dialogs = messagesController.getDialogs(currentDialogFolderId);',
                   'ArrayList<TLGen_Dialog> dialogs = messagesController.getDialogsByCommunity(-currentDialogId);',
                   'ArrayList<TLGen_Dialog> dialogs = parentFragment.getDialogsArray(currentAccount, dialogsType, currentDialogFolderId, false);'):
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
    source = _replace(source, '''        return org.telegram.makugram.MakuSettings.disableStories(getContext(),
                org.telegram.messenger.UserConfig.getInstance(currentAccount).getClientUserId())
                && !MessagesController.getInstance(currentAccount).getStoriesController().hasLiveStory(currentDialogId);''',
        f'        return {CLASS}.hideStoryRing(currentAccount, currentDialogId);')
    marker='if (MessagesController.getInstance(currentAccount).storiesController.getTotalStoriesCount(true) > 0) {'
    return _replace(source,marker,'if (!makuHideStoryRing() && MessagesController.getInstance(currentAccount).storiesController.getTotalStoriesCount(true) > 0) {')


def _profile(source):
    return _replace(source, '''        long owner = getUserConfig().getClientUserId();
        long did = getDialogId();
        if (owner <= 0 || did == 0 || did == owner || myProfile || isTopic || initialStoryAlbum >= 0
                || !org.telegram.makugram.MakuSettings.disableStories(getContext(), owner)) return false;
        if (did < 0) {
            TLGen_Chat chat = getMessagesController().getChat(-did);
            if (chat == null || chat.creator || ChatObject.hasAdminRights(chat)) return false;
        }
        return !getMessagesController().getStoriesController().hasLiveStory(did);''',
        f'''        return !myProfile && !isTopic && initialStoryAlbum < 0
                && {CLASS}.hideStoryRing(currentAccount, getDialogId());''')


def _chat_header(source):
    return _replace(source, '''                return dialogId != 0 && org.telegram.makugram.MakuSettings.disableStories(getContext(),
                        org.telegram.messenger.UserConfig.getInstance(account).getClientUserId())
                        && !org.telegram.messenger.MessagesController.getInstance(account).getStoriesController().hasLiveStory(dialogId);''',
        f'                return {CLASS}.hideStoryRing(account, dialogId);')


def _contact(source):
    source = _replace(source, '''                if (storiable) {
                    storyParams.originalAvatarRect.set''',
        f'''                if (storiable && !{CLASS}.hideStoryRing(currentAccount, dialogId)) {{
                    storyParams.originalAvatarRect.set''')
    return _replace(source,'if (storyParams.checkOnTouchEvent(event, this)) {',
        f'''if ((event.getActionMasked() == MotionEvent.ACTION_CANCEL
                        || !{CLASS}.hideStoryRing(currentAccount, dialogId))
                        && storyParams.checkOnTouchEvent(event, this)) {{''')


def _profile_search(source):
    marker = '    public StoriesUtilities.AvatarStoryParams avatarStoryParams = new StoriesUtilities.AvatarStoryParams(false);'
    source = _replace(source, marker, f'''    private boolean makuHideStoryRing() {{
        return {CLASS}.hideStoryRing(currentAccount, user != null ? user.id : chat != null ? -chat.id : 0);
    }}

{marker}''')
    for peer in ('user.id', '-chat.id'):
        marker = f'StoriesUtilities.drawAvatarWithStory({peer}, canvas, avatarImage, avatarStoryParams);'
        source = _replace(source, marker, '''if (makuHideStoryRing()) {
                avatarImage.setImageCoords(avatarStoryParams.originalAvatarRect);
                avatarImage.draw(canvas);
            } else {
                '''+marker+'''
            }''')
    return _replace(source, 'if ((user != null || chat != null) && avatarStoryParams.checkOnTouchEvent(event, this)) {',
        '''if ((user != null || chat != null) && (event.getActionMasked() == MotionEvent.ACTION_CANCEL
                || !makuHideStoryRing()) && avatarStoryParams.checkOnTouchEvent(event, this)) {''')


def _search(source):
    anchor = '    private boolean filter(Object obj) {'
    source = _replace(source, anchor, anchor+f'''
        if (dialogsType == DialogsActivity.DIALOGS_TYPE_DEFAULT) {{
            long makuPeerId = obj instanceof TLGen_Chat ? -((TLGen_Chat) obj).id
                : obj instanceof TLGen_User ? ((TLGen_User) obj).id : 0;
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
    source = _replace(source, 'TLGen_TopPeer peer = MediaDataController.getInstance(currentAccount).hints.get(position);',
                      'TLGen_TopPeer peer = makuHints(currentAccount).get(position);')
    return _replace(source, '    private boolean hasHints() {\n        return !searchWas && !MediaDataController.getInstance(currentAccount).hints.isEmpty()',
        f'''    private static java.util.List<TLGen_TopPeer> makuHints(int account) {{
        java.util.List<TLGen_TopPeer> source = MediaDataController.getInstance(account).hints;
        java.util.Set<String> excluded = {CLASS}.secretIds(account);
        if (excluded.isEmpty()) return source;
        java.util.ArrayList<TLGen_TopPeer> visible = new java.util.ArrayList<>();
        for (TLGen_TopPeer p : source) {{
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


def _grid_lifecycle(source):
    # The native recycler stays mounted with its scroll state. Only the active ViewPage gets a grid.
    marker = '    private void updateMakuUnreadButton() {'
    code = '''
    private org.telegram.makugram.MakuDialogs.Dock makuGrid;
    private boolean makuUseList;
    private boolean makuGridResumed;
    private final android.util.SparseIntArray makuGridPosition = new android.util.SparseIntArray();
    private int makuGridTab;
    private final Runnable makuGridUpdate = this::makuSyncGrid;

    private void makuScheduleGrid() {
        AndroidUtilities.cancelRunOnUIThread(makuGridUpdate);
        if (makuGridResumed && makuMainUnreadScope() && searchString == null) {
            AndroidUtilities.runOnUIThread(makuGridUpdate, 16);
        }
    }

    private void makuCloseGrid() {
        AndroidUtilities.cancelRunOnUIThread(makuGridUpdate);
        if (makuGrid != null) {
            makuGridPosition.put(makuGridTab, makuGrid.position());
            makuGrid.close();
            makuGrid = null;
        }
    }

    private void makuListForNow() {
        makuUseList = true;
        makuCloseGrid();
    }

    private void makuSyncGrid() {
        final ViewPage page = viewPages != null && viewPages.length > 0 ? viewPages[0] : null;
        final boolean scope = makuGridResumed && page != null && page.listView != null && page.isDefaultDialogType()
                && makuMainUnreadScope() && searchString == null && !inPreviewMode;
        final boolean busy = searching || searchIsShowed || isPaused() || actionBar == null
                || actionBar.isActionModeShowed() || (filterTabsView != null && filterTabsView.isEditing());
        if (!org.telegram.makugram.MakuDialogs.wantsGrid(this, currentAccount, makuUseList, scope, busy)) {
            makuCloseGrid();
            return;
        }
        if (makuGrid != null && makuGrid.matches(page,page.dialogsType,page.selectedType)) {
            makuGrid.refresh();
            return;
        }
        makuCloseGrid();
        makuGridTab = page.selectedType;
        makuGrid = org.telegram.makugram.MakuDialogs.install(this,currentAccount,page,page.listView,
                page.dialogsType, makuGridTab, makuGridPosition.get(makuGridTab,0),
                () -> getDialogsArray(currentAccount, page.dialogsType, folderId, false),
                this::makuListForNow);
    }

'''
    source = _replace(source, marker, code+marker+'\n        makuScheduleGrid();')
    for anchor, extra in [
        ('    public void onResume() {\n        super.onResume();',
         'makuGridResumed = true; makuUseList = false; makuScheduleGrid();'),
        ('    public void onPause() {\n        makuHiddenWatch.stop();',
         'makuGridResumed = false; makuCloseGrid();'),
        ('    public void onFragmentDestroy() {\n        makuHiddenWatch.stop();',
         'makuGridResumed = false; makuCloseGrid(); makuGridPosition.clear();'),
        ('    public void onBecomeFullyVisible() {\n        super.onBecomeFullyVisible();','makuScheduleGrid();'),
        ('    public View createView(final Context context) {','makuCloseGrid();'),
        ('        makuHiddenWatch.start(getContext(), getUserConfig().getClientUserId(), () -> {','    makuScheduleGrid();'),
    ]:
        source = _replace(source, anchor, anchor+'\n        '+extra)
    marker = '        } else if (filterTabsView != null && filterTabsView.getVisibility() == View.VISIBLE && !tabsAnimationInProgress && !filterTabsView.isAnimatingIndicator() && !startedTracking && !filterTabsView.isFirstTabSelected()) {'
    return _replace(source, marker, '''        } else if (makuGrid != null) {
            if (invoked) makuListForNow();
            return false;
''' + marker)


def _temporary_menu(source):
    source = _replace(source,'    private void showItemOptions() {','''    private void showItemOptions() {
        showItemOptions(false);
    }

    private void showItemOptions(boolean makuShowAll) {''')
    source = _replace(source,'                showItemOptions();\n                return true;',
                      '                showItemOptions(true);\n                return true;')
    source = _replace(source, 'final boolean makuPanel = makuMainUnreadScope() && searchString == null;',
        'final boolean makuPanel = !makuShowAll && makuMainUnreadScope() && searchString == null;')
    marker = '''            io.add(R.drawable.msg_folders, org.telegram.makugram.MakuDialogs.tr("Плитки чатов", "Chat grid"),
                    () -> org.telegram.makugram.MakuDialogs.grid(this,currentAccount));'''
    return _replace(source,marker,'''            io.add(R.drawable.msg_folders, makuGrid == null
                    ? org.telegram.makugram.MakuDialogs.tr("Плитки чатов", "Chat grid")
                    : org.telegram.makugram.MakuDialogs.tr("Вернуться к списку", "Show list"), () -> {
                if (makuGrid != null) {
                    makuListForNow();
                } else if (org.telegram.makugram.MakuDialogs.wantsGrid(this,currentAccount,false,true,false)) {
                    makuUseList = false;
                    makuScheduleGrid();
                } else {
                    org.telegram.makugram.MakuDialogs.grid(this,currentAccount);
                }
            });
            io.add(R.drawable.ic_ab_other, org.telegram.makugram.MakuDialogs.tr("Полное меню на один раз", "Show full menu once"),
                    () -> AndroidUtilities.runOnUIThread(() -> {
                        if (!isPaused() && optionsItem != null && optionsItem.isShown()
                                && currentAccount == UserConfig.selectedAccount) showItemOptions(true);
                    }, 180));''')
