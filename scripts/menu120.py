"""Keep native controls and listeners when folding message actions into the swipe-back menu."""
from features120 import JAVA, once

FLAGS = 'if (isReactionsViewAvailable || showMessageSeen || showSponsorInfo) {'
FOLD = '''final java.util.HashSet<Integer> makuFolded = new java.util.HashSet<>();
            if (chatMode == MODE_DEFAULT && !suggestEdit && selectedObject != null && !selectedObject.isSponsored()) {
                for (Integer idToFold : options) {
                    if (idToFold != null && org.telegram.makugram.Port120.flag(currentAccount,"menuHide"+idToFold,false))
                        makuFolded.add(idToFold);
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
                final LinearLayout makuOtherActions = new LinearLayout(getParentActivity());
                makuOtherActions.setOrientation(LinearLayout.VERTICAL);''')
    s=once(s, ROW, HIDDEN)
    s=once(s, AFTER, PANEL+AFTER)
    s=once(s, 'int order = 6;', '''final boolean makuFormatting = org.telegram.makugram.Port120.flag(UserConfig.selectedAccount,"promoteFormattingMenu",false);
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
    supplement=''.join('                if ('+x+'Item != null && org.telegram.makugram.Port120.flag(currentAccount,"hideSelection'+x.title()+'",false)) '+x+'Item.setVisibility(View.GONE);\n' for x in SELECTION_ITEMS)
    return once(s, SELECTION, SELECTION.replace('            }\n        }\n        updateSelectedMessageReactions();',supplement+'            }\n        }\n        updateSelectedMessageReactions();'))


def currency(s):
    s=once(s,'private org.telegram.makugram.CurrencyDialogs makuCurrencyDialogs;', '''private org.telegram.makugram.CurrencyDialogs makuCurrencyDialogs;
    private int makuCurrencyMessageId;''')
    s=once(s,'makuCurrencyDialogs = null;', 'makuCurrencyDialogs = null;\n        makuCurrencyMessageId = 0;')
    s=once(s,'makuCurrencyDialogs = dialogs;', 'makuCurrencyDialogs = dialogs;\n        makuCurrencyMessageId = sourceId;')
    a='            MessageObject pinnedOld = pinnedMessageObjects.get(messageObject.getId());'
    s=once(s,a,'''            if (loadIndex == 0 && messageObject != null && messageObject.getId() > 0) {
                if (makuCurrencyDialogs != null && makuCurrencyMessageId == messageObject.getId()) makuDismissCurrency();
                if (messageObject.setMakuCurrencyLinksEnabled(false)) messageObject.forceUpdate = true;
            }
''' + a)
    a='            boolean currency = org.telegram.makugram.MakuSettings.currencyConverter(getContext(), getUserConfig().getClientUserId());'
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
MENU_FLAG = 'org.telegram.makugram.Port120.flag(currentAccount,"hideMenu%s",false)'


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
        rows.append(f'''        if (org.telegram.makugram.Port120.flag(currentAccount,"format_{key}",false)) {{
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
        s = once(s, anchor, 'if (!org.telegram.makugram.Port120.flag(UserConfig.selectedAccount,"format_' + action + '",false)) ' + anchor)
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


def apply(root):
    for name, patch in [('ChatActivity', lambda s: extra_actions(currency(menu(s)))),
                        ('DialogsActivity', dialog_actions), ('ProfileActivity', profile_actions),
                        ('Components/ChatAttachAlert', attachments)]:
        path = root / JAVA / ('ui/' + name + '.java')
        path.write_text(patch(path.read_text(encoding='utf-8')), encoding='utf-8')
