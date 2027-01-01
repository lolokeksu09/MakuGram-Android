"""Studio v3 controls, interchange, contrast and native integration contract."""
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "scripts"))
import studio30

if __package__:
    from .test_studio20 import PROBE, SRC
else:
    from test_studio20 import PROBE, SRC


class Studio30Tests(unittest.TestCase):
    def test_roundtrip_and_presentation(self):
        with tempfile.TemporaryDirectory() as work:
            folder = Path(work)
            for name in ['VentryStudioData.java', 'VentryStyle.java', 'CompactDialogPolicy.java']:
                text = (SRC / name).read_text()
                (folder / name).write_text('\n'.join(line for line in text.splitlines()
                    if not line.startswith(('import android.', 'import org.telegram.', 'package '))))
            screen = studio30.message(CHAT.replace('/*RADII*/', ','.join(['SharedConfig.bubbleRadius'] * 49)))
            bubble = studio30.bubbles(BUBBLE.replace('/*RADII*/', ','.join(['SharedConfig.bubbleRadius'] * 10)))
            for patch, already in [(studio30.message, screen), (studio30.bubbles, bubble)]:
                with self.assertRaises(ValueError):
                    patch(already)
            native = (screen + bubble).replace(studio30.STYLE, 'VentryStyle').replace(studio30.ACCOUNT, 'UserConfig.selectedAccount')
            probe = PROBE.replace('SharedPreferences p = VentrySettings.settings;', CHECK)
            (folder/'StudioTest.java').write_text(probe + native)
            subprocess.run(['javac', '--release', '17', 'VentryStudioData.java', 'VentryStyle.java',
                            'CompactDialogPolicy.java', 'StudioTest.java'], cwd=work, check=True)
            subprocess.run(['java', '-ea', '-cp', work, 'StudioTest'], cwd=work, check=True)


CHAT = r"""
class SharedConfig { static int bubbleRadius=10; }
class MessageObject {
    static final int POSITION_FLAG_TOP = 1;
    boolean preview, out;
    int flags;
    boolean isOutOwner(){ return out; }
}
class ChatCell {
    int currentAccount;
    MessageObject currentMessageObject, currentPosition;
    int dp(int n){return 2*n;}
    boolean compact, pinnedTop, compactAfterOwn;
    boolean isCompactMode(){return compact;}
    boolean isCompactIn(){return !currentMessageObject.out;}
    int[] geometry() {return new int[]{/*RADII*/};}
    public int getChecksX() { return 0; }
    int spacing() {
        if (currentMessageObject == null || !isCompactMode() || currentPosition != null && (currentPosition.flags & MessageObject.POSITION_FLAG_TOP) == 0) {
            return 0;
        }
        int base = 1;
        return base + (isCompactIn() && !pinnedTop && !compactAfterOwn ? 2 : 0);
    }
}
"""

BUBBLE = r"""
class Drawable {}
class Theme { static int getCurrentColor(int key){return 9;} }
class DialogTheme { int getCurrentColor(int key){return 3;} }
class Bubble {
    boolean themePreview, isOut;
    DialogTheme resourcesProvider;
    int gradient(int key) {
        return resourcesProvider != null ? resourcesProvider.getCurrentColor(key) : Theme.getCurrentColor(key);
    }
    int currentType;
    static final int TYPE_PREVIEW=3;
    int[] geometry() {return new int[]{/*RADII*/};}
    public Drawable getBackgroundDrawable() {return null;}
}
"""

