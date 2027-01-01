# SPDX-License-Identifier: GPL-3.0-only
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / 'src/org/telegram/ventrygram'
sys.path.insert(0, str(ROOT / 'scripts'))


class Privacy32(unittest.TestCase):
    def test_owner_pin_and_throttle(self):
        with tempfile.TemporaryDirectory() as work:
            folder = Path(work)
            policy = (SRC / 'VentryVaultPin.java').read_text()
            policy = policy.replace('import android.content.SharedPreferences;', '')
            (folder/'VentryVaultPin.java').write_text(policy)
            (folder/'Probe.java').write_text('''
package org.telegram.ventrygram;
import java.util.*;
class SharedPreferences {
    final Map<String,Object> data = new HashMap<>();
    boolean contains(String key){return data.containsKey(key);}
    String getString(String key,String def){return (String)data.getOrDefault(key,def);}
    long getLong(String key,long def){return (Long)data.getOrDefault(key,def);}
    int getInt(String key,int def){return (Integer)data.getOrDefault(key,def);}
    Editor edit(){return new Editor();}
    class Editor {
        Editor remove(String key){data.remove(key);return this;}
        Editor putInt(String key,int n){data.put(key,n);return this;}
        Editor putLong(String key,long n){data.put(key,n);return this;}
        Editor putString(String key,String v){data.put(key,v);return this;}
        void apply(){}
    }
}
class Probe {
    public static void main(String[] args) throws Exception {
        SharedPreferences owner = new SharedPreferences(), other = new SharedPreferences();
        assert !VentryVaultPin.enabled(owner);
        char[] test = "014592".toCharArray();
        String key = VentryDialogPolicy.enroll(test);
        assert VentryDialogPolicy.matches(test,key);
        assert !VentryDialogPolicy.matches("114592".toCharArray(),key);
        assert !VentryVaultPin.valid("12345".toCharArray());
        assert !VentryVaultPin.valid("1234567890123".toCharArray());
        assert !VentryVaultPin.valid("aaa123".toCharArray());
        assert VentryVaultPin.valid(test);
        assert VentryVaultPin.replace(owner,null,key);
        assert VentryVaultPin.enabled(owner) && !VentryVaultPin.enabled(other);
        assert !VentryVaultPin.replace(owner,null,null);
        assert !VentryVaultPin.replace(owner,"",null);
        assert key.equals(VentryVaultPin.read(owner));
        assert !owner.data.containsValue("014592");
        for(int i=0;i<15;i++){
            long now=1000_000L*i+1;
            VentryVaultPin.failed(owner,now);
            long pause = VentryVaultPin.waitMs(owner,now);
            assert pause>=5000 && pause<=300000;
            if(i>2) assert pause>5000;
            assert VentryVaultPin.waitMs(owner,now+pause)==0;
            assert VentryVaultPin.waitMs(other,now)==0;
        }
        VentryVaultPin.passed(owner);
        assert VentryVaultPin.waitMs(owner,1)==0;
        String next = VentryDialogPolicy.enroll(test);
        assert !key.equals(next);
        assert VentryVaultPin.replace(owner,key,next);
        assert !VentryVaultPin.replace(owner,key,null);
        assert VentryVaultPin.replace(owner,next,null);
        assert owner.data.isEmpty();
    }
}
''')
            subprocess.run(['javac','--release','17','-d',work,'Probe.java','VentryVaultPin.java',str(SRC/'VentryDialogPolicy.java')],cwd=work,check=True)
            subprocess.run(['java','-ea','-cp',work,'org.telegram.ventrygram.Probe'],check=True)

    def test_no_bypass_or_backup(self):
        vault = (SRC/'VentryVault.java').read_text()
        for method in ('browse', 'manage'):
            self.assertIn('if (!pinReady(this::' + method + ')) return;', vault)
        self.assertIn('if (!valid() || dialog != challenge || !challenge.isShowing()',vault)
        self.assertIn('if (!valid() || !pinCurrent()',vault)
        self.assertIn('IMPORTANT_FOR_AUTOFILL_NO',vault)
        self.assertIn('Arrays.fill(digits',vault)
        for file in ('VentryBackupData.java','VentryStudioData.java'):
            for key in ('v32Vault', 'v32Ghost'):
                self.assertNotIn(key, (SRC/file).read_text())

    def test_per_chat_owner_and_signal_matrix(self):
        with tempfile.TemporaryDirectory() as work:
            folder = Path(work)
            code = (SRC/'VentryGhostPeers.java').read_text()
            code = code[:code.index('    private final VentrySettingsActivity')] + '}'
            code = '\n'.join(line for line in code.splitlines() if not line.startswith(('import org.telegram.', 'import android.')))
            (folder/'VentryGhostPeers.java').write_text(code)
            (folder/'Probe.java').write_text('''
package org.telegram.ventrygram;
import java.util.*;
class VentryGhost { static final String KEY = "v20ReadExceptions"; }
class ApplicationLoader { static Object applicationContext = new Object(); }
class DialogObject {static boolean isEncryptedDialog(long did){return did == 9999999;}}
class Port120 {
    static long[] owners = {99,100,0};
    static long owner(int account) {return owners[account];}
}
class HiddenStore {
    static final Map<Long,SharedPreferences> slots = new HashMap<>();
    static SharedPreferences prefs(Object c,long u){return slots.computeIfAbsent(u, k -> new SharedPreferences());}
}
class SharedPreferences {
    final Map<String,Set<String>> data = new HashMap<>();
    Set<String> getStringSet(String key, Set<String> fallback){return data.getOrDefault(key,fallback);}
    Editor edit(){return new Editor();}
    class Editor {
        Editor remove(String key){data.remove(key);return this;}
        Editor putStringSet(String key, Set<String> ids){data.put(key,ids);return this;}
        void apply(){}
    }
}
class Probe {
    static int signal(int a,long did) {
        return (VentryGhostPeers.read(a,did) ? 2 : 0)
                | (VentryGhostPeers.story(a,did) ? 4 : 0)
                | (VentryGhostPeers.activity(a,did) ? 8 : 0);
    }
    public static void main(String[] args) {
        SharedPreferences p=HiddenStore.prefs(null,99);
        assert !VentryGhostPeers.active(p);
        assert !VentryGhostPeers.change(p,0,0,2);
        assert !VentryGhostPeers.change(p,42,0,1);
        assert !VentryGhostPeers.change(p,42,0,16);
        p.data.put(VentryGhost.KEY,Set.of("42","43"));
        assert VentryGhostPeers.change(p,42,0,2);
        assert p.data.get(VentryGhost.KEY).equals(Set.of("43"));
        assert !VentryGhostPeers.change(p,42,0,8);
        assert VentryGhostPeers.change(p,-58,0,12);
        for(int i=0;i<16;i+=2){
            int before=VentryGhostPeers.mask(p,42);
            if(i!=before) assert VentryGhostPeers.change(p,42,before,i);
            assert signal(0,42)==i && signal(0,-58)==12;
            assert signal(0,43)==0 && signal(1,42)==0 && signal(2,42)==0;
            assert VentryGhostPeers.active(p);
            Port120.owners[0]=100;
            assert signal(0,42)==0 && signal(0,-58)==0;
            Port120.owners[0]=99;
        }
        assert VentryGhostPeers.change(p,-58,12,0);
        assert VentryGhostPeers.change(p,42,14,0);
        assert !VentryGhostPeers.active(p);
        assert p.data.equals(Map.of(VentryGhost.KEY,Set.of("43")));
        assert VentryGhostPeers.change(p,9999999,0,14) && signal(0,9999999)==0;
        assert VentryGhostPeers.change(p,99,0,14) && signal(0,99)==0;
    }
}
''')
            subprocess.run(['javac','--release','17','-d',work,'Probe.java','VentryGhostPeers.java'],cwd=work,check=True)
            subprocess.run(['java','-ea','-cp',work,'org.telegram.ventrygram.Probe'],check=True)

    def test_overlay_scope(self):
        import ghost32
        msg = '\n'.join(
            ['org.telegram.ventrygram.Port120.ghost(currentAccount, "ghostMarkRead") && !DialogObject.isEncryptedDialog('+peer+')'
             for peer in ('did','did','dialogId','dialogId','dialogId','messageObject.getDialogId()')]
            + ['org.telegram.ventrygram.VentryGhost.blockRead(currentAccount, '+peer+')' for peer in ('dialogId','task.dialogId')]
            + ['org.telegram.ventrygram.Port120.ghost(currentAccount, "hideActivity")'])
        patched = ghost32.messages(msg)
        self.assertEqual(patched.count('VentryGhostPeers.read('),8)
        self.assertIn('VentryGhostPeers.read(currentAccount, task.dialogId)',patched)
        self.assertIn('VentryGhostPeers.activity(currentAccount, dialogId)',patched)
        self.assertEqual(patched.count('!DialogObject.isEncryptedDialog('),6)
        with self.assertRaises(ValueError):
            ghost32.messages(patched)
        with self.assertRaises(ValueError):
            ghost32.messages(msg.split('\n',1)[1])


if __name__ == '__main__':
    unittest.main()
