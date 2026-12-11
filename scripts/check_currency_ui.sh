#!/usr/bin/env bash
# Build a standalone fixture. It has no network permission or access to MakuGram data.
set -euo pipefail
: "${ANDROID_HOME:?}" "${RUNNER_TEMP:?}"
work=$(mktemp -d "$RUNNER_TEMP/currency-ui.XXXXXXXX")
trap 'rm -rf -- "$work"' EXIT
tools="$ANDROID_HOME/build-tools/${CURRENCY_TOOLS:-36.0.0}"
sdk="$ANDROID_HOME/platforms/android-35/android.jar"
mkdir "$work/classes" "$work/dex"
javac --release 17 -encoding UTF-8 -cp "$sdk" -d "$work/classes" \
  src/org/telegram/makugram/Currency{Amounts,Snapshot,Dialogs,Rates,TargetsDialog,InlineSpan}.java \
  tests/org/telegram/makugram/CurrencyAmountsTest.java tests/android/CurrencySnapshotTest.java \
  tests/currency-ui/*.java
jar cf "$work/classes.jar" -C "$work/classes" .
"$tools/d8" --min-api 34 --lib "$sdk" --output "$work/dex" "$work/classes.jar"
"$tools/aapt2" link -I "$sdk" --manifest tests/currency-ui/AndroidManifest.xml -o "$work/ui.apk"
(cd "$work/dex" && zip -q "$work/ui.apk" classes.dex)
"$tools/zipalign" -f 4 "$work/ui.apk" "$work/aligned.apk"
keytool -genkeypair -keystore "$work/fixture.jks" -alias fixture -storepass android -keypass android \
  -keyalg RSA -keysize 2048 -validity 2 -dname CN=Fixture
"$tools/apksigner" sign --ks "$work/fixture.jks" --ks-pass pass:android --out "$work/check.apk" "$work/aligned.apk"
"$tools/apksigner" verify "$work/check.apk"
if [[ "${1:-}" == --compile-only ]]; then exit 0; fi
[[ "${GITHUB_ACTIONS:-}" == true ]]
device=(adb -s emulator-5554)
[[ "$("${device[@]}" shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]
"${device[@]}" shell input keyevent 82
"${device[@]}" install "$work/check.apk"
"${device[@]}" shell am start -W -n dev.ventry.currencycheck/org.telegram.makugram.CurrencyUiCheck
for i in {1..50}; do
  "${device[@]}" logcat -d -s MakuCurrencyCheck:I AndroidRuntime:E > "$work/log"
  if grep -Fq 'PASS spans picker cache copy cancellation' "$work/log"; then
    grep -Fq 'PASS CurrencyAmountsTest CurrencySnapshotTest' "$work/log"
    cat "$work/log"
    exit 0
  fi
  if grep -Eq 'FAIL step|FATAL EXCEPTION' "$work/log"; then break; fi
  sleep 1
done
cat "$work/log"
exit 1
