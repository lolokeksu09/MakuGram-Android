import pathlib
import sys
import subprocess
import tempfile
import unittest

sys.path.insert(0,str(pathlib.Path(__file__).resolve().parents[1] / 'scripts'))
import menu120 as m


class NativeOptions(unittest.TestCase):
    def test_swipeback_keeps_native_controls(self):
        fixture='\n'.join([m.FLAGS,'scrimPopupWindowItems = new ActionBarMenuSubItem[items.size()];',
            m.ROW,m.AFTER,'int order = 6;',
            'menu.add(R.id.menu_groupbolditalic, R.id.menu_regular, order++, LocaleController.getString(R.string.Regular));',
            m.SELECTION])
        result=m.menu(fixture)
        self.assertIn('int order = makuFormatting ? Menu.NONE : 6;',result)
        self.assertNotIn('Menu.CATEGORY_',result)
        for marker in ('makuFolded.contains(option)','makuOtherActions.addView(cell,','getSwipeBack().openForeground(makuPage)',
                       'getSwipeBack().closeForeground()', 'promoteFormattingMenu','SHOW_AS_ACTION_IF_ROOM'):
            self.assertIn(marker,result)
        for name in m.SELECTION_ITEMS:
            self.assertIn('"hideSelection'+name.title()+'"',result)
        self.assertNotIn('options.add(',result)
        self.assertNotIn('options.remove(',result)
        for case in (fixture*2,fixture.replace(m.ROW,''),result):
            with self.assertRaises(ValueError):
                m.menu(case)

    def test_editor_and_top_actions(self):
        fixture = """                    if (org.telegram.ventrygram.Port120.flag(currentAccount,"hideMenuDelete",false)) headerItem.hideSubItem(delete_chat);
    public boolean extendActionMode(Menu menu) {
        if (menu.findItem(R.id.menu_bold) != null) {
            return;
        }
""" + '\n'.join('menu.add(R.id.menu_groupbolditalic, R.id.menu_' + action + ', order++, text);' for action in m.FORMATS)
        result = m.extra_actions(fixture)
        self.assertIn('headerItem.hideSubItem(boost_group)', result)
        self.assertIn('headerItem.hideSubItem(open_direct)', result)
        self.assertNotIn('menu.removeItem', result)
        for key in m.TEXT_ITEMS:
            self.assertIn('menu.findItem(android.R.id.' + key + ')', result)
        for action in m.FORMATS:
            self.assertIn('"format_' + action + '",false)) menu.add(R.id.menu_groupbolditalic, R.id.menu_' + action, result)
        with self.assertRaises(ValueError):
            m.extra_actions(fixture.replace('menu_date', 'missing'))

    def test_native_list_actions_and_attachments(self):
        fixture = """        boolean hasFolders = communityId == 0 &&
        if (!isCommunityCell) {
            ActionBarMenuSubItem markAsUnreadItem =
filterOptions.add(R.drawable.msg_stories_archive, LocaleController.getString(R.string.ArchivedStories),
        }
    }

    private boolean validateSlowModeDialog(long dialogId) {"""
        result = m.dialog_actions(fixture)
        for item, key in m.DIALOG_ITEMS:
            self.assertIn('"hideMenu' + key + '",false)) ' + item + 'Item.setVisibility(View.GONE);', result)
        self.assertEqual(result.count('"hideMenuFolder"'), 2)
        self.assertEqual(result.count('"hideMenuRead"'), 2)
        story = 'otherItem.addSubItem(channel_stories, R.drawable.msg_archive, LocaleController.getString(R.string.OpenChannelArchiveStories));'
        self.assertEqual(m.profile_actions(story * 2).count('"hideMenuStories"'), 2)
        with self.assertRaises(ValueError):
            m.profile_actions(story)
        todo = '                if (todoEnabled) {\n                    todoButton = buttonsCount++;'
        self.assertIn('todoEnabled && !', m.attachments(todo))
        self.assertIn('todoButton = buttonsCount++;', m.attachments(todo))

    def test_select_popup_uses_live_cell_and_native_selection(self):
        guard = 'if (chatActivityEnterView.getSelectionLength() == 0 || menu.findItem(android.R.id.copy) == null) {'
        fixture = '\n'.join([guard, m.MENU_ANCHOR, m.CLICK_ANCHOR, m.EDIT_ANCHOR, m.METHOD_ANCHOR])
        result = m.local_commands(fixture)
        for marker in ('if (chatActivityEnterView == null ||', 'parentLayout.getLastFragment() == this',
                       'owner == getUserConfig().getClientUserId()', 'currentAccount == UserConfig.selectedAccount',
                       'selectedObject != message', 'scrimPopupWindowItems != makuPopupItems',
                       'if (chatLayoutManager != null) closeMenu();',
                       'messagesDict[0].get(message.getId()) != message', 'getMessageObject() != message',
                       'message.isEphemeral()', 'message.messageOwner.noforwards', 'message.deleted'):
            self.assertIn(marker, result)
        self.assertEqual(result.count('makuSelectablePopupMessage(v, message, makuPopupOwner)'), 2)
        self.assertEqual(result.count('makuBeginMessageSelection(message, false)'), 1)
        self.assertEqual(result.count(m.CLICK_ANCHOR), 1)
        self.assertLess(result.index('if (option == MAKU_SELECT_MESSAGE)'), result.index(m.CLICK_ANCHOR))
        self.assertNotIn('deleteMessages', result)
        self.assertNotIn('Clipboard', result)
        for anchor in (m.MENU_ANCHOR, m.CLICK_ANCHOR, m.EDIT_ANCHOR, m.METHOD_ANCHOR):
            with self.assertRaises(ValueError):
                m.local_commands(fixture.replace(anchor, ''))

    def test_delete_is_confined_to_original_draft_field_and_selection(self):
        draft = m.MENU_METHODS[m.MENU_METHODS.index('    private boolean makuActiveDraft'):]
        draft = draft.replace('android.text.Editable', 'StringBuilder').replace('android.view.MenuItem', 'Item')
        draft = draft.replace('android.text.TextUtils.substring(draft, start, end)', 'draft.substring(start, end)')
        draft = draft.replace('org.telegram.ventrygram.', '')
        source = """
class Draft {
    static final int MAKU_DELETE_DRAFT_SELECTION = 19124;
    static class R { static class string {static int Delete = 1;} }
    static class Port120 {
        static boolean hidden;
        static boolean flag(int account,String name,boolean fallback){return name.equals("format_delete") && hidden;}
    }
    static class EditTextCaption {
        StringBuilder text = new StringBuilder("hello world");
        int a=5,b=1;
        boolean isShown(){return true;} boolean isEnabled(){return true;}
        boolean hasWindowFocus(){return true;} boolean isFocused(){return true;}
        boolean isAttachedToWindow(){return true;} Object getKeyListener(){return this;}
        int getSelectionStart(){return a;} int getSelectionEnd(){return b;}
        StringBuilder getEditableText(){return text;}
    }
    static class Item {
        java.util.function.Predicate<Item> listener;
        void setOnMenuItemClickListener(java.util.function.Predicate<Item> click){listener=click;}
        void tap(){if(!listener.test(this))throw new AssertionError();}
    }
    static class Menu {
        static final int NONE=0;
        Item item;
        Item findItem(int id){return item;}
        Item add(int group,int id,int order,String name){if(item!=null)throw new AssertionError();return item=new Item();}
    }
    long owner=1,dialog_id=22; int currentAccount=0; boolean active=true;
    EditTextCaption edit = new EditTextCaption(), focus = edit;
    Draft chatActivityEnterView=this;
    Draft getUserConfig(){return this;} long getClientUserId(){return owner;}
    Draft getParentActivity(){return this;} Object getCurrentFocus(){return focus;}
    EditTextCaption getEditField(){return edit;} String getString(int id){return "Delete";}
    boolean makuMenuActive(long user){return active && user==owner && chatActivityEnterView!=null;}
""" + draft + """
    public static void main(String[] args) {
        for(int i=0;i<11;i++) {
            Draft d=new Draft(); Menu menu=new Menu(); EditTextCaption field=d.edit;
            d.makuExtendDraftMenu(menu); d.makuExtendDraftMenu(menu);
            switch(i){
                case 0: d.active=false; break;
                case 1: d.owner++; break;
                case 2: d.dialog_id++; break;
                case 3: d.focus=null; break;
                case 4: d.edit=new EditTextCaption(); break;
                case 5: field.b=0; break;
                case 6: field.text.setCharAt(2,'z'); break;
                case 7: field.text=new StringBuilder("hello world"); break;
                case 8: d.chatActivityEnterView=null; break;
                case 9: Port120.hidden=true; break;
            }
            String before=field.text.toString();
            menu.item.tap(); menu.item.tap();
            Port120.hidden=false;
            if(!field.text.toString().equals(i==10?"h world":before))throw new AssertionError("case "+i);
        }
    }
}
"""
        with tempfile.TemporaryDirectory() as work:
            path = pathlib.Path(work) / 'Draft.java'
            path.write_text(source)
            subprocess.run(['java', str(path)], check=True)

    def test_resume_and_currency_replacement(self):
        fixture='''private org.telegram.ventrygram.CurrencyDialogs makuCurrencyDialogs;
makuCurrencyDialogs = null;
makuCurrencyDialogs = dialogs;
            MessageObject pinnedOld = pinnedMessageObjects.get(messageObject.getId());
            boolean currency = org.telegram.ventrygram.VentrySettings.currencyConverter(getContext(), getUserConfig().getClientUserId());'''
        result=m.currency(fixture)
        for marker in ('makuCurrencyMessageId = sourceId;', 'makuCurrencyMessageId == messageObject.getId()',
                       'makuDismissCurrency();','msg.setMakuCurrencyLinksEnabled(false)', 'if (makuRebind) makuCurrencyViewState = null;'):
            self.assertIn(marker,result)
        with self.assertRaises(ValueError):
            m.currency(fixture.replace('makuCurrencyDialogs = dialogs;', ''))


if __name__ == '__main__':
    unittest.main()
