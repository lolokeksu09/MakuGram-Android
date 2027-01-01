# SPDX-License-Identifier: GPL-3.0-only
"""Exercise the fragment's retained form state and actual bilingual search results."""
from pathlib import Path
import subprocess
import tempfile
import unittest

SRC = Path(__file__).resolve().parents[1] / 'src/org/telegram/ventrygram'


def exercise(body, *dependencies):
    with tempfile.TemporaryDirectory() as work:
        path = Path(work) / 'SettingsProbe.java'
        path.write_text('package org.telegram.ventrygram;\n' + body, encoding='utf-8')
        subprocess.run(['javac', '--release', '17', '-encoding', 'UTF-8', '-d', work, path,
                        *(SRC / (name + '.java') for name in dependencies)], check=True)
        subprocess.run(['java', '-ea', '-cp', work, 'org.telegram.ventrygram.SettingsProbe'], check=True)


class SettingsRoutes(unittest.TestCase):
    def test_search_to_real_target(self):
        exercise('''
class SettingsProbe {
    static void first(String phrase, String section, String target) {
        for (boolean ru : new boolean[]{true,false}) {
            var result = VentrySearch.hits(phrase,ru);
            assert !result.isEmpty(): phrase;
            String[] match = result.get(0);
            assert section.equals(match[0]) && target.equals(match[2]) : phrase + " " + java.util.Arrays.toString(match);
        }
    }
    public static void main(String[] args) {
        first("Показывать переключатель в боковом меню", "SIDE", "streamerShortcut");
        first("Show shortcut in side menu", "SIDE", "streamerShortcut");
        first("Переключатель стримера", "SIDE", "streamerShortcut");
        first("Поделиться выделенными сообщениями", "CONTEXT", "hideSelectionShare");
        first("Копировать", "CONTEXT", "menuHide3");
        first("Редактировать", "CONTEXT", "menuHide12");
        first("Удалить", "CONTEXT", "menuHide1");
        first("Поделиться", "CONTEXT", "menuHide6");
        first("Edit selected message", "CONTEXT", "hideSelectionEdit");
        first("Редактировать выделенное сообщение", "CONTEXT", "hideSelectionEdit");
        first("Share selected messages", "CONTEXT", "hideSelectionShare");
    }
}
''', 'SettingsCategorySearch', 'VentrySearch')

    def test_filter_and_search_survive_view_rebuild_but_not_account_switch(self):
        src = (SRC / 'VentrySettingsActivity.java').read_text()
        state = src[src.index('    private final java.util.IdentityHashMap<EditText'):src.index('    @Override public boolean isSwipeBackEnabled')]
        form = src[src.index('                CheckBox hideDialogs ='):src.index('                label(tr("Введите ID из профиля')]
        home = src[src.index('                categorySearch.addTextChangedListener'):src.index('            case MESSAGES:')]
        restore = home[home.index('                });') + len('                });'):home.rindex('                break;')]
        exercise('''
class SettingsProbe {
    enum Page { LEGACY_HIDDEN_DIALOGS, HOME, STUDIO }
    Page page = Page.LEGACY_HIDDEN_DIALOGS;
    static class UserConfig { static int selectedAccount; }
    static class VentryStudioData {}
    static class VentryStudio {
        static boolean isDirty(SettingsProbe host){return false;}
        static VentryStudioData copyDraft(SettingsProbe host){return null;}
    }
    static class EditText {
        void setSaveEnabled(boolean b){}
        String text="";
        String getText(){return text;}
        Object getTag(){return "";}
        void setText(String s){text=s;}
        void setSelection(int i){assert i==length();}
        int length(){return text.length();}
    }
    static class Form {
        EditText search = new EditText();
        EditText findViewWithTag(Object tag){return "section-search".equals(tag)?search:null;}
    }
    Form content = new Form();
    class CheckBox {
        final Form parent = content;
        boolean checked;
        java.util.function.BiConsumer<CheckBox,Boolean> listener;
        boolean isChecked(){return checked;}
        void setChecked(boolean value){
            if (value==checked) return;
            checked=value;
            if(listener!=null)listener.accept(this,value);
        }
        void setOnCheckedChangeListener(java.util.function.BiConsumer<CheckBox,Boolean> l){listener=l;}
        Form getParent(){return parent;}
        void setTag(String key){}
        void setSaveEnabled(boolean b){}
    }
    boolean accountValid(){return true;}
    int getCurrentAccount(){return 0;}
    boolean saved;
    class Preferences {boolean getBoolean(String k, boolean def){return saved;}}
    Preferences prefs=new Preferences();
    String tr(String ru,String en){return ru;}
    CheckBox toggle(String t, boolean on){CheckBox box=new CheckBox();box.setChecked(on);return box;}
''' + state + '''
    CheckBox render(){
        content=new Form();
''' + form + '''
        return hideDialogs;
    }
    EditText renderSearch(){
        page=Page.HOME;
        content=new Form();
        EditText categorySearch=content.search;
''' + restore + '''
        return categorySearch;
    }
    public static void main(String[] args){
        SettingsProbe home=new SettingsProbe();
        home.renderSearch().setText("Оформление");
        home.retainDrafts();
        assert home.renderSearch().getText().equals("Оформление") : "Lost search after rebuild";
        assert !home.dirty();
        UserConfig.selectedAccount=1;
        home.retainDrafts();
        UserConfig.selectedAccount=0;
        assert home.renderSearch().length()==0;
        for (boolean saved : new boolean[]{false,true}) {
            UserConfig.selectedAccount=0;
            SettingsProbe screen=new SettingsProbe();
            screen.saved=saved;
            CheckBox original=screen.render();
            assert !screen.dirty();
            original.setChecked(!saved);
            assert screen.dirty(): "Toggle alone was discarded without a warning";
            screen.retainDrafts();
            screen.content=null;
            screen.retainDrafts();
            CheckBox rebuilt=screen.render();
            assert rebuilt.isChecked()!=saved && screen.dirty() && screen.saved==saved;
            original.setChecked(saved);
            assert screen.dirty(): "Detached view changed draft";
            rebuilt.setChecked(saved);
            assert !screen.dirty();
            rebuilt.setChecked(!saved);
            UserConfig.selectedAccount=1;
            screen.retainDrafts();
            UserConfig.selectedAccount=0;
            assert screen.render().isChecked()==saved && !screen.dirty();
        }
    }
}
''')


if __name__ == '__main__':
    unittest.main()
