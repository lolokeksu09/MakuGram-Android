#!/usr/bin/env python3
"""Fresh CI emulator only: boot, install a verified x86_64 APK, launch and observe."""
import hashlib
import json
import pathlib
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from build_metadata import PACKAGE, PREVIEW_PACKAGE

SERIAL = "emulator-5554"


def adb(*args, timeout=30):
    return subprocess.check_output(["adb", "-s", SERIAL, *args], timeout=timeout)


def shell(*args):
    return adb("shell", *args).decode("utf-8", errors="replace").strip()


def wait_for(predicate, seconds, label):
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        try:
            if predicate():
                return
        except (subprocess.CalledProcessError, subprocess.TimeoutExpired, ValueError):
            pass
        time.sleep(2)
    raise RuntimeError("Timed out: " + label)


def foreground(dump, package=PACKAGE):
    return any(package + "/" in line for line in dump.splitlines()
               if re.search(r"\b(?:topResumedActivity|mResumedActivity)\s*[:=]", line))


def boot_ready(package=PACKAGE, *, api="35"):
    if api not in ("35", "37"):
        raise ValueError("Unsupported Android API")
    wait_for(lambda: shell("getprop", "sys.boot_completed") == "1", 420, "Android boot")
    if shell("getprop", "ro.kernel.qemu") != "1" or shell("getprop", "ro.build.version.sdk") != api:
        raise RuntimeError("Unexpected target; refusing installation")
    if "x86_64" not in shell("getprop", "ro.product.cpu.abilist").split(","):
        raise RuntimeError("Emulator ABI mismatch")
    wait_for(lambda: shell("service", "check", "package") == "Service package: found",
             60, "Android package manager")
    # pm path returns exit 1 for an absent package. Listing packages is a
    # successful read even when the filter has no matches; match exactly.
    if "package:" + package in shell("pm", "list", "packages", package).splitlines():
        raise RuntimeError("Target already has VentryGram installed")
    print(f"Emulator preflight PASS: fresh API {api} x86_64 device, package manager ready.")


