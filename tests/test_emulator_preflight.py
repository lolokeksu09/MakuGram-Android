#!/usr/bin/env python3
import hashlib
import json
import os
import pathlib
import subprocess
import tempfile
import sys
import unittest
from unittest.mock import patch

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1] / "scripts"))
import emulator_smoke as smoke


class WelcomePagerTest(unittest.TestCase):
    def test_six_raw_screens_and_return(self):
        captures = [b"\x89PNG\r\n\x1a\n" + bytes([i]) for i in range(6)]
        events = []
        def shell(*args):
            if args[:2] == ("wm","size"):
                return "Physical size: 1080x1920"
            if args[0] == "pidof":
                return "112"
            if args[0] == "dumpsys":
                return "topResumedActivity=ActivityRecord{abc u0 " + smoke.PREVIEW_PACKAGE + "/.Main}"
            if args[:2] == ("input","swipe"):
                events.append(int(args[2]) > int(args[4]))
                return ""
            raise AssertionError(args)
        with tempfile.TemporaryDirectory() as tmp, patch.object(smoke,"shell",side_effect=shell), \
                patch.object(smoke.time,"sleep"), patch.object(smoke,"adb",side_effect=captures) as adb:
            smoke.welcome_pages(pathlib.Path(tmp))
            self.assertEqual(events,[True]*5+[False]*5)
            self.assertEqual([p.read_bytes() for p in sorted(pathlib.Path(tmp).glob("intro-*.png"))],captures)
            self.assertEqual(adb.call_count,6)
            adb.assert_called_with("exec-out","screencap","-p")

    def test_reject_foreign_foreground_and_restarts(self):
        for pid,screen in (("100","another.app"),("101",smoke.PREVIEW_PACKAGE)):
            with tempfile.TemporaryDirectory() as tmp, patch.object(smoke,"shell",side_effect=[
                    "Physical size: 1080x1920", "100", pid, "topResumedActivity: "+screen+"/.Main"]), \
                    patch.object(smoke,"adb") as adb:
                with self.assertRaises(RuntimeError):
                    smoke.welcome_pages(pathlib.Path(tmp))
                adb.assert_not_called()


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

    def test_api_37_requires_explicit_selection(self):
        def api37(*args):
            return "37" if args == ("getprop", "ro.build.version.sdk") else self.shell(*args)
        with patch.object(smoke, "shell", side_effect=api37):
            with self.assertRaises(RuntimeError):
                smoke.boot_ready()
            smoke.boot_ready(api="37")
        with patch.object(smoke, "shell", side_effect=self.shell), self.assertRaises(RuntimeError):
            smoke.boot_ready(api="37")
        with patch.object(smoke, "shell") as device, self.assertRaises(ValueError):
            smoke.boot_ready(api="36")
        device.assert_not_called()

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
        if args[:2] == ("uiautomator", "dump"):
            self.assertRegex(args[2],r"^/sdcard/maku-dev[.]ventry[.](?:maku)?gram[.]web-[012][.]xml$")
            self.last_dump = args[2]
            return "UI hierchary dumped"
        raise AssertionError("Unexpected shell command: " + repr(args))

    def adb(self, *args, timeout=30):
        if args == ("install", "--no-incremental", str(self.apk)):
            return self.install
        if args[:2] == ("exec-out", "cat"):
            self.assertEqual(args[2],self.last_dump)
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

    def test_retry_stale_ui_not_process(self):
        real = self.adb
        captures = []
        def read(*args, **kwargs):
            if args[:2] == ("exec-out", "cat"):
                captures.append(args[2])
                if len(captures)==1:
                    return b'<hierarchy><node package="other"/></hierarchy>'
            return real(*args, **kwargs)
        self.adb=read
        self.run_smoke()
        self.assertEqual(len(set(captures)),2)
        self.assertEqual(self.pid_reads,3)

    def test_preview_requires_both_packages_to_coexist(self):
        alt = smoke.PREVIEW_PACKAGE
        self.apk = self.apk.rename(self.directory / "MakuGram-Preview.apk")
        self.meta.update(package=alt, build_mode="preview-emulator")
        self.write_meta()
        with self.assertRaisesRegex(RuntimeError, "identity"):
            smoke.main(self.directory)
        main = "package:" + smoke.PACKAGE
        self.component = alt + "/org.telegram.ui.LaunchActivity"
        self.foreground = "topResumedActivity=ActivityRecord{abc u0 " + self.component + " t1}"
        self.ui = ('<hierarchy><node package="' + alt + '"/></hierarchy>').encode()
        packages = {smoke.PACKAGE: "", "dev.ventry.": "package:" + alt}

        def shell(*args):
            if args[:3] == ("pm", "list", "packages"):
                return packages[args[3]]
            if args == ("pidof", alt):
                return self.pid
            return self.shell(*args)

        with patch.object(smoke, "boot_ready") as boot, patch.object(smoke.time, "sleep"), \
                patch.object(smoke, "shell", side_effect=shell), patch.object(smoke, "adb", side_effect=self.adb):
            with self.assertRaisesRegex(RuntimeError, "original test install"):
                smoke.main(self.directory, preview=True)
            packages[smoke.PACKAGE] = main
            with self.assertRaisesRegex(RuntimeError, "simultaneous"):
                smoke.main(self.directory, preview=True)
            packages["dev.ventry."] += "\n" + main
            with tempfile.TemporaryDirectory() as isolated:
                with patch.dict(smoke.os.environ, {
                    "GITHUB_WORKSPACE": isolated, "GITHUB_ACTIONS": "true",
                    "GITHUB_EVENT_NAME": "push", "RUNNER_TEMP": isolated
                }):
                    smoke.main(self.directory, preview=True)
                    self.assertFalse((smoke.pathlib.Path(isolated) / "ventry-launch-35.png").exists())
            boot.assert_called_with(alt, api="35")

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
        with self.assertRaisesRegex(RuntimeError, "Launcher did not report success: Status: timeout"):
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


class OfflineGuardTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = pathlib.Path(temp.name)
        self.script = pathlib.Path(__file__).resolve().parent / "offline/run.sh"
        self.env = dict(PATH=str(self.root) + os.pathsep + os.environ["PATH"],
                        RUNNER_TEMP=temp.name, ANDROID_HOME=temp.name,
                        GITHUB_WORKSPACE=temp.name, GITHUB_SHA="a"*40, GITHUB_RUN_ID="9",
                        GITHUB_ACTIONS="true", GITHUB_EVENT_NAME="push",
                        GITHUB_REF="refs/heads/port/026-forward-without-author")
        fake = self.root / "adb"
        fake.write_text("""#!/bin/sh
echo "$@" >> calls
case "$*" in
    "-s emulator-555"[46]" shell getprop ro.kernel.qemu") echo "${QEMU:-1}" ;;
    "-s emulator-555"[46]" shell getprop ro.build.version.sdk") echo "${API:-35}" ;;
    "-s emulator-555"[46]" shell getprop ro.product.cpu.abi") echo x86_64 ;;
    *) exit 9 ;;
esac
""")
        fake.chmod(0o700)

    def test_api37_uses_its_own_emulator(self):
        calls, _ = self.rejected(VENTRY_API="37", API="37")
        self.assertIn("emulator-5556 shell getprop ro.product.cpu.abi", calls)
        self.assertNotIn("emulator-5554", calls)

    def rejected(self, **kw):
        calls = self.root / "calls"
        calls.write_text("")
        r = subprocess.run(["bash", self.script, "candidate"], env=dict(self.env, **kw),
                           cwd=self.root, capture_output=True, text=True)
        self.assertNotEqual(r.returncode, 0)
        self.assertTrue(all("shell getprop" in s for s in calls.read_text().splitlines()))
        return calls.read_text(), r.stderr

    def test_require_ci_and_isolated_emulator(self):
        for env in (dict(GITHUB_ACTIONS="false"), dict(GITHUB_EVENT_NAME="pull_request"),
                    dict(GITHUB_REF="refs/heads/other")):
            self.assertEqual(self.rejected(**env)[0], "")
        self.assertEqual(len(self.rejected(QEMU="0")[0].splitlines()), 1)

    def test_api_opt_in(self):
        self.assertEqual(self.rejected(VENTRY_API="36")[0], "")
        self.assertEqual(len(self.rejected(API="37")[0].splitlines()), 2)
        self.assertEqual(len(self.rejected(VENTRY_API="37")[0].splitlines()), 2)
        self.assertEqual(len(self.rejected(VENTRY_API="37", API="37")[0].splitlines()), 3)

    def test_all_captures_collected(self):
        import re
        java = self.script.with_name("PrivacyCheck.java").read_text()
        pages = java.split("String[] PAGES = {", 1)[1].split("};", 1)[0]
        expected = {page.lower() for page in re.findall(r'"([A-Z_]+)"', pages)}
        expected.update(name.lower() + suffix for name, suffix in
                        re.findall(r'capturePage\([^,]+, "([A-Z_]+)", "(-[a-z]+)"\)', java))
        actual = self.script.read_text().split("pages=(", 1)[1].split(")", 1)[0].split()
        self.assertEqual(len(expected), 64)
        self.assertTrue({"home-typo", "ghost-details", "downloads-details", "backup-details"}.issubset(expected))
        self.assertTrue({"menu", "translate", "feeds", "find", "history", "home-currency",
                         "messages-currencies", "messages-spam"}.issubset(expected))
        self.assertTrue({"updates-dark", "design-dark", "control", "studio", "workspace", "support", "home-expanded", "focus", "vault", "insights", "focus-week", "insights-week", "insights-views", "insights-hours", "insights-month"}.issubset(expected))
        self.assertIn("checkFirstScreen(scroll, name)", java)
        self.assertIn("ventry-check-updates", java)
        self.assertCountEqual(expected, actual)

    def test_reject_foreign_or_changed_build(self):
        d = self.root / "candidate"
        d.mkdir()
        (d / "MakuGram-Android-debug.apk").write_bytes(b"fixture")
        m = dict(build_mode="emulator-test", abis=["x86_64"], package=smoke.PACKAGE,
                 overlay_commit="a"*40, run_id=9, signing="ephemeral-debug", apk_sha256="0"*64)
        for override, reason in ((dict(abis=["arm64-v8a"]), "Isolated emulator test"),
                                 (dict(signing="other"), "Different CI build"),
                                 (dict(run_id=10), "Different CI build"),
                                 (dict(overlay_commit="b"*40), "Different CI build"),
                                 ({}, "Candidate changed")):
            (d / "BUILD_METADATA.json").write_text(json.dumps(dict(m, **override)))
            self.assertIn(reason, self.rejected()[1])


if __name__ == "__main__":
    unittest.main()