CHECK = r"""
        SharedPreferences p = VentrySettings.settings;
        VentryStudioData data = VentryStudioData.defaults(5, 0);
        String oldTheme = "VentryGram Theme 1\npreset=5\naccent=0\nradius=20\nopacity=64\navatar=54\nmotion=110\n";
        assert parse(oldTheme).legacy;
        for (int target=0; target<=2; target++) {
            VentryStudioData old = parse(oldTheme);
            old.preparePreview(target);
            assert old.density == target;
            for (int source=0; source<=2; source++) for (int shape=0;shape<=2;shape++) {
                VentryStudioData original = data.copy();
                original.density = source;
                original.shape = shape;
                VentryStudioData imported = parse(new String(original.encode(), US_ASCII));
                imported.preparePreview(target);
                assert !imported.legacy && imported.matches(original);
                assert imported.copy().density == source;
            }
        }
        data.hex = 0xffc000;
        data.density = 2;
        data.shape = 1;
        data.navigation = 2;
        data.inBubble = 8;
        data.outBubble = 17;
        data.spacing = 6;
        data.mini = true;
        data.clock = 2;
        VentryStudioData copy = data.copy();
        String doc = new String(data.encode(), US_ASCII);
        assert doc.startsWith("VentryGram Theme 2") && !parse(doc).legacy;
        assert copy.matches(data) && data.matches(parse(doc.replace("\n","\r\n")));
        copy.hex = 0;
        assert !copy.matches(data);
        reject(doc.replace("hex=FFC000","hex=XYZXYZ"));
        reject(doc.replace("density=2","density=3"));
        reject(doc.replace("spacing=6","spacing=7"));
        reject(doc.replace("clock=2","clock=4"));
        reject(doc.replace("out=17","out=18"));
        reject(doc.replace("in=8","in=99"));
        reject(doc+"extras=1\n");
        assert VentryStudioData.parseHex("#00aa77")==0x00aa77;
        assert VentryStudioData.parseHex("black")==-1;
        assert VentryStudioData.parseHex("FFAA00AA")==-1;
        assert VentryStudioData.parseHex("000000")==0;
        assert VentryStyle.avatarFor(50,2)==40;
        assert VentryStyle.avatarFor(56,1)==44;
        assert VentryStyle.avatarFor(50,0)==50;
        assert VentryStyle.avatarRadius(1,12)==28;
        assert VentryStyle.profileRadius(0,25)==25;
        p.settings.put("studioPreset",2);
        p.settings.put("studioShape",1);
        p.settings.put("studioInBubble",4);
        p.settings.put("studioOutBubble",17);
        p.settings.put("studioTabs",2);
        p.settings.put("studioSpacing",6);
        VentryStyle.activate(0);
        assert VentryStyle.bubble(0,false,12)==4 && VentryStyle.bubble(0,true,12)==17;
        assert VentryStyle.bubble(1,false,12)==12;
        assert VentryStyle.profileRadius(0,25)==50 && VentryStyle.profileRadius(1,25)==25;
        assert VentryStyle.spacing(0)==6 && VentryStyle.spacing(1)==0;
        assert VentryStyle.navigation(0)==2 && VentryStyle.navigation(1)==0;
        assert VentryStyle.clock(0,0xff131313,true)==0xff131313;
        p.settings.put("studioClock",1);
        VentryStyle.activate(0);
        assert VentryStyle.clock(0,0xff131313,true)==VentryStyle.accent(0,true);
        assert VentryStyle.clock(1,0xff131313,true)==0xff131313;
        p.settings.put("studioClock",2);
        VentryStyle.activate(0);
        assert VentryStyle.clock(0,0xff131313,false)==VentryStyle.themeColor(0,0xff131313,false,VentryStyle.TEXT);
        for(boolean three : new boolean[]{true,false}) {
            assert CompactDialogPolicy.heightDp(three,false)==CompactDialogPolicy.heightDp(three);
            assert CompactDialogPolicy.heightDp(three,true)==CompactDialogPolicy.heightDp(three)-6;
        }
        ChatCell cell = new ChatCell();
        Bubble bubble = new Bubble();
        assert cell.spacing()==0 && cell.geometry()[0]==10;
        assert bubble.gradient(1)==0;
        bubble.resourcesProvider = new DialogTheme();
        assert bubble.gradient(1)==3;
        bubble.resourcesProvider = null;
        cell.currentMessageObject = new MessageObject();
        assert cell.spacing()==12;
        for(boolean out : new boolean[]{true,false}) {
            bubble.isOut = cell.currentMessageObject.out = out;
            for(int radius : cell.geometry()) assert radius==(out?17:4);
            for(int radius : bubble.geometry()) assert radius==(out?17:4);
        }
        cell.currentPosition = new MessageObject();
        assert cell.spacing()==0;
        cell.currentPosition.flags = MessageObject.POSITION_FLAG_TOP;
        assert cell.spacing()==12;
        cell.compact=true;
        assert cell.spacing()==15;
        cell.currentMessageObject.preview=true;
        bubble.themePreview=true;
        assert bubble.gradient(1)==9;
        assert cell.spacing()==3 && cell.geometry()[0]==10 && bubble.geometry()[0]==10;
        long stamp=VentryStyle.themeStamp();
        for(int hex : new int[]{0,0xffffff,0x444444,0xff8844,0x00ff00,0x777777,0x0234af,0xffcc00}) {
            p.settings.put("studioHex",hex);
            VentryStyle.activate(0);
            assert stamp!=VentryStyle.themeStamp();
            stamp=VentryStyle.themeStamp();
            for(boolean dark:new boolean[]{false,true}) {
                int c=VentryStyle.accent(0,dark);
                assert c==VentryStyle.themeColor(0,0xffffffff,dark,4);
                for(int id=1; id<=5;id++) for (int opacity=55; opacity<=100; opacity++) {
                    int surface=VentryStyle.tintedPalette(id,dark,VentryStyle.SURFACE,opacity,VentryStyle.accent(0,false));
                    int other=VentryStudioData.outgoing(surface, c, dark);
                    for(int bg : new int[]{surface, other}) {
                        for(int text : new int[]{c, VentryStyle.palette(id,dark,VentryStyle.MUTED,opacity,0),
                                VentryStyle.palette(id,dark,VentryStyle.TEXT,opacity,0)}) {
                            double ratio = Math.max(luma(text),luma(bg))/Math.min(luma(text),luma(bg));
                            assert ratio>=4.5 : ratio + " / "+Integer.toHexString(text)+" on "+Integer.toHexString(bg);
                        }
                    }
                }
            }
        }
        p.settings.clear();
"""


if __name__ == '__main__':
    unittest.main()
