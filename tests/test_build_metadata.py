#!/usr/bin/env python3
import hashlib
import pathlib
import sys
import tempfile
import unittest

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1] / "scripts"))
from build_metadata import VERSION, PREVIEW_PACKAGE, app_label_edits, describe

BADGING = ("package: name='dev.ventry.makugram.web' versionCode='74949' versionName='13.5.0' compileSdkVersion='36'\n"
           "application-label:'VentryGram Test'\n"
           "application-debuggable\nnative-code: 'arm64-v8a'\n")
CERT = "Signer #1 certificate SHA-256 digest: " + "A" * 64 + "\n"
SHA = "b" * 40


class MetadataTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.apk = pathlib.Path(self.temp.name) / "VentryGram-Android-debug.apk"
        self.apk.write_bytes(b"fixture APK bytes")

    def info(self, badging=BADGING, cert=CERT, sha=SHA, mode="personal-test", run="123", attempt="1"):
        return describe(self.apk, badging, cert, sha, mode, run, attempt)

    def test_artifact_identity(self):
        result = self.info()
        self.assertEqual(result["apk_sha256"], hashlib.sha256(self.apk.read_bytes()).hexdigest())
        self.assertEqual(result["size_bytes"], self.apk.stat().st_size)
        self.assertEqual(result["signer_sha256"], "a" * 64)
        self.assertEqual(result["version_code"], 74949)
        self.assertEqual(result["version_name"], "13.5.0")
        self.assertEqual(result["upstream_commit"], "6121048fa20114a8a44534ffad0758a5587be63d")
        self.assertEqual(result["overlay_commit"], SHA)
        self.assertEqual(result["run_id"], 123)
        self.assertEqual(result["abis"], ["arm64-v8a"])
        self.assertTrue(result["debuggable"])
        self.assertFalse(result["update_eligible"])
        self.assertEqual(result["signing"], "ephemeral-debug")
        self.apk.write_bytes(b"changed")
        self.assertNotEqual(result["apk_sha256"], self.info()["apk_sha256"])

    def test_reject_previous_telegram_base(self):
        for mode, package, abi in (("personal-test", "dev.ventry.makugram.web", "arm64-v8a"),
                                   ("preview-emulator", PREVIEW_PACKAGE, "x86_64")):
            stale = BADGING.replace("13.5.0", "13.4.4").replace("dev.ventry.makugram.web", package).replace("arm64-v8a", abi)
            with self.subTest(mode=mode), self.assertRaisesRegex(ValueError, "version name"):
                self.info(stale, mode=mode)

    def test_reject_invalid_identity(self):
        for badging in (BADGING.replace("dev.ventry.makugram.web", "org.telegram.messenger"),
                        BADGING.replace("74949", "0"),
                        BADGING.replace("74949", "2100000001"),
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

    def test_localized_labels_for_test_and_preview(self):
        root = pathlib.Path(self.temp.name)
        default = root / "TMessagesProj/src/main/res/values/strings.xml"
        localized = default.parents[1] / "values-ru/strings.xml"
        other = '<string name="AppNameDescription">Telegram</string>'
        template = ('<resources><string name="AppName">{0}</string>'
                    '<string name="AppNameBeta">{1}</string>'
                    '<string name="AppNameDebug">{2}</string>' + other + '</resources>')
        for path, name in ((default, "Telegram"), (localized, "Телеграм")):
            path.parent.mkdir(parents=True)
            path.write_text(template.format(name, name + " Beta", name + " Debug"))
        with self.assertRaisesRegex(ValueError, "test application label"):
            app_label_edits(root, preview=True)
        for preview, label in ((False, "VentryGram Test"), (True, "VentryGram")):
            pending = app_label_edits(root, preview=preview)
            self.assertEqual(set(pending), {default, localized})
            for path, content in pending.items():
                self.assertEqual(content, template.format(label, label, label))
                path.write_text(content)
        default.write_text("<resources/>")
        with self.assertRaisesRegex(ValueError, "default application labels"):
            app_label_edits(root)

    def test_reject_stale_or_mixed_brand(self):
        for badging in (BADGING.replace("VentryGram Test", "VentryGram"),
                        BADGING.replace("VentryGram Test", "MakuGram Test"),
                        BADGING + "application-label-ru:'Telegram'\n"):
            with self.assertRaisesRegex(ValueError, "application label"):
                self.info(badging)
        for old in ("dev.ventry.ventrygram.v2.web", "dev.ventry.ventrygram.web", "dev.ventry.makugram.preview.web", "dev.ventry.makugram.preview135.web"):
            with self.assertRaisesRegex(ValueError, "package"):
                self.info(BADGING.replace("dev.ventry.makugram.web", old), mode="preview-test")

    def test_preview_is_not_a_standard_candidate(self):
        preview = BADGING.replace("dev.ventry.makugram.web", PREVIEW_PACKAGE)
        preview = preview.replace("13.5.0",VERSION).replace("application-debuggable\n","")
        preview = preview.replace("VentryGram Test", "VentryGram")
        for mode, abi in (("preview-test","arm64-v8a"),("preview-emulator","x86_64")):
            badging = preview.replace("arm64-v8a", abi)
            verified = self.info(badging, mode=mode)
            self.assertEqual(verified["package"], "dev.ventry.gram.web")
            self.assertEqual(verified["version_name"], "1.0v")
            self.assertFalse(verified["debuggable"])
            with self.assertRaisesRegex(ValueError, "debuggable"):
                self.info(badging + "application-debuggable\n",mode=mode)
            self.assertFalse(verified["update_eligible"])
            for other in ("apk", "personal-test", "emulator-test",
                          "preview-test" if mode == "preview-emulator" else "preview-emulator"):
                with self.assertRaises(ValueError):
                    self.info(badging, mode=other)
            with self.assertRaises(ValueError):
                self.info(BADGING.replace("arm64-v8a", abi), mode=mode)


if __name__ == "__main__":
    unittest.main()
