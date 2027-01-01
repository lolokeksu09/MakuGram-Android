"""Studio 3.1 interchange, identity isolation and contrast of independently chosen tints."""
from pathlib import Path
import tempfile
import subprocess
import unittest
try:
    from .test_studio20 import PROBE, SRC
except ImportError:
    from test_studio20 import PROBE, SRC


class SurfaceTests(unittest.TestCase):
    def test_theme_roundtrip_and_contrast(self):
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
    static double luminosity(int c) {
        double light=.05;
        for(double w : new double[]{.0722,.7152,.2126}){
            double x=(c&255)/255.0;
            light+=w*(x<=.04045 ? x/12.92 : Math.pow((x+.055)/1.055,2.4));
            c>>>=8;
        }
        return light;
    }
    public static void main(String[] args) throws Exception {
        VentryStudioData style=VentryStudioData.defaults(5,1);
        style.inTint=0x44aaee;style.outTint=0xff0000;style.navTint=0x13ba52;
        style.previewSize=3;style.rowGap=4;
        String theme=new String(style.encode(),US_ASCII);
        assert theme.startsWith("VentryGram Theme 3");
        assert style.matches(parse(theme.replace("\n","\r\n")));
        assert style.copy().matches(style);
        reject(theme.replace("rowGap=4","rowGap=5"));
        reject(theme.replace("inTint=44AAEE","inTint=44AAEH"));
        reject(theme.replace("navTint=","other="));
        reject(theme.replace("Theme 3","Theme 2"));
        reject(theme+"junk");
        SharedPreferences p=VentrySettings.settings;
        p.settings.put("studioPreset",5);
        p.settings.put("studioInTint",style.inTint);
        p.settings.put("studioOutTint",style.outTint);
        p.settings.put("studioNavTint",style.navTint);
        p.settings.put("studioPreviewSize",3);
        p.settings.put("studioRowGap",4);
        VentryStyle.activate(0);
        assert VentryStyle.rowGap(0)==4 && VentryStyle.rowGap(1)==0;
        assert VentryStyle.previewSize(0)==16 && VentryStyle.previewSize(1)==0;
        for(boolean dark:new boolean[]{false,true}){
            assert VentryStyle.bubbleColor(0,true,dark,123)==VentryStyle.readableTint(style.outTint,dark,123);
            assert VentryStyle.bubbleColor(0,false,dark,123)==VentryStyle.readableTint(style.inTint,dark,123);
            assert VentryStyle.bubbleColor(1,false,dark,123)==123;
            assert VentryStyle.navigationColor(0,dark)==VentryStyle.readableAccent(style.navTint,dark,0);
            for (int rgb=0;rgb<=0xffffff;rgb+=0x3905) {
                int surface=VentryStyle.readableTint(rgb,dark,0);
                assert surface>>>24==255;
                for(int preset=1;preset<=5;preset++){
                    for(int role:new int[]{2,3,4}){
                        int ink=role==4?VentryStyle.readableAccent(rgb,dark,0):
                            VentryStyle.palette(preset,dark,role,100,0);
                        double a=luminosity(surface),b=luminosity(ink);
                        assert Math.max(a,b)/Math.min(a,b)>=4.5;
                    }
                }
            }
        }
        long stamp=VentryStyle.themeStamp();
        p.settings.put("studioInTint",0x1000000);
        VentryStyle.activate(0);
        assert VentryStyle.bubbleColor(0,false,true,123)==123;
        assert VentryStyle.themeStamp()!=stamp;
    }
}
"""

if __name__ == '__main__':
    unittest.main()
