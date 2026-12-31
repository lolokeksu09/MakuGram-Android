"""Regression cases for VentryGram 3.3, no account, internet or device data."""
import tempfile, subprocess, unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / 'src/org/telegram/makugram'

class Ventry33(unittest.TestCase):
    def test_budget_and_restore(self):
        with tempfile.TemporaryDirectory() as work:
            probe = Path(work)/'Probe.java'
            probe.write_text(PROBE)
            subprocess.run(['javac','--release','17','-d',work,probe]+[SRC/(c+'.java') for c in
                ['VentryBackupData','VentryShortcuts','VentryMetrics','StorageBudget']],check=True)
            subprocess.run(['java','-ea','-cp',work,'org.telegram.makugram.Probe'],check=True)

    def test_window_capture_lifecycle(self):
        src=(SRC/'VentryTools.java').read_text()
        self.assertIn("VentryTools.leaveWindow();",(ROOT/'scripts/control20.py').read_text())
        for token in ["runOnUIThread(finish, 20_000L)", "cancelRunOnUIThread(finish)",
                      "if (closed) return;", "sessionOwner != host.userId", "lastCapture = null;"]:
            self.assertIn(token,src)
    def test_only_visible_intro_uses_gl(self):
        src=(ROOT/'scripts/fast31.py').read_text()
        for token in ['ventryReveal > 0f && textureView.getParent() == null',
                      'ventrySetDrawing(ventryResumed && ventryReveal > 0f)',
                      'if (!initied || !ventryDrawing)', 'cancelRunnable(drawRunnable)',
                      'ventrySetDrawing(false)', 'postInvalidateOnAnimation', 'ventryShineUntil']:
            self.assertIn(token,src)
    def test_global_cleanup_requires_explicit_choice(self):
        source=(SRC/'VentryDownloads.java').read_text()
        for token in ['StorageBudget.suggest', 'setPositiveButton(', 'cacheLimit() != prior',
                      'SharedConfig.getPreferences()', 'cache_limit', 'downloads-budget']:
            self.assertIn(token,source)
        self.assertNotIn('.delete()',source)
        self.assertNotIn('cache_limit',(SRC/'VentryBackupData.java').read_text())
    def test_menu_priority_keeps_click_mapping(self):
        src=(SRC/'VentryPriority.java').read_text()
        moves=src[src.index('    static <T> void move('):]
        ids=next(line for line in src.splitlines() if 'int[] ACTIONS =' in line)
        with tempfile.TemporaryDirectory() as work:
            probe = Path(work)/'Menu.java'
            probe.write_text('import java.util.*; class Menu {'+ids+"""
            public static void main(String[] args) {
                for (int selected=0;selected<=6;selected++) {
                    for (int mask=0;mask<64;mask++) {
                        ArrayList<Integer> options = new ArrayList<>(), icons = new ArrayList<>();
                        ArrayList<String> labels = new ArrayList<>();
                        HashSet<Integer> hidden = new HashSet<>();
                        for (int i=1;i<6;i++) {
                            int action=ACTIONS[i];
                            options.add(action); labels.add("command"+action); icons.add(action+19);
                            if ((mask & (1 << i))!=0) hidden.add(action);
                        }
                        if ((mask&1)!=0) {options.remove(3);icons.remove(3);labels.remove(3);}
                        ArrayList<Integer> expected=new ArrayList<>(options);
                        if (selected>0 && selected<6 && !hidden.contains(ACTIONS[selected])
                            && expected.remove((Integer)ACTIONS[selected])) expected.add(0,ACTIONS[selected]);
                        move(selected,options,labels,icons,hidden);
                        assert expected.equals(options);
                        for (int i=0;i<options.size();i++) {
                            assert labels.get(i).equals("command"+options.get(i));
                            assert icons.get(i)==options.get(i)+19;
                        }
                    }
                }
            }
            """+moves)
            subprocess.run(['javac','--release','17','-d',work,probe],check=True)
            subprocess.run(['java','-ea','-cp',work,'Menu'],check=True)

    def test_new_controls(self):
        settings=(SRC/'MakuSettingsActivity.java').read_text()
        self.assertIn('VentryPriority.render(this)', settings)
        self.assertIn('VentryPriority.promote(', (ROOT/'scripts/menu120.py').read_text())
        backup=(SRC/'VentryBackup.java').read_text()
        self.assertIn('COPY + RECOVERY',backup)
        self.assertLess(backup.index('COPY + RECOVERY',backup.index('private static void commit(')),
                        backup.index('editor.apply()',backup.index('private static void commit(')))

PROBE = """
package org.telegram.makugram;
import java.util.*;
import java.io.ByteArrayInputStream;
class Probe {
 public static void main(String[] args) throws Exception {
    long g=1000L*1024L*1024L;
    assert StorageBudget.suggest(0,0)==0 && StorageBudget.suggest(g,2*g)==0;
    assert StorageBudget.suggest(16*g,2*g)==2;
    assert StorageBudget.suggest(64*g,3*g)==5;
    assert StorageBudget.suggest(128*g,75*g)==16;
    assert StorageBudget.suggest(512*g,300*g)==32;
    for (int gb=2;gb<=512;gb++) for(int available=0;available<=gb;available++) {
        int n=StorageBudget.suggest(gb*g,available*g);
        assert n==2 && gb<=17 || n==5 && gb>5 || n==16 && gb>16 || n==32 && gb>32;
    }
    VentryMetrics m=new VentryMetrics();
    for(int i=0;i<120;i++) m.frame(i%3==0?8333334:8333333,8333333);
    assert m.count()==120 && m.slow()==40;
    VentryMetrics.Capture capture=new VentryMetrics.Capture();
    for(int i=0;i<2400;i++) capture.add(i%10==0?9000000:7500000,8333333,0);
    capture.add(400000,16666667,2);capture.add(-1,16666667,-1);
    assert capture.count==2401 && capture.highRate==2400 && capture.max==9000000;
    assert capture.dropped==2 && capture.late==240;
    Map<String,Object> settings=new HashMap<>();
    settings.put("v3Accent",1); settings.put("studioPreset",2); settings.put("studioRadius",14);
    settings.put("studioOpacity",84); settings.put("studioAvatar",52); settings.put("studioMotion",100);
    byte[] legacy=VentryBackupData.encode(settings);
    assert VentryBackupData.decode(new ByteArrayInputStream(legacy)).equals(settings);
    settings.put("studioGlassMode",2); settings.put("v33MenuPriority",3);
    settings.put("v30DownloadWifi",true);
    settings.put("v30Work.feedChannels","fixture"); settings.put("cache_limit",16);
    settings.put("v30Snapshot5","private"); settings.put("v32GhostRead",Set.of("10"));
    Map<String,Object> data=VentryBackupData.decode(new ByteArrayInputStream(VentryBackupData.encode(settings)));
    assert data.size()==9 && data.get("v33MenuPriority").equals(3) && data.get("studioGlassMode").equals(2);
    assert data.get("v30DownloadWifi").equals(true);
    assert VentryBackupData.group("v33MenuPriority")==VentryBackupData.Group.MENU;
    assert VentryBackupData.group("v30DownloadWifi")==VentryBackupData.Group.MEDIA;
    for (String key : List.of("v33MenuPriority","studioGlassMode")) {
      for (Integer invalid : List.of(-1,9,9999)) {
        Map<String,Object> bad=new HashMap<>(data); bad.put(key,invalid);
        try {VentryBackupData.encode(bad);throw new AssertionError(key);} catch(IllegalArgumentException ok) {}
      }
    }
 }
}
"""
if __name__ == '__main__': unittest.main()
