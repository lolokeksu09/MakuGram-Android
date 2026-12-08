#!/usr/bin/env python3
"""Fail-closed patch for Telegram Android revision 7606ec2c...; no network."""
import hashlib, pathlib, shutil, subprocess, sys
BASE = '7606ec2c479e52973bb7f6bee76ce30dfa925370'
ROOT = pathlib.Path(__file__).resolve().parents[1]
JAVA = pathlib.Path('TMessagesProj/src/main/java/org/telegram')
ROW = '        items.add(SettingCell.Factory.of(1, IconBackgroundColors.BLUE.top, IconBackgroundColors.BLUE.bottom, R.drawable.settings_account, getString(R.string.SettingsAccount), getString(R.string.SettingsAccountInfo)));'
SWITCH = '        switch (item.id) {\n            case 1:\n                presentSettingFragment(new UserInfoActivity());'
PHONE = '        if (user != null) {\n            sb.append(PhoneFormat.getInstance().format("+" + user.phone));\n        }\n        final String username = UserObject.getPublicUsername(user);'

def once(text, old, new):
    if text.count(old) != 1:
        raise ValueError('Expected exactly one source anchor: ' + old[:100])
    return text.replace(old, new, 1)

def patch_settings(text):
    if 'case 19001:' in text or 'SettingCell.Factory.of(19001,' in text:
        raise ValueError('MakuGram row ID already in use')
    text = once(text, ROW, '        items.add(SettingCell.Factory.of(19001, IconBackgroundColors.GREEN.top, IconBackgroundColors.GREEN.bottom, R.drawable.settings_features,\n            "MakuGram", LocaleController.getInstance().getCurrentLocale().getLanguage().equals("ru") ? "Функции MakuGram" : "MakuGram Features"));\n' + ROW)
    text = once(text, SWITCH, '        switch (item.id) {\n            case 19001:\n                org.telegram.makugram.MakuSettingsActivity maku = new org.telegram.makugram.MakuSettingsActivity(getCurrentAccount(), getUserConfig().getClientUserId(), this::setInfo);\n                presentSettingFragment(maku);\n                break;\n            case 1:\n                presentSettingFragment(new UserInfoActivity());')
    text = once(text, PHONE, '        if (user != null && !org.telegram.makugram.MakuSettings.hidePhoneInSettings(ApplicationLoader.applicationContext, user.id)) {\n            sb.append(PhoneFormat.getInstance().format("+" + user.phone));\n        }\n        final String username = UserObject.getPublicUsername(user);')
    return once(text, '            sb.append(" • @").append(username);', '            if (sb.length() > 0) sb.append(" • ");\n            sb.append("@").append(username);')

PROFILE_DECL = "    private final static int copy_link_profile = 42;"
PROFILE_MENU = "        if (imageUpdater != null) {\n            otherItem.addSubItem(set_as_main, R.drawable.msg_openprofile, LocaleController.getString(R.string.SetAsMain));"
PROFILE_CLICK = "                } else if (id == copy_link_profile) {"
PROFILE_BLOB = '0211b26bcabe4cae63ff00aed806d636e125eeff'

def patch_profile(text):
    if 'maku_copy_peer_id' in text or '19002' in text:
        raise ValueError('MakuGram profile menu ID already in use')
    text = once(text, PROFILE_DECL, PROFILE_DECL + "\n    private final static int maku_copy_peer_id = 19002;")
    text = once(text, PROFILE_MENU, "        if ((userId > 0 || chatId > 0) && org.telegram.makugram.MakuSettings.showProfileDetails(context, getUserConfig().getClientUserId())) {\n            long peerId = userId > 0 ? userId : -chatId;\n            otherItem.addSubItem(maku_copy_peer_id, R.drawable.msg_copy,\n                (LocaleController.getInstance().getCurrentLocale().getLanguage().equals(\"ru\") ? \"Копировать ID: \" : \"Copy ID: \") + peerId);\n        }\n\n" + PROFILE_MENU)
    text = patch_hidden_profile(text)
    return once(text, PROFILE_CLICK, "                } else if (id == maku_copy_peer_id) {\n                    long peerId = userId > 0 ? userId : -chatId;\n                    if (peerId != 0) {\n                        AndroidUtilities.addToClipboard(Long.toString(peerId));\n                    }\n" + PROFILE_CLICK)


def patch_hidden_profile(text):
    if 'maku_mask_user' in text or '19004' in text or '19005' in text:
        raise ValueError('Hidden user menu ID already in use')
    decl = PROFILE_DECL
    text = once(text, decl, decl + "\n    private final static int maku_mask_user = 19004;\n    private final static int maku_full_hide_user = 19005;")
    menu = '''        if (userId > 0 && userId != getUserConfig().getClientUserId()) {
            boolean ruMaku = "ru".equals(LocaleController.getInstance().getCurrentLocale().getLanguage());
            long ownerMaku = getUserConfig().getClientUserId();
            boolean maskMaku = org.telegram.makugram.MakuSettings.isListed(context, currentAccount, ownerMaku, userId, org.telegram.makugram.HiddenUsers.Mode.MASK);
            boolean fullMaku = org.telegram.makugram.MakuSettings.isListed(context, currentAccount, ownerMaku, userId, org.telegram.makugram.HiddenUsers.Mode.FULL);
            otherItem.addSubItem(maku_mask_user, R.drawable.msg_copy, maskMaku ? (ruMaku ? "Убрать из скрытых" : "Remove from hidden list") : (ruMaku ? "В список маскировки" : "Add to mask list"));
            otherItem.addSubItem(maku_full_hide_user, R.drawable.msg_copy, fullMaku ? (ruMaku ? "Убрать из полностью скрытых" : "Remove from fully hidden") : (ruMaku ? "В список полного скрытия" : "Add to full hidden list"));
        }

'''
    text = once(text, PROFILE_MENU, menu + PROFILE_MENU)
    click = '''                } else if (id == maku_mask_user || id == maku_full_hide_user) {
                    if (getParentActivity() != null) {
                        try {
                            org.telegram.makugram.MakuSettings.toggleHiddenPeer(getParentActivity(), currentAccount, getUserConfig().getClientUserId(), userId, id == maku_mask_user ? org.telegram.makugram.HiddenUsers.Mode.MASK : org.telegram.makugram.HiddenUsers.Mode.FULL);
                            createActionBarMenu(false);
                        } catch (IllegalArgumentException ignored) {
                            android.widget.Toast.makeText(getParentActivity(), "MakuGram: list limit", android.widget.Toast.LENGTH_SHORT).show();
                        }
                    }
'''
    return once(text, PROFILE_CLICK, click + PROFILE_CLICK)


SEARCH_BLOB = '46ea8f0048d84ad099d858d6435ba6664bd40c9c'
SEARCH_REPLACEMENTS = [
    ("    private final ArrayList<MessageObject> searchResultMessages = new ArrayList<>();", "    private final org.telegram.makugram.SearchProjection<MessageObject> makuSearchProjection = new org.telegram.makugram.SearchProjection<>();\n    private final java.util.List<MessageObject> searchResultMessages = makuSearchProjection.raw();\n    private final java.util.List<MessageObject> makuVisibleMessages = makuSearchProjection.visible();\n    private org.telegram.makugram.SpamFilter makuSearchFilter;\n    private java.util.Set<Long> makuHiddenDialogs = java.util.Collections.emptySet();\n    private org.telegram.makugram.HiddenUsers makuFullHidden = org.telegram.makugram.HiddenUsers.empty();\n    private long makuHiddenOwner;\n    private boolean makuHiddenOnly() {\n        return !searchResultMessages.isEmpty() && makuVisibleMessages.isEmpty();\n    }"),
    ("    public final static int VIEW_TYPE_EMPTY_RESULT = 10;", "    public final static int VIEW_TYPE_EMPTY_RESULT = 10;\n    private static final int VIEW_TYPE_MAKU_HIDDEN = 19003;"),
    ("    public void loadMoreSearchMessages() {\n        if (reqForumId != 0 && reqId != 0) {", "    public void loadMoreSearchMessages() {\n        if (makuHiddenOnly() || reqId != 0 || reqForumId != 0) {\n            return;\n        }\n        if (reqForumId != 0 && reqId != 0) {"),
    ("                        if (req.offset_id == 0) {\n                            searchResultMessages.clear();\n                        }", "                        if (req.offset_id == 0) {\n                            makuSearchProjection.clear();\n                            makuSearchFilter = org.telegram.makugram.MakuSettings.searchFilter(mContext, UserConfig.getInstance(currentAccount).getClientUserId());\n                            makuHiddenDialogs = org.telegram.makugram.MakuSettings.hiddenDialogs(mContext, UserConfig.getInstance(currentAccount).getClientUserId());\n                            makuHiddenOwner = UserConfig.getInstance(currentAccount).getClientUserId();\n                            makuFullHidden = org.telegram.makugram.MakuSettings.activeHiddenUsers(mContext, makuHiddenOwner, org.telegram.makugram.HiddenUsers.Mode.FULL);\n                        }"),
    ("                            searchResultMessages.add(msg);", "                            makuSearchProjection.add(msg, value -> !makuHiddenDialogs.contains(value.getDialogId()) && !org.telegram.makugram.MakuSettings.matchesHiddenPeer(makuFullHidden, currentAccount, makuHiddenOwner, value.getDialogId()) && !org.telegram.makugram.MakuSettings.matchesHiddenPeer(makuFullHidden, currentAccount, makuHiddenOwner, value.getFromChatId()) && (makuSearchFilter == null || !makuSearchFilter.matches(value.messageOwner.message)));"),
    ("        int messagesCount = searchResultMessages.size();\n        if ((currentMessagesFilter != Filter.All || forceLoadingMessages) && searchResultMessages.isEmpty()) {\n            messagesCount = forceLoadingMessages ? 3 : 1;\n        }", "        int messagesCount = makuVisibleMessages.size();\n        if (makuHiddenOnly()) {\n            messagesCount = 1;\n        } else if ((currentMessagesFilter != Filter.All || forceLoadingMessages) && makuVisibleMessages.isEmpty()) {\n            messagesCount = forceLoadingMessages ? 3 : 1;\n        }"),
    ("            count += 1 + messagesCount + (messagesSearchEndReached ? 0 : 1);", "            count += 1 + messagesCount + (messagesSearchEndReached || makuHiddenOnly() ? 0 : 1);"),
    ("            case VIEW_TYPE_EMPTY_RESULT:\n                view = messagesEmptyLayout", "            case VIEW_TYPE_MAKU_HIDDEN:\n                TextView hidden = new TextView(mContext);\n                hidden.setGravity(Gravity.CENTER);\n                hidden.setPadding(dp(20), dp(16), dp(20), dp(16));\n                hidden.setMinHeight(dp(64));\n                hidden.setTextSize(15);\n                ThemeBind.textColor(hidden, Theme.key_windowBackgroundWhiteBlackText, resourcesProvider);\n                view = hidden;\n                break;\n            case VIEW_TYPE_EMPTY_RESULT:\n                view = messagesEmptyLayout"),
    ("    public void onBindViewHolder(RecyclerView.ViewHolder holder, int position) {\n        switch (holder.getItemViewType()) {", "    public void onBindViewHolder(RecyclerView.ViewHolder holder, int position) {\n        switch (holder.getItemViewType()) {\n            case VIEW_TYPE_MAKU_HIDDEN: {\n                TextView hidden = (TextView) holder.itemView;\n                boolean ru = \"ru\".equals(LocaleController.getInstance().getCurrentLocale().getLanguage());\n                hidden.setText(messagesSearchEndReached\n                    ? (ru ? \"Все найденные сообщения скрыты фильтром MakuGram\" : \"All results hidden by MakuGram\")\n                    : (ru ? \"Сообщения скрыты фильтром · Искать дальше\" : \"Results hidden by filter · Search further\"));\n                hidden.setOnClickListener(messagesSearchEndReached ? null : v -> {\n                    if (makuHiddenOnly() && !messagesSearchEndReached && reqId == 0 && lastMessagesSearchId == lastSearchId) {\n                        searchMessagesInternal(lastMessagesSearchString, lastMessagesSearchId);\n                    }\n                });\n                break;\n            }"),
    ("        if (i >= 0 && i < messagesCount) {\n            if (i == 0) {\n                return VIEW_TYPE_GRAY_SECTION;\n            } else if (forceLoadingMessages && searchResultMessages.isEmpty()) {", "        if (i >= 0 && i < messagesCount) {\n            if (i == 0) {\n                return VIEW_TYPE_GRAY_SECTION;\n            } else if (makuHiddenOnly()) {\n                return VIEW_TYPE_MAKU_HIDDEN;\n            } else if (forceLoadingMessages && searchResultMessages.isEmpty()) {"),
]
SEARCH_UI_START = "    public int getItemCount() {\n        if (waitingResponseCount == 3)"

