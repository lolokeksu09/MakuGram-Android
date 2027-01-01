#!/usr/bin/env python3
"""Read-only feature state / transition gate. No source rewriting or publishing."""
import json
import os
import pathlib
import re
import subprocess
import sys
import urllib.request

BASELINE = "f9e32d0618fce50266a58b9692ea099155cdef75"
REPO = "lolokeksu09/MakuGram-Android"
STATE = "quality/feature-state.json"
FEATURES = ("CURRENCY", "RELEASE", "HIDDEN", "STREAMER", "MESSAGES", "SPAM",
            "MEDIA", "MODERATION", "PROFILE", "APPEARANCE", "PRIVACY", "QA")
# Old paths are still needed when replaying the first-parent history.
GOVERNANCE = {STATE, "AGENTS.md", "FEATURE_PORTS.md", "quality/FEATURE_PORTS.md", "ACCEPTANCE.md",
              "VERIFICATION.txt", "quality/README.md", "scripts/feature_quality.py",
              "tests/test_feature_quality.py", ".github/workflows/feature-quality.yml"}
SHA = re.compile(r"[0-9a-f]{40}\Z")
DIGEST = re.compile(r"[0-9a-f]{64}\Z")
ID = re.compile(r"[A-Z][A-Z0-9_-]{1,63}\Z")


def require(ok, message):
    if not ok:
        raise ValueError(message)


def string(value):
    return isinstance(value, str) and bool(value.strip())


def object_keys(value, keys, label):
    require(isinstance(value, dict) and set(value) == set(keys), label + ": invalid fields")


def unique_json(pairs):
    result = {}
    for key, value in pairs:
        require(key not in result, "Duplicate JSON key: " + key)
        result[key] = value
    return result


def git(*args):
    return subprocess.check_output(["git", *args], text=True).strip()


def read_state(revision):
    return json.loads(git("show", revision + ":" + STATE), object_pairs_hook=unique_json)


def validate(state):
    object_keys(state, ("schema", "active", "features", "defects"), "state")
    require(type(state["schema"]) is int and state["schema"] == 1, "Unsupported schema")
    features = state["features"]
    require(isinstance(features, dict) and set(features) == set(FEATURES), "Feature inventory changed")
    active = state["active"]
    require(active is None or active in FEATURES, "Unknown active feature")
    require(isinstance(state["defects"], dict), "Invalid defect journal")
    for name, feature in features.items():
        object_keys(feature, ("status", "criteria", "acceptance"), name)
        status = feature["status"]
        require(status in ("planned", "active", "closed", "deferred"), name + ": invalid status")
        require((name == active) == (status == "active"), "Exactly one matching active feature, or none")
        criteria = feature["criteria"]
        require(isinstance(criteria, dict), name + ": invalid criteria")
        if status == "planned":
            require(not criteria and feature["acceptance"] is None, name + ": premature evidence")
            continue
        require(len(criteria) >= 3, name + ": define at least three acceptance cases")
        for key, case in criteria.items():
            require(ID.fullmatch(key) is not None, "Invalid criterion id")
            object_keys(case, ("expected", "kind", "result", "observed"), name + "/" + key)
            require(string(case["expected"]) and case["kind"] in ("source", "runtime", "review"), "Invalid criterion")
            require(case["result"] in ("NOT RUN", "FAIL", "PASS"), "Invalid result")
            require(isinstance(case["observed"], str), "Invalid observation")
            require(case["result"] == "NOT RUN" or string(case["observed"]), "Missing observation")
        require(any(c["kind"] == "runtime" for c in criteria.values()), name + ": runtime criterion required")
        require(any(c["kind"] == "source" for c in criteria.values()), name + ": source criterion required")
        if status == "deferred":
            require((name == "CURRENCY" and features["RELEASE"]["status"] in ("active", "deferred", "closed"))
                    or (name == "RELEASE" and features["HIDDEN"]["status"] in ("active", "deferred", "closed"))
                    or (name == "HIDDEN" and features["STREAMER"]["status"] in ("active", "closed")),
                    "Unexpected deferred feature")
            require(all(c["result"] != "PASS" for c in criteria.values()), "Deferred evidence must not claim PASS")
        if status in ("active", "deferred"):
            require(feature["acceptance"] is None, "Active feature cannot claim final acceptance")
        else:
            require(all(c["result"] == "PASS" for c in criteria.values()), name + ": incomplete acceptance")
            evidence = feature["acceptance"]
            object_keys(evidence, ("revision", "source_run", "android_run", "apk_sha256",
                                   "device", "runtime_report", "review_report"), name + ": evidence")
            require(isinstance(evidence["revision"], str) and SHA.fullmatch(evidence["revision"]), "Invalid evidence revision")
            require(isinstance(evidence["apk_sha256"], str) and DIGEST.fullmatch(evidence["apk_sha256"]), "Invalid APK digest")
            for key in ("source_run", "android_run"):
                require(type(evidence[key]) is int and evidence[key] > 0, "Invalid CI run")
            for key in ("device", "runtime_report", "review_report"):
                require(string(evidence[key]), "Missing " + key)
    for key, defect in state["defects"].items():
        require(ID.fullmatch(key) is not None, "Invalid defect ID")
        object_keys(defect, ("feature", "status", "symptom", "cause", "fix", "regression", "verification"), key)
        require(defect["feature"] in FEATURES and features[defect["feature"]]["status"] != "planned", "Defect not attached to implemented feature")
        require(defect["status"] in ("open", "resolved"), "Invalid defect status")
        require(string(defect["symptom"]), "Missing defect symptom")
        for field in ("cause", "fix", "regression", "verification"):
            require(isinstance(defect[field], str), "Invalid defect field")
            if defect["status"] == "resolved":
                require(string(defect[field]), key + ": missing " + field)
        if features[defect["feature"]]["status"] == "closed":
            require(defect["status"] == "resolved", "Closed feature has an open defect")


