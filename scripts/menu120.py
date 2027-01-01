"""Keep native controls and listeners when folding message actions into the swipe-back menu."""
from features120 import JAVA, once

FLAGS = 'if (isReactionsViewAvailable || showMessageSeen || showSponsorInfo) {'
FOLD = '''final java.util.HashSet<Integer> makuFolded = new java.util.HashSet<>();
            if (chatMode == MODE_DEFAULT && !suggestEdit && selectedObject != null && !selectedObject.isSponsored()) {
                for (Integer idToFold : options) {
                    if (idToFold != null && org.telegram.ventrygram.Port120.flag(currentAccount,"menuHide"+idToFold,false))
                        makuFolded.add(idToFold);
                }
                if (optionsView == null && !isEphemeral && currentEncryptedChat == null) {
                    org.telegram.ventrygram.VentryPriority.promote(currentAccount, options, items, icons, makuFolded);
                }
            }
            if (!makuFolded.isEmpty() || isReactionsViewAvailable || showMessageSeen || showSponsorInfo) {'''

ROW = '''                    popupLayout.addView(cell);
                    final int i = a;'''
HIDDEN = '''                    if (makuFolded.contains(option) && popupLayout.getSwipeBack() != null) {
                        makuOtherActions.addView(cell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
                    } else {
                        popupLayout.addView(cell);
                    }
                    final int i = a;'''
AFTER = '                if (selectedObject != null && selectedObject.messageOwner != null && selectedObject.messageOwner.video_processing_pending) {\n                    popupLayout.addView('
PANEL = '''                if (makuOtherActions.getChildCount() != 0) {
                    ActionBarMenuSubItem makuBack = new ActionBarMenuSubItem(getParentActivity(),true,false,themeDelegate);
                    makuBack.setTextAndIcon(getString(R.string.Back),R.drawable.msg_arrow_back);
                    makuBack.setOnClickListener(v1 -> popupLayout.getSwipeBack().closeForeground());
                    makuOtherActions.addView(makuBack,0,LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
                    android.widget.ScrollView makuScroll = new android.widget.ScrollView(getParentActivity());
                    makuScroll.addView(makuOtherActions);
                    makuScroll.setLayoutParams(new FrameLayout.LayoutParams(dp(240),
                            Math.min(dp(52)*makuOtherActions.getChildCount(), AndroidUtilities.displaySize.y/2)));
                    final int makuPage = popupLayout.addViewToSwipeBack(makuScroll);
                    ActionBarMenuSubItem makuOpen = new ActionBarMenuSubItem(getParentActivity(),false,true,themeDelegate);
                    makuOpen.setTextAndIcon("ru".equals(LocaleController.getInstance().getCurrentLocale().getLanguage())
                            ? "Скрытые действия" : "Hidden actions", R.drawable.ic_ab_other);
                    makuOpen.setOnClickListener(v1 -> popupLayout.getSwipeBack().openForeground(makuPage));
                    popupLayout.addView(makuOpen);
                    if (scrimPopupWindowItems.length > 0 && (scrimPopupWindowItems[0] == null
                            || scrimPopupWindowItems[0].getParent() == makuOtherActions)) scrimPopupWindowItems[0] = makuOpen;
                }
'''
SELECTION = '''                    if (tagSelector != null) hideTagSelector();
                }
            }
        }
        updateSelectedMessageReactions();'''
SELECTION_ITEMS = ('copy','share','delete','save','star','edit')


def menu(s):
    s = once(s, FLAGS, FOLD)
    a='scrimPopupWindowItems = new ActionBarMenuSubItem[items.size()];'
    s=once(s,a,a+'''
                final ActionBarMenuSubItem[] makuPopupItems = scrimPopupWindowItems;
                final LinearLayout makuOtherActions = new LinearLayout(getParentActivity());
                makuOtherActions.setOrientation(LinearLayout.VERTICAL);''')
    s=once(s, ROW, HIDDEN)
    s=once(s, AFTER, PANEL+AFTER)
    s=once(s, 'int order = 6;', '''final boolean makuFormatting = org.telegram.ventrygram.Port120.flag(UserConfig.selectedAccount,"promoteFormattingMenu",false);
        int order = makuFormatting ? Menu.NONE : 6;''')
    # Keep Android's category intact. Start at the first public ordering value
    # and let the platform decide how many buttons fit in the text toolbar.
    a='menu.add(R.id.menu_groupbolditalic, R.id.menu_regular, order++, LocaleController.getString(R.string.Regular));'
    s=once(s,a,a+'''
        if (makuFormatting) {
            for (int mi=0; mi<menu.size(); mi++) {
                android.view.MenuItem m=menu.getItem(mi);
                if (m != null && m.getGroupId()==R.id.menu_groupbolditalic) m.setShowAsAction(android.view.MenuItem.SHOW_AS_ACTION_IF_ROOM);
            }
        }''')
    supplement=''.join('                if ('+x+'Item != null && org.telegram.ventrygram.Port120.flag(currentAccount,"hideSelection'+x.title()+'",false)) '+x+'Item.setVisibility(View.GONE);\n' for x in SELECTION_ITEMS)
    return once(s, SELECTION, SELECTION.replace('            }\n        }\n        updateSelectedMessageReactions();',supplement+'            }\n        }\n        updateSelectedMessageReactions();'))


