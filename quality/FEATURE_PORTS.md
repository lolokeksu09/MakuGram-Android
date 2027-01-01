# Functional port acceptance

See [the feature ledger](feature-state.json) for the current status and [the quality gate](README.md) for closure rules. Observations below apply only to their named revisions.

## Device checklist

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

## Desktop 1.1.2 baseline

Desktop exact reference: [2f4898f](https://github.com/MarkAdderly/MakuGram/tree/2f4898f1616d620193bc5d3fe10ad8cfb4618e78); original audited 1.1.0: d66b02157f6402bb1da3c80b4f3efbfac9e0ed11. Latest compared to Telegram Desktop v7.5.2: 76 commits / 112 changed files; settings constructor: 41 keys (new disableNewsFeed). The historical 40-key test stays pinned to its original revision; do not silently relabel it as latest. The 37/41 coverage figure includes partial analogs and is not parity.

## Port 081 — currency acceptance criteria
Desktop source: Telegram/SourceFiles/makugram/currency_converter.cpp (recognition, clickable amounts, copy rows, common + custom targets, cached provider rates); Android: CurrencyAmounts, CurrencyInlineSpan, CurrencyTargetsDialog, CurrencyRates, MakuSettingsActivity, native MessageObject/ChatMessageCell/ChatActivity overlay.
- [x] Recognize supported suffix/prefix aliases, grouped numbers, multipliers; preserve current bounded parser and intentional exclusion of ambiguous ¥ and unsupported stablecoin pricing.
- [ ] Ordinary visible original text: native clickable presentation span; correct amount on tap; multi-amount context-menu fallback; no synthetic URL or TL mutation.
- [ ] Exclude semantic links, spoilers, code, translated/hidden/protected/special messages; stale tap or account change must not expose content.
- [ ] Common checkbox targets + validated custom ISO codes, explicit save/cancel, preserve per-account preferences and existing order.
- [ ] Current provider rates, persistent validated public-rate cache, timestamp, missing-rate error; no hardcoded market price or assumed USDT/USD parity. Copy original normalized amount and each available conversion; provider attribution and direct configuration.
- [ ] Reopen chat after setting change; test scrolling/recycling, edited text, RTL, large text, light/dark, keyboard and screen-reader access via message menu. Test with a dedicated account only.
- [x] Source tests, exact upstream overlay, Android compile and full APK verification on Port 081; authenticated device acceptance remains required.

Status: source and full ARM64 build PASS for Port 081; runtime acceptance and final review pending. Quality Gate integrated; active state stays CURRENCY. This is a mobile-adapted slice, not a claim that every Desktop rendering context is identical. Deliberate limitations: original visible ordinary text only, no automatic price refresh without action, no fabricated fallback rates. Persistent signer/update compatibility is a separate release gate.

## Backlog — one functional slice per batch
- RELEASE: persistent owner-controlled signing and verified Android update path; cannot silently replace installed debug identity.
- HIDDEN: MASK/FULL surface inventory, lifecycle, media and manager behavior.
- STREAMER: privacy surface review and verified local masking, not a guarantee of safe broadcast.
- MESSAGES: ordinary forwarding/selection and allowed history/search operations.
- SPAM: parser parity, history and search coverage.
- MEDIA: viewer geometry, selection, HD, resolution and adaptive send flow.
- MODERATION: native permission-aware actions, confirmation, result reporting in dedicated test group.
- PROFILE: ID, clearly labeled heuristic registration estimate only if appropriate, newcomer badge and subscriber updates.
- APPEARANCE: compact rows, reaction effects, stories and new disableNewsFeed only if equivalent native surface exists.
- PRIVACY: native privacy controls and documented intentional gaps; no protection bypass.
- QA: authenticated dedicated account, physical ARM64 checks, exact APK identity, visual and accessibility acceptance.

No feature is marked complete based only on a source grep, mock test or successful build.

## Port 081 — authenticated device acceptance protocol

Exact APK revision: `f9e32d0618fce50266a58b9692ea099155cdef75`, [source CI](https://github.com/lolokeksu09/MakuGram-Android/actions/runs/48430159934), [full ARM64 CI](https://github.com/lolokeksu09/MakuGram-Android/actions/runs/48430159962), [encrypted artifact](https://github.com/lolokeksu09/MakuGram-Android/actions/runs/48430159962/artifacts/16347956668). Verify decrypted inner SHA256SUMS.txt and record actual APK digest, device/API and package before testing. Do not uninstall or overwrite existing incompatible signer. Use a dedicated test account/profile and synthetic messages only.

| Case | Action | Expected |
|---|---|---|
| INLINE | Enable converter; reopen ordinary chat; send synthetic `100 USD, 20 EUR`, `3 тысячи рублей`, `Rp. 15000`; tap each amount and use context menu | Correct amount selected; no external URL opened; native menu still works |
| BOUNDARIES | Use synthetic spoiler, code, URL, translated message, hidden or protected message; change message or leave chat while rates load | No unsupported conversion or stale account/message action; native interactions preserved |
| TARGETS | Choose common and custom codes, cancel then save; reopen settings; switch dedicated test accounts if available | Cancel keeps original; save persists validated ordered list per account |
| RATES | Convert online; copy one available row; reopen and repeat; test offline with cached/expired or missing data | Correct cross-rate and update timestamp, copied result, no fabricated rate, clear unavailable state |
| ACCESSIBILITY | Scroll/recycle, edit message, reopen with converter disabled, exercise RTL, font scale, light/dark and accessible context-menu path | No stale highlight; valid tap and accessible fallback; no layout or native interaction regression |
| REVIEW | Inspect actual screenshots/observations and exact revision results | All acceptance cases observed; defects recorded and resolved before close |

Runtime cases remain NOT RUN until actual observations exist. Record actual outcome, evidence and any failure in quality/feature-state.json; do not mark PASS from this written protocol. No user credentials or real chat contents in evidence.

## Port 082 — currency rates on Android

The validity interval is [last update, next update), capped at 48 hours. A missing or expired rate never substitutes a fixed price. Original amounts remain copyable. Retry throttling uses elapsed time. The previous ARM64 artifact is historical and does not include these changes.

The emulator candidate runs CurrencyAmountsTest and CurrencySnapshotTest using Android's runtime and JSON parser after the existing startup checks. These isolated tests compile the same sources separately and exercise no installed account. They do not prove in-chat rendering, actual network or disk behavior. For device acceptance repeat the Port 081 protocol on a matching new ARM64 build. Also keep a conversion open past expiry and verify that copying it fails while copying the original still works.

## Port 083 — chat lifetime, currency selection and offline UI checks

Inline taps must belong to the same live span, message object, id and text. Delayed actions must still match the loaded record, chat, user and account. Pausing or destroying the chat cancels its conversion flow. New currency selections use Android's ISO list. Reading legacy settings preserves existing codes.

The handset workflow builds the full ARM64 candidate and separately runs an offline fixture APK on a disposable Android 15 emulator. The fixture uses the production currency classes, synthetic message and Telegram service adapters, Android dialogs, a local synthetic rate table and the emulator clipboard. It cannot certify the Telegram entity mapper, authenticated chat integration, real exchange service, physical device, or update compatibility.

For the owner test, use only an isolated test profile and test account. Check the encrypted archive, inner digest, package and revision before installation. Use the Port 081 table above with this revision. Additionally, while a conversion is loading, edit the message without moving the amount, replace or delete it, or leave and return. A stale selection or late result must not act on the changed message. Verify clearing a new draft by cancelling, rejecting ZZZ, and saving GBP, PLN followed by reopening settings. Never include a phone number, login code or real messages in evidence.

## Port 085 — standalone conversion

Settings → MakuGram → Messages → Convert an amount. The calculator accepts one complete amount, including an ISO prefix such as USD 12.50, and uses the current target draft without enabling message scanning. Changing targets inside the preview recalculates the same amount without persisting the temporary choice. Small positive cross rates retain significant digits. No amount is sent to the rate service.

On device, test the calculator with chat detection off, reopen settings after a temporary target change, then repeat with the chat converter enabled. Confirm cancellation on navigation. The isolated UI test exercises Android dialogs with synthetic rates and cannot establish authenticated Telegram behavior.

## Port 086 — owner-controlled test updates

CURRENCY remains deferred pending an authenticated test. RELEASE is active. The CI package is still an isolated debug build with sample API settings and no Firebase. Only the locally signed output belongs to the new update chain. This is not a production release.

On the owner's Termux installation use Python 3.11+, gh authenticated to GitHub, age, aapt, apksigner and keytool. Keep the dedicated delivery identity at ~/.ssh/makugram_delivery. Run python scripts/owner_update.py --init once. Use python scripts/owner_update.py on subsequent deployments. The tool selects a successful ARM64 handset run, verifies the GitHub digest and internal build identity, and signs locally. The deployment key never goes to CI. Save an encrypted offline backup of ~/.makugram-owner/owner.p12 and state.json and retain the password separately. Loss of the key prevents future in-place updates. Keep the entire private directory out of version control.

Review the output before using termux-open. The installer remains under user control. An old ephemeral signer cannot be upgraded by this key, even in another Android profile if the same package is already installed on the device. Never uninstall an existing installation to force migration. Use a separate test device if needed. The ledger records signed builds, not installations. For physical acceptance verify the same certificate and increasing version on two installs and confirm that test settings and the test account survive.

## Port 087 — update continuity for MASK and FULL

The isolated API 35 fixture installs v101, seeds two synthetic accounts with the existing preference keys, upgrades in place to v102, reads both lists using production HiddenStore, changes one list and restarts the process. V1 keys and account scope are unchanged. New writes omit the final LF. Legacy reads allow trailing spaces after that LF without rewriting storage. This test cannot establish retention of a Telegram login or installation compatibility with an old temporary signer.

The owner helper now accepts --status and --open. Both recheck the locally signed APK, version and certificate against state.json without downloading or signing again. The latter opens Android's installer and leaves confirmation to the owner. The stored version describes a file, not the installed package.

## Port 088 — MASK and FULL in member browsing and document albums

Ordinary ChatUsersActivity member rows and member search use a noninteractive label for MASK and zero height for FULL. Native participant totals, positions, selectors and dedicated moderation screens are unchanged. Grouped files, music and voice items retain their layout. MASK permits a tap to reveal, FULL keeps the cover. Active chats, dialog lists and member screens subscribe to their own account while resumed. The ordinary media viewer can close after a list edit to avoid displaying a stale projection.

The isolated Android upgrade fixture checks unrelated writes, account isolation, coalescing and cancellation after restart. Telegram device acceptance remains open. Test scrolling and recycled cells, search, changing both lists during viewing, document captions and playback, accessibility, return from settings and switching accounts with synthetic chats. Special viewers and admin workflows are outside this batch.

## Port 089 — Streamer Mode in settings, stories and account selection

Desktop 2f4898f combines disableStories with streamerMode in makugram/makugram_settings.cpp and changes avatar rendering in ui/userpic_view.cpp. Android now uses the same story override in existing story controls. Saving Streamer Mode never writes disableStories. The settings header uses a numbered slot alias and an empty subtitle. Phone hiding also suppresses the confirmation suggestion locally without dismissing it on the server.

Android-specific behavior: the selected account's mode masks all SettingsActivity account rows and AccountSelectCell choices. A protected target also masks its own row. Aliases identify local slots, not Telegram IDs. Selection and checkmarks remain native. The display-as cell uses a neutral label when the selected account is protected. Existing notification and avatar policies remain in force.

Verify the header, counters, picker selection, accessibility, transitions and return from settings on a multi-account test device. Before streaming, restart and inspect the intended screens. Other views, messages, external notifications and open media may still reveal data. The isolated API 35 test covers preference resolution only.

## Port 090 — Streamer Mode in message read receipts and reactions

Desktop 2f4898f applies strong blur to user pictures in ui/userpic_view.cpp. Android extends its opaque avatar replacement to shared avatar stacks, tracking the owner in each drawing state. The message read/listen summary uses the native count even for one person. In streamer mode the reader popup and its profile shortcuts are disabled. The private read-time explanation uses a neutral label. Reaction rows bind the neutral label before accessibility descriptions are generated and hide status badges, avatar and story preview. Standard ReactedUsersListView profile taps and long presses are suppressed. Reaction symbols and native times remain visible.

API 35 fixture scope is a synthetic row with Android Views, including a missing peer and a subsequent ordinary bind. On a test account check single and multiple readers, audio, reactions from users and channels, TalkBack, long press, scrolling, account switching and re-opening after toggling the mode. Other entry points, custom story actions, ordinary chat titles and messages remain outside this protection. No Telegram models or read-state requests are changed.

## Port 091 — phonebook and invitations in Streamer Mode

The desktop phone-hiding preference in makugram/makugram_settings.cpp informs this Android-specific extension. The ordinary contacts adapter projects an empty device phonebook in Streamer Mode. Search hides unregistered contacts and the phone section, including late results. Telegram peers and global search remain available. The first global item directly follows its own header when both phone sections are absent.

In this mode, the invite screen (including its system share action), contact SMS prompts and the chat contact attachment picker are unavailable. A local notice explains why. Entry and permission or confirmation callbacks check the mode. No saved contacts, imports, permissions or selections are deleted. Turn the mode off and reopen the screen to use those actions. Other apps, existing system dialogs, manually entered queries, shared contact messages and phone numbers embedded in ordinary text are outside this scope.

The API 35 fixture checks synthetic list projection, late additions, account isolation, global offsets and restoring original source data. Device acceptance remains open for scrolling, search, TalkBack, pending dialogs and switching modes in Telegram with test contacts.
