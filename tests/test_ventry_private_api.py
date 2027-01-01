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

    def test_owner_header(self):
        from owner_api import ENTRY, seal_pair, encode_pair, aad
        from cryptography.hazmat.primitives.ciphers.aead import AESGCM
        from ventry_build import APP, CERT, VERSION
        self.assertEqual(ENTRY, "assets/ventry/telegram-api-v2")
        key = os.urandom(32)
        for value in ("1","12345678","2147483647"):
            pair = encode_pair(value, 'ab' * 16)
            data = seal_pair(pair, key, 1000909)
            self.assertEqual(len(data), 71)
            self.assertNotEqual(data, seal_pair(pair, key, 1000909))
            self.assertNotIn(pair, data)
            context = ("VentryGram/v2\n" + APP + ".web\n" + VERSION + "\n1000909\n").encode() + bytes.fromhex(CERT)
            self.assertEqual(context, aad(1000909))
            self.assertEqual(AESGCM(key).decrypt(data[:12], data[12:], context), pair.ljust(43, b'\0'))

    def test_apk_reader(self):
        from owner_api import ENTRY, seal_pair, encode_pair, aad
        from cryptography.hazmat.primitives.ciphers.aead import AESGCM
        from ventry_build import APP, CERT, VERSION
        java = Path(os.environ["ANDROID_HOME"]) / 'platforms/android-36/android.jar'
        with tempfile.TemporaryDirectory() as work:
            folder = Path(work)
            probe = folder / 'Probe.java'
            probe.write_text(PROBE)
            key = bytes(range(32))
            valid = seal_pair(encode_pair("12345", "ab" * 16), key, 1000909)
            def invalid(data):
                iv=os.urandom(12)
                return iv+AESGCM(key).encrypt(iv,data.ljust(43,b'\0'),aad(1000909))
            samples = [None,valid,b'',valid[:-1],valid+b'!',bytes([valid[0]^1])+valid[1:],
                       valid[:-1]+bytes([valid[-1]^1]),invalid(b'4\n'+b'a'*32),
                       invalid(b'2147483648\n'+b'a'*32),invalid(b'12345\n'+b'a'*32+b'\0X'),
                       seal_pair(encode_pair("12345", "ab" * 16), os.urandom(32), 1000909)]
            for i,data in enumerate(samples):
                with zipfile.ZipFile(folder / f'{i}.apk', 'w') as archive:
                    if data is not None:
                        archive.writestr(ENTRY, data)
            with zipfile.ZipFile(folder / 'legacy.apk','w') as archive:
                archive.writestr("assets/ventry/telegram-api-v1",b"12345\n"+b'a'*32)
            subprocess.run(['javac', '--release', '17', '-cp', str(java), '-d', work,
                            str(ROOT / 'src/org/telegram/ventrygram/TelegramAppConfig.java'), str(probe)], check=True)
            subprocess.run(['java', '-ea', '-cp', work + os.pathsep + str(java),
                            'org.telegram.ventrygram.Probe', APP+'.web',VERSION,CERT,str(len(samples))],
                           cwd=work, check=True)


PROBE = """
package org.telegram.ventrygram;
class VentryBuildMaterial {
    public static byte[] key() {
        byte[] key=new byte[32];
        for (byte i=0;i<32;i++) key[i]=i;
        return key;
    }
}
public class Probe {
    static void denied(String path,String pkg,String version,long code,byte[] cert) {
        try {
            TelegramAppConfig.bundled(path,pkg,version,code,cert);
            throw new AssertionError("Invalid bundle accepted");
        } catch (Exception expected) {}
    }
    public static void main(String[] args) throws Exception {
        byte[] cert=java.util.HexFormat.of().parseHex(args[2]);
        String pkg=args[0], version=args[1];
        long code=1000909;
        assert TelegramAppConfig.bundled("0.apk",pkg,version,code,cert)==null;
        String[] result=TelegramAppConfig.bundled("1.apk",pkg,version,code,cert);
        assert result[0].equals("12345") && result[1].equals("ab".repeat(16));
        for (int i=2;i<Integer.parseInt(args[3]);i++) denied(i+".apk",pkg,version,code,cert);
        denied("legacy.apk",pkg,version,code,cert);
        denied("1.apk",pkg+".changed",version,code,cert);
        denied("1.apk",pkg,version+".1",code,cert);
        denied("1.apk",pkg,version,code+1,cert);
        denied("1.apk",pkg,version,code,new byte[32]);
    }
}
"""

if __name__ == '__main__':
    unittest.main()
