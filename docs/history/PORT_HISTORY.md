> Архив до выпуска 3.0. Актуальные сведения и команды приведены в [README](../../README.md).

# VentryGram 2.1 для Android

Неофициальный клиент Ventry Lab на основе Telegram Android 13.5.0. [Базовая версия и видеоредактор](PORT_099.md).

Кнопка справа от поля поиска переключает полный и компактный список для выбранного аккаунта. Рядом с режимами приватности показано их текущее состояние. Нажатие на шапку открывает информацию о приложении.

В настройках VentryGram можно искать функции на русском и английском языках. Удерживайте строку для закрепления или открепления раздела. До четырёх закреплений хранятся локально для каждого аккаунта.

## Обновление 2.1

Удерживайте любую из четырёх кнопок под логотипом, чтобы выбрать другое действие. В Studio сравните тему на примере списка и диалога в дневном и ночном режиме. В Focus задайте дни недели, в Insights выберите день на графике. Перенос настроек теперь включает тему, быстрые кнопки и закрепления всех новых разделов.

Удерживайте заголовок списка чатов для быстрого доступа к Ventry Control. Управление также доступно в настройках VentryGram. [История версий и возможности](../VENTRYGRAM_2.md) · [Что хранится на устройстве](../PRIVACY.md) · [Проверки и ограничения](../SECURITY_2.md).

## Оформление

Удерживайте карточку VentryGram в настройках Telegram, чтобы перейти сразу к оформлению или обновлениям. На обеих страницах кнопки доступны сверху. Цвет акцента применяется к созданию чата и собственному профилю. Стиль чатов и профиля можно отключить по отдельности. Ранее выбранные переключатели сохраняются.

## Установка и обновление

Откройте подписанный файл `VentryGram-2.1-arm64.apk` через установщик Android. Если у вас VentryGram 1.0 или 3.0.0–3.0.3 с тем же сертификатом, выберите «Обновить». Удалять приложение и очищать данные не нужно. Старый встроенный установщик распознаёт только версии из трёх чисел.

В версии 1.0 сохранились пакет `dev.ventry.gram.web`, подпись владельца и настройки. Номер сборки Android продолжает расти. Встроенный обновлятор понимает номера вида `1.1` и `1.0.1` и учитывает, что четыре сборки 3.0.0–3.0.3 вышли до 1.0.

