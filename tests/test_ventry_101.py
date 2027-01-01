"""Regression cases for short settings pages and style selection before first draw."""
from pathlib import Path
import tempfile
import subprocess
import unittest

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / 'src/org/telegram/ventrygram'

class DisplayTest(unittest.TestCase):
    def test_short_pages_start_with_controls(self):
        source = (SRC / 'VentrySettingsActivity.java').read_text()
        design = source.split('void themeOptions(SharedPreferences prefs)', 1)[1].split('private void history()', 1)[0]
        updates = source.split('private void showAbout()', 1)[1].split('void openIssues()', 1)[0]
        history = source.split('private void history()', 1)[1].split('private TextView ghostHint', 1)[0]
        self.assertNotIn('brand(', design + history)
        self.assertIn('studio-accent-', (SRC/'VentryStudio.java').read_text())
        self.assertLess(updates.index('updateControls();'), updates.index('open(Page.HISTORY)'))
        self.assertIn('"studio-message-editor"', history)
        self.assertIn('"studio-glass-mode"', history)
        self.assertIn('View.GONE', history)
        self.assertIn('setTag("ventry-check-updates")', source)
        self.assertIn('setTag("ventry-brand")', source)
        self.assertNotIn('scroll.setFillViewport(true)', source)
        for key in ['v3ProfileStyle','v3ChatStyle']:
            self.assertRegex(design, r'styleOption\(prefs, "'+key+r'", .+, true\);')

    def test_style_defaults_and_overrides(self):
        # Compile and exercise the real snapshot reader. No Android context or Telegram account required.
        style = (SRC / 'VentryStyle.java').read_text()
        style = '\n'.join(line for line in style.splitlines() if not line.startswith(('import ', 'package ')))
        with tempfile.TemporaryDirectory() as work:
            folder = Path(work)
            (folder/'VentryStyle.java').write_text(style)
            (folder/'Probe.java').write_text(PROBE)
            subprocess.run(['javac', '--release', '17', 'VentryStyle.java', 'Probe.java'], cwd=work, check=True)
            subprocess.run(['java', '-ea', '-cp', work, 'Probe'], cwd=work, check=True)

PROBE = """
class UserConfig { static int selectedAccount=0; }
class Port120 { static long owner(int id) { return id==0?1:0; } }
class ApplicationLoader { static Object applicationContext=new Object(); }
class VentrySettings {
    static SharedPreferences settings = new SharedPreferences();
    static SharedPreferences prefs(Object c,long id){return settings;}
}
class SharedPreferences {
    java.util.Map<String,Boolean> map=new java.util.HashMap<>();
    int index=0;
    boolean getBoolean(String key,boolean fallback){return map.getOrDefault(key,fallback);}
    int getInt(String key,int fallback){return "v3Accent".equals(key) ? index : fallback;}
}
class Probe {
    public static void main(String[] args) {
        SharedPreferences p=VentrySettings.settings;
        VentryStyle.activate(0);
        assert VentryStyle.chats(0) && VentryStyle.profile(0) && VentryStyle.pinTint(0)!=0;
        assert !VentryStyle.chats(1) && !VentryStyle.profile(1) && VentryStyle.pinTint(1)==0;
        assert !VentryStyle.activeBlack() && p.map.isEmpty();
        assert VentryStyle.unreadMark(0) && !VentryStyle.unreadMark(1);
        assert VentryStyle.themeStamp()==0;
        p.map.put("v21UnreadMark", false);
        VentryStyle.activate(0);
        assert !VentryStyle.unreadMark(0) && VentryStyle.themeStamp()!=0;
        p.map.remove("v21UnreadMark");
        VentryStyle.activate(0);
        assert VentryStyle.themeStamp()==0;
        p.index=2;
        p.map.put("v3ChatStyle", false);
        VentryStyle.read(0,p);
        assert !VentryStyle.chats(0) && VentryStyle.profile(0) && VentryStyle.pinTint(0)==0;
        assert VentryStyle.unreadMark(0) && VentryStyle.themeStamp()!=0;
        assert VentryStyle.accent(0,true)==VentryStyle.NIGHT[2];
        assert VentryStyle.accent(0,false)==VentryStyle.DAY[2];
        p.map.put("v3ProfileStyle", false);
        VentryStyle.activate(0);
        assert !VentryStyle.chats(0) && !VentryStyle.profile(0);
        UserConfig.selectedAccount=1;
        VentryStyle.activate(1);
        assert !VentryStyle.chats(1) && !VentryStyle.profile(1);
    }
}
"""

if __name__ == '__main__':
    unittest.main()
