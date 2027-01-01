"""Studio interchange, day/night palette contrast, account isolation and Android widget compile."""
import os
from pathlib import Path
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / 'src/org/telegram/ventrygram'


class StudioTest(unittest.TestCase):
    def test_schemes_and_style(self):
        with tempfile.TemporaryDirectory() as work:
            folder = Path(work)
            for name in ['VentryStudioData.java', 'VentryStyle.java']:
                text = (SRC / name).read_text()
                (folder / name).write_text('\n'.join(line for line in text.splitlines()
                    if not line.startswith(('import android.', 'import org.telegram.', 'package '))))
            (folder/'StudioTest.java').write_text(PROBE)
            subprocess.run(['javac', '--release', '17', 'VentryStudioData.java', 'VentryStyle.java',
                            'StudioTest.java'], cwd=work, check=True)
            subprocess.run(['java', '-ea', '-cp', work, 'StudioTest'], cwd=work, check=True)

    def test_android_views(self):
        platforms = Path(os.environ.get('ANDROID_HOME') or os.environ.get('ANDROID_SDK_ROOT') or '/nonexistent')/'platforms'
        choices = sorted(platforms.glob('android-*/android.jar'))
        if not choices:
            self.skipTest('No Android platform jar')
        with tempfile.TemporaryDirectory() as work:
            folder = Path(work)
            for file, text in STUBS.items():
                (folder / file).write_text(text)
            subprocess.run(['javac', '--release', '17', '-cp', str(choices[-1]), '-d', work,
                            *(str(SRC/f) for f in ('VentryStudioData.java', 'VentryStyle.java', 'VentryTabIcon.java',
                                                  'VentryStudio.java', 'VentryToggle.java')),
                            *STUBS], cwd=work, check=True)


PROBE = r"""
import java.io.*;
import java.util.*;
import static java.nio.charset.StandardCharsets.US_ASCII;
class SharedPreferences {
    Map<String, Integer> settings = new HashMap<>();
    boolean getBoolean(String key,boolean fallback){return fallback;}
    int getInt(String key,int fallback){return settings.getOrDefault(key, fallback);}
}
class ApplicationLoader { static Object applicationContext=new Object(); }
class UserConfig { static int selectedAccount=0; }
class Port120 { static long owner(int id) { return id==0?1:0; } }
class VentrySettings {
    static SharedPreferences settings = new SharedPreferences();
    static SharedPreferences prefs(Object c,long id){return settings;}
}
class StudioTest {
    static VentryStudioData parse(String raw) throws IOException {
        return VentryStudioData.decode(new ByteArrayInputStream(raw.getBytes(US_ASCII)));
    }
    static void reject(String raw) {
        try {
            parse(raw);
            throw new AssertionError(raw);
        } catch (IOException expected) {}
    }
    static double luma(int c) {
        double[] weights = {.0722,.7152,.2126};
        double sum = 0;
        for(int i=0;i<3;i++) {
            double channel = ((c >> i*8) & 255) / 255.0;
            sum += weights[i] * (channel <= .04045 ? channel/12.92 : Math.pow((channel+.055)/1.055, 2.4));
        }
        return sum+.05;
    }
    public static void main(String[] args) throws Exception {
        SharedPreferences p = VentrySettings.settings;
        VentryStyle.activate(0);
        assert p.settings.isEmpty() && VentryStyle.themeStamp()==0 && !VentryStyle.custom(0);
        assert VentryStyle.duration(0,200)==200 && VentryStyle.radius(0,18)==18;
        for (int id=1; id<=5; id++) for(int accent=0; accent<5; accent++) {
            VentryStudioData a = VentryStudioData.defaults(id,accent);
            String raw = new String(a.encode(), US_ASCII);
            VentryStudioData b = parse(raw.replace("\n","\r\n"));
            assert Arrays.equals(a.encode(), b.encode());
            reject(raw+"userId=5\n");
            reject(raw+raw);
            assert raw.startsWith("VentryGram Theme 2") && raw.contains("\ndensity=0\n");
            String legacy = raw.substring(0, raw.indexOf("hex=")).replace("Theme 2","Theme 1");
            assert parse(legacy).legacy && parse(legacy).matches(a);
            reject(legacy.replace("Theme 1","Theme 2"));
            reject(raw.replace("Theme 2","Theme 1"));
            reject(raw.replace("preset="+id,"preset=0"));
            reject(raw.replace("accent="+accent,"accent=5"));
            reject(raw.replace("radius="+a.values[0],"radius=3"));
            reject(raw.replace("avatar="+a.values[2],"avatar=57"));
            reject(raw.replace("opacity="+a.values[1],"opacity=101"));
            reject(raw.replace("motion="+a.values[3],"motion=151"));
            reject("x".repeat(300));
            for(boolean dark:new boolean[]{false,true}) for(int opacity:new int[]{55,100}) {
                int surface=VentryStyle.palette(id, dark, VentryStyle.SURFACE, opacity, accent);
                for (int role : new int[]{VentryStyle.TEXT, VentryStyle.MUTED, 4}) {
                    int color = role==4 ? (dark ? VentryStyle.NIGHT : VentryStyle.DAY)[accent]
                            : VentryStyle.palette(id,dark,role,opacity,accent);
                    double contrast = Math.max(luma(surface),luma(color))/Math.min(luma(surface),luma(color));
                    assert contrast>=4.5 : "contrast "+contrast+" palette="+id+" dark="+dark+" role="+role+" accent="+accent;
                }
            }
        }
        p.settings.put("studioPreset",5);
        p.settings.put("studioRadius",24);
        p.settings.put("studioAvatar",46);
        p.settings.put("studioOpacity",60);
        p.settings.put("studioMotion",0);
        VentryStyle.activate(0);
        assert VentryStyle.custom(0) && !VentryStyle.custom(1) && VentryStyle.themeStamp()!=0;
        assert VentryStyle.avatar(0,52)==46 && VentryStyle.radius(0,17)==24;
        assert VentryStyle.glassAlpha(0,200)==120 && VentryStyle.duration(0,430)==0;
        assert (VentryStyle.themeColor(0,0x99000000,true,2)>>>24)==0x99;
        UserConfig.selectedAccount=1;
        assert !VentryStyle.custom(0) && !VentryStyle.custom(1);
        assert VentryStyle.themeStamp()==0 && VentryStyle.avatar(0,52)==52;
        assert VentryStyle.surface(0,1234)==1234 && VentryStyle.muted(1,1111)==1111;
        UserConfig.selectedAccount=0;
        p.settings.put("studioPreset",99);
        VentryStyle.activate(0);
        assert !VentryStyle.custom(0);
    }
}
"""

