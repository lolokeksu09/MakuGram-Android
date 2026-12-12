#!/usr/bin/env python3
"""Check APK archive integrity against the generated build metadata."""
import hashlib
import json
import pathlib
import re
import sys
import zipfile


def check(apk, metadata):
    apk = pathlib.Path(apk)
    if metadata.get("filename") != apk.name or metadata.get("size_bytes") != apk.stat().st_size:
        raise ValueError("APK filename or size differs from metadata")
    with apk.open("rb") as stream:
        if hashlib.file_digest(stream, "sha256").hexdigest() != metadata.get("apk_sha256"):
            raise ValueError("APK SHA-256 differs from metadata")
    with zipfile.ZipFile(apk) as archive:
        names = archive.namelist()
        if len(set(names)) != len(names):
            raise ValueError("APK contains duplicate entries")
        if "AndroidManifest.xml" not in names or "classes.dex" not in names:
            raise ValueError("Missing APK manifest or primary DEX")
        dex = [name for name in names if re.fullmatch(r"classes(?:[2-9][0-9]*|1[0-9]+)?\.dex", name)]
        for name in dex:
            with archive.open(name) as stream:
                if not stream.read(8).startswith(b"dex\n"):
                    raise ValueError("Invalid DEX header: " + name)
        native = set()
        for name in names:
            if re.fullmatch(r"lib/[^/]+/[^/]+\.so", name):
                native.add(name.split("/")[1])
                with archive.open(name) as stream:
                    if stream.read(4) != b"\x7fELF":
                        raise ValueError("Invalid native library header: " + name)
        declared = metadata.get("abis")
        if not isinstance(declared, list) or not native or native != set(declared):
            raise ValueError("APK native ABI set differs from metadata")
        bad = archive.testzip()
        if bad:
            raise ValueError("APK CRC check failed: " + bad)


def main():
    if len(sys.argv) != 3:
        raise SystemExit("Usage: check_apk_layout.py APK BUILD_METADATA.json")
    try:
        metadata = json.loads(pathlib.Path(sys.argv[2]).read_text(encoding="utf-8"))
        check(sys.argv[1], metadata)
    except (OSError, ValueError, TypeError, zipfile.BadZipFile) as exc:
        raise SystemExit(str(exc))
    print("APK layout, native headers, CRC and metadata digest: PASS")


if __name__ == "__main__":
    main()