def patch_search(text):
    if 'VIEW_TYPE_MAKU_HIDDEN' in text:
        raise ValueError('Search overlay already applied')
    for old, new in SEARCH_REPLACEMENTS:
        text = once(text, old, new)
    if text.count('searchResultMessages.clear()') != 7:
        raise ValueError('Unexpected search reset count')
    text = text.replace('searchResultMessages.clear()', 'makuSearchProjection.clear()')
    if text.count(SEARCH_UI_START) != 1:
        raise ValueError('Unexpected search UI entry')
    before, after = text.split(SEARCH_UI_START, 1)
    after = after.replace('searchResultMessages', 'makuVisibleMessages')
    old = 'int messagesCount = makuVisibleMessages.isEmpty() ? 0 : makuVisibleMessages.size() + 1;'
    if after.count(old) != 4:
        raise ValueError('Unexpected display count anchors')
    after = after.replace(old, 'int messagesCount = makuHiddenOnly() ? 2 : (makuVisibleMessages.isEmpty() ? 0 : makuVisibleMessages.size() + 1);')
    after = after.replace('if ((currentMessagesFilter != Filter.All || forceLoadingMessages) && makuVisibleMessages.isEmpty())', 'if (!makuHiddenOnly() && (currentMessagesFilter != Filter.All || forceLoadingMessages) && makuVisibleMessages.isEmpty())')
    return before + SEARCH_UI_START + after


CLOCK_BLOB = '112b1421fd58ab8304eba81caeb678e1e26b69c0'
CLOCK_EDITED = "            return getString(R.string.EditedMessage) + \" \" + LocaleController.getInstance().getFormatterDay().format((long) (message.messageOwner.date) * 1000);"
CLOCK_FINAL = "        return LocaleController.getInstance().getFormatterDay().format((long) (message.messageOwner.date) * 1000);\n    }\n\n    void measureTime(MessageObject messageObject) {"
CLOCK_EXPRESSION = 'org.telegram.makugram.MakuSettings.messageTime(ApplicationLoader.applicationContext, UserConfig.getInstance(current.currentAccount).getClientUserId(), message.messageOwner.date, LocaleController.getInstance().getFormatterDay().format((long) (message.messageOwner.date) * 1000))'

def patch_clock(text):
    if 'MakuSettings.messageTime(' in text:
        raise ValueError('Message clock overlay already applied')
    text = once(text, CLOCK_EDITED, '            return getString(R.string.EditedMessage) + " " + ' + CLOCK_EXPRESSION + ';')
    return once(text, CLOCK_FINAL, '        return ' + CLOCK_EXPRESSION + ';\n    }\n\n    void measureTime(MessageObject messageObject) {')

DESKTOP_ICONS = {
    'maku_menu_chats.png': '7ac3ab7d0a286bf7b4f9b8ffa358697a0ae77239',
    'maku_menu_lock.png': 'f960d6a5de50a6e172d057142e03bc7ccde2375a',
    'maku_menu_admin.png': '20dd81cc45bc08da7c19a6d8c5a3c5b78761c536',
    'maku_menu_profile.png': 'f760db92b79e12bd5f38308fa60261afd5b14a45',
    'maku_menu_spoiler_on.png': '23c83bbbae30565d78ea9ff2e1f29d5bd4fc52f4',
    'maku_menu_colors.png': '4acf319aa577e533aa8a6573f6f62b6606109b6e',
    'maku_menu_image.png': '7f6ebd3781e957fcbe2b972febf76b678f6ad5b1',
    'maku_menu_stealth.png': 'c659d25b83a75d30e458772f5e0d926aafafe772',
    'maku_menu_permissions.png': 'cf92707d06f8f8013a901012456c34e33e195695',
    'maku_menu_info.png': 'e707aa012e548c4a81291e5797ef66e367bf6460',
}

def desktop_icons(checkout):
    source_dir = ROOT / 'resources/drawable-nodpi'
    target_dir = checkout / 'TMessagesProj/src/main/res/drawable-nodpi'
    files = []
    for name, expected in DESKTOP_ICONS.items():
        raw = (source_dir / name).read_bytes()
        blob = hashlib.sha1(f'blob {len(raw)}\0'.encode('ascii') + raw).hexdigest()
        if blob != expected or not raw.startswith(b'\x89PNG\r\n\x1a\n'):
            raise ValueError('Desktop icon changed: ' + name)
        target = target_dir / name
        if target.exists():
            raise ValueError('Resource collision: ' + name)
        files.append((target, raw))
    return files

COMPACT_CELL_BLOB = '9811cf85a270f4323fd14428776da1b4e9741cc8'
COMPACT_ADAPTER_BLOB = '42c618cb40fb57911b72042b1cee24a093021f4b'
COMPACT_CELL_REPLACEMENTS = [
    ("    private boolean updateLayout;", "    private boolean updateLayout;\n    private boolean makuCompactRequested;\n    private boolean makuCompactLayout;\n    private boolean makuCompactLayoutDirty;\n\n    public void setMakuCompactRequested(boolean enabled) {\n        if (makuCompactRequested != enabled) {\n            makuCompactRequested = enabled;\n            requestLayout();\n            invalidate();\n        }\n    }\n\n    private boolean makuCompactEligible() {\n        return makuCompactRequested && isDialogCell && currentDialogId != 0 && customDialog == null\n                && currentDialogFolderId == 0 && currentDialogCommunityId == 0\n                && !isTopic && !isForumCell() && !isTransitionSupport && !inPreviewMode\n                && !collapsed && !hasTags() && !insideCommunityList && !insideCommunityListNoDialog\n                && !isSavedDialogCell && !isShareToStoryCell;\n    }"),
    ("    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {\n        if (emojiStatusView != null) {", "    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {\n        boolean compact = makuCompactEligible();\n        if (makuCompactLayout != compact) {\n            makuCompactLayout = compact;\n            makuCompactLayoutDirty = true;\n            updateLayout = true;\n        }\n        if (emojiStatusView != null) {"),
    ("    private int getCollapsedHeight() {\n        int height = dp(useForceThreeLines || SharedConfig.useThreeLinesLayout ? heightThreeLines : heightDefault);", "    private int getCollapsedHeight() {\n        if (makuCompactLayout) {\n            return dp(org.telegram.makugram.CompactDialogPolicy.heightDp(useForceThreeLines || SharedConfig.useThreeLinesLayout)) + 1;\n        }\n        int height = dp(useForceThreeLines || SharedConfig.useThreeLinesLayout ? heightThreeLines : heightDefault);"),
    ("            checkBox.layout(x, y, x + checkBox.getMeasuredWidth(), y + checkBox.getMeasuredHeight());", "            if (makuCompactLayout) {\n                y = Math.max(0, getMeasuredHeight() - checkBox.getMeasuredHeight() - dp(2));\n            }\n            checkBox.layout(x, y, x + checkBox.getMeasuredWidth(), y + checkBox.getMeasuredHeight());"),
    ("            if (!needUpdate && currentDialogFolderId == 0 && currentDialogCommunityId == 0 && encryptedChat == null) {", "            if (!needUpdate && !makuCompactLayoutDirty && currentDialogFolderId == 0 && currentDialogCommunityId == 0 && encryptedChat == null) {"),
    ("        if (useForceThreeLines || SharedConfig.useThreeLinesLayout || true) {", "        makuCompactLayoutDirty = false;\n        if (useForceThreeLines || SharedConfig.useThreeLinesLayout || true) {"),
    ("        if (LocaleController.isRTL) {\n            tagsRight = getMeasuredWidth() - dp(messagePaddingStart);", "        if (makuCompactLayout) {\n            final int size = dp(org.telegram.makugram.CompactDialogPolicy.avatarDp(useForceThreeLines || SharedConfig.useThreeLinesLayout));\n            final float centerX = storyParams.originalAvatarRect.centerX();\n            final float centerY = (getMeasuredHeight() - 1) / 2f;\n            storyParams.originalAvatarRect.set(centerX - size / 2f, centerY - size / 2f,\n                    centerX + size / 2f, centerY + size / 2f);\n            countTop -= dp(4);\n            errorTop -= dp(4);\n            pinTop -= dp(4);\n        }\n        if (LocaleController.isRTL) {\n            tagsRight = getMeasuredWidth() - dp(messagePaddingStart);"),
    ("            if (!LocaleController.isRTL) {\n                openButtonRect.set(getMeasuredWidth() - buttonWidth - dp(13), y, getMeasuredWidth() - dp(13), y + dp(28));", "            if (makuCompactLayout) y -= dp(4);\n            if (!LocaleController.isRTL) {\n                openButtonRect.set(getMeasuredWidth() - buttonWidth - dp(13), y, getMeasuredWidth() - dp(13), y + dp(28));"),
    ("            if (messageNameLayout != null && !isForumCell()) {", "            if (!makuCompactLayout && messageNameLayout != null && !isForumCell()) {"),
    ("            if (messageLayout != null) {\n                if (currentDialogFolderId != 0) {", "            if (!makuCompactLayout && messageLayout != null) {\n                if (currentDialogFolderId != 0) {"),
    ("            if (thumbsCount > 0 && updateHelper.typingProgres != 1f) {", "            if (!makuCompactLayout && thumbsCount > 0 && updateHelper.typingProgres != 1f) {"),
    ("        if (chat != null && !message.isOut() && message.isFromUser() && message.messageOwner.action == null) {", "        if (makuCompactLayout) {\n            event.setContentDescription(sb);\n            setContentDescription(sb);\n            return;\n        }\n        if (chat != null && !message.isOut() && message.isFromUser() && message.messageOwner.action == null) {"),
]
COMPACT_ADAPTER_REPLACEMENTS = [
    ("    public int fixScrollGap(RecyclerListView animationSupportListView, int p, int offset, boolean hasHiddenArchive, boolean hasStories, boolean hasTabs, boolean oppened) {", "    private boolean makuCompactFor(ItemInternal item) {\n        if (item.dialog == null || item.viewType != VIEW_TYPE_DIALOG) return false;\n        boolean main = dialogsType == DialogsActivity.DIALOGS_TYPE_DEFAULT && folderId == 0\n                && communityId == 0 && !isOnlySelect && !collapsedView && !isTransitionSupport;\n        if (!main) return false;\n        if (!org.telegram.makugram.MakuSettings.compactChatList(mContext,\n                UserConfig.getInstance(currentAccount).getClientUserId())) return false;\n        MessagesController controller = MessagesController.getInstance(currentAccount);\n        // Keep tagged rows and their native height model intact.\n        if (controller.folderTags && UserConfig.getInstance(currentAccount).isPremium()) return false;\n        TLRPC.Chat chat = item.dialog.id < 0 ? controller.getChat(-item.dialog.id) : null;\n        boolean special = item.isFolder || item.isForumCell || item.dialog instanceof TLRPC.TL_dialogCommunity\n                || (chat != null && (chat.forum || chat.monoforum || ChatObject.isCommunity(chat)));\n        return org.telegram.makugram.CompactDialogPolicy.eligible(true, main, special);\n    }\n\n    public int fixScrollGap(RecyclerListView animationSupportListView, int p, int offset, boolean hasHiddenArchive, boolean hasStories, boolean hasTabs, boolean oppened) {"),
    ("        int top = offset + animationSupportListView.getPaddingTop() - p * cellHeight - p;", "        int top = offset + animationSupportListView.getPaddingTop() - p * cellHeight - p;\n        for (int i = 0; i < Math.min(p, itemInternals.size()); i++) {\n            if (makuCompactFor(itemInternals.get(i))) {\n                top += cellHeight - AndroidUtilities.dp(org.telegram.makugram.CompactDialogPolicy.heightDp(SharedConfig.useThreeLinesLayout));\n            }\n        }"),
    ("                    cell.setDialog(dialog, dialogsType, folderId);\n                    cell.checkHeight();", "                    cell.setDialog(dialog, dialogsType, folderId);\n                    cell.setMakuCompactRequested(makuCompactFor(itemInternals.get(i)));\n                    cell.checkHeight();"),
    ("                        } else {\n                            dialogsHeight += cellHeight;\n                        }\n                    } else  if (itemInternals.get(i).viewType == VIEW_TYPE_FLICKER) {", "                        } else if (makuCompactFor(itemInternals.get(i))) {\n                            dialogsHeight += AndroidUtilities.dp(org.telegram.makugram.CompactDialogPolicy.heightDp(SharedConfig.useThreeLinesLayout));\n                        } else {\n                            dialogsHeight += cellHeight;\n                        }\n                    } else  if (itemInternals.get(i).viewType == VIEW_TYPE_FLICKER) {"),
    ("            } else {\n                return AndroidUtilities.dp(SharedConfig.useThreeLinesLayout ? 76 : 70) + 1;\n            }", "            } else if (makuCompactFor(itemInternals.get(position))) {\n                return AndroidUtilities.dp(org.telegram.makugram.CompactDialogPolicy.heightDp(SharedConfig.useThreeLinesLayout)) + 1;\n            } else {\n                return AndroidUtilities.dp(SharedConfig.useThreeLinesLayout ? 76 : 70) + 1;\n            }"),
]

