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
  if [[ -n "$pid" ]]; then
    adb -s emulator-5554 emu kill >/dev/null 2>&1 || true
    kill "$pid" 2>/dev/null || true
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
printf 'no\n' | avdmanager create avd --name "$avd" --package 'system-images;android-35;google_apis;x86_64'
"$emulator" -list-avds | grep -Fx "$avd"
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
python3 scripts/emulator_smoke.py "$candidate"
