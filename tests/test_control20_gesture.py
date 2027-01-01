"""Regression cases for title gestures and default click handling, without an emulator."""
from pathlib import Path
import subprocess
import tempfile
import unittest

SRC = Path(__file__).resolve().parents[1] / 'src/org/telegram/ventrygram'


class HeaderGesture(unittest.TestCase):
    def test_title_press(self):
        src = (SRC / 'VentryControl.java').read_text()
        src = src[:src.index('    static void render(')] + '}'
        java = '\n'.join(line for line in src.splitlines()
                         if not line.startswith(('import org.telegram.', 'import android.', 'package ')))
        with tempfile.TemporaryDirectory() as work:
            folder = Path(work)
            (folder / 'VentryControl.java').write_text(java)
            (folder / 'Probe.java').write_text(FIXTURE)
            subprocess.run(['javac', '--release', '17', '-d', work, 'Probe.java', 'VentryControl.java'], cwd=work, check=True)
            subprocess.run(['java', '-ea', '-cp', work, 'Probe'], check=True)


FIXTURE = """
class SharedPreferences {}
class ApplicationLoader {static Object applicationContext;}
class UserConfig {static int selectedAccount=0;}
class VentrySettings {static SharedPreferences prefs(Object context,long id){return null;}}
class Port120 {
    static boolean enabled=true;
    static long current=7;
    static long owner(int account){return current;}
    static boolean flag(int account,String key,boolean fallback){return enabled;}
}
class Rect {boolean contains(int x,int y){return x>=0 && y>=0 && x<100 && y<50;}}
class View {
    Runnable next;
    boolean isShown(){return true;}
    float getAlpha(){return 1f;}
    boolean getGlobalVisibleRect(Rect r){return true;}
    Object getContext(){return this;}
    boolean post(Runnable r){next=r;return true;}
    void performHapticFeedback(int code){}
}
class HapticFeedbackConstants {static final int LONG_PRESS=0;}
class ViewConfiguration {
    static ViewConfiguration get(Object context){return new ViewConfiguration();}
    int getScaledTouchSlop(){return 10;}
    static int getLongPressTimeout(){return 500;}
}
record MotionEvent(int getActionMasked,int getRawX,int getRawY,int getEventTime) {
    static final int ACTION_DOWN=0, ACTION_UP=1,ACTION_CANCEL=3;
    int getDownTime(){return 0;}
    int getPointerCount(){return 1;}
}
class BaseFragment {
    int opened;
    int getCurrentAccount(){return 0;}
    boolean isPaused(){return false;}
    Object getParentActivity(){return this;}
    Object getVisibleDialog(){return null;}
    void presentFragment(String page){assert "CONTROL".equals(page);opened++;}
}
class VentrySettingsActivity {
    static String forSection(int account,long id,Runnable saved,String name){return name;}
}
public class Probe {
    static final VentryControl.HeaderPress press=new VentryControl.HeaderPress();
    static final BaseFragment host=new BaseFragment();
    static final View title=new View();
    static boolean touch(int action,int x,int ms){
        return press.onTouch(host,title,new MotionEvent(action,x,20,ms),true);
    }
    public static void main(String[] args) {
        assert !touch(0,20,0)&&!touch(1,20,100);
        assert !touch(0,150,0)&&!touch(1,150,900);
        assert !touch(0,20,0)&&!touch(2,34,400)&&!touch(1,20,700);
        assert !touch(0,20,0)&&!touch(3,20,200)&&!touch(1,20,900);
        Port120.enabled=false;
        assert !touch(0,20,0)&&!touch(1,20,800);
        Port120.enabled=true;
        assert !touch(0,20,0)&&touch(1,21,600);
        Port120.current=12;title.next.run();
        assert host.opened==0;
        assert !touch(0,20,0)&&touch(1,21,600);
        title.next.run();assert host.opened==1;
    }
}
"""