def patch_compact(text, replacements):
    for old, new in replacements:
        text = once(text, old, new)
    return text

def checked_compact(checkout, relative, expected, replacements):
    path = checkout / JAVA / relative
    raw = path.read_bytes()
    blob = hashlib.sha1(f'blob {len(raw)}\0'.encode('ascii') + raw).hexdigest()
    if blob != expected:
        raise ValueError('Compact source differs: ' + relative)
    return path, patch_compact(raw.decode('utf-8'), replacements)

REACTION_BLOB = 'e7a193312edff85c0d8b23f31339d31522d396d8'
REACTION_ANCHOR = "        boolean animationEnabled = MessagesController.getGlobalMainSettings().getBoolean(\"view_animations\", true);"
REACTION_GUARD = "        if (org.telegram.makugram.MakuSettings.disableReactionAnimations(baseFragment.getParentActivity(), org.telegram.messenger.UserConfig.getInstance(currentAccount).getClientUserId())) {\n            return;\n        }"

def patch_reaction_effects(text):
    if 'MakuSettings.disableReactionAnimations(' in text:
        raise ValueError('Reaction overlay already patched')
    return once(text, REACTION_ANCHOR, REACTION_GUARD + '\n' + REACTION_ANCHOR)


# Port 019: filter only projected main-list rows and ordinary incoming notifications.
NOTIFICATIONS_BLOB = 'ddf7585c15a3fef2983671379468f5b0b7da81f4'
DIALOG_COUNT = "        dialogsCount = array.size();"
CONTACTS = "                if (onlineContacts.isEmpty()) {\n                    onlineContacts = null;"
REORDER = "        int fromIndex = fixPosition(fromPosition);\n        int toIndex = fixPosition(toPosition);"
NOTIFICATION_START = "        notificationsQueue.postRunnable(() -> {\n            boolean added = false;\n            boolean edited = false;\n            boolean storiesUpdated = false;"
NOTIFICATION_LOOP = "            for (int a = 0; a < messageObjects.size(); a++) {\n                MessageObject messageObject = messageObjects.get(a);"
NOTIFICATION_FIRST = "                    MessageObject messageObject = messageObjects.get(0);"
DIALOG_GUARD = "        final long makuOwner = UserConfig.getInstance(currentAccount).getClientUserId();\n        final org.telegram.makugram.HiddenUsers makuFull = !isOnlySelect && !collapsedView && !isTransitionSupport\n                && dialogsType == DialogsActivity.DIALOGS_TYPE_DEFAULT && folderId == 0\n                ? org.telegram.makugram.MakuSettings.activeHiddenUsers(mContext, makuOwner, org.telegram.makugram.HiddenUsers.Mode.FULL)\n                : org.telegram.makugram.HiddenUsers.empty();\n        if (!makuFull.entries().isEmpty()) {\n            array = new ArrayList<>(array);\n            array.removeIf(dialog -> org.telegram.makugram.MakuSettings.matchesHiddenPeer(makuFull, currentAccount, makuOwner, dialog.id));\n        }\n"
CONTACT_GUARD = "                if (!makuFull.entries().isEmpty()) {\n                    onlineContacts.removeIf(contact -> org.telegram.makugram.MakuSettings.matchesHiddenPeer(makuFull, currentAccount, makuOwner, contact.user_id));\n                }\n"
REORDER_BY_ID = "        int fromIndex = fixPosition(fromPosition);\n        int toIndex = fixPosition(toPosition);\n        if (!isOnlySelect && !collapsedView && !isTransitionSupport && dialogsType == DialogsActivity.DIALOGS_TYPE_DEFAULT && folderId == 0) {\n            Object fromItem = getItem(fromPosition);\n            Object toItem = getItem(toPosition);\n            if (!(fromItem instanceof TLRPC.Dialog) || !(toItem instanceof TLRPC.Dialog)) return;\n            fromIndex = -1;\n            toIndex = -1;\n            long fromId = ((TLRPC.Dialog) fromItem).id;\n            long toId = ((TLRPC.Dialog) toItem).id;\n            for (int index = 0; index < dialogs.size(); index++) {\n                if (dialogs.get(index).id == fromId) fromIndex = index;\n                if (dialogs.get(index).id == toId) toIndex = index;\n            }\n            if (fromIndex < 0 || toIndex < 0) return;\n        }"
NOTIFICATION_GUARD = "        notificationsQueue.postRunnable(() -> {\n            final long makuOwner = UserConfig.getInstance(currentAccount).getClientUserId();\n            final org.telegram.makugram.HiddenUsers makuMask = org.telegram.makugram.MakuSettings.activeHiddenUsers(ApplicationLoader.applicationContext, makuOwner, org.telegram.makugram.HiddenUsers.Mode.MASK);\n            final org.telegram.makugram.HiddenUsers makuFull = org.telegram.makugram.MakuSettings.activeHiddenUsers(ApplicationLoader.applicationContext, makuOwner, org.telegram.makugram.HiddenUsers.Mode.FULL);\n            final ArrayList<MessageObject> makuVisible = new ArrayList<>(messageObjects);\n            if (!makuMask.entries().isEmpty() || !makuFull.entries().isEmpty()) {\n                makuVisible.removeIf(message -> org.telegram.makugram.MakuSettings.muteHiddenMessage(makuMask, makuFull, currentAccount, makuOwner, message));\n            }\n            if (makuVisible.isEmpty()) {\n                if (countDownLatch != null) countDownLatch.countDown();\n                return;\n            }\n            boolean added = false;\n            boolean edited = false;\n            boolean storiesUpdated = false;"

def patch_hidden_dialog_list(text):
    text = once(text, DIALOG_COUNT, DIALOG_GUARD + DIALOG_COUNT)
    text = once(text, CONTACTS, CONTACT_GUARD + CONTACTS)
    return once(text, REORDER, REORDER_BY_ID)

def patch_hidden_notifications(text):
    text = once(text, NOTIFICATION_START, NOTIFICATION_GUARD)
    text = once(text, NOTIFICATION_LOOP, NOTIFICATION_LOOP.replace('messageObjects', 'makuVisible'))
    return once(text, NOTIFICATION_FIRST, NOTIFICATION_FIRST.replace('messageObjects', 'makuVisible'))


# Port 019: local name/avatar projection only; no TLRPC.User mutations.
MASK_SEARCH_BLOB = '09db0b904a76a8e139898fadbf29bb29d36981cb'
MASK_AVATAR_BLOB = '5dd8e5f4150b2e27c891ebe4ae0e8b4335a4439f'
MASK_DIALOG_REPLACEMENTS = [
    ("    private boolean updateLayout;", "    private boolean updateLayout;\n    private boolean makuMaskedDialogUser() {\n        return isDialogCell && customDialog == null && currentDialogFolderId == 0\n                && currentDialogCommunityId == 0 && !isTopic && !useFromUserAsAvatar\n                && org.telegram.makugram.MakuSettings.isMaskedUser(getContext(), currentAccount, user);\n    }\n"),
    ("        int timeWidth;\n        if (drawTime) {", "        if (makuMaskedDialogUser()) {\n            nameString = org.telegram.makugram.MakuSettings.hiddenUserLabel();\n            drawVerified = false;\n            drawBotVerified = false;\n            drawPremium = false;\n            drawScam = 0;\n        }\n\n        int timeWidth;\n        if (drawTime) {"),
    ("                if (useFromUserAsAvatar && message != null) {\n                    avatarDrawable.setInfo(currentAccount, message.getFromPeerObject());", "                if (makuMaskedDialogUser()) {\n                    avatarDrawable.setHiddenUserPlaceholder();\n                    avatarImage.setImage(null, null, avatarDrawable, null, null, 0);\n                } else if (useFromUserAsAvatar && message != null) {\n                    avatarDrawable.setInfo(currentAccount, message.getFromPeerObject());"),
    ("    public void onPopulateAccessibilityEvent(AccessibilityEvent event) {\n        super.onPopulateAccessibilityEvent(event);", "    public void onPopulateAccessibilityEvent(AccessibilityEvent event) {\n        super.onPopulateAccessibilityEvent(event);\n        if (makuMaskedDialogUser()) {\n            String description = org.telegram.makugram.MakuSettings.hiddenUserLabel();\n            event.getText().clear();\n            event.setContentDescription(description);\n            setContentDescription(description);\n            return;\n        }"),
    ("    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {\n        super.onInitializeAccessibilityNodeInfo(info);", "    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {\n        super.onInitializeAccessibilityNodeInfo(info);\n        if (makuMaskedDialogUser()) {\n            info.setText(org.telegram.makugram.MakuSettings.hiddenUserLabel());\n            info.setContentDescription(org.telegram.makugram.MakuSettings.hiddenUserLabel());\n        }"),
]
MASK_SEARCH_REPLACEMENTS = [
    ("        nameString = AndroidUtilities.replaceNewLines(nameString);", "        final boolean makuMasked = org.telegram.makugram.MakuSettings.isMaskedUser(getContext(), currentAccount, user);\n        if (makuMasked) nameString = org.telegram.makugram.MakuSettings.hiddenUserLabel();\n        nameString = AndroidUtilities.replaceNewLines(nameString);"),
    ("        if (!TextUtils.isEmpty(statusString)) {\n            CharSequence statusStringFinal", "        if (makuMasked) statusString = null;\n        if (!TextUtils.isEmpty(statusString)) {\n            CharSequence statusStringFinal"),
    ("        if (user != null) {\n            avatarDrawable.setInfo(currentAccount, user);\n            if (UserObject.isReplyUser(user)) {", "        if (org.telegram.makugram.MakuSettings.isMaskedUser(getContext(), currentAccount, user)) {\n            avatarDrawable.setHiddenUserPlaceholder();\n            avatarImage.setImage(null, null, avatarDrawable, null, null, 0);\n        } else if (user != null) {\n            avatarDrawable.setInfo(currentAccount, user);\n            if (UserObject.isReplyUser(user)) {"),
    ("        StringBuilder builder = new StringBuilder();\n        if (nameLayout != null) {", "        if (org.telegram.makugram.MakuSettings.isMaskedUser(getContext(), currentAccount, user)) {\n            info.setText(org.telegram.makugram.MakuSettings.hiddenUserLabel());\n            info.setContentDescription(org.telegram.makugram.MakuSettings.hiddenUserLabel());\n            if (checkBox != null && checkBox.isChecked()) {\n                info.setCheckable(true);\n                info.setChecked(true);\n                info.setClassName(\"android.widget.CheckBox\");\n            }\n            return;\n        }\n        StringBuilder builder = new StringBuilder();\n        if (nameLayout != null) {"),
]
MASK_AVATAR_REPLACEMENTS = [
    ("    public void setInfo(long id) {", "    /** Presentation-only placeholder. Never alter the original TLRPC.User. */\n    public void setHiddenUserPlaceholder() {\n        setInfo(0L);\n        drawDeleted = true;\n        invalidateSelf();\n    }\n\n    public void setInfo(long id) {"),
]
def patch_mask_surface(text, replacements):
    for old, new in replacements:
        text = once(text, old, new)
    return text

def checked_mask_surface(checkout, relative, expected, replacements):
    path = checkout / JAVA / relative
    raw = path.read_bytes()
    blob = hashlib.sha1(f'blob {len(raw)}\0'.encode('ascii') + raw).hexdigest()
    if blob != expected:
        raise ValueError('Mask source differs: ' + relative)
    return path, patch_mask_surface(raw.decode('utf-8'), replacements)


