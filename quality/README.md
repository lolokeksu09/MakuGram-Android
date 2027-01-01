# Feature Quality Gate

The read-only gate complements the existing Port verification and Android debug workflows. It runs on every push of the assigned port branch (and the isolated QA branch), and checks the actual PR head rather than the synthetic merge commit. It never writes application code, triggers builds, merges, or changes signing/permissions.

## State
[feature-state.json](feature-state.json) is the authoritative state. [Functional acceptance](FEATURE_PORTS.md) covers the test plan and device checklist. One active feature, named acceptance cases, expected and observed behavior, PASS/FAIL/NOT RUN, defect history. Add observed defects to this ledger with stable IDs. Resolving a defect requires cause, fix, regression and verification evidence. Do not remove historical defects or weaken existing acceptance expectations.

On closure: all cases PASS, no open defects, review and runtime report, device, exact APK SHA-256, source and full Android CI run IDs, evidence revision. A separate governance-only closure commit allows recording already observed results without rebuilding unchanged app/build inputs. The gate checks Git history, exact evidence revision, actual GitHub workflow identity and successful required steps; skipped assembly is not success. The permitted pauses are CURRENCY → RELEASE, RELEASE → HIDDEN and HIDDEN → STREAMER. HIDDEN evidence stays frozen until STREAMER closes. Deferred RELEASE evidence stays frozen until HIDDEN closes. Deferred currency evidence remains frozen with no PASS or acceptance. Resume CURRENCY after a separate verified RELEASE closure. The gate checks the first-parent history from the Port 081 baseline; do not rebase or squash that history without updating the policy deliberately.

## Local checks
```sh
python3 tests/test_feature_quality.py
python3 scripts/feature_quality.py
```
A closure check uses the GitHub API and may need read-only Actions authentication if rate-limited. Never paste tokens into source or ledger. Runtime and review records are maintainer observations: this gate cannot itself authenticate a test account, inspect screenshots, independently confirm the encrypted APK digest, or detect all unrelated application changes under an active feature. Green means the recorded transition is valid, not complete functional parity. No branch protection has been configured by this change; requiring the check for merges needs repository settings/maintainer action. CI does not prevent a push itself or bypass by an authorized edit to the gate. If device evidence is unavailable, leave the feature active.

## Correction loop
Inspect the first failing assertion/log or actual UI defect. Reproduce, fix its cause in the same functional PR, add a regression, rerun affected checks and review. Preserve previous failed CI. Record recurring process failures in [AGENTS.md](../AGENTS.md) only after evidence; no autonomous source rewriting or external agent execution. Keep the existing ARM64 build and AutoDev ownership isolated. Limit repeated unsuccessful root-cause attempts to three before reporting a blocker.

When application or build inputs change, reset active acceptance PASS results to NOT RUN (or retain a real FAIL) until new evidence exists. Gate regression fixtures are independent of the live ledger, so subsequent feature transitions do not break the test suite.

## Historical evidence

- [Desktop inventory](PORT_MATRIX.md) covers all 40 original keys. [Full matrix and port notes](https://github.com/lolokeksu09/MakuGram-Android/blob/a268197fb1ed50a52d03fc9abcc869bed5d233ab/PORT_MATRIX.md) include the incremental changes.
- [Early acceptance runs](https://github.com/lolokeksu09/MakuGram-Android/blob/a268197fb1ed50a52d03fc9abcc869bed5d233ab/ACCEPTANCE.md) and [build and device records](https://github.com/lolokeksu09/MakuGram-Android/blob/a268197fb1ed50a52d03fc9abcc869bed5d233ab/VERIFICATION.txt) cover ports 067–081.
- [Original feature plan](https://github.com/lolokeksu09/MakuGram-Android/blob/a268197fb1ed50a52d03fc9abcc869bed5d233ab/FEATURE_PORTS.md) records the historical state of the checklist.
- [Build instructions](../docs/BUILD.md) and the [changelog](../CHANGELOG.md) cover ongoing development.
