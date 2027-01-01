"""Use real SDK tools and disposable keys, never an owner's signing material."""
from pathlib import Path
import os
import subprocess as sp
import sys
import tempfile
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "scripts"))
import owner_update as owner


class SigningTest(unittest.TestCase):
    def setUp(self):
        # Hosted runners install the SDK without adding the build-tools to PATH.
        directory = Path(os.environ["ANDROID_HOME"]) / "build-tools"
        for tools in sorted(directory.glob("*"), key=lambda p: tuple(
                int(x) for x in p.name.split("-")[0].split(".") if x.isdigit()), reverse=True):
            if all(os.access(tools / binary, os.X_OK) for binary in ("aapt2", "aapt", "apksigner")):
                sdk_path = patch.dict(os.environ, PATH=str(tools) + os.pathsep + os.environ["PATH"])
                sdk_path.start()
                self.addCleanup(sdk_path.stop)
                break

    def test_two_versions(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            key, foreign = root/"owner.p12", root/"other.p12"
            password = "disposable-fixture"
            for path in (key, foreign):
                owner.generate(path, password)
            with self.assertRaises(ValueError):
                owner.generate(key, password)
            sdk = Path(os.environ["ANDROID_HOME"])/"platforms"/os.getenv("TEST_PLATFORM", "android-36")/"android.jar"
            for code in (101, 102):
                manifest = root/"AndroidManifest.xml"
                manifest.write_text(f'<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="{owner.PACKAGE}" android:versionCode="{code}"><uses-sdk android:minSdkVersion="23" android:targetSdkVersion="35"/><application android:hasCode="false"/></manifest>')
                raw = root/"raw.apk"
                apk = root/f"{code}.apk"
                sp.run(["aapt2", "link", "-I", sdk, "--manifest", manifest, "-o", raw], check=True)
                sp.run(["apksigner", "sign", "--ks", foreign, "--ks-pass", "stdin", "--out", apk, raw],
                       input=password+"\n", text=True, check=True)
            first = owner.sign(root/"101.apk", root/"first.apk", key, password, {})
            second = owner.sign(root/"102.apk", root/"second.apk", key, password, first)
            self.assertEqual(first["certificate"], second["certificate"])
            saved = root/"MakuGram-102.apk"
            saved.write_bytes((root/"second.apk").read_bytes())
            self.assertEqual(owner.local_candidate(root, second), saved)
            with self.assertRaises(ValueError):
                owner.local_candidate(root, dict(second, certificate=first["certificate"][::-1]))
            saved.write_bytes((root/"first.apk").read_bytes())
            with self.assertRaises(ValueError):
                owner.local_candidate(root, second)
            with self.assertRaisesRegex(ValueError, "Подпись"):
                owner.sign(root/"102.apk", root/"wrong.apk", foreign, password, first)
            for code in (101, 102):
                with self.assertRaisesRegex(ValueError, "версия"):
                    owner.sign(root/f"{code}.apk", root/"old.apk", key, password, second)


if __name__ == "__main__":
    unittest.main()
