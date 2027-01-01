"""Run production Insights aggregation on a controllable civil and monotonic clock."""
from pathlib import Path
import os
import subprocess
import tempfile
import unittest

SRC = Path(__file__).resolve().parents[1] / 'src/org/telegram/ventrygram'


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
    String getString(String k, String def){return (String)data.getOrDefault(k,def);}
    boolean contains(String k){return data.containsKey(k);}
    boolean getBoolean(String k,boolean b){return (Boolean)data.getOrDefault(k,b);}
    long getLong(String k,long b){return (Long)data.getOrDefault(k,b);}
    int getInt(String k,int b){return (Integer)data.getOrDefault(k,b);}
    Editor edit(){return new Editor();}
    class Editor {
        Editor putString(String k, String v){data.put(k,v);return this;}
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
        int first = VentryControlPolicy.historySlot(Clock.local());
        VentryControlPolicy.Hours hours = VentryControlPolicy.Hours.read(p.getString("v30Hours"+first,""));
        assert hours.time[0]==30000 && hours.views[0]==1;
        assert p.getLong("v30Time"+first,0)==30000 && p.getInt("v30Views"+first,0)==1;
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

        UserConfig.selectedAccount=0;
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        Clock.wall=Instant.parse("2026-12-31T23:59:58.900Z").toEpochMilli();
        VentryInsights.resume(0);
        VentryInsights.chatVisible(0);
        int lastYear=VentryControlPolicy.historySlot(Clock.local());
        Clock.jump(3100);
        VentryInsights.chatVisible(0);
        VentryInsights.pause();
        int thisYear=VentryControlPolicy.historySlot(Clock.local());
        assert thisYear==(lastYear+1)%30;
        hours=VentryControlPolicy.Hours.read(p.getString("v30Hours"+lastYear,""));
        assert hours.time[23]==1100 && hours.views[23]==1;
        hours=VentryControlPolicy.Hours.read(p.getString("v30Hours"+thisYear,""));
        assert hours.time[0]==2000 && hours.views[0]==1;
        Clock.wall=Instant.parse("2027-01-01T04:59:57Z").toEpochMilli();
        VentryInsights.resume(0);
        Clock.jump(4000);
        VentryInsights.chatVisible(0);
        VentryInsights.pause();
        hours=VentryControlPolicy.Hours.read(p.getString("v30Hours"+thisYear,""));
        assert hours.time[4]==3000 && hours.time[5]==1000 && hours.views[5]==1;
        assert p.getLong("v30Time"+thisYear,0)==6000 && p.getInt("v30Views"+thisYear,0)==2;
        for(int i=1;i<=30;i++) {
            Clock.jump(86_400_000);
            VentryInsights.resume(0);
            VentryInsights.chatVisible(0);
            Clock.jump(5000);
            VentryInsights.pause();
            assert VentryControlPolicy.historySlot(Clock.local())==(thisYear+i)%30;
        }
        assert p.getLong("v30Time"+thisYear,0)==5000 && p.getInt("v30Views"+thisYear,0)==1;
        hours=VentryControlPolicy.Hours.read(p.getString("v30Hours"+thisYear,""));
        assert hours.time[0]==0 && hours.time[5]==5000 && hours.views[5]==1 && hours.views[0]==0;
        assert VentryControlPolicy.Hours.read(hours.encode()).encode().equals(hours.encode());
        assert VentryControlPolicy.Hours.read(hours.encode()+",").time[5]==0;
        assert VentryControlPolicy.Hours.read(hours.encode().replace("5000","-1")).time[5]==0;

        // A repeated hour on DST fall-back should contribute its full two real hours.
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"));
        Clock.wall=Instant.parse("2023-11-05T05:00:00Z").toEpochMilli();
        VentryInsights.resume(0);
        Clock.jump(7_200_000);
        VentryInsights.pause();
        int folded=VentryControlPolicy.historySlot(Clock.local());
        hours=VentryControlPolicy.Hours.read(p.getString("v30Hours"+folded,""));
        assert hours.time[1]==7_200_000L && hours.time[2]==0;
        Clock.wall=Instant.parse("2024-03-10T06:30:00Z").toEpochMilli();
        VentryInsights.resume(0);
        Clock.jump(3_600_000);
        VentryInsights.pause();
        int skipped=VentryControlPolicy.historySlot(Clock.local());
        hours=VentryControlPolicy.Hours.read(p.getString("v30Hours"+skipped,""));
        assert hours.time[1]==1_800_000L && hours.time[2]==0 && hours.time[3]==1_800_000L;
        // A 2.1 summary remains visible in monthly totals after the weekday slot is reused.
        UserConfig.selectedAccount=1;
        q.data.put("v20Insights",true);
        Calendar old=Clock.local();
        old.add(Calendar.DAY_OF_YEAR,-6);
        int week=VentryControlPolicy.slot(old), month=VentryControlPolicy.historySlot(old);
        q.data.put("v20Day"+week,VentryControlPolicy.dayKey(old));
        q.data.put("v20Time"+week,90000L);
        q.data.put("v20ChatViews"+week,3);
        VentryInsights.resume(1);
        VentryInsights.pause();
        Clock.jump(86_400_000);
        VentryInsights.resume(1);
        Clock.jump(4000);
        VentryInsights.pause();
        assert q.getLong("v20Time"+week,0)==4000;
        assert q.getLong("v30Time"+month,0)==90000 && q.getInt("v30Views"+month,0)==3;
        assert q.getString("v30Hours"+month,"").isEmpty();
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
'Fixture': '''package org.telegram.ventrygram;
import android.widget.*;
class VentryControl { static android.content.SharedPreferences prefs(int a){return null;} }
class VentryStyle {static int surface(int a,int c){return c;} static int text(int a,int c){return c;}
   static int radius(int a,int fallback){return fallback;} }
class VentrySettingsActivity {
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
