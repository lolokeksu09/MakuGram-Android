import pathlib
import sys
import tempfile
import subprocess
import unittest

root=pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0,str(root / 'scripts'))
from features120 import notification_pause


class NoticePause(unittest.TestCase):
    def test_native_cleanup_and_pause(self):
        scope='''if (!getUserConfig().isClientActivated() || pushMessages.isEmpty() && storyPushMessages.isEmpty() || !SharedConfig.showNotificationsForAllAccounts && currentAccount != UserConfig.selectedAccount) {
            dismissNotification();
            return;
        }'''
        for invalid in ('',scope+scope):
            with self.assertRaises(ValueError):
                notification_pause(invalid)
        port=(root/'src/org/telegram/ventrygram/Port120.java').read_text()
        start=port.index('    private static void updateNotices(')
        stop=port.index('    static void mute(',start)
        fixture='''package org.telegram.ventrygram;
import java.util.ArrayList;
class Port120 {
    static boolean muted;
    static boolean muted(){return muted;}
}
class SharedConfig {static boolean showNotificationsForAllAccounts;}
class UserConfig {
    static int selectedAccount=1;
    static final int MAX_ACCOUNT_COUNT=4;
    static boolean isValidAccount(int slot){return slot==1||slot==3;}
    boolean isClientActivated(){return true;}
}
class NotificationsController {
    static NotificationsController[] slots={null,new NotificationsController(),null,new NotificationsController()};
    static NotificationsController getInstance(int slot){return slots[slot];}
    int currentAccount=1, dismissed,hidden,posted;
    ArrayList<Integer> pushMessages=new ArrayList<>(), storyPushMessages=new ArrayList<>();
    UserConfig getUserConfig(){return new UserConfig();}
    void hideNotifications(){hidden++;}
    void dismissNotification(){dismissed++;}
    void showNotifications(){
''' + notification_pause(scope) + '''
        posted++;
    }
''' + port[start:stop] + '''
    public static void main(String[] args) {
        NotificationsController a=slots[1],b=slots[3];
        Port120.muted=true;
        updateNotices(true);
        assert a.hidden==1&&b.hidden==1;
        a.showNotifications();
        assert a.dismissed==1&&a.posted==0;
        a.pushMessages.add(4);b.storyPushMessages.add(6);
        updateNotices(false);
        assert a.hidden==2&&a.posted==0;
        assert b.hidden==2&&b.posted==0;
        b.currentAccount=3;
        Port120.muted=false;
        updateNotices(false);
        assert a.posted==1&&b.dismissed==1;
    }
}'''
        with tempfile.TemporaryDirectory() as out:
            f=pathlib.Path(out)/'NotificationsController.java'
            f.write_text(fixture)
            subprocess.run(['javac','-d',out,str(f)],check=True)
            subprocess.run(['java','-ea','-cp',out,'org.telegram.ventrygram.NotificationsController'],check=True)


if __name__ == '__main__':
    unittest.main()
