#!/usr/bin/env bash
# Spin up a new Android 17 emulator in the repository's isolated push workflow only.
# Source package from Google's sys-img/google_apis/sys-img2-4.xml, stable revision 8.
set -euo pipefail
: "${ANDROID_HOME:?}" "${RUNNER_TEMP:?}" "${GITHUB_WORKSPACE:?}"
[[ "${GITHUB_ACTIONS:-}" == true && "${GITHUB_EVENT_NAME:-}" == push ]]
[[ "${GITHUB_REF:-}" == refs/heads/port/026-forward-without-author ]]
[[ "$PWD" == "$GITHUB_WORKSPACE" && -c /dev/kvm && -w /dev/kvm ]]
work=$(mktemp -d "$RUNNER_TEMP/ventry-api37.XXXXXXXX")
log="$work/avd.log"
pid=
cleanup() {
  local result=$?
  trap - EXIT
  if [[ "$result" != 0 ]]; then
    echo "::error::Android 17 verification did not complete (exit $result)"
    adb devices -l || true
    if [[ -f "$log" ]]; then tail -n 100 "$log"; fi
  fi
  if [[ -n "$pid" ]] && kill -0 "$pid" 2>/dev/null; then
    adb -s emulator-5556 emu kill >/dev/null 2>&1 || true
    kill "$pid" 2>/dev/null || true
  fi
  exit "$result"
}
trap cleanup EXIT
df -h "$RUNNER_TEMP"
archive="$work/image.zip"
image="$work/system/x86_64"
curl --fail --silent --show-error --location --proto '=https' --proto-redir '=https' \
  --retry 3 --connect-timeout 20 --max-time 500 \
  'https://dl.google.com/android/repository/sys-img/google_apis/x86_64-37.0_r08.zip' -o "$archive"
test "$(stat -c %s "$archive")" = 2143899425
echo "a266cfbcf4d6c769b166c0af4d68eff0e4f4a5e3  $archive" | sha1sum -c -
unzip -q "$archive" -d "$work/system"
test -f "$image/system.img"
test -f "$image/ramdisk.img"
cat "$image/source.properties"
emulator="$ANDROID_HOME/emulator/emulator"
"$emulator" -version
"$emulator" -accel-check
# No shared SDK package index or prior AVD. The image directory is pinned explicitly.
export ANDROID_USER_HOME="$work/android-user"
export ANDROID_EMULATOR_HOME="$ANDROID_USER_HOME"
export ANDROID_AVD_HOME="$ANDROID_USER_HOME/avd"
avd=ventry-android-17
device="$ANDROID_AVD_HOME/$avd.avd"
mkdir -p "$device"
cat > "$ANDROID_AVD_HOME/$avd.ini" <<EOF
avd.ini.encoding=UTF-8
path=$device
target=android-37
EOF
cat > "$device/config.ini" <<EOF
AvdId=$avd
avd.ini.displayname=Ventry API 37
abi.type=x86_64
disk.dataPartition.size=6G
hw.cpu.arch=x86_64
hw.cpu.ncore=2
hw.ramSize=3072
hw.keyboard=yes
hw.dPad=no
hw.gps=yes
hw.gpu.enabled=yes
hw.gpu.mode=software
hw.lcd.width=1080
hw.lcd.height=1920
hw.lcd.density=420
hw.mainKeys=no
hw.sensors.orientation=yes
hw.camera.front=none
hw.camera.back=none
image.sysdir.1=$image/
tag.id=google_apis
tag.display=Google APIs
showDeviceFrame=no
skin.dynamic=yes
skin.name=1080x1920
skin.path=1080x1920
vm.heapSize=384
EOF
adb start-server
if adb devices | grep -q '^emulator-5556[[:space:]]'; then
  echo '::error::Unexpected existing AVD. Refusing to reuse or stop it.'
  exit 1