def transition(old, new, changed, verify_close):
    validate(new)
    if old is None:
        require(new["active"] == "CURRENCY", "Initial active feature must be CURRENCY")
        require(all(f["status"] == ("active" if name == "CURRENCY" else "planned")
                    for name, f in new["features"].items()), "Initial state cannot claim closure")
        require(set(changed) <= GOVERNANCE, "Bootstrap quality gate must not change application")
        return
    validate(old)
    for key, previous in old["defects"].items():
        require(key in new["defects"], "Defect history removed: " + key)
        current = new["defects"][key]
        require(current["feature"] == previous["feature"] and current["symptom"] == previous["symptom"], "Defect identity changed")
        if previous["status"] == "resolved":
            require(current == previous, "Resolved defect history rewritten; add a new defect")
    pause = (old["active"] == "CURRENCY" and new["active"] == "RELEASE"
             and new["features"]["CURRENCY"]["status"] == "deferred"
             and old["features"]["RELEASE"]["status"] == "planned")
    hidden_batch = (old["active"] == "RELEASE" and new["active"] == "HIDDEN"
                    and new["features"]["RELEASE"]["status"] == "deferred"
                    and old["features"]["HIDDEN"]["status"] == "planned")
    streamer_batch = (old["active"] == "HIDDEN" and new["active"] == "STREAMER"
                      and new["features"]["HIDDEN"]["status"] == "deferred"
                      and old["features"]["STREAMER"]["status"] == "planned")
    pause = pause or hidden_batch or streamer_batch
    for name in FEATURES:
        before, after = old["features"][name], new["features"][name]
        if before["status"] == "deferred" or (pause and name == old["active"]):
            require(after == dict(before, status=after["status"]), "Deferred evidence changed")
            if after["status"] != "deferred":
                prerequisite = {"CURRENCY": "RELEASE", "RELEASE": "HIDDEN", "HIDDEN": "STREAMER"}[name]
                require(old["active"] is None and old["features"][prerequisite]["status"] == "closed"
                        and after["status"] == "active", "Previous batch must close before resuming")
            continue
        if before["status"] == "closed":
            require(before == after, "Closed feature history rewritten")
        elif before["status"] == "active":
            require(after["status"] in ("active", "closed"), "Active feature abandoned")
            for key, case in before["criteria"].items():
                require(key in after["criteria"], "Acceptance criterion removed")
                require(all(after["criteria"][key][field] == case[field] for field in ("expected", "kind")), "Acceptance expectation weakened or rewritten")
            if after["status"] == "closed":
                require(new["active"] is None, "Close current feature before starting another")
                require(set(changed) <= GOVERNANCE, "Closure commit must not change application/build inputs")
                verify_close(after["acceptance"])
        elif after["status"] != "planned":
            require(after["status"] == "active" and (old["active"] is None or pause), "Previous feature is not closed")
    if old["active"] is not None and new["active"] is not None:
        require(pause or old["active"] == new["active"], "Parallel feature transition")
    if new["active"] is None:
        require(set(changed) <= GOVERNANCE, "Application change without an active feature")
    elif set(changed) - GOVERNANCE:
        require(all(c["result"] != "PASS" for c in new["features"][new["active"]]["criteria"].values()),
                "Application/build inputs changed; invalidate previous acceptance PASS results")


