"""Run production preset transitions against in-memory owners and a deterministic UI queue."""
from pathlib import Path
import tempfile
import subprocess
import unittest

SRC = Path(__file__).resolve().parents[1] / 'src/org/telegram/ventrygram'


class VentryProfilesTest(unittest.TestCase):
    def test_owner_scoped_transitions(self):
        with tempfile.TemporaryDirectory() as work:
            folder = Path(work)
            for name in ('VentryProfiles', 'DesktopOptions'):
                src = (SRC / (name + '.java')).read_text()
                java = '\n'.join(line for line in src.splitlines()
                                 if not line.startswith(('import org.telegram.', 'import android.', 'package ')))
                java = (java.replace('android.app.AlertDialog', 'AlertDialog').replace('android.view.View', 'View')
                        .replace('android.R.string.cancel', '0').replace('org.telegram.messenger.SharedConfig', 'SharedConfig')
                        .replace('android.text.format.DateFormat.getTimeFormat(host.content.getContext())',
                                 'java.text.DateFormat.getTimeInstance()'))
                (folder / (name + '.java')).write_text(java)
            (folder / 'Probe.java').write_text(FIXTURE)
            subprocess.run(['javac', '--release', '17', '-d', work, 'Probe.java',
                            'VentryProfiles.java', 'DesktopOptions.java'], cwd=work, check=True)
            subprocess.run(['java', '-ea', '-cp', work, 'Probe'], check=True)


