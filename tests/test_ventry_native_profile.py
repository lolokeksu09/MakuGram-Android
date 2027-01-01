# SPDX-License-Identifier: GPL-3.0-only
"""Run the generated personal profile drawing branches, including the native fallback."""
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
import ventry_native_profile
import visual3


class ProfileStyleTest(unittest.TestCase):
    def test_owner_theme_and_account_boundaries(self):
        patched = ventry_native_profile.profile(visual3.profile(STUB))
        with self.assertRaises(ValueError):
            ventry_native_profile.profile(patched)
        with self.assertRaises(ValueError):
            ventry_native_profile.profile(visual3.profile(STUB.replace('setActionsColor(btnColor,', 'setActionsColor(0,')))
        with tempfile.TemporaryDirectory() as work:
            path = Path(work) / 'Check.java'
            path.write_text(patched, encoding='utf-8')
            subprocess.run(['javac', '--release', '17', '-d', work, path], check=True)
            subprocess.run(['java', '-ea', '-cp', work, 'org.telegram.ventrygram.Check'], check=True)


STUB = '''
package org.telegram.ventrygram;
class VentryStyle {
    static boolean enabled;
    static boolean profile(int account) { return enabled && account == 2; }
    static int accent(int account, boolean dark) { return dark ? 0xffa4baff : 0xff294fca; }
}
class ColorUtils {
    static int blendARGB(int from, int to, float weight) { assert weight == .18f; return to; }
}
class Theme {
    static final int key_profile_actionBackground=1, key_windowBackgroundWhiteBlueText=2;
    static boolean dark;
    static boolean isCurrentThemeDark() {return dark;}
    static int getColor(int key,Object provider) {return 19;}
    static int multAlpha(int color,float opacity) { assert opacity == .20f; return color & 0x33ffffff; }
}
class Check {
    int currentAccount=2;
    boolean myProfile;
    Object peerColor, resourcesProvider;
    int dp(int value) {return value;}
    int radius() {
        return dp(50);
    }

    private void updateTtlIcon() {}
    public int getThemedColor(int key) {
        return Theme.getColor(key, resourcesProvider);
    }
    class Sink {
        int value;
        void setActionsColor(int c,boolean peer) {value=c;}
        void setButtonColor(int c,boolean peer) {value=c;}
        int set(int c) {return c;}
        float set(boolean on) {return on ? 1f : 0f;}
    }
    Sink actionsView=new Sink(), musicView=new Sink(), buttonsGlass=new Sink();
    class Top {
        int btnColor=43,currentColor=4,color1=5,color2=6,center;
        boolean hasColorById;
        int playProfileAnimation=0;
        float avatarAnimationProgress=0,progress;
        Sink color1Animated=new Sink(),color2Animated=new Sink(),hasColorAnimated=new Sink();
        private void updateBackgroundPaint() {
            final int color1 = color1Animated.set(this.color1);
            final int color2 = color2Animated.set(this.color2);
            actionsView.setActionsColor(btnColor, hasColorById);
            musicView.setButtonColor(btnColor, hasColorById);
            buttonsGlass.setButtonColor(btnColor, hasColorById);
            center=color2;
        }
        void draw() {
                updateBackgroundPaint();
                final float progressToGradient = (playProfileAnimation == 0 ? 1f : avatarAnimationProgress) * hasColorAnimated.set(hasColorById);
                progress=progressToGradient;
        }
    }
    Top topView=new Top();
    void setup() {
        buttonsGlass.setButtonColor(topView.btnColor, topView.hasColorById);
    }
    public static void main(String[] args) {
        Check c=new Check();
        for(int i=0; i<32; i++) {
            c.myProfile=(i&1)!=0;
            Theme.dark=(i&2)!=0;
            VentryStyle.enabled=(i&4)!=0;
            c.peerColor=(i&8)!=0 ? new Object() : null;
            c.currentAccount=(i&16)!=0 ? 1:2;
            c.topView.hasColorById=c.peerColor!=null;
            boolean custom=c.myProfile && VentryStyle.enabled && c.peerColor==null && c.currentAccount==2;
            int accent=VentryStyle.accent(c.currentAccount,Theme.dark);
            int tint=custom ? Theme.multAlpha(accent,.20f) : 43;
            c.setup();
            assert c.buttonsGlass.value==tint;
            c.topView.draw();
            assert c.radius()==(custom?25:50);
            assert c.actionsView.value==tint && c.musicView.value==tint && c.buttonsGlass.value==tint;
            assert c.topView.center==(custom ? accent : 6);
            assert c.topView.progress==((custom || c.peerColor!=null) ? 1f : 0f);
            assert c.getThemedColor(2)==(custom ? accent:19);
            assert c.getThemedColor(1)==(custom ? 0xff294fca:19);
            assert c.getThemedColor(3)==19;
        }
    }
}
'''

if __name__ == '__main__':
    unittest.main()
