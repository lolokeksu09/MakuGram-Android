"""Release selection and changelog bounds, no live repo, token or installer."""
from pathlib import Path
import tempfile
import subprocess
import unittest

SRC = Path(__file__).resolve().parents[1] / 'src/org/telegram/ventrygram'


class VentryReleaseTest(unittest.TestCase):
    def test_release_identity_and_display(self):
        with tempfile.TemporaryDirectory() as work:
            probe = Path(work) / 'Probe.java'
            probe.write_text(PROBE, encoding='utf-8')
            subprocess.run(['javac', '--release', '17', '-encoding', 'UTF-8', '-d', work,
                            str(SRC / 'VentryRelease.java'), str(probe)], check=True)
            subprocess.run(['java', '-ea', '-cp', work, 'org.telegram.ventrygram.Probe'], check=True)

    def test_checks_before_install_prompt(self):
        updater = (SRC / 'PortUpdater.java').read_text(encoding='utf-8')
        for guard in ['VentryRelease.PACKAGE.equals(host.getPackageName())', 'VentryRelease.newer(current,tag)',
                      'VentryRelease.asset(tag,', 'VentryRelease.notes(', 'if (!manual && !Port120.flag',
                      'PortPolicy.trustedHost(', 'setInstanceFollowRedirects(false)', 'valid(p,user,host)',
                      'getUserInfo()!=null', 'code==404', 'code==403', 'code==429',
                      'transfer(url,output,size)!=size', 'VentryRelease.PACKAGE.equals(archive.packageName)']:
            self.assertIn(guard, updater)
        self.assertLess(updater.index('UpdatePackage.inspect('), updater.index('VentryRelease.candidate('))
        self.assertLess(updater.index('VentryRelease.candidate('), updater.index('offer(p,user,host'))
        self.assertNotIn('Html.fromHtml', updater)
        self.assertNotIn('setAutoLinkMask', updater)