def currency(s):
    s=once(s,'private org.telegram.ventrygram.CurrencyDialogs makuCurrencyDialogs;', '''private org.telegram.ventrygram.CurrencyDialogs makuCurrencyDialogs;
    private int makuCurrencyMessageId;''')
    s=once(s,'makuCurrencyDialogs = null;', 'makuCurrencyDialogs = null;\n        makuCurrencyMessageId = 0;')
    s=once(s,'makuCurrencyDialogs = dialogs;', 'makuCurrencyDialogs = dialogs;\n        makuCurrencyMessageId = sourceId;')
    a='            MessageObject pinnedOld = pinnedMessageObjects.get(messageObject.getId());'
    s=once(s,a,'''            if (loadIndex == 0 && messageObject != null && messageObject.getId() > 0) {
                if (makuCurrencyDialogs != null && makuCurrencyMessageId == messageObject.getId()) makuDismissCurrency();
                if (messageObject.setMakuCurrencyLinksEnabled(false)) messageObject.forceUpdate = true;
            }
''' + a)
    a='            boolean currency = org.telegram.ventrygram.VentrySettings.currencyConverter(getContext(), getUserConfig().getClientUserId());'
    return once(s,a,a+'''
            if (currency && chatListView != null && chatAdapter != null) {
                // Invalidate only attached amount rows. A new layout binds spans
                // to the current object, leaving every previous callback stale.
                boolean makuRebind = false;
                for (int i=0; i<chatListView.getChildCount(); ++i) {
                    View row=chatListView.getChildAt(i);
                    if (!(row instanceof ChatMessageCell)) continue;
                    MessageObject msg=((ChatMessageCell)row).getMessageObject();
                    if (msg!=null && msg.getDialogId()==dialog_id && msg.setMakuCurrencyLinksEnabled(false)) {
                        msg.forceUpdate = true;
                        makuRebind = true;
                    }
                }
                if (makuRebind) makuCurrencyViewState = null;
            }''')


TEXT_ITEMS = ('undo', 'redo', 'cut', 'copy', 'paste', 'pasteAsPlainText', 'selectAll')
FORMATS = ('quote', 'spoiler', 'bold', 'italic', 'mono', 'strike', 'underline', 'link', 'date', 'regular')
DIALOG_ITEMS = (('read', 'Read'), ('clear', 'ListClear'), ('block', 'Block'), ('addToFolder', 'Folder'))
MENU_FLAG = 'org.telegram.ventrygram.Port120.flag(currentAccount,"hideMenu%s",false)'


def extra_actions(s):
    anchor = '                    if (' + MENU_FLAG % 'Delete' + ') headerItem.hideSubItem(delete_chat);'
    rows = [anchor]
    for key, action in [('Boost', 'boost_group'), ('Direct', 'open_direct')]:
        rows.append('                    if (' + MENU_FLAG % key + ') headerItem.hideSubItem(' + action + ');')
    s = once(s, anchor, '\n'.join(rows))

    # Do not remove platform items. Android still queries the Copy id to resolve
    # whether the user has selected text and may install formatting actions.
    anchor = '    public boolean extendActionMode(Menu menu) {'
    rows = [anchor]
    for item in TEXT_ITEMS:
        key = 'paste' if item == 'pasteAsPlainText' else item
        rows.append(f'''        if (org.telegram.ventrygram.Port120.flag(currentAccount,"format_{key}",false)) {{
            android.view.MenuItem makuItem = menu.findItem(android.R.id.{item});
            if (makuItem != null) makuItem.setVisible(false);
        }}''')
    s = once(s, anchor, '\n'.join(rows))

    # The attachment/editor ItemOptions adapter creates views in add(). Hiding
    # items afterwards does not work there. Bold is no longer a reliable marker
    # that the menu has already been populated.
    marker = '''        if (menu.findItem(R.id.menu_bold) != null) {
            return;
        }'''
    ids = ', '.join('R.id.menu_' + action for action in FORMATS)
    s = once(s, marker, '''        for (int makuId : new int[]{''' + ids + '''}) {
            if (menu.findItem(makuId) != null) return;
        }''')
    for action in FORMATS:
        anchor = 'menu.add(R.id.menu_groupbolditalic, R.id.menu_' + action + ', order++,'
        s = once(s, anchor, 'if (!org.telegram.ventrygram.Port120.flag(UserConfig.selectedAccount,"format_' + action + '",false)) ' + anchor)
    return s