В сборке владельца настройки Telegram применяются автоматически при входе. Промежуточные файлы CI используют временную подпись и не подходят для установки поверх этой сборки. [Подготовка подписанного APK](#local-owner-configuration).

## Создание репозитория из Termux

Распакуйте архив в новую папку внутри `$HOME` (не в общей памяти Android) и выполните `bash scripts/create-repo.sh`. Нужны git и gh с авторизацией на github.com, правом создания репозитория и записи workflow. Скрипт создаёт приватный `MakuGram-Android` у авторизованного пользователя, не меняет существующие репозитории и не выполняет force push. При наличии одноимённого репозитория прекращает работу. Внутри репозитория находятся только исходники портирования и конфигурации CI; полный Telegram Android загружается отдельно по фиксированному SHA.

## Источники и лицензия

Оригинальный автор MakuGram Desktop — Mark Adderly. Благодарим pon4ikisdonut (MakuGramR) и участников Telegram за вклад в исходные проекты. VentryGram представляет собой независимую Android-адаптацию. Условия лицензирования и исходное авторство сохранены.

- [MakuGram Desktop 1.2.1](https://github.com/MarkAdderly/MakuGram/tree/fac5116004d05239311e5272d5779544205feacc) — текущий ориентир.
- [MakuGram 1.1.0](https://github.com/MarkAdderly/MakuGram/tree/v1.1.0), commit `d66b02157f6402bb1da3c80b4f3efbfac9e0ed11` — оригинальные авторы и GPLv3 с исключением OpenSSL.
- [Telegram Android 13.5.0](https://github.com/TelegramMessenger/Telegram-Android/tree/6121048fa20114a8a44534ffad0758a5587be63d) — базовый commit `6121048fa20114a8a44534ffad0758a5587be63d`.
- [MakuGram settings](https://github.com/MarkAdderly/MakuGram/blob/v1.1.0/Telegram/SourceFiles/makugram/settings_makugram.cpp), [filter](https://github.com/MarkAdderly/MakuGram/blob/v1.1.0/Telegram/SourceFiles/makugram/makugram_filter.cpp), [settings logic](https://github.com/MarkAdderly/MakuGram/blob/v1.1.0/Telegram/SourceFiles/makugram/makugram_settings.cpp).
- [Android SettingsActivity](https://github.com/TelegramMessenger/Telegram-Android/blob/6121048fa20114a8a44534ffad0758a5587be63d/TMessagesProj/src/main/java/org/telegram/ui/SettingsActivity.java), blob `9bd4995bf576ccb9da500d4574d13836de1cda0c`.
- [Android build instructions](https://github.com/TelegramMessenger/Telegram-Android/blob/6121048fa20114a8a44534ffad0758a5587be63d/README.md).

Код overlay — GPL-3.0-only; лицензии и уведомления upstream сохраняются. Перед любым распространением APK необходимо обеспечить предоставление полного соответствующего исходного кода и соблюдение лицензий, включая зависимости; права на бренд и графику проверяются отдельно. Не использовать оригинальный логотип Telegram для публичного продукта.

## Что добавлено

- `SpamFilter.java`: перенесён фильтр из Port 001 с нормализацией регистра, ё, русским стеммингом, масками и правилами поиска. Маски реализованы без regex-бэктрекинга; есть ограничения на длину правил и текста. Точное соответствие всем Qt-особенностям не установлено.
- `MakuSettings.java`: диалог в светлой/тёмной теме, сохранение параметров отдельно по Telegram user ID, проверка фильтра на введённом тексте, скрытие номера в **шапке** экрана настроек (не в других разделах). Текст примера не сохраняется. Фильтрация реальных чатов и результатов поиска ещё не подключена.
- `scripts/apply_overlay.py`: добавляет строку MakuGram в реальный SettingsActivity, обработчик открытия и проверку скрытия телефона. Отказывается работать на другой ревизии, при изменении blob или неоднозначности анкоров. Android-код не компилировался и не запускался.
- `prepare.sh`: получает фиксированный checkout и подмодули, применяет overlay. Не перезаписывает существующую директорию.
- `.github/workflows/verify.yml`: проверяет локальные тесты и применимость патча к реальному исходнику. Сеть и GitHub Actions здесь не проверены.
- `.github/workflows/android-debug.yml`: ручная сборка отдельного APK на GitHub Actions; SDK 36, Build Tools 36.0.0, NDK 27.2.12479018, CMake 3.22.1, JDK17, Gradle wrapper 9.9.2. Команда: `:TMessagesProj_AppStandalone:assembleAfatDebug`. Проверяет package ID, подпись и SHA-256 APK. Это **кандидат debug**, не релиз. Каждая CI-сборка подписывается новым временным ключом, поэтому обновление поверх предыдущего APK может быть невозможно; постоянный ключ подписи требуется для дальнейших релизов.

## Настройка сборки

Получить собственные Telegram API ID/hash: https://my.telegram.org/apps . Создать Firebase Android app с package `dev.ventry.makugram.web`, включить Firebase Messaging и скачать конфигурацию. Добавить GitHub Actions secrets `MAKU_API_ID`, `MAKU_API_HASH`, `MAKU_FIREBASE_JSON` (полный JSON); не размещать секреты в Git, чате или общих архивах. `gh secret set MAKU_API_ID` и `gh secret set MAKU_API_HASH` запрашивают ввод; `gh secret set MAKU_FIREBASE_JSON < /path/to/google-services.json` — из файла. Затем вручную запустить `gh workflow run android-debug.yml` в репозитории. Upstream BuildVars содержит тестовые/официальные значения; скрипт заменяет API ID/hash, отключает флаги CHECK_UPDATES, SUPPORTS_PASSKEYS, SUPPORTS_FPNV и Play billing для кандидата. Полный аудит внешних сервисов, идентификаторов и обновлений ещё не сделан. Не использовать кандидат для реального аккаунта до проверки безопасности и авторизации.

## Проверки

Локально: `bash test.sh` (23 сценария), `python3 tests/test_overlay.py` (5 проверок), синтаксис shell/Python и YAML. Проверки Python используют анкоры, а не полный Android runtime. Все четыре анкора в исходнике проверены через GitHub API, конфликт ID 19001 не найден. Реальная сборка, установка, скриншоты и сетевые тесты **NOT RUN**.

## Последующие этапы

1. Получить зелёный CI базовой сборки, установить на тестовый Android, проверить вход с тестовым аккаунтом, переключение аккаунтов и восстановление настроек.
2. Воссоздать UI категорий MakuGram и графические ресурсы с учётом мобильной компоновки; перенести дизайн по оригинальным исходникам/скриншотам. Пока используется простой нативный диалог, не воспроизведение всего интерфейса.
3. Подключить фильтрацию к реальным сообщениям и поиску с сохранением пагинации, скрытие пользователей, локальную маскировку и уведомления, режим стримера, модерацию с подтверждением, профиль, компактный список, медиа, конвертер. Не удалять историю и не менять серверное состояние ради локальных фильтров.
4. Пересмотреть функции Ghost Mode и обхода защиты контента с учётом условий Telegram API и прав пользователей; не обещать полную эквивалентность несовместимых механизмов.
5. Отдельный постоянный ключ подписи, тесты интеграции, аудит внешних сервисов и обновления с проверкой подписи, полноценный релиз APK.

## Port 003 — profile details

Adds the original MakuGram-style numeric identifier to the profile overflow menu with a copy action. User IDs are positive; chat IDs are negative internal peer IDs (not Bot API IDs). No estimated registration date is shown: the desktop thresholds are heuristic and cannot establish a real date. The patch checks the pinned ProfileActivity blob `0211b26bcabe4cae63ff00aed806d636e125eeff`; verification checks both real upstream files and five new profile-anchor tests. Android compilation and device acceptance are separate gates.

## Port 004 — native settings and local search

Replaces the prototype dialog with a native fragment and the ten desktop category names. Messages, Privacy, Profile and About are implemented; other categories are explicitly marked not ported. Global message search applies a snapshot of the enabled account-scoped text rules to original message text, retaining the raw upstream result list for pagination and offering an explicit continuation when every result is hidden. Forum search, hashtag posts, translations, notification text and chat history are not filtered yet. No server state is changed. The profile menu can now be disabled per account. UI is a mobile adaptation using Telegram theme colors, not a verified pixel-identical replica. Six pure-Java projection checks and the pinned overlay verification cover source and pagination separation; APK/device checks remain required.

## Port 011 — filter draft validation

Typed validation distinguishes raw input, normalized rule length and rule count overflow. Editing rules or sample invalidates the displayed preview; invalid drafts do not update saved settings. The existing matcher and per-account persistence contract are unchanged. Port verification is green for `879f5d9a7aeb497f3b68828d39b46159ed739266` (run 47882515050). This does not establish Android compilation or device behavior.

## Port 012 — Android build gate

The existing Android debug workflow additionally runs on changes to its own file on `autodev/makugram-personal-01`. Manual dispatch remains available. When all three MAKU secrets exist, it builds the separately configured debug APK, verifies package/signature and uploads the candidate. When all are absent, it runs `:TMessagesProj:compileDebugJavaWithJavac` against the pinned upstream overlay: no installable artifact, no app login or runtime test. Partial configuration fails closed. Compile-only mode retains upstream build fixtures solely for compilation; it never packages or distributes an app using upstream service credentials. Both Gradle tasks use bounded worker count and heap for the hosted runner. A green compile-only run is not an APK acceptance result. Debug signing still uses an ephemeral key; do not treat it as an update-compatible release.

## Port 014 — private arm64 test APK

With all three MAKU secrets absent, Android CI now builds an installable private test candidate instead of compilation only. Uses the sample API ID provided by Telegram upstream, permitted only for testing per https://core.telegram.org/api/obtaining_api_id/. No production credentials, no public release, no primary account recommended. Disables Google Services processing in the library and standalone module, Firebase push token requests, Firebase initialization provider and inherited optional Google auth configuration. Firebase libraries remain as compile dependencies; Firebase-dependent functions and login are not verified. ARM64 only, separate package `dev.ventry.makugram.web`, label MakuGram Test, temporary debug key. If secrets are configured, existing full configured APK path is retained; partial secrets still fail closed. No update-compatible signing key or device acceptance claimed.

## Port 015 — build performance

Baseline: run 47889150649 (Port 014) executed 322 Gradle tasks, `BUILD SUCCESSFUL in 45m 17s`. Despite the app's arm64 filter, the upstream Telegram library compiled arm64-v8a, armeabi-v7a, x86 and x86_64. This patch constrains the library as well as the app to arm64 for the private test mode and verifies the APK's actual native entries. It adds a 3 GiB content-addressed C/C++ cache and a separate Gradle dependency/wrapper cache keyed to the pinned source/toolchain. Caches are restricted to the private no-Firebase test path; no APK, keystore, build output directory, or configured app credentials are cached. Native cache effectiveness is printed after the build. The existing worker/heap budget remains unchanged until measurements justify altering it. First optimized build is a cold-cache run; warm-cache speedup requires a subsequent run. No measured improvement claimed before CI. Signing remains temporary and no design changes are included.

## Port 016 — original desktop category design and exact message time

Reference: MakuGram v1.1.0, commit `d66b02157f6402bb1da3c80b4f3efbfac9e0ed11`, `Telegram/SourceFiles/makugram/settings_makugram.cpp`, `Telegram/SourceFiles/ui/menu_icons.style`, `Telegram/SourceFiles/settings/settings.style`. The ten original @3x menu icon masks are copied byte-for-byte from `Telegram/Resources/icons/menu/`; their upstream Git blob hashes are enforced by the overlay and regression test. Copyright and license remain with original contributors (see repository LICENSE and source attribution). Android converts the desktop luminance masks to alpha for the current Telegram theme. Category rows retain the original ordering and labels; incomplete categories remain noninteractive and explicitly identified. Checkbox controls follow the desktop convention, with mobile touch targets and existing per-account save behavior. This is a source-based mobile adaptation, not claimed pixel-identical.

Messages now includes the original showExactTime option (default false). Two ordinary timestamp paths in pinned ChatMessageCell are hooked, preserving the original formatter when disabled; special scheduled/sponsored, saved/repost and edit-date branches remain unchanged. The setting is per account and takes effect on re-opening the chat. Nine JVM clock tests and three overlay/resource checks were added; actual Android compilation and on-device layout are separate gates. Source/resource changes now trigger the existing optimized APK workflow on the working branch. Signing remains temporary; updating the previously installed APK may require uninstalling it (loses local data), so do not uninstall solely for this patch.

## Port 017 — compact chat list (mobile adaptation)

Source: desktop v1.1.0 `dialogs/dialogs_row.cpp` (42px row, 32px avatar), `settings_makugram.cpp` (Appearance), `makugram_settings.h` (compactChatList default false). Adds an account-scoped Appearance setting, default off. After restart the default main list uses 60dp/66dp rows instead of 70dp/76dp, with 44dp/48dp avatars and hidden sender/last-message/media previews. Native name, date, unread counts, mentions, delivery marks, selection, gestures and accessibility metadata are retained; hidden previews are not read out in compact mode. Adapter height estimates, filler and scroll-gap adjustments use the same height policy. Archives, folders, forums, communities, special/selection/transition layouts and premium folder-tag mode retain native behavior. This is intentionally a conservative first mobile adaptation, not the desktop 42px geometry. Verified patch anchors against pinned upstream blobs before commit; focused JVM and overlay tests added, runtime and visual QA pending. Existing signing and cache remain unchanged.


## Port 018 — chat reaction effect suppression (candidate)

Reference: MakuGram v1.1.0, `settings_makugram.cpp`, `ShowAppearanceBox`, original disableReactionAnimations setting. Android adds a default-off, user-ID-scoped switch under Appearance. The verified overlay anchor in `ReactionsEffectOverlay.show` skips creation of the large emoji and particle overlays before the normal global animation check, without changing reaction sending, accessibility announcements or server data. This first Android adaptation covers that shared chat overlay only; it does not claim independent confetti suppression or cover story constructors, quiz/dice celebrations, or all inline reaction animations. Source blob and single-anchor checks fail closed. Regression tests cover guard placement, invalid anchors and preference wiring. Android compilation and physical-device acceptance remain separate gates.

## Port 019 — hidden user lists and global message search

Two independent account-local lists (mask/full) with default-enabled switches, normalized positive IDs and usernames, insertion dates, add/remove settings and profile menu actions. Profile adds stable numeric user IDs and removes matching aliases. Full mode filters cached user identities of dialog and author from ordinary global message search, preserving raw pagination; legacy dialog search settings remain separate. Mask mode only has management UI, not masking. Other search modes, chat/history/participant list, replies, typing and notification suppression remain unimplemented. No Telegram block/server state changes. Source and unit tests added; APK and device QA pending.

### Port 019 follow-up — main list and notification projection

Full hidden mode removes matched positive user dialogs and suggested contacts from the normal expanded main chat list using a local copy. Reordering resolves visible item IDs back to native indices. Both modes suppress ordinary incoming message notifications through a copied queue input; security/service, FCM synthetic, story/reaction and outgoing notifications retain upstream handling. Existing notifications are not purged. No server blocking, read/unread mutation or history changes. Archives, folders, selection, collapsed/transition, other search modes, members, typing, chat messages and visual masking remain pending. Device and APK checks required.

### Port 019 follow-up — local identity masking

MASK projects the localized hidden-user label and deleted-account placeholder in ordinary private DialogCell rows and ProfileSearchCell rows; search subtitle and covered accessibility identity are suppressed. Original TLRPC.User and image data remain unchanged. Other screens, status adornments, message previews, text/media spoiler, archived summary, participant lists and live refresh are not fully covered. Existing visible rows may require restarting. No claim of global privacy protection or device acceptance.

### Port 019 follow-up — local concealed content

MASK hides incoming ordinary text and single-photo ChatMessageCell content behind a tap-to-reveal local cover (not native animated spoilers). Reveal is per bound message object and resets on detach/rebinding. It suppresses the cell content/outbounds/children render path, ordinary touch actions and virtual accessibility while covered. Existing native spoiler flags and original message data remain unchanged. Ordinary main-list incoming previews use a localized placeholder without thumbnails. Grouped media, video/audio, rich/secret/service/sponsored content, external render paths, quotes, notifications beyond prior scope and other surfaces are not covered. Physical UI acceptance and compilation pending; not a privacy/security boundary.

### Port 019 follow-up — hidden ordinary history rows and loaded replies

FULL projects eligible incoming ungrouped contentType=0 messages in ordinary chat history into an inert 1-pixel row with the original stable ID and adapter position. Original history, pagination and server messages are untouched. It removes the loaded reply header to a matched incoming hidden author from ChatMessageCell presentation. Grouped media, encrypted chats, special modes, service messages, unresolved quotes and other reply surfaces remain native. Existing rows require rebind/reopen. This is a conservative presentation-only adaptation, not complete Desktop disappearance. Source anchors and regression tests added; compile and device QA pending.

### Port 019 follow-up — inline group members and incoming typing

FULL projects only the inline group-profile member list, remapping sorted indices and using the same projected member for binding, tap, long press and diff. Source participant records, counts, moderation screens and shared-media participant tabs remain unchanged. Incoming typing display omits fully hidden users before formatting, keeps other typists and per-topic strings, and masks names in group typing labels in MASK mode. No outgoing typing events or membership are changed. Encrypted typing filtering, already displayed labels until refresh, separate member/search/admin screens and device QA remain outside this slice.

### Port 019 follow-up — parsed-list cache and audit

Decode builds an immutable list in one pass instead of copying on each item. Bounded account/mode cache validates exact stored input; numeric matches avoid username lookups. Invalid stored lists are retained; rendering uses an empty list for the affected mode, the manager warns and blocks editing. This is fail-open for display, not a privacy guarantee. Full parity remains pending for mentions, live refresh, manager cards and uncovered surfaces. Tests cover 1000 entries, duplicates, cache hits, isolation, eviction, changes and malformed input.

### Port 019 — manager cards, mention concealment and resume refresh

Separate paginated manager cards show cached names, identifiers and insertion dates, with per-entry removal and local identifier search. Explicit incoming mention entities use the existing whole-message local cover/preview mask, not a span-level spoiler. Chat and profile screens compare account-scoped active-list snapshots on resume and rebind after changes; native dialogs resume refresh remains in use. No network resolution, avatar cards, active global-search invalidation, free-text name matching or global live-event coverage. Storage and server data unchanged. Regression tests added; device QA pending.

### Port 019 — standalone media concealment and shared-media search

MASK extends the local tap-to-reveal cover to standalone video/GIF/file/voice/music/round-video/sticker/animated-sticker/emoji cells and guards selected external text/name/caption draw methods. Grouped, secret, paid and other special types remain native. No claim of stopping background playback, downloads or external viewers. FULL projects ordinary incoming file/link/music search results in SharedMediaLayout from separate raw local/server snapshots, keeping original order and cursor, and refreshes on resume. Existing music playlist consumes the visible local results. Main shared gallery, global peer search and other surfaces remain unfiltered. Regression tests added; compilation and device QA pending.

### Port 019 — peer search and photo/video grid cover

FULL uses the existing ordinary DialogsSearchAdapter filter for local, supported server and regenerated recent peer results; local name indices are removed with their result. Native recent history, top hints, phone search, selection modes and already-open results are unchanged. The ordinary photo/video grid gets an opt-in local tile cover; MASK first tap reveals only the cover and a subsequent tap retains the native sensitive/media checks, FULL direct tap and covered long press are blocked. Tiles retain positions; viewer swipes from visible media, other surfaces and existing playback are not filtered. No claim of global privacy or device acceptance.

### Port 019 — bounded gallery viewer

Ordinary photo/video grid opens an opt-in PhotoViewer session when hidden lists are active. Its loaded snapshot preserves the explicitly selected revealed MASK item, excludes other concealed candidates and rejects direct FULL entry. Native sensitive filtering stays in place. The selected index is remapped against the immutable source index. The session intentionally disables unfiltered page/count events and shows only already loaded visible media. Other entry points, chat album cells, live list changes while viewing and device QA remain outside this slice.

### Port 019 — grouped photo/video history cover

Ordinary grouped photo/video cells retain native album layout; a local tile cover uses image receiver coordinates. MASK can reveal the tile, FULL cannot reveal it. Parent clicks, long presses and selected deferred draw paths check cover state. Group collections, positions and server history are unchanged. Secret/paid/special media and document albums remain native. FULL keeps tile space; chat viewer entry, all external draw paths, playback and device QA are not covered.

### Port 019 — ordinary chat media viewer

The main chat photo/video viewer opening path now uses a bounded loaded-history snapshot when hidden lists are active, keeping ChatActivity context and the explicitly revealed selected item. Concealed neighboring media, hidden-sensitive and per-message noforwards neighbors are omitted; other accounts/dialogs and special message types are excluded. Existing stream cancellation and native selected-object restrictions remain. Other viewer entries, rotation of already-playing video, document albums, remote pagination and device QA are not covered.

### Port 019 — desktop-style manager card identity

Both hidden-user managers now render a native 42dp round avatar for locally known users (standard account-scoped Telegram image loading), or an identifier-based placeholder. Cards show the known name, public username, numeric user ID, stored identifier and date; unknown users retain their identifier. Search also matches cached display metadata without resolving unknown users over the network. The add field supports the IME Done action. Removal still uses the stored key, not the displayed identity; storage and server state are unchanged. Desktop source: `ShowHiddenUsersManagerBox` at pinned v1.1.0; Android APIs checked at pinned upstream. Remote username resolution, live peer-update refresh and device QA remain open. No full parity claim.

### Port 019 — reactive manager refresh

The two manager pages observe their own account/mode preferences and native account profile/name/avatar updates while resumed. Refreshes coalesce over 120 ms, preserve query and clamp the current page; checkbox synchronization does not write preferences. Observers and scheduled callbacks are removed on pause, view clearing and destruction. Returning to the page refreshes its current state. Invalid enabled/list values show an error without rewriting saved data. No remote username lookup or global chat refresh is introduced. Structural lifecycle assertions are not Android runtime tests.


## Port 020 — локальные фильтры истории

Desktop v1.1.0 `makugram_filter.cpp`: `IsSpamKeywordMessageHidden` и `IsBlockedMessageHidden`. Android: два независимых переключателя, default false, по user ID. Используется существующая неинтерактивная строка 1px для обычной истории без изменения сообщений, индексов, пагинации или серверных блокировок. Фильтр спама проверяет исходный текст входящих сообщений; поиск остаётся отдельной настройкой. Фильтр блокировок проверяет известные клиенту блокировки положительных ID автора и via-bot только в группах/каналах; частичный кеш не считается полным списком. При возврате с настроек сравнивается состояние, при штатном blockedUsersDidLoad обновляется адаптер. Кеш правил ограничен восемью аккаунтами. Не фильтруются альбомы, специальные режимы, уведомления, цитаты или отдельные viewer; нативные ограничения не меняются. JVM и overlay-регрессии добавлены; CI/APK/device QA новой ревизии требуют проверки. Port 019 остаётся частичным.


## Port 021 — кнопка непрочитанных

Desktop v1.1.0 `settings_makugram.cpp`: `showUnreadFilterButton` default true; `unreadOnlyActive` — временное состояние. Android: отдельная account-scoped настройка видимости, кнопка в обычном основном списке. Повторно использует нативные `sortDialogs`, `dialogsUnreadOnly`, проверку unread_count, unread_mark, упоминаний и форумов, сохранение открытого диалога на планшете, штатную пагинацию/события. Отдельное временное поле поддерживает режим без папок, не сохраняет включение в native prefs, очищается при logout. Если пользователь явно выключает активный режим кнопкой, также снимается нативный режим All chats при его наличии; настройки других папок не меняются. Отключение видимости очищает только временный режим при возврате на основной экран. Поиск, выбор получателей, архив и папки не получают эту кнопку. CI с точным pinned blob и новые overlay-регрессии; визуальное поведение, жесты и физическая QA ещё не доказаны. Лимит выделения 1000 не менялся: необходимо отдельно проверить пакетные операции и их ограничения.


## Port 022 — профиль и информация

Desktop v1.1.0 `settings_makugram.cpp`: `showProfileDetails` true, `disableStories` false, `autoRefreshChannelSubscribers` true. Android: отдельная копируемая строка ID обычного пользователя/чата с нативной ячейкой и существующей политикой Streamer Mode, стабильный ключ строки; оценка даты регистрации не добавляется. Верхняя панель историй скрывается локально в основном списке и архиве через штатный расчёт видимости; кольца аватаров, профиль, архивный ряд и прочие точки входа пока не изменены. Обновление подписчиков в видимом профиле канала, где аккаунт состоит: `loadFullChat` через нативную дедупликацию и разрешения, интервал 10 с, при отсутствии нового результата интервал 60 с; отмена отложенной задачи на pause/hidden/destroy. Нативный запрос, уже отправленный до ухода, обрабатывается штатно; шапка открытой переписки и каналы без членства не охвачены. Параметры изолированы по аккаунтам, добавлены overlay-регрессии; CI, APK, физическая приёмка и поведение API ещё требуют проверки.


## Port 023 — медиа и полноэкранный просмотрщик

Desktop v1.1.0 `settings_makugram.cpp`: `videoVolumeWheel`, `sendMediaHighQuality`, `showMediaResolution` default false. Android: активирован раздел Media (RU/EN) с тремя account-scoped настройками. Обычный viewer сообщений дополняет штатный subtitle размером максимальной доступной версии фото или видео-атрибутом; неизвестный размер не выдумывается. Колесо внешней мыши управляет системным STREAM_MUSIC только при обычном видимом видео и выключенном mute; touch, аппаратные клавиши, редактор и специальные viewer остаются штатными. При выборе или съёмке обычного фото в обычном чате включается существующий HD только если явного качества ещё нет; ручное переключение, ограничения отправки и существующие настройки Telegram сохраняются. Видео/прочие picker, fullscreen selection и расширение окна отправки ещё не портированы. Отдельный toggle fit-to-screen не добавлен, поскольку Android уже пропорционально вписывает медиа, а семантика false требует отдельного аудита. Добавлены overlay-регрессии и проверка точного blob ChatAttachAlertPhotoLayout; CI/APK/device QA новой ревизии требуют проверки.


## Port 024 — расширенный предпросмотр отправки

Desktop v1.1.0 `settings_makugram.cpp`: `expandMediaSendDialog` default false. Android: account-scoped настройка в Media, нативная область preview занимает больше места в достаточно высоком портретном окне за счёт уменьшения верхнего отступа, без изменения ширины системного окна. Верхняя и нижняя подпись имеют до 8 строк только при достаточном пространстве после IME/emoji/insets/header, иначе сохраняются штатные 4. При смене типа вложения пересчитывается ограничение. Лимиты отправки, текст, форматирование, права и нативные действия не меняются. Port 023 `showMediaResolution` расширен на предпросмотр неизменённого локального PhotoEntry в обычном чате: показываются только известные исходные размеры, не итог кодирования; без чтения файлов и новых разрешений. Режимы редактирования и неизвестные размеры остаются штатными. Fullscreen selection уже отправленных сообщений требует отдельного безопасного связывания с action mode, пока N. CI с точными blob и три overlay-регрессии добавлены; APK и проверка устройства не подтверждены.


## Port 025 — выделение медиа из просмотрщика

Desktop v1.1.0 `fullscreenMediaSelection` default false. Android: отдельная account-scoped настройка. Пункты Select/Deselect в меню обычного полноэкранного viewer меняют настоящий native selection в исходном открытом чате; выделенные сообщения доступны после закрытия viewer. Общая функция входа в action mode выделена из нативного блока без изменения обычного long press. Выбор ограничен загруженными сообщениями текущего аккаунта и основного диалога с исходным photoViewerProvider. Проверяются актуальная запись messagesDict, native canForwardMessage, noforwards, ephemeral, sensitive, hidden/spam projection; альбомы выбираются по одному элементу. Не поддерживаются отдельные media tab, поиск, темы, секретные/платные/специальные viewer. Никаких автоматических отправок, нового хранилища или обхода ограничений. Пересылка остаётся в штатном action mode чата; прямой batch-forward в viewer ещё не добавлен. Лимит 100 не повышен до аудита всех native/API операций. Добавлены overlay-регрессии; CI/APK/device QA новой ревизии требуют проверки.


## Port 026 — пересылка без автора (частично)

Desktop v1.1.0: `forwardWithoutAuthor` default true, отдельное действие контекстного меню. Android: account-scoped настройка и отдельный пункт для одиночных обычных текста/фото/видео. Штатный picker, проверка возможности пересылки, подтверждение платных отправок и серверные ограничения сохранены; флаг скрытия автора передаётся только для явно выбранного действия. Для обычного draft он применяется до построения preview; для прямой штатной отправки используется существующий `forwardFromMyName`, подпись сохраняется. Защищённые, секретные, чувствительные, ephemeral, альбомы, статьи/Premium, темы и специальные режимы не затрагиваются. Не увеличен лимит 100, не добавлено действие в multi-selection. Статус P; overlay-регрессия добавлена, Android compile/APK/device QA ожидаются.


## Port 027 — расширенный лимит выделения (частично)

Desktop v1.1.0: `increaseMessageSelectLimit` default true, 100 → 1000. Android: отдельная account-scoped настройка. Обычная история и просмотрщик используют общий предел; расширение разрешено только для одиночных обычных пересылаемых текста/фото/видео текущего диалога, без защищённых, чувствительных, исчезающих сообщений, альбомов, тем, секретных чатов, Saved Messages и специальных режимов. Свыше 100 доступна только штатная пересылка в один допустимый чат; прочие операции скрыты и ограничены обработчиками. При выключении параметра, изменении доступности или прав выделение можно уменьшить, а расширенная пересылка проверяется повторно. Нативный SendMessagesHelper уже делит пересылку на группы по 100, не изменён. Удаление, реакции, копирование и прочие массовые операции сверх 100 не расширены. Отдельный SharedMediaLayout не изменён. Добавлены overlay-проверки; CI/APK/device QA ожидаются. Это не полная эквивалентность Desktop.


## Port 028 — конвертер валют (частично)

Desktop v1.1.0 `currency_converter.cpp`: `currencyConverter` false, `currencyConverterTargets` USD,RUB,KZT. Android: отдельная account-scoped настройка и редактируемый упорядоченный список до 12 трёхбуквенных кодов. Локальное распознавание сумм обычных текстовых сообщений, выбор суммы через контекстное меню; только после явного выбора загружаются общие USD-курсы с того же HTTPS endpoint ExchangeRate-API. Содержимое сообщений, сумма, аккаунт и целевые валюты не передаются. Проверяются размер ответа, результат, базовая валюта и дата; курсы кешируются в памяти до следующего обновления, ошибки не заменяются фиктивными курсами. Атрибуция с ссылкой в окне результата. Защищённые, секретные, скрытые, rich и сообщения с entities исключены; неоднозначный ¥ и USDT не интерпретируются. Автоматическая подсветка, кликабельные spans, persistent cache, полный словарь Desktop и QA пока не покрыты. Проверки JVM и overlay добавлены; CI/APK/device QA ожидаются.


## Port 029 — поиск сообщений автора (частично)

Desktop v1.1.0 `history/view/history_view_context_menu.cpp`: `searchUserMessagesInChat` default true, отдельное действие `Find messages from this user`. Android: активирован раздел «Модерация чатов», account-scoped настройка и пункт в обычном сообщении базовой группы/супергруппы. Используется фактический `messageOwner.from_id` с типом пользователя, локально известный `TLRPC.User`, штатный `openSearchWithUser` и существующий поиск текущего чата. Источник пересланного сообщения не считается отправителем. Скрытые MASK/FULL, spam, защищённые, исчезающие и чувствительные сообщения исключены; анонимные администраторы, отправка от канала, broadcast, темы и специальные режимы не охвачены. Сетевой поиск и права Telegram не изменены; отдельная фильтрация всех результатов нативного поиска и QA не доказаны. Добавлена overlay-регрессия. CI/APK/device QA ожидаются.


## Port 030 — массовые заявки на вступление (частично)

Desktop v1.1.0 `massJoinRequests` default true. Android: отдельная account-scoped настройка и действия «Принять всех» / «Отклонить всех» в полном экране заявок канала/супергруппы. Только владелец или администратор с правом приглашения, текущий аккаунт и обычный несекретный чат; требуется загруженный серверный список без поиска, отсутствие текущих индивидуальных запросов и отдельное явное подтверждение всех заявок, включая поступившие до обработки сервером. Используется штатный `TL_messages_hideAllChatJoinRequests`, без циклов, автоматического повтора, удаления сообщений или бана. Проверяются ответы, сбрасывается кеш, запрашивается актуальная информация о чате; при неподтверждённом результате пользователь должен повторно открыть список. BottomSheet, быстрый бан заявки, бан авторов выделения, device QA не охвачены. CI проверяет три новых pinned upstream blob; Android compile/APK отдельно.


## Port 031 — блокировка авторов и заявителей (частично)

Desktop v1.1.0 `massBanSelectedMessages` default true, `quickBanInRequests` false. Android: переключатели в модерации, кнопка в режиме выбора обычных сообщений супергруппы и действие в превью заявителя полного экрана заявок. До 20 известных уникальных пользователей; только действующий администратор с правом ban_users или владелец, подтверждение имён/ID, исключение self, bot, deleted. Перед каждым запросом `channels.getParticipant`; допускается только обычный подтверждённый участник, для заявки — явный USER_NOT_PARTICIPANT при наличии свежей заявки. Admin/creator/неподтверждённые статусы не изменяются; запрос `channels.editBanned` ограничивает просмотр, бессрочно, без удаления сообщений. Последовательность останавливается при ошибке, потере контекста или отмене, без повторов; отчёт о подтверждённых и неподтверждённых действиях. Отклонение заявки отдельно не выполняется; проверка фактического серверного поведения, Android build/APK и device QA ожидаются. BottomSheet, отдельное контекстное меню выбранных сообщений, обычные группы, анонимные авторы и большие очереди не покрыты.

## Port 032 — статус новичка (частично)

Desktop v1.1.0: showNewbieBadge default false; newbiePeriodDays default 90, диапазон 1–36500. Android: отдельные настройки по Telegram user ID в Moderation, числовой ввод с проверкой перед сохранением. Обычная метка рядом с нативным именем входящего сообщения при наличии штатной кешированной записи обычного участника группы/супергруппы. Проверяется дата вступления, дата сообщения и текущее серверное время, без дополнительных запросов; неизвестная дата, администраторы/владельцы, боты, скрытые, пересланные и группированные сообщения, via-bot и нестандартные режимы исключены. При недостатке ширины метка не показывается. Кеш может быть неполным/устаревшим; без фоновой загрузки, мгновенного обновления и отдельных desktop-пресетов. Применение при повторном открытии чата. JVM-тесты границ и overlay-тесты добавлены, CI новой ревизии, сборка APK и device QA ещё не подтверждены.

## Port 033 — масштабирование фото по размеру экрана (частично)

Desktop v1.1.0: alwaysZoomMediaToScreen default true; media_view_overlay_widget.cpp оставляет небольшое медиа в исходном размере при false, большие медиа вписывает в окно. Android: отдельная account-scoped настройка в Media, default true оставляет штатное поведение. При false обычное фото сообщения не увеличивается сверх известного максимального размера из метаданных Telegram. Декодированный bitmap может быть уменьшен или повёрнут; при неизвестном размере или несовпадении пропорций сохраняется native fit. Центральный и соседние кадры в обычном просмотрщике и соответствующие blur-пути используют один расчёт; ручной зум и ограничения Telegram не меняются. Видео, live photo, локальные файлы, редактор, аватар/стикер, секретные и специальные поверхности сохраняют native behavior. Анимации входа/выхода пока штатные; возможное различие геометрии и физическая QA не проверены. JVM-тесты и проверка overlay добавлены. CI новой ревизии и APK не подтверждены.

Счётчик сверён по 40 строкам настроек: до этого патча W 4 / P 28 / N 2 / R 6 (80%), после — W 4 / P 29 / N 1 / R 6 (82.5%). Это покрытие настроек, не готовность клиента.

## Port 034 — удаление собственных сообщений за период (частично)

Desktop v1.1.0: quickMassDeleteMyMessages default false, меню диалога за сегодня/неделю/месяц/всё время. Android: отдельная account-scoped настройка в Messages, пункт меню обычной супергруппы вне тем/секретных/специальных режимов. Сегодня — начало местного календарного дня, неделя/месяц — последние 7/30 суток, всё — только уже загруженное. Кандидаты принадлежат текущему аккаунту и диалогу, имеют положительный ID, фактического автора и native canDeleteMessage; исключены альбомы, служебные, ephemeral, sensitive, paid, dice, незавершённые и прочие специальные сообщения. Если более 100 подходящих сообщений, операция не начинается. Показ точного числа и отдельное явное подтверждение удаления для всех; при подтверждении проверяются активный аккаунт/чат, актуальное членство и каждый сохранённый ID. Один штатный вызов MessagesController.deleteMessages; без собственной очереди, дополнительных поисковых запросов и автоматического удаления. Native controller может оптимистично обновлять локальную историю и использовать штатное восстановление запросов; callback успешного ответа сервера в данном API отсутствует, поэтому подтверждение серверного результата, отмена после отправки и полный просмотр истории не реализованы. Реальные сообщения не удалялись при разработке. CI/APK/device QA новой ревизии требуют проверки.

Покрытие параметров: 34/40 (85%), W 4 / P 30 / N 0 / R 6. Это не готовность клиента целиком; ограничения защищённого контента не обходятся.

## Port 035 — Ghost Mode: штатная приватность и typing (частично)

Desktop v1.1.0: master OR четырёх флагов и собственный UI. Android: активирована отдельная категория Ghost Mode; локальный account-scoped переключатель hideTypingStatus default false не отправляет новые обычные текстовые typing-сигналы (action 0) до нативной очереди, остальные действия, включая отмену, запись, загрузки, секретные чаты, чтение и синхронизацию, не изменены. Уже отправленный индикатор может быть виден до штатного истечения; другие клиенты не затронуты. Последняя активность и скрытие времени прочтения — нативный PrivacyControlActivity LASTSEEN; истории — штатный StealthModeAlert TYPE_FROM_DIALOGS с Premium и серверными ограничениями, отдельным подтверждением пользователя. Перед навигацией проверяется текущий аккаунт; ни одна серверная настройка не меняется автоматически. Это частичные функциональные аналоги, а не перенесённые desktop boolean-флаги: master и отключение read acknowledgements остаются R; обход защищённого контента также R. Не обещается невидимость. Добавлены overlay-проверки. Одновременно исправлена ошибка Port 034: повторное применение overlay теперь явно отклоняется до изменений, ранее тест reapply падал (run 48104797917, 1 из 70 overlay-тестов, JVM прошли). CI исправленной ревизии, APK и device QA ещё не подтверждены.

Покрытие настроек и частичных аналогов: 37/40 (92.5%), W 4 / P 33 / R 3. Не процент полной эквивалентности клиента.

## Port 036 — Streamer Mode: дополнительные поверхности (частично)

Desktop v1.1.0 ShowStreamerModeBox: скрытие телефонов и ID, размытие аватаров по всему приложению. Android: существующая настройка streamerMode по user ID сохранена, default false. При включении обычные телефонные строки своего/чужого профиля исключаются из списка; дополнительно защищены старые bind/click пути. DialogCell и ProfileSearchCell с известным user/chat, два inline-avatar draw пути ChatMessageCell и обычная родительская отрисовка аватара ChatActivity используют нейтральную непрозрачную заглушку вместо исходного изображения. Без изменения TLRPC, bitmap, дискового кеша, отправки или серверных данных. Скрытие story-ring на двух списочных путях — осознанное отличие. Не глобальное размытие: шапки, профильная галерея, открытые фото, контакты, уведомления, переходы, иные поверхности, тексты/имена и номера в содержимом остаются непокрытыми; режим не гарантирует безопасность демонстрации экрана. Рекомендован перезапуск после изменения, чтобы обновить старые строки/меню. Проверены точные upstream anchors; overlay-регрессии добавлены, CI новой ревизии/APK/device QA ожидаются. Port 034/035 CI прошли на предыдущем head 35423effe2c454dcd7b58773f902965a486daa5b. Покрытие ключей остаётся 37/40 (92.5%), один частичный механизм расширен.

## Port 037 — Streamer Mode: дополнительные avatar views (частично)

Расширены явные view-local draw hooks: ChatAvatarContainer (аккаунт родительского фрагмента), UserCell, ManageChatUserCell, GroupCreateUserCell (известный user/chat, отдельно story item), основной SettingsActivity avatar, основной ProfileActivity avatar и ProfileGalleryView. При включении вместо исходного содержимого рисуется непрозрачная нейтральная заглушка, для расширенной галереи прямоугольная. При выключении сохраняется оригинальная отрисовка. Данные и кеш не меняются; фото не удаляются, навигация и действия остаются штатными. Статические AccountCell, прочие экраны, открытые фото, профильные blur-слои/переходы, уведомления и экспорт не покрыты; перезапуск после изменения рекомендован. Не гарантия безопасности записи экрана. CI sparse-checkout включает четыре новых точных upstream blob; regression tests добавлены. Port 036 verification passed at 74a8e15b9ed7c9a335ab459a6bde8e6496e6ba51; новая ревизия, APK и device QA требуют проверки. Покрытие ключей остаётся 37/40 (92.5%).

## Port 038 — Streamer Mode: системные уведомления (частично)

Дополнение Android, не заявлено как точная копия Desktop. В NotificationsController.showExtraNotifications после штатной подготовки канала и до любой обычной публикации при streamerMode текущего владельца создаётся отдельный новый NotificationCompat.Builder с AppName/«Новая активность», без имени, текста сообщения, аватара, счётчика, стиля MessagingStyle, персон, быстрых ответов, callback/copy, wear-метаданных, shortcut и диалоговых ссылок. Сохраняются штатный канал и приоритет; уведомление local-only и SECRET, переход ведёт к приложению. Предыдущий summary и отслеживаемые child ID отменяются, без очистки очереди сообщений, read-state или изменения настроек канала; отмена child может закрыть bubble-уведомления. На переключении запрашивается native showNotifications, включая отключение режима. При ошибке публикации не используется детальный fallback. Не обещает полное скрытие: исторические записи ОС, существующие имена каналов, ранее созданные shortcuts, другие уведомления (кошелёк, звонки, foreground service), popup UI, другие клиенты/аккаунты и уже отправленные данные остаются вне покрытия. Повторный refresh может повторить звук на части устройств; реальные системные уведомления не тестировались. Точные upstream anchors и регрессионные проверки добавлены; CI новой ревизии/APK/device QA ожидаются. Port 037 verification passed on b7395e1bc5fcf9b2ebe4c2a57ffb51d9ada4d01e. Покрытие ключей остаётся 37/40 (92.5%).

## Port 039 — менеджеры MASK/FULL: сортировка и безопасные действия

Расширены уже существующие Android-карточки и локальный поиск. Четыре сортировки (порядок добавления по умолчанию, новые, старые, имя/ID) применяются только к отображаемому списку, затем пагинация по 30; даты и формат EntriesV1 неизменны. Детерминированный tie-break по ключу, метаданные читаются не более одного раза на ключ за сортировку; неизвестные профили отмечены явно, без сетевого разрешения username. Контекстное меню и long press позволяют копировать сохранённый идентификатор или убрать запись после подтверждения. Проверяются owner/mode/key/дата при действии и повторно при удалении в синхронизированном write-path; timestamp имеет секундную точность и не отличает повторное добавление в ту же секунду. Streamer Mode скрывает содержимое менеджера и блокирует операции в нём; слушатель обновляет экран при смене режима. Скрытие списка не меняет MASK/FULL политику, не удаляет Telegram сообщения. Сортировка относится к текущему экземпляру экрана, не записывается в preferences. Не добавлены массовое удаление, автоматическое разрешение неизвестных username и device QA. Port 038 verification passed at 6d1a5714a5a916c08265ccf9d2cd1523fa4c6347; новая ревизия требует CI/APK/device QA. Покрытие ключей 37/40 (92.5%) без изменения.

## Port 040 — ручное разрешение username в MASK/FULL

Desktop ShowHiddenUsersManagerBox использует contacts.resolveUsername; Android адаптация выполняет тот же штатный RPC только после явного выбора пункта меню одной сохранённой карточки @username. Не передаёт список целиком, не перебирает username/ID и не запускает фоновый поиск. Один активный запрос на экран, отмена при pause/clear/destroy, смене Streamer Mode или исчезновении записи при refresh; повторная проверка текущего аккаунта, режима, ключа и даты перед использованием ответа. Принимается только подтверждённый peerUser с совпадающим положительным ID и активным username/alias, исключён собственный аккаунт; обновляется только нативный кеш одного пользователя. Исходный сохранённый ключ и дата не изменяются. FLOOD_WAIT и остальные ошибки показаны без автоматических повторов. Неизвестные числовые ID не разрешаются. Port 039 JVM прошли; один старый source regression упал из-за дополнительного Streamer guard (run 48129484221, 1 из 79). Проверка обновлена под усиленный контракт, не удалена. Добавлена source regression на запрос, валидацию и lifecycle. Новая CI, Android compile/APK и device QA не подтверждены. Покрытие 37/40 (92.5%) без изменения.


## Port 041 — About MakuGram

Original ShowAboutBox at MakuGram Desktop v1.1.0 (pinned source) contains version/credits, project GitHub, author Telegram/YouTube, Boosty and Desktop updater. The Android adaptation now displays the installed package version/code, reference source versions, independent identity and the four original links plus the Android repository. Explicit taps open HTTPS links through Android ACTION_VIEW; unavailable handlers are reported. No account data is attached to intents. Desktop updater is deliberately not ported: a signed Android update path remains a separate task. Coverage stays 37/40 including partial mechanisms. Port 040 verification passed (run 48130085011); Port 041 verification and APK/device acceptance are pending.


## Port 042 — native HD default in local photo preview

Matches the Desktop HD-default intent using Android's own photo quality setting before the native full-screen preview reads it. Only ordinary unedited non-video/non-live photos in an ordinary chat with matching account and unset highQuality are eligible; document/GIF/poll/edit paths remain native. No global setting mutation or custom encoding; explicit HD/SD choice survives. Android native output dimensions are not claimed to match the Desktop 2560px limit. Port 041 verification passed (48132333375); new source regression and CI/APK/device QA pending.


## Port 043 — shared photo resolution and fit geometry

Photo resolution subtitles and non-upscaling photo fit now share a single largest-valid-size selection. Empty, stripped and vector-path placeholders are excluded according to the pinned Telegram Android FileLoader size handling. Invalid or absent geometry preserves native presentation; pixel area comparison is overflow-safe and ties retain source order. No changes to video playback fit, local media metadata, download or encoding. JVM size-selection tests and source regression added. Port 042 verification PASS (48132862258); Port 043 CI and APK/device QA pending.


## Port 044 — adaptive media-send layout

The existing expanded-send setting now accounts for system insets, keyboard/list obstruction and emoji-search padding before expanding caption lines and preview. Roomy portrait windows allow eight lines; wide landscape windows allow six to eight; compact or disabled cases preserve four. Preview padding never increases; native anchors and text limits remain unchanged. Pure Java boundary tests and overlay checks added. This is a mobile adaptation, not literal Desktop window-width parity. Port 043 verification PASS (48140666107); CI and APK/device QA for this revision pending.


## Port 045 — forward explicitly selected media in viewer

The existing fullscreen-selection setting now exposes a native ShareAlert action for an explicitly selected batch of 2–100 loaded standalone ordinary photos/videos in the same chat and account. The entire batch is revalidated on tap, including forwarding restrictions and existing concealment rules. Deleted/grouped/mixed selections are rejected, with ordinary chat forwarding unchanged. No custom sending path, automatic recipient selection or selection clearing. Source regression added; prior Port 044 verification PASS (48146748122). New CI/APK/device acceptance pending.


## Port 046 — ordinary avatar story rings

The existing per-account hide-stories option now also suppresses story rings and avatar story opening in ordinary dialog rows and normal chat headers. Native avatar rendering and regular touch handling remain; live stories, linked communities, special/share rows and profile sections are intentionally unchanged by the new hooks. No server setting or global story availability mutation. Added overlay regressions. Port 045 verification PASS (48147974046); new CI/APK/device QA pending.


## Port 047 — profile stories presentation

The per-account hide-stories option now suppresses the profile story drawing, touch entry and avatar inset in ordinary other-user and non-admin channel profiles, and excludes the stories tab through the native includeStories hook. Native initial-tab selection respects this hook. Own profiles, admin management, live stories, topics, explicit story albums and bot preview selection retain native behavior. No server changes. Source regression added; prior Port 046 verification PASS (48148574383); new CI/APK/device QA pending.


## Port 048 — channel subscriber refresh in chat and profile

The existing per-account subscriber refresh now also uses Telegram's native loadFullChat/chatInfoDidLoad subtitle update in visible ordinary member broadcast chats. Both surfaces share a pure monotonic cadence policy, keyed per instance to owner/channel, with 10-second normal and 60-second missing-result intervals. Pending callbacks stop on pause, hidden and destroy; the native request deduplication remains intact. Added JVM boundaries and overlay tests. Port 047 verification PASS (48150254971); new CI/APK/device QA pending.


## Port 049 — unified local search filtering and manager queries

The existing search-specific keyword preference now applies to global search and shared-media document/link/audio search using the same account-scoped cached matcher and ordinary-message eligibility. Raw result lists and pagination remain native; shared-media search reprojects on resume after preference changes. MASK/FULL managers support conjunctive multi-term queries combining local names, usernames and IDs without changing saved identity or dates. Added JVM and source tests. Port 048 verification PASS (48151131357); new CI/APK/device QA pending.


## Port 050 — shared concealment scope and reply previews

MASK and gallery concealment share ordinary-message eligibility, including account and special-content checks. Explicit mention entities validate UTF-16 boundaries. The native reply layout suppresses a preview of a loaded MASK/FULL-hidden incoming message and MASK mentions in explicit quote entities, without changing the enclosing reply or stored messages. Existing album tile handling remains. JVM boundaries and overlay tests added. Port 049 verification PASS (48157052177); new CI/APK/device QA pending.


## Port 051 — native forwarding drafts for complete albums and selections

The existing opt-in forward-without-author action covers complete loaded photo/video albums and eligible selected batches of 2–100 ordinary messages. Both native selection forward controls show an explicit mode choice when eligible. Fresh account and message/album identity checks reject partial, stale, restricted and locally concealed items. Batches use only the native single-recipient draft with sender names hidden and captions retained; no new automatic send route. Large selection and ordinary forwarding remain unchanged. Source regression added; prior Port 050 verification PASS (48159334719); new CI/APK/device QA pending.


## Port 052 — join request refresh and state consistency

The full request list has an explicit refresh action and reloads after a confirmed bulk operation. First network page no longer continues a cached page; stale callbacks are ignored by epoch and owner. Duplicate individual actions for the same pending user are blocked until the response, response type and owner are checked, and cache invalidated. Native authorization and confirmation remain, no automatic mutation retries. Bottom sheet remains native. Port 051 verification PASS (48169803061); new CI/APK/device QA pending.


## Port 053 — native video preset, selected albums and formatted currencies

For new ordinary local videos in send preview, the per-account HD preference selects the highest native compression preset only if no explicit edited quality exists. Native encoding limits and other modes remain unchanged. Viewer selection forwarding accepts fully selected, eligible loaded photo/video albums; partial or mixed selections remain in chat. Currency recognition now allows plain formatting and excludes amounts overlapping other entity spans, invalid ranges, or FULL-hidden incoming messages. No inline span injection or video fit changes. JVM and source tests added. Port 052 verification PASS (48171051554); new CI/APK/device QA pending.


## Port 054 — additional streamer avatar surfaces

Streamer Mode masks avatar drawing in the native share picker, quick contacts, join request rows, and applicant gallery preview; the approval bulletin omits the applicant avatar. Request rows bind the delegate's actual account at creation and rebind. Normal text/names/actions and special share sentinel remain native. No global avatar cache mutation, server changes or claim of complete streaming privacy. Port 053 verification PASS (48227985230); new CI/APK/device QA pending.


## Port 055 — compact archive/folders and inline reaction effects

Extend the existing compact row policy to ordinary archive and native folder-list rows while retaining native special rows, forum/community and premium-tag geometry. Suppress ordinary transient inline reaction animation using the bound message account; retain native reaction state, tags and paid effects. Fix Port 054 verification sparse checkout (run 48229581718, 93 tests passed but missing ShareDialogCell.java); add all four new source paths and a coverage regression. New CI/APK/device QA pending.


## Port 056 — manual Android update entry and phone privacy

The About page provides manual links to the Android repository releases and Android debug workflow. No release was present when checked. No in-app download, automatic version comparison, authentication token, installer or upstream Windows update is used. Debug candidates may have different signing keys; do not uninstall to update. Privacy adds an explicit account-validated entry to Telegram's native phone visibility settings; the local phone-header preference remains separate and no privacy rule changes automatically. Port 055 verification PASS (48230866941 / 48230859345). New overlay checks and Android/device QA pending; no claim of automatic updater parity.


## Port 057 — candidate provenance and release-signing prerequisites

Android debug artifacts now include BUILD_METADATA.json (schema 1) and SIGNER.txt in addition to the manifest, SHA256SUMS and BUILD_INFO. Metadata is derived from the actual APK bytes and verified aapt/apksigner output: package, version name/code, file size, SHA-256, signer SHA-256, native ABIs, overlay/upstream commit, workflow run/attempt, and build mode. The script refuses ambiguous package/signer data or unexpected debug/ABI identity. Debug builds are explicitly marked `update_eligible: false` and `signing: ephemeral-debug`.

Release preparation gate: retain package `dev.ventry.makugram.web`; provision a dedicated persistent signing key outside Git; pin its public certificate SHA-256; use configured Telegram/Firebase credentials; build a non-debug candidate; allocate a strictly increasing final manifest versionCode (including the upstream flavor digit), verify the exact APK signer and digest, and test installation over the previous compatible release. Never publish a private sample-API candidate. No persistent signing key, automatic installer, or release upload is introduced by this port. Current inherited version and temporary debug signer remain unchanged. Existing installations with a different signer cannot be updated in place without an authorized migration. Port 056 verification PASS (48243491394 / 48243500853); new CI and APK acceptance pending.


## Port 058 — overlay preflight and preference recovery

All 30 native Java patch targets, resource checks and media-fit anchors are prepared before writing. A single write plan checks collisions, snapshots existing target bytes and restores touched files on ordinary OSError; newly created files/directories are removed on rollback. This assumes a dedicated checkout and is not crash-safe or a guarantee against storage failure during rollback. Invalid stored preference types no longer crash the audited read paths; phone header hides and profile IDs stay hidden on malformed privacy values, other audited local features use conservative fallbacks. The settings page reports a type error without automatically saving or resetting the account. Existing manager validation is preserved. Tests cover partial-write rollback, preflight collision, normal write and source guard placement. Port 057 verification PASS (48248334611 / 48248344708). Android compilation and device tests remain pending.


## Port 059 — Android compile gate and APK integrity

Relevant pushes to `port/026-forward-without-author` now run the existing Android workflow in compile-only mode using the isolated personal-test configuration, without repository Telegram/Firebase credentials or APK upload. The gate runs `:TMessagesProj:compileDebugJavaWithJavac`; newer automatic runs cancel obsolete automatic runs of the same branch. Manual debug APK builds and existing AutoDev build mode are retained. The compilation gate is not a branch-protection rule and does not establish full app assembly, runtime or device acceptance.

Full APK builds additionally verify archive CRC, duplicate entries, primary DEX and native library headers, declared/packaged ABI set, filename, size and digest against BUILD_METADATA.json before artifact upload. The existing apksigner and package checks remain. Four fixture tests exercise the layout check. Device acceptance still requires installing an exact signed artifact on a test device/account, launching the app, opening settings, checking account isolation, chat and media screens, and verifying lifecycle and permission handling. No device tests have been executed by this port. Port 058 CI PASS (48253117483 / 48253125883); Port 059 CI and Android compilation pending.


## Port 060 — Android compile repair and hidden-list account guards

Port 059 source verification passed (48253708583 / 48253717855), but Android compile run 48253708445 failed at ProfileActivity.java:7681: missing return value in the boolean processOnClickOrPress handler. The streamer phone/number action guard now consumes the action with `return true;`, preserving the separate void row-binding guard. The shared local hidden-message predicate rejects MessageObjects from another account, and the hidden-list membership query checks that its requested owner matches the current account identity before reading. No server state, list format or protected-content behavior changed. Two source regressions added; full Android recompilation and device QA pending.


## Port 061 — cached translation and caption search filtering

The pinned desktop `makugram_filter.cpp` checks original, notification and translated text in search. Android now uses the common matcher for original text, an already generated caption, and cached `messageOwner.translatedText.text` in both global and shared-media search. No translation requests, synthesized media/service labels, or server changes are introduced. Captions are an Android-specific approximation, not an exact equivalent to Desktop notification text. Existing scope guards, result projection, pagination, and history filtering are unchanged. Secondary text is bounded before conversion to String; duplicate original text is skipped. Five JVM assertions and updated overlay checks added. Port 060 source verification PASS (48255063607 / 48255070037), Android compile was still running when this patch was prepared. New CI/device acceptance pending.


## Port 062 — media preview geometry and quality consistency

Local photo resolution now follows the quarter-turn PhotoEntry orientation used by the pinned Android PhotoViewer; unknown dimensions retain native text, and video resolution remains source metadata, not encoded output size. Default HD is not newly applied to already cropped, painted or filtered photos in either selection or fullscreen preview. Already known live photos are excluded at selection without forcing a metadata parse. Resolution subtitles are limited to ordinary non-editing send previews, excluding GIF and poll paths. Mouse-wheel volume requires the viewer message to belong to the same account. Existing explicit quality, protected media restrictions and native send behavior remain unchanged. Added seven geometry assertions and source regression checks. Port 061 source and Android Java compile PASS (48255819812 / 48255829604 / 48255819866); Port 060 compile was cancelled by supersession. New CI, full APK and device QA pending.


## Port 063 — moderation outcome reporting

Port 062 JVM tests passed but Python overlay tests failed due to a literal `\\n` outside a string at line 494; corrected the test source. A moderation confirmation can now start only once per dialog; stale item callbacks are ignored. Results separate confirmed, skipped, sent-but-unconfirmed and unsent targets. A network failure does not establish that the server rejected the mutation, and there is no automatic retry. Existing authorization checks, bounded explicit selection and native restrictions are unchanged. Added JVM result classification and source regression tests. Cancellation still waits for the current callback; full server/device QA and Port 063 CI pending.


## Port 064 — consistent local streamer preference recovery

Malformed streamerMode types now select conservative masking on already supported surfaces rather than disabling streamer rendering. Missing preferences retain their normal defaults. The settings page shows the recovery state and permits explicit saving of the single streamer preference; it does not rewrite other preferences or change Telegram server privacy. The preview also uses conservative defaults for malformed phone/profile preferences. Two source regressions cover the read-only fallback and explicit repair. Existing notification history, unsupported surfaces and runtime transitions remain outside the protection guarantee. Port 063 source and Android compile PASS (48266092633 / 48266102092 / 48266092813); new CI and device QA pending.


## Port 065 — settings navigation and local category search

The home screen keeps the ten desktop categories in their existing order, adds localized explanatory subtitles, larger minimum row heights, relative padding, and a transient search over titles/subtitles. Search is case-insensitive, token-based and does not read or write personal preferences. Empty results and category counts are announced through a polite accessibility live region. Existing navigation, theme colors, settings keys and account checks are preserved. Added nine JVM assertions and one overlay regression. Port 064 source verification PASS (48271247131 / 48271258524); Android compile was in progress before this change. Rendered screenshots, accessibility/device testing and the new CI are pending.


## Port 066 — candidate verification and release boundaries

Manual debug workflow dispatch accepts an optional exact `expected_sha`; a ref mismatch stops before preparation. The actual checkout must equal GITHUB_SHA. The generated ephemeral signer's public DER certificate SHA-256 is captured independently before assembly. Before artifact upload, `verify_candidate.py` reruns aapt and apksigner, reconstructs the metadata from the actual APK with the expected commit/run/attempt, compares the full recorded metadata and SHA256SUMS record, checks the expected signer and rechecks archive layout. Five fixture tests cover acceptance and rejection of altered metadata, certificate, checksum and bytes. VERIFICATION.txt now records exact Port 065 evidence rather than the initial bootstrap result. No production key, release version, distribution, or install migration is introduced. Debug artifacts remain non-update-eligible; production signing/configured credentials, version progression and device acceptance remain separate gates. Port 066 CI and full candidate build pending.


## Port 067 — final acceptance gate

Port 066 source and Android library compile PASS. Compared all 40 desktop setting keys to the matrix (W4/P33/R3); added inventory regression and an acceptance checklist. An explicit [maku-acceptance] port-branch push runs full personal-test APK assembly and independent verification without configured credentials or artifact upload. Ordinary port pushes remain compile-only. This public repository's acceptance build is not a distributable release. Full build, device acceptance and production release remain separate pending gates. See ACCEPTANCE.md and VERIFICATION.txt.


## Port 075 — verified emulator startup

Port 073 full x86_64 debug candidate passed actual API 35 fresh installation, launch, foreground UI and 15-second process stability in run [48352726721](https://github.com/lolokeksu09/MakuGram-Android/actions/runs/48352726721). Port 074 passed 15 harness fixtures and boot-only preflight; these tests are now consolidated into the port branch. This does not certify authenticated features, physical ARM64 runtime, or a production update. No APK was published. See ACCEPTANCE.md and VERIFICATION.txt for exact revisions and digest.


## Encrypted ARM64 personal-test handoff (Port 076)

An explicit [maku-handset] push to the port branch builds and verifies the ARM64 personal-test APK, then uploads only an age-encrypted tar and its SHA-256 file, addressed to the repository owner's supported public SSH keys. A matching private SSH key is required locally; no private key is requested or uploaded. The test APK is ephemeral-debug signed, no configured Firebase, sample API, test accounts only. It is not a compatible update or a production release; never uninstall an existing app to force installation. Download the encrypted artifact from its verified run, check SHA256SUMS.txt, decrypt with age -d -i using the matching local private key, extract the tar, then check the inner SHA256SUMS.txt before installation in an isolated profile. No actual device acceptance yet.


Port 077: full ARM64 assembly and verification precede recipient preparation. If no compatible public SSH key exists, the APK build is still verified, but no artifact is uploaded; the CI summary explicitly records unavailable handoff. Other encryption failures remain errors.


Port 078 replaces account-key discovery with the single dedicated public Ed25519 recipient provided by the owner for APK delivery. Fingerprint: `SHA256:c7HDTiMCf+0XV4oXz7nLruZfdZvyKToKekicYWiTiQ4`. The private key remains on the phone. The recipient fingerprint is checked before encryption; no additional recipients or plaintext fallback. After a successful encrypted artifact upload, verify its outer checksum, decrypt locally with the matching key and verify the inner APK checksum. This is a debug personal-test build, not a compatible production update.


## Local owner configuration

The CI preview contains no owner's Telegram app data. For an isolated ARM64 build
without running emulators, use the tags `[ventry-arm64] [maku-preview]` on a push
to the port branch. Add `[ventry-ui17]` to check the settings on a single disconnected Android 17 emulator in parallel. This uses synthetic local accounts. The existing emulator and acceptance modes remain separate.
Check the artifact digest against the expected source revision. Use the preview matching the VentryGram package name and verify its version code exceeds the installed one. Use Python 3.11+
with `cryptography`, JDK 17, and Android build-tools 36.0.0 on PATH outside CI.
Keep all private files and output outside Git.

```sh
python3 scripts/owner_api.py "$PREVIEW_APK" "$OWNER_APK" --sha256 "$PREVIEW_SHA256" --keystore "$OWNER_P12"
```

The two local prompts accept the application's API ID and hash. Alternatively use
`--config` with a private JSON file containing `api_id` and `api_hash`. For migration,
`--previous` accepts only an owner-signed 3.0.2 APK with the old plaintext record.
Keep an independent private copy of your developer configuration for future builds.

The finalizer uses a new random AES-256-GCM key for each build. It authenticates
the package, version, version code and signing certificate with the configuration.
The key is compiled into a separate class in the signed base APK. This deters
casual archive inspection. Anyone able to analyze or control the client can
still recover its shared configuration. The signing key stays outside the APK.
The older 3.0.2 APK still exposes the values. Keep it private.

A saved on-device override takes priority and remains protected by Android Keystore.
On fresh installs the app uses the packaged settings before Telegram connections
are initialized. It does not duplicate the bundled pair in the local override.
This process does not configure Firebase or include login codes, passwords or sessions.
