# Port 067 — acceptance contract

Baseline: Port 066, b2555cb582fd5063cd1ab9d901ab9f57703ea595.
Desktop reference: MarkAdderly/MakuGram d66b02157f6402bb1da3c80b4f3efbfac9e0ed11.
Telegram Android reference: 7606ec2c479e52973bb7f6bee76ce30dfa925370.

## Recorded baseline
- PASS: push verification 48279548351 and PR verification 48279559384.
- PASS: Android library Java compilation 48279548812.
- PASS: exact inventory of 40 desktop settings, 4 W, 33 P, 3 R; W does not mean device-certified.
- NOT RUN: complete APK assembly, independent APK verification, device acceptance.

## Full candidate gate
A push to port/026-forward-without-author containing the explicit [maku-acceptance] marker in the head commit message runs full personal-test assembly instead of compile-only. The ordinary port pushes keep compile-only. This gate uses the existing sample/no-Firebase test configuration and ephemeral signer. It does not expose configured credentials or upload the APK. Successful source checks alone do not satisfy this gate. A separately authorized configured test artifact can use the existing manual workflow, subject to repository access and credential availability.

## Device checklist (NOT RUN)
Use a dedicated emulator or isolated test profile and test account, exact APK hash, package, version, signer, API level and device identity. Do not uninstall or overwrite a real installation. Capture screenshots and app-scoped logs without private data.

| Area | Acceptance |
|---|---|
| Startup and settings | Open settings, search categories, navigate back, check Russian/English, large text, light/dark, rotation. |
| Messages | Verify incoming spam, outgoing exclusion, cached translation search, forwarding allowed media and native restrictions. |
| Hidden users | Separate MASK and FULL with synthetic users; toggle, restore, account switch; verify original messages preserved. |
| Media | Portrait/landscape, photo dimensions, explicit quality, caption/IME, selection, protected-content exclusions. |
| Moderation | Controlled test group only, explicit confirmation, denied permissions, interruption, skipped/unconfirmed results; no real user moderation. |
| Privacy | Verify local phone/ID/avatar masking and generic notifications, malformed preference recovery, account isolation; no claim of complete streaming protection. |
| Lifecycle | Pause/resume, process restart, account change, malformed settings; preserve stored data. |
| Build | Verify actual APK and signer; install only in isolated environment; no production update claim for ephemeral signer. |

Do not merge or publish solely because source CI is green. Production signing and update compatibility require separate authorization and evidence.

## Port 068 — startup smoke gate

Port 067 ARM64 full APK assembly, signature, digest, CRC and independent verification PASS: run 48293295492, revision 5f3c0884cd98cd4288f0fda192ae30df5aa90da3. No APK uploaded. An explicit [maku-emulator] push on the port branch builds a separate x86_64 test APK, validates its exact metadata and installs it on a fresh API 35 emulator in the same runner. It checks foreground activity, stable main process, UI hierarchy, PNG screenshot and crash buffer. No APK or personal data uploaded. No login, account features, production update or ARM64 runtime acceptance. A missing KVM or failed emulator is a failure, not PASS. Port 068 execution pending.

## Port 069 — emulator startup diagnostics and retry

Port 068 (48301870625, 01a4396bc634bdf87a880f9a28e94379e08756ee): x86_64 APK assembly, independent verification and emulator/KVM setup PASS. Startup FAILED before installation: ADB serial absent until boot timeout. Emulator process output had been redirected and not emitted, so the exact underlying cause is unknown. The next run starts ADB first, uses bounded software graphics and two cores, validates AVD registration, checks the emulator PID while awaiting the serial, and prints bounded diagnostics on failure. No login, APK upload or device acceptance claim. Source and rerun pending.

## Port 070 — isolated emulator preflight

Separate diagnostic branch qa/port-070-emulator-preflight, based on Port 069. The current Port 069 APK retry is not modified or cancelled. Emulator preflight runs the same launcher and API 35 x86_64 image on the same runner type without Gradle, native builds, Telegram checkout, credentials or APK upload. It checks boot, fresh target identity, package manager readiness and diagnostic failure output. Three fixture tests verify allowed/denied target selection. Boot-only success is infrastructure evidence, not application acceptance. Results pending.