def dialog_actions(s):
    anchor = '        }\n    }\n\n    private boolean validateSlowModeDialog(long dialogId) {'
    rows = []
    for item, key in DIALOG_ITEMS:
        rows.append('        if (' + item + 'Item != null && ' + MENU_FLAG % key + ') ' + item + 'Item.setVisibility(View.GONE);')
    s = once(s, anchor, anchor.replace('        }\n', '        }\n' + '\n'.join(rows) + '\n'))
    anchor = '        boolean hasFolders = communityId == 0 &&'
    s = once(s, anchor, anchor + ' !' + MENU_FLAG % 'Folder' + ' &&')
    anchor = '        if (!isCommunityCell) {\n            ActionBarMenuSubItem markAsUnreadItem ='
    s = once(s, anchor, anchor.replace('!isCommunityCell', '!isCommunityCell && !' + MENU_FLAG % 'Read'))
    anchor = 'filterOptions.add(R.drawable.msg_stories_archive, LocaleController.getString(R.string.ArchivedStories),'
    return once(s, anchor, 'if (!' + MENU_FLAG % 'Stories' + ') ' + anchor)


def profile_actions(s):
    anchor = 'otherItem.addSubItem(channel_stories, R.drawable.msg_archive, LocaleController.getString(R.string.OpenChannelArchiveStories));'
    if s.count(anchor) != 2:
        raise ValueError('Expected channel story archive entries for both posting and editing permissions')
    return s.replace(anchor, 'if (!' + MENU_FLAG % 'Stories' + ') ' + anchor)


def attachments(s):
    anchor = '                if (todoEnabled) {\n                    todoButton = buttonsCount++;'
    return once(s, anchor, anchor.replace('todoEnabled', 'todoEnabled && !' + MENU_FLAG % 'Todo'))


# Keep these commands local to the standard message popup and the active draft.
# Other surfaces also call fillMessageMenu() and fillActionModeMenu().
MENU_ANCHOR = '            if (options.isEmpty() && optionsView == null) {'
CLICK_ANCHOR = '                        if (selectedObject == null || i >= options.size()) {'
EDIT_ANCHOR = '        fillActionModeMenu(menu, currentEncryptedChat, true, true);'
METHOD_ANCHOR = '    private void processSelectedOption(int option) {'

MENU_SELECT = '''            final long makuPopupOwner = getUserConfig().getClientUserId();
            if (!suggestEdit && optionsView == null && items.size() == options.size() && icons.size() == options.size()
                    && makuSelectablePopupMessage(v, message, makuPopupOwner)) {
                items.add(getString(R.string.Select));
                icons.add(R.drawable.msg_select);
                options.add(MAKU_SELECT_MESSAGE);
            }
'''

SELECT_CLICK = '''                        if (option == MAKU_SELECT_MESSAGE) {
                            // A late tap must never dismiss a newer popup. Close our own
                            // popup if the message disappeared while the menu was open.
                            if (scrimPopupWindowItems != makuPopupItems || scrimPopupWindow == null
                                    || !scrimPopupWindow.isShowing()) return;
                            if (!makuSelectablePopupMessage(v, message, makuPopupOwner)) {
                                if (chatLayoutManager != null) closeMenu();
                                return;
                            }
                            selectedObject = null;
                            selectedObjectGroup = null;
                            selectedObjectToEditCaption = null;
                            forwardingMessage = null;
                            forwardingMessageGroup = null;
                            makuBeginMessageSelection(message, false);
                            return;
                        }
'''

