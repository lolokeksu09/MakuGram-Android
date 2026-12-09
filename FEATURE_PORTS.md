# Functional port acceptance — Desktop 1.1.2

Desktop exact reference: [2f4898f](https://github.com/MarkAdderly/MakuGram/tree/2f4898f1616d620193bc5d3fe10ad8cfb4618e78); original audited 1.1.0: d66b02157f6402bb1da3c80b4f3efbfac9e0ed11. Latest compared to Telegram Desktop v7.5.2: 76 commits / 112 changed files; settings constructor: 41 keys (new disableNewsFeed). The historical 40-key test stays pinned to its original revision; do not silently relabel it as latest. The 37/41 coverage figure includes partial analogs and is not parity.

## Active functional slice: CURRENCY (Port 081)
Desktop source: Telegram/SourceFiles/makugram/currency_converter.cpp (recognition, clickable amounts, copy rows, common + custom targets, cached provider rates); Android: CurrencyAmounts, CurrencyInlineSpan, CurrencyTargetsDialog, CurrencyRates, MakuSettingsActivity, native MessageObject/ChatMessageCell/ChatActivity overlay.
- [ ] Recognize supported suffix/prefix aliases, grouped numbers, multipliers; preserve current bounded parser and intentional exclusion of ambiguous ¥ and unsupported stablecoin pricing.
- [ ] Ordinary visible original text: native clickable presentation span; correct amount on tap; multi-amount context-menu fallback; no synthetic URL or TL mutation.
- [ ] Exclude semantic links, spoilers, code, translated/hidden/protected/special messages; stale tap or account change must not expose content.
- [ ] Common checkbox targets + validated custom ISO codes, explicit save/cancel, preserve per-account preferences and existing order.
- [ ] Current provider rates, persistent validated public-rate cache, timestamp, missing-rate error; no hardcoded market price or assumed USDT/USD parity. Copy original normalized amount and each available conversion; provider attribution and direct configuration.
- [ ] Reopen chat after setting change; test scrolling/recycling, edited text, RTL, large text, light/dark, keyboard and screen-reader access via message menu. Test with a dedicated account only.
- [ ] Source tests, exact upstream overlay, Android compile and full APK verification on this revision; authenticated device acceptance remains required.

Status: implementation prepared, CI and runtime acceptance pending. This is a mobile-adapted slice, not a claim that every Desktop rendering context is identical. Deliberate limitations: original visible ordinary text only, no automatic price refresh without action, no fabricated fallback rates. Persistent signer/update compatibility is a separate release gate.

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