PROBE = r"""
package org.telegram.ventrygram;
public class Probe {
    public static void main(String[] args) {
        assert VentryRelease.PACKAGE.equals("dev.ventry.gram.web");
        for (String tag : new String[]{null, "", "3", "3.", "3.1.", "v01.0", "1.00", "1.0.00", "1.0.0.0", "3.1.0-debug", "3.1.0+build",
                "v03.1.2", "3.00.0", "33.0.0 ", "v3.0.0.apk", "v9999999999.1.1", "1.0vv", "v1.0v", "1.0V", "1.00v", "0.9v",
                "01.0v", "1.v", "1.1v-beta", "1.0v.apk", "1.0v ", "1.0v\n"}) {
            assert !VentryRelease.newer("3.0.0", tag);
            assert !VentryRelease.newer(tag, "3.0.0");
        }
        assert VentryRelease.VERSION.equals("1.0v");
        assert VentryRelease.version("1.0v").equals("1.0v");
        assert VentryRelease.newer("1.0", "1.0v");
        assert VentryRelease.newer("3.6", "1.0v");
        assert VentryRelease.newer("1.0v", "1.0.1v");
        assert VentryRelease.newer("1.9v", "1.10v");
        assert VentryRelease.newer("1.0.9v", "1.1v");
        assert VentryRelease.newer("3.0v", "3.0.1v");
        assert !VentryRelease.newer("1.0v", "1.0.0v");
        assert !VentryRelease.newer("1.0v", "v9.9");
        assert !VentryRelease.candidate("1.0v", "1.0v", null);
        assert !VentryRelease.candidate("1.0v", "1.1v", "v1.1");
        assert !VentryRelease.candidate("1.1v", "1.0v", null);
        assert VentryRelease.candidate("1.0v", "1.1v", "1.1v");
        String app = "VentryGram-1.0v-arm64.apk";
        String link = "https://github.com/lolokeksu09/VentryGram/releases/download/1.0v/" + app;
        assert VentryRelease.asset("1.0v", app, link, true);
        assert !VentryRelease.asset("v1.0", app, link, true);
        assert !VentryRelease.asset("1.0v", app, link, false);
        assert !VentryRelease.asset("1.0v", app, link.replace("/1.0v/", "/v1.0/"), true);
        assert VentryRelease.candidate("2.1", "3.0", "v3.0");
        for (String from : new String[]{"2.1", "3.0", "3.0.1", "3.0.2", "3.0.3", "3.0.4", "3.1", "3.2", "3.3", "3.4", "3.5", "3.6"}) {
            assert VentryRelease.candidate(from, VentryRelease.VERSION, "1.0v");
            assert !VentryRelease.candidate(VentryRelease.VERSION, from, null);
        }
        assert !VentryRelease.candidate("3.0", VentryRelease.VERSION, "v3.0.1");
        assert !VentryRelease.newer(VentryRelease.VERSION, "v3.0.4");
        assert VentryRelease.version("v1.0").equals("1.0");
        for (String legacy : new String[]{"3.0.0", "v3.0.1", "3.0.2", "3.0.3"}) {
            assert VentryRelease.candidate(legacy, "1.0", "v1.0");
            assert !VentryRelease.newer("1.0", legacy);
            assert VentryRelease.newer(legacy, "v3.0");
            assert !VentryRelease.newer("3.0", legacy);
            assert !VentryRelease.candidate("1.0.1", legacy, null);
        }
        assert !VentryRelease.newer("3.0", "v3.0");
        assert !VentryRelease.newer("3.0", "v2.1");
        assert VentryRelease.newer("3.0", "3.0.4");
        assert VentryRelease.newer("3.0", "3.1");
        assert !VentryRelease.newer("1.0", "v1.0.0");
        assert !VentryRelease.newer("1.0.0", "1.0");
        assert !VentryRelease.newer("1.0", "0.99");
        assert VentryRelease.candidate("1.0", "1.0.1", "v1.0.1");
        assert VentryRelease.candidate("1.0", "1.1", "v1.1");
        assert !VentryRelease.candidate("1.0", "1.2", "v1.1");
        assert VentryRelease.newer("1.9", "1.10");
        assert VentryRelease.newer("1.2.9", "1.3");
        assert VentryRelease.newer("1.0", "v2.0");
        String base="https://github.com/lolokeksu09/VentryGram/releases/download/v1.0/";
        String apk="VentryGram-1.0-arm64.apk";
        assert VentryRelease.asset("v1.0",apk,base+apk,true);
        assert !VentryRelease.asset("v1.0",apk,base+apk,false);
        assert !VentryRelease.asset("v1.0","VentryGram-3.0.3-arm64.apk",base+apk,true);
        assert !VentryRelease.newer("3.1.0", "3.0.9");
        assert !VentryRelease.newer("3.0.0", "v3.0.0");
        assert VentryRelease.newer("v3.9.4", "v3.10.0");
        assert VentryRelease.newer("3.10.8", "3.10.10");
        assert VentryRelease.candidate("3.0.0", "3.0.1", "v3.0.1");
        assert !VentryRelease.candidate("3.0.0", "3.0.2", "v3.0.1");
        assert !VentryRelease.candidate("3.0.0", "3.0.0", null);
        assert VentryRelease.candidate("3.0.0", "3.1.0", null);
        String url="https://github.com/lolokeksu09/VentryGram/releases/download/v3.1.0/";
        String arm="VentryGram-3.1.0-arm64.apk";
        assert VentryRelease.asset("v3.1.0", arm, url+arm, true);
        assert !VentryRelease.asset("v3.1.0", arm, url+arm, false);
        assert !VentryRelease.asset("3.1.0", arm, url+arm, true);
        assert !VentryRelease.asset("v3.1.0", arm, url+arm+"?extra", true);
        assert !VentryRelease.asset("v3.1.0", arm, url.replace("github.com","example.org")+arm, true);
        assert !VentryRelease.asset("v3.1.0", arm, url.replace("lolokeksu09","another-owner")+arm, true);
        assert !VentryRelease.asset("v3.1.0", arm, url.replace("/VentryGram/","/other-client/")+arm, true);
        assert VentryRelease.asset("v3.1.0", "VentryGram-3.1.0.apk", url+"VentryGram-3.1.0.apk", false);
        for (String name : new String[]{"MakuGram-3.1.0.apk","VentryGram-3.1.0-x86.apk","VentryGram-debug.apk",
                "prefix"+arm,"VentryGram-3.1.0-arm64.apk.zip","VentryGram-3.1.1-arm64.apk","../"+arm}) {
            assert !VentryRelease.asset("v3.1.0", name, url+name, true);
        }
        assert VentryRelease.notes(null).isEmpty();
        assert VentryRelease.notes("  Тест\r\n• changelog\u202e\u0000 ").equals("Тест\n• changelog");
        assert VentryRelease.notes("a\n".repeat(90)).split("\n").length<=19;
        String note=VentryRelease.notes("a".repeat(1196)+"😀"+"x".repeat(10000));
        assert note.length()<=1200 && note.endsWith("😀…");
    }
}
"""

if __name__ == '__main__':
    unittest.main()
