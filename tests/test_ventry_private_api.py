"""Use synthetic data and exercise the real APK reader on the JVM."""
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
import zipfile

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))


class PrivateApiTest(unittest.TestCase):
    def test_owner_config_must_be_complete(self):
        from owner_api import encode_pair
        dummy = "ab" * 16
        for identifier, value in [("", dummy), ("4", dummy), ("0", dummy), ("01", dummy),
                                  ("2147483648", dummy), ("12", ""), ("12", dummy + "0"),
                                  ("12", "g" * 32), ("12", "014b35b6184100b085b0d0572f9b5103")]:
            with self.assertRaises(ValueError):
                encode_pair(identifier, value)
        self.assertEqual(encode_pair("12345", dummy), ("12345\n" + dummy).encode("ascii"))

    def test_apk_reader(self):
        from owner_api import ENTRY, encode_pair
        java = Path(os.environ["ANDROID_HOME"]) / 'platforms/android-36/android.jar'
        with tempfile.TemporaryDirectory() as work:
            folder = Path(work)
            probe = folder / 'Probe.java'
            probe.write_text(PROBE)
            valid = encode_pair("12345", "ab" * 16)
            for i, data in enumerate([None, valid, b'4\n' + b'a'*32, valid+b'!', valid[:7],
                                      b'-12\n'+b'a'*32, b'2147483648\n'+b'a'*32]):
                with zipfile.ZipFile(folder / f'{i}.apk', 'w') as archive:
                    if data is not None:
                        archive.writestr(ENTRY, data)
            subprocess.run(['javac', '--release', '17', '-cp', str(java), '-d', work,
                            str(ROOT / 'src/org/telegram/makugram/TelegramAppConfig.java'), str(probe)], check=True)
            subprocess.run(['java', '-ea', '-cp', work + os.pathsep + str(java),
                            'org.telegram.makugram.Probe'], cwd=work, check=True)


PROBE = """
package org.telegram.makugram;
public class Probe {
    public static void main(String[] args) throws Exception {
        assert TelegramAppConfig.bundled("0.apk")==null;
        String[] result=TelegramAppConfig.bundled("1.apk");
        assert result[0].equals("12345") && result[1].equals("ab".repeat(16));
        for (int i=2;i<=6;i++) {
            try {
                TelegramAppConfig.bundled(i+".apk");
                throw new AssertionError("Invalid pair accepted");
            } catch (IllegalStateException expected) {}
        }
    }
}
"""

if __name__ == '__main__':
    unittest.main()
