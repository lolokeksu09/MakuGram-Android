#!/usr/bin/env bash
# Called only after the clean-install, digest and foreground checks on the disposable AVD.
set -euo pipefail
: "${ANDROID_HOME:?}" "${RUNNER_TEMP:?}"
[[ "${GITHUB_ACTIONS:-}" == true && "${GITHUB_EVENT_NAME:-}" == push ]]
[[ "${GITHUB_REF:-}" == refs/heads/port/026-forward-without-author ]]
api=${VENTRY_API:-35}
[[ "$api" == 35 || "$api" == 37 ]]
device=(adb -s emulator-5554)
if [[ "$api" == 37 ]]; then device=(adb -s emulator-5556); fi
prop() { "${device[@]}" shell getprop "$1" | tr -d '\r'; }
[[ "$(prop ro.kernel.qemu)" == 1 && "$(prop ro.build.version.sdk)" == "$api" && "$(prop ro.product.cpu.abi)" == x86_64 ]]
[[ "$(realpath "$1")" == "$GITHUB_WORKSPACE/candidate" ]]
python3 - "$1" <<'PY'
import hashlib, json, os, sys
from pathlib import Path
candidate = Path(sys.argv[1])
m = json.loads((candidate/'BUILD_METADATA.json').read_text())
if (m['build_mode'],m['abis'],m['package']) != ('emulator-test',['x86_64'],'dev.ventry.makugram.web'):
    raise SystemExit('Isolated emulator test build required')
if m['overlay_commit'] != os.environ['GITHUB_SHA'] or m['run_id'] != int(os.environ['GITHUB_RUN_ID']) or m['signing'] != 'ephemeral-debug':
    raise SystemExit('Different CI build')
with (candidate/'VentryGram-Android-debug.apk').open('rb') as f:
    if hashlib.file_digest(f,'sha256').hexdigest() != m['apk_sha256']:
        raise SystemExit('Candidate changed since smoke test')
