"""Focus uses the selected local start day, preserving daily 2.0 schedules and timers."""
from pathlib import Path
import os
import subprocess
import tempfile
import unittest

SRC = Path(__file__).resolve().parents[1] / 'src/org/telegram/ventrygram'


class Focus21(unittest.TestCase):
    def test_calendar_and_timers(self):
        with tempfile.TemporaryDirectory() as work:
            folder = Path(work)
            policy = (SRC / 'VentryControlPolicy.java').read_text()
            focus = (SRC / 'VentryFocus.java').read_text().split('    private static String name(')[0] + '}'
            for name, source in [('VentryControlPolicy', policy), ('VentryFocus', focus)]:
                source = source.replace('System.currentTimeMillis()', 'clock.now')
                (folder / (name + '.java')).write_text('\n'.join(line for line in source.splitlines()
                    if not line.startswith(('import org.telegram.', 'import android.', 'package '))))
            (folder/'Test.java').write_text(PROBE)
            subprocess.run(['javac', '--release', '17', 'Test.java', 'VentryControlPolicy.java',
                            'VentryFocus.java'], cwd=work, check=True)
            subprocess.run(['java', '-ea', '-cp', work, 'Test'], cwd=work, check=True)

    def test_native_widgets(self):
        platforms = Path(os.environ.get('ANDROID_HOME') or os.environ.get('ANDROID_SDK_ROOT') or '/nonexistent')/'platforms'
        choices = sorted(platforms.glob('android-*/android.jar'))
        if not choices:
            self.skipTest('No Android platform jar')
        with tempfile.TemporaryDirectory() as work:
            folder = Path(work)
            for name, data in STUBS.items():
                (folder / name).write_text(data)
            subprocess.run(['javac', '--release', '17', '-cp', str(choices[-1]), '-d', work,
                            str(SRC/'VentryControlPolicy.java'), str(SRC/'VentryFocus.java'), *STUBS],
                            cwd=work, check=True)


PROBE = r"""
import java.util.*;
import java.time.*;
class clock {static long now;}
class SharedPreferences {
    final Map<String,Object> data = new HashMap<>();
    boolean getBoolean(String k,boolean b){return (Boolean)data.getOrDefault(k,b);}
    long getLong(String k,long b){return (Long)data.getOrDefault(k,b);}
    int getInt(String k,int b){return (Integer)data.getOrDefault(k,b);}
}
class VentryControl {
    static SharedPreferences p=new SharedPreferences();
    static SharedPreferences prefs(int a){return a == 0 ? p : null;}
}
class AndroidUtilities {
    static Runnable callback;
    static long delay;
    static void runOnUIThread(Runnable task,long ms){ callback=task; delay=ms; }
    static void cancelRunOnUIThread(Runnable task){ if(callback==task)callback=null; }
}
class Test {
    static boolean active(int t, int days, int start, int end) {
        for(int d=-1;d<7;d++) {
            int from = d*1440 + start, to = d*1440 + end + (start>end?1440:0);
            if((days & (1<<Math.floorMod(d,7)))!=0 && from <= t && t < to)return true;
        }
        return false;
    }
    public static void main(String[] args) {
        Random random = new Random(5139);
        for(int i=0;i<1000;i++){
            int a=1+random.nextInt(127), b=1+random.nextInt(127);
            int x=random.nextInt(1440), y=random.nextInt(1440), z=random.nextInt(1440), w=random.nextInt(1440);
            boolean actual=false;
            for(int t=0;t<10080;t++){
                if(active(t,a,x,y)&&active(t,b,z,w)){actual=true; break;}
            }
            assert VentryControlPolicy.weeklyOverlap(a,x,y,b,z,w)==actual;
            assert VentryControlPolicy.weeklyOverlap(b,z,w,a,x,y)==actual;
        }
        assert !VentryControlPolicy.weeklyOverlap(64,1320,420,1,420,480);
        assert VentryControlPolicy.weeklyOverlap(64,1320,420,1,419,480);
        assert !VentryControlPolicy.weeklyOverlap(1,1320,420,1,0,120);
        assert !VentryControlPolicy.weeklyOverlap(0,100,200,1,100,200);
        assert !VentryControlPolicy.weeklyOverlap(128,100,200,1,100,200);
        assert !VentryControlPolicy.weeklyOverlap(1,100,100,1,80,200);
        assert !VentryControlPolicy.weeklyOverlap(1,100,1500,1,80,200);
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        var p=VentryControl.p.data;
        p.put("v20FocusEnabled2",true);
        clock.now=Instant.parse("2027-01-04T06:59:00Z").toEpochMilli();
        assert VentryFocus.hide(0,VentryFocus.COMPOSE);
        p.put("v21FocusDays2",1);
        assert !VentryFocus.hide(0,VentryFocus.COMPOSE);
        p.put("v21FocusDays2",64);
        assert VentryFocus.hide(0,VentryFocus.COMPOSE);
        clock.now+=60_000;
        assert !VentryFocus.hide(0,VentryFocus.COMPOSE);
        long baseline=clock.now;
        // The autumn clock change repeats the hour. Both instances belong to Saturday's session.
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Berlin"));
        p.put("v21FocusDays2",32);
        clock.now=Instant.parse("2026-10-25T00:30:00Z").toEpochMilli();
        assert VentryFocus.hide(0,VentryFocus.COMPOSE);
        clock.now+=3600000;
        assert VentryFocus.hide(0,VentryFocus.COMPOSE);
        clock.now=Instant.parse("2026-10-25T06:00:00Z").toEpochMilli();
        assert !VentryFocus.hide(0,VentryFocus.COMPOSE);
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        clock.now=baseline;
        p.put("v21FocusDays2",64);
        p.put("v20FocusUntil",clock.now+30*60_000);
        assert VentryFocus.hide(0,VentryFocus.STORIES);
        assert !VentryFocus.hide(0,VentryFocus.COMPOSE);
        p.put("v20FocusUntil", clock.now+60*60_000);
        assert !VentryFocus.hide(0,VentryFocus.STORIES);
        p.put("v21FocusMinutes",60);
        p.put("v21FocusMode",1);
        assert !VentryFocus.hide(0,VentryFocus.STORIES)&&VentryFocus.hide(0,VentryFocus.HINTS);
        p.put("v21FocusMode",2);
        assert VentryFocus.hide(0,VentryFocus.COMPOSE)&&!VentryFocus.hide(1,VentryFocus.COMPOSE);
        p.put("v21FocusMode",3);
        assert VentryFocus.hide(0,VentryFocus.STORIES);
        p.put("v30FocusOptions3",12);
        assert !VentryFocus.hide(0,VentryFocus.STORIES) && VentryFocus.hide(0,VentryFocus.COMPOSE);
        assert VentryControlPolicy.silence(12,false,false);
        assert !VentryControlPolicy.silence(3,true,false) && !VentryControlPolicy.silence(-1,false,false);
        assert VentryControlPolicy.silence(24,false,true) && !VentryControlPolicy.silence(24,true,false);
        assert VentryControlPolicy.silence(40,true,false) && !VentryControlPolicy.silence(40,false,true);
        p.put("v21FocusMode",4);
        assert !VentryFocus.hide(0,VentryFocus.HINTS);
        p.put("v21FocusMode",0);
        p.put("v20FocusEnabled0",true);
        p.put("v20FocusStart0",390);
        int[] paints={0};
        var watch=new VentryFocus.Watch();
        watch.start(0,()->paints[0]++);
        clock.now+=3600000;
        AndroidUtilities.callback.run();
        assert paints[0]==1 && VentryFocus.hide(0,VentryFocus.STORIES);
        var stale=AndroidUtilities.callback;
        VentryControl.p=new SharedPreferences();
        stale.run();
        assert paints[0]==1 && !VentryFocus.hide(0,VentryFocus.HINTS);
        watch.stop();
        assert AndroidUtilities.callback==null;
    }
}
"""

