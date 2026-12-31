#!/usr/bin/env python3
"""Describe the actual verified APK, never a presumed release."""
import hashlib
import json
import pathlib
import re
import sys

PACKAGE = "dev.ventry.makugram.web"
PREVIEW_PACKAGE = "dev.ventry.makugram.preview135.web"
MODES = {
    "apk": (PACKAGE, None),
    "personal-test": (PACKAGE, "arm64-v8a"),
    "emulator-test": (PACKAGE, "x86_64"),
    "preview-test": (PREVIEW_PACKAGE, "arm64-v8a"),
    "preview-emulator": (PREVIEW_PACKAGE, "x86_64"),
}
UPSTREAM = "6121048fa20114a8a44534ffad0758a5587be63d"
UPSTREAM_VERSION = "13.5.0"


def single(pattern, text, label):
    values = re.findall(pattern, text, flags=re.MULTILINE)
    if len(values) != 1:
        raise ValueError("Missing or ambiguous " + label)
    return values[0]


def describe(apk, badging, certs, overlay, mode, run_id, attempt):
    if not re.fullmatch(r"[a-f0-9]{40}", overlay):
        raise ValueError("Invalid overlay commit")
    if mode not in MODES:
        raise ValueError("Unknown build mode")
    expected_package, expected_abi = MODES[mode]
    if not re.fullmatch(r"[1-9][0-9]*", run_id) or not re.fullmatch(r"[1-9][0-9]*", attempt):
        raise ValueError("Invalid CI run identity")
    package, code, name = single(
        r"^package: name='([^']+)' versionCode='([0-9]+)' versionName='([^'\r\n]+)'(?: .*)?$",
        badging, "APK package/version")
    if package != expected_package or not 0 < int(code) <= 2100000000:
        raise ValueError("Unexpected package or version code")
    if name != UPSTREAM_VERSION:
        raise ValueError("Unexpected Telegram version name")
    if not re.search(r"^application-debuggable\r?$", badging, re.MULTILINE):
        raise ValueError("Expected a debug candidate")
    signer = single(r"^Signer #[0-9]+ certificate SHA-256 digest: ([a-fA-F0-9]{64})\r?$",
                    certs, "signer fingerprint").lower()
    native = single(r"^native-code: ([^\r\n]+)\r?$", badging, "native ABI list")
    abis = re.findall(r"'([a-zA-Z0-9_-]+)'", native)
    if not abis or len(set(abis)) != len(abis) or (expected_abi is not None and abis != [expected_abi]):
        raise ValueError("Unexpected ABI list")
    apk = pathlib.Path(apk)
    with apk.open("rb") as stream:
        digest = hashlib.file_digest(stream, "sha256").hexdigest()
    return {
        "schema_version": 1,
        "package": package,
        "version_code": int(code),
        "version_name": name,
        "filename": apk.name,
        "size_bytes": apk.stat().st_size,
        "apk_sha256": digest,
        "signer_sha256": signer,
        "abis": abis,
        "upstream_commit": UPSTREAM,
        "overlay_commit": overlay,
        "run_id": int(run_id),
        "run_attempt": int(attempt),
        "build_mode": mode,
        "debuggable": True,
        "signing": "ephemeral-debug",
        "update_eligible": False,
    }


def main():
    if len(sys.argv) != 8:
        raise SystemExit("Usage: build_metadata.py APK BADGING CERTS OVERLAY MODE RUN_ID ATTEMPT")
    apk, badging, certs, overlay, mode, run_id, attempt = sys.argv[1:]
    try:
        info = describe(apk, pathlib.Path(badging).read_text(encoding="utf-8"),
                        pathlib.Path(certs).read_text(encoding="utf-8"), overlay, mode, run_id, attempt)
    except (ValueError, OSError) as exc:
        raise SystemExit(str(exc))
    print(json.dumps(info, indent=2, sort_keys=True))


if __name__ == "__main__":
    main()
