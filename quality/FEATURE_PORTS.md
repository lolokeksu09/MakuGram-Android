# Functional port acceptance

See [the feature ledger](feature-state.json) for the current status and [the quality gate](README.md) for closure rules. The ledger determines status. Earlier observations apply only to their recorded revisions.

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

## Currency acceptance

- [x] Recognize supported suffix/prefix aliases, grouped numbers, multipliers; preserve current bounded parser and intentional exclusion of ambiguous ¥ and unsupported stablecoin pricing.
- [ ] Ordinary visible original text: native clickable presentation span; correct amount on tap; multi-amount context-menu fallback; no synthetic URL or TL mutation.
- [ ] Exclude semantic links, spoilers, code, translated/hidden/protected/special messages; stale tap or account change must not expose content.
- [ ] Common checkbox targets + validated custom ISO codes, explicit save/cancel, preserve per-account preferences and existing order.
- [ ] Current provider rates, persistent validated public-rate cache, timestamp, missing-rate error; no hardcoded market price or assumed USDT/USD parity. Copy original normalized amount and each available conversion; provider attribution and direct configuration.
- [ ] Reopen chat after setting change; test scrolling/recycling, edited text, RTL, large text, light/dark, keyboard and screen-reader access via message menu. Test with a dedicated account only.

## Device scenarios

| Case | Action | Expected |
|---|---|---|
| INLINE | Enable converter; reopen ordinary chat; send synthetic `100 USD, 20 EUR`, `3 тысячи рублей`, `Rp. 15000`; tap each amount and use context menu | Correct amount selected; no external URL opened; native menu still works |
| BOUNDARIES | Use synthetic spoiler, code, URL, translated message, hidden or protected message; change message or leave chat while rates load | No unsupported conversion or stale account/message action; native interactions preserved |
| TARGETS | Choose common and custom codes, cancel then save; reopen settings; switch dedicated test accounts if available | Cancel keeps original; save persists validated ordered list per account |
| RATES | Convert online; copy one available row; reopen and repeat; test offline with cached/expired or missing data | Correct cross-rate and update timestamp, copied result, no fabricated rate, clear unavailable state |
| ACCESSIBILITY | Scroll/recycle, edit message, reopen with converter disabled, exercise RTL, font scale, light/dark and accessible context-menu path | No stale highlight; valid tap and accessible fallback; no layout or native interaction regression |
| REVIEW | Inspect actual screenshots/observations and exact revision results | All acceptance cases observed; defects recorded and resolved before close |

## Detailed criteria

Retain the [complete acceptance protocol and revision-specific evidence](https://github.com/lolokeksu09/VentryGram/blob/f50217c39043d45d1187f4ba312a70c46994937d/quality/FEATURE_PORTS.md) for currency conversion, installation, hidden users and streamer mode. All applicable cases remain required. See the [Android checklist](../docs/BUILD.md) and [inventory](PORT_MATRIX.md).
