"""Install two pinned CI APKs on a disposable Android 11 ARM-translation AVD only."""
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess as sp
import sys
import time
import xml.etree.ElementTree as ET

from emulator_smoke import adb, shell, wait_for, foreground, PREVIEW_PACKAGE


def require(condition, detail):
    if not condition:
        raise RuntimeError(detail)


def digest(path):
    with path.open('rb') as f:
        return hashlib.file_digest(f, 'sha256').hexdigest()


def fetch(data, path):
    api = 'repos/lolokeksu09/MakuGram-Android/actions/artifacts/' + str(int(data['artifact']))
    meta = json.loads(sp.check_output(['gh', 'api', api]))
    require(meta['workflow_run']['head_sha'] == data['revision'] and not meta['expired']
            and meta['name'] == 'MakuGram-Preview.apk'
            and meta['digest'] == 'sha256:' + data['sha256'], 'Artifact metadata mismatch')
    with path.open('xb') as f:
        sp.run(['gh', 'api', api + '/zip'], stdout=f, check=True)
    require(digest(path) == data['sha256'], 'Unexpected artifact bytes')
    print('Verified artifact', data['artifact'], data['revision'], data['sha256'])


def installed():
    return set(shell('pm', 'list', 'packages', 'dev.ventry.makugram').splitlines())


def test(pair, paths):
    wait_for(lambda: shell('getprop', 'sys.boot_completed') == '1', 420, 'boot')
    require(shell('getprop', 'ro.kernel.qemu') == '1' and shell('getprop', 'ro.build.version.sdk') == '30'
            and 'arm64-v8a' in shell('getprop', 'ro.product.cpu.abilist').split(','), 'Need an ARM-capable AVD')
    require(not installed(), 'Fresh emulator required')
    shell('cmd', 'connectivity', 'airplane-mode', 'enable')
    shell('svc', 'wifi', 'disable')
    shell('svc', 'data', 'disable')
    require(shell('settings', 'get', 'global', 'airplane_mode_on') == '1', 'Offline test only')
    shell('input', 'keyevent', '82')
    for data, path in zip(pair, paths):
        pkg = data['package']
        require(digest(path) == data['sha256'], 'Changed file')
        sp.run(['apksigner', 'verify', str(path)], check=True)
        meta = sp.check_output(['aapt', 'dump', 'badging', str(path)], text=True)
        require(meta.startswith("package: name='" + pkg + "' ") and "versionName='" + data['version'] + "'" in meta.splitlines()[0]
                and "native-code: 'arm64-v8a'" in meta.splitlines() and 'application-debuggable' in meta.splitlines(),
                'Unexpected package, version, mode or ABI')
        require(b'Success' in adb('install', '--no-incremental', '--abi', 'arm64-v8a', str(path), timeout=180),
                'Installation failed')
        actual = shell('pm', 'path', pkg).removeprefix('package:')
        require(actual.startswith('/data/app/') and actual.endswith('/base.apk')
                and shell('sha256sum', actual).split()[0] == data['sha256'], 'Installed bytes differ')
        print('Installed ARM64', pkg, data['version'], data['sha256'], flush=True)
    require(installed() == {'package:' + data['package'] for data in pair}, 'Preview coexistence failure')
    component = shell('cmd', 'package', 'resolve-activity', '--brief', '-a', 'android.intent.action.MAIN',
                      '-c', 'android.intent.category.LAUNCHER', PREVIEW_PACKAGE).splitlines()[-1]
    require(component.startswith(PREVIEW_PACKAGE + '/'), 'Wrong launcher')
    try:
        require('Status: ok' in adb('shell', 'am', 'start', '-W', '-n', component, timeout=90).decode(), 'Launch failed')
        wait_for(lambda: foreground(shell('dumpsys', 'activity', 'activities'), PREVIEW_PACKAGE), 60, 'ARM64 UI')
        pid = shell('pidof', PREVIEW_PACKAGE)
        time.sleep(20)
        require(re.fullmatch(r'\d+', pid) and shell('pidof', PREVIEW_PACKAGE) == pid
                and foreground(shell('dumpsys', 'activity', 'activities'), PREVIEW_PACKAGE), 'Restart or lost focus')
        shell('uiautomator', 'dump', '/sdcard/preview-ui.xml')
        ui = ET.fromstring(adb('exec-out', 'cat', '/sdcard/preview-ui.xml'))
        require(any(node.get('package') == PREVIEW_PACKAGE for node in ui.iter('node')), 'No visible UI')
    finally:
        crashes = adb('logcat', '-b', 'crash', '-d', '-t', '350').decode(errors='replace')
        if PREVIEW_PACKAGE in crashes:
            raise RuntimeError('Preview crash: ' + crashes[-4000:])
    print('PASS: unchanged ARM64 APK, Android 11 x86_64 translation, side-by-side, foreground UI stable 20s')


if __name__ == '__main__':
    require(os.environ.get('GITHUB_ACTIONS') == 'true' and os.environ.get('GITHUB_EVENT_NAME') == 'push'
            and os.environ.get('GITHUB_REF') == 'refs/heads/port/026-forward-without-author', 'Isolated CI only')
    pair = json.loads(Path('quality/arm64-preview.json').read_text())
    require(len(pair) == 2 and pair[-1]['package'] == PREVIEW_PACKAGE, 'Expected old and new Preview packages')
    paths = [Path(os.environ['RUNNER_TEMP']) / ('preview-%d.apk' % i) for i in range(2)]
    if sys.argv[1:] == ['fetch']:
        for data, path in zip(pair, paths):
            fetch(data, path)
    elif sys.argv[1:] == ['test']:
        test(pair, paths)
    else:
        raise SystemExit('Specify fetch or test')