# Port 019: local, per-cell reveal; no mutation of message entities or native spoiler flags.
MASK_CONTENT_CHAT = [
    ("    @Override\n    public boolean onTouchEvent(MotionEvent event) {", "    private MessageObject makuRevealedMessage;\n    private MessageObject makuConcealGestureMessage;\n    private float makuConcealDownX, makuConcealDownY;\n    private final Paint makuCoverPaint = new Paint(Paint.ANTI_ALIAS_FLAG);\n\n    /** Grouped photo/video cells keep native span positions; never replace album rows. */\n    private int makuAlbumMode() {\n        MessageObject m = currentMessageObject;\n        if (m == null || currentMessagesGroup == null || currentPosition == null || currentMessagesGroup.isDocuments\n                || m.richLayout != null) return 0;\n        return org.telegram.makugram.MakuSettings.galleryConcealment(getContext(), m.currentAccount, m);\n    }\n\n    private boolean makuContentConcealed() {\n        MessageObject m = currentMessageObject;\n        if (currentMessagesGroup != null) {\n            int mode = makuAlbumMode();\n            return mode == 2 || (mode == 1 && m != makuRevealedMessage);\n        }\n        return m != null && m != makuRevealedMessage && currentMessagesGroup == null\n                && !m.preview && !m.isSponsored() && !m.isSecretMedia() && m.richLayout == null\n                && (m.type == MessageObject.TYPE_TEXT || m.type == MessageObject.TYPE_PHOTO || m.type == MessageObject.TYPE_VIDEO || m.type == MessageObject.TYPE_GIF || m.type == MessageObject.TYPE_FILE || m.type == MessageObject.TYPE_VOICE || m.type == MessageObject.TYPE_MUSIC || m.type == MessageObject.TYPE_ROUND_VIDEO || m.type == MessageObject.TYPE_STICKER || m.type == MessageObject.TYPE_ANIMATED_STICKER || m.type == MessageObject.TYPE_EMOJIS)\n                && org.telegram.makugram.MakuSettings.shouldConcealMessage(getContext(), m.currentAccount, m);\n    }\n\n    private void makuDrawCover(Canvas canvas) {\n        int offset = isWidthAdaptive() ? getBoundsLeft() : 0;\n        float left = Math.max(0, getBackgroundDrawableLeft() - offset);\n        float right = Math.min(getWidth(), getBackgroundDrawableRight() - offset);\n        float top = Math.max(0, getBackgroundDrawableTop());\n        float bottom = Math.min(getHeight(), getBackgroundDrawableBottom());\n        if (currentMessagesGroup != null) {\n            // Use this tile's image coordinates, not the shared album bubble bounds.\n            left = Math.max(0, photoImage.getImageX() - offset);\n            right = Math.min(getWidth(), photoImage.getImageX() + photoImage.getImageWidth() - offset);\n            top = Math.max(0, photoImage.getImageY());\n            bottom = Math.min(getHeight(), photoImage.getImageY() + photoImage.getImageHeight());\n        }\n        if (right <= left || bottom <= top) return;\n        makuCoverPaint.setColor(getThemedColor(Theme.key_chat_inBubble) | 0xff000000);\n        canvas.drawRoundRect(left, top, right, bottom, dp(12), dp(12), makuCoverPaint);\n        makuCoverPaint.setColor(getThemedColor(Theme.key_chat_messageTextIn));\n        makuCoverPaint.setTextSize(dp(14));\n        makuCoverPaint.setTextAlign(Paint.Align.CENTER);\n        android.text.TextPaint labelPaint = new android.text.TextPaint(makuCoverPaint);\n        CharSequence label = TextUtils.ellipsize(org.telegram.makugram.MakuSettings.hiddenContentLabel(makuAlbumMode() != 2), labelPaint,\n                Math.max(0, right - left - dp(12)), TextUtils.TruncateAt.END);\n        canvas.drawText(label.toString(), (left + right) / 2f, (top + bottom - makuCoverPaint.ascent() - makuCoverPaint.descent()) / 2f, makuCoverPaint);\n    }\n\n    private void makuRevealContent() {\n        if (makuAlbumMode() == 2) return;\n        makuRevealedMessage = currentMessageObject;\n        makuConcealGestureMessage = null;\n        invalidate();\n        if (getParent() instanceof View) ((View) getParent()).invalidate();\n        sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED);\n    }\n\n    public boolean makuIsCovered() { return makuContentConcealed(); }\n\n    private boolean makuCoverTouch(MotionEvent event) {\n        if (makuAlbumMode() == 2) return true;\n        switch (event.getActionMasked()) {\n            case MotionEvent.ACTION_DOWN:\n                makuConcealGestureMessage = currentMessageObject;\n                makuConcealDownX = event.getX();\n                makuConcealDownY = event.getY();\n                break;\n            case MotionEvent.ACTION_MOVE:\n                int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();\n                if (Math.abs(event.getX() - makuConcealDownX) > slop || Math.abs(event.getY() - makuConcealDownY) > slop) {\n                    makuConcealGestureMessage = null;\n                }\n                break;\n            case MotionEvent.ACTION_UP:\n                if (makuConcealGestureMessage == currentMessageObject\n                        && event.getEventTime() - event.getDownTime() < ViewConfiguration.getLongPressTimeout()\n                        && Math.abs(event.getX() - makuConcealDownX) <= ViewConfiguration.get(getContext()).getScaledTouchSlop()\n                        && Math.abs(event.getY() - makuConcealDownY) <= ViewConfiguration.get(getContext()).getScaledTouchSlop()) {\n                    makuRevealContent();\n                }\n                makuConcealGestureMessage = null;\n                break;\n            case MotionEvent.ACTION_CANCEL:\n            case MotionEvent.ACTION_POINTER_DOWN:\n                makuConcealGestureMessage = null;\n                break;\n        }\n        return true;\n    }\n\n    @Override\n    public boolean onTouchEvent(MotionEvent event) {\n        if (makuContentConcealed()) return makuCoverTouch(event);"),
    ("    protected boolean onLongPress() {", "    protected boolean onLongPress() {\n        if (makuContentConcealed()) return false;"),
    ("    protected void onDetachedFromWindow() {\n        super.onDetachedFromWindow();", "    protected void onDetachedFromWindow() {\n        makuRevealedMessage = null;\n        makuConcealGestureMessage = null;\n        super.onDetachedFromWindow();"),
    ("    private void setMessageContent(MessageObject messageObject, MessageObject.GroupedMessages groupedMessages, boolean bottomNear, boolean topNear, boolean firstInChat, boolean lastInChatList) {", "    private void setMessageContent(MessageObject messageObject, MessageObject.GroupedMessages groupedMessages, boolean bottomNear, boolean topNear, boolean firstInChat, boolean lastInChatList) {\n        if (makuRevealedMessage != messageObject) makuRevealedMessage = null;\n        makuConcealGestureMessage = null;"),
    ("        if (enterTransitionInProgress && currentMessageObject.isAnimatedEmojiStickers()) {", "        if (makuContentConcealed()) {\n            makuDrawCover(canvas);\n            return;\n        }\n        if (enterTransitionInProgress && currentMessageObject.isAnimatedEmojiStickers()) {"),
    ("    public void drawOutboundsContent(Canvas canvas) {", "    public void drawOutboundsContent(Canvas canvas) {\n        if (makuContentConcealed()) return;"),
    ("    protected void onDraw(Canvas canvas) {", "    protected void dispatchDraw(Canvas canvas) {\n        if (!makuContentConcealed()) super.dispatchDraw(canvas);\n    }\n\n    @Override\n    protected void onDraw(Canvas canvas) {"),
    ("    public boolean performAccessibilityAction(int action, Bundle arguments) {", "    public boolean performAccessibilityAction(int action, Bundle arguments) {\n        if (makuContentConcealed()) {\n            if (action == AccessibilityNodeInfo.ACTION_CLICK) {\n                if (makuAlbumMode() == 2) return false;\n                makuRevealContent();\n                return true;\n            }\n            return super.performAccessibilityAction(action, arguments);\n        }"),
    ("    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {\n        super.onInitializeAccessibilityNodeInfo(info);", "    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {\n        super.onInitializeAccessibilityNodeInfo(info);\n        if (makuContentConcealed()) {\n            boolean reveal = makuAlbumMode() != 2;\n            info.setText(org.telegram.makugram.MakuSettings.hiddenContentLabel(reveal));\n            info.setContentDescription(org.telegram.makugram.MakuSettings.hiddenContentLabel(false));\n            info.setClickable(reveal);\n            info.setLongClickable(false);\n            if (reveal) info.addAction(AccessibilityNodeInfo.ACTION_CLICK);\n            else info.removeAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK);\n        }"),
    ("    public AccessibilityNodeProvider getAccessibilityNodeProvider() {\n        return new ChatMessageAccessibilityNodeProvider(this);", "    public AccessibilityNodeProvider getAccessibilityNodeProvider() {\n        if (makuContentConcealed()) return null;\n        return new ChatMessageAccessibilityNodeProvider(this);"),
    ("    void sendAccessibilityEventForVirtualView(int viewId, int eventType, String text) {", "    void sendAccessibilityEventForVirtualView(int viewId, int eventType, String text) {\n        if (makuContentConcealed()) return;"),
]
MASK_CONTENT_PREVIEW = [
    ("        int timeWidth;\n        if (drawTime) {", "        if (isDialogCell && currentDialogFolderId == 0 && currentDialogCommunityId == 0 && !isTopic\n                && org.telegram.makugram.MakuSettings.shouldConcealMessage(getContext(), currentAccount, message)) {\n            messageString = org.telegram.makugram.MakuSettings.hiddenContentLabel(false);\n            messageNameString = null;\n            printingString = null;\n            typingString = \"\";\n            thumbsCount = 0;\n            hasVideoThumb = false;\n            drawForwardIcon = false;\n            drawGiftIcon = false;\n        }\n        int timeWidth;\n        if (drawTime) {"),
    ("        if (chat != null && !message.isOut() && message.isFromUser() && message.messageOwner.action == null) {", "        if (org.telegram.makugram.MakuSettings.shouldConcealMessage(getContext(), currentAccount, message)) {\n            sb.append(org.telegram.makugram.MakuSettings.hiddenContentLabel(false));\n            event.setContentDescription(sb);\n            setContentDescription(sb);\n            return;\n        }\n        if (chat != null && !message.isOut() && message.isFromUser() && message.messageOwner.action == null) {"),
]


# Port 019: preserve raw message positions; project eligible hidden history rows only.
HISTORY_BLOB = '771e289571dbd29c98d91f2d708c837e8ec4c2f0'
FULL_HISTORY_REPLACEMENTS = [
    ("    public class ChatActivityAdapter extends RecyclerAnimationScrollHelper.AnimatableAdapter {", "    public class ChatActivityAdapter extends RecyclerAnimationScrollHelper.AnimatableAdapter {\n        private static final int MAKU_HIDDEN_HISTORY_ROW = 19006;\n        private boolean makuHiddenHistoryRow(MessageObject message) {\n            return chatMode == MODE_DEFAULT && !isFrozen && !isFiltered && !inPreviewMode\n                    && currentEncryptedChat == null && message != null && message.messageOwner != null\n                    && message.contentType == 0 && message.getGroupId() == 0 && !message.isSponsored()\n                    && !message.preview && !message.isSecretMedia()\n                    && !isReport() && (org.telegram.makugram.MakuSettings.isFullyHiddenIncomingMessage(mContext, currentAccount, message)\n                    || org.telegram.makugram.MakuSettings.hideOrdinaryHistoryMessage(mContext, currentAccount, currentChat != null, message));\n        }\n"),
    ("        public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {\n            View view = null;", "        public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {\n            if (viewType == MAKU_HIDDEN_HISTORY_ROW) {\n                View hidden = new View(mContext);\n                hidden.setLayoutParams(new RecyclerView.LayoutParams(RecyclerView.LayoutParams.MATCH_PARENT, 1));\n                hidden.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);\n                hidden.setFocusable(false);\n                hidden.setClickable(false);\n                hidden.setLongClickable(false);\n                return new RecyclerListView.Holder(hidden);\n            }\n            View view = null;"),
    ("        public void onBindViewHolder(RecyclerView.ViewHolder holder, int position) {\n            if (position == botInfoRow || position == botInfoEmptyRow) {", "        public void onBindViewHolder(RecyclerView.ViewHolder holder, int position) {\n            if (holder.getItemViewType() == MAKU_HIDDEN_HISTORY_ROW) return;\n            if (position == botInfoRow || position == botInfoEmptyRow) {"),
    ("                return messages.get(position - messagesStartRow).contentType;", "                MessageObject message = messages.get(position - messagesStartRow);\n                return makuHiddenHistoryRow(message) ? MAKU_HIDDEN_HISTORY_ROW : message.contentType;"),
    ("        public void onViewAttachedToWindow(RecyclerView.ViewHolder holder) {\n            if (holder.itemView instanceof ChatMessageCell || holder.itemView instanceof ChatActionCell) {", "        public void onViewAttachedToWindow(RecyclerView.ViewHolder holder) {\n            if (holder.getItemViewType() == MAKU_HIDDEN_HISTORY_ROW) return;\n            if (holder.itemView instanceof ChatMessageCell || holder.itemView instanceof ChatActionCell) {"),
]
FULL_REPLY_REPLACEMENTS = [
    ("        if ((!messageObject.isGiveawayResults() && (!isThreadChat || messageObject.isQuickReply() || isSavedChat || messageObject.getReplyTopMsgId(isForum) != 0 || isForumGeneral || isMonoForum) && messageObject.hasValidReplyMessageObject() || messageObject.messageOwner.fwd_from != null && messageObject.isDice() || (messageObject.messageOwner.reply_to != null && (messageObject.messageOwner.reply_to.story_id != 0 || !TextUtils.isEmpty(messageObject.messageOwner.reply_to.quote_text) || messageObject.messageOwner.reply_to.reply_from != null))) && !messageObject.isRepostPreview) {", "        if (messageObject.replyMessageObject != null\n                && org.telegram.makugram.MakuSettings.isFullyHiddenIncomingMessage(getContext(), currentAccount, messageObject.replyMessageObject)) {\n            lastReplyMessage = messageObject.replyMessageObject.messageOwner;\n            replyNameLayout = null;\n            replyTextLayout = null;\n            replyNameWidth = 0;\n            replyTextWidth = 0;\n            needReplyImage = false;\n            hasReplyQuote = false;\n            isReplyQuote = false;\n            replyImageReceiver.setImageBitmap((Drawable) null);\n            replySpoilers.clear();\n            animatedEmojiReplyStack = AnimatedEmojiSpan.update(AnimatedEmojiDrawable.CACHE_TYPE_MESSAGES, this, false, animatedEmojiReplyStack, (Layout) null);\n        } else if ((!messageObject.isGiveawayResults() && (!isThreadChat || messageObject.isQuickReply() || isSavedChat || messageObject.getReplyTopMsgId(isForum) != 0 || isForumGeneral || isMonoForum) && messageObject.hasValidReplyMessageObject() || messageObject.messageOwner.fwd_from != null && messageObject.isDice() || (messageObject.messageOwner.reply_to != null && (messageObject.messageOwner.reply_to.story_id != 0 || !TextUtils.isEmpty(messageObject.messageOwner.reply_to.quote_text) || messageObject.messageOwner.reply_to.reply_from != null))) && !messageObject.isRepostPreview) {"),
]


