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
        int order = makuFormatting ? Menu.CATEGORY_SELECTED_ALTERNATIVE : 6;''')
    # Android orders categories differently from their integer value. Use the
    # low ordering bits as well for text editors that flatten categories.
    a='menu.add(R.id.menu_groupbolditalic, R.id.menu_regular, order++, LocaleController.getString(R.string.Regular));'
    s=once(s,a,a+'''
        if (makuFormatting) {
            for (int mi=0; mi<menu.size(); mi++) {
                android.view.MenuItem m=menu.getItem(mi);
                if (m.getGroupId()==R.id.menu_groupbolditalic) m.setShowAsAction(android.view.MenuItem.SHOW_AS_ACTION_IF_ROOM);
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


def apply(root):
    path=root / JAVA / 'ui/ChatActivity.java'
    path.write_text(currency(menu(path.read_text(encoding='utf-8'))), encoding='utf-8')
