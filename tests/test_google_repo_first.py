import pathlib
import sys
import unittest

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1] / "scripts"))
from google_repo_first import prioritize_google


class GoogleRepositoryTest(unittest.TestCase):
    def test_module_repository_order_and_scope(self):
        source = "repositories {\n    mavenCentral()\n    google()\n}\n"
        changed = prioritize_google(source, "    ")
        self.assertEqual(changed, "repositories {\n    google()\n    mavenCentral {\n        content { excludeGroupByRegex 'androidx([.].*)?' }\n    }\n}\n")

    def test_buildscript_preserves_huawei(self):
        source = "        mavenCentral()\n        google()\n        maven { url 'https://developer.huawei.com/repo/' }"
        changed = prioritize_google(source, "        ")
        self.assertLess(changed.index("google()"), changed.index("mavenCentral"))
        self.assertTrue(changed.endswith("        maven { url 'https://developer.huawei.com/repo/' }"))

    def test_missing_anchor_fails(self):
        with self.assertRaises((ValueError, RuntimeError, SystemExit)):
            prioritize_google("repositories { google() }", "    ")

    def test_duplicate_anchor_fails(self):
        with self.assertRaises((ValueError, RuntimeError, SystemExit)):
            prioritize_google("    mavenCentral()\n    google()\n" * 2, "    ")


if __name__ == "__main__":
    unittest.main()
