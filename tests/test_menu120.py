import pathlib
import sys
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
        fixture = """                    if (org.telegram.makugram.Port120.flag(currentAccount,"hideMenuDelete",false)) headerItem.hideSubItem(delete_chat);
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

    def test_resume_and_currency_replacement(self):
        fixture='''private org.telegram.makugram.CurrencyDialogs makuCurrencyDialogs;
makuCurrencyDialogs = null;
makuCurrencyDialogs = dialogs;
            MessageObject pinnedOld = pinnedMessageObjects.get(messageObject.getId());
            boolean currency = org.telegram.makugram.MakuSettings.currencyConverter(getContext(), getUserConfig().getClientUserId());'''
        result=m.currency(fixture)
        for marker in ('makuCurrencyMessageId = sourceId;', 'makuCurrencyMessageId == messageObject.getId()',
                       'makuDismissCurrency();','msg.setMakuCurrencyLinksEnabled(false)', 'if (makuRebind) makuCurrencyViewState = null;'):
            self.assertIn(marker,result)
        with self.assertRaises(ValueError):
            m.currency(fixture.replace('makuCurrencyDialogs = dialogs;', ''))


if __name__ == '__main__':
    unittest.main()
