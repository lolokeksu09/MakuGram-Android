#!/usr/bin/env bash
# Optional side-by-side APK for test installs with a previous temporary signer.
set -euo pipefail
: "${ANDROID_HOME:?}" "${RUNNER_TEMP:?}" "${GITHUB_WORKSPACE:?}" "${EXPECTED_SIGNER:?}"
[[ "${GITHUB_ACTIONS:-}" == true && "${GITHUB_EVENT_NAME:-}" == push ]]
[[ "${GITHUB_REF:-}" == refs/heads/port/026-forward-without-author ]]
[[ "$PWD" == "$GITHUB_WORKSPACE" && ! -e preview ]]
case "${1:-}" in
  emulator-test) mode=preview-emulator ;;
  personal-test) mode=preview-test ;;
  *) exit 1 ;;
esac
root="$RUNNER_TEMP/telegram"
tools="$ANDROID_HOME/build-tools/36.0.0"
# Reuse only the isolated no-Firebase configuration, exact version and CI key.
version=$(python3 - "$1" "$root" <<'PY'
import hashlib, json, os, sys
from pathlib import Path
import sys
sys.path.insert(0,"scripts")
from build_metadata import app_label_edits
src, root = Path('candidate'), Path(sys.argv[2])
m = json.loads((src/'BUILD_METADATA.json').read_text())
if (m['build_mode'],m['package'],m['overlay_commit'],m['run_id'],m['signing'],m['signer_sha256']) != (
        sys.argv[1], 'dev.ventry.makugram.web', os.environ['GITHUB_SHA'], int(os.environ['GITHUB_RUN_ID']),
        'ephemeral-debug', os.environ['EXPECTED_SIGNER']):
    raise SystemExit('Not a matching isolated candidate')
with (src/'VentryGram-Android-debug.apk').open('rb') as f:
    if hashlib.file_digest(f,'sha256').hexdigest() != m['apk_sha256']:
        raise SystemExit('Original candidate changed')
if 'APP_PACKAGE=dev.ventry.makugram' not in (root/'gradle.properties').read_text().splitlines():
    raise SystemExit('Wrong checkout configuration')
for path, content in app_label_edits(root, preview=True).items():
    path.write_text(content, encoding="utf-8")
print(m['version_code'])
PY
)
python3 scripts/ventry_build.py "$root"
(
  cd "$root"
  extra=()
  if [[ "$mode" == preview-test ]]; then extra+=("-PAPP_VERSION_CODE=$((100000 + GITHUB_RUN_NUMBER))"); fi
  python3 "$GITHUB_WORKSPACE/scripts/gradle_network_retry.py" bash gradlew \
    :TMessagesProj_AppStandalone:assembleAfatDebug -PAPP_PACKAGE=dev.ventry.gram \
    "${extra[@]}" --build-cache --no-daemon --no-scan --console=plain --max-workers=2 \
    -Dorg.gradle.jvmargs="-Xmx4g -XX:MaxMetaspaceSize=1g"
)
mapfile -t apks < <(find "$root/TMessagesProj_AppStandalone/build/outputs/apk" -type f -name '*.apk')
[[ ${#apks[@]} == 1 ]]
mkdir preview
apk=preview/VentryGram-Preview.apk
cp "${apks[0]}" "$apk"
"$tools/apksigner" verify --verbose --print-certs "$apk" > preview/SIGNER.txt
"$tools/aapt" dump badging "$apk" > preview/manifest.txt
grep -Fq "versionCode='$version'" preview/manifest.txt
grep -Fq "application-label:'VentryGram'" preview/manifest.txt
(cd preview && sha256sum VentryGram-Preview.apk | tee SHA256SUMS.txt)
python3 scripts/build_metadata.py "$apk" preview/manifest.txt preview/SIGNER.txt \
  "$GITHUB_SHA" "$mode" "$GITHUB_RUN_ID" "$GITHUB_RUN_ATTEMPT" > preview/BUILD_METADATA.json
python3 scripts/verify_candidate.py preview "$tools" "$GITHUB_SHA" "$mode" \
  "$GITHUB_RUN_ID" "$GITHUB_RUN_ATTEMPT" "$EXPECTED_SIGNER"
# A lower build number, same exact source. Only for the disposable update test.
if [[ "$mode" == preview-test ]]; then
  (
    cd "$root"
    python3 "$GITHUB_WORKSPACE/scripts/gradle_network_retry.py" bash gradlew \
      :TMessagesProj_AppStandalone:assembleAfatDebug -PAPP_PACKAGE=dev.ventry.gram -PAPP_VERSION_CODE=100000 \
      --build-cache --no-daemon --no-scan --console=plain --max-workers=2 \
      -Dorg.gradle.jvmargs="-Xmx4g -XX:MaxMetaspaceSize=1g"
  )
  base=preview/VentryGram-update-base.apk
  cp "${apks[0]}" "$base"
  "$tools/apksigner" verify --print-certs "$base" > preview/baseline-cert.txt
  grep -Fq "SHA-256 digest: $EXPECTED_SIGNER" preview/baseline-cert.txt
  "$tools/aapt" dump badging "$base" > preview/baseline.txt
  app_version=$(PYTHONPATH=scripts python3 -c 'from ventry_build import VERSION; print(VERSION)')
  grep -Fq "package: name='dev.ventry.gram.web' versionCode='1000009' versionName='$app_version'" preview/baseline.txt
  if grep -q '^application-debuggable' preview/baseline.txt; then exit 1; fi
  sha256sum "$base"
fi
