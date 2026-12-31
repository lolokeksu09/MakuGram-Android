"""Run production Insights aggregation on a controllable civil and monotonic clock."""
from pathlib import Path
import os
import subprocess
import tempfile
import unittest

SRC = Path(__file__).resolve().parents[1] / 'src/org/telegram/makugram'


class InsightsTest(unittest.TestCase):
    def test_activity(self):
        with tempfile.TemporaryDirectory() as work:
            folder = Path(work)
            for name in ('VentryInsights', 'VentryControlPolicy'):
                text = (SRC / (name + '.java')).read_text()
                if name == 'VentryInsights':
                    text = text[:text.index('    private static String duration(')] + '}'
                java = '\n'.join(line for line in text.splitlines()
                                 if not line.startswith(('import org.telegram.', 'import android.', 'package ')))
                (folder / (name + '.java')).write_text(java.replace('Calendar.getInstance()', 'Clock.local()'))
            (folder/'Probe.java').write_text(FIXTURE)
            subprocess.run(['javac', '--release', '17', 'VentryControlPolicy.java', 'VentryInsights.java',
                            'Probe.java'], cwd=work, check=True)
            subprocess.run(['java', '-ea', '-cp', work, 'Probe'], cwd=work, check=True)

    def test_widget(self):
        sdk = Path(os.environ.get('ANDROID_HOME') or os.environ.get('ANDROID_SDK_ROOT') or '/nonexistent')
        platforms = sorted((sdk/'platforms').glob('android-*/android.jar'))
        if not platforms:
            self.skipTest('No Android platform jar')
        with tempfile.TemporaryDirectory() as work:
            for name, stub in STUBS.items():
                (Path(work) / (name + '.java')).write_text(stub)
            subprocess.run(['javac', '--release', '17', '-cp', str(platforms[-1]), '-d', work,
                            str(SRC/'VentryControlPolicy.java'), str(SRC/'VentryInsights.java'),
                            *(file + '.java' for file in STUBS)], cwd=work, check=True)


FIXTURE = """
import java.util.*;
import java.time.Instant;

class Clock {
    static long wall, elapsed;
    static Calendar local() {
        Calendar local=Calendar.getInstance();
        local.setTimeInMillis(wall);
        return local;
    }
    static void jump(long ms) { wall+=ms; elapsed+=ms; }
}
class SystemClock {static long elapsedRealtime(){return Clock.elapsed;}}
class UserConfig { static int selectedAccount; }
class SharedPreferences {
    final Map<String,Object> data=new HashMap<>();
    boolean contains(String k){return data.containsKey(k);}
    boolean getBoolean(String k,boolean b){return (Boolean)data.getOrDefault(k,b);}
    long getLong(String k,long b){return (Long)data.getOrDefault(k,b);}
    int getInt(String k,int b){return (Integer)data.getOrDefault(k,b);}
    Editor edit(){return new Editor();}
    class Editor {
        Editor putLong(String k,long v){data.put(k,v);return this;}
        Editor putInt(String k,int v){data.put(k,v);return this;}
        void apply(){}
    }
}
class VentryControl {
    static SharedPreferences[] owners={new SharedPreferences(),new SharedPreferences()};
    static SharedPreferences prefs(int a){return a==UserConfig.selectedAccount ? owners[a] : null;}
}
class AndroidUtilities {
    static Runnable callback;
    static void runOnUIThread(Runnable task,long ms){ callback=task; }
    static void cancelRunOnUIThread(Runnable task){ if(callback==task)callback=null; }
}
class Probe {
    public static void main(String[] args) {
        TimeZone.setDefault(TimeZone.getTimeZone("America/Havana"));
        SharedPreferences p=VentryControl.owners[0], q=VentryControl.owners[1];
        p.data.put("v20Insights",true);
        // Fall back at 01:00 to 00:00. First occurrence of 00:30 is already Sunday.
        Clock.wall=Instant.parse("2023-11-05T04:30:00Z").toEpochMilli();
        VentryInsights.resume(0);
        VentryInsights.chatVisible(0);
        Clock.jump(30000);
        VentryInsights.pause();
        assert p.getLong("v20Time0",0)==30000 && p.getInt("v20ChatViews0",0)==1;
        assert !p.contains("v20Day6");
        assert AndroidUtilities.callback==null;
        Clock.jump(90000);
        VentryInsights.chatVisible(0);
        VentryInsights.resume(0);
        Clock.jump(1000);
        VentryInsights.pause();
        assert p.getLong("v20Time0",0)==31000 && p.getInt("v20ChatViews0",0)==1;
        // A manual clock change does not add wall-clock hours or move prior views.
        Clock.wall=Instant.parse("2023-11-06T04:59:58Z").toEpochMilli();
        VentryInsights.resume(0);
        VentryInsights.chatVisible(0);
        Clock.elapsed+=3000;
        Clock.wall+=3600000;
        VentryInsights.pause();
        assert p.getInt("v20ChatViews0",0)==2 && p.getInt("v20ChatViews1",0)==0;
        assert p.getLong("v20Time0",0)+p.getLong("v20Time1",0)==34000;
        UserConfig.selectedAccount=1;
        VentryInsights.resume(1);
        VentryInsights.chatVisible(1);
        Clock.jump(7000);
        VentryInsights.pause();
        assert q.data.isEmpty();
    }
}
"""

STUBS = {
'UserConfig': 'package org.telegram.messenger; public class UserConfig {public static int selectedAccount;}',
'AndroidUtilities': '''package org.telegram.messenger;
public class AndroidUtilities {
    public static int dp(float v){return 0;}
    public static void runOnUIThread(Runnable r,long ms){}
    public static void cancelRunOnUIThread(Runnable r){}
}''',
'Theme': '''package org.telegram.ui.ActionBar;
public class Theme {public static int key_windowBackgroundWhite,key_windowBackgroundWhiteBlackText;}''',
'Fixture': '''package org.telegram.makugram;
import android.widget.*;
class VentryControl { static android.content.SharedPreferences prefs(int a){return null;} }
class VentryStyle {static int surface(int a,int c){return c;} static int text(int a,int c){return c;}
   static int radius(int a,int fallback){return fallback;} }
class MakuSettingsActivity {
    LinearLayout content;
    int getCurrentAccount(){return 0;}
    int getThemedColor(int key){return 0;}
    int accent(){return 0;}
    boolean accountValid(){return true;}
    String tr(String ru,String en){return ru;}
    CheckBox toggle(String t,boolean b){return null;}
    TextView label(String t,boolean b){return null;}
    void button(String t,Runnable r){}
    android.app.Activity getParentActivity(){return null;}
    void showDialog(android.app.Dialog d){}
    void refreshV3(){}
}'''
}
