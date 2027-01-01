# SPDX-License-Identifier: GPL-3.0-only
"""Regression tests for the owner-scoped hooks and read-only duplicate finder."""
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / 'src/org/telegram/ventrygram'
sys.path.insert(0, str(ROOT / 'scripts'))
import personal30


class Personal30(unittest.TestCase):
    def test_patch_once_or_abort(self):
        base = '            if (!notifyAboutLast || !value || MediaController.getInstance().isCapturingAudio() || silent == 1) {'
        pause = '        org.telegram.ventrygram.VentryInsights.pause();'
        for patch, source in ((personal30.notifications, base), (personal30.launch, pause)):
            changed = patch(source)
            self.assertEqual(changed.count(source), 1)
            for bad in (changed, source + source, ''):
                with self.assertRaises(ValueError):
                    patch(bad)
        self.assertIn('notifyAboutLast && !story', personal30.notifications(base))
        self.assertNotIn('notifyAboutLast = true', personal30.notifications(base))
        self.assertIn('VentryBackup.checkpoint(UserConfig.selectedAccount)', personal30.launch(pause))
        with tempfile.TemporaryDirectory() as output:
            root = Path(output)
            notify = root / personal30.JAVA / 'messenger/NotificationsController.java'
            launch = root / personal30.JAVA / 'ui/LaunchActivity.java'
            for path, data in ((notify, base), (launch, '')):
                path.parent.mkdir(parents=True)
                path.write_text(data)
            with self.assertRaises(ValueError):
                personal30.apply(root)
            self.assertEqual(notify.read_text(), base)
            launch.write_text(pause)
            personal30.apply(root)
            self.assertEqual(launch.read_text(), personal30.launch(pause))
            self.assertEqual(notify.read_text(), personal30.notifications(base))

    def test_local_rotation_and_file_comparison(self):
        with tempfile.TemporaryDirectory() as work:
            folder = Path(work)
            (folder/'Test.java').write_text(PROBE)
            # Exercise the actual onPause hook with a deterministic clock and isolated fake owners.
            source = (SRC/'VentryBackup.java').read_text()
            constants = source[source.index('    private static final String AUTO'):source.index('    // Access only')]
            hook = source[source.index('    public static void checkpoint'):source.index('    private static String title')]
            (folder/'VentryBackup.java').write_text(
                'package org.telegram.ventrygram; import java.nio.charset.StandardCharsets; class VentryBackup {'
                + constants + hook.replace('System.currentTimeMillis()', 'Test.now') + '}')
            subprocess.run(['javac', '--release', '17', '-d', work, SRC/'VentryMetrics.java',
                            SRC/'VentryBackupData.java', SRC/'VentryShortcuts.java',
                            'Test.java', 'VentryBackup.java'], cwd=work, check=True)
            subprocess.run(['java', '-ea', '-cp', work, 'org.telegram.ventrygram.Test'], cwd=work, check=True)


