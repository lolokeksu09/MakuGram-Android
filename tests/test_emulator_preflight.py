#!/usr/bin/env python3
import hashlib
import json
import pathlib
import tempfile
import sys
import unittest
from unittest.mock import patch

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1] / "scripts"))
import emulator_smoke as smoke


class BootReadyTest(unittest.TestCase):
    def shell(self, *args):
        return {
            ("getprop", "sys.boot_completed"): "1",
            ("getprop", "ro.kernel.qemu"): "1",
            ("getprop", "ro.build.version.sdk"): "35",
            ("getprop", "ro.product.cpu.abilist"): "x86_64,x86",
            ("pm", "list", "packages", smoke.PACKAGE): "",
            ("service", "check", "package"): "Service package: found",
        }[args]

    def test_fresh_emulator(self):
        with patch.object(smoke, "shell", side_effect=self.shell) as shell:
            smoke.boot_ready()
        self.assertIn(unittest.mock.call("service", "check", "package"), shell.call_args_list)

    def test_similarly_named_package_is_not_the_target(self):
        def similar(*args):
            return "package:" + smoke.PACKAGE + ".other" if args == ("pm", "list", "packages", smoke.PACKAGE) else self.shell(*args)
        with patch.object(smoke, "shell", side_effect=similar):
            smoke.boot_ready()

    def test_reject_wrong_api(self):
        def wrong(*args):
            return "34" if args == ("getprop", "ro.build.version.sdk") else self.shell(*args)
        with patch.object(smoke, "shell", side_effect=wrong), self.assertRaises(RuntimeError):
            smoke.boot_ready()

    def test_reject_existing_app(self):
        def installed(*args):
            return "package:" + smoke.PACKAGE if args == ("pm", "list", "packages", smoke.PACKAGE) else self.shell(*args)
        with patch.object(smoke, "shell", side_effect=installed), self.assertRaises(RuntimeError):
            smoke.boot_ready()


class StartupContractTest(unittest.TestCase):
    """Fixture-level checks of the smoke harness; no real emulator calls."""

    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.directory = pathlib.Path(temp.name)
        self.apk = self.directory / "MakuGram-Android-debug.apk"
        self.apk.write_bytes(b"fixture APK")
        self.meta = {
            "package": smoke.PACKAGE,
            "build_mode": "emulator-test",
            "abis": ["x86_64"],
            "apk_sha256": hashlib.sha256(self.apk.read_bytes()).hexdigest(),
        }
        self.write_meta()
        self.component = smoke.PACKAGE + "/org.telegram.ui.LaunchActivity"
        self.foreground = "topResumedActivity=ActivityRecord{abc u0 " + self.component + " t1}"
        self.pid = "1234"
        self.ui = ('<hierarchy><node package="' + smoke.PACKAGE + '"/></hierarchy>').encode()
        self.screenshot = b"\x89PNG\r\n\x1a\nfixture"
        self.crash = b""
        self.install = b"Success\n"
        self.launch = "Status: ok"
        self.pid_reads = 0
        self.restart = False

    def write_meta(self):
        (self.directory / "BUILD_METADATA.json").write_text(json.dumps(self.meta))

    def shell(self, *args):
        if args == ("input", "keyevent", "82"):
            return ""
        if args[:2] == ("cmd", "package"):
            return self.component
        if args[:2] == ("am", "start"):
            return self.launch
        if args == ("dumpsys", "activity", "activities"):
            return self.foreground
        if args == ("pidof", smoke.PACKAGE):
            self.pid_reads += 1
            return "4321" if self.restart and self.pid_reads > 1 else self.pid
        if args == ("uiautomator", "dump", "/sdcard/maku-smoke.xml"):
            return "UI hierchary dumped"
        raise AssertionError("Unexpected shell command: " + repr(args))

    def adb(self, *args, timeout=30):
        if args == ("install", str(self.apk)):
            return self.install
        if args == ("exec-out", "cat", "/sdcard/maku-smoke.xml"):
            return self.ui
        if args == ("exec-out", "screencap", "-p"):
            return self.screenshot
        if args == ("logcat", "-b", "crash", "-d", "-t", "500"):
            return self.crash
        raise AssertionError("Unexpected adb command: " + repr(args))

    def run_smoke(self):
        def immediate(predicate, seconds, label):
            if not predicate():
                raise RuntimeError("Timed out: " + label)
        with patch.object(smoke, "boot_ready") as boot, \
             patch.object(smoke, "shell", side_effect=self.shell), \
             patch.object(smoke, "adb", side_effect=self.adb), \
             patch.object(smoke, "wait_for", side_effect=immediate), \
             patch.object(smoke.time, "sleep"):
            smoke.main(self.directory)
            boot.assert_called_once()

    def test_successful_fixture_path(self):
        self.run_smoke()
        self.assertEqual(self.pid_reads, 2)

    def test_digest_mismatch_stops_before_device_access(self):
        self.apk.write_bytes(b"changed")
        with patch.object(smoke, "boot_ready") as boot, \
             self.assertRaisesRegex(RuntimeError, "digest mismatch"):
            smoke.main(self.directory)
        boot.assert_not_called()

    def test_wrong_abi_stops_before_device_access(self):
        self.meta["abis"] = ["arm64-v8a"]
        self.write_meta()
        with patch.object(smoke, "boot_ready") as boot, \
             self.assertRaisesRegex(RuntimeError, "candidate identity"):
            smoke.main(self.directory)
        boot.assert_not_called()

    def test_reject_unconfirmed_install(self):
        self.install = b"Failure [INSTALL_FAILED_INVALID_APK]\n"
        with self.assertRaisesRegex(RuntimeError, "install not confirmed"):
            self.run_smoke()

    def test_reject_foreign_launcher(self):
        self.component = "com.example.other/.MainActivity"
        with self.assertRaisesRegex(RuntimeError, "launcher component"):
            self.run_smoke()

    def test_reject_failed_start(self):
        self.launch = "Status: timeout"
        with self.assertRaisesRegex(RuntimeError, "Launcher did not report success"):
            self.run_smoke()

    def test_reject_background_app(self):
        self.foreground = "topResumedActivity=ActivityRecord{abc u0 com.example.other/.Main t1}"
        with self.assertRaisesRegex(RuntimeError, "foreground activity"):
            self.run_smoke()

    def test_reject_restarted_process(self):
        self.restart = True
        with self.assertRaisesRegex(RuntimeError, "exited or restarted"):
            self.run_smoke()

    def test_reject_foreign_ui(self):
        self.ui = b'<hierarchy><node package="com.android.systemui"/></hierarchy>'
        with self.assertRaisesRegex(RuntimeError, "No visible app UI"):
            self.run_smoke()

    def test_reject_invalid_screenshot(self):
        self.screenshot = b"not a PNG"
        with self.assertRaisesRegex(RuntimeError, "Screenshot invalid"):
            self.run_smoke()

    def test_reject_recorded_crash(self):
        self.crash = ("Process: " + smoke.PACKAGE + ", PID: 1234\n").encode()
        with self.assertRaisesRegex(RuntimeError, "App crash detected"):
            self.run_smoke()


if __name__ == "__main__":
    unittest.main()