MENU_METHODS = '''    private static final int MAKU_SELECT_MESSAGE = 19123;
    private static final int MAKU_DELETE_DRAFT_SELECTION = 19124;

    private boolean makuMenuActive(long owner) {
        return owner > 0 && currentAccount == UserConfig.selectedAccount && owner == getUserConfig().getClientUserId()
                && !isPaused() && getParentActivity() != null && !getParentActivity().isFinishing()
                && parentLayout != null && parentLayout.getLastFragment() == this
                && fragmentView != null && fragmentView.isAttachedToWindow()
                && actionBar != null && !actionBar.isActionModeShowed() && !actionBar.isSearchFieldVisible()
                && chatMode == MODE_DEFAULT && !inPreviewMode && !isInsideContainer && !isReport() && !isFiltered()
                && chatActivityEnterView != null && !chatActivityEnterView.isRecordingAudioVideo()
                && !chatActivityEnterView.isRecordLocked() && !chatActivityEnterView.isEditingMessage()
                && !(PhotoViewer.hasInstance() && PhotoViewer.getInstance().isVisible());
    }

    private boolean makuSelectablePopupMessage(View source, MessageObject message, long owner) {
        if (!makuMenuActive(owner) || chatListView == null || chatLayoutManager == null
                || bottomChannelButtonsLayout == null || actionsButtonsLayout == null
                || currentEncryptedChat != null || isThreadChat() || searching || hasTextSelection()
                || selectedMessagesIds[0].size() != 0 || selectedMessagesIds[1].size() != 0
                || !(source instanceof ChatMessageCell) || !source.isAttachedToWindow()
                || message == null || selectedObject != message || ((ChatMessageCell)source).getMessageObject() != message
                || message.currentAccount != currentAccount || message.getDialogId() != dialog_id || message.getId() <= 0
                || messagesDict[0].get(message.getId()) != message || message.deleted || message.messageOwner == null
                || (message.messageOwner.action != null && !(message.messageOwner.action instanceof TLGen_MessageAction_messageActionEmpty))
                || (threadMessageObjects != null && threadMessageObjects.contains(message))
                || message.preview || message.scheduled || message.isSending() || message.isSendError() || message.isSponsored()
                || message.type == MessageObject.TYPE_JOINED_CHANNEL || message.isEphemeral() || message.isSecretMedia()
                || message.isHiddenSensitive() || message.isPaidSuggestedPostProtected() || isPeerNoForwards()
                || message.messageOwner.noforwards || org.telegram.ventrygram.VentrySettings.hideOrdinaryHistoryMessage(
                    getContext(), currentAccount, currentChat != null, message)) return false;
        int type = getMessageType(message);
        return type >= 2 && type != 20;
    }

    private boolean makuActiveDraft(EditTextCaption field, long owner, long dialog) {
        return makuMenuActive(owner) && dialog != 0 && dialog == dialog_id && field != null
                && chatActivityEnterView.getEditField() == field && getParentActivity().getCurrentFocus() == field
                && field.isAttachedToWindow() && field.isShown() && field.isEnabled() && field.isFocused()
                && field.hasWindowFocus() && field.getKeyListener() != null
                && !org.telegram.ventrygram.Port120.flag(currentAccount, "format_delete", false);
    }

    private void makuExtendDraftMenu(Menu menu) {
        final long owner = getUserConfig().getClientUserId(), dialog = dialog_id;
        final EditTextCaption field = chatActivityEnterView == null ? null : chatActivityEnterView.getEditField();
        if (!makuActiveDraft(field, owner, dialog)) return;
        final android.text.Editable draft = field.getEditableText();
        final int start = Math.min(field.getSelectionStart(), field.getSelectionEnd());
        final int end = Math.max(field.getSelectionStart(), field.getSelectionEnd());
        if (draft == null || start < 0 || start >= end || end > draft.length()) return;
        final String selection = android.text.TextUtils.substring(draft, start, end);
        android.view.MenuItem item = menu.findItem(MAKU_DELETE_DRAFT_SELECTION);
        if (item == null) item = menu.add(Menu.NONE, MAKU_DELETE_DRAFT_SELECTION, 5, getString(R.string.Delete));
        if (item == null) return;
        item.setOnMenuItemClickListener(clicked -> {
            if (!makuActiveDraft(field, owner, dialog) || menu.findItem(MAKU_DELETE_DRAFT_SELECTION) != clicked
                    || field.getEditableText() != draft || end > draft.length()
                    || Math.min(field.getSelectionStart(), field.getSelectionEnd()) != start
                    || Math.max(field.getSelectionStart(), field.getSelectionEnd()) != end
                    || !selection.contentEquals(draft.subSequence(start, end))) return true;
            draft.delete(start, end);
            return true;
        });
    }

'''


def local_commands(s):
    guard = 'if (chatActivityEnterView.getSelectionLength() == 0 || menu.findItem(android.R.id.copy) == null) {'
    s = once(s, guard, guard.replace('if (', 'if (chatActivityEnterView == null || '))
    s = once(s, METHOD_ANCHOR, MENU_METHODS + METHOD_ANCHOR)
    s = once(s, MENU_ANCHOR, MENU_SELECT + MENU_ANCHOR)
    s = once(s, CLICK_ANCHOR, SELECT_CLICK + CLICK_ANCHOR)
    return once(s, EDIT_ANCHOR, '        makuExtendDraftMenu(menu);\n' + EDIT_ANCHOR)


def apply(root):
    for name, patch in [('ChatActivity', lambda s: local_commands(extra_actions(currency(menu(s))))),
                        ('DialogsActivity', dialog_actions), ('ProfileActivity', profile_actions),
                        ('Components/ChatAttachAlert', attachments)]:
        path = root / JAVA / ('ui/' + name + '.java')
        path.write_text(patch(path.read_text(encoding='utf-8')), encoding='utf-8')
