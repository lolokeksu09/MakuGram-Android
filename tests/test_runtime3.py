"""Exercise the same bounded samples and power policy that the Android pages use."""
import pathlib
import subprocess
import sys
import tempfile
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
J = ROOT / 'src/org/telegram/makugram'
sys.path.insert(0, str(ROOT / 'scripts'))
import runtime3


class RuntimeTest(unittest.TestCase):
    def test_metrics_policy(self):
        with tempfile.TemporaryDirectory() as output:
            test = pathlib.Path(output) / 'Check.java'
            test.write_text('''package org.telegram.makugram;
import java.util.Map;
public class Check {
  public static void main(String[] args) {
    VentryMetrics m = new VentryMetrics();
    assert m.bytesPerSecond(0, Map.of("first", 80L)) == -1;
    assert m.bytesPerSecond(500, Map.of("first", 100L, "next", 400L)) == 40;
    assert m.bytesPerSecond(2000, Map.of("first", 109L, "next", 421L)) == 20;
    assert m.bytesPerSecond(3000, Map.of("next", 1L)) == 0;
    assert m.bytesPerSecond(4000, Map.of()) == 0;
    assert m.bytesPerSecond(5000, Map.of("next", 90L)) == 0;
    assert m.bytesPerSecond(5000, Map.of("next", 900L)) == -1;
    m.frame(-1, 200); m.frame(100, 0);
    assert m.count() == 0 && m.meanMs() == 0;
    for (int i = 0; i < 120; i++) m.frame(20000000, 16000000);
    assert m.count() == 120 && m.slow() == 120 && m.meanMs() == 20;
    for (int i = 0; i < 60; i++) m.frame(10000000, 10000000);
    assert m.count() == 120 && m.slow() == 60 && m.meanMs() == 15;
    for (int i = 0; i < 180; i++) m.frame(9000000, 10000000);
    assert m.count() == 120 && m.slow() == 0 && m.meanMs() == 9;
    for (int mask=0; mask<8; mask++) for(int t=-1;t<=6;t++) {
      boolean lite = VentryMetrics.lite((mask&1)>0,(mask&2)>0,(mask&4)>0,t);
      assert lite == (mask%2==1 || mask==6 || (mask==2 && t>1));
    }
  }
}''', encoding='utf-8')
            subprocess.run(['javac', '--release', '17', '-d', output, J / 'VentryMetrics.java', test], check=True)
            subprocess.run(['java', '-ea', '-cp', output, 'org.telegram.makugram.Check'], check=True)

    def test_rate_anchors(self):
        base = '    public void onResume() {\n        super.onResume();\n    }'
        for page in runtime3.VIEWS:
            changed = runtime3.patch(base, page)
            self.assertEqual(changed.count('VentryTools.rate('), 1)
            for bad in ('', base + base, changed):
                with self.assertRaises(ValueError):
                    runtime3.patch(bad, page)

    def test_no_download_storage_or_privacy_override(self):
        code = (J / 'VentryDownloads.java').read_text(encoding='utf-8')
        for guard in ('host.accountValid()', 'MakuSettings.streamerForAccount', 'MakuDialogs.isSecret',
                      'm.isSecretMedia()', 'm.isEphemeral()', 'MakuSettings.shouldConcealMessage',
                      'MakuSettings.hideOrdinaryHistoryMessage', 'if (!valid(m)) return;',
                      'checkCanOpenChat(args, host)', 'loader.cancelLoadFile(m.getDocument())',
                      'controller.swapLoadingPriority', 'controller.updateFilesLoadingPriority'):
            self.assertIn(guard, code)
        for token in ('deleteFile(', 'deleteRecentFiles(', 'openDocument(', 'ACTION_SEND', 'http://'):
            self.assertNotIn(token, code)

    def test_lifecycle_and_power_integration(self):
        tools = (J / 'VentryTools.java').read_text(encoding='utf-8')
        for marker in ('removeCallbacks(this)', 'probe.close()', 'removeObserver(this, NotificationCenter.fileLoadFailed)',
                       'getWindowVisibility() != VISIBLE', 'Build.VERSION.SDK_INT < 35',
                       'originalRates.remove(view)', 'View.REQUESTED_FRAME_RATE_CATEGORY_HIGH'):
            self.assertIn(marker, tools)
        self.assertIn('VentryTools.lite(context, userId)', (J / 'MakuSettings.java').read_text(encoding='utf-8'))
        self.assertIn('VentryTools.lite(chat.getCurrentAccount())', (J / 'LiveWallpaper.java').read_text(encoding='utf-8'))
        self.assertIn('view.monitorPower(editor.account)', (J / 'LiveWallpaper.java').read_text(encoding='utf-8'))
        player = (J / 'LiveBackdrop.java').read_text(encoding='utf-8')
        for marker in ('VentryTools.watchPower(powerAccount)', 'powerWatch.close()', 'if (!powerPaused) mp.start()',
                       'if (pause) player.pause()', 'if (pause) animation.stop()'):
            self.assertIn(marker, player)
        watch = (J / 'VentryPowerWatch.java').read_text(encoding='utf-8')
        for marker in ('Context.RECEIVER_NOT_EXPORTED', 'context.unregisterReceiver(this)',
                       'power.addThermalStatusListener(listener)', 'power.removeThermalStatusListener(listener)'):
            self.assertIn(marker, watch)
        self.assertNotIn('postDelayed', watch)


if __name__ == '__main__':
    unittest.main()
