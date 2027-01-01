#!/usr/bin/env bash
# Isolated Android CI only. No account, app data, HTTP requests or provider credentials.
set -euo pipefail
: "${ANDROID_HOME:?}" "${RUNNER_TEMP:?}"
work=$(mktemp -d "$RUNNER_TEMP/currency.XXXXXXXX")
trap 'rm -rf -- "$work"' EXIT
sdk="$ANDROID_HOME/platforms/android-36/android.jar"
d8="$ANDROID_HOME/build-tools/36.0.0/d8"
mkdir "$work/classes"
javac --release 17 -encoding UTF-8 -cp "$sdk" -d "$work/classes" \
  src/org/telegram/ventrygram/Currency{Amounts,Snapshot}.java \
  tests/org/telegram/ventrygram/CurrencyAmountsTest.java tests/android/CurrencySnapshotTest.java
"$d8" --min-api 35 --lib "$sdk" --output "$work/checks.jar" "$work"/classes/org/telegram/ventrygram/*.class
if [[ "${1:-}" == --compile-only ]]; then exit 0; fi
[[ "${GITHUB_ACTIONS:-}" == true ]]
serial=${ANDROID_SERIAL:-emulator-5554}
[[ "$serial" == emulator-5554 || "$serial" == emulator-5556 ]]
device=(adb -s "$serial")
[[ "$("${device[@]}" shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]
remote=/data/local/tmp/maku-currency-checks.jar
chmod 0444 "$work/checks.jar"
"${device[@]}" push "$work/checks.jar" "$remote"
"${device[@]}" shell chmod 0444 "$remote"
for suite in CurrencyAmountsTest CurrencySnapshotTest; do
  timeout 60s "${device[@]}" shell "CLASSPATH=$remote app_process /system/bin org.telegram.ventrygram.$suite" | tr -d '\r' | tee "$work/$suite.log"
done
grep -Fq 'CurrencyAmounts:' "$work/CurrencyAmountsTest.log"
grep -Fxq 'CurrencySnapshot PASS' "$work/CurrencySnapshotTest.log"