# Port 019: local participant and typing projections; source lists and rights unchanged.
TYPING_BLOB = '1079857e336c2fb398b866e8107a7ade596de4b8'
FULL_MEMBER_REPLACEMENTS = [
    ("    private final ArrayList<Integer> visibleSortedUsers = new ArrayList<>();", "    private final ArrayList<Integer> visibleSortedUsers = new ArrayList<>();\n\n    private void makuProjectInlineMembers() {\n        final long owner = getUserConfig().getClientUserId();\n        final org.telegram.makugram.HiddenUsers hidden = org.telegram.makugram.MakuSettings.activeHiddenUsers(getContext(), owner, org.telegram.makugram.HiddenUsers.Mode.FULL);\n        final ArrayList<TLRPC.ChatParticipant> source = chatInfo.participants.participants;\n        final int[] remap = new int[source.size()];\n        java.util.Arrays.fill(remap, -1);\n        for (int i = 0; i < source.size(); i++) {\n            TLRPC.ChatParticipant member = source.get(i);\n            if (org.telegram.makugram.MakuSettings.matchesHiddenPeer(hidden, currentAccount, owner, member.user_id)) continue;\n            remap[i] = visibleChatParticipants.size();\n            visibleChatParticipants.add(member);\n        }\n        if (sortedUsers != null && !sortedUsers.isEmpty()) {\n            final java.util.HashSet<Integer> seen = new java.util.HashSet<>();\n            for (Integer raw : sortedUsers) {\n                if (raw != null && raw >= 0 && raw < remap.length && remap[raw] >= 0 && seen.add(remap[raw])) {\n                    visibleSortedUsers.add(remap[raw]);\n                }\n            }\n            // A stale sort must never produce a shorter or incorrectly indexed projection.\n            if (visibleSortedUsers.size() != visibleChatParticipants.size()) visibleSortedUsers.clear();\n        }\n    }\n\n    private TLRPC.ChatParticipant makuInlineMemberAt(int position) {\n        final int offset = position - membersStartRow;\n        if (offset < 0 || offset >= visibleChatParticipants.size()) return null;\n        final int index = visibleSortedUsers.isEmpty() ? offset : visibleSortedUsers.get(offset);\n        return visibleChatParticipants.get(index);\n    }\n"),
    ("                        membersStartRow = rowCount;\n                        rowCount += count;\n                        membersEndRow = rowCount;\n                        membersSectionRow = rowCount++;\n                        visibleChatParticipants.addAll(chatInfo.participants.participants);\n                        if (sortedUsers != null) {\n                            visibleSortedUsers.addAll(sortedUsers);\n                        }", "                        makuProjectInlineMembers();\n                        membersStartRow = rowCount;\n                        rowCount += visibleChatParticipants.size();\n                        membersEndRow = rowCount;\n                        membersSectionRow = rowCount++;"),
    ("                        membersStartRow = rowCount;\n                        rowCount += chatInfo.participants.participants.size();\n                        membersEndRow = rowCount;\n                        membersSectionRow = rowCount++;\n                        visibleChatParticipants.addAll(chatInfo.participants.participants);\n                        if (sortedUsers != null) {\n                            visibleSortedUsers.addAll(sortedUsers);\n                        }", "                        makuProjectInlineMembers();\n                        membersStartRow = rowCount;\n                        rowCount += visibleChatParticipants.size();\n                        membersEndRow = rowCount;\n                        membersSectionRow = rowCount++;"),
    ("                TLRPC.ChatParticipant participant;\n                if (!sortedUsers.isEmpty()) {\n                    participant = chatInfo.participants.participants.get(sortedUsers.get(position - membersStartRow));\n                } else {\n                    participant = chatInfo.participants.participants.get(position - membersStartRow);\n                }\n                onMemberClick(participant, false, view);", "                TLRPC.ChatParticipant participant = makuInlineMemberAt(position);\n                if (participant != null) onMemberClick(participant, false, view);"),
    ("                    final TLRPC.ChatParticipant participant;\n                    if (!sortedUsers.isEmpty()) {\n                        participant = visibleChatParticipants.get(sortedUsers.get(position - membersStartRow));\n                    } else {\n                        participant = visibleChatParticipants.get(position - membersStartRow);\n                    }\n                    return onMemberClick(participant, true, view);", "                    final TLRPC.ChatParticipant participant = makuInlineMemberAt(position);\n                    return participant != null && onMemberClick(participant, true, view);"),
    ("                    TLRPC.ChatParticipant part;\n                    try {\n                        if (!visibleSortedUsers.isEmpty()) {\n                            part = visibleChatParticipants.get(visibleSortedUsers.get(position - membersStartRow));\n                        } else {\n                            part = visibleChatParticipants.get(position - membersStartRow);\n                        }\n                    } catch (Exception e) {\n                        part = null;\n                        FileLog.e(e);\n                    }", "                    TLRPC.ChatParticipant part = makuInlineMemberAt(position);"),
    ("                    if (!sortedUsers.isEmpty()) {\n                        newItem = visibleChatParticipants.get(visibleSortedUsers.get(newItemPosition - membersStartRow));\n                    } else {\n                        newItem = visibleChatParticipants.get(newItemPosition - membersStartRow);\n                    }\n                    return oldItem.user_id == newItem.user_id;", "                    newItem = makuInlineMemberAt(newItemPosition);\n                    return newItem != null && oldItem.user_id == newItem.user_id;"),
]
HIDDEN_TYPING_REPLACEMENTS = [
    ("    private String getUserNameForTyping(TLRPC.User user) {\n        if (user == null) {", "    private String getUserNameForTyping(TLRPC.User user) {\n        if (org.telegram.makugram.MakuSettings.isMaskedUser(ApplicationLoader.applicationContext, currentAccount, user)) {\n            return org.telegram.makugram.MakuSettings.hiddenUserLabel();\n        }\n        if (user == null) {"),
    ("        LongSparseArray<LongSparseArray<Integer>> newTypes = new LongSparseArray<>();\n\n        for (HashMap.Entry<Long, ConcurrentHashMap<Integer, ArrayList<PrintingUser>>> dialogEntry : printingUsers.entrySet()) {", "        LongSparseArray<LongSparseArray<Integer>> newTypes = new LongSparseArray<>();\n        final long makuOwner = getUserConfig().getClientUserId();\n        final org.telegram.makugram.HiddenUsers makuFull = org.telegram.makugram.MakuSettings.activeHiddenUsers(ApplicationLoader.applicationContext, makuOwner, org.telegram.makugram.HiddenUsers.Mode.FULL);\n\n        for (HashMap.Entry<Long, ConcurrentHashMap<Integer, ArrayList<PrintingUser>>> dialogEntry : printingUsers.entrySet()) {"),
    ("                ArrayList<PrintingUser> arr = threadEntry.getValue();\n\n                LongSparseArray<CharSequence> newPrintingStrings = new LongSparseArray<>();\n                LongSparseArray<Integer> newPrintingStringsTypes = new LongSparseArray<>();\n                newStrings.put(key, newPrintingStrings);\n                newTypes.put(key, newPrintingStringsTypes);", "                ArrayList<PrintingUser> arr = threadEntry.getValue();\n                if (!isEncryptedChat && !makuFull.entries().isEmpty()) {\n                    arr = new ArrayList<>(arr);\n                    arr.removeIf(pu -> pu != null && org.telegram.makugram.MakuSettings.matchesHiddenPeer(makuFull, currentAccount, makuOwner, pu.userId));\n                }\n                if (arr.isEmpty()) continue;\n\n                LongSparseArray<CharSequence> newPrintingStrings = newStrings.get(key);\n                LongSparseArray<Integer> newPrintingStringsTypes = newTypes.get(key);\n                if (newPrintingStrings == null) {\n                    newPrintingStrings = new LongSparseArray<>();\n                    newPrintingStringsTypes = new LongSparseArray<>();\n                    newStrings.put(key, newPrintingStrings);\n                    newTypes.put(key, newPrintingStringsTypes);\n                }"),
]


# Port 019: refresh backed screens on return from settings.
HIDDEN_CHAT_RESUME = [("    @Override\n    public void onResume() {\n        super.onResume();\n        checkShowBlur(false);", "    private org.telegram.makugram.HiddenUsers.ViewState makuHiddenViewState;\n    private java.util.List<Object> makuHistoryFilterState;\n\n    @Override\n    public void onResume() {\n        super.onResume();\n        if (getContext() != null) {\n            org.telegram.makugram.HiddenUsers.ViewState next = org.telegram.makugram.MakuSettings.hiddenViewState(getContext(), currentAccount);\n            java.util.List<Object> nextHistory = org.telegram.makugram.MakuSettings.historyFilterState(getContext(), getUserConfig().getClientUserId());\n            if (!next.sameAs(makuHiddenViewState) || !nextHistory.equals(makuHistoryFilterState)) {\n                makuHiddenViewState = next;\n                makuHistoryFilterState = nextHistory;\n                if (chatAdapter != null && chatListView != null) chatAdapter.notifyDataSetChanged(false);\n            }\n        }\n        checkShowBlur(false);")]
HISTORY_BLOCK_REFRESH = [("        } else if (id == NotificationCenter.blockedUsersDidLoad) {\n            if (currentUser != null && !UserObject.isReplyUser(currentUser)) {", "        } else if (id == NotificationCenter.blockedUsersDidLoad) {\n            if (currentChat != null && chatAdapter != null && chatListView != null && getContext() != null\n                    && org.telegram.makugram.MakuSettings.hideMessagesFromBlocked(getContext(), getUserConfig().getClientUserId())) {\n                chatAdapter.notifyDataSetChanged(false);\n            }\n            if (currentUser != null && !UserObject.isReplyUser(currentUser)) {")]
HIDDEN_PROFILE_RESUME = [("    @Override\n    public void onResume() {\n        super.onResume();\n        if (sharedMediaLayout != null) {", "    private org.telegram.makugram.HiddenUsers.ViewState makuHiddenViewState;\n\n    @Override\n    public void onResume() {\n        super.onResume();\n        if (getContext() != null) {\n            org.telegram.makugram.HiddenUsers.ViewState next = org.telegram.makugram.MakuSettings.hiddenViewState(getContext(), currentAccount);\n            if (!next.sameAs(makuHiddenViewState)) {\n                makuHiddenViewState = next;\n                if (listAdapter != null) updateRowsIds();\n            }\n        }\n        if (sharedMediaLayout != null) {")]


