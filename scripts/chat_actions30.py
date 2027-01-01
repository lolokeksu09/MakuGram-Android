# SPDX-License-Identifier: GPL-3.0-only
"""Chat tools in existing menus. Only user-selected gestures replace native actions."""
from features120 import JAVA, once

TOOLS = 'org.telegram.ventrygram.VentryChatActions'
METHODS = '''    private final org.telegram.ventrygram.VentryEdits ventryEdits = new org.telegram.ventrygram.VentryEdits();

    private final org.telegram.ventrygram.VentryInline ventryInline = new org.telegram.ventrygram.VentryInline();

    private boolean ventryToolsAvailable(MessageObject message) {
        return chatMode == MODE_DEFAULT && !isInScheduleMode() && !isSecretChat()
                && !isInPreviewMode() && !isReport() && !isFiltered() && !isThreadChat()
                && !searching && actionBar != null && !actionBar.isActionModeShowed()
                && !isPaused() && getParentActivity() != null
                && currentAccount == UserConfig.selectedAccount
                && (message == null || (message.messageOwner != null && !isPeerNoForwards()
                    && messagesDict[0].get(message.getId()) == message
                    && !makuRejectAlbum(message, getValidGroupedMessage(message))))
                && WORK.canUse(this, message);
    }

    private boolean ventryCanInsert() {
        return canSendMessage() && chatActivityEnterView != null
                && !chatActivityEnterView.isRecordingAudioVideo() && !chatActivityEnterView.isRecordLocked()
                && !chatActivityEnterView.hasAudioToSend()
                && !chatActivityEnterView.isEditingMessage() && chatActivityEnterView.getEditField() != null
                && chatActivityEnterView.getEditField().isShown() && chatActivityEnterView.getEditField().isEnabled();
    }

    private void ventryOpenTools(MessageObject message, int action) {
        if (!ventryToolsAvailable(message)) return;
        final long dialog = dialog_id, owner = getUserConfig().getClientUserId();
        final int originalId = message == null ? 0 : message.getId();
        WORK.open(this, message, action, new WORK.Bridge() {
            @Override public org.telegram.ventrygram.VentryEdits edits() { return ventryEdits; }
            @Override public org.telegram.ventrygram.VentryInline inline() { return ventryInline; }
            @Override public androidx.recyclerview.widget.RecyclerView list() { return chatListView; }
            @Override public int[] recentIds(int limit) {
                if (!ready() || limit <= 0) return new int[0];
                // Telegram indexes each loaded message once. Start at the highest server ID.
                int count = messagesDict[0].size();
                int[] ids = new int[Math.min(limit, count)];
                for (int i = 0; i < ids.length; ++i) ids[i] = messagesDict[0].keyAt(count - 1 - i);
                return ids;
            }
            @Override public MessageObject loaded(int id) {
                MessageObject m = id > 0 ? messagesDict[0].get(id) : null;
                return m != null && m.messageOwner != null && m.getId() == id
                        && !makuRejectAlbum(m, getValidGroupedMessage(m)) ? m : null;
            }
            @Override public boolean isPeerNoForwards() { return ChatActivity.this.isPeerNoForwards(); }
            @Override public boolean ready() {
                return dialog_id == dialog && getUserConfig().getClientUserId() == owner
                        && (message == null || message.getId() == originalId)
                        && ventryToolsAvailable(message);
            }
            @Override public boolean writable() {
                return ready() && ventryCanInsert();
            }
            @Override public void insert(String text) {
                if (!writable()) return;
                // Do not replace spans or selections in an existing draft. Never call sendMessage.
                final int end = chatActivityEnterView.getEditField().length();
                chatActivityEnterView.replaceWithText(end, 0, end == 0 ? text : " " + text, false);
            }
            @Override public void translate(String language, String text) {
                if (ready()) TranslateAlert2.showAlert(getContext(), ChatActivity.this, currentAccount,
                        "und", language, text, null, false, null, null);
            }
            @Override public void recolor() {
                if (!ready() || themeDelegate == null || parentThemeDelegate != null) return;
                themeDelegate.ventryPreset = WORK.theme(currentAccount, dialog_id);
                themeDelegate.updateCompactResources();
                if (chatAdapter != null) chatAdapter.notifyDataSetChanged(false);
                updateVisibleRows();
                if (fragmentView != null) fragmentView.invalidate();
            }
        });
    }

'''.replace('WORK', TOOLS)


