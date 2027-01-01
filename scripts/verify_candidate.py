#!/usr/bin/env python3
"""Read-only acceptance of a debug candidate against an independently supplied build identity."""
import argparse
import json
import pathlib
import subprocess

from build_metadata import MODES, PREVIEW_PACKAGE, describe
from check_apk_layout import check


def verify_metadata(directory, actual, expected_signer):
    directory = pathlib.Path(directory)
    with (directory / "BUILD_METADATA.json").open(encoding="utf-8") as stream:
        recorded = json.load(stream)
    if type(recorded) is not dict or json.dumps(recorded, sort_keys=True) != json.dumps(actual, sort_keys=True):
        raise ValueError("Recorded build metadata does not match verified APK")
    if actual["signer_sha256"] != expected_signer.lower():
        raise ValueError("APK signer does not match the expected build certificate")
    expected_checksum = actual["apk_sha256"] + "  " + actual["filename"] + "\n"
    if (directory / "SHA256SUMS.txt").read_text(encoding="utf-8") != expected_checksum:
        raise ValueError("Candidate checksum record does not match verified APK")
    check(directory / actual["filename"], actual)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("directory", type=pathlib.Path)
    parser.add_argument("tools", type=pathlib.Path)
    parser.add_argument("overlay")
    parser.add_argument("mode", choices=tuple(MODES))
    parser.add_argument("run_id")
    parser.add_argument("attempt")
    parser.add_argument("expected_signer")
    args = parser.parse_args()
    preview = MODES[args.mode][0] == PREVIEW_PACKAGE
    apk = args.directory / ("VentryGram-Preview.apk" if preview else "VentryGram-Android-debug.apk")
    try:
        badging = subprocess.check_output([str(args.tools / "aapt"), "dump", "badging", str(apk)], text=True)
        certs = subprocess.check_output([str(args.tools / "apksigner"), "verify", "--verbose", "--print-certs", str(apk)], text=True)
        actual = describe(apk, badging, certs, args.overlay, args.mode, args.run_id, args.attempt)
        verify_metadata(args.directory, actual, args.expected_signer)
    except (OSError, ValueError, TypeError, KeyError, subprocess.CalledProcessError) as exc:
        raise SystemExit("Candidate rejected: " + str(exc))
    print("Candidate independently verified; debug only, not a production release.")


if __name__ == "__main__":
    main()
