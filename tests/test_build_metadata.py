#!/usr/bin/env python3
import hashlib
import pathlib
import sys
import tempfile
import unittest

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1] / "scripts"))
from build_metadata import describe

BADGING = ("package: name='dev.ventry.makugram.web' versionCode='74071' versionName='13.4.4' compileSdkVersion='36'\n"
           "application-debuggable\nnative-code: 'arm64-v8a'\n")
CERT = "Signer #1 certificate SHA-256 digest: " + "A" * 64 + "\n"
SHA = "b" * 40


class MetadataTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.apk = pathlib.Path(self.temp.name) / "MakuGram-Android-debug.apk"
        self.apk.write_bytes(b"fixture APK bytes")

    def info(self, badging=BADGING, cert=CERT, sha=SHA, mode="personal-test", run="123", attempt="1"):
        return describe(self.apk, badging, cert, sha, mode, run, attempt)

    def test_artifact_identity(self):
        result = self.info()
        self.assertEqual(result["apk_sha256"], hashlib.sha256(self.apk.read_bytes()).hexdigest())
        self.assertEqual(result["size_bytes"], self.apk.stat().st_size)
        self.assertEqual(result["signer_sha256"], "a" * 64)
        self.assertEqual(result["version_code"], 74071)
        self.assertEqual(result["version_name"], "13.4.4")
        self.assertEqual(result["overlay_commit"], SHA)
        self.assertEqual(result["run_id"], 123)
        self.assertEqual(result["abis"], ["arm64-v8a"])
        self.assertTrue(result["debuggable"])
        self.assertFalse(result["update_eligible"])
        self.assertEqual(result["signing"], "ephemeral-debug")
        self.apk.write_bytes(b"changed")
        self.assertNotEqual(result["apk_sha256"], self.info()["apk_sha256"])

    def test_reject_invalid_identity(self):
        for badging in (BADGING.replace("dev.ventry.makugram.web", "org.telegram.messenger"),
                        BADGING.replace("74071", "0"),
                        BADGING.replace("74071", "2100000001"),
                        BADGING.replace("application-debuggable\n", ""),
                        BADGING + BADGING,
                        BADGING.replace("arm64-v8a", "x86_64")):
            with self.subTest(badging=badging), self.assertRaises(ValueError):
                self.info(badging=badging)
        for cert in ("", CERT + CERT.replace("#1", "#2"), CERT.replace("A", "Z")):
            with self.subTest(cert=cert), self.assertRaises(ValueError):
                self.info(cert=cert)
        for kwargs in ({"sha": "short"}, {"mode": "release"}, {"run": "0"}, {"attempt": "x"}):
            with self.subTest(kwargs=kwargs), self.assertRaises(ValueError):
                self.info(**kwargs)

    def test_emulator_mode_requires_x86_64_only(self):
        x86 = BADGING.replace("arm64-v8a", "x86_64")
        self.assertEqual(self.info(badging=x86, mode="emulator-test")["abis"], ["x86_64"])
        for badging in (BADGING, x86.replace("'x86_64'", "'x86_64' 'arm64-v8a'")):
            with self.assertRaises(ValueError):
                self.info(badging=badging, mode="emulator-test")

    def test_configured_debug_can_have_multiple_abis(self):
        result = self.info(badging=BADGING.replace("'arm64-v8a'", "'arm64-v8a' 'x86_64'"), mode="apk")
        self.assertEqual(result["abis"], ["arm64-v8a", "x86_64"])
        self.assertFalse(result["update_eligible"])

    def test_preview_is_not_a_standard_candidate(self):
        preview = BADGING.replace("dev.ventry.makugram.web", "dev.ventry.makugram.preview.web")
        for mode, abi in (("preview-test","arm64-v8a"),("preview-emulator","x86_64")):
            badging = preview.replace("arm64-v8a", abi)
            verified = self.info(badging, mode=mode)
            self.assertEqual(verified["package"], "dev.ventry.makugram.preview.web")
            self.assertFalse(verified["update_eligible"])
            for other in ("apk", "personal-test", "emulator-test",
                          "preview-test" if mode == "preview-emulator" else "preview-emulator"):
                with self.assertRaises(ValueError):
                    self.info(badging, mode=other)
            with self.assertRaises(ValueError):
                self.info(BADGING.replace("arm64-v8a", abi), mode=mode)


if __name__ == "__main__":
    unittest.main()
