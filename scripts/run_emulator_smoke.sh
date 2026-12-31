#!/usr/bin/env bash
# Run only on a fresh isolated CI host. Preserve emulator diagnostics on failure.
set -euo pipefail
candidate=${1:?candidate directory or --boot-only required}
: "${ANDROID_HOME:?Android SDK required}" "${RUNNER_TEMP:?isolated runner required}"
[[ "${GITHUB_ACTIONS:-}" == true ]] || { echo "CI runner required"; exit 1; }
log="$RUNNER_TEMP/maku-emulator.log"
emulator="$ANDROID_HOME/emulator/emulator"
avd=maku-ci-smoke
pid=
cleanup() {
  local result=$?
  trap - EXIT
  if [[ "$result" != 0 ]]; then
    echo "::group::Emulator startup diagnostics"
    adb devices -l || true
    if [[ -f "$log" ]]; then tail -n 160 "$log"; fi
    echo "::endgroup::"
  fi
  if [[ -n "$pid" ]] && kill -0 "$pid" 2>/dev/null; then
    adb -s emulator-5554 emu kill >/dev/null 2>&1 || true
    # Give the emulator time to close its ADB transport before signalling this job's process.
    for ((attempt=0; attempt<20; attempt++)); do
      kill -0 "$pid" 2>/dev/null || break
      sleep 1
    done
    if kill -0 "$pid" 2>/dev/null; then kill "$pid" 2>/dev/null || true; fi
  fi
  exit "$result"
}
trap cleanup EXIT
adb start-server
adb devices -l
if adb devices | grep -q '^emulator-5554[[:space:]]'; then
  echo "Existing emulator at target serial; refusing to reuse"
  exit 1
fi
"$emulator" -version
df -h "$RUNNER_TEMP"
free -m
# Use a single, fresh configuration root for both SDK tools and QEMU.
export ANDROID_USER_HOME="$RUNNER_TEMP/maku-android-user"
export ANDROID_EMULATOR_HOME="$ANDROID_USER_HOME"
export ANDROID_AVD_HOME="$ANDROID_USER_HOME/avd"
mkdir -p "$ANDROID_AVD_HOME"
# A named hardware profile avoids the interactive custom-profile prompt.
avdmanager list device -c > "$RUNNER_TEMP/maku-device-profiles.txt"
grep -Fx 'pixel_2' "$RUNNER_TEMP/maku-device-profiles.txt"
avdmanager create avd --name "$avd" --package 'system-images;android-35;google_apis;x86_64' --device pixel_2 --path "$ANDROID_AVD_HOME/$avd.avd" </dev/null
echo "AVD manager inventory:"
avdmanager list avd
echo "AVD directory contents:"
find "$ANDROID_AVD_HOME" -maxdepth 2 -type f -printf '%P\n'
test -f "$ANDROID_AVD_HOME/$avd.ini"
test -f "$ANDROID_AVD_HOME/$avd.avd/config.ini"
echo "Emulator inventory:"
"$emulator" -list-avds > "$RUNNER_TEMP/maku-avd-list.txt"
cat "$RUNNER_TEMP/maku-avd-list.txt"
grep -Fx "$avd" "$RUNNER_TEMP/maku-avd-list.txt"
"$emulator" @"$avd" -port 5554 -no-window -no-snapshot -no-audio -no-boot-anim -gpu software -accel on -memory 2048 -cores 2 -verbose > "$log" 2>&1 &
pid=$!
# Detect process death immediately instead of waiting seven minutes for a missing ADB serial.
deadline=$((SECONDS + 180))
while [[ "$(adb -s emulator-5554 get-state 2>/dev/null || true)" != device ]]; do
  if ! kill -0 "$pid" 2>/dev/null; then
    echo "Emulator process exited before ADB connected"
    wait "$pid" || true
    exit 1
  fi
  if (( SECONDS >= deadline )); then
    echo "Emulator process did not connect to ADB"
    exit 1
  fi
  sleep 2
done
echo "Emulator connected; beginning requested checks"
if [[ "$candidate" == --currency-ui ]]; then
  python3 scripts/emulator_smoke.py --boot-only
  bash scripts/check_currency_ui.sh
  exit 0
fi
python3 scripts/emulator_smoke.py "$candidate"
if [[ "$candidate" != --boot-only ]]; then
  if [[ "${MAKU_PREVIEW:-}" == true ]]; then
    python3 scripts/emulator_smoke.py --preview preview
  fi
  bash scripts/check_currency_android.sh
  PATH="$ANDROID_HOME/build-tools/36.0.0:$PATH" python3 tests/test_owner_update.py
  bash tests/offline/run.sh "$candidate"
  if [[ ! -f "$ANDROID_HOME/platforms/android-35/android.jar" ]]; then
    sdkmanager 'platforms;android-35'
  fi
  bash scripts/check_currency_ui.sh
fi
