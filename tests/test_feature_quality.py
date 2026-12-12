import copy
import importlib.util
import json
import pathlib
import unittest
from unittest.mock import Mock

ROOT = pathlib.Path(__file__).resolve().parents[1]
spec = importlib.util.spec_from_file_location("gate", ROOT / "scripts/feature_quality.py")
gate = importlib.util.module_from_spec(spec)
spec.loader.exec_module(gate)


class GateTest(unittest.TestCase):
    def setUp(self):
        self.state = {"schema": 1, "active": "CURRENCY", "defects": {}, "features": {
            name: {"status": "active" if name == "CURRENCY" else "planned",
                   "acceptance": None, "criteria": {}} for name in gate.FEATURES
        }}
        self.state["features"]["CURRENCY"]["criteria"] = {
            key: {"expected": expected, "kind": kind, "result": "NOT RUN", "observed": ""}
            for key, expected, kind in (
                ("RECOGNITION", "recognize amount", "source"),
                ("INLINE", "tap visible amount", "runtime"),
                ("REVIEW", "review changed behavior", "review"))
        }
        self.verify = Mock()

    def check(self, new, changed=(), old=None):
        gate.transition(self.state if old is None else old, new, changed, self.verify)

    def closing(self):
        new = copy.deepcopy(self.state)
        new["active"] = None
        f = new["features"]["CURRENCY"]
        f["status"] = "closed"
        for c in f["criteria"].values():
            c.update(result="PASS", observed="fixture observation")
        f["acceptance"] = dict(revision="a"*40, source_run=1, android_run=2,
                              apk_sha256="b"*64, device="fixture device",
                              runtime_report="fixture runtime", review_report="fixture review")
        return new

    def defect(self, status="open"):
        return dict(feature="CURRENCY", status=status, symptom="fixture symptom",
                    cause="", fix="", regression="", verification="")

    def pause(self):
        new = copy.deepcopy(self.state)
        new["features"]["RELEASE"] = copy.deepcopy(new["features"]["CURRENCY"])
        new["features"]["CURRENCY"]["status"] = "deferred"
        new["active"] = "RELEASE"
        return new

    def test_defer_without_fabricated_acceptance(self):
        new = self.pause()
        self.check(new, ["scripts/owner_update.py"])
        self.verify.assert_not_called()
        changed = copy.deepcopy(new)
        changed["features"]["CURRENCY"]["criteria"]["INLINE"]["expected"] = "skip"
        with self.assertRaises(ValueError):
            self.check(changed, old=new)
        new["features"]["CURRENCY"]["criteria"]["INLINE"].update(result="PASS", observed="fake")
        with self.assertRaises(ValueError):
            self.check(new)

    def test_resume_only_after_release_closure(self):
        paused = self.pause()
        resumed = copy.deepcopy(self.state)
        with self.assertRaises(ValueError):
            self.check(resumed, old=paused)
        closed = self.closing()
        closed["features"]["RELEASE"] = closed["features"]["CURRENCY"]
        closed["features"]["CURRENCY"] = paused["features"]["CURRENCY"]
        resumed["features"]["RELEASE"] = closed["features"]["RELEASE"]
        self.check(resumed, [gate.STATE], old=closed)

    def test_hidden_batch_freezes_pending_device_evidence(self):
        old = self.pause()
        new = copy.deepcopy(old)
        new["features"]["HIDDEN"] = copy.deepcopy(old["features"]["RELEASE"])
        new["features"]["RELEASE"]["status"] = "deferred"
        new["active"] = "HIDDEN"
        self.check(new, ["scripts/apply_overlay.py"], old=old)
        self.verify.assert_not_called()
        for name in ("RELEASE", "CURRENCY"):
            invalid = copy.deepcopy(new)
            invalid["features"][name]["criteria"]["INLINE"]["expected"] = "skip"
            with self.assertRaises(ValueError):
                self.check(invalid, old=new)
        with self.assertRaises(ValueError):
            self.check(old, old=new)

    def test_streamer_freezes_prior_device_checks(self):
        old = self.pause()
        old["features"]["HIDDEN"] = copy.deepcopy(old["features"]["RELEASE"])
        old["features"]["RELEASE"]["status"] = "deferred"
        old["active"] = "HIDDEN"
        new = copy.deepcopy(old)
        new["features"]["STREAMER"] = copy.deepcopy(old["features"]["HIDDEN"])
        new["features"]["HIDDEN"]["status"] = "deferred"
        new["active"] = "STREAMER"
        self.check(new, ["scripts/apply_overlay.py"], old=old)
        self.verify.assert_not_called()
        for name in ("HIDDEN", "RELEASE", "CURRENCY"):
            invalid = copy.deepcopy(new)
            invalid["features"][name]["criteria"]["INLINE"]["expected"] = "skip"
            with self.assertRaises(ValueError):
                self.check(invalid, old=new)
        with self.assertRaises(ValueError):
            self.check(old, old=new)

    def test_initial_and_in_feature_change(self):
        gate.transition(None, self.state, [gate.STATE], self.verify)
        self.check(copy.deepcopy(self.state), ["src/example.java"])
        self.verify.assert_not_called()

    def test_cannot_switch_active_feature(self):
        new = copy.deepcopy(self.state)
        new["features"]["CURRENCY"] = dict(status="planned", criteria={}, acceptance=None)
        new["features"]["HIDDEN"] = copy.deepcopy(self.state["features"]["CURRENCY"])
        new["active"] = "HIDDEN"
        with self.assertRaises(ValueError):
            self.check(new)

    def test_cannot_remove_or_weaken_acceptance(self):
        for operation in ("delete", "rewrite"):
            with self.subTest(operation=operation):
                new = copy.deepcopy(self.state)
                cases = new["features"]["CURRENCY"]["criteria"]
                if operation == "delete":
                    del cases["INLINE"]
                else:
                    cases["INLINE"]["expected"] = "weaker"
                with self.assertRaises(ValueError):
                    self.check(new)

    def test_cannot_close_not_run(self):
        new = self.closing()
        new["features"]["CURRENCY"]["criteria"]["INLINE"]["result"] = "NOT RUN"
        with self.assertRaises(ValueError):
            self.check(new)
        self.verify.assert_not_called()

    def test_cannot_close_with_open_defect(self):
        new = self.closing()
        new["defects"]["CUR-001"] = self.defect()
        with self.assertRaises(ValueError):
            self.check(new)

    def test_cannot_remove_defect_history(self):
        old = copy.deepcopy(self.state)
        old["defects"]["CUR-001"] = self.defect()
        with self.assertRaises(ValueError):
            self.check(self.state, old=old)

    def test_resolution_requires_cause_fix_regression_and_evidence(self):
        old = copy.deepcopy(self.state)
        old["defects"]["CUR-001"] = self.defect()
        new = copy.deepcopy(old)
        new["defects"]["CUR-001"]["status"] = "resolved"
        with self.assertRaises(ValueError):
            self.check(new, old=old)
        new["defects"]["CUR-001"].update(cause="cause", fix="fix", regression="test", verification="run")
        self.check(new, old=old)

    def test_close_only_governance_and_verify_evidence(self):
        new = self.closing()
        self.check(new, [gate.STATE])
        self.verify.assert_called_once_with(new["features"]["CURRENCY"]["acceptance"])
        with self.assertRaises(ValueError):
            self.check(new, ["src/example.java"])

    def test_next_feature_only_after_separate_close(self):
        old = self.closing()
        new = copy.deepcopy(old)
        new["active"] = "HIDDEN"
        new["features"]["HIDDEN"] = copy.deepcopy(self.state["features"]["CURRENCY"])
        self.check(new, old=old)
        with self.assertRaises(ValueError):
            self.check(new)

    def test_no_application_changes_without_active_feature(self):
        old = self.closing()
        with self.assertRaises(ValueError):
            self.check(old, ["src/example.java"], old=old)

    def test_application_changes_invalidate_pass(self):
        old = copy.deepcopy(self.state)
        old["features"]["CURRENCY"]["criteria"]["INLINE"].update(result="PASS", observed="old evidence")
        with self.assertRaises(ValueError):
            self.check(old, ["src/example.java"], old=old)
        self.check(self.state, ["src/example.java"], old=old)

    def test_reject_duplicate_json(self):
        with self.assertRaises(ValueError):
            json.loads('{"active":1,"active":2}', object_pairs_hook=gate.unique_json)

    def test_verify_actual_ci_run_and_required_steps(self):
        revision = "a"*40
        path = ".github/workflows/android-debug.yml"
        run = dict(head_sha=revision, path=path, status="completed", conclusion="success", run_attempt=2)
        jobs = {"jobs":[{"conclusion":"success","steps":[{"name":"Compile debug APK","conclusion":"success"}]}]}
        fetch = Mock(side_effect=[run, jobs])
        gate.verify_run(123, revision, path, {"Compile debug APK"}, fetch)
        self.assertIn("/attempts/2/jobs", fetch.call_args_list[1].args[0])
        for change in ({"head_sha":"c"*40}, {"conclusion":"failure"}, {"path":".github/workflows/other.yml"}):
            with self.subTest(change=change), self.assertRaises(ValueError):
                gate.verify_run(123, revision, path, {"Compile debug APK"}, Mock(return_value=dict(run, **change)))

    def test_skipped_required_step_rejected(self):
        run = dict(head_sha="a"*40, path="workflow", status="completed", conclusion="success", run_attempt=1)
        jobs = {"jobs":[{"conclusion":"success","steps":[{"name":"Compile debug APK","conclusion":"skipped"}]}]}
        with self.assertRaises(ValueError):
            gate.verify_run(123, "a"*40, "workflow", {"Compile debug APK"}, Mock(side_effect=[run,jobs]))


if __name__ == "__main__":
    unittest.main()