# Port 019: standalone media mask and reversible shared-media search projection.
SHARED_MEDIA_BLOB = '4de53d83cd481a4a5d22533f3545ffec59a41441'
MEDIA_SEARCH_START = "    public class MediaSearchAdapter extends RecyclerListView.SelectionAdapter {"
MEDIA_SEARCH_END = "    private class GifAdapter extends RecyclerListView.SelectionAdapter {"
MEDIA_SEARCH_REPLACEMENTS = [
    ("        private ArrayList<MessageObject> searchResult = new ArrayList<>();", "        private ArrayList<MessageObject> searchResult = new ArrayList<>();\n        private ArrayList<MessageObject> makuRawLocal = new ArrayList<>();\n        private ArrayList<MessageObject> makuRawGlobal = new ArrayList<>();\n        private org.telegram.makugram.HiddenUsers.ViewState makuMediaState;\n\n        private void makuProjectMediaSearch() {\n            int account = profileActivity.getCurrentAccount();\n            long owner = profileActivity.getUserConfig().getClientUserId();\n            org.telegram.makugram.HiddenUsers hidden = org.telegram.makugram.MakuSettings.activeHiddenUsers(mContext, owner, org.telegram.makugram.HiddenUsers.Mode.FULL);\n            java.util.function.Predicate<MessageObject> show = message -> !org.telegram.makugram.MakuSettings.hideMediaSearchResult(hidden, account, owner, message);\n            searchResult = org.telegram.makugram.HiddenUsers.project(makuRawLocal, show);\n            globalSearch = org.telegram.makugram.HiddenUsers.project(makuRawGlobal, show);\n            makuMediaState = org.telegram.makugram.MakuSettings.hiddenViewState(mContext, account);\n        }\n\n        private void makuRefreshMediaSearch() {\n            if (makuRawLocal.isEmpty() && makuRawGlobal.isEmpty()) return;\n            org.telegram.makugram.HiddenUsers.ViewState next = org.telegram.makugram.MakuSettings.hiddenViewState(mContext, profileActivity.getCurrentAccount());\n            if (!next.sameAs(makuMediaState)) {\n                makuProjectMediaSearch();\n                notifyDataSetChanged();\n            }\n        }\n\n        private void makuClearMediaSearch() {\n            makuRawLocal.clear();\n            makuRawGlobal.clear();\n            searchResult.clear();\n            globalSearch.clear();\n        }"),
    ("                globalSearch.clear();\n                lastReqId = 0;", "                makuRawGlobal.clear();\n                globalSearch.clear();\n                lastReqId = 0;"),
    ("                            globalSearch = messageObjects;", "                            makuRawGlobal = new ArrayList<>(messageObjects);\n                            makuProjectMediaSearch();"),
    ("            if (!searchResult.isEmpty() || !globalSearch.isEmpty()) {\n                searchResult.clear();\n                globalSearch.clear();\n                notifyDataSetChanged();", "            if (!makuRawLocal.isEmpty() || !makuRawGlobal.isEmpty()) {\n                makuClearMediaSearch();\n                notifyDataSetChanged();"),
    ("                if (!searchResult.isEmpty() || !globalSearch.isEmpty() || searchesInProgress != 0) {\n                    searchResult.clear();\n                    globalSearch.clear();", "                if (!makuRawLocal.isEmpty() || !makuRawGlobal.isEmpty() || searchesInProgress != 0) {\n                    makuClearMediaSearch();"),
    ("                searchResult = documents;", "                makuRawLocal = new ArrayList<>(documents);\n                makuProjectMediaSearch();"),
]
MEDIA_SEARCH_RESUME = [
    ("    public void onResume() {\n        scrolling = true;", "    public void onResume() {\n        scrolling = true;\n        if (documentsSearchAdapter != null) documentsSearchAdapter.makuRefreshMediaSearch();\n        if (linksSearchAdapter != null) linksSearchAdapter.makuRefreshMediaSearch();\n        if (audioSearchAdapter != null) audioSearchAdapter.makuRefreshMediaSearch();"),
]
MASK_EXTERNAL_DRAW = [
    ("    public void drawMessageText(Canvas canvas) {", "    public void drawMessageText(Canvas canvas) {\n        if (makuContentConcealed()) return;"),
    ("    public void drawMessageText(Canvas canvas, ArrayList<MessageObject.TextLayoutBlock> textLayoutBlocks, boolean origin, float alpha, boolean drawOnlyText) {", "    public void drawMessageText(Canvas canvas, ArrayList<MessageObject.TextLayoutBlock> textLayoutBlocks, boolean origin, float alpha, boolean drawOnlyText) {\n        if (makuContentConcealed()) return;"),
    ("    public void drawMessageText(float textX, float textY, Canvas canvas, ArrayList<MessageObject.TextLayoutBlock> textLayoutBlocks, float rtlOffset, boolean origin, float alpha, boolean drawAllBlocks, boolean drawOnlyText, boolean caption, boolean explanation) {", "    public void drawMessageText(float textX, float textY, Canvas canvas, ArrayList<MessageObject.TextLayoutBlock> textLayoutBlocks, float rtlOffset, boolean origin, float alpha, boolean drawAllBlocks, boolean drawOnlyText, boolean caption, boolean explanation) {\n        if (makuContentConcealed()) return;"),
    ("    public void drawNamesLayout(Canvas canvas, float alpha) {", "    public void drawNamesLayout(Canvas canvas, float alpha) {\n        if (makuContentConcealed()) return;"),
    ("    public void drawCaptionLayout(Canvas canvas, boolean selectionOnly, float alpha) {", "    public void drawCaptionLayout(Canvas canvas, boolean selectionOnly, float alpha) {\n        if (makuContentConcealed()) return;"),
]

def patch_hidden_media_search(text):
    if text.count(MEDIA_SEARCH_START) != 1 or text.count(MEDIA_SEARCH_END) != 1:
        raise ValueError('Media search adapter boundary changed')
    start = text.index(MEDIA_SEARCH_START)
    end = text.index(MEDIA_SEARCH_END, start)
    section = patch_mask_surface(text[start:end], MEDIA_SEARCH_REPLACEMENTS)
    return patch_mask_surface(text[:start] + section + text[end:], MEDIA_SEARCH_RESUME)



# Port 019: ordinary user search and photo/video grid cover (not a filtered viewer).
PHOTO_GRID_BLOB = '3fce55bed48b83822554047732aeeec241b31667'
FULL_PEER_SEARCH = [
    ("    private boolean filter(Object obj) {\n        if (dialogsType != DialogsActivity.DIALOGS_TYPE_START_ATTACH_BOT) {", "    private boolean filter(Object obj) {\n        // Only ordinary messaging search, not forwarding, recipient selection or moderation.\n        if (dialogsType == DialogsActivity.DIALOGS_TYPE_DEFAULT && needMessagesSearch == 1\n                && obj instanceof TLRPC.User\n                && org.telegram.makugram.MakuSettings.isFullyHiddenUser(mContext, currentAccount, (TLRPC.User) obj)) {\n            return false;\n        }\n        if (dialogsType != DialogsActivity.DIALOGS_TYPE_START_ATTACH_BOT) {"),
    ("                if (!filter(result.get(i))) {\n                    result.remove(i);\n                    i--;\n                }", "                if (!filter(result.get(i))) {\n                    result.remove(i);\n                    names.remove(i);\n                    i--;\n                }"),
]
GALLERY_GRID_REPLACEMENTS = [
    ("                    final MessageObject messageObject = cell.getMessageObject();\n                    if (messageObject != null && messageObject.isSensitive()) {", "                    final MessageObject messageObject = cell.getMessageObject();\n                    if (cell.makuConsumeGalleryClick()) return;\n                    if (messageObject != null && messageObject.isSensitive()) {"),
    ("                        MessageObject messageObject = ((SharedPhotoVideoCell2) view).getMessageObject();\n                        if (messageObject != null) {\n                            return onItemLongClick(messageObject, view, mediaPage.selectedType);", "                        SharedPhotoVideoCell2 cell = (SharedPhotoVideoCell2) view;\n                        MessageObject messageObject = cell.getMessageObject();\n                        if (mediaPage.selectedType == TAB_PHOTOVIDEO && cell.makuGalleryCovered()) return false;\n                        if (messageObject != null) {\n                            return onItemLongClick(messageObject, view, mediaPage.selectedType);"),
    ("                int oldMessageId = cell.getMessageId();\n\n                int parentCount;", "                int oldMessageId = cell.getMessageId();\n                cell.setMakuGalleryEnabled(true);\n\n                int parentCount;"),
]
GALLERY_CELL_REPLACEMENTS = [
    ("    private void setMessageObject(MessageObject messageObject, int parentColumnsCount, boolean fullSize) {", "    private boolean makuGalleryEnabled;\n    private MessageObject makuGalleryRevealed;\n    private final Paint makuGalleryPaint = new Paint(Paint.ANTI_ALIAS_FLAG);\n\n    public void setMakuGalleryEnabled(boolean enabled) {\n        if (makuGalleryEnabled != enabled) makuGalleryRevealed = null;\n        makuGalleryEnabled = enabled;\n        invalidate();\n    }\n\n    private int makuGalleryMode() {\n        if (!makuGalleryEnabled || style == STYLE_CACHE || currentMessageObject == null || isStory) return 0;\n        return org.telegram.makugram.MakuSettings.galleryConcealment(getContext(), currentAccount, currentMessageObject);\n    }\n\n    public boolean makuGalleryCovered() {\n        int mode = makuGalleryMode();\n        return mode == 2 || (mode == 1 && makuGalleryRevealed != currentMessageObject);\n    }\n\n    /** First tap reveals only the local cover. Native sensitive/media checks still handle the next tap. */\n    public boolean makuConsumeGalleryClick() {\n        int mode = makuGalleryMode();\n        if (mode == 2) return true;\n        if (mode != 1 || makuGalleryRevealed == currentMessageObject) return false;\n        makuGalleryRevealed = currentMessageObject;\n        updateAccessibilityDescription();\n        invalidate();\n        return true;\n    }\n\n    private void setMessageObject(MessageObject messageObject, int parentColumnsCount, boolean fullSize) {\n        if (currentMessageObject != messageObject) makuGalleryRevealed = null;"),
    ("    private void drawImpl(Canvas canvas, boolean useFullSize, float sizeProgress, float receiverAlpha, float customsAlpha) {", "    private void drawImpl(Canvas canvas, boolean useFullSize, float sizeProgress, float receiverAlpha, float customsAlpha) {\n        if (makuGalleryCovered()) {\n            makuGalleryPaint.setColor(0xff777777);\n            canvas.drawRect(0, 0, getMeasuredWidth(), getMeasuredHeight(), makuGalleryPaint);\n            return;\n        }"),
    ("    private void updateAccessibilityDescription() {\n        try {", "    private void updateAccessibilityDescription() {\n        if (makuGalleryCovered()) {\n            setContentDescription(org.telegram.makugram.MakuSettings.hiddenContentLabel(makuGalleryMode() == 1));\n            return;\n        }\n        try {"),
    ("    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {\n        super.onInitializeAccessibilityNodeInfo(info);", "    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {\n        super.onInitializeAccessibilityNodeInfo(info);\n        if (makuGalleryCovered()) {\n            boolean reveal = makuGalleryMode() == 1;\n            info.setText(org.telegram.makugram.MakuSettings.hiddenContentLabel(reveal));\n            info.setContentDescription(org.telegram.makugram.MakuSettings.hiddenContentLabel(reveal));\n            info.setClickable(reveal);\n            info.setLongClickable(false);\n            if (!reveal) info.removeAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK);\n            else info.addAction(AccessibilityNodeInfo.ACTION_CLICK);\n            return;\n        }"),
    ("    protected void onDetachedFromWindow() {\n        super.onDetachedFromWindow();", "    protected void onDetachedFromWindow() {\n        makuGalleryRevealed = null;\n        super.onDetachedFromWindow();"),
    ("    public boolean onTouchEvent(MotionEvent event) {\n        if (canvasButton != null) {", "    public boolean onTouchEvent(MotionEvent event) {\n        if (makuGalleryCovered()) return super.onTouchEvent(event);\n        if (canvasButton != null) {"),
]


