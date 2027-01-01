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
    int studio, clock, inTint=-1, outTint=-1;
    boolean getBoolean(String name,boolean fallback){return name.equals("v3Amoled") ? amoled : fallback;}
    int getInt(String name,int fallback){
        if (name.equals("studioInTint")) return inTint;
        if (name.equals("studioOutTint")) return outTint;
        return name.equals("studioPreset") ? studio : name.equals("studioClock") ? clock : fallback;
    }
}
class ApplicationLoader {static Object applicationContext=new Object();}
class Port120 {static long owner(int account){return account+1;}}
class UserConfig {static int selectedAccount;}
class VentrySettings {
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
        VentrySettings.p.amoled=true;
        for(int studio=0;studio<=5;studio++) {
            VentrySettings.p.studio=studio;
            chat.onFragmentCreate();
            assert p.isDark();
            for(int key:new int[]{key_chat_inBubble,key_chat_outBubble,key_chat_topPanelBackground,
                key_chat_inBubbleSelected,key_chat_outBubbleSelected,key_chat_messagePanelBackground,
                key_chat_inFileBackground,key_chat_outFileBackground,key_chat_inCodeBackground,key_chat_outCodeBackground,
                key_chat_inTableBackground,key_chat_outTableBackground,key_chat_emojiPanelBackground,
                key_chat_botKeyboardButtonBackground,key_chat_botKeyboardButtonBackgroundPressed}) {
                int surface=p.getColor(key);
                assert surface>>>24==255 && luma(surface)<.12;
                assert p.getCurrentColor(key,true)==surface && p.getCurrentColor(key,false)==surface;
                boolean[] old={true};
                assert getColor(key,old,false)==surface && !old[0] && getCurrentColor(key)==surface;
                for(int text:new int[]{key_chat_messageTextIn,key_chat_messageTextOut,key_chat_messageLinkIn,
                        key_chat_inTimeText,key_chat_inReactionButtonText,key_chat_topPanelMessage,
                        key_chat_outFileInfoText,key_chat_inFileInfoText,key_chat_inAudioPerformerText,
                        key_chat_outContactPhoneText,key_chat_botKeyboardButtonText,key_chat_emojiPanelIcon}) {
                    assert luma(p.getColor(text))/luma(surface)>=4.5 : text;
                }
            }
            assert luma(p.getColor(key_chat_inLoader))/luma(p.getColor(key_chat_inAudioProgress))>=4.5;
            assert luma(p.getColor(key_chat_outLoaderSelected))/luma(p.getColor(key_chat_outFileProgressSelected))>=4.5;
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
        // Plain mode draws incoming text directly over the chat background.
        int plain=key_chat_compact_background;
        assert p.getColor(plain)==0xff000000 : "Plain background is not black";
        assert p.getColor(key_chat_compact_backgroundGradient)==0;
        for (int role : new int[]{key_chat_compact_outSecondaryText,key_chat_compact_inAudioDuration,
                key_chat_compact_outCheck,key_chat_compact_outAccent,key_chat_compact_topicSeparatorText}) {
            assert luma(p.getColor(role))/luma(p.getColor(key_chat_compact_outBackground))>=4.5 : role;
        }
        for (int i=0;i<3;i++) {
            VentrySettings.p.clock=i;
            chat.onFragmentCreate();
            int time=VentryStyle.clock(0,0xffbdc4d2,true);
            int check=VentryStyle.clock(0,VentryStyle.accent(0,true),true);
            for(int k:new int[]{key_chat_inTimeText,key_chat_outTimeText,key_chat_compact_outTimeText,
                    key_chat_compact_inTimeText}) assert p.getColor(k)==time && getCurrentColor(k)==time;
            for(int k:new int[]{key_chat_outSentCheck,key_chat_outSentCheckRead,key_chat_compact_outCheck})
                assert p.getColor(k)==check && getCurrentColor(k)==check;
        }
        int menu=p.getColor(key_actionBarDefaultSubmenuBackground);
        assert luma(p.getColor(key_actionBarDefaultSubmenuItem))/luma(menu)>=4.5;
        assert luma(p.getColor(key_dialogTextBlack))/luma(p.getColor(key_dialogBackground))>=4.5;
        for(int rgb:new int[]{0,0x3377ff,0xffff44,0xffffff}){
            VentrySettings.p.inTint=rgb;
            VentrySettings.p.outTint=rgb^0xffffff;
            chat.onFragmentCreate();
            int incoming=p.getColor(key_chat_inBubble),outgoing=p.getColor(key_chat_outBubble);
            assert incoming==VentryStyle.readableTint(rgb,true,0);
            assert outgoing==VentryStyle.readableTint(rgb^0xffffff,true,0);
            assert outgoing==p.getCurrentColor(key_chat_compact_outBackground,true);
            assert luma(p.getColor(key_chat_inPreviewInstantText))/luma(incoming)>=4.5;
            assert luma(p.getColor(key_chat_outPreviewInstantText))/luma(outgoing)>=4.5;
            assert luma(p.getColor(key_chat_inReactionButtonText))/luma(incoming)>=4.5;
            assert luma(p.getColor(key_chat_outReactionButtonText))/luma(outgoing)>=4.5;
        }
        dark=false;
        assert p.getColor(plain)==0xffffffff;
        dark=true;
        VentrySettings.p.amoled=false;
        for(int studio=0;studio<=5;studio++){
            VentrySettings.p.studio=studio;
            chat.onFragmentCreate();
            assert ventryAmoledChat()==(studio==3);
            assert p.getColor(plain)==(studio==3?0xff000000:0xffffffff);
        }
    }
}
"""


class AmoledTest(unittest.TestCase):
    def test_light_channel_over_dark_app(self):
        names = [name for group in (amoled.ROLES, amoled.PANELS) for role in group.values() for name in role.split()]
        # These keys exist in Telegram even if the override is accidentally removed.
        names.extend(k for k in ("chat_compact_background", "chat_compact_backgroundGradient",
                "chat_compact_outSecondaryText","chat_compact_inAudioDuration","chat_compact_outCheck",
                "chat_compact_outAccent","chat_compact_topicSeparatorText") if k not in names)
        keys = '\n'.join('static final int key_' + name + ' = colorsCount++;' for name in names)
        generated = amoled.theme(THEME.replace('KEYS', keys)) + amoled.chat(CHAT)
        generated = generated.replace(amoled.STYLE, 'VentryStyle').replace('org.telegram.messenger.UserConfig', 'UserConfig')
        source = (ROOT / 'src/org/telegram/ventrygram/VentryStyle.java').read_text()
        with tempfile.TemporaryDirectory() as work:
            folder = pathlib.Path(work)
            (folder/'VentryStyle.java').write_text('\n'.join(s for s in source.splitlines()
                if not s.startswith(('import ', 'package '))))
            (folder/'Test.java').write_text(generated + STUBS)
            subprocess.run(['javac','--release','17','Test.java','VentryStyle.java'],cwd=work,check=True)
            subprocess.run(['java','-ea','Test'],cwd=work,check=True)


if __name__ == '__main__':
    unittest.main()
