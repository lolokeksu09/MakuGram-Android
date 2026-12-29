# Port 092 · Android adaptations of MakuGram Desktop 1.2.0

Based on [Desktop ddf5c6c](https://github.com/MarkAdderly/MakuGram/releases/tag/v1.2.0) and Android 7606ec2c479e52973bb7f6bee76ce30dfa925370. The historical inventories and device acceptance records remain scoped to their original revisions. No device acceptance, merge or release is implied by these additions.

## Where to look

- The MakuGram home screen has 17 searchable categories. The chat list overflow opens a tile picker and a customizable MakuGram panel. The grid shows loaded dialogs with badges, column settings, search and draggable pins. This preserves the native scrolling list. Choose favorites and optional shortcuts under Side menu. Quick switching uses the previous local account.
- Privacy includes PIN folders. They filter the main lists, regular search and notification paths locally. PIN folders do not encrypt Telegram data or restrict calls, direct links, every search surface or other clients. Do not rely on them for device access control.
- Select Live wallpapers from settings or chat overflow. Import an eligible downloaded item, MP4 or GIF. Crop, shade, apply, restore or share using the system chooser. Sharing sends the underlying file including possible audio. Quote images use the last ten loaded eligible messages and anonymous names.
- Search chats, posts and channels opens nine tools for photos, video, reactions, forwards/comments, inactive channels, keywords, empty dialogs, bots/deleted users and admin roles. Media similarity uses metadata. Scanning is foreground-only and limited to 5,000 results. Destructive actions require explicit selection and confirmation. A native request is not a server receipt.
- Recently read posts stores references and short previews locally when enabled. Up to 2,000 posts, retained for 24, 72 or 168 hours with pruning on access. Protected sources are skipped. The channel list is ranked by count. Clear history explicitly from settings.
- Message, formatting and chat menu choices are in Context menu. Direct reply appears for eligible group authors. Toggle the archive shortcut in Side menu and the admin log in Moderation. Profile includes estimated registration year and forward counts. Appearance separates unread reaction indicators from animation effects.
- Chat notifications optionally include a global 30-minute pause and copy of visible previews. Quick reply can be hidden. The Android system controls presentation. About includes optional daily release checks. Installation requires approval and a compatible newer APK from this repository with matching signer. No production key is included.
- Ghost mode filters normal client presence, activity, read and story requests. This does not guarantee invisibility. Other clients, sends, delayed requests and platform behavior may expose activity. Ephemeral and secret content keeps native read handling. Streamer mode broadens redaction but cannot anonymize arbitrary text or every UI.
- Expanded selection supports eligible individual files and media. Large forwards remain single-destination. Bulk own-message deletion rechecks up to 1,000 loaded messages and dispatches native batches of 100. Moderation is serial and caps unique candidates at 100. Album and search filtering retain Telegram's underlying lists and offsets.

## Test account checklist before distribution

1. Build from a clean pinned checkout. Run test.sh and all Python tests. Verify the signed package identity and upgrade from the previous test build with synthetic accounts.
2. Check both locales, day/night, TalkBack, rotation, folder boundaries, rapid switching, secret and protected content, stale callbacks and restored settings.
3. Compare presence, stories, audio and read state with a second test account. Inspect previews when locked and in streamer mode. Check album filtering and pagination after settings changes.
4. Test media crop, process recreation, repeated navigation, paused playback, low memory and a second-device share. Check history expiry and access revocation.
5. Exercise admin and cleanup only in disposable groups. Verify cancellation, user rights changes, partial failure and rate limits. Check a stale currency tap after edits and pause/resume.
6. Verify upgrade refusal for older, unrelated or differently signed packages. Never replace an unrelated installed app or test with production data.
