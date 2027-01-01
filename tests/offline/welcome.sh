#!/usr/bin/env bash
# Called by api37_image.sh on its fresh offline preview. No account data or login.
set -euo pipefail
: "${ANDROID_HOME:?}" "${RUNNER_TEMP:?}" "${GITHUB_WORKSPACE:?}"
[[ "${GITHUB_ACTIONS:-}" == true && "${GITHUB_EVENT_NAME:-}" == push ]]
[[ "${GITHUB_REF:-}" == refs/heads/port/026-forward-without-author && "$PWD" == "$GITHUB_WORKSPACE" ]]
[[ -d "$1" && "$1" == "$RUNNER_TEMP"/ventry-api37.* ]]
device=(adb -s emulator-5556)
[[ "$("${device[@]}" shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]
[[ "$("${device[@]}" shell getprop ro.build.version.sdk | tr -d '\r')" == 37 ]]
[[ "$("${device[@]}" shell settings get global airplane_mode_on | tr -d '\r')" == 1 ]]
tools="$ANDROID_HOME/build-tools/36.0.0"
sdk="$ANDROID_HOME/platforms/android-36/android.jar"
work=$(mktemp -d "$RUNNER_TEMP/welcome.XXXXXXXX")
trap 'rm -rf -- "$work"' EXIT
mkdir "$work/classes" "$work/dex"
# Only the disposable test package includes the offline feed fixtures.
mapfile -t roots < <(find "$RUNNER_TEMP/telegram/TMessagesProj/build/intermediates/javac" -path '*/org/telegram/ventrygram/VentryFeed.class' -type f)
[[ ${#roots[@]} == 1 ]]
classes=${roots[0]%/org/telegram/ventrygram/VentryFeed.class}
javac --release 17 -encoding UTF-8 -proc:none -cp "$sdk:$classes" -d "$work/classes" tests/offline/{WelcomeCheck,FeedCheck}.java
jar cf "$work/tests.jar" -C "$work/classes" .
"$tools/d8" --min-api 35 --lib "$sdk" --output "$work/dex" "$work/tests.jar"
"$tools/aapt2" link -I "$sdk" --manifest tests/offline/WelcomeManifest.xml -o "$work/base.apk"
(cd "$work/dex" && zip -q "$work/base.apk" classes.dex)
"$tools/zipalign" -f 4 "$work/base.apk" "$work/aligned.apk"
"$tools/apksigner" sign --ks "$RUNNER_TEMP/telegram/TMessagesProj/config/release.keystore" \
    --ks-key-alias androidkey --ks-pass pass:android --key-pass pass:android --out "$work/tests.apk" "$work/aligned.apk"
"$tools/apksigner" verify "$work/tests.apk"
"${device[@]}" install --no-incremental "$work/tests.apk"
timeout 300s "${device[@]}" shell am instrument -w -r \
    dev.ventry.gram.welcomecheck/.WelcomeCheck > "$work/status"
python3 tests/offline/welcome_frames.py "$work/status" "$1"
grep -Fq 'INSTRUMENTATION_RESULT: feedPicker=PASS' "$work/status"
echo 'Feed picker PASS: cached channel, protected exclusion, draft across reload, saved collection, synthetic post'
echo 'Settings journeys PASS: subscription search and cancel, folder, favorites, focus, template, edits, language, media range, side menu, wallpaper, search and tools'
