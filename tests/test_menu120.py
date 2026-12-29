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
