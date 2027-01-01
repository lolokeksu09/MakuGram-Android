#!/usr/bin/env bash
# Explicit owner-directed test handoff; no configured credentials or signing key export.
set -euo pipefail
umask 077
: "${RUNNER_TEMP:?CI runner required}" "${GITHUB_SHA:?CI revision required}"
[[ "${GITHUB_ACTIONS:-}" == true && "${GITHUB_REPOSITORY:-}" == lolokeksu09/VentryGram && "${GITHUB_REF:-}" == refs/heads/port/026-forward-without-author ]] || { echo "Unexpected handoff context"; exit 1; }
recipients="$RUNNER_TEMP/maku-handoff-recipients.txt"
case "${1:-}" in
  prepare)
    # Owner explicitly supplied this dedicated public delivery key in chat.
    # No account-key discovery, fallback recipients or private key material.
    printf '%s\n' 'ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAIAqSI7+EO+Tlm0CNeoZU8lWhiSLClBiD2YFsJQkuH62U' > "$recipients"
    fingerprint=$(ssh-keygen -lf "$recipients" -E sha256 | awk '{print $2}')
    test "$fingerprint" = 'SHA256:c7HDTiMCf+0XV4oXz7nLruZfdZvyKToKekicYWiTiQ4'
    echo "Dedicated recipient fingerprint: $fingerprint"
    age -R "$recipients" -o "$RUNNER_TEMP/maku-handoff-probe.age" /dev/null
    # Verify a full SSH-recipient round trip with disposable, unrelated test keys.
    probe=$(mktemp -d "$RUNNER_TEMP/maku-age-test.XXXXXX")
    trap 'rm -rf -- "$probe"' EXIT
    ssh-keygen -q -t ed25519 -N '' -f "$probe/identity"
    printf 'VentryGram encryption fixture\n' > "$probe/plain"
    age -R "$probe/identity.pub" -o "$probe/cipher.age" "$probe/plain"
    age -d -i "$probe/identity" -o "$probe/decoded" "$probe/cipher.age"
    cmp "$probe/plain" "$probe/decoded"
    echo "Encryption preflight PASS; supported recipient keys: $(wc -l < "$recipients")"
    ;;
  seal)
    test "$(wc -l < "$recipients")" = 1
    fingerprint=$(ssh-keygen -lf "$recipients" -E sha256 | awk '{print $2}')
    test "$fingerprint" = 'SHA256:c7HDTiMCf+0XV4oXz7nLruZfdZvyKToKekicYWiTiQ4'
    python3 - <<'PY'
import json, os, pathlib
meta = json.loads(pathlib.Path("candidate/BUILD_METADATA.json").read_text())
assert meta["overlay_commit"] == os.environ["GITHUB_SHA"]
assert meta["build_mode"] == "personal-test"
assert meta["abis"] == ["arm64-v8a"]
assert meta["signing"] == "ephemeral-debug" and meta["update_eligible"] is False
PY
    (cd candidate && sha256sum --check SHA256SUMS.txt)
    mkdir -p sealed
    tar -C candidate -cf - VentryGram-Android-debug.apk BUILD_METADATA.json BUILD_INFO.txt SHA256SUMS.txt SIGNER.txt manifest.txt |
      age -R "$recipients" -o sealed/VentryGram-Android-test.tar.age
    test -s sealed/VentryGram-Android-test.tar.age
    (cd sealed && sha256sum VentryGram-Android-test.tar.age > SHA256SUMS.txt)
    echo "Encrypted ARM64 test candidate prepared. Plaintext APK is not uploaded."
    ;;
  *) echo "Usage: seal_test_candidate.sh prepare|seal"; exit 1 ;;
esac