STUBS = {
    'R.java': '''package org.telegram.messenger;
        public class R { public static class drawable {
            public static int msg_discussion, msg_contacts, msg_settings, msg_contact, input_smile, input_mic,
                msg_camera, msg_edit;
        } }''',
    'Theme.java': '''package org.telegram.ui.ActionBar;
        public class Theme { public static int key_windowBackgroundWhite;
        public static boolean isCurrentThemeDark(){return true;}
        public static void refreshThemeColors(boolean bg, boolean messages){} }''',
    'UserConfig.java': 'package org.telegram.messenger; public class UserConfig {public static int selectedAccount;}',
    'ApplicationLoader.java': '''package org.telegram.messenger;
        public class ApplicationLoader {public static android.content.Context applicationContext;}''',
    'AndroidUtilities.java': '''package org.telegram.messenger;
        public class AndroidUtilities {public static int dp(float x){return 1;}
        public static boolean isInternalUri(android.net.Uri u){return true;}
        public static void runOnUIThread(Runnable r){} }''',
    'VentrySettingsActivity.java': '''package org.telegram.ventrygram;
        import android.content.*; import android.widget.*;
        abstract class VentrySettingsActivity {
            long userId; LinearLayout content; int studioScene;
            abstract void themeOptions(SharedPreferences p);
            abstract void listOptions(SharedPreferences p);
            abstract void chatThemes();
            abstract void profileOptions(SharedPreferences p);
            abstract int getThemedColor(int key);
            abstract int getCurrentAccount(); abstract boolean accountValid(); abstract boolean isPaused();
            abstract android.app.Activity getParentActivity(); abstract void startActivityForResult(Intent i, int n);
            abstract String tr(String ru,String en); abstract TextView label(String t,boolean h);
            abstract void showDialog(android.app.Dialog d); abstract void button(String t,Runnable r); abstract void refreshV3();
        }
        class VentrySettings {static SharedPreferences prefs(Context c,long user){return null;}}
        class Port120 {static long owner(int a){return 0;}}
        class VentryTools {static boolean lite(Context c, long user){return false;}}'''
}