## Port 071 — repair missing emulator host runtime

Port 070 independent boot-only run 48341702557 failed with exit 127: QEMU could not load libpulse.so.0. KVM check passed. Install the Ubuntu libpulse0 package in both emulator preflight and full smoke setup, check linker cache and emulator version before AVD creation. No Gradle dependency changes or application changes. Fix tested on the isolated QA branch first; Port 069 active retry is not modified. Boot verification pending.

## Port 072 — explicit AVD registration

Port 071 run 48344534525: libpulse0, QEMU version and KVM PASS. Boot-only failed after the interactive custom hardware profile prompt and before ADB/emulator startup. The exact AVD registration failure is not established because the previous inventory command was filtered. Use a fresh shared ANDROID_USER_HOME/ANDROID_EMULATOR_HOME/ANDROID_AVD_HOME and explicit pixel_2 device profile/path; assert both registration and config files, print inventories. Do not mask failures. Retry boot-only before a full rebuild. Port 069 retry 48338035836 completed x86_64 assembly and APK verification but failed with the old missing libpulse0 condition.

## Port 073 — correct fresh-device package check

Port 072 run 48351433332: AVD registration, ADB connection, API/ABI checks and Android boot observed (33473 ms). Boot-only test failed at pm path of absent target (exit 1), before any APK installation. Wait for package manager, query pm list packages with exact target matching, retain rejection of existing target, add similar-package regression. This is a test harness correction, not proof of application startup.

## Port 074 — smoke harness regression fixtures

Port 073 boot-only run 48352587749 passed. The full APK run 48352726721 is independent and remains in progress at preparation time. Add eleven mock startup-harness cases covering successful flow, wrong digest/ABI, install/launcher/start failure, background activity, restarted process, wrong UI, malformed screenshot and reported crash. These verify the harness's rejection behavior, not an actual Android launch. No change to production source or active APK run. QA branch tests pending.

## Port 075 — verified startup and regression consolidation

Port 073 exact revision 3741508ab530a273c8450d032cd9a27a892e8a43, run 48352726721, job 148477419865: x86_64 debug build SUCCESS in 16m33s, independent candidate verification PASS, fresh Android 15/API 35 install and launcher PASS, foreground UI hierarchy and screenshot checks PASS, stable main process for 15 seconds, crash check PASS. APK SHA-256: 4ed21c44af51d7655023ea469eab6bb3253b024e405cca68962d4e6770cff008. No artifact uploaded. Push/PR checks 48352726877 and 48352741820 passed. Port 074 QA revision 0b4fe2d324a51332bf40615e9de2e8b2f1b080e9, run 48353434384: 15 fixture tests and actual boot-only preflight PASS. Bring the tested fixtures into the working PR and execute in both verification and Android workflows. No app implementation changed. The new revision requires its own CI results; the successful emulator observation applies to Port 073, not a later APK. Next acceptance requires an authorized test account, a separately configured ARM64 candidate with accessible delivery and compatible signer, and real-device feature checks. Do not equate startup with full desktop parity.

## Port 076 — encrypted ARM64 handset candidate

Explicit [maku-handset] port push uses existing personal-test ARM64 configuration without configured Telegram/Firebase credentials, ephemeral debug signer, and full independent verification. The public repository uploads only an age-encrypted tar and ciphertext checksum, encrypted to the repository owner's supported public SSH keys obtained from GitHub before assembly. Fail closed if no compatible key or encryption probe fails. No private key, plaintext APK, production signing material, release or account login is uploaded. Decryption requires a matching private SSH key locally. No claim of update compatibility or physical device acceptance. GitHub artifacts expire after 7 days. Port 075 CI source and Java compile passed; full candidate is pending.

## Port 077 — full build independent of recipient availability

