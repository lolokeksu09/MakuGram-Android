"""JVM tests exercise production schedule, read guards and foreground aggregates on a controlled clock."""
from pathlib import Path
import subprocess
import tempfile
import unittest

SRC = Path(__file__).resolve().parents[1] / 'src/org/telegram/ventrygram'


class Control20(unittest.TestCase):
    def test_control_runtime(self):
        with tempfile.TemporaryDirectory() as work:
            folder = Path(work)
            sources = []
            for name, end in [('VentryControlPolicy', None), ('VentryFocus', '    private static String name('),
                              ('VentryGhost', '    static void status('), ('VentryInsights', '    private static String duration(')]:
                src = (SRC / (name + '.java')).read_text()
                if end:
                    extra = ''
                    if name == 'VentryFocus':
                        extra = src[src.index('    public static boolean silence('):src.index('    private static boolean eligible(')]
                    src = src[:src.index(end)] + extra + '}'
                java = '\n'.join(line for line in src.splitlines()
                                 if not line.startswith(('import org.telegram.', 'import android.', 'package ')))
                java = java.replace('System.currentTimeMillis()', 'Clock.now').replace('Calendar.getInstance()', 'Clock.calendar()')
                (folder / (name + '.java')).write_text(java)
                sources.append(name + '.java')
            # Use the same visibility rules in the runtime test and in each peer picker.
            tools = (SRC / 'VentryChatActions.java').read_text()
            rules = tools[tools.index('    static final class Rules'):tools.index('    private static int number(')]
            projection = tools[tools.index('    static final class Visibility'):tools.index('        private boolean protectedSource(')]
            (folder / 'Probe.java').write_text(FIXTURE + '\nclass VentryChatActions {\n' + rules + projection + '}}')
            subprocess.run(['javac', '--release', '17', '-d', work, 'Probe.java', *sources], cwd=work, check=True)
            subprocess.run(['java', '-ea', '-cp', work, 'Probe'], check=True)


