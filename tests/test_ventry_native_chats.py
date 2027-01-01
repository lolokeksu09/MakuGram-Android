# SPDX-License-Identifier: GPL-3.0-only
"""Exercise the real compose tint and header eligibility with no Telegram account."""
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
import ventry_native_chats as hooks


class ChatDesignTest(unittest.TestCase):
    def test_title_and_story_overlays_are_preserved(self):
        source = """    private Drawable logoDrawable;
                logoDrawable = context.getResources().getDrawable(R.drawable.telegram_logo_2).mutate();
                SpannableStringBuilder ssb = new SpannableStringBuilder(getString(R.string.AppName));
                actionBar.setTitle(ssb, statusDrawable);
        floatingButton3 = new FragmentFloatingButton(context, resourceProvider);
        contentView.addView(dialogStoriesCell, LayoutHelper.createFrame(0));
        listViewTick();
        if (dialogStoriesCell != null) {
            dialogStoriesCell.onResume();
        }
"""
        patched = hooks.dialogs(source)
        self.assertEqual(patched.count('actionBar.setTitle('), 1)
        self.assertIn('actionBar.setTitle(ssb, statusDrawable);', patched)
        self.assertIn('dialogStoriesCell.setVentryLogo(new VentryWordmark(', patched)
        self.assertIn('dialogStoriesCell.refreshVentryLogo()', patched)
        self.assertIn('new SpannableStringBuilder(ventryMainChats() ? "VentryGram"', patched)
        draw = patched.split('void draw(android.graphics.Canvas canvas)', 1)[1].split('private Drawable logoDrawable;', 1)[0]
        self.assertIn('if (ventryMainChats())', draw)
        self.assertNotIn('ventryChatsStyled()', draw)
        self.assertIn('floatingButton3.updateColors()', patched)
        cell = hooks.stories('    ImageView telegramLogoView;')
        self.assertIn('telegramLogoView.setImageDrawable(logo)', cell)
        self.assertIn('getTextLogoColor()', cell)
        for bad in (source + source, patched):
            with self.assertRaises(ValueError):
                hooks.dialogs(bad)

    def test_colors_and_selection_context(self):
        # The port-verification job runs before the SDK installation. Exercise
        # the policy there as well, and compile the actual Drawable when available.
        jar = Path(os.environ.get("ANDROID_HOME", "")) / 'platforms/android-36/android.jar'
        members = hooks.MEMBERS
        probe_source = PROBE
        if not jar.is_file():
            members = members.split("    private final class VentryWordmark", 1)[0]
            probe_source = probe_source.replace("import android.graphics.drawable.Drawable;", "")
            probe_source = probe_source.replace("android.graphics.Typeface", "Object")
        with tempfile.TemporaryDirectory() as work:
            probe = Path(work) / 'Probe.java'
            probe.write_text(probe_source.replace('// MEMBERS', members), encoding='utf-8')
            cp = work + os.pathsep + str(jar) if jar.is_file() else work
            subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', work, str(probe)], check=True)
            subprocess.run(['java', '-ea', '-cp', cp, 'org.telegram.ventrygram.Probe'], check=True)


PROBE = """
package org.telegram.ventrygram;
import android.graphics.drawable.Drawable;
class VentryStyle {
    static boolean enabled;
    static boolean chats(int account){return enabled && account == 2;}
    static int accent(int account, boolean dark){return dark ? 100 : 200;}
}
class Theme {
    static final int key_chats_actionIcon=1, key_featuredStickers_addButton=2, key_featuredStickers_addButtonPressed=3;
    interface ResourcesProvider { int getColor(int key); default boolean isDark(){return true;} }
    static boolean isCurrentThemeDark(){return false;}
    static int getColor(int key,ResourcesProvider p){return p==null?-2:p.getColor(key);}
}
class ColorUtils {static int blendARGB(int a,int b,float f){return a+1;}}
class AndroidUtilities {static android.graphics.Typeface bold(){return null;}}
public class Probe {
    boolean onlySelect;
    int folderId, communityId, initialDialogsType, currentAccount=2;
    static final int DIALOGS_TYPE_DEFAULT=0;
    String searchString;
    Theme.ResourcesProvider resourceProvider;
    // MEMBERS
    void check() {
        assert ventryComposeColor(2)==-2;
        VentryStyle.enabled=true;
        assert ventryComposeColor(2)==200 && ventryComposeColor(1)==0xffffffff;
        resourceProvider=key -> -3;
        assert ventryComposeColor(2)==100 && ventryComposeColor(3)==101;
        assert ventryComposeColor(1)==0xff101521 && ventryComposeColor(9)==-3;
        for (int i=1;i<64;i++){
            onlySelect=(i&1)!=0; folderId=i&2; communityId=i&4; initialDialogsType=i&8;
            searchString=(i&16)==0 ? null:"search"; currentAccount=(i&32)==0 ? 2:1;
            assert !ventryChatsStyled() && ventryComposeColor(2)==-3;
        }
    }
    public static void main(String[] args) { new Probe().check(); }
}
"""

if __name__ == '__main__':
    unittest.main()
