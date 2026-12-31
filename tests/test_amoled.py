"""Run the actual generated AMOLED lookup and delegate on a stale white chat theme."""
import pathlib
import subprocess
import sys
import tempfile
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
import amoled

THEME = """
class Theme {
    static boolean dark = true;
    static Theme currentTheme = new Theme();
    boolean isDark() { return dark; }
    static int colorsCount;
    KEYS
    public static int getColor(int key, boolean[] isDefault, boolean ignoreAnimation) {
        return 0xffffffff;
    }
    static class Table { int get(int key) {return 0xffffffff;} }
    static Table currentColors = new Table();
    public static int getCurrentColor(int key) {
        return currentColors.get(key);
    }
    interface ResourcesProvider {}
    static boolean isCurrentThemeDark() { return dark; }
}
"""
CHAT = """
class Chat {
    int currentAccount;
    public boolean onFragmentCreate() { return true; }
    public class ThemeDelegate implements Theme.ResourcesProvider {
        java.util.List<Integer> currentColors = java.util.List.of(0xffffffff);
        boolean isDark;
        boolean isDark() {
            return currentColors != null && currentColors.size() > 0 ? isDark : Theme.isCurrentThemeDark();
        }
        public int getColor(int key) {
            return 0xffffffff;
        }
        public int getCurrentColor(int key, boolean ignoreAnimation) {
            return 0xffffffff;
        }
    }
}
"""
STUBS = """
class SharedPreferences {
    boolean amoled;
    int studio;
    boolean getBoolean(String name,boolean fallback){return name.equals("v3Amoled") ? amoled : fallback;}
    int getInt(String name,int fallback){return name.equals("studioPreset") ? studio : fallback;}
}
class ApplicationLoader {static Object applicationContext=new Object();}
class Port120 {static long owner(int account){return account+1;}}
class UserConfig {static int selectedAccount;}
class MakuSettings {
    static SharedPreferences p=new SharedPreferences();
    static SharedPreferences prefs(Object host,long id) {return p;}
}
class Test extends Theme {
    static double luma(int rgb) {
        return .2126 * linear(rgb >> 16) + .7152 * linear(rgb >> 8) + .0722 * linear(rgb) + .05;
    }
    static double linear(int value) {
        double n = (value & 255) / 255.0;
        return n <= .04045 ? n / 12.92 : Math.pow((n+.055)/1.055, 2.4);
    }
    public static void main(String[] args) {
        Chat chat=new Chat();
        Chat.ThemeDelegate p=chat.new ThemeDelegate();
        chat.onFragmentCreate();
        assert !p.isDark() && p.getColor(key_chat_inBubble)==0xffffffff;
        MakuSettings.p.amoled=true;
        for(int studio=0;studio<=5;studio++) {
            MakuSettings.p.studio=studio;
            chat.onFragmentCreate();
            assert p.isDark();
            for(int key:new int[]{key_chat_inBubble,key_chat_outBubble,key_chat_topPanelBackground,
                key_chat_inBubbleSelected,key_chat_outBubbleSelected,key_chat_messagePanelBackground}) {
                int surface=p.getColor(key);
                assert surface>>>24==255 && luma(surface)<.12;
                assert p.getCurrentColor(key,true)==surface && p.getCurrentColor(key,false)==surface;
                boolean[] old={true};
                assert getColor(key,old,false)==surface && !old[0] && getCurrentColor(key)==surface;
                for(int text:new int[]{key_chat_messageTextIn,key_chat_messageTextOut,key_chat_messageLinkIn,
                        key_chat_inTimeText,key_chat_inReactionButtonText,key_chat_topPanelMessage}) {
                    assert luma(p.getColor(text))/luma(surface)>=4.5 : text;
                }
            }
            assert p.getColor(key_chat_outBubbleGradient1)==0;
            assert p.getColor(key_windowBackgroundWhite)==0xff101116;
            assert getColor(key_windowBackgroundWhite,null,false)==0xffffffff;
            assert p.getColor(-1)==0xffffffff && p.getColor(colorsCount)==0xffffffff;
            dark=false;
            assert !p.isDark() && p.getColor(key_chat_inBubble)==0xffffffff;
            dark=true;
            UserConfig.selectedAccount=1;
            assert p.getColor(key_chat_inBubble)==0xffffffff;
            UserConfig.selectedAccount=0;
        }
        MakuSettings.p.amoled=false;
        for(int studio=0;studio<=5;studio++){
            MakuSettings.p.studio=studio;
            chat.onFragmentCreate();
            assert ventryAmoledChat()==(studio==3);
        }
    }
}
"""


class AmoledTest(unittest.TestCase):
    def test_light_channel_over_dark_app(self):
        names = [name for group in (amoled.ROLES, amoled.PANELS) for role in group.values() for name in role.split()]
        keys = '\n'.join('static final int key_' + name + ' = colorsCount++;' for name in names)
        generated = amoled.theme(THEME.replace('KEYS', keys)) + amoled.chat(CHAT)
        generated = generated.replace(amoled.STYLE, 'VentryStyle').replace('org.telegram.messenger.UserConfig', 'UserConfig')
        source = (ROOT / 'src/org/telegram/makugram/VentryStyle.java').read_text()
        with tempfile.TemporaryDirectory() as work:
            folder = pathlib.Path(work)
            (folder/'VentryStyle.java').write_text('\n'.join(s for s in source.splitlines()
                if not s.startswith(('import ', 'package '))))
            (folder/'Test.java').write_text(generated + STUBS)
            subprocess.run(['javac','--release','17','Test.java','VentryStyle.java'],cwd=work,check=True)
            subprocess.run(['java','-ea','Test'],cwd=work,check=True)


if __name__ == '__main__':
    unittest.main()
