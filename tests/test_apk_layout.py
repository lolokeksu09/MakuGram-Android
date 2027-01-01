#!/usr/bin/env python3
import hashlib
import pathlib
import sys
import tempfile
import unittest
import warnings
import zipfile

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1] / "scripts"))
from check_apk_layout import check


class ApkLayoutTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.apk = pathlib.Path(self.temp.name) / "candidate.apk"
        self.entries = {
            "AndroidManifest.xml": b"fixture manifest",
            "classes.dex": b"dex\n035\x00fixture",
            "lib/arm64-v8a/libfixture.so": b"\x7fELFfixture",
        }

    def build(self, entries=None, duplicate=False):
        with zipfile.ZipFile(self.apk, "w") as archive:
            for name, value in (self.entries if entries is None else entries).items():
                archive.writestr(name, value)
            if duplicate:
                with warnings.catch_warnings():
                    warnings.simplefilter("ignore", UserWarning)
                    archive.writestr("classes.dex", b"dex\n035\x00duplicate")
        return {
            "filename": self.apk.name,
            "size_bytes": self.apk.stat().st_size,
            "apk_sha256": hashlib.sha256(self.apk.read_bytes()).hexdigest(),
            "abis": ["arm64-v8a"],
        }

    def test_valid_layout(self):
        check(self.apk, self.build())

    def test_reject_metadata_mismatch(self):
        for key, value in (("filename", "wrong.apk"), ("size_bytes", 0), ("apk_sha256", "0"*64), ("abis", ["x86_64"])):
            with self.subTest(key=key):
                metadata = self.build()
                metadata[key] = value
                with self.assertRaises(ValueError):
                    check(self.apk, metadata)

    def test_reject_missing_or_invalid_entries(self):
        for name in self.entries:
            with self.subTest(name=name):
                entries = self.entries.copy()
                del entries[name]
                with self.assertRaises(ValueError):
                    check(self.apk, self.build(entries))
        for name in ("classes.dex", "lib/arm64-v8a/libfixture.so"):
            with self.subTest(header=name):
                entries = self.entries.copy()
                entries[name] = b"invalid"
                with self.assertRaises(ValueError):
                    check(self.apk, self.build(entries))

    def test_reject_duplicate_entries(self):
        with self.assertRaisesRegex(ValueError, "duplicate"):
            check(self.apk, self.build(duplicate=True))


if __name__ == "__main__":
    unittest.main()