FIXTURE = """
import java.util.*;
import java.time.*;
class Clock {
    static long now;
    static Calendar calendar() {
        Calendar local=Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        local.setTimeInMillis(now);
        return local;
    }
    static void at(String hm) { now=Instant.parse("2026-12-31T"+hm+":00Z").toEpochMilli(); }
}
class SystemClock {static long elapsedRealtime(){return Clock.now;}}
class UserConfig { static int selectedAccount=0; }
class SharedPreferences {
    final Map<String,Object> data=new HashMap<>();
    String getString(String k, String def){return (String)data.getOrDefault(k,def);}
    boolean contains(String k){return data.containsKey(k);}
    boolean getBoolean(String k,boolean b){return (Boolean)data.getOrDefault(k,b);}
    long getLong(String k,long b){return (Long)data.getOrDefault(k,b);}
    int getInt(String k,int b){return (Integer)data.getOrDefault(k,b);}
    @SuppressWarnings("unchecked") Set<String> getStringSet(String k, Set<String> fallback){
        return (Set<String>) data.getOrDefault(k,fallback);
    }
    Editor edit(){return new Editor();}
    class Editor {
        Editor putString(String k, String v){data.put(k,v);return this;}
        Editor putLong(String k,long value){data.put(k,value);return this;}
        Editor putInt(String k,int value){data.put(k,value);return this;}
        void apply(){}
    }
}
class VentryControl {
    static SharedPreferences[] owners={new SharedPreferences(),new SharedPreferences()};
    static SharedPreferences prefs(int a){return a==UserConfig.selectedAccount ? owners[a] : null;}
}
class AndroidUtilities {
    static Runnable callback;
    static long delay;
    static void runOnUIThread(Runnable task,long ms){ callback=task; delay=ms; }
    static void cancelRunOnUIThread(Runnable task){ if(callback==task)callback=null; }
    static void next(){Runnable task=callback;callback=null; Clock.now+=delay; task.run();}
}
class Port120 {
    static boolean ghost(int a, String key){return VentryControl.owners[a].getBoolean(key,false);}
    static long owner(int a){return 35L+a;}
}
class HiddenStore {
    static SharedPreferences prefs(Object c,long id){return VentryControl.owners[(int)id-35];}
    static boolean hiddenUsersEnabled(Context c,long id,HiddenUsers.Mode m){return true;}
    static HiddenUsers hiddenUsers(Context c,long id,HiddenUsers.Mode m){return new HiddenUsers();}
}
class DesktopOptions { static String TIMER_ACTIVE="v3GhostTimerActive"; }
class Context {}
class ApplicationLoader { static Context applicationContext=new Context(); }
class DialogObject {
    static boolean isUserDialog(long did){return did>0&&did<999999;}
    static boolean isEncryptedDialog(long did){return did>=999999;}
    static boolean isChatDialog(long did){return did<0;}
}
class UserObject { static long VERIFY=216, OAUTH=217; static boolean isService(long did){return did==218;} }
class VentryVault {static Set<String> ids(SharedPreferences p){return p.getStringSet("vault",Set.of());}}
class PrivacyPolicy {
    static Set<Long> hiddenDialogs(String s){return s.isEmpty() ? Set.of() : Set.of(Long.parseLong(s));}
}
class VentryDialogs { static Set<String> secretIds(int a){return Set.of("88");} }
class TLGen_User {boolean bot,deleted;}
class MessagesController {
    static MessagesController getInstance(int a){return new MessagesController();}
    TLGen_User getUser(long did){ TLGen_User u=new TLGen_User();u.bot=did==99;return u; }
}
class HiddenUsers {enum Mode {MASK,FULL} static HiddenUsers empty(){return new HiddenUsers();}}
class VentrySettings {
    static SharedPreferences prefs(Context c,long id){return HiddenStore.prefs(c,id);}
    static boolean matchesHiddenPeer(HiddenUsers h,int a,long owner,long did){return did==77;}
}
public class Probe {
    static void expect(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args) {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        SharedPreferences p=VentryControl.owners[0], q=VentryControl.owners[1];
        Clock.at("08:59");
        expect(!VentryControlPolicy.valid(0,0)&&!VentryControlPolicy.valid(1440,60));
        expect(!VentryControlPolicy.inWindow(60,0,60));
        expect(!VentryControlPolicy.overlap(540,1080,1080,1320));
        expect(VentryControlPolicy.overlap(1320,420,60,120));
        expect(VentryControlPolicy.overlap(1200,100,1320,420));
        expect(!VentryControlPolicy.overlap(1320,420,420,540));
        expect(!VentryControlPolicy.temporary(1,1+31*60_000L));
        VentryFocus.Watch watch=new VentryFocus.Watch();
        int[] changed={0};
        watch.start(0,()->changed[0]++);
        expect(AndroidUtilities.callback==null);
        for(int i=0;i<3;i++)p.data.put("v20FocusEnabled"+i,true);
        Map<String,Object> saved=new HashMap<>(p.data);
        watch.start(0,()->changed[0]++);
        expect(!VentryFocus.hide(0,VentryFocus.STORIES));
        AndroidUtilities.next();
        expect(changed[0]==1&&VentryFocus.hide(0,VentryFocus.STORIES)&&VentryFocus.hide(0,VentryFocus.HINTS));
        expect(!VentryFocus.hide(0,VentryFocus.COMPOSE));
        Clock.at("17:59");AndroidUtilities.next();
        expect(changed[0]==2&&!VentryFocus.hide(0,VentryFocus.STORIES)&&VentryFocus.hide(0,VentryFocus.HINTS));
        Clock.at("21:59");AndroidUtilities.next();
        expect(changed[0]==3&&VentryFocus.hide(0,VentryFocus.COMPOSE));
        Clock.at("00:01");expect(VentryFocus.hide(0,VentryFocus.COMPOSE));
        Clock.at("07:00");expect(!VentryFocus.hide(0,VentryFocus.COMPOSE));
        watch.stop();expect(AndroidUtilities.callback==null&&saved.equals(p.data));
        p.data.put("v20FocusUntil",Clock.now+3000);
        watch.start(0,()->changed[0]++);
        expect(VentryFocus.hide(0,VentryFocus.STORIES));AndroidUtilities.next();
        expect(changed[0]==4&&!VentryFocus.hide(0,VentryFocus.STORIES));watch.stop();

        q.data.put("v20FocusUntil",Clock.now+3000);
        q.data.put("v30FocusOptions0",8);
        q.data.put("v30FocusExceptions",Set.of("42","-33"));
        // Slot 1 is in the background. Its quiet delivery must not follow the active account.
        expect(VentryFocus.silence(1,43,true,false));
        expect(!VentryFocus.silence(1,42,true,false) && !VentryFocus.silence(1,-33,false,true));
        expect(!VentryFocus.silence(0,43,true,false));
        expect(!VentryFocus.silence(1,777000,true,false));
        q.data.put("v30FocusOptions0",40);
        expect(!VentryFocus.silence(1,-44,false,true) && VentryFocus.silence(1,-44,false,false));
        Clock.now+=3000;
        expect(!VentryFocus.silence(1,-44,false,false));
        q.data.clear();

        expect(!VentryGhost.blockRead(0,42));
        p.data.put("ghostMarkRead",true);expect(VentryGhost.blockRead(0,42));
        p.data.put("v20ReadExceptions",Set.of("42","77","88","99","-5","35","777000","1000000"));
        expect(!VentryGhost.blockRead(0,42));
        for(long deny:new long[]{77,88,99,-5,35,777000,1000000,43})expect(VentryGhost.blockRead(0,deny));
        p.data.put("hiddenDialogIds","42");
        expect(!VentryGhost.blockRead(0,42));
        p.data.put("hideDialogsInSearch",true);
        expect(VentryGhost.blockRead(0,42));
        p.data.put("hiddenDialogIds","invalid");
        expect(VentryGhost.blockRead(0,42));
        p.data.remove("hideDialogsInSearch");
        expect(!VentryGhost.blockRead(0,42));
        p.data.put("vault",Set.of("42"));
        expect(VentryGhost.blockRead(0,42));
        p.data.remove("vault");
        var visibility=new VentryChatActions.Visibility(ApplicationLoader.applicationContext,0,35);
        for(long denied:new long[]{77,88,777000,216,217,218,1000000,0})expect(!visibility.visible(denied));
        expect(visibility.visible(42)&&visibility.visible(-7));
        for(String key:List.of("streamerMode","v3GhostTimerActive","v3ProfileBaseline")){
            p.data.put(key,true);expect(VentryGhost.blockRead(0,42));p.data.remove(key);
        }
        UserConfig.selectedAccount=1;
        expect(VentryGhost.blockRead(0,42));
        UserConfig.selectedAccount=0;
        expect(!VentryControlPolicy.allowReceipt(1,2,42,true,false,true));
        p.data.clear();
        VentryInsights.resume(0);VentryInsights.chatVisible(0);VentryInsights.pause();
        expect(p.data.isEmpty()&&AndroidUtilities.callback==null);
        p.data.put("v20Insights",true);
        Clock.at("23:59");Clock.now+=50000;
        int previous=VentryControlPolicy.slot(Clock.calendar());
        VentryInsights.resume(0);VentryInsights.chatVisible(0);
        Clock.now+=20000;VentryInsights.chatVisible(0);VentryInsights.pause();
        int current=VentryControlPolicy.slot(Clock.calendar());
        expect(p.getLong("v20Time"+previous,0)==10000&&p.getLong("v20Time"+current,0)==10000);
        expect(p.getInt("v20ChatViews"+previous,0)==1&&p.getInt("v20ChatViews"+current,0)==1);
        expect(p.getInt("v20Day"+current,0)==2027001);
        expect(AndroidUtilities.callback==null);
        Clock.now+=7*86400000L;
        VentryInsights.resume(0);AndroidUtilities.next();VentryInsights.pause();
        expect(p.getLong("v20Time"+current,0)==60000&&p.getInt("v20ChatViews"+current,0)==0);
        UserConfig.selectedAccount=1;VentryInsights.resume(1);VentryInsights.chatVisible(1);VentryInsights.pause();
        expect(q.data.isEmpty());
    }
}
"""
