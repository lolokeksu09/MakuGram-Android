#!/usr/bin/env python3
import pathlib
import sys
import unittest
from unittest.mock import Mock, call

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1] / "scripts"))
import gradle_network_retry as retry


class RetryTest(unittest.TestCase):
    def execute(self, outcomes, status, delays):
        attempt = Mock(side_effect=outcomes)
        sleep = Mock()
        command = ["bash", "gradlew", "assemble"]
        self.assertEqual(retry.run(command, attempt, sleep), status)
        self.assertEqual(sleep.call_args_list, [call(delay) for delay in delays])
        self.assertEqual(attempt.call_count, len(delays) + 1)
        self.assertTrue(all(c == call(command) for c in attempt.call_args_list))

    def test_recovery(self):
        self.execute([(1, True), (0, False)], 0, [90])

    def test_success_without_retry(self):
        self.execute([(0, False)], 0, [])

    def test_compiler_failure_no_retry(self):
        self.execute([(1, False)], 1, [])

    def test_rate_limit_budget(self):
        self.execute([(1, True)] * 3, 1, [90, 180])

    def test_non_rate_limit_after_retry(self):
        self.execute([(1, True), (2, False)], 2, [90])

    def test_mirror_only_after_central_rate_limit(self):
        attempt = Mock(side_effect=[(1, True), (0, False)])
        sleep = Mock()
        command = ["bash", "gradlew", "assemble"]
        self.assertEqual(retry.run(command, attempt, sleep, "/tmp/mirror.gradle"), 0)
        self.assertEqual(attempt.call_args_list, [
            call(command), call(command + ["--init-script", "/tmp/mirror.gradle"])
        ])
        self.assertEqual(sleep.call_args_list, [call(90)])

    def test_no_mirror_on_compile_failure(self):
        attempt = Mock(return_value=(1, False))
        command = ["bash", "gradlew", "assemble"]
        self.assertEqual(retry.run(command, attempt, Mock(), "/tmp/mirror.gradle"), 1)
        attempt.assert_called_once_with(command)

    def test_actual_subprocess_classification(self):
        message = "https://repo.maven.apache.org/maven2/example.pom\nReceived status code 429 from server: Too Many Requests"
        command = [sys.executable, "-c", "import sys; print(sys.argv[1]); sys.exit(1)", message]
        self.assertEqual(retry.run_attempt(command), (1, True))
        command[-1] = "error: cannot find symbol"
        self.assertEqual(retry.run_attempt(command), (1, False))


if __name__ == "__main__":
    unittest.main()
