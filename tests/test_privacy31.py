# SPDX-License-Identifier: GPL-3.0-only
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / 'src/org/telegram/ventrygram'
sys.path.insert(0, str(ROOT / 'scripts'))
import vault20


class Privacy31(unittest.TestCase):
    def test_device_credential_both_result_orders_and_revocation(self):
        src = (SRC / 'VentryVault.java').read_text()
        challenge = src[src.index('    private static final class Challenge'):src.index('    @SuppressWarnings("deprecation")')]
        result = src[src.index('    static boolean result('):src.index('    private void show(')]
        awaiting = src[src.index('    static boolean awaiting('):src.index('    public static void release(')]
        fixture = """
package org.telegram.ventrygram;
import java.lang.ref.WeakReference;
class Activity { static final int RESULT_OK=-1; }
class View {}
class UserConfig { static int selectedAccount=1; }
class SystemClock { static long now; static long elapsedRealtime(){return now;} }
class AndroidUtilities {
    static java.util.ArrayList<Runnable> jobs=new java.util.ArrayList<>();
    static void runOnUIThread(Runnable task) {jobs.add(task);}
    static void drain(){while(!jobs.isEmpty()) jobs.remove(0).run();}
}
class VentrySettingsActivity {
    View content=new View();
    boolean valid=true, paused=true;
    int getCurrentAccount(){return 1;}
    boolean accountValid(){return valid;}
    boolean isPaused(){return paused;}
    Activity getParentActivity(){return new Activity();}
}
class VentryVault {
    static final int CREDENTIAL=21941;
    static Challenge pending;
    static VentryVault current;
    static int opened, managed;
    static boolean secure=true, blocked;
    static boolean available(VentrySettingsActivity host){return !blocked;}
    static boolean secure(Activity activity){return secure;}
    void manage(){managed++;}
    void browse(){opened++;}
    VentrySettingsActivity page;
    View content;
    int account=1;
    boolean choose;
    VentryVault(VentrySettingsActivity p,boolean pick){page=p; content=p.content;choose=pick;}
BODY
    public static void main(String[] args) {
        for(boolean pick:new boolean[]{false,true}) for(boolean first:new boolean[]{false,true})
        for(int error=0;error<8;error++){
            UserConfig.selectedAccount=1;
            opened=managed=0;secure=true;blocked=false;
            VentrySettingsActivity p=new VentrySettingsActivity();
            pending=new Challenge(new VentryVault(p,pick));
            assert awaiting(p);
            assert !result(p,0,-1);
            result(new VentrySettingsActivity(),CREDENTIAL,-1);
            assert awaiting(p) && !pending.confirmed;
            if(first){p.paused=false;resume(p);}
            result(p,CREDENTIAL,error==1 ? 0 : -1);
            if(!first){AndroidUtilities.drain();p.paused=false;resume(p);}
            if(error==2)p.valid=false;
            if(error==3)UserConfig.selectedAccount=2;
            if(error==4)p.content=new View();
            if(error==5)SystemClock.now+=120001;
            if(error==6)secure=false;
            if(error==7)blocked=true;
            AndroidUtilities.drain();
            resume(p);AndroidUtilities.drain();
            assert opened==(error==0 && !pick ? 1:0);
            assert managed==(error==0 && pick ? 1:0);
            assert pending==null;
        }
    }
}
"""
        with tempfile.TemporaryDirectory() as work:
            probe = Path(work) / 'VentryVault.java'
            probe.write_text(fixture.replace('BODY',challenge + result + awaiting))
            subprocess.run(['javac','--release','17','-d',work,str(probe),str(SRC/'VentryVaultPolicy.java')],check=True)
            subprocess.run(['java','-ea','-cp',work,'org.telegram.ventrygram.VentryVault'],check=True)

    def test_recents_owner_and_legacy_fallback(self):
        src = (SRC / 'VentryVault.java').read_text()
        body = src[src.index('    private static boolean hideRecents('):src.index('    private static void recentsControl(')]
        fixture = """
class Activity {
    boolean refuse, enabled=true;
    public void setRecentsScreenshotEnabled(boolean allow){
        if(refuse) throw new IllegalStateException();
        enabled=allow;
    }
}
class Build { static class VERSION {static int SDK_INT=37;} }
class SharedPreferences {
    boolean corrupt, hide=true;
    boolean getBoolean(String name,boolean fallback){
        if(corrupt) throw new ClassCastException();
        return hide;
    }
}
class VentryControl {
    static SharedPreferences[] owners={new SharedPreferences(),new SharedPreferences(),null};
    static SharedPreferences prefs(int account) {return owners[account];}
}
class Vault {
    static final String RECENTS="v31PrivateRecents";
BODY
    public static void main(String[] args) {
        Activity a=new Activity();
        VentryControl.owners[1].hide=false;
        for(int api:new int[]{23,28,32,33,37}) {
            Build.VERSION.SDK_INT=api;
            a.enabled=true;
            assert !recents(a,0,false);
            assert a.enabled==(api<33);
            assert recents(a,0,true)==(api<33);
            assert !recents(a,1,false) && a.enabled;
            assert !recents(a,1,true);
            assert recents(a,2,true)==(api<33);
        }
        VentryControl.owners[1].corrupt=true;
        assert !recents(a,1,false) && !a.enabled;
        a.refuse=true;
        assert recents(a,0,true) && !recents(a,0,false);
    }
}
"""
        with tempfile.TemporaryDirectory() as work:
            probe = Path(work) / 'Vault.java'
            probe.write_text(fixture.replace("BODY", body))
            subprocess.run(['javac','--release','17',str(probe)],check=True)
            subprocess.run(['java','-ea','-cp',work,'Vault'],check=True)

    def test_auth_resume_and_profile_switch(self):
        launch = """
    private FlagSecureReason flagSecureReason;
        flagSecureReason = new FlagSecureReason(getWindow(), () -> SharedConfig.passcodeHash.length() > 0 && !SharedConfig.allowScreenCapture);
    protected void onPause() {
        super.onPause();
    protected void onResume() {
        super.onResume();
        UserConfig.selectedAccount = account;
        UserConfig.getInstance(0).saveConfig(false);
"""
        patched = vault20.launch(launch)
        self.assertIn('ventryPauseGuard ||', patched)
        self.assertIn('SharedConfig.passcodeHash.length() > 0 && !SharedConfig.allowScreenCapture', patched)
        self.assertIn('VentryVault.recents(this, UserConfig.selectedAccount, true)', patched)
        self.assertIn('VentryVault.recents(this, account, false)', patched)
        self.assertIn('VentryVault.recents(this, UserConfig.selectedAccount, false)', patched)
        with self.assertRaises(ValueError):
            vault20.launch(patched)
        page = (SRC / 'VentrySettingsActivity.java').read_text()
        import media120
        settings = vault20.settings(media120.patch(page, media120.SETTINGS))
        self.assertIn('page == Page.VAULT && !VentryVault.awaiting(this)', settings)
        auth = (SRC / 'VentryVault.java').read_text()
        self.assertIn('new VentryVault(page, challenge.choose)', auth)
        self.assertEqual(auth.count('session.granted();'), 2)
        self.assertIn('if (choose) manage();', auth)
        self.assertIn('page.openV3("HIDDEN_DIALOGS")', auth)
        self.assertIn('VentryDialogs.folders(page, account)', auth)
        self.assertNotIn('v31PrivateRecents', (SRC/'VentryBackupData.java').read_text())
        self.assertIn('VentryProfiles.quick(page)', (SRC / 'VentryGhost.java').read_text())


if __name__ == '__main__':
    unittest.main()
