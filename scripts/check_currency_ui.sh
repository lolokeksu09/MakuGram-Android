#!/usr/bin/env bash
# Build a standalone fixture. It has no network permission or access to VentryGram data.
set -euo pipefail
: "${ANDROID_HOME:?}" "${RUNNER_TEMP:?}"
work=$(mktemp -d "$RUNNER_TEMP/currency-ui.XXXXXXXX")
trap 'rm -rf -- "$work"' EXIT
tools="$ANDROID_HOME/build-tools/${CURRENCY_TOOLS:-36.0.0}"
sdk="$ANDROID_HOME/platforms/android-36/android.jar"
if [[ ! -f "$sdk" ]]; then sdk="$ANDROID_HOME/platforms/android-35/android.jar"; fi
mkdir -p "$work/classes" "$work/dex" "$work/material" "$work/assets/ventry"
keytool -genkeypair -keystore "$work/fixture.jks" -alias fixture -storepass android -keypass android \
  -keyalg RSA -keysize 2048 -validity 2 -dname CN=Fixture
keytool -exportcert -keystore "$work/fixture.jks" -alias fixture -storepass android -file "$work/fixture.der"
# Synthesize an offline API pair bound to the fixture's own certificate and package.
# Only the generated key() method goes into the test DEX, never this host program.
cat > "$work/SealFixture.java" <<'JAVA'
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.spec.*;

class SealFixture {
    public static void main(String[] args) throws Exception {
        SecureRandom random = new SecureRandom();
        byte[] key = new byte[32], nonce = new byte[12];
        random.nextBytes(key);
        random.nextBytes(nonce);
        String literal = Arrays.toString(key).replace('[', '{').replace(']', '}');
        Files.writeString(Path.of("VentryBuildMaterial.java"),
                "package org.telegram.ventrygram; public final class VentryBuildMaterial {"
                + "public static byte[] key(){return new byte[]" + literal + ";}}");
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
        cipher.updateAAD("VentryGram/v2\ndev.ventry.currencycheck\n1.0\n102\n".getBytes(StandardCharsets.UTF_8));
        cipher.updateAAD(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(Path.of("fixture.der"))));
        byte[] pair = ("67890\n" + "cd".repeat(16)).getBytes(StandardCharsets.US_ASCII);
        try (var stream = Files.newOutputStream(Path.of("assets/ventry/telegram-api-v2"))) {
            stream.write(nonce);
            stream.write(cipher.doFinal(Arrays.copyOf(pair, 43)));
        }
    }
}
JAVA
(cd "$work" && java SealFixture.java)
javac --release 17 -encoding UTF-8 -cp "$sdk" -d "$work/classes" \
  src/org/telegram/ventrygram/{VentryBackupData,VentryShortcuts,VentryTuning,HiddenStore,HiddenUsers,StreamerPreferences,StreamerIdentity,DesktopOptions,UpdatePackage,PortPolicy,QuoteBoard,TelegramAppConfig}.java \
  src/org/telegram/ventrygram/Currency{Amounts,Snapshot,Dialogs,Rates,TargetsDialog,InlineSpan,Source}.java \
  tests/org/telegram/ventrygram/CurrencyAmountsTest.java tests/android/CurrencySnapshotTest.java \
  tests/currency-ui/*.java
jar cf "$work/classes.jar" -C "$work/classes" .
"$tools/d8" --min-api 34 --lib "$sdk" --output "$work/dex" "$work/classes.jar"
# Match owner packaging: only the updated APK has the extra DEX and encrypted data.
javac --release 17 -d "$work/material" "$work/VentryBuildMaterial.java"
"$tools/d8" --min-api 34 --lib "$sdk" --output "$work/material" "$work/material/org/telegram/ventrygram/VentryBuildMaterial.class"
mv "$work/material/classes.dex" "$work/classes2.dex"
# The old fixture contains the new signed fixture so we can exercise the real archive reader.
for version in 102 101; do
  "$tools/aapt2" link --version-code "$version" --version-name 1.0 -I "$sdk" --manifest tests/currency-ui/AndroidManifest.xml -o "$work/ui.apk"
  if [[ "$version" == 101 ]]; then
    cp "$work/check-102.apk" "$work/assets/newer.apk"
    (cd "$work" && zip -q ui.apk assets/newer.apk assets/untrusted.apk)
  else
    (cd "$work" && zip -q ui.apk assets/ventry/telegram-api-v2 classes2.dex)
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
serial=${ANDROID_SERIAL:-emulator-5554}
[[ "$serial" == emulator-5554 || "$serial" == emulator-5556 ]]
device=(adb -s "$serial")
[[ "$("${device[@]}" shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]
"${device[@]}" shell input keyevent 82
check_upgrade() {
  local stage=$1 expected="${2:-PASS $1}"
  "${device[@]}" shell am start -W -n dev.ventry.currencycheck/org.telegram.ventrygram.UpgradeCheck --es stage "$stage"
  for i in {1..20}; do
    "${device[@]}" logcat -d -s VentryUpgrade:I AndroidRuntime:E > "$work/upgrade.log"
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
"${device[@]}" shell am start -W -n dev.ventry.currencycheck/org.telegram.ventrygram.CurrencyUiCheck
for i in {1..50}; do
  "${device[@]}" logcat -d -s VentryCurrencyCheck:I VentryUpgrade:I AndroidRuntime:E > "$work/log"
  if grep -Eq 'FAIL |FATAL EXCEPTION' "$work/log"; then break; fi
  if grep -Fq 'PASS spans picker cache copy cancellation' "$work/log"; then
    grep -Fq 'PASS identical edit, new picker, return and deletion' "$work/log"
    grep -Fq 'PASS CurrencyAmountsTest CurrencySnapshotTest' "$work/log"
    cat "$work/log"
    exit 0
  fi
  sleep 1
done
cat "$work/log"
exit 1
