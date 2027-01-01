import pathlib
import sys
import unittest

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1] / "scripts"))
from cache_report import measure


class ReportTest(unittest.TestCase):
    def test_direct_and_preprocessed(self):
        stats = "direct_cache_hit\t12\npreprocessed_cache_hit\t3\ncache_miss\t5\n"
        self.assertEqual(measure(stats, "")[0], "15/20 (75.0%)")

    def test_no_hits(self):
        self.assertEqual(measure("cache_miss 1727", "")[0], "0/1727 (0.0%)")
        self.assertEqual(measure("", "")[0], "no cacheable calls")

    def test_last_attempt(self):
        log = "BUILD FAILED in 3s\nBUILD SUCCESSFUL in 1m 2s\n316 actionable tasks: 200 executed, 116 from cache"
        self.assertEqual(measure("", log)[1:], ("316 actionable tasks: 200 executed, 116 from cache",
                                               "BUILD SUCCESSFUL in 1m 2s"))


if __name__ == "__main__":
    unittest.main()