STUBS = {
    'DialogObject.java': '''package org.telegram.messenger;
        public class DialogObject { public static boolean isUserDialog(long id){return true;}
        public static boolean isChatDialog(long id){return false;}
        public static String getName(int a,long id){return "";} }''',
    'TLGen_Dialog.java': '''package org.telegram.tlgen; public class TLGen_Dialog {public long id;}''',
    'MessagesController.java': '''package org.telegram.messenger;
        public class MessagesController {public static MessagesController getInstance(int a){return null;}
        public java.util.List<org.telegram.tlgen.TLGen_Dialog> getDialogs(int id){return null;} }''',
    'ApplicationLoader.java': """package org.telegram.messenger;
        public class ApplicationLoader { public static android.content.Context applicationContext; }""",
    'AndroidUtilities.java': '''package org.telegram.messenger;
        public class AndroidUtilities {public static int dp(float x){return 1;}
        public static void runOnUIThread(Runnable r){}
        public static void runOnUIThread(Runnable r,long t){}
        public static void cancelRunOnUIThread(Runnable r){}}''',
    'VentrySettingsActivity.java': '''package org.telegram.ventrygram;
        import android.content.*; import android.widget.*;
        abstract class VentrySettingsActivity {
            LinearLayout content; long userId;
            abstract int getCurrentAccount(); abstract boolean accountValid(); abstract boolean isPaused();
            abstract int accent(); abstract android.app.Activity getParentActivity();
            abstract String tr(String ru,String en); abstract TextView label(String t,boolean h);
            abstract void button(String t,Runnable r); abstract void refreshV3();
            abstract CheckBox toggle(String t,boolean on);
            abstract android.app.Dialog showDialog(android.app.Dialog d);
        }
        class LoadedDialogs {
            static java.util.Map<Long,org.telegram.tlgen.TLGen_Dialog> collect(org.telegram.messenger.MessagesController mc){
                return java.util.Collections.emptyMap();
            }
        }
        class Port120 {static long owner(int a) {return 1;}}
        class VentryChatActions {
            static class Visibility {
                Visibility(Context c, int account, long owner){}
                boolean visible(long did){return true;}
            }
            static boolean protectDialog(android.app.AlertDialog d,SharedPreferences p){return false;}
        }
        class HiddenUsers {enum Mode {MASK,FULL}}
        class VentrySettings {
            static HiddenUsers activeHiddenUsers(Object c,long id,HiddenUsers.Mode m){return null;}
            static boolean matchesHiddenPeer(HiddenUsers h,int a,long owner,long did){return false;}
            static boolean streamerForAccount(Context c,int a){return false;}
        }
        class HiddenStore {static SharedPreferences prefs(Context c, long u){return null;}}
        class VentryControl{static SharedPreferences prefs(int a){return null;}}'''
}