fi
"$emulator" @"$avd" -sysdir "$image" -port 5556 -no-window -no-snapshot -no-audio -no-boot-anim \
  -gpu software -accel on -memory 3072 -cores 2 > "$log" 2>&1 &
pid=$!
deadline=$((SECONDS + 180))
until [[ "$(adb -s emulator-5556 get-state 2>/dev/null || true)" == device ]]; do
  if ! kill -0 "$pid" 2>/dev/null || (( SECONDS >= deadline )); then
    echo '::error::API 37 emulator failed to connect'
    exit 1
  fi
  sleep 2
done
python3 scripts/emulator_smoke.py --api37 --boot-only
for key in ro.build.version.release ro.build.version.sdk ro.product.cpu.abilist; do
  echo "$key $(adb -s emulator-5556 shell getprop "$key")"
done
if [[ "${1:-}" == --boot-only ]]; then exit 0; fi
[[ $# == 0 && -f candidate/BUILD_METADATA.json && -f preview/BUILD_METADATA.json ]]
python3 scripts/emulator_smoke.py --api37 candidate
adb -s emulator-5556 shell cmd connectivity airplane-mode enable
adb -s emulator-5556 shell svc wifi disable
adb -s emulator-5556 shell svc data disable
[[ "$(adb -s emulator-5556 shell settings get global airplane_mode_on | tr -d '\r')" == 1 ]]
python3 scripts/emulator_smoke.py --api37 --preview preview
# Measurements refer only to this disconnected launch, never a production benchmark.
adb -s emulator-5556 shell dumpsys meminfo dev.ventry.gram.web > "$work/preview-memory"
grep -E 'TOTAL PSS:|TOTAL RSS:' "$work/preview-memory" || true
adb -s emulator-5556 shell dumpsys gfxinfo dev.ventry.gram.web > "$work/preview-frames"
grep -E 'Total frames rendered|Janky frames|percentile:' "$work/preview-frames" | head -n 8 || true
# Keep launch metrics separate from pager navigation.
python3 - <<'PY'
import re, subprocess, time
def command(*args):
    return subprocess.check_output(['adb','-s','emulator-5556','shell',*args],timeout=45,text=True).strip()
package='dev.ventry.gram.web'
pid=command('pidof',package)
width,height=map(int,re.findall(r'(\d+)x(\d+)',command('wm','size'))[-1])
def swipe(x1,x2):
    y=str(height//2)
    command('input','swipe',str(x1),y,str(x2),y,'420')
    time.sleep(4)
    if not pid or command('pidof',package)!=pid:
        raise RuntimeError('Preview exited or restarted on welcome pager swipe')
    if not any(package+'/' in line and ('ResumedActivity' in line or 'mCurrentFocus' in line)
               for line in command('dumpsys','activity','activities').splitlines()):
        raise RuntimeError('Preview left the foreground after swipe')
swipe(width*4//5,width//5)
swipe(width//5,width*4//5)
print('Intro swipe and return: unchanged foreground process')
PY
# A successful input command does not prove a page changed. Confirm each actual
# pager index and visible title on this same test package in a fresh process.
# Keep both independent results when an assertion fails in one of the two test packages.
# Both checks remain mandatory. Neither test runs against a signed-in account.
welcome_result=0
bash tests/offline/welcome.sh "$work" || welcome_result=$?
VENTRY_API=37 bash tests/offline/run.sh candidate
if (( welcome_result != 0 )); then exit "$welcome_result"; fi
test -s ventry-ui-37/home.png
cp "$work"/intro-0[1-3].png ventry-ui-37/
# Isolated read/upgrade and detached message checks on the already running device.
ANDROID_SERIAL=emulator-5556 bash scripts/check_currency_android.sh
ANDROID_SERIAL=emulator-5556 bash scripts/check_currency_ui.sh
echo 'Android 17 API 37 PASS: both x86_64 packages, launch, offline instrumentation, UI captures.'