def welcome_pages(directory):
    """Keep the original frames from the clean preview only, before account fixtures."""
    width, height = map(int, re.findall(r"(\d+)x(\d+)", shell("wm", "size"))[-1])
    pid = shell("pidof", PREVIEW_PACKAGE)

    def verify():
        if not pid or shell("pidof", PREVIEW_PACKAGE) != pid or not foreground(
                shell("dumpsys", "activity", "activities"), PREVIEW_PACKAGE):
            raise RuntimeError("Welcome pager left the foreground or restarted")

    def swipe(start, end):
        y = str(height // 2)
        shell("input", "swipe", str(start), y, str(end), y, "480")
        time.sleep(4)
        verify()

    left, right = width // 5, width * 4 // 5
    verify()
    for page in range(1, 7):
        if page > 1:
            swipe(right, left)
        png = adb("exec-out", "screencap", "-p")
        if not png.startswith(b"\x89PNG\r\n\x1a\n"):
            raise RuntimeError("Invalid welcome screenshot")
        verify()
        with (directory / f"intro-{page:02}.png").open("xb") as file:
            file.write(png)
        print("Welcome page", page, hashlib.sha256(png).hexdigest(), flush=True)
    for _ in range(5):
        swipe(left, right)
    print("Intro swipe and return: unchanged foreground process")


def main(directory, preview=False, *, api="35"):
    directory = pathlib.Path(directory)
    meta = json.loads((directory / "BUILD_METADATA.json").read_text())
    package = PREVIEW_PACKAGE if preview else PACKAGE
    mode = "preview-emulator" if preview else "emulator-test"
    apk = directory / ("MakuGram-Preview.apk" if preview else "MakuGram-Android-debug.apk")
    if meta["package"] != package or meta["build_mode"] != mode or meta["abis"] != ["x86_64"]:
        raise RuntimeError("Unexpected emulator candidate identity")
    with apk.open("rb") as stream:
        if hashlib.file_digest(stream, "sha256").hexdigest() != meta["apk_sha256"]:
            raise RuntimeError("APK digest mismatch")
    boot_ready(package, api=api)
    if preview and "package:" + PACKAGE not in shell("pm", "list", "packages", PACKAGE).splitlines():
        raise RuntimeError("The original test install must be present for this check")
    shell("input", "keyevent", "82")
    result = adb("install", "--no-incremental", str(apk), timeout=180).decode()
    if "Success" not in result.splitlines():
        raise RuntimeError("APK install not confirmed")
    activity = shell("cmd", "package", "resolve-activity", "--brief", "-a",
                     "android.intent.action.MAIN", "-c", "android.intent.category.LAUNCHER", package).splitlines()[-1]
    if not activity.startswith(package + "/"):
        raise RuntimeError("Unexpected launcher component")
    if preview and api == "37":
        # Set the language through Android before the application's first Activity.
        shell("cmd", "locale", "set-app-locales", package, "--user", "0", "--locales", "ru-RU")
        languages = shell("cmd", "locale", "get-app-locales", package, "--user", "0")
        print("Preview locale:", languages)
        if "ru" not in languages:
            raise RuntimeError("Russian preview locale was not applied")
    start = shell("am", "start", "-W", "-n", activity)
    if "Status: ok" not in start or "Error:" in start:
        raise RuntimeError("Launcher did not report success: " + start[:500])
    for line in start.splitlines():
        if re.fullmatch(r"(?:TotalTime|WaitTime): [0-9]+|LaunchState: [A-Z_]+", line):
            print("Startup", package, line)
    wait_for(lambda: foreground(shell("dumpsys", "activity", "activities"), package), 90, "foreground activity")
    initial_pid = shell("pidof", package)
    if not re.fullmatch(r"[0-9]+", initial_pid):
        raise RuntimeError("Main process missing")
    def frames():
        data = shell("dumpsys", "gfxinfo", package)
        match = re.search(r"Total frames rendered:\s*(\d+)", data)
        return int(match[1]) if match else None

    if preview and api == "37":
        time.sleep(10)
        before_idle = frames()
        time.sleep(5)
        after_idle = frames()
        if before_idle is not None and after_idle is not None and after_idle >= before_idle:
            print("Idle frames in last five seconds:", after_idle - before_idle)
    else:
        time.sleep(15)
    if shell("pidof", package) != initial_pid or not foreground(shell("dumpsys", "activity", "activities"), package):
        raise RuntimeError("App exited or restarted during observation")
    # UI Automator can return the previous package's tree during an installation transition.
    # Require the requested app, still alive and in front, with an independent dump each time.
    for attempt in range(3):
        path = f"/sdcard/maku-{package}-{attempt}.xml"
        if attempt:
            time.sleep(2)
            if shell("pidof", package) != initial_pid or not foreground(shell("dumpsys", "activity", "activities"), package):
                raise RuntimeError("App exited or restarted during UI capture")
        try:
            shell("uiautomator", "dump", path)
            root = ET.fromstring(adb("exec-out", "cat", path))
            if any(node.get("package") == package for node in root.iter("node")):
                break
        except (ET.ParseError, subprocess.CalledProcessError, subprocess.TimeoutExpired):
            if attempt == 2:
                raise
    else:
        raise RuntimeError("No visible app UI in hierarchy")
    shot = adb("exec-out", "screencap", "-p")
    if not shot.startswith(b"\x89PNG\r\n\x1a\n"):
        raise RuntimeError("Screenshot invalid")
    crashes = adb("logcat", "-b", "crash", "-d", "-t", "500").decode(errors="replace")
    if re.search(r"Process:\s*" + re.escape(package) + r"(?:[:,\s]|$)", crashes) or package + " >>>" in crashes:
        raise RuntimeError("App crash detected")
    if preview:
        installed = shell("pm", "list", "packages", "dev.ventry.").splitlines()
        if not {"package:" + PACKAGE, "package:" + PREVIEW_PACKAGE} <= set(installed):
            raise RuntimeError("Missing simultaneous installation")
        print("Side-by-side PASS:", PACKAGE, PREVIEW_PACKAGE)
        # Freshly provisioned emulator only, before any instrumentation or account setup.
        workspace = os.getenv("GITHUB_WORKSPACE")
        if (os.getenv("GITHUB_ACTIONS") == "true" and os.getenv("GITHUB_EVENT_NAME") == "push"
                and workspace and directory.resolve() == pathlib.Path(workspace).resolve() / "preview"):
            launch = pathlib.Path(os.environ["RUNNER_TEMP"]) / ("ventry-launch-" + api + ".png")
            with launch.open("xb") as file:
                file.write(shot)
    print(f"Emulator smoke PASS: API {api} x86_64, fresh install, foreground UI, stable process for 15 seconds.")
    print("APK SHA-256:", meta["apk_sha256"])
    print("No login, account functions, ARM64 runtime or production update tested.")


if __name__ == "__main__":
    args = sys.argv[1:]
    api = "35"
    if args[:1] == ["--api37"]:
        api = "37"
        SERIAL = "emulator-5556"
        args = args[1:]
    if len(args) == 2 and args[0] == "--preview":
        main(args[1], preview=True, api=api)
    elif args == ["--boot-only"]:
        boot_ready(api=api)
        print("Boot-only infrastructure test; no APK built, installed or launched.")
    elif len(args) == 1 and not args[0].startswith("--"):
        main(args[0], api=api)
    else:
        raise SystemExit("Usage: emulator_smoke.py [--api37] [--preview] CANDIDATE_DIR | --boot-only")