# Port 019: finite photo/video viewer projection. Only the ordinary gallery calls the opt-in path.
VIEWER_BLOB = '18e0115be58ef839b9006f11cf1fbc2d25399546'
GALLERY_VIEWER_REPLACEMENTS = [
    ("    private boolean opennedFromMedia;", "    private boolean opennedFromMedia;\n    private boolean makuNextGalleryProjection;\n    private boolean makuGalleryProjection;"),
    ("    public boolean openPhoto(final ArrayList<MessageObject> messages, final int index, long dialogId, long mergeDialogId, long topicId, final PhotoViewerProvider provider) {", "    /** Only the ordinary shared photo/video grid opts into this bounded local session. */\n    public boolean openMakuGallery(final ArrayList<MessageObject> messages, final int index, long dialogId, long mergeDialogId, long topicId, final PhotoViewerProvider provider) {\n        if (parentActivity == null || index < 0 || index >= messages.size()) return false;\n        MessageObject selected = messages.get(index);\n        if (org.telegram.makugram.MakuSettings.galleryConcealment(parentActivity, selected.currentAccount, selected) == 2) return false;\n        makuNextGalleryProjection = org.telegram.makugram.MakuSettings.hasActiveHiddenUsers(parentActivity, selected.currentAccount);\n        try {\n            return openPhoto(messages, index, dialogId, mergeDialogId, topicId, provider);\n        } finally {\n            makuNextGalleryProjection = false;\n        }\n    }\n\n    public boolean openPhoto(final ArrayList<MessageObject> messages, final int index, long dialogId, long mergeDialogId, long topicId, final PhotoViewerProvider provider) {"),
    ("        final PlaceProviderObject object = provider.getPlaceForPhoto(messageObject, fileLocation, index, true, false);", "        makuGalleryProjection = makuNextGalleryProjection;\n        final PlaceProviderObject object = provider.getPlaceForPhoto(messageObject, fileLocation, index, true, false);"),
    ("            for (int i = 0; i < messages.size(); ++i) {\n                final MessageObject msg = messages.get(i);\n                if (i == index || !msg.isHiddenSensitive()) {\n                    if (i == index) {\n                        index = imagesArr.size();\n                    }\n                    imagesArr.add(msg);\n                }\n            }", "            // The input index is immutable while computing the displayed selection.\n            org.telegram.makugram.HiddenUsers.IndexedProjection<MessageObject> projection =\n                    org.telegram.makugram.HiddenUsers.projectSelected(messages, index, msg ->\n                            !msg.isHiddenSensitive() && (!makuGalleryProjection ||\n                                    org.telegram.makugram.MakuSettings.galleryConcealment(parentActivity, msg.currentAccount, msg) == 0));\n            imagesArr.addAll(projection.items);\n            index = projection.selectedIndex;"),
    ("            setImageIndex(index);\n        } else if (photos != null) {", "            if (makuGalleryProjection) {\n                // A finite snapshot avoids unfiltered remote pages and raw count/index mismatches.\n                startOffset = 0;\n                totalImagesCount = imagesArr.size();\n                totalImagesCountMerge = 0;\n                needSearchImageInArr = false;\n                loadingMoreImages = false;\n                endReached[0] = endReached[1] = true;\n            }\n            setImageIndex(index);\n        } else if (photos != null) {"),
    ("    public void didReceivedNotification(int id, int account, Object... args) {\n        if (id == NotificationCenter.fileLoadFailed) {", "    public void didReceivedNotification(int id, int account, Object... args) {\n        if (makuGalleryProjection && (id == NotificationCenter.mediaCountDidLoad || id == NotificationCenter.mediaDidLoad)) return;\n        if (id == NotificationCenter.fileLoadFailed) {"),
]
GALLERY_VIEWER_ENTRY = [
    ("                    PhotoViewer.getInstance().openPhoto(sharedMediaData[selectedMode].messages, i, dialog_id, mergeDialogId, topicId, provider);", "                    PhotoViewer.getInstance().openMakuGallery(sharedMediaData[selectedMode].messages, i, dialog_id, mergeDialogId, topicId, provider);"),
]


# Port 019: grouped photo/video cells and parent drawing/interaction guards.
ALBUM_DRAW_REPLACEMENTS = [
    ("    public void drawTime(Canvas canvas, float alpha, boolean fromParent) {", "    public void drawTime(Canvas canvas, float alpha, boolean fromParent) {\n        if (makuContentConcealed()) return;"),
    ("    public void drawCommentLayout(Canvas canvas, float alpha) {", "    public void drawCommentLayout(Canvas canvas, float alpha) {\n        if (makuContentConcealed()) return;"),
    ("    public void drawReactionsLayout(Canvas canvas, float alpha, Integer only) {", "    public void drawReactionsLayout(Canvas canvas, float alpha, Integer only) {\n        if (makuContentConcealed()) return;"),
    ("    public void drawAnimatedEmojis(Canvas canvas, float alpha) {", "    public void drawAnimatedEmojis(Canvas canvas, float alpha) {\n        if (makuContentConcealed()) return;"),
    ("    public void drawAnimatedEmojiCaption(Canvas canvas, float alpha) {", "    public void drawAnimatedEmojiCaption(Canvas canvas, float alpha) {\n        if (makuContentConcealed()) return;"),
    ("    public void drawOverlays(Canvas canvas) {", "    public void drawOverlays(Canvas canvas) {\n        if (makuContentConcealed()) return;"),
    ("    public void drawRoundProgress(Canvas canvas) {", "    public void drawRoundProgress(Canvas canvas) {\n        if (makuContentConcealed()) return;"),
    ("    public void drawSideButton(Canvas canvas, boolean fromQuickShare) {", "    public void drawSideButton(Canvas canvas, boolean fromQuickShare) {\n        if (makuContentConcealed()) return;"),
]
ALBUM_PARENT_REPLACEMENTS = [
    ("        public boolean onItemClick(View view, int position, float x, float y) {\n            if (isTryingTextSelection() || hasTextSelection() || inPreviewMode || isInsideContainer) {", "        public boolean onItemClick(View view, int position, float x, float y) {\n            if (view instanceof ChatMessageCell && ((ChatMessageCell) view).makuIsCovered()) return false;\n            if (isTryingTextSelection() || hasTextSelection() || inPreviewMode || isInsideContainer) {"),
    ("        public void onItemClick(View view, int position, float x, float y) {\n            if (inPreviewMode) {", "        public void onItemClick(View view, int position, float x, float y) {\n            if (view instanceof ChatMessageCell && ((ChatMessageCell) view).makuIsCovered()) return;\n            if (inPreviewMode) {"),
    ("        public void didPressImage(ChatMessageCell cell, float x, float y, boolean fullPreview) {\n            MessageObject message = cell.getMessageObject();", "        public void didPressImage(ChatMessageCell cell, float x, float y, boolean fullPreview) {\n            if (cell.makuIsCovered()) return;\n            MessageObject message = cell.getMessageObject();"),
    ("        public void didPressOther(ChatMessageCell cell, float otherX, float otherY) {\n            MessageObject messageObject = cell.getMessageObject();", "        public void didPressOther(ChatMessageCell cell, float otherX, float otherY) {\n            if (cell.makuIsCovered()) return;\n            MessageObject messageObject = cell.getMessageObject();"),
]


# Port 019: normal chat photo/video viewer uses the bounded projection with chat context.
CHAT_VIEWER_ENTRY = [
    ("        if (message.isVideo()) {\n            sendSecretMessageRead(message, true);\n        }\n        // Mirrors PhotoViewer's streaming condition;", "        final boolean makuHistoryViewer = chatMode == MODE_DEFAULT && currentEncryptedChat == null\n                && !isFiltered() && !inPreviewMode && !isReport() && getContext() != null\n                && org.telegram.makugram.MakuSettings.ordinaryViewerMedia(message)\n                && org.telegram.makugram.MakuSettings.hasActiveHiddenUsers(getContext(), currentAccount);\n        if (makuHistoryViewer) {\n            int concealment = org.telegram.makugram.MakuSettings.galleryConcealment(getContext(), currentAccount, message);\n            if (concealment == 2 || (concealment == 1 && (cell == null || cell.makuIsCovered()))) return false;\n        }\n        if (message.isVideo()) {\n            sendSecretMessageRead(message, true);\n        }\n        // Mirrors PhotoViewer's streaming condition;"),
    ("            opened = PhotoViewer.getInstance().openPhoto(arrayList, arrayList.indexOf(message), dialog_id, 0, getTopicId(),photoViewerProvider);\n        } else {", "            opened = PhotoViewer.getInstance().openPhoto(arrayList, arrayList.indexOf(message), dialog_id, 0, getTopicId(),photoViewerProvider);\n        } else if (makuHistoryViewer) {\n            opened = PhotoViewer.getInstance().openMakuChatHistory(message, messages, ChatActivity.this, dialog_id, mergeDialogId, getTopicId(), photoViewerProvider);\n            if (!opened && startStream) getFileLoader().cancelLoadFile(message.getDocument());\n        } else {"),
]
CHAT_VIEWER_SESSION = [
    ("    public boolean openPhoto(final MessageObject messageObject, ChatActivity chatActivity, long dialogId, long mergeDialogId, long topicId, final PhotoViewerProvider provider) {", "    /** Loaded ordinary chat media only; retain native chat context and the selected object. */\n    public boolean openMakuChatHistory(MessageObject selected, ArrayList<MessageObject> history, ChatActivity chatActivity,\n                                      long dialogId, long mergeDialogId, long topicId, PhotoViewerProvider provider) {\n        if (parentActivity == null || chatActivity == null || !org.telegram.makugram.MakuSettings.ordinaryViewerMedia(selected)\n                || org.telegram.makugram.MakuSettings.galleryConcealment(parentActivity, selected.currentAccount, selected) == 2) return false;\n        ArrayList<MessageObject> snapshot = new ArrayList<>();\n        int selectedIndex = -1;\n        // Chat history is newest first; native viewer order is oldest first.\n        for (int i = history.size() - 1; i >= 0; i--) {\n            MessageObject candidate = history.get(i);\n            if (candidate == null || candidate.currentAccount != selected.currentAccount || candidate.getDialogId() != selected.getDialogId()) continue;\n            if (candidate.getId() == selected.getId()) {\n                if (selectedIndex < 0) {\n                    selectedIndex = snapshot.size();\n                    snapshot.add(selected);\n                }\n                continue;\n            }\n            if (!org.telegram.makugram.MakuSettings.ordinaryViewerMedia(candidate)\n                    || candidate.isHiddenSensitive()\n                    || candidate.messageOwner.noforwards\n                    || org.telegram.makugram.MakuSettings.galleryConcealment(parentActivity, candidate.currentAccount, candidate) != 0) continue;\n            snapshot.add(candidate);\n        }\n        if (selectedIndex < 0) {\n            snapshot.clear();\n            selectedIndex = 0;\n            snapshot.add(selected);\n        }\n        makuNextGalleryProjection = true;\n        try {\n            return openPhoto(selected, null, null, null, snapshot, null, null, selectedIndex, provider,\n                    chatActivity, dialogId, mergeDialogId, topicId, true, null, null);\n        } finally {\n            makuNextGalleryProjection = false;\n        }\n    }\n\n    public boolean openPhoto(final MessageObject messageObject, ChatActivity chatActivity, long dialogId, long mergeDialogId, long topicId, final PhotoViewerProvider provider) {"),
]

