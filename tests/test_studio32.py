# SPDX-License-Identifier: GPL-3.0-only
"""Tab order, both Telegram tab substitutions, per-account state and portable gestures."""
from pathlib import Path
import tempfile
import sys
sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'scripts'))
import studio32
import subprocess
import unittest
try:
    from .test_studio20 import PROBE, SRC
except ImportError:
    from test_studio20 import PROBE, SRC


class TabsTests(unittest.TestCase):
    def test_orders_and_settings(self):
        with tempfile.TemporaryDirectory() as work:
            folder = Path(work)
            sources = ['VentryStudioData.java', 'VentryStyle.java', 'VentryBackupData.java', 'VentryShortcuts.java']
            for name in sources:
                text = (SRC / name).read_text()
                (folder / name).write_text('\n'.join(line for line in text.splitlines()
                    if not line.startswith(('import android.', 'import org.telegram.', 'package '))))
            code = PROBE[:PROBE.index('public static void main(')] + CHECK
            # Execute the same native insertion used on the pinned Telegram source.
            code += studio32.bar(BAR).replace(studio32.STYLE, 'VentryStyle')
            (folder/'StudioTest.java').write_text(code)
            subprocess.run(['javac', '--release', '17', '-encoding', 'UTF-8', *sources, 'StudioTest.java'],
                            cwd=work, check=True)
            subprocess.run(['java', '-ea', '-cp', work, 'StudioTest'], cwd=work, check=True)


CHECK = r"""
    public static void main(String[] args) throws Exception {
        int[] original={1,0,2,3,4,5};
        SharedPreferences p=VentrySettings.settings;
        p.settings.put("studioPreset",2);
        Bar bar=new Bar();
        bar.create();
        bar.verify(original);
        Set<String> seen=new HashSet<>();
        for(int order=1;order<=24;order++) {
            VentryStudioData theme=VentryStudioData.defaults(2,1);
            theme.navOrder=order;
            theme.navIcons=1;
            assert theme.matches(theme.copy());
            String raw=new String(theme.encode(), US_ASCII);
            assert raw.startsWith("VentryGram Theme 4");
            assert theme.matches(parse(raw));
            reject(raw.replace("order="+order,"order=25"));
            reject(raw.replace("icons=1","icons=2"));
            int[] slots=VentryStyle.tabSlots(order);
            assert seen.add(Arrays.toString(slots));
            assert VentryStyle.tabCode(slots)==order;
            p.settings.put("studioNavOrder",order);
            p.settings.put("studioNavIcons",1);
            VentryStyle.activate(0);
            assert VentryStyle.tabIcons(0) && !VentryStyle.tabIcons(1);
            assert Arrays.equals(original,VentryStyle.mainTabs(1,original));
            int[] real=VentryStyle.mainTabs(0,original);
            assert real.length==6;
            bar.onResume();
            bar.verify(real);
            int layouts=bar.tabsView.layouts;
            bar.onResume();
            assert bar.tabsView.layouts==layouts;
            Bar nextBar=new Bar();
            nextBar.create();
            nextBar.verify(real);
            for(int contacts:new int[]{1,2})for(int settings:new int[]{3,4}) {
                int pos=0;
                for(int index:real) {
                    if(index==0||index==contacts||index==settings||index==5) {
                        assert new int[]{0,contacts,settings,5}[slots[pos++]]==index;
                    }
                }
                assert pos==4;
            }
        }
        assert seen.size()==24;
        p.settings.put("studioNavOrder",25);
        VentryStyle.activate(0);
        assert Arrays.equals(original,VentryStyle.mainTabs(0,original));
        assert Arrays.equals(new int[]{1,0,2,3,4,5},original);
        bar.onResume();
        bar.verify(original);
        Map<String,Object> settings=new HashMap<>();
        settings.put("studioPreset",2);settings.put("studioRadius",8);settings.put("studioOpacity",86);
        settings.put("studioAvatar",46);settings.put("studioMotion",90);settings.put("v3Accent",1);
        settings.put("studioNavOrder",24);settings.put("studioNavIcons",1);
        for(String key:new String[]{"v30Swipe","v30Tap","v30Work.hold"}) {
            for(int gesture=0;gesture<=7;gesture++) {
                settings.put(key,gesture);
                byte[] data=VentryBackupData.encode(settings);
                assert settings.equals(VentryBackupData.decode(new ByteArrayInputStream(data)));
            }
            settings.put(key,8);
            try { VentryBackupData.encode(settings); throw new AssertionError(key); }
            catch(IllegalArgumentException expected) {}
            settings.put(key,7);
        }
    }
}
"""

BAR = r"""
class Parent {
    public void onResume() {}
}
class Bar extends Parent {
    private static final int INDEX_CHATS = 0;
    private static final int INDEX_NEWS = 1;
    private static final int INDEX_CONTACTS = 2;
    private static final int INDEX_SETTINGS = 3;
    private static final int INDEX_CALLS = 4;
    private static final int INDEX_PROFILE = 5;
    private static final int[] TABS_ORDER={1,0,2,3,4,5};
    static class GlassTabView {void invalidate() {}}
    static class MainTabsLayout {
        int layouts;
        List<GlassTabView> children = new ArrayList<>();
        MainTabsLayout(Object context,Object provider){}
        int getChildCount() {return children.size();}
        void requestLayout(){layouts++;}
        GlassTabView getChildAt(int i){return children.get(i);}
        void bringChildToFront(GlassTabView tab){
            assert children.remove(tab);
            children.add(tab);
        }
    }
    int currentAccount=0;
    MainTabsLayout tabsView;
    GlassTabView[] tabs=new GlassTabView[6];
    void create() {
        Object context=null, resourceProvider=null;
        tabsView = new MainTabsLayout(context, resourceProvider);
        for (final int index : TABS_ORDER) {
            tabsView.children.add(tabs[index]=new GlassTabView());
        }
    }
    public void onResume() {
        super.onResume();
    }
    void verify(int[] order) {
        assert tabsView.getChildCount()==6;
        for(int i=0;i<6;i++)assert tabsView.getChildAt(i)==tabs[order[i]];
    }
}
"""


if __name__ == '__main__':
    unittest.main()
