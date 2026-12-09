#!/usr/bin/env python3
import pathlib
import sys
import unittest
from unittest.mock import patch

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1] / "scripts"))
import emulator_smoke as smoke


class BootReadyTest(unittest.TestCase):
    def shell(self, *args):
        return {
            ("getprop", "sys.boot_completed"): "1",
            ("getprop", "ro.kernel.qemu"): "1",
            ("getprop", "ro.build.version.sdk"): "35",
            ("getprop", "ro.product.cpu.abilist"): "x86_64,x86",
            ("pm", "list", "packages", smoke.PACKAGE): "",
            ("service", "check", "package"): "Service package: found",
        }[args]

    def test_fresh_emulator(self):
        with patch.object(smoke, "shell", side_effect=self.shell) as shell:
            smoke.boot_ready()
        self.assertIn(unittest.mock.call("service", "check", "package"), shell.call_args_list)

    def test_similarly_named_package_is_not_the_target(self):
        def similar(*args):
            return "package:" + smoke.PACKAGE + ".other" if args == ("pm", "list", "packages", smoke.PACKAGE) else self.shell(*args)
        with patch.object(smoke, "shell", side_effect=similar):
            smoke.boot_ready()

    def test_reject_wrong_api(self):
        def wrong(*args):
            return "34" if args == ("getprop", "ro.build.version.sdk") else self.shell(*args)
        with patch.object(smoke, "shell", side_effect=wrong), self.assertRaises(RuntimeError):
            smoke.boot_ready()

    def test_reject_existing_app(self):
        def installed(*args):
            return "package:" + smoke.PACKAGE if args == ("pm", "list", "packages", smoke.PACKAGE) else self.shell(*args)
        with patch.object(smoke, "shell", side_effect=installed), self.assertRaises(RuntimeError):
            smoke.boot_ready()


if __name__ == "__main__":
    unittest.main()