FIXTURE = """
import java.util.*;
class Context {}
class View {Context getContext(){return ApplicationLoader.applicationContext;}}
class SharedConfig {static boolean appLocked,isWaitingForPasscodeEnter;}
class Toast {
    static int LENGTH_SHORT=0,LENGTH_LONG=1;
    static Toast makeText(Context c,String label,int time){return new Toast();}
    void show(){}
}
class AlertDialog {
    interface Action {void click(AlertDialog dialog,int choice);}
    Action choices,confirm;
    String message;
    static class Builder {
        AlertDialog d=new AlertDialog();
        Builder(Context c){}
        Builder setTitle(String s){return this;}
        Builder setMessage(String s){d.message=s;return this;}
        Builder setNegativeButton(int id,Action a){assert a==null;return this;}
        Builder setPositiveButton(String label,Action a){d.confirm=a;return this;}
        Builder setItems(String[] labels,Action a){d.choices=a;return this;}
        AlertDialog create(){return d;}
    }
}
class ApplicationLoader { static Context applicationContext=new Context(); }
class UserConfig { static int selectedAccount=0; static final int MAX_ACCOUNT_COUNT=2; }
class SharedPreferences {
    final Map<String,Object> data=new HashMap<>();
    Map<String,Object> getAll(){return data;}
    boolean contains(String k){return data.containsKey(k);}
    boolean getBoolean(String k,boolean b){return (Boolean)data.getOrDefault(k,b);}
    long getLong(String k,long b){return (Long)data.getOrDefault(k,b);}
    int getInt(String k,int b){return (Integer)data.getOrDefault(k,b);}
    Editor edit(){return new Editor();}
    class Editor{
        Map<String,Object> delta=new HashMap<>();
        Editor putBoolean(String k,boolean v){delta.put(k,v);return this;}
        Editor putInt(String k,int v){delta.put(k,v);return this;}
        Editor putLong(String k,long v){delta.put(k,v);return this;}
        Editor remove(String k){delta.put(k,null);return this;}
        void apply(){delta.forEach((k,v)->{if(v==null)data.remove(k);else data.put(k,v);});}
    }
}
class VentrySettingsActivity{
    int getCurrentAccount(){return 0;}
    View content=new View();
    Map<String,Runnable> buttons=new HashMap<>();
    AlertDialog dialog;
    String tr(String ru,String en){return en;}
    void label(String s,boolean bold){}
    void button(String s,Runnable action){buttons.put(s,action);}
    boolean isPaused(){return false;}
    Context getParentActivity(){return content.getContext();}
    void showDialog(AlertDialog d){dialog=d;}
    void openV3(String key){throw new AssertionError();}
    void refreshV3(){}
    long userId=101;
    boolean accountValid(){return true;}
    int refresh;
    void refreshV3State(){refresh++;}
}
class VentrySettings {
    static SharedPreferences a=new SharedPreferences(),b=new SharedPreferences();
    static SharedPreferences prefs(Context context,long id) {
        SharedPreferences p=id==101?a:b;
        VentryProfiles.ensureTimer(id,p);
        return p;
    }
}
class Port120{
    static long first=101;
    static long owner(int i){return i==0?first:202;}
    static void ghostChanged(int a,long user,int from,int to){assert owner(a)==user;}
}
class NotificationCenter{
    static final int dialogsNeedReload=1;
    static NotificationCenter getInstance(int a){return new NotificationCenter();}
    void postNotificationName(int i,boolean v){}
}
class NotificationsController{
    static int changes;
    static NotificationsController getInstance(int a){return new NotificationsController();}
    void showNotifications(){changes++;}
}
class AndroidUtilities{
    static List<Runnable> tasks=new ArrayList<>(),posted=new ArrayList<>();
    static void cancelRunOnUIThread(Runnable r){tasks.remove(r);}
    static void runOnUIThread(Runnable r,long delay){assert delay>0;tasks.add(r);}
    static void runOnUIThread(Runnable r){posted.add(r);}
    static void drain(){while(!posted.isEmpty())posted.remove(0).run();}
}
public class Probe {
    static boolean preset(String name){return VentryProfiles.apply(0,101,name);}
    static boolean timer(int n){return VentryProfiles.timer(0,101,n);}
    static void expire(SharedPreferences p){
        p.edit().putLong("v3GhostUntil",System.currentTimeMillis()-1000).apply();
        VentryProfiles.ensureTimer(101,p);
        VentryProfiles.ensureTimer(101,p);
        assert AndroidUtilities.posted.size()==1;
        AndroidUtilities.drain();
    }
    static void confirmExit(SharedPreferences p){
        for(boolean quick:new boolean[]{false,true})for(boolean normal:new boolean[]{false,true}){
            p.data.clear();
            assert preset("streamer") && timer(15);
            VentrySettingsActivity ui=new VentrySettingsActivity();
            Map<String,Object> before=new HashMap<>(p.data);
            int notices=NotificationsController.changes;
            Runnable tap;
            if(quick){
                VentryProfiles.quick(ui);
                tap=()->{ui.buttons.get("Switch privacy mode").run();ui.dialog.choices.click(ui.dialog,normal?2:0);};
            }else{
                VentryProfiles.render(ui);
                tap=ui.buttons.get(normal?"Normal":"Private");
            }
            tap.run();
            assert ui.dialog.message.contains("Masking") && ui.dialog.message.contains("timer");
            ui.dialog=null; // user cancels
            assert p.data.equals(before) && NotificationsController.changes==notices;
            tap.run();
            UserConfig.selectedAccount=1;
            ui.dialog.confirm.click(ui.dialog,0);
            assert p.data.equals(before) && NotificationsController.changes==notices;
            UserConfig.selectedAccount=0;
            tap.run();
            ui.dialog.confirm.click(ui.dialog,0);
            assert !p.getBoolean("streamerMode",true) && VentryProfiles.deadline(0,101)==0;
            assert NotificationsController.changes==notices+1;
        }
        p.data.clear();
    }
    public static void main(String[] args) {
        SharedPreferences p=VentrySettings.a;
        confirmExit(p);
        assert !VentryProfiles.timer(1,202,15) && !VentryProfiles.apply(0,202,"streamer");
        assert !timer(-1) && !timer(55) && !preset("new") && p.data.isEmpty();
        VentrySettingsActivity ui=new VentrySettingsActivity();
        VentryProfiles.watch(ui);
        for (int mask=0;mask<=15;mask++) for(boolean stream:new boolean[]{false,true})
        for(boolean typing:new boolean[]{false,true}) {
            p.data.clear();
            p.edit().putBoolean("hideTypingStatus",typing).putBoolean("streamerMode",stream).apply();
            DesktopOptions.setMask(p,mask);
            assert preset("private");
            assert DesktopOptions.mask(p)==15 && !p.getBoolean("streamerMode",true);
            assert preset("streamer");
            assert DesktopOptions.mask(p)==15 && p.getBoolean("streamerMode",false);
            assert preset("normal");
            assert DesktopOptions.mask(p)==mask && p.getBoolean("streamerMode",!stream)==stream;
            assert DesktopOptions.typingOnly(p,mask)==typing;
            assert timer(15);
            Runnable stale=AndroidUtilities.tasks.get(0);
            assert timer(30);
            stale.run();
            assert DesktopOptions.mask(p)==15 && VentryProfiles.deadline(0,101)>0;
            expire(p);
            int next=mask; // A timer never relaxes preexisting privacy.
            assert DesktopOptions.mask(p)==next && VentryProfiles.deadline(0,101)==0;
            assert DesktopOptions.typingOnly(p,next)==typing && AndroidUtilities.tasks.isEmpty();
        }
        assert NotificationsController.changes>0 && ui.refresh==64;
        assert preset("private") && timer(15);
        expire(p);
        assert DesktopOptions.mask(p)==15 && preset("normal") && DesktopOptions.mask(p)==15;
        assert VentryProfiles.turnOffLater(0,101,15);
        expire(p);
        assert DesktopOptions.mask(p)==0;
        assert !VentryProfiles.turnOffLater(0,101,15);
        DesktopOptions.setMask(p,15);
        ui.refresh=64;
        VentryProfiles.unwatch(ui);
        assert timer(60) && timer(0) && DesktopOptions.mask(p)==15 && AndroidUtilities.tasks.isEmpty();
        assert timer(120);
        Runnable stale=AndroidUtilities.tasks.get(0);
        DesktopOptions.setMask(p,1); DesktopOptions.setMask(p,15);
        stale.run();
        assert VentryProfiles.deadline(0,101)==0 && DesktopOptions.mask(p)==15;
        AndroidUtilities.tasks.clear();
        DesktopOptions.setMask(p,3);
        assert timer(30) && preset("streamer") && timer(15) && timer(0) && preset("normal");
        assert DesktopOptions.mask(p)==3 && VentrySettings.b.data.isEmpty();
        assert timer(15);
        Port120.first=999;
        stale=AndroidUtilities.tasks.remove(0);
        stale.run();
        assert DesktopOptions.mask(p)==15;
        Port120.first=101;
        UserConfig.selectedAccount=1;
        expire(p);
        assert DesktopOptions.mask(p)==3 && VentrySettings.b.data.isEmpty() && ui.refresh==64;
        UserConfig.selectedAccount=0;
        // An incomplete persisted timer cannot relax Ghost or spin on every read.
        for(int variant=0;variant<4;variant++) {
            DesktopOptions.setMask(p,15);
            p.edit().putBoolean("v3GhostTimerActive",true)
                    .putLong("v3GhostUntil",System.currentTimeMillis()-1000).apply();
            if (variant==0) p.data.remove("v3GhostRestore");
            if (variant==1) p.data.put("v3GhostRestore",16);
            if (variant==2) p.data.put("v3GhostRestore","bad");
            if (variant==3) p.data.put("v3GhostUntil","bad");
            var snapshot=new HashMap<>(p.data);
            for (int i=0;i<4;i++) VentryProfiles.ensureTimer(101,p);
            assert AndroidUtilities.posted.isEmpty()&&AndroidUtilities.tasks.isEmpty();
            assert VentryProfiles.deadline(0,101)==0 && !VentryProfiles.timerValid(p);
            assert snapshot.equals(p.data) && DesktopOptions.mask(p)==15;
            assert timer(0) && VentryProfiles.timerValid(p) && DesktopOptions.mask(p)==15;
        }
        p.edit().putLong("streamerMode",5).apply();
        Map<String,Object> original=new HashMap<>(p.data);
        assert !preset("private") && original.equals(p.data);
    }
}
"""

if __name__ == '__main__':
    unittest.main()