def api(path):
    # Numeric run IDs only; fixed GitHub API origin/repository.
    token = os.environ.get("GITHUB_TOKEN")
    headers = {"Accept": "application/vnd.github+json", "User-Agent": "MakuGram-feature-quality"}
    if token:
        headers["Authorization"] = "Bearer " + token
    req = urllib.request.Request("https://api.github.com/repos/" + REPO + path, headers=headers)
    with urllib.request.urlopen(req, timeout=20) as response:
        return json.load(response)


def verify_run(run_id, revision, workflow, required_steps, fetch=api):
    run = fetch("/actions/runs/" + str(run_id))
    require(run.get("head_sha") == revision, "CI run revision mismatch")
    require(run.get("path", "").split("@")[0] == workflow, "Wrong CI workflow")
    require(run.get("status") == "completed" and run.get("conclusion") == "success", "CI run not successful")
    attempt = run.get("run_attempt")
    require(type(attempt) is int and attempt > 0, "Invalid workflow attempt")
    jobs = fetch("/actions/runs/" + str(run_id) + "/attempts/" + str(attempt) + "/jobs?per_page=100")
    require(any(job.get("conclusion") == "success" and required_steps <= {
        step.get("name") for step in job.get("steps", []) if step.get("conclusion") == "success"
    } for job in jobs.get("jobs", [])), "Required CI steps missing or skipped")


def check_history(head):
    require(git("merge-base", BASELINE, head) == BASELINE, "Quality baseline is not an ancestor")
    revisions = git("rev-list", "--first-parent", "--reverse", BASELINE + ".." + head).splitlines()
    require(bool(revisions), "No quality state revision")
    previous, prior = None, BASELINE
    for revision in revisions:
        require(git("rev-parse", revision + "^1") == prior, "Quality history must preserve first-parent chain")
        state = read_state(revision)
        changed = git("diff", "--name-only", prior, revision).splitlines()

        def close(evidence):
            observed = evidence["revision"]
            require(git("merge-base", observed, prior) == observed, "Acceptance revision must already exist in history")
            differences = git("diff", "--name-only", observed, revision).splitlines()
            require(set(differences) <= GOVERNANCE, "Acceptance evidence is stale: application/build inputs differ")
            verify_run(evidence["source_run"], observed, ".github/workflows/verify.yml",
                       {"Check overlay against exact upstream source"})
            verify_run(evidence["android_run"], observed, ".github/workflows/android-debug.yml",
                       {"Compile debug APK", "Verify package and debug signature", "Independently verify candidate before upload"})

        transition(previous, state, changed, close)
        previous, prior = state, revision
    print("Quality transition PASS; active:", previous["active"])
    print("Runtime observations are recorded maintainer evidence, not automatically reproduced.")
    print("Open defects:", sum(d["status"] == "open" for d in previous["defects"].values()))


if __name__ == "__main__":
    try:
        check_history(git("rev-parse", "HEAD"))
    except (ValueError, KeyError, TypeError, OSError, subprocess.CalledProcessError) as error:
        print("Feature Quality Gate FAIL:", error, file=sys.stderr)
        sys.exit(1)
