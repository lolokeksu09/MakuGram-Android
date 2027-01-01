# SPDX-License-Identifier: GPL-3.0-only
"""Exercise the actual Java branches produced by the style overlay."""
import pathlib
import subprocess
import sys
import tempfile
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
import runtime3
import visual3


class VisualTest(unittest.TestCase):
    def run_java(self, source):
        with tempfile.TemporaryDirectory() as output:
            test = pathlib.Path(output) / 'Check.java'
            test.write_text('package org.telegram.ventrygram;\n' + source, encoding='utf-8')
            subprocess.run(['javac', '--release', '17', '-d', output, test], check=True)
            subprocess.run(['java', '-ea', '-cp', output, 'org.telegram.ventrygram.Check'], check=True)

    def test_black_leaves_non_background_and_alpha_intact(self):
        source = '''class VentryStyle {static boolean on; static boolean activeBlack(){return on;}}
class Color {
    static int red(int c){return c>>16 & 255;}
    static int green(int c){return c>>8 & 255;}
    static int blue(int c){return c & 255;}
}
class Check {
    static final int key_windowBackgroundWhite=1, key_windowBackgroundGray=2, key_actionBarDefault=3;
    static int currentColors;
    static Check currentTheme = new Check();
    boolean dark = true;
    boolean isDark(){return dark;}
    static int getColorFromTable(int argb, int key, boolean[] flag){flag[0]=true; return argb;}
    static int color(int key, boolean[] isDefault) {
        return getColorFromTable(currentColors, key, isDefault);
    }
    public static void main(String[] args) {
        for(int key=1; key<=4; key++) {
            boolean[] def = {false};
            VentryStyle.on=false;
            currentColors=0x774f4f4f;
            assert color(key, def)==currentColors;
            VentryStyle.on=true;
            def[0]=false;
            assert color(key, def)==(key==4?currentColors:0x77000000);
            assert def[0];
            currentTheme.dark = false; // a light theme can have a very dark action bar
            assert color(key, def)==currentColors;
            currentTheme.dark = true;
            for(int bright : new int[]{0xff500000,0xff005000,0xff000050,0xffffffff}) {
                currentColors=bright;
                assert color(key, def)==bright;
            }
        }
    }
}'''
        patched = visual3.theme(source)
        self.assertNotIn('prefs(', patched)
        self.run_java(patched)
        for bad in (source + source, patched):
            with self.assertRaises(ValueError):
                visual3.theme(bad)

    def test_dialog_flags_and_selection_mode(self):
        source = '''class VentryStyle { static void activate(int account){} }
class Port120 {
    static int bits;
    static boolean flag(int account,String name,boolean fallback) {
        return (bits & switch(name) {
            case "v3CleanStories" -> 1;
            case "v3CleanCompose" -> 2;
            case "v3CleanSearch" -> 4;
            default -> throw new Error();
        })!=0;
    }
}
class Parent { public void onResume(){} }
class Check extends Parent {
    static int currentAccount;
    boolean onlySelect, onlySelfStories, disabled, searchWas;
    java.util.List<Integer> makuHints(int a){return java.util.List.of(1);}
    static class Button {
        boolean visible;
        void setButtonVisible(boolean v, boolean a){visible=v;}
    }
    Button floatingButton3=new Button(), floatingButtonStories=new Button();
    public void onResume() {
        super.onResume();
    }
    void updateFloatingButtonVisibility(boolean animated) {
        boolean isVisible=true;
        floatingButton3.setButtonVisible(isVisible, animated);
        floatingButtonStories.setButtonVisible(isVisible, animated);
    }
    boolean stories() {
        onlySelfStories=true;
        final boolean newVisibility;
        if (org.telegram.ventrygram.VentrySettings.disableStories(org.telegram.messenger.ApplicationLoader.applicationContext, getUserConfig().getClientUserId())) {
            newVisibility=false;
        } else newVisibility=true;
        return onlySelfStories || newVisibility;
    }
    private boolean hasHints() {
        return !searchWas && !makuHints(currentAccount).isEmpty();
    }
    public static void main(String[] args) {
        Check c=new Check();
        for(int bits=0;bits<8;bits++) {
            Port120.bits=bits;
            c.onlySelect=false;
            c.onResume();
            assert c.floatingButton3.visible==((bits&2)==0);
            assert c.floatingButtonStories.visible==((bits&1)==0);
            assert c.stories()==((bits&1)==0);
            assert c.hasHints()==((bits&4)==0);
            c.onlySelect=true;
            c.onResume();
            assert c.floatingButton3.visible;
        }
    }
}'''
        result = visual3.search(visual3.dialogs(source))
        hooked = runtime3.patch(result, 'DialogsActivity')
        self.assertLess(hooked.index('VentryStyle.activate('), hooked.index('VentryTools.rate('))
        self.run_java(result.replace('org.telegram.ventrygram.VentrySettings.disableStories(org.telegram.messenger.ApplicationLoader.applicationContext, getUserConfig().getClientUserId())', 'disabled'))

    def test_cell_enables_only_pinned_draws(self):
        source = '''    private boolean makuCompactLayout;
        boolean compact = makuCompactEligible();
            final int avatarRadius;
            if (drawMonoforumAvatar) {
                avatarRadius = dp(28);
'''
        for spaces, draw in [(12, '//canvas.drawRect(-xOffset, 0, getMeasuredWidth(), getMeasuredHeight() - translateY'),
                             (20, '// canvas.drawRoundRect(rect, cornersRadius, cornersRadius')]:
            source += ('\n'+' '*spaces).join([
                'Theme.dialogs_pinnedPaint.setColor(Theme.getColor(Theme.key_chats_pinnedOverlay, resourcesProvider));',
                'Theme.dialogs_pinnedPaint.setAlpha((int) (Theme.dialogs_pinnedPaint.getAlpha() * (1f - rightFragmentOpenedProgress)));',
                draw+', Theme.dialogs_pinnedPaint);'])
        result = visual3.cell(source)
        self.assertEqual(result.count('if (ventryPinTint != 0) canvas.draw'), 2)
        self.assertEqual(result.count('VentryStyle.pinTint('), 1)
        self.assertIn('ventryRegularAvatar && !isTopic && customDialog == null', result)
        self.assertIn('avatarRadius = dp(ventryPinTint != 0 ? 17 : 28)', result)
        with self.assertRaises(ValueError):
            visual3.cell(result)

    def test_profile_only_regular_portraits_and_accents(self):
        source = '''        if (isTopic) return 0;
        return dp(50);
    }

    private void updateTtlIcon() {}
    public int getThemedColor(int key) {
        return Theme.getColor(key, resourcesProvider);
    }'''
        result = visual3.profile(source)
        self.assertIn('if (isTopic) return 0;', result)
        self.assertIn('VentryStyle.profile(currentAccount) ? 25 : 50', result)
        self.assertIn('key == Theme.key_profile_actionBackground || key == Theme.key_windowBackgroundWhiteBlueText', result)
        self.assertIn('return Theme.getColor(key, resourcesProvider);', result)


if __name__ == '__main__':
    unittest.main()