Port 076 run 48365103031 failed before compilation because the GitHub owner key endpoint contained no supported public SSH keys. Source verification 48365103023/48365117524 passed. Move recipient preparation after complete APK assembly and independent verification. Missing recipients yield explicit no-handoff status; no plaintext upload or encryption fallback. Other encryption errors remain failures. Full ARM64 build requested, with [maku-handset] marker. APK delivery requires a supported public key whose matching private key is controlled by the user. Pending CI.

## Port 078 — route AndroidX resolution to Google Maven

Port 077 run 48379112109 failed resolving androidx.fragment:fragment:1.8.9 from Maven Central (HTTP 429 and 49 identical-cause failures); source checks passed. Pinned upstream build.gradle buildscript and both module build.gradle repositories declare Central before Google despite settings.gradle using Google first. Personal-test configuration now routes Google first and excludes AndroidX groups from Central, keeping repository URLs and dependency versions unchanged. Exact anchors are validated before writes; four focused fixtures check ordering, preservation and anchor failure. Does not guarantee Central availability for dependencies actually hosted there. Full ARM64 [maku-handset] rerun; encrypted delivery still requires user-controlled recipient key. No app implementation changed.

## Port 078 — owner-supplied dedicated delivery recipient

Previous full ARM64 run 48382163736, exact revision 444edc5e950a1f04e187f17358f7f14ebd1c1f56, passed assembly in 20m23s and independent APK verification; artifact unavailable because no supported account public key was found. Owner explicitly supplied a dedicated Ed25519 public key for encrypted APK delivery. Pin only that key (fingerprint SHA256:c7HDTiMCf+0XV4oXz7nLruZfdZvyKToKekicYWiTiQ4), verify fingerprint at preparation and sealing, and remove dynamic account-key retrieval. No private key, login credentials, plaintext APK or production signing material is published. Full ARM64 rebuild and encrypted artifact upload requested; pending CI.

## Port 079 — bounded Maven Central rate-limit recovery

Port 078 run 48395324391 failed on both attempts with HTTP 429 retrieving kotlinx-coroutines-core 1.8.1. No APK or encryption ran. Add a streaming Gradle wrapper with at most two retries after 90/180 seconds, only on the observed Maven Central 429 signature; other errors and exhausted retry budget preserve failing exit status. Refresh Gradle cache namespace by ABI, restoring prior pinned toolchain cache. No dependency versions or repositories changed. Six regression fixtures cover recovery, failure, bounded retries and subprocess output classification. Owner recipient SSH SHA-256 independently recomputed from decoded public key blob and matches pinned fingerprint. Full ARM64 encrypted handoff requested. CI pending.

## Port 080 — retry with alternate Central mirror and full-build cache isolation

Port 079 run 48398584370 failed on Maven Central HTTP 429 even after retry delays (kotlinx-coroutines-core:1.8.1). Gradle restored the old 371 MB v1 cache; successful compile-only jobs can populate an incomplete cache. Separate full and compile cache keys (v3), preserving v2/v1 restore paths. On a confirmed Central 429, the next bounded personal/emulator-test APK attempt uses the Google Cloud hosted Maven Central mirror documented at https://docs.cloud.google.com/docs/buildpacks/java; only the Central repository URL changes, no dependency version, credentials or signing changes. No mirror for configured builds. Two new fixture cases check fallback and no fallback for unrelated failures. Actual Gradle mirror and encrypted APK output pending CI.

## Port 081 — functional currency batch

Port 080 full ARM64 candidate and encrypted handoff PASS, run 48403663367; earlier startup smoke on Port 073. Adopt AGENTS.md and FEATURE_PORTS.md: one complete functional batch, root-cause repair on failure, no automatic source rewrite or merge. Implement bounded currency alias recognition, native display-only clickable amounts with exact current-message checks, common/custom target picker, individual result copying, direct target settings and persistent validated rates. No network request contains the message or amount; no synthetic URL/TL entity or protected-content access. Intentional exclusions documented; new CI and authenticated runtime QA pending. Source baseline now tracks Desktop 1.1.2, 41 settings; historical matrix remains pinned.
