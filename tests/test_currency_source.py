# SPDX-License-Identifier: GPL-3.0-only
from pathlib import Path
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]


class CurrencySourceTest(unittest.TestCase):
    def test_identical_amount_different_source(self):
        with tempfile.TemporaryDirectory() as output:
            subprocess.run([
                "javac", "--release", "17", "-d", output,
                "src/org/telegram/ventrygram/CurrencySource.java",
                "tests/currency-ui/MessageObject.java",
                "tests/currency-ui/CurrencySourceCheck.java",
            ], cwd=ROOT, check=True)
            subprocess.run(["java", "-cp", output, "org.telegram.ventrygram.CurrencySourceCheck"], check=True)


if __name__ == "__main__":
    unittest.main()
