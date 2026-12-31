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
  src/org/telegram/makugram/{HiddenStore,HiddenUsers,StreamerPreferences,StreamerIdentity,DesktopOptions,UpdatePackage,PortPolicy,QuoteBoard,TelegramAppConfig}.java \
  src/org/telegram/makugram/Currency{Amounts,Snapshot,Dialogs,Rates,TargetsDialog,InlineSpan}.java \
  tests/org/telegram/makugram/CurrencyAmountsTest.java tests/android/CurrencySnapshotTest.java \
  tests/currency-ui/*.java
jar cf "$work/classes.jar" -C "$work/classes" .
"$tools/d8" --min-api 34 --lib "$sdk" --output "$work/dex" "$work/classes.jar"
keytool -genkeypair -keystore "$work/fixture.jks" -alias fixture -storepass android -keypass android \
  -keyalg RSA -keysize 2048 -validity 2 -dname CN=Fixture
# The old fixture contains the new signed fixture so we can exercise the real archive reader.
mkdir "$work/assets"
for version in 102 101; do
  "$tools/aapt2" link --version-code "$version" -I "$sdk" --manifest tests/currency-ui/AndroidManifest.xml -o "$work/ui.apk"
  if [[ "$version" == 101 ]]; then
    cp "$work/check-102.apk" "$work/assets/newer.apk"
    (cd "$work" && zip -q ui.apk assets/newer.apk assets/untrusted.apk)
  else
    # Never use a real developer identity in this offline fixture.
    mkdir -p "$work/assets/ventry"
    printf '67890\n%s' 'cdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcd' > "$work/assets/ventry/telegram-api-v1"
    (cd "$work" && zip -q ui.apk assets/ventry/telegram-api-v1)
  fi
  (cd "$work/dex" && zip -q "$work/ui.apk" classes.dex)
  "$tools/zipalign" -f 4 "$work/ui.apk" "$work/aligned.apk"
  "$tools/apksigner" sign --ks "$work/fixture.jks" --ks-pass pass:android --out "$work/check-$version.apk" "$work/aligned.apk"
  "$tools/apksigner" verify "$work/check-$version.apk"
  if [[ "$version" == 102 ]]; then
    keytool -genkeypair -keystore "$work/untrusted.jks" -alias unrelated -storepass android -keypass android \
      -keyalg RSA -keysize 2048 -validity 2 -dname CN=Unrelated
    "$tools/apksigner" sign --ks "$work/untrusted.jks" --ks-pass pass:android --out "$work/assets/untrusted.apk" "$work/aligned.apk"
    "$tools/apksigner" verify "$work/assets/untrusted.apk"
  fi
done
if [[ "${1:-}" == --compile-only ]]; then exit 0; fi
[[ "${GITHUB_ACTIONS:-}" == true ]]
device=(adb -s emulator-5554)
[[ "$("${device[@]}" shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]
"${device[@]}" shell input keyevent 82
check_upgrade() {
  local stage=$1 expected="${2:-PASS $1}"
  "${device[@]}" shell am start -W -n dev.ventry.currencycheck/org.telegram.makugram.UpgradeCheck --es stage "$stage"
  for i in {1..20}; do
    "${device[@]}" logcat -d -s MakuUpgrade:I AndroidRuntime:E > "$work/upgrade.log"
    if grep -Eq 'FAIL |FATAL EXCEPTION' "$work/upgrade.log"; then break; fi
    if grep -Fq "$expected" "$work/upgrade.log"; then cat "$work/upgrade.log"; return 0; fi
    sleep 1
  done
  cat "$work/upgrade.log"
  return 1
}
"${device[@]}" install --no-incremental "$work/check-101.apk"
check_upgrade seed
check_upgrade seed "Verified reopened seed version=101"
"${device[@]}" install --no-incremental -r "$work/check-102.apk"
check_upgrade upgrade
check_upgrade upgrade "Verified reopened upgrade version=102"
"${device[@]}" shell am force-stop dev.ventry.currencycheck
check_upgrade restart
"${device[@]}" shell am start -W -n dev.ventry.currencycheck/org.telegram.makugram.CurrencyUiCheck
for i in {1..50}; do
  "${device[@]}" logcat -d -s MakuCurrencyCheck:I MakuUpgrade:I AndroidRuntime:E > "$work/log"
  if grep -Eq 'FAIL |FATAL EXCEPTION' "$work/log"; then break; fi
  if grep -Fq 'PASS spans picker cache copy cancellation' "$work/log"; then
    grep -Fq 'PASS CurrencyAmountsTest CurrencySnapshotTest' "$work/log"
    cat "$work/log"
    exit 0
  fi
  sleep 1
done
cat "$work/log"
exit 1
