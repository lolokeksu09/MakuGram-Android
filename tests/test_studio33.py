# SPDX-License-Identifier: GPL-3.0-only
"""Studio 3.3 native source policy, reversible message drafts and theme compatibility."""
from pathlib import Path
import tempfile
import subprocess
import unittest

try:
    from .test_studio20 import PROBE, SRC
except ImportError:
    from test_studio20 import PROBE, SRC


class Studio33Tests(unittest.TestCase):
    def test_glass_and_message_draft(self):
        with tempfile.TemporaryDirectory() as work:
            folder = Path(work)
            for name in ['VentryStudioData.java', 'VentryStyle.java']:
                text = (SRC / name).read_text()
                (folder / name).write_text('\n'.join(line for line in text.splitlines()
                    if not line.startswith(('import android.', 'import org.telegram.', 'package '))))
            code = PROBE[:PROBE.index('public static void main(')] + CHECK
            (folder/'StudioTest.java').write_text(code)
            subprocess.run(['javac', '--release', '17', 'VentryStudioData.java', 'VentryStyle.java',
                            'StudioTest.java'], cwd=work, check=True)
            subprocess.run(['java', '-ea', '-cp', work, 'StudioTest'], cwd=work, check=True)


CHECK = r"""
    public static void main(String[] args) throws Exception {
        VentryStudioData saved=VentryStudioData.defaults(5,1);
        saved.navOrder=24;
        byte[] old=saved.encode();
        assert parse(new String(old, US_ASCII)).glassMode == 0;
        SharedPreferences p=VentrySettings.settings;
        p.settings.put("studioPreset",5);
        Set<Long> stamps=new HashSet<>();
        for(int mode=0;mode<=2;mode++) {
            VentryStudioData draft=saved.copy();
            draft.glassMode=mode;
            String theme=new String(draft.encode(),US_ASCII);
            assert theme.startsWith(mode==0?"VentryGram Theme 4":"VentryGram Theme 5");
            assert draft.matches(parse(theme.replace("\n","\r\n")));
            assert draft.matches(draft.copy());
            if(mode>0) {
                assert !saved.matches(draft);
                reject(theme.replace("glass="+mode,"glass=3"));
                reject(theme.replace("glass="+mode,"glass=-1"));
                reject(theme+"glass=1\n");
                reject(theme.replace("Theme 5","Theme 4"));
            }
            p.settings.put("studioGlassMode",mode);
            VentryStyle.activate(0);
            assert VentryStyle.glassMode(0,false)==mode;
            assert VentryStyle.glassMode(0,true)==2;
            assert VentryStyle.glassMode(1,false)==0;
            assert stamps.add(VentryStyle.themeStamp());
            for(int i=0;i<3;i++) {
                for(int n=0;n<=(i==2?6:17);n++) {
                    draft.geometry(i,n);
                    assert draft.geometry(i)==n;
                    assert draft.matches(parse(new String(draft.encode(),US_ASCII)));
                }
                for(int n:new int[]{-1,i==2?7:18}) {
                    try {draft.geometry(i,n); throw new AssertionError();}
                    catch (IllegalArgumentException expected) {}
                }
            }
        }
        assert Arrays.equals(saved.encode(),old);
        p.settings.put("studioGlassMode",3);
        VentryStyle.activate(0);
        assert VentryStyle.glassMode(0,false)==0;
        p.settings.put("studioGlassMode",2);
        p.settings.put("studioPreset",0);
        VentryStyle.activate(0);
        assert VentryStyle.glassMode(0,false)==0;
    }
}
"""

if __name__ == "__main__":
    unittest.main()