PY
work=$(mktemp -d "$RUNNER_TEMP/offline.XXXXXXXX")
trap 'rm -rf -- "$work"' EXIT
tools="$ANDROID_HOME/build-tools/36.0.0"
sdk="$ANDROID_HOME/platforms/android-36/android.jar"
proj="$RUNNER_TEMP/telegram/TMessagesProj"
# Compile against the exact Java outputs used for this emulator APK. Package only the test.
mapfile -t roots < <(find "$proj/build/intermediates/javac" -path '*/org/telegram/ventrygram/VentrySettingsActivity.class' -type f)
[[ ${#roots[@]} == 1 ]]
classes=${roots[0]%/org/telegram/ventrygram/VentrySettingsActivity.class}
mkdir "$work/classes" "$work/dex"
javac --release 17 -encoding UTF-8 -proc:none -cp "$sdk:$classes" -d "$work/classes" tests/offline/PrivacyCheck.java
jar cf "$work/tests.jar" -C "$work/classes" .
"$tools/d8" --min-api 35 --lib "$sdk" --output "$work/dex" "$work/tests.jar"
"$tools/aapt2" link -I "$sdk" --manifest tests/offline/AndroidManifest.xml -o "$work/base.apk"
(cd "$work/dex" && zip -q "$work/base.apk" classes.dex)
"$tools/zipalign" -f 4 "$work/base.apk" "$work/aligned.apk"
# Only the disposable signer from this same emulator job. No APK or key upload.
"$tools/apksigner" sign --ks "$proj/config/release.keystore" --ks-key-alias androidkey \
    --ks-pass pass:android --key-pass pass:android --out "$work/tests.apk" "$work/aligned.apk"
"$tools/apksigner" verify "$work/tests.apk"
"${device[@]}" install --no-incremental "$work/tests.apk"
"${device[@]}" shell cmd connectivity airplane-mode enable
"${device[@]}" shell svc wifi disable
"${device[@]}" shell svc data disable
[[ "$("${device[@]}" shell settings get global airplane_mode_on | tr -d '\r')" == 1 ]]
# Do not reconnect this AVD. Its process is destroyed by the parent script.
sleep 3
timeout 260s "${device[@]}" shell am instrument -w \
  dev.ventry.makugram.offlinetest/dev.ventry.makugram.offlinetest.PrivacyCheck | tr -d '\r' | tee "$work/status"
grep -Fxq 'INSTRUMENTATION_RESULT: offline=PASS' "$work/status"
grep -Fxq 'INSTRUMENTATION_CODE: -1' "$work/status"
for option in ghostHideOnline ghostMarkRead ghostHideStoriesView hideActivity ghostMode; do
  grep -Fxq "INSTRUMENTATION_RESULT: typingRetainedAfter_${option}=true" "$work/status"
done
grep -Fq 'INSTRUMENTATION_RESULT: liveLocation=' "$work/status"
grep -Fq 'INSTRUMENTATION_RESULT: emoji=' "$work/status"
grep -Fq 'INSTRUMENTATION_RESULT: amoled=' "$work/status"
grep -Fq 'INSTRUMENTATION_RESULT: editor=' "$work/status"
grep -Fq 'INSTRUMENTATION_RESULT: shapes=' "$work/status"
grep -Fq 'INSTRUMENTATION_RESULT: settingsDesign=' "$work/status"
grep -Fq 'INSTRUMENTATION_RESULT: profiles=' "$work/status"
grep -Fq 'INSTRUMENTATION_RESULT: settings35=' "$work/status"
grep -Fq 'INSTRUMENTATION_RESULT: delivery36=' "$work/status"
grep -Fq 'INSTRUMENTATION_RESULT: backup=' "$work/status"
# Only the explicit offline renders drawn by PrivacyCheck. Never capture the device screen.
mkdir "$work/ventry-ui"
pages=(
  home ghost streamer hidden_dialogs mask_users full_users legacy_hidden_dialogs privacy
  messages notices media recent appearance context profile moderation about credits
  profiles design clean backup downloads diagnostics performance updates
  control studio focus vault insights workspace support home-expanded
  menu translate feeds find history home-currency messages-currencies messages-spam
  focus-week insights-week insights-views insights-month insights-hours
  studio-graphite studio-midnight studio-obsidian studio-glacier studio-glass
  home-typo ghost-details downloads-details backup-details
  home-dark ghost-dark design-dark updates-dark home-compact home-amoled home-search profiles-timed
)
for page in "${pages[@]}"; do
  "${device[@]}" exec-out run-as dev.ventry.makugram.web cat "files/ventry-ui/$page.png" > "$work/ventry-ui/$page.png"
done
python3 - "$work/ventry-ui" <<'PY'
import struct, sys
from pathlib import Path
directory = Path(sys.argv[1])
sizes = {}
for image in directory.glob('*.png'):
    data = image.read_bytes()
    if not data.startswith(b'\x89PNG\r\n\x1a\n\x00\x00\x00\rIHDR') or not data.endswith(b'IEND\xaeB\x60\x82'):
        raise SystemExit('Missing or truncated screenshot: ' + image.name)
    width, height = struct.unpack('>II', data[16:24])
    if width != 1080 or height == 0:
        raise SystemExit('Unexpected screenshot size: ' + image.name)
    print(image.name, width, height)
    sizes[image.stem] = height
for page in ('home','ghost','design','updates'):
    if (directory/(page+'-dark.png')).read_bytes() == (directory/(page+'.png')).read_bytes():
        raise SystemExit('Dark palette did not change ' + page)
for page, baseline in [('home-amoled', 'home-dark'), ('profiles-timed', 'profiles'), ('home-search', 'home'),
                       ('home-currency', 'home-search'), ('messages-currencies', 'messages'),
                       ('messages-spam', 'messages'), ('messages-spam', 'messages-currencies')]:
    if (directory/(page+'.png')).read_bytes() == (directory/(baseline+'.png')).read_bytes():
        raise SystemExit('Expected a distinct capture: ' + page)
if len({f.read_bytes() for f in directory.glob('studio-*.png')}) != 5:
    raise SystemExit('Studio presets must produce five distinct previews')
for key in ('ghost','backup','downloads'):
    if sizes[key+'-details'] <= sizes[key]:
        raise SystemExit('Panel did not expand: ' + key)
if sizes['home-search'] >= sizes['home']:
    raise SystemExit('Search did not filter the settings page')
if sizes['home-expanded'] <= sizes['home']:
    raise SystemExit('Expanding groups did not lengthen the settings page')
if sizes['home-compact'] >= sizes['home']:
    raise SystemExit('Compact mode did not shorten the settings page')
PY
target="$GITHUB_WORKSPACE/ventry-ui"
if [[ "$api" == 37 ]]; then target="$GITHUB_WORKSPACE/ventry-ui-37"; fi
mkdir "$target"
cp "$work/ventry-ui/"*.png "$target/"
if [[ -f "$RUNNER_TEMP/ventry-launch-$api.png" ]]; then
  cp "$RUNNER_TEMP/ventry-launch-$api.png" "$target/launch.png"
fi