PROBE = r"""
package org.telegram.ventrygram;
import java.io.*;
import java.util.*;
import java.nio.file.*;

class ApplicationLoader { static Object applicationContext=new Object(); }
class UserConfig { static int selectedAccount; }
class Port120 { static long owner(int account) { return account<0 ? 0 : account+1; } }
class HiddenStore {
    static SharedPreferences[] owners={new SharedPreferences(), new SharedPreferences()};
    static SharedPreferences prefs(Object context, long id){return owners[(int)id-1];}
}
class SharedPreferences {
    final Map<String,Object> data=new HashMap<>();
    Map<String,Object> getAll(){return data;}
    String getString(String k, String def){return (String)data.getOrDefault(k,def);}
    boolean getBoolean(String k, boolean def){return (boolean)data.getOrDefault(k,def);}
    long getLong(String k, long def){return (long)data.getOrDefault(k,def);}
    Editor edit(){return new Editor();}
    class Editor {
        Editor putString(String k, String v){data.put(k,v);return this;}
        Editor putLong(String k,long v){data.put(k,v);return this;}
        void apply(){}
    }
}

class Test {
    static long now = 1000000000L;
    static final long DAY = 86400000L;
    public static void main(String[] args) throws Exception {
        SharedPreferences p=HiddenStore.owners[0], q=HiddenStore.owners[1];
        p.data.put("v3Glass", true);
        p.data.put("hiddenDialogIds","private");
        p.data.put("v30Snapshot0","named preset");
        VentryBackup.checkpoint(0);
        assert !p.data.containsKey("v30Snapshot3");
        p.data.put("v30AutoBackup",true);
        VentryBackup.checkpoint(0);
        String first=p.getString("v30Snapshot3", "");
        assert first.contains("v3Glass=true") && !first.contains("private") && !first.contains("named preset");
        assert !p.data.containsKey("v30Snapshot4");
        now+=DAY;
        VentryBackup.checkpoint(0);
        assert !p.data.containsKey("v30Snapshot4");
        p.data.put("v3Glass", false);
        VentryBackup.checkpoint(0);
        String second=p.getString("v30Snapshot3", "");
        assert second.contains("v3Glass=false") && p.getString("v30Snapshot4","").equals(first);
        p.data.put("v3Accent", 2);
        now+=DAY-1;
        VentryBackup.checkpoint(0);
        assert p.getString("v30Snapshot3","").equals(second);
        now++;
        UserConfig.selectedAccount=1;
        VentryBackup.checkpoint(0);
        VentryBackup.checkpoint(1);
        assert p.getString("v30Snapshot3","").equals(second) && q.data.isEmpty();
        UserConfig.selectedAccount=0;
        VentryBackup.checkpoint(0);
        String third=p.getString("v30Snapshot3","");
        assert third.contains("v3Accent=2") && p.getString("v30Snapshot4","").equals(second);
        now+=DAY;
        p.data.put("studioPreset",2); // incomplete theme must not destroy the previous snapshot
        VentryBackup.checkpoint(0);
        assert p.getString("v30Snapshot3","").equals(third) && p.getString("v30Snapshot4","").equals(second);
        assert p.getString("v30Snapshot0","").equals("named preset");

        Path dir=Files.createDirectory(Path.of("documents"));
        List<File> roots=Arrays.asList(dir.toFile(),null);
        List<File> candidates=new ArrayList<>();
        byte[] content=new byte[70_000];
        for(String name : new String[]{"one","two","three","different"}) {
            if(name.equals("different")) content[content.length-1]=1;
            candidates.add(Files.write(dir.resolve(name),content).toFile());
        }
        candidates.add(candidates.get(0));
        candidates.add(Files.write(dir.resolve("unique"),new byte[]{7}).toFile());
        candidates.add(Files.write(dir.resolve("empty"),new byte[0]).toFile());
        candidates.add(null);
        Path outside=Files.write(Path.of("outside"),content);
        candidates.add(outside.toFile());
        candidates.add(Files.createSymbolicLink(dir.resolve("link"),outside.toAbsolutePath()).toFile());
        candidates.add(Files.write(Files.createDirectory(dir.resolve("nested")).resolve("other"),content).toFile());
        VentryMetrics.Storage all = VentryMetrics.Storage.inspect(candidates, roots, VentryMetrics.Storage.BYTE_LIMIT);
        assert all.available==5 && all.bytes==280001 && all.notCompared==0;
        assert all.matches.size()==1 && all.matches.get(0).equals(List.of(0,1,2)) && all.repeated==140000;
        VentryMetrics.Storage partial = VentryMetrics.Storage.inspect(candidates, roots, 139999);
        assert partial.matches.isEmpty() && partial.repeated==0 && partial.notCompared==3;
        assert VentryMetrics.Storage.inspect(candidates,List.of(),Long.MAX_VALUE).available==0;
        assert Files.size(dir.resolve("one"))==70000 && Files.size(outside)==70000;
        Thread.currentThread().interrupt();
        try { VentryMetrics.Storage.inspect(candidates,roots,Long.MAX_VALUE); throw new AssertionError(); }
        catch(InterruptedException stopped){Thread.interrupted();}
    }
}
"""
