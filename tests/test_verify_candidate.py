#!/usr/bin/env python3
import hashlib
import json
import pathlib
import sys
import tempfile
import unittest
import zipfile

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1] / "scripts"))
from verify_candidate import verify_metadata


class CandidateTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.directory = pathlib.Path(self.temp.name)
        self.apk = self.directory / "VentryGram-Android-debug.apk"
        with zipfile.ZipFile(self.apk, "w") as archive:
            archive.writestr("AndroidManifest.xml", b"fixture")
            archive.writestr("classes.dex", b"dex\n035\x00")
            archive.writestr("lib/arm64-v8a/libtest.so", b"\x7fELF")
        self.actual = {
            "filename": self.apk.name,
            "size_bytes": self.apk.stat().st_size,
            "apk_sha256": hashlib.sha256(self.apk.read_bytes()).hexdigest(),
            "signer_sha256": "a" * 64,
            "abis": ["arm64-v8a"],
            "overlay_commit": "b" * 40,
            "run_id": 123,
            "update_eligible": False,
        }
        self.write(self.actual)

    def write(self, recorded):
        (self.directory / "BUILD_METADATA.json").write_text(json.dumps(recorded), encoding="utf-8")
        (self.directory / "SHA256SUMS.txt").write_text(
            self.actual["apk_sha256"] + "  " + self.apk.name + "\n", encoding="utf-8")

    def test_valid(self):
        verify_metadata(self.directory, self.actual, "A" * 64)

    def test_reject_stale_or_altered_metadata(self):
        for key, value in (("overlay_commit", "c"*40), ("run_id", 124), ("update_eligible", True), ("update_eligible", 0)):
            with self.subTest(key=key):
                self.write({**self.actual, key: value})
                with self.assertRaises(ValueError):
                    verify_metadata(self.directory, self.actual, "a"*64)

    def test_reject_wrong_signer(self):
        with self.assertRaisesRegex(ValueError, "signer"):
            verify_metadata(self.directory, self.actual, "c"*64)

    def test_reject_wrong_checksum_record(self):
        (self.directory / "SHA256SUMS.txt").write_text("wrong\n")
        with self.assertRaisesRegex(ValueError, "checksum"):
            verify_metadata(self.directory, self.actual, "a"*64)

    def test_reject_changed_apk(self):
        with self.apk.open("ab") as stream:
            stream.write(b"changed")
        with self.assertRaises(ValueError):
            verify_metadata(self.directory, self.actual, "a"*64)


if __name__ == "__main__":
    unittest.main()