def chat(source):
    if any(str(i) in source for i in range(21831, 21840)) or 'ventryOpenTools' in source:
        raise ValueError('Chat action ID already in use')
    anchor = '    private void processSelectedOption(int option) {'
    source = once(source, anchor, METHODS + anchor)
    # Capture previous text before Telegram replaces the object in messagesDict.
    mark = '            addToPolls(messageObject, old);'
    source = once(source, mark, """            if (loadIndex == 0 && old != null) ventryInline.remove(old.getId());
            if (loadIndex == 0) ventryEdits.replace(this, old, messageObject,
                    chatMode == MODE_DEFAULT && !isInScheduleMode() && !isSecretChat() && !isInPreviewMode()
                            && !isReport() && !isFiltered() && !isThreadChat());
""" + mark)
    mark = '            ArrayList<Integer> markAsDeletedMessages = (ArrayList<Integer>) args[0];\n            long channelId = (Long) args[1];'
    # Match ChatActivity.processDeletedMessages for messagesDict[0]. A channel's
    # migrated history (channelId == 0) uses messagesDict[1] and can reuse IDs.
    source = once(source, mark, mark + '''
            if (ChatObject.isChannel(currentChat) ? channelId == -dialog_id : channelId == 0) {
                ventryEdits.removed(markAsDeletedMessages);
                ventryInline.removed(markAsDeletedMessages);
            }''')
    mark = '        } else if (id == NotificationCenter.removeAllMessagesFromDialog) {'
    source = once(source, mark, mark + '\n            if ((Long) args[0] == dialog_id) { ventryEdits.clear(); ventryInline.clear(); }')
    # Switching whole-chat translation invalidates pending and displayed single-message translations.
    mark = '''        } else if (id == NotificationCenter.dialogTranslate) {
            final long dialogId = (long) args[0];
            if (getDialogId() != dialogId) {
                return;
            }'''
    source = once(source, mark, mark + '\n            ventryInline.clear();')
    for name in ('onPause()', 'onFragmentDestroy()'):
        mark = '    public void ' + name + ' {'
        source = once(source, mark, mark + '\n        ventryEdits.clear();\n        ventryInline.clear();')
    header = '                } else if (id == 21812 || id == 21813) {'
    source = once(source, header, '''                } else if (id == 21831) {
                    ventryOpenTools(null, 0);
''' + header)
    anchor = '                boolean makuRuMedia = "ru".equals(LocaleController.getInstance().getCurrentLocale().getLanguage());'
    source = once(source, anchor, anchor + '''
                if (!isThreadChat() && !isReport() && !isFiltered() && WORK.canUse(ChatActivity.this, null)) {
                    headerItem.lazilyAddSubItem(21831, R.drawable.ventry_glyph,
                            makuRuMedia ? "Инструменты чата" : "Chat tools");
                }'''.replace('WORK', TOOLS))
    context = '        if (showWelcomeMessageRevertOption(primaryMessage)) {'
    source = once(source, context, '''        if (!options.isEmpty() && options.size() == icons.size() && options.size() == items.size()
                && !noforwardsOrPaidMedia && message != null && message == selectedObject && ventryToolsAvailable(message)) {
            int command = WORK.shortcut(currentAccount);
            if (command > 0) {
                items.add(WORK.shortcutLabel(command));
                icons.add(R.drawable.ventry_glyph);
                options.add(21832 + command);
            }
            items.add("ru".equals(LocaleController.getInstance().getCurrentLocale().getLanguage())
                    ? "Инструменты чата" : "Chat tools");
            icons.add(R.drawable.ventry_glyph);
            options.add(21832);
        }
'''.replace('WORK', TOOLS) + context)
    anchor = '            case 19122: {'
    source = once(source, anchor, '''            case 21833: case 21834: case 21835: case 21836: case 21837: case 21838: case 21839: {
                ventryOpenTools(selectedObject, 10 + option - 21832);
                break;
            }
            case 21832: {
                ventryOpenTools(selectedObject, 0);
                break;
            }
''' + anchor)
    # A configured double tap must not leak into Telegram's default reaction handler.
    guard = '            if (view instanceof ChatMessageCell && ((ChatMessageCell) view).isWidgetPress()) return false;'
    source = once(source, guard, guard + '''
            if (WORK.gesture(currentAccount, true) != 0) {
                if (!(view instanceof ChatMessageCell)) return false;
                MessageObject target = ((ChatMessageCell) view).getPrimaryMessageObject();
                return target != null && ventryToolsAvailable(target);
            }'''.replace('WORK', TOOLS))
    anchor = '        public void onDoubleTap(View view, int position, float x, float y) {'
    source = once(source, anchor, anchor + '''
            int ventryTap = WORK.gesture(currentAccount, true);
            if (ventryTap != 0) {
                if (view instanceof ChatMessageCell) {
                    MessageObject target = ((ChatMessageCell) view).getPrimaryMessageObject();
                    if (target != null) ventryOpenTools(target, ventryTap);
                }
                return;
            }'''.replace('WORK', TOOLS))
    # Intercept the accepted gesture before either Telegram branch (reply or quote).
    swipe = '''                        final boolean allowReplyOnOpenTopic = canSendMessageToTopic(message);
                        if ('''
    source = once(source, swipe, '''                        final boolean allowReplyOnOpenTopic = canSendMessageToTopic(message);
                        int ventrySwipe = WORK.gesture(currentAccount, false);
                        if (ventrySwipe != 0 && message != null && ventryToolsAvailable(message)) {
                            ventryOpenTools(message, ventrySwipe);
                        } else if ('''.replace('WORK', TOOLS))
    # Local bubble colors need this dialog's own paints. Keep the existing native theme
    # picker, wallpaper, animation colors and server-side dialog theme intact.
    own = '            final boolean own = isCompactMode() && !SharedConfig.compactMode;'
    source = once(source, own, '            final boolean own = ventryPreset != 0 || (isCompactMode() && !SharedConfig.compactMode);')
    anchor = '        ThemeDelegate() {'
    source = once(source, anchor, '''        private int ventryPreset;

''' + anchor + '''
            ventryPreset = WORK.theme(currentAccount, dialog_id);'''.replace('WORK', TOOLS))
    own = '            if (ownCompactResources) {'
    source = once(source, own, '''            if (ventryPreset != 0 && chatTheme == null) {
                return WORK.paint(ventryPreset, key, Theme.getColor(key), isDark());
            }
'''.replace('WORK', TOOLS) + own)
    current = '        public int getCurrentColor(int key, boolean ignoreAnimation) {'
    return once(source, current, current + '''
            if (ventryPreset != 0 && chatTheme == null && (ignoreAnimation || animatingColors == null)) {
                return WORK.paint(ventryPreset, key, Theme.getColor(key), isDark());
            }'''.replace('WORK', TOOLS))


def controller(source):
    anchor = '                org.telegram.ventrygram.RecentReads.forgetDeleted(currentAccount, ((Number)args[1]).longValue(), (java.util.List<?>)args[0]);'
    source = once(source, anchor, anchor + '\n' + anchor.replace('org.telegram.ventrygram.RecentReads', TOOLS))
    anchor = '        org.telegram.ventrygram.RecentReads.clear(logoutOwner);'
    return once(source, anchor, anchor + '\n        ' + TOOLS + '.logout(logoutOwner);')


def apply(root):
    c = root / JAVA / 'ui/ChatActivity.java'
    m = root / JAVA / 'messenger/MessagesController.java'
    chat_source = chat(c.read_text(encoding="utf-8"))
    controller_source = controller(m.read_text(encoding="utf-8"))
    c.write_text(chat_source, encoding="utf-8")
    m.write_text(controller_source, encoding="utf-8")
