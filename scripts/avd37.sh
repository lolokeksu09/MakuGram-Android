#!/usr/bin/env bash
# Independent Android 17 replay after the API 35 run. Never select a connected handset.
set -euo pipefail
: "${ANDROID_HOME:?}" "${RUNNER_TEMP:?}" "${GITHUB_WORKSPACE:?}"
[[ "${GITHUB_ACTIONS:-}" == true && "${GITHUB_EVENT_NAME:-}" == push ]]
[[ "${GITHUB_REF:-}" == refs/heads/port/026-forward-without-author ]]
[[ "$PWD" == "$GITHUB_WORKSPACE" && -f candidate/BUILD_METADATA.json && -f preview/BUILD_METADATA.json ]]
[[ -c /dev/kvm && -w /dev/kvm ]]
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
    adb -s emulator-5554 emu kill >/dev/null 2>&1 || true
    kill "$pid" 2>/dev/null || true
  fi
  exit "$result"
}
trap cleanup EXIT
df -h "$RUNNER_TEMP"
# The Gradle build uses an older tools revision which predates fractional platform IDs.
cli="$ANDROID_HOME/cmdline-tools/24.0/bin"
if [[ ! -x "$cli/sdkmanager" ]]; then
  sdkmanager 'cmdline-tools;24.0'
fi
[[ -x "$cli/sdkmanager" && -x "$cli/avdmanager" ]]
tools_java=${JAVA_HOME_21_X64:-$JAVA_HOME}
sdk37() {
  JAVA_HOME="$tools_java" "$cli/sdkmanager" --sdk_root="$ANDROID_HOME" --channel=0 "$@"
}
sdk37 --version
sdk37 --list > "$work/packages.txt"
image=
for release in 37.0 37 37.2 37.1; do
  package="system-images;android-$release;google_apis;x86_64"
  if awk -v package="$package" '$1 == package {found=1} END{exit !found}' "$work/packages.txt"; then
    image=$package
    break
  fi
done
if [[ -z "$image" ]]; then
  echo '::error::Stable API 37 Google APIs x86_64 system image unavailable. No API substitution.'
  grep -F 'system-images;android-37' "$work/packages.txt" || true
  exit 1
fi
echo "Android 17 image: $image"
sdk37 'emulator' "$image"
emulator="$ANDROID_HOME/emulator/emulator"
"$emulator" -version
"$emulator" -accel-check
# Isolate AVD configuration and writable disk from all other test devices.
export ANDROID_USER_HOME="$work/android-user"
export ANDROID_EMULATOR_HOME="$ANDROID_USER_HOME"
export ANDROID_AVD_HOME="$ANDROID_USER_HOME/avd"
mkdir -p "$ANDROID_AVD_HOME"
avd=ventry-android-17
JAVA_HOME="$tools_java" "$cli/avdmanager" create avd --name "$avd" --package "$image" \
  --device pixel_7 --path "$ANDROID_AVD_HOME/$avd.avd" </dev/null
test -f "$ANDROID_AVD_HOME/$avd.avd/config.ini"
adb start-server
if adb devices | grep -q '^emulator-5554[[:space:]]'; then
  echo '::error::Unexpected existing AVD. Refusing to reuse or stop it.'
  exit 1
fi
"$emulator" @"$avd" -port 5554 -no-window -no-snapshot -no-audio -no-boot-anim \
  -gpu software -accel on -memory 3072 -cores 2 > "$log" 2>&1 &
pid=$!
deadline=$((SECONDS + 180))
until [[ "$(adb -s emulator-5554 get-state 2>/dev/null || true)" == device ]]; do
  if ! kill -0 "$pid" 2>/dev/null || (( SECONDS >= deadline )); then
    echo '::error::API 37 emulator failed to connect'
    exit 1
  fi
  sleep 2
done
python3 scripts/emulator_smoke.py --api37 candidate
python3 scripts/emulator_smoke.py --api37 --preview preview
VENTRY_API=37 bash tests/offline/run.sh candidate
test -s ventry-ui-37/home.png
echo 'Android 17 API 37 PASS: both x86_64 packages, launch, offline instrumentation, UI captures.'