UNREAD_CONTROLLER_REPLACEMENTS = [
    ("    private final HashSet<Integer> unreadOnlyFilterIds = new HashSet<>();", "    private final HashSet<Integer> unreadOnlyFilterIds = new HashSet<>();\n    // MakuGram temporary main-list mode, separate from persisted native folder settings.\n    private boolean makuUnreadOnly;\n\n    public boolean isMakuUnreadOnly() {\n        return makuUnreadOnly;\n    }\n\n    public void clearMakuUnreadOnly() {\n        if (!makuUnreadOnly) return;\n        makuUnreadOnly = false;\n        sortDialogs(null);\n        getNotificationCenter().postNotificationName(NotificationCenter.dialogFiltersUnreadOnlyChanged, 0);\n    }\n\n    public void toggleMakuUnreadOnly() {\n        if (isAllChatsUnreadOnly()) {\n            makuUnreadOnly = false;\n            if (unreadOnlyFilterIds.remove(0)) saveUnreadOnlyFilters();\n        } else {\n            makuUnreadOnly = true;\n        }\n        sortDialogs(null);\n        getNotificationCenter().postNotificationName(NotificationCenter.dialogFiltersUnreadOnlyChanged, 0);\n    }"),
    ("        return canFilterBeUnreadOnly(filter) && unreadOnlyFilterIds.contains(filter.id);", "        return canFilterBeUnreadOnly(filter) && (unreadOnlyFilterIds.contains(filter.id) || (filter.id == 0 && makuUnreadOnly));"),
    ("        return dialogFilters.size() > 1 && unreadOnlyFilterIds.contains(0);", "        return makuUnreadOnly || (dialogFilters.size() > 1 && unreadOnlyFilterIds.contains(0));"),
    ("        if (filter == null || unreadOnly == unreadOnlyFilterIds.contains(filter.id)) {\n            return;\n        }\n        if (unreadOnly) {", "        if (filter == null) return;\n        boolean hadTemporary = filter.id == 0 && makuUnreadOnly;\n        if (hadTemporary) makuUnreadOnly = false;\n        if (!hadTemporary && unreadOnly == unreadOnlyFilterIds.contains(filter.id)) return;\n        if (unreadOnly) {"),
    ("        return filter != null && ((filter.flags & DIALOG_FILTER_FLAG_EXCLUDE_READ) != 0 || unreadOnlyFilterIds.contains(filter.id));", "        return filter != null && ((filter.flags & DIALOG_FILTER_FLAG_EXCLUDE_READ) != 0 || unreadOnlyFilterIds.contains(filter.id) || (filter.id == 0 && makuUnreadOnly));"),
    ("        dialogsUnreadOnly.clear();\n        keptReadDialogs.clear();", "        dialogsUnreadOnly.clear();\n        makuUnreadOnly = false;\n        keptReadDialogs.clear();"),
]
UNREAD_DIALOGS_BLOB = '6754bfedb6ce98ae66a251affe5abcde073e0b0d'
UNREAD_DIALOGS_REPLACEMENTS = [
    ("    private ActionBarMenuItem optionsItem;", "    private ActionBarMenuItem optionsItem;\n    private ActionBarMenuItem makuUnreadItem;\n\n    private boolean makuMainUnreadScope() {\n        return initialDialogsType == DIALOGS_TYPE_DEFAULT && !onlySelect && folderId == 0 && communityId == 0;\n    }\n\n    private boolean makuUnreadButtonEnabled() {\n        return makuMainUnreadScope() && getContext() != null\n                && org.telegram.makugram.MakuSettings.showUnreadFilterButton(getContext(), getUserConfig().getClientUserId());\n    }\n\n    private void updateMakuUnreadButton() {\n        if (makuUnreadItem == null) return;\n        boolean mainPage = viewPages != null && viewPages[0] != null && viewPages[0].dialogsType == DIALOGS_TYPE_DEFAULT;\n        boolean visible = makuUnreadButtonEnabled() && mainPage && !searching && !searchIsShowed\n                && (filterTabsView == null || !filterTabsView.isEditing());\n        makuUnreadItem.setVisibility(visible ? View.VISIBLE : View.GONE);\n        boolean active = getMessagesController().isAllChatsUnreadOnly();\n        makuUnreadItem.setIcon(active ? R.drawable.msg_discussion : R.drawable.msg_markunread);\n        makuUnreadItem.setContentDescription(LocaleController.getString(active ? R.string.FilterShowAllChats : R.string.FilterShowUnread));\n    }"),
    ("        searchItem = menu.addItem(0, R.drawable.outline_header_search).setIsSearchField(true, false);", "        makuUnreadItem = null;\n        if (makuMainUnreadScope()) {\n            makuUnreadItem = menu.addItem(19007, R.drawable.msg_markunread);\n            makuUnreadItem.setVisibility(View.GONE);\n            makuUnreadItem.setOnClickListener(v -> {\n                if (!makuUnreadButtonEnabled() || searching || searchIsShowed || viewPages == null\n                        || viewPages[0] == null || viewPages[0].dialogsType != DIALOGS_TYPE_DEFAULT\n                        || (filterTabsView != null && filterTabsView.isEditing())) return;\n                getMessagesController().toggleMakuUnreadOnly();\n                updateMakuUnreadButton();\n            });\n        }\n        searchItem = menu.addItem(0, R.drawable.outline_header_search).setIsSearchField(true, false);"),
    ("    private void updateUnreadOnlyBanner(int selectedType, boolean animated) {\n        if (filterTabsView == null", "    private void updateUnreadOnlyBanner(int selectedType, boolean animated) {\n        updateMakuUnreadButton();\n        if (filterTabsView == null"),
    ("        return filterTabsView != null && initialDialogsType == DIALOGS_TYPE_DEFAULT && !onlySelect && folderId == 0 && communityId == 0 && getMessagesController().isAllChatsUnreadOnly();", "        return makuMainUnreadScope() && (filterTabsView != null || getMessagesController().isMakuUnreadOnly()) && getMessagesController().isAllChatsUnreadOnly();"),
    ("        searchIsShowed = show;\n        glassEngine.invalidate();", "        searchIsShowed = show;\n        updateMakuUnreadButton();\n        glassEngine.invalidate();"),
    ("    public void onResume() {\n        super.onResume();\n        listViewTick();", "    public void onResume() {\n        super.onResume();\n        if (makuMainUnreadScope() && !makuUnreadButtonEnabled()) getMessagesController().clearMakuUnreadOnly();\n        updateMakuUnreadButton();\n        listViewTick();"),
    ("    private void showDoneItem(boolean show) {", "    private void showDoneItem(boolean show) {\n        updateMakuUnreadButton();"),
]


def main():
    if len(sys.argv) != 2: raise SystemExit('Usage: apply_overlay.py CHECKOUT')
    checkout = pathlib.Path(sys.argv[1]).resolve()
    head = subprocess.check_output(['git', '-C', str(checkout), 'rev-parse', 'HEAD'], text=True).strip()
    if head != BASE: raise SystemExit('Unsupported upstream revision: ' + head)
    path = checkout / JAVA / 'ui/SettingsActivity.java'
    dest = checkout / JAVA / 'makugram'
    if dest.exists(): raise SystemExit('Overlay already exists; use a new clean checkout')
    raw = path.read_bytes()
    blob = hashlib.sha1(f'blob {len(raw)}\0'.encode('ascii') + raw).hexdigest()
    if blob != '58639adf6146a6918c05a362f6baeb18bd579944':
        raise SystemExit('SettingsActivity.java differs from inspected upstream blob; refusing patch')
    source = raw.decode('utf-8')
    patched = patch_settings(source)
    profile = checkout / JAVA / 'ui/ProfileActivity.java'
    profile_raw = profile.read_bytes()
    profile_blob = hashlib.sha1(f'blob {len(profile_raw)}\0'.encode('ascii') + profile_raw).hexdigest()
    if profile_blob != PROFILE_BLOB:
        raise SystemExit('ProfileActivity.java differs from inspected upstream blob; refusing patch')
    profile_patched = patch_mask_surface(patch_mask_surface(patch_profile(profile_raw.decode('utf-8')), FULL_MEMBER_REPLACEMENTS), HIDDEN_PROFILE_RESUME)
    search = checkout / JAVA / 'ui/Adapters/DialogsSearchAdapter.java'
    search_raw = search.read_bytes()
    search_blob = hashlib.sha1(f'blob {len(search_raw)}\0'.encode('ascii') + search_raw).hexdigest()
    if search_blob != SEARCH_BLOB:
        raise SystemExit('DialogsSearchAdapter.java differs from inspected upstream blob; refusing patch')
    search_patched = patch_mask_surface(patch_search(search_raw.decode('utf-8')), FULL_PEER_SEARCH)
    clock = checkout / JAVA / 'ui/Cells/ChatMessageCell.java'
    clock_raw = clock.read_bytes()
    clock_blob = hashlib.sha1(f'blob {len(clock_raw)}\0'.encode('ascii') + clock_raw).hexdigest()
    if clock_blob != CLOCK_BLOB:
        raise SystemExit('ChatMessageCell.java differs from inspected upstream blob; refusing patch')
    clock_patched = patch_mask_surface(patch_clock(clock_raw.decode('utf-8')), MASK_CONTENT_CHAT)
    clock_patched = patch_mask_surface(clock_patched, FULL_REPLY_REPLACEMENTS)
    clock_patched = patch_mask_surface(clock_patched, MASK_EXTERNAL_DRAW + ALBUM_DRAW_REPLACEMENTS)
    compact_cell, compact_cell_source = checked_compact(checkout, 'ui/Cells/DialogCell.java', COMPACT_CELL_BLOB, COMPACT_CELL_REPLACEMENTS)
    compact_adapter, compact_adapter_source = checked_compact(checkout, 'ui/Adapters/DialogsAdapter.java', COMPACT_ADAPTER_BLOB, COMPACT_ADAPTER_REPLACEMENTS)
    reaction = checkout / JAVA / 'ui/Components/Reactions/ReactionsEffectOverlay.java'
    reaction_raw = reaction.read_bytes()
    reaction_blob = hashlib.sha1(f'blob {len(reaction_raw)}\0'.encode('ascii') + reaction_raw).hexdigest()
    if reaction_blob != REACTION_BLOB:
        raise SystemExit('ReactionsEffectOverlay.java differs from inspected upstream blob; refusing patch')
    reaction_patched = patch_reaction_effects(reaction_raw.decode('utf-8'))
    compact_adapter_source = patch_hidden_dialog_list(compact_adapter_source)
    notifications = checkout / JAVA / 'messenger/NotificationsController.java'
    notification_raw = notifications.read_bytes()
    notification_blob = hashlib.sha1(f'blob {len(notification_raw)}\0'.encode('ascii') + notification_raw).hexdigest()
    if notification_blob != NOTIFICATIONS_BLOB:
        raise SystemExit('NotificationsController.java differs from inspected upstream blob; refusing patch')
    notification_patched = patch_hidden_notifications(notification_raw.decode('utf-8'))
    compact_cell_source = patch_mask_surface(compact_cell_source, MASK_DIALOG_REPLACEMENTS)
    compact_cell_source = patch_mask_surface(compact_cell_source, MASK_CONTENT_PREVIEW)
    mask_search, mask_search_source = checked_mask_surface(checkout, 'ui/Cells/ProfileSearchCell.java', MASK_SEARCH_BLOB, MASK_SEARCH_REPLACEMENTS)
    mask_avatar, mask_avatar_source = checked_mask_surface(checkout, 'ui/Components/AvatarDrawable.java', MASK_AVATAR_BLOB, MASK_AVATAR_REPLACEMENTS)
    history, history_source = checked_mask_surface(checkout, 'ui/ChatActivity.java', HISTORY_BLOB, FULL_HISTORY_REPLACEMENTS + HIDDEN_CHAT_RESUME + HISTORY_BLOCK_REFRESH + ALBUM_PARENT_REPLACEMENTS + CHAT_VIEWER_ENTRY)
    typing, typing_source = checked_mask_surface(checkout, 'messenger/MessagesController.java', TYPING_BLOB, HIDDEN_TYPING_REPLACEMENTS + UNREAD_CONTROLLER_REPLACEMENTS)
    shared_media = checkout / JAVA / 'ui/Components/SharedMediaLayout.java'
    shared_media_raw = shared_media.read_bytes()
    shared_media_blob = hashlib.sha1(f'blob {len(shared_media_raw)}\0'.encode('ascii') + shared_media_raw).hexdigest()
    if shared_media_blob != SHARED_MEDIA_BLOB:
        raise ValueError('SharedMediaLayout.java differs from inspected upstream blob')
    shared_media_source = patch_mask_surface(patch_hidden_media_search(shared_media_raw.decode('utf-8')), GALLERY_GRID_REPLACEMENTS + GALLERY_VIEWER_ENTRY)
    gallery_viewer, gallery_viewer_source = checked_mask_surface(checkout, 'ui/PhotoViewer.java', VIEWER_BLOB, GALLERY_VIEWER_REPLACEMENTS + CHAT_VIEWER_SESSION)
    gallery_cell, gallery_source = checked_mask_surface(checkout, 'ui/Cells/SharedPhotoVideoCell2.java', PHOTO_GRID_BLOB, GALLERY_CELL_REPLACEMENTS)
    unread_dialogs, unread_dialogs_source = checked_mask_surface(checkout, 'ui/DialogsActivity.java', UNREAD_DIALOGS_BLOB, UNREAD_DIALOGS_REPLACEMENTS)
    icon_files = desktop_icons(checkout)
    shutil.copytree(ROOT / 'src/org/telegram/makugram', dest)
    for target, raw in icon_files:
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(raw)
    mask_search.write_text(mask_search_source, encoding='utf-8')
    mask_avatar.write_text(mask_avatar_source, encoding='utf-8')
    gallery_viewer.write_text(gallery_viewer_source, encoding='utf-8')
    gallery_cell.write_text(gallery_source, encoding='utf-8')
    shared_media.write_text(shared_media_source, encoding='utf-8')
    unread_dialogs.write_text(unread_dialogs_source, encoding='utf-8')
    typing.write_text(typing_source, encoding='utf-8')
    history.write_text(history_source, encoding='utf-8')
    notifications.write_text(notification_patched, encoding='utf-8')
    reaction.write_text(reaction_patched, encoding='utf-8')
    compact_cell.write_text(compact_cell_source, encoding='utf-8')
    compact_adapter.write_text(compact_adapter_source, encoding='utf-8')
    clock.write_text(clock_patched, encoding='utf-8')
    search.write_text(search_patched, encoding='utf-8')
    profile.write_text(profile_patched, encoding='utf-8')
    path.write_text(patched, encoding='utf-8')
    print('Applied MakuGram settings row, account-scoped settings and settings header phone hiding, and copy peer ID in profile menu')

if __name__ == '__main__': main()
