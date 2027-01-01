#!/usr/bin/env python3
import sys, pathlib, unittest
sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1] / 'scripts'))
from apply_overlay import patch_settings, ROW, SWITCH, PHONE, patch_profile, PROFILE_DECL, PROFILE_MENU, PROFILE_CLICK
class OverlayTest(unittest.TestCase):
    def fixture(self):
        # Exact anchors inspected from upstream, not the full source or a compile test.
        return '\n'.join([ROW, SWITCH, PHONE, '            sb.append(" • @").append(username);'])
    def test_hooks(self):
        result = patch_settings(self.fixture())
        self.assertIn('SettingCell.Factory.of(19001,', result)
        self.assertIn('R.drawable.ventry_glyph', result)
        self.assertIn('"VentryGram"', result)
        self.assertNotIn('MakuGram', result)
        self.assertIn('case 19001:', result)
        self.assertIn('getUserConfig().getClientUserId()', result)
        self.assertIn('presentSettingFragment(maku)', result)
        self.assertIn('VentrySettings.hidePhoneInSettings', result)
        self.assertIn('if (sb.length() > 0)', result)
        self.assertIn(ROW, result)
    def test_duplicate(self):
        with self.assertRaises(ValueError): patch_settings(self.fixture() + '\n' + ROW)
    def test_missing(self):
        with self.assertRaises(ValueError): patch_settings(self.fixture().replace(PHONE, ''))
    def test_reapply(self):
        with self.assertRaises(ValueError): patch_settings(patch_settings(self.fixture()))
    def test_id_collision(self):
        with self.assertRaises(ValueError): patch_settings(self.fixture() + '\ncase 19001:')
class ProfileOverlayTest(unittest.TestCase):
    def fixture(self):
        return '\n'.join([PROFILE_DECL, PROFILE_MENU, PROFILE_CLICK])
    def test_profile_hooks(self):
        result = patch_profile(self.fixture())
        self.assertIn('maku_copy_peer_id = 19002', result)
        self.assertIn('otherItem.addSubItem(maku_copy_peer_id', result)
        self.assertIn('AndroidUtilities.addToClipboard(Long.toString(peerId))', result)
        self.assertIn('userId > 0 ? userId : -chatId', result)
        self.assertIn(PROFILE_CLICK, result)
    def test_missing_anchor(self):
        with self.assertRaises(ValueError): patch_profile(self.fixture().replace(PROFILE_MENU, ''))
    def test_duplicate_anchor(self):
        with self.assertRaises(ValueError): patch_profile(self.fixture() + PROFILE_CLICK)
    def test_id_collision(self):
        with self.assertRaises(ValueError): patch_profile(self.fixture() + '19002')
    def test_reapply(self):
        with self.assertRaises(ValueError): patch_profile(patch_profile(self.fixture()))
class ClockOverlayTest(unittest.TestCase):
    def test_clock_hooks(self):
        from apply_overlay import patch_clock, CLOCK_EDITED, CLOCK_FINAL
        result = patch_clock(CLOCK_EDITED + '\n' + CLOCK_FINAL)
        self.assertEqual(result.count('VentrySettings.messageTime('), 2)
        self.assertIn('UserConfig.getInstance(current.currentAccount).getClientUserId()', result)
        self.assertIn('getString(R.string.EditedMessage)', result)
    def test_clock_anchor_rejection(self):
        from apply_overlay import patch_clock, CLOCK_EDITED, CLOCK_FINAL
        with self.assertRaises(ValueError):
            patch_clock(CLOCK_EDITED)
        with self.assertRaises(ValueError):
            patch_clock(CLOCK_EDITED + '\n' + CLOCK_EDITED + '\n' + CLOCK_FINAL)

class DesktopIconTest(unittest.TestCase):
    def test_exact_desktop_icons(self):
        import tempfile
        from apply_overlay import desktop_icons
        with tempfile.TemporaryDirectory() as tmp:
            icons = desktop_icons(pathlib.Path(tmp))
            self.assertEqual(len(icons), 10)
            self.assertTrue(all(path.name.startswith('maku_menu_') for path, _ in icons))

class CompactOverlayTest(unittest.TestCase):
    def test_exact_source_anchors(self):
        from apply_overlay import COMPACT_CELL_REPLACEMENTS, COMPACT_ADAPTER_REPLACEMENTS
        self.assertEqual(len(COMPACT_CELL_REPLACEMENTS), 12)
        self.assertEqual(len(COMPACT_ADAPTER_REPLACEMENTS), 5)
        self.assertTrue(any('cell.setMakuCompactRequested(makuCompactFor(itemInternals.get(i)))' in new for _, new in COMPACT_ADAPTER_REPLACEMENTS))
    def test_missing_and_duplicate_anchor(self):
        from apply_overlay import patch_compact
        with self.assertRaises(ValueError):
            patch_compact('other', [('old', 'new')])
        with self.assertRaises(ValueError):
            patch_compact('old old', [('old', 'new')])

class ReactionOverlayTest(unittest.TestCase):
    def test_account_guard_precedes_overlay_creation(self):
        from apply_overlay import patch_reaction_effects, REACTION_ANCHOR
        fixture = REACTION_ANCHOR + '\n        if (!animationEnabled) { return; }\n        ReactionsEffectOverlay reactionsEffectOverlay = new ReactionsEffectOverlay();'
        result = patch_reaction_effects(fixture)
        self.assertIn('UserConfig.getInstance(currentAccount).getClientUserId()', result)
        self.assertLess(result.index('VentrySettings.disableReactionAnimations('), result.index(REACTION_ANCHOR))
        self.assertTrue(result.endswith(fixture))
    def test_missing_duplicate_and_reapply(self):
        from apply_overlay import patch_reaction_effects, REACTION_ANCHOR
        for invalid in ('other', REACTION_ANCHOR + '\n' + REACTION_ANCHOR, patch_reaction_effects(REACTION_ANCHOR)):
            with self.assertRaises(ValueError):
                patch_reaction_effects(invalid)
    def test_preference_wiring(self):
        root = pathlib.Path(__file__).resolve().parents[1] / 'src/org/telegram/ventrygram'
        settings = (root / 'VentrySettings.java').read_text(encoding='utf-8')
        activity = (root / 'VentrySettingsActivity.java').read_text(encoding='utf-8')
        self.assertIn('userId > 0 && prefs(context, userId).getBoolean("disableReactionAnimations", false)', settings)
        self.assertIn('prefs.getBoolean("disableReactionAnimations", false)', activity)
        self.assertIn('persist(reactionEffects, "disableReactionAnimations")', activity)

class HiddenUserOverlayTest(unittest.TestCase):
    def test_profile_menu_declarations_are_java_lines(self):
        from apply_overlay import patch_profile, PROFILE_DECL, PROFILE_MENU, PROFILE_CLICK
        result = patch_profile("\n".join([PROFILE_DECL, PROFILE_MENU, PROFILE_CLICK]))
        self.assertIn("\n    private final static int maku_mask_user = 19004;\n    private final static int maku_full_hide_user = 19005;", result)
        self.assertIn("VentrySettings.toggleHiddenPeer(", result)
        self.assertIn("HiddenUsers.Mode.MASK", result)
        self.assertIn("HiddenUsers.Mode.FULL", result)
    def test_search_projection_uses_author_and_dialog(self):
        from apply_overlay import SEARCH_REPLACEMENTS
        replacement = next(new for old, new in SEARCH_REPLACEMENTS if "searchResultMessages.add(msg)" in old)
        self.assertIn("value.getDialogId()", replacement)
        self.assertIn("value.getFromChatId()", replacement)
        self.assertIn("makuSearchProjection.add", replacement)
        self.assertEqual(replacement.count("VentrySettings.matchesHiddenPeer("), 2)

class HiddenSurfaceOverlayTest(unittest.TestCase):
    def test_dialog_projection_keeps_source_and_maps_reorder_ids(self):
        from apply_overlay import patch_hidden_dialog_list, DIALOG_COUNT, CONTACTS, REORDER
        source = "\n".join([DIALOG_COUNT, CONTACTS, REORDER])
        result = patch_hidden_dialog_list(source)
        self.assertIn("array = new ArrayList<>(array);", result)
        self.assertIn("array.removeIf(", result)
        self.assertIn("onlineContacts.removeIf(", result)
        self.assertIn("dialogs.get(index).id == fromId", result)
        self.assertIn("dialogs.get(index).id == toId", result)
        self.assertIn("if (fromIndex < 0 || toIndex < 0) return;", result)
        with self.assertRaises(ValueError):
            patch_hidden_dialog_list(source + "\n" + DIALOG_COUNT)
    def test_notification_projection_and_first_message_consistency(self):
        from apply_overlay import patch_hidden_notifications, NOTIFICATION_START, NOTIFICATION_LOOP, NOTIFICATION_FIRST
        source = "\n".join([NOTIFICATION_START, NOTIFICATION_LOOP, NOTIFICATION_FIRST])
        result = patch_hidden_notifications(source)
        self.assertIn("new ArrayList<>(messageObjects)", result)
        self.assertIn("makuVisible.removeIf(", result)
        self.assertIn("countDownLatch.countDown()", result)
        self.assertIn("makuVisible.get(a)", result)
        self.assertIn("makuVisible.get(0)", result)
        self.assertNotIn("messageObjects.get(0)", result)
        with self.assertRaises(ValueError):
            patch_hidden_notifications(NOTIFICATION_START)
    def test_notification_security_exclusions(self):
        source = (pathlib.Path(__file__).resolve().parents[1] / "src/org/telegram/ventrygram/VentrySettings.java").read_text(encoding="utf-8")
        for guard in ("isOauthPush", "isFcmMessage()", "isStoryPush", "isReactionPush", "TLGen_MessageAction_messageActionEmpty", "777000L", "489000L", "489001L"):
            self.assertIn(guard, source)

class MaskSurfaceOverlayTest(unittest.TestCase):
    def test_dialog_masks_name_avatar_accessibility_without_user_mutation(self):
        from apply_overlay import MASK_DIALOG_REPLACEMENTS, patch_mask_surface
        result = patch_mask_surface("\n".join(old for old, _ in MASK_DIALOG_REPLACEMENTS), MASK_DIALOG_REPLACEMENTS)
        self.assertIn("nameString = org.telegram.ventrygram.VentrySettings.hiddenUserLabel()", result)
        self.assertIn("avatarDrawable.setHiddenUserPlaceholder()", result)
        self.assertIn("event.getText().clear()", result)
        self.assertNotIn("user.first_name =", result)
    def test_search_masks_name_status_avatar_and_accessibility(self):
        from apply_overlay import MASK_SEARCH_REPLACEMENTS, patch_mask_surface
        result = patch_mask_surface("\n".join(old for old, _ in MASK_SEARCH_REPLACEMENTS), MASK_SEARCH_REPLACEMENTS)
        self.assertIn("if (makuMasked) statusString = null;", result)
        self.assertIn("avatarDrawable.setHiddenUserPlaceholder()", result)
        self.assertIn("info.setContentDescription(org.telegram.ventrygram.VentrySettings.hiddenUserLabel())", result)
    def test_placeholder_and_anchor_rejection(self):
        from apply_overlay import MASK_AVATAR_REPLACEMENTS, patch_mask_surface
        old = MASK_AVATAR_REPLACEMENTS[0][0]
        self.assertIn("drawDeleted = true;", patch_mask_surface(old, MASK_AVATAR_REPLACEMENTS))
        with self.assertRaises(ValueError):
            patch_mask_surface(old + old, MASK_AVATAR_REPLACEMENTS)

class MaskContentOverlayTest(unittest.TestCase):
    def test_cover_is_local_and_resets_on_recycling(self):
        from apply_overlay import MASK_CONTENT_CHAT, patch_mask_surface
        result = patch_mask_surface("\n".join(old for old, _ in MASK_CONTENT_CHAT), MASK_CONTENT_CHAT)
        self.assertIn("m != makuRevealedMessage", result)
        self.assertIn("makuRevealedMessage = currentMessageObject;", result)
        self.assertIn("makuRevealedMessage = null;", result)
        self.assertIn("currentMessagesGroup == null", result)
        self.assertIn("!m.isSecretMedia()", result)
        self.assertNotIn("isSpoilersRevealed =", result)
        self.assertNotIn("isMediaSpoilersRevealed =", result)
    def test_cover_guards_render_and_accessibility(self):
        from apply_overlay import MASK_CONTENT_CHAT, patch_mask_surface
        result = patch_mask_surface("\n".join(old for old, _ in MASK_CONTENT_CHAT), MASK_CONTENT_CHAT)
        self.assertIn("makuDrawCover(canvas);", result)
        self.assertIn("if (!makuContentConcealed()) super.dispatchDraw(canvas);", result)
        self.assertIn("if (makuContentConcealed()) return null;", result)
        self.assertIn("makuCoverTouch(event)", result)
        self.assertIn("@Override\n    public boolean onTouchEvent(MotionEvent event) {", result)
        self.assertNotIn("@Override\n    private MessageObject makuRevealedMessage", result)
        self.assertIn("ViewConfiguration.getLongPressTimeout()", result)
    def test_preview_removes_thumbnail_and_accessibility_text(self):
        from apply_overlay import MASK_CONTENT_PREVIEW, patch_mask_surface
        result = patch_mask_surface("\n".join(old for old, _ in MASK_CONTENT_PREVIEW), MASK_CONTENT_PREVIEW)
        self.assertIn("thumbsCount = 0;", result)
        self.assertIn("messageNameString = null;", result)
        self.assertIn("hiddenContentLabel(false)", result)
        with self.assertRaises(ValueError):
            patch_mask_surface("", MASK_CONTENT_PREVIEW)

class FullHistoryOverlayTest(unittest.TestCase):
    def test_hidden_row_keeps_native_indices_and_binds_no_content(self):
        from apply_overlay import FULL_HISTORY_REPLACEMENTS, patch_mask_surface
        result = patch_mask_surface("\n".join(old for old, _ in FULL_HISTORY_REPLACEMENTS), FULL_HISTORY_REPLACEMENTS)
        self.assertIn("messages.get(position - messagesStartRow)", result)
        self.assertIn("MAKU_HIDDEN_HISTORY_ROW : ChatItemType.of(message).viewType()", result)
        self.assertLess(result.index("if (viewType == MAKU_HIDDEN_HISTORY_ROW)"),
                        result.index("ChatItemType.of(viewType)"))
        self.assertIn("message.contentType == ChatItemType.MESSAGE", result)
        self.assertIn("ChatCells.isMessageCell(holder.itemView)", result)
        self.assertEqual(result.count("if (holder.getItemViewType() == MAKU_HIDDEN_HISTORY_ROW) return;"), 2)
        self.assertIn("RecyclerView.LayoutParams.MATCH_PARENT, 1", result)
        self.assertIn("IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS", result)
        self.assertNotIn("messages.remove", result)
    def test_scope_keeps_grouped_and_special_modes_native(self):
        from apply_overlay import FULL_HISTORY_REPLACEMENTS, patch_mask_surface
        result = patch_mask_surface("\n".join(old for old, _ in FULL_HISTORY_REPLACEMENTS), FULL_HISTORY_REPLACEMENTS)
        for guard in ("chatMode == MODE_DEFAULT", "!isFrozen", "!isFiltered", "!inPreviewMode", "currentEncryptedChat == null", "message.getGroupId() == 0", "!message.isSecretMedia()"):
            self.assertIn(guard, result)
    def test_loaded_reply_suppresses_name_text_and_thumbnail(self):
        from apply_overlay import FULL_REPLY_REPLACEMENTS, patch_mask_surface
        result = patch_mask_surface(FULL_REPLY_REPLACEMENTS[0][0], FULL_REPLY_REPLACEMENTS)
        for guard in ("VentrySettings.hideReplyPreview(getContext(), currentAccount, messageObject)", "messageObject.replyMessageObject == null ? null", "replyNameLayout = null;", "replyTextLayout = null;", "needReplyImage = false;", "replySpoilers.clear();", "else if"):
            self.assertIn(guard, result)
        with self.assertRaises(ValueError):
            patch_mask_surface("", FULL_REPLY_REPLACEMENTS)

class MemberTypingOverlayTest(unittest.TestCase):
    def test_member_projection_remaps_clicks_and_sort(self):
        from apply_overlay import FULL_MEMBER_REPLACEMENTS, patch_mask_surface
        result = patch_mask_surface("\n".join(old for old, _ in FULL_MEMBER_REPLACEMENTS), FULL_MEMBER_REPLACEMENTS)
        self.assertIn("remap[i] = visibleChatParticipants.size();", result)
        self.assertIn("visibleSortedUsers.add(remap[raw]);", result)
        self.assertIn("if (visibleSortedUsers.size() != visibleChatParticipants.size()) visibleSortedUsers.clear();", result)
        self.assertEqual(result.count("rowCount += visibleChatParticipants.size();"), 2)
        self.assertEqual(result.count("makuInlineMemberAt(position);"), 3)
        self.assertIn("makuInlineMemberAt(newItemPosition)", result)
        self.assertNotIn("source.remove", result)

    def test_typing_uses_copy_and_preserves_threads(self):
        from apply_overlay import HIDDEN_TYPING_REPLACEMENTS, patch_mask_surface
        result = patch_mask_surface("\n".join(old for old, _ in HIDDEN_TYPING_REPLACEMENTS), HIDDEN_TYPING_REPLACEMENTS)
        self.assertIn("arr = new ArrayList<>(arr);", result)
        self.assertIn("pu.userId", result)
        self.assertIn("if (arr.isEmpty()) continue;", result)
        self.assertIn("newStrings.get(key)", result)
        self.assertIn("if (!isEncryptedChat", result)
        self.assertIn("hiddenUserLabel()", result)
        self.assertNotIn("printingUsers.remove", result)
        with self.assertRaises(ValueError):
            patch_mask_surface("", HIDDEN_TYPING_REPLACEMENTS)

class HiddenRefreshOverlayTest(unittest.TestCase):
    def test_return_from_settings_refreshes_changed_account_state(self):
        from apply_overlay import HIDDEN_CHAT_RESUME, HIDDEN_PROFILE_RESUME, patch_mask_surface
        for replacements, action in ((HIDDEN_CHAT_RESUME, "chatAdapter.notifyDataSetChanged(false)"), (HIDDEN_PROFILE_RESUME, "updateRowsIds()")):
            result = patch_mask_surface(replacements[0][0], replacements)
            self.assertIn("!next.sameAs(makuHiddenViewState)", result)
            self.assertIn("makuHiddenViewState = next;", result)
            self.assertIn(action, result)
            with self.assertRaises(ValueError):
                patch_mask_surface("", replacements)
    def test_mention_policy_is_used_by_chat_and_preview(self):
        from apply_overlay import MASK_CONTENT_CHAT, MASK_CONTENT_PREVIEW
        self.assertIn("shouldConcealMessage", "".join(new for old, new in MASK_CONTENT_CHAT))
        self.assertEqual("".join(new for old, new in MASK_CONTENT_PREVIEW).count("shouldConcealMessage"), 2)

class HiddenMediaSearchOverlayTest(unittest.TestCase):
    def test_media_projection_keeps_raw_inputs_and_native_cursor(self):
        from apply_overlay import MEDIA_SEARCH_START, MEDIA_SEARCH_END, MEDIA_SEARCH_REPLACEMENTS, MEDIA_SEARCH_RESUME, patch_hidden_media_search
        source = MEDIA_SEARCH_RESUME[0][0] + "\n" + MEDIA_SEARCH_START + "\n" + "\n".join(old for old, new in MEDIA_SEARCH_REPLACEMENTS) + "\n" + MEDIA_SEARCH_END
        result = patch_hidden_media_search(source)
        self.assertIn("makuRawGlobal = new ArrayList<>(messageObjects)", result)
        self.assertIn("makuRawLocal = new ArrayList<>(documents)", result)
        self.assertIn("HiddenUsers.project(makuRawLocal, show)", result)
        self.assertIn("HiddenUsers.project(makuRawGlobal, show)", result)
        self.assertIn("makuRawLocal.clear()", result)
        self.assertIn("!next.sameAs(makuMediaState) || spam != makuMediaSpam", result)
        self.assertIn("VentrySettings.hideSearchSpam(makuMediaSpam, account, message)", result)
        self.assertIn("makuMediaSpam = org.telegram.ventrygram.VentrySettings.searchFilter(mContext, owner)", result)
        self.assertEqual(result.count(".makuRefreshMediaSearch();"), 3)
        self.assertNotIn("sharedMediaData[currentType].messages.remove", result)
        with self.assertRaises(ValueError):
            patch_hidden_media_search(source + MEDIA_SEARCH_START)

    def test_standalone_media_and_external_draw_paths(self):
        from apply_overlay import MASK_CONTENT_CHAT, MASK_EXTERNAL_DRAW, patch_mask_surface
        mask = "".join(new for old, new in MASK_CONTENT_CHAT)
        for name in ("VIDEO", "GIF", "FILE", "VOICE", "MUSIC", "ROUND_VIDEO", "STICKER", "ANIMATED_STICKER", "EMOJIS"):
            self.assertIn("MessageObject.TYPE_" + name, mask)
        self.assertIn("currentMessagesGroup == null", mask)
        self.assertIn("!m.isSecretMedia()", mask)
        result = patch_mask_surface("\n".join(old for old, new in MASK_EXTERNAL_DRAW), MASK_EXTERNAL_DRAW)
        self.assertEqual(result.count("if (makuContentConcealed()) return;"), len(MASK_EXTERNAL_DRAW))

class PeerAndGalleryOverlayTest(unittest.TestCase):
    def test_peer_filter_preserves_parallel_name_indices(self):
        from apply_overlay import FULL_PEER_SEARCH, patch_mask_surface
        result = patch_mask_surface("\n".join(old for old, new in FULL_PEER_SEARCH), FULL_PEER_SEARCH)
        self.assertIn("DIALOGS_TYPE_DEFAULT && needMessagesSearch == 1", result)
        self.assertIn("isFullyHiddenUser", result)
        self.assertIn("result.remove(i);\n                    names.remove(i);", result)
        self.assertIn("DIALOGS_TYPE_START_ATTACH_BOT", result)
    def test_gallery_mask_precedes_native_sensitive_check(self):
        from apply_overlay import GALLERY_GRID_REPLACEMENTS, GALLERY_CELL_REPLACEMENTS, patch_mask_surface
        grid = patch_mask_surface("\n".join(old for old, new in GALLERY_GRID_REPLACEMENTS), GALLERY_GRID_REPLACEMENTS)
        self.assertIn("if (cell.makuConsumeGalleryClick()) return;\n                    if (messageObject != null && messageObject.isSensitive())", grid)
        self.assertIn("cell.setMakuGalleryEnabled(true);", grid)
        self.assertIn("cell.makuGalleryCovered()) return false;", grid)
        cell = patch_mask_surface("\n".join(old for old, new in GALLERY_CELL_REPLACEMENTS), GALLERY_CELL_REPLACEMENTS)
        self.assertIn("if (mode == 2) return true;", cell)
        self.assertIn("if (currentMessageObject != messageObject) makuGalleryRevealed = null;", cell)
        self.assertIn("style == STYLE_CACHE", cell)
        self.assertIn("if (makuGalleryCovered())", cell)
        self.assertNotIn("isMediaSpoilersRevealed =", cell)
        with self.assertRaises(ValueError):
            patch_mask_surface("", GALLERY_CELL_REPLACEMENTS)

class GalleryViewerOverlayTest(unittest.TestCase):
    def test_selected_index_and_native_sensitive_guard(self):
        from apply_overlay import GALLERY_VIEWER_REPLACEMENTS, GALLERY_VIEWER_ENTRY, patch_mask_surface
        result = patch_mask_surface("\n".join(old for old, new in GALLERY_VIEWER_REPLACEMENTS), GALLERY_VIEWER_REPLACEMENTS)
        self.assertIn("HiddenUsers.projectSelected(messages, index", result)
        self.assertIn("!msg.isHiddenSensitive()", result)
        self.assertIn("index = projection.selectedIndex;", result)
        self.assertIn("galleryConcealment(parentActivity, selected.currentAccount, selected) == 2", result)
        self.assertIn("makuNextGalleryProjection = false;", result)
        self.assertIn("makuGalleryProjection = makuNextGalleryProjection;", result)
        self.assertIn("totalImagesCount = imagesArr.size();", result)
        self.assertIn("NotificationCenter.mediaCountDidLoad || id == NotificationCenter.mediaDidLoad", result)
        self.assertIn("endReached[0] = endReached[1] = true;", result)
        self.assertIn("openMakuGallery(", patch_mask_surface(GALLERY_VIEWER_ENTRY[0][0], GALLERY_VIEWER_ENTRY))
        with self.assertRaises(ValueError):
            patch_mask_surface("", GALLERY_VIEWER_REPLACEMENTS)

class HiddenContinuityTest(unittest.TestCase):
    def test_dialog_resume_after_unread_overlay(self):
        from apply_overlay import UNREAD_DIALOGS_REPLACEMENTS, HIDDEN_DIALOGS_LIVE, patch_mask_surface
        resume = [pair for pair in UNREAD_DIALOGS_REPLACEMENTS if "public void onResume()" in pair[0]]
        source = "    @Override\n" + resume[0][0]
        result = patch_mask_surface(source, resume + HIDDEN_DIALOGS_LIVE[:1])
        for token in ("makuHiddenWatch.start(", "updateMakuUnreadButton();", "listViewTick();", "super.onResume();"):
            self.assertEqual(1, result.count(token))


    def test_member_recycling_and_search(self):
        from apply_overlay import MEMBER_SCREEN, MEMBER_CELL
        screen = "\n".join(new for _, new in MEMBER_SCREEN)
        cell = "\n".join(new for _, new in MEMBER_CELL)
        for token in ("type == TYPE_USERS", "selectType == SELECT_TYPE_MEMBERS",
                      "searchListViewAdapter.notifyDataSetChanged()", "makuBindMember(userCell, object",
                      "makuBindMember(userCell, peerObject", "isFullyHiddenUser", "isMaskedUser"):
            self.assertIn(token, screen)
        for token in ("makuHiddenMode = 0", "setData(null, null, null, false)",
                      "makuHiddenMode == 2", "setMeasuredDimension", "dispatchDraw", "IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS"):
            self.assertIn(token, cell)
        self.assertNotIn("participants.remove", screen)

    def test_media_and_lifecycle(self):
        from apply_overlay import MASK_CONTENT_CHAT, HIDDEN_VIEWER_LIVE, HIDDEN_DIALOGS_LIVE
        body = MASK_CONTENT_CHAT[0][1]
        self.assertIn("documentAlbumConcealment", body)
        self.assertIn("!currentMessagesGroup.isDocuments", body)
        for replacements in (HIDDEN_VIEWER_LIVE, HIDDEN_DIALOGS_LIVE):
            source = "\n".join(new for _, new in replacements)
            self.assertIn("makuHiddenWatch.start", source)
            self.assertIn("makuHiddenWatch.stop", source)
        self.assertIn("closePhoto(false, false)", HIDDEN_VIEWER_LIVE[0][1])


class AlbumCoverOverlayTest(unittest.TestCase):
    def test_grouped_cover_preserves_native_geometry_and_full_is_not_revealable(self):
        from apply_overlay import MASK_CONTENT_CHAT, patch_mask_surface
        result = patch_mask_surface("\n".join(old for old, new in MASK_CONTENT_CHAT), MASK_CONTENT_CHAT)
        self.assertIn("currentMessagesGroup.isDocuments", result)
        self.assertIn("currentPosition == null", result)
        self.assertIn("mode == 2 || (mode == 1 && m != makuRevealedMessage)", result)
        self.assertIn("photoImage.getImageWidth() - offset", result)
        self.assertIn("if (makuAlbumMode() == 2) return true;", result)
        self.assertIn("if (makuAlbumMode() == 2) return false;", result)
        self.assertIn("if (makuAlbumMode() == 2) return;", result)
        self.assertNotIn("currentMessagesGroup.messages.remove", result)
    def test_parent_click_and_deferred_draw_guards(self):
        from apply_overlay import ALBUM_DRAW_REPLACEMENTS, ALBUM_PARENT_REPLACEMENTS, patch_mask_surface
        draw = patch_mask_surface("\n".join(old for old, new in ALBUM_DRAW_REPLACEMENTS), ALBUM_DRAW_REPLACEMENTS)
        self.assertEqual(draw.count("if (makuContentConcealed()) return;"), len(ALBUM_DRAW_REPLACEMENTS))
        parent = patch_mask_surface("\n".join(old for old, new in ALBUM_PARENT_REPLACEMENTS), ALBUM_PARENT_REPLACEMENTS)
        self.assertEqual(parent.count(".makuIsCovered()) return"), 4)
        with self.assertRaises(ValueError):
            patch_mask_surface("", ALBUM_PARENT_REPLACEMENTS)

class ChatViewerOverlayTest(unittest.TestCase):
    def test_chat_viewer_opt_in_and_stream_cleanup(self):
        from apply_overlay import CHAT_VIEWER_ENTRY, patch_mask_surface
        result = patch_mask_surface("\n".join(old for old, new in CHAT_VIEWER_ENTRY), CHAT_VIEWER_ENTRY)
        for guard in ("chatMode == MODE_DEFAULT", "currentEncryptedChat == null", "!isFiltered()", "!inPreviewMode", "!isReport()", "ordinaryViewerMedia(message)", "concealment == 2", "cell.makuIsCovered()", "if (!opened && startStream) getFileLoader().cancelLoadFile"):
            self.assertIn(guard, result)
        self.assertIn("openMakuChatHistory(message, messages, ChatActivity.this", result)
    def test_snapshot_keeps_selected_and_avoids_protected_neighbors(self):
        from apply_overlay import CHAT_VIEWER_SESSION, patch_mask_surface
        result = patch_mask_surface(CHAT_VIEWER_SESSION[0][0], CHAT_VIEWER_SESSION)
        for guard in ("candidate.currentAccount != selected.currentAccount", "candidate.getDialogId() != selected.getDialogId()", "candidate.isHiddenSensitive()", "candidate.messageOwner.noforwards", "snapshot.add(selected)", "galleryConcealment(parentActivity, candidate.currentAccount, candidate) != 0", "makuNextGalleryProjection = false;", "chatActivity, dialogId, mergeDialogId, topicId"):
            self.assertIn(guard, result)
        self.assertNotIn("history.remove", result)
        with self.assertRaises(ValueError):
            patch_mask_surface("", CHAT_VIEWER_SESSION)

class HiddenManagerLifecycleSourceTest(unittest.TestCase):
    def test_account_scoped_observation_and_cleanup(self):
        source = (pathlib.Path(__file__).resolve().parents[1] / "src/org/telegram/ventrygram/VentrySettingsActivity.java").read_text(encoding="utf-8")
        for marker in ("account != getCurrentAccount()", "observedHiddenPrefs.registerOnSharedPreferenceChangeListener(hiddenPrefsListener)",
                       "observedHiddenPrefs.unregisterOnSharedPreferenceChangeListener(hiddenPrefsListener)",
                       "observedHiddenCenter = getNotificationCenter()", "hiddenRefreshHandler.removeCallbacks(pendingHiddenRefresh)",
                       "if (observedHiddenPrefs != null && !hiddenRefreshScheduled)",
                       "if (accountValid() && !syncingHiddenToggle && !VentrySettings.streamerMode(context, userId))"):
            self.assertIn(marker, source)
        for event in ("updateInterfaces", "userInfoDidLoad"):
            self.assertIn("addObserver(hiddenPeerObserver, NotificationCenter." + event + ")", source)
            self.assertIn("removeObserver(hiddenPeerObserver, NotificationCenter." + event + ")", source)
        for lifecycle in ("onPause", "clearViews", "onFragmentDestroy"):
            self.assertIn("public void " + lifecycle + "() {\n        stopHiddenObservation();", source)

class HistoryFilterOverlayTest(unittest.TestCase):
    def test_history_policy_and_block_refresh(self):
        from apply_overlay import FULL_HISTORY_REPLACEMENTS, HIDDEN_CHAT_RESUME, HISTORY_BLOCK_REFRESH, patch_mask_surface
        replacements = FULL_HISTORY_REPLACEMENTS + HIDDEN_CHAT_RESUME + HISTORY_BLOCK_REFRESH
        patched = patch_mask_surface("\n".join(old for old, _ in replacements), replacements)
        self.assertIn("VentrySettings.hideOrdinaryHistoryMessage(mContext, currentAccount, currentChat != null, message)", patched)
        self.assertIn("message.getGroupId() == 0", patched)
        self.assertIn("!isReport()", patched)
        self.assertIn("nextHistory.equals(makuHistoryFilterState)", patched)
        self.assertIn("VentrySettings.hideMessagesFromBlocked(getContext(), getUserConfig().getClientUserId())", patched)
        self.assertIn("if (currentUser != null && !UserObject.isReplyUser(currentUser))", patched)

class UnreadButtonOverlayTest(unittest.TestCase):
    def test_controller_reuses_native_unread_projection(self):
        from apply_overlay import UNREAD_CONTROLLER_REPLACEMENTS, patch_mask_surface
        result = patch_mask_surface("\n".join(old for old, _ in UNREAD_CONTROLLER_REPLACEMENTS), UNREAD_CONTROLLER_REPLACEMENTS)
        self.assertIn("return makuUnreadOnly || (dialogFilters.size() > 1", result)
        self.assertIn("if (unreadOnlyFilterIds.remove(0)) saveUnreadOnlyFilters();", result)
        self.assertIn("makuUnreadOnly = false;\n        keptReadDialogs.clear();", result)
        self.assertIn("NotificationCenter.dialogFiltersUnreadOnlyChanged, 0", result)
        self.assertIn("boolean hadTemporary = filter.id == 0 && makuUnreadOnly;", result)

    def test_button_scope_and_native_refresh(self):
        from apply_overlay import UNREAD_DIALOGS_REPLACEMENTS, patch_mask_surface
        result = patch_mask_surface("\n".join(old for old, _ in UNREAD_DIALOGS_REPLACEMENTS), UNREAD_DIALOGS_REPLACEMENTS)
        self.assertIn("initialDialogsType == DIALOGS_TYPE_DEFAULT && !onlySelect && folderId == 0 && communityId == 0", result)
        self.assertIn("getMessagesController().toggleMakuUnreadOnly()", result)
        self.assertIn("getMessagesController().clearMakuUnreadOnly()", result)
        self.assertIn("!searching && !searchIsShowed", result)
        self.assertIn("getMessagesController().isMakuUnreadOnly()", result)
        with self.assertRaises(ValueError):
            patch_mask_surface(result, UNREAD_DIALOGS_REPLACEMENTS)

class ProfileDetailsOverlayTest(unittest.TestCase):
    def test_profile_details_and_refresh_lifecycle(self):
        from apply_overlay import PROFILE_DETAILS_REPLACEMENTS, patch_mask_surface
        result = patch_mask_surface("\n".join(old for old, _ in PROFILE_DETAILS_REPLACEMENTS), PROFILE_DETAILS_REPLACEMENTS)
        self.assertIn("makuPeerIdRow = -1;", result)
        self.assertIn("put(19008, makuPeerIdRow, sparseIntArray)", result)
        self.assertIn("AndroidUtilities.addToClipboard(Long.toString(makuPeerId()))", result)
        self.assertIn("makuProfileResumed && fullyVisible", result)
        self.assertIn("makuSubscriberPolicy.delay(owner, chatId, now, latest)", result)
        self.assertIn("android.os.SystemClock.elapsedRealtime()", result)
        self.assertIn("getMessagesController().loadFullChat(chatId, classGuid, true)", result)
        self.assertGreaterEqual(result.count("makuStopSubscriberRefresh();"), 3)
        self.assertIn("AndroidUtilities.cancelRunOnUIThread(makuSubscriberRefresh)", result)
        with self.assertRaises(ValueError):
            patch_mask_surface(result, PROFILE_DETAILS_REPLACEMENTS)

    def test_stories_bar_scope(self):
        from apply_overlay import STORIES_BAR_REPLACEMENTS, patch_mask_surface
        result = patch_mask_surface("\n".join(old for old, _ in STORIES_BAR_REPLACEMENTS), STORIES_BAR_REPLACEMENTS)
        self.assertIn("VentrySettings.disableStories(", result)
        self.assertIn("onlySelfStories = false;\n            newVisibility = false;", result)
        self.assertIn("final boolean newVisibility;", result)
        self.assertIn("} else if (communityId != 0) {", result)
        self.assertNotIn("boolean newVisibility;\n        if (communityId != 0)", result)
        self.assertIn("updateStoriesVisibility(false)", result)
        with self.assertRaises(ValueError):
            patch_mask_surface(result, STORIES_BAR_REPLACEMENTS)

class MediaSettingsOverlayTest(unittest.TestCase):
    def test_viewer_native_subtitle_and_mouse_only_volume(self):
        from apply_overlay import MEDIA_VIEWER_REPLACEMENTS, patch_mask_surface
        result = patch_mask_surface("\n".join(old for old, _ in MEDIA_VIEWER_REPLACEMENTS), MEDIA_VIEWER_REPLACEMENTS)
        self.assertIn("VentrySettings.mediaResolutionSubtitle(parentActivity, currentAccount, newMessageObject, subtitle)", result)
        self.assertIn("actionBarContainer.setSubtitle(subtitle, animated);", result)
        self.assertIn("event.isFromSource(android.view.InputDevice.SOURCE_MOUSE)", result)
        self.assertIn("event.getActionMasked() == MotionEvent.ACTION_SCROLL", result)
        self.assertIn("android.media.AudioManager.STREAM_MUSIC", result)
        self.assertIn("return super.dispatchGenericMotionEvent(event)", result)

    def test_hd_default_preserves_explicit_quality(self):
        from apply_overlay import MEDIA_ATTACH_REPLACEMENTS, patch_mask_surface
        result = patch_mask_surface("\n".join(old for old, _ in MEDIA_ATTACH_REPLACEMENTS), MEDIA_ATTACH_REPLACEMENTS)
        self.assertIn("entry.highQuality != null || entry.isVideo || entry.editedInfo != null", result)
        self.assertIn("entry.isCropped || entry.isPainted || entry.isFiltered || entry.isLivePhoto", result)
        self.assertIn("parentAlert.baseFragment.getCurrentAccount() != parentAlert.currentAccount", result)
        self.assertIn("makuApplyDefaultPhotoQuality(object);\n            object.highQuality = object.isHighQuality();", result)
        self.assertIn("makuApplyDefaultPhotoQuality(entry);\n            selectedPhotos.put(entry.imageId, entry);", result)

class MediaSendPreviewOverlayTest(unittest.TestCase):
    def test_caption_lines_preserve_compact_and_special_modes(self):
        from apply_overlay import MEDIA_SEND_ALERT_REPLACEMENTS, patch_mask_surface
        result = patch_mask_surface("\n".join(old for old, _ in MEDIA_SEND_ALERT_REPLACEMENTS), MEDIA_SEND_ALERT_REPLACEMENTS)
        self.assertIn("avatarPicker != 0", result)
        self.assertIn("baseFragment.getCurrentAccount() != currentAccount", result)
        self.assertIn("Math.max(getImeInsetBottom(), keyboardMetrics.listObstruction)", result)
        self.assertIn("Math.max(getSafeInsetBottom(), Math.max(getImeInsetBottom(), keyboardMetrics.listObstruction))", result)
        self.assertIn("currentAttachLayout.getOwnEmojiSearchPadding()", result)
        self.assertIn("MediaSendLayoutPolicy.availableHeight(", result)
        self.assertIn("MediaSendLayoutPolicy.captionLines(", result)
        self.assertIn("media && makuExpandMediaSendDialog(), height < width", result)
        self.assertIn("commentTextView.setMaxLines(lines)", result)
        self.assertIn("topCommentTextView.setMaxLines(lines)", result)

    def test_expanded_preview_is_bounded(self):
        from apply_overlay import MEDIA_SEND_PREVIEW_REPLACEMENTS, patch_mask_surface
        result = patch_mask_surface("\n".join(old for old, _ in MEDIA_SEND_PREVIEW_REPLACEMENTS), MEDIA_SEND_PREVIEW_REPLACEMENTS)
        self.assertIn("Math.min(availableHeight, parentAlert.makuMediaAvailableHeight(parentAlert.getWindowHeight()))", result)
        self.assertIn("MediaSendLayoutPolicy.previewPadding(", result)
        self.assertIn("parentAlert.isLandscapeSheet()", result)
        self.assertIn("paddingTop = 0;", result)

    def test_preview_hd_default_before_native_quality_control(self):
        from apply_overlay import MEDIA_LOCAL_VIEWER_REPLACEMENTS, patch_mask_surface
        fixture = "\n".join(old for old, _ in MEDIA_LOCAL_VIEWER_REPLACEMENTS)
        result = patch_mask_surface(fixture, MEDIA_LOCAL_VIEWER_REPLACEMENTS)
        for marker in ('sendPhotoType == 0 && !isDocumentsPicker && !sendPhotoTypeIsGif',
                       '!sendPhotoTypeIsPollMedia && !sendPhotoTypeIsPollMediaEdit',
                       'currentEditMode == EDIT_MODE_NONE', 'parentChatActivity.getCurrentAccount() == currentAccount',
                       'parentChatActivity.getChatMode() == ChatActivity.MODE_DEFAULT',
                       'photoEntry.highQuality == null', '!photoEntry.isVideo && !photoEntry.isLivePhoto()',
                       'photoEntry.editedInfo == null', '!photoEntry.isCropped && !photoEntry.isPainted && !photoEntry.isFiltered',
                       'UserConfig.getInstance(currentAccount).getClientUserId()'):
            self.assertIn(marker, result)
        self.assertEqual(result.count('photoEntry.highQuality = true;'), 1)
        self.assertLess(result.index('photoEntry.highQuality = true;'), result.index('highQuality = photoEntry.isHighQuality();'))
        self.assertNotIn('SharedConfig.photoHighQualityDefault', result)
        for bad in (fixture + "\n" + MEDIA_LOCAL_VIEWER_REPLACEMENTS[0][0], result):
            with self.assertRaises(ValueError):
                patch_mask_surface(bad, MEDIA_LOCAL_VIEWER_REPLACEMENTS)

    def test_local_resolution_does_not_replace_native_subtitle_unconditionally(self):
        from apply_overlay import MEDIA_LOCAL_VIEWER_REPLACEMENTS, patch_mask_surface
        result = patch_mask_surface("\n".join(old for old, _ in MEDIA_LOCAL_VIEWER_REPLACEMENTS), MEDIA_LOCAL_VIEWER_REPLACEMENTS)
        self.assertIn("sendPhotoType == 0 && !isDocumentsPicker", result)
        self.assertIn("parentChatActivity.getCurrentAccount() == currentAccount", result)
        self.assertIn("VentrySettings.localMediaResolutionSubtitle", result)
        self.assertIn("!sendPhotoTypeIsPollMedia && !sendPhotoTypeIsPollMediaEdit", result)
        self.assertIn("currentEditMode == EDIT_MODE_NONE && object instanceof MediaController.PhotoEntry", result)
        self.assertIn('actionBarContainer.setSubtitle(customSub != null ? customSub : "");', result)

class FullscreenMediaSelectionOverlayTest(unittest.TestCase):
    def test_selection_reuses_native_chat_mode_and_checks_permissions(self):
        from apply_overlay import MEDIA_SELECTION_CHAT_REPLACEMENTS, patch_mask_surface
        result = patch_mask_surface("\n".join(old for old, _ in MEDIA_SELECTION_CHAT_REPLACEMENTS), MEDIA_SELECTION_CHAT_REPLACEMENTS)
        self.assertIn("provider != photoViewerProvider", result)
        self.assertIn("message.getDialogId() != dialog_id", result)
        self.assertIn("messagesDict[0].get(message.getId())", result)
        self.assertIn("isPeerNoForwards() || message.messageOwner.noforwards || !message.canForwardMessage()", result)
        self.assertIn("loaded.messageOwner.noforwards || !loaded.canForwardMessage()", result)
        self.assertIn("loaded.isEphemeral() || loaded.isHiddenSensitive()", result)
        self.assertIn("galleryConcealment(getContext(), currentAccount, loaded) != 0", result)
        self.assertIn("hideOrdinaryHistoryMessage(getContext(), currentAccount, currentChat != null, loaded)", result)
        self.assertIn("count >= 100", result)
        self.assertIn("makuBeginMessageSelection(message, listView)", result)
        self.assertIn("makuBeginMessageSelection(loaded, false)", result)
        self.assertIn("addToSelectedMessages(loaded, false)", result)
        self.assertEqual(result.count("actionMode.setItemVisibility(delete, View.VISIBLE);"), 1)

    def test_viewer_does_not_send_or_select_during_transition(self):
        from apply_overlay import MEDIA_SELECTION_VIEWER_REPLACEMENTS, patch_mask_surface
        result = patch_mask_surface("\n".join(old for old, _ in MEDIA_SELECTION_VIEWER_REPLACEMENTS), MEDIA_SELECTION_VIEWER_REPLACEMENTS)
        self.assertIn("currentIndex != switchingToIndex", result)
        self.assertIn("parentChatActivity.makuToggleViewerSelection(currentMessageObject, placeProvider", result)
        self.assertIn("menuItem.setSubItemShown(maku_gallery_select, state == 0)", result)
        self.assertIn("menuItem.setSubItemShown(maku_gallery_deselect, state == 1)", result)
        self.assertIn("makuUpdateViewerSelectionMenu(null)", result)
        self.assertNotIn("SendMessagesHelper.getInstance", result)

    def test_batch_forward_uses_native_share_and_fresh_media_only_selection(self):
        from apply_overlay import MEDIA_SELECTION_CHAT_REPLACEMENTS, MEDIA_SELECTION_VIEWER_REPLACEMENTS, patch_mask_surface
        chat = patch_mask_surface("\n".join(old for old, _ in MEDIA_SELECTION_CHAT_REPLACEMENTS), MEDIA_SELECTION_CHAT_REPLACEMENTS)
        viewer = patch_mask_surface("\n".join(old for old, _ in MEDIA_SELECTION_VIEWER_REPLACEMENTS), MEDIA_SELECTION_VIEWER_REPLACEMENTS)
        method = chat.split("public ArrayList<MessageObject> makuViewerForwardSelection(", 1)[1].split("public boolean makuToggleViewerSelection(", 1)[0]
        for marker in ("makuViewerSelectionState(current, provider) != 1", "selectedMessagesIds[1].size() != 0",
                       "isPeerNoForwards() || hasSelectedNoforwardsMessage()", "count < 2 || count > 100",
                       "makuSelectableViewerMedia(selected, provider)", "loaded.deleted", "selected != loaded",
                       "group.isDocuments", "group.messages.size() > 10", "selectedMessagesIds[0].get(member.getId()) != member",
                       "selectedMessagesIds[0].keyAt(i) != loaded.getId()", "result.add(loaded)"):
            self.assertIn(marker, method)
        self.assertNotIn("selectedMessagesIds[0].clear()", method)
        self.assertIn("if (batch != null) showShareAlert(batch);", viewer)
        self.assertIn("currentIndex != switchingToIndex", viewer)
        self.assertIn("state == 1", viewer)
        self.assertIn("parentChatActivity.makuViewerForwardSelection(currentMessageObject, placeProvider)", viewer)
        self.assertNotIn("SendMessagesHelper.getInstance", viewer)

class ForwardWithoutAuthorOverlayTest(unittest.TestCase):
    def test_explicit_action_and_native_permissions(self):
        from apply_overlay import FORWARD_WITHOUT_AUTHOR_REPLACEMENTS, patch_mask_surface
        fixture = "\n".join(old for old, _ in FORWARD_WITHOUT_AUTHOR_REPLACEMENTS)
        result = patch_mask_surface(fixture, FORWARD_WITHOUT_AUTHOR_REPLACEMENTS)
        for guard in ("group == null", "currentEncryptedChat == null",
                      "message.currentAccount == currentAccount", "message.getDialogId() == dialog_id",
                      "!message.messageOwner.noforwards", "!isPeerNoForwards()", "message.canForwardMessage()",
                      "!message.isEphemeral()", "!message.isHiddenSensitive()", "message.getGroupId() != 0",
                      "forwardingMessage != expected", "DialogObject.isEncryptedDialog(key.dialogId)",
                      "fragment.setDelegate(this)", "getMessagesController().isFrozen()"):
            self.assertIn(guard, result)
        self.assertIn("options.add(OPTION_MAKU_FORWARD_NO_AUTHOR)", result)
        for marker in ("getGroup(groupId) != group", "group.isDocuments", "group.messages.size() > 10",
                       "messagesDict[0].get(message.getId()) == message", "selectedMessagesIds[0].get(member.getId()) != member",
                       "count < 2 || count > 100", "expectedBatch.equals(fresh)",
                       "expectedOwner != getUserConfig().getClientUserId()",
                       "expectedBatch.size() > 1 && !makuBatchDraftDestination",
                       "makuOpenSelectedForward(true)", "makuOpenSelectedForward(false)",
                       "comment == null && notify && scheduleDate == 0 && repeat == 0"):
            self.assertIn(marker, result)
        self.assertIn("sendMessage(fmessages, did, makuWithoutAuthor, false,", result)
        self.assertIn("messagePreviewParams.hideCaption = false;", result)
        self.assertIn("finally {\n            makuForwardWithoutAuthorDraft = false;", result)
        self.assertNotIn("MessageObject.TYPE_ARTICLE", result)
        with self.assertRaises(ValueError):
            patch_mask_surface(fixture.replace(FORWARD_WITHOUT_AUTHOR_REPLACEMENTS[0][0], ""), FORWARD_WITHOUT_AUTHOR_REPLACEMENTS)

class ExpandedSelectionOverlayTest(unittest.TestCase):
    def test_limit_and_native_operation_guards(self):
        from apply_overlay import EXPANDED_SELECTION_REPLACEMENTS, patch_mask_surface
        fixture = "\n".join(old for old, _ in EXPANDED_SELECTION_REPLACEMENTS)
        result = patch_mask_surface(fixture, EXPANDED_SELECTION_REPLACEMENTS)
        for guard in ("MAKU_NATIVE_SELECTION_LIMIT = 100;", "MAKU_EXPANDED_SELECTION_LIMIT = 1000;",
                      "makuSelectedCount() >= makuSelectionLimit(messageObject)",
                      "count >= makuSelectionLimit(loaded)", "selectedMessagesIds[1].size() != 0",
                      "message.currentAccount == currentAccount", "message.getDialogId() == dialog_id",
                      "!message.messageOwner.noforwards", "message.canForwardMessage()",
                      "message.getGroupId() == 0", "!message.isEphemeral()", "!message.isHiddenSensitive()",
                      "dids.size() != 1", "DialogObject.isEncryptedDialog(dids.get(0).dialogId)",
                      "id != -1 && id != forward", "deleteItem.setVisibility(View.GONE)",
                      "actionsButtonsLayout.showReplyButton(false, true)",
                      "selectionReactionsOverlay.setSelectedMessages(new ArrayList<>())",
                      "finalSelectedObject == null && makuLargeSelection()"):
            self.assertIn(guard, result)
        self.assertIn("return makuEligibleExpandedMessage(candidate) && makuExpandedSelectionValid()", result)
        self.assertNotIn("sendMessage(", result)
        with self.assertRaises(ValueError):
            patch_mask_surface(fixture.replace(EXPANDED_SELECTION_REPLACEMENTS[0][0], ""), EXPANDED_SELECTION_REPLACEMENTS)

class CurrencyOverlayTest(unittest.TestCase):
    def test_local_menu_guards(self):
        from apply_overlay import CURRENCY_REPLACEMENTS, patch_mask_surface
        result = patch_mask_surface("\n".join(old for old, _ in CURRENCY_REPLACEMENTS), CURRENCY_REPLACEMENTS)
        for guard in ("currentEncryptedChat != null", "message.messageOwner.noforwards", "isPeerNoForwards()",
                      "message.isHiddenSensitive()", "VentrySettings.isFullyHiddenIncomingMessage",
                      "VentrySettings.shouldConcealMessage", "VentrySettings.hideOrdinaryHistoryMessage",
                      "VentrySettings.visibleCurrencyAmounts(message)", "getUserConfig().getClientUserId() == owner",
                      "options.add(OPTION_MAKU_CURRENCY)"):
            self.assertIn(guard, result)
        self.assertNotIn("sendMessage(", result)

class CurrencyPresentationOverlayTest(unittest.TestCase):
    def test_native_cell_and_message_layout_contract(self):
        from apply_overlay import CURRENCY_CELL_REPLACEMENTS, CURRENCY_MESSAGE_REPLACEMENTS, patch_mask_surface
        for replacements, guards in (
                (CURRENCY_CELL_REPLACEMENTS, ("delegate != null", "groupedMessages == null",
                    "setMakuCurrencyLinksEnabled", "currencyLayoutChanged")),
                (CURRENCY_MESSAGE_REPLACEMENTS, ("layoutCreated = false", "CurrencyInlineSpan.strip",
                    "!noforwards", "!textLinksHidden", "!translated", "CurrencyInlineSpan.decorate"))):
            fixture = "\n".join(old for old, _ in replacements)
            result = patch_mask_surface(fixture, replacements)
            for guard in guards:
                self.assertIn(guard, result)
            with self.assertRaises(ValueError):
                patch_mask_surface(fixture.replace(replacements[0][0], ""), replacements)

    def test_currency_dialog_follows_loaded_message_and_fragment(self):
        from apply_overlay import CURRENCY_REPLACEMENTS, CHANNEL_HEADER_REFRESH_REPLACEMENTS
        chat = "\n".join(new for _, new in CURRENCY_REPLACEMENTS)
        for guard in ("messagesDict[0].get(sourceId) == message", "message.getId() == sourceId",
                      "dialog_id == sourceDialog", "currentAccount == sourceAccount",
                      "!message.deleted", "span.matches(messageObject", "dialogs.isOpen()"):
            self.assertIn(guard, chat)
        for method in ("onPause", "onFragmentDestroy"):
            body, = [new for _, new in CHANNEL_HEADER_REFRESH_REPLACEMENTS if "void " + method + "()" in new]
            self.assertIn("makuDismissCurrency();", body)

    def test_currency_source_replacement_and_deletion(self):
        from apply_overlay import CURRENCY_REPLACEMENTS
        chat = "\n".join(new for _, new in CURRENCY_REPLACEMENTS)
        self.assertIn("new org.telegram.ventrygram.CurrencySource(message)", chat)
        self.assertIn("source.matches(message)", chat)
        self.assertIn("makuCurrencyDialogs == dialogs", chat)
        self.assertIn("loadIndex == 0 && makuCurrencyDialogs != null && makuCurrencyMessageId == mid", chat)
        self.assertLess(chat.index("message.messageOwner == null"), chat.index("message.getDialogId()"))
        self.assertIn("!makuCurrencyAmounts(message).isEmpty()", chat)
        self.assertIn("!currencyMenuSource.matches(selectedObject)", chat)
        self.assertIn("scrimPopupWindowItems != makuPopupItems", chat)
        source = (pathlib.Path(__file__).resolve().parents[1] /
                  "src/org/telegram/ventrygram/CurrencySource.java").read_text()
        self.assertIn("Objects.equals(original, current.messageOwner.message)", source)
        self.assertIn("current.messageOwner.edit_date == revision", source)

    def test_inline_click_revalidates_current_message(self):
        from apply_overlay import CURRENCY_REPLACEMENTS, patch_mask_surface
        result = patch_mask_surface("\n".join(old for old, _ in CURRENCY_REPLACEMENTS), CURRENCY_REPLACEMENTS)
        for guard in ("CurrencyInlineSpan", "containsAmount(makuCurrencyAmounts(message), amount)",
                      "source.matches(message)",
                      "cell.getMessageObject() == messageObject", "message.translated",
                      "message.messageOwner.noforwards", "VentrySettings.saveCurrencyTargets"):
            self.assertIn(guard, result)
        self.assertNotIn("sendMessage(", result)


class AuthorSearchOverlayTest(unittest.TestCase):
    def test_native_author_search_uses_actual_sender(self):
        from apply_overlay import AUTHOR_SEARCH_REPLACEMENTS, patch_mask_surface
        fixture = "\n".join(old for old, _ in AUTHOR_SEARCH_REPLACEMENTS)
        result = patch_mask_surface(fixture, AUTHOR_SEARCH_REPLACEMENTS)
        for guard in ("currentChat == null", "currentEncryptedChat != null",
                      "ChatObject.isMonoForum(currentChat)", "ChatObject.isForum(currentChat)",
                      "message.currentAccount != currentAccount", "message.getDialogId() != dialog_id",
                      "!message.isFromUser()", "message.messageOwner.from_id.user_id",
                      "VentrySettings.activeHiddenUsers", "VentrySettings.shouldConcealMessage",
                      "VentrySettings.hideOrdinaryHistoryMessage", "user.id == author",
                      "options.add(OPTION_MAKU_SEARCH_AUTHOR)", "openSearchWithUser(author)"):
            self.assertIn(guard, result)
        self.assertNotIn("fwd_from", result)
        self.assertNotIn("sendRequest(", result)
        with self.assertRaises(ValueError):
            patch_mask_surface(fixture.replace(AUTHOR_SEARCH_REPLACEMENTS[0][0], ""), AUTHOR_SEARCH_REPLACEMENTS)

class MassRequestsOverlayTest(unittest.TestCase):
    def test_explicit_bulk_confirmation_and_admin_rights(self):
        from apply_overlay import REQUEST_ACTIVITY_REPLACEMENTS, REQUEST_DELEGATE_REPLACEMENTS, REQUEST_CONTROLLER_REPLACEMENTS, patch_mask_surface
        def apply(edits):
            return patch_mask_surface("\n".join(old for old, _ in edits), edits)
        a, d, c = map(apply, (REQUEST_ACTIVITY_REPLACEMENTS, REQUEST_DELEGATE_REPLACEMENTS, REQUEST_CONTROLLER_REPLACEMENTS))
        self.assertIn("delegate.makuConfirmAllRequests(id == MAKU_ACCEPT_ALL)", a)
        for guard in ("chat.admin_rights.invite_users", "ChatObject.canAddUsers(chat)", "!ChatObject.isNotInChat(chat)",
                      "!mc.isFrozen()", "!isSearchExpanded", "makuFreshRequests", "makuIndividualPending == 0",
                      "makuBulkBusy = true", "owner != org.telegram.messenger.UserConfig.getInstance(currentAccount).getClientUserId()",
                      "setPositiveButton(action, (d, w) -> makuApplyAllRequests(owner, approve))",
                      "TLMethod_messages_hideAllChatJoinRequests", "req.approved = approve", "req.peer = peer",
                      "response instanceof TLGen_Updates", "controller.makuInvalidateRequests(chatId)", "mc.processUpdates"):
            self.assertIn(guard, d)
        self.assertIn("firstImportersCache.remove(chatId)", c)
        self.assertNotIn("deleteParticipantFromChat", d)
        with self.assertRaises(ValueError):
            patch_mask_surface("", REQUEST_DELEGATE_REPLACEMENTS)

class BanModerationOverlayTest(unittest.TestCase):
    def test_explicit_native_moderation_entry_points(self):
        from apply_overlay import BAN_AUTHORS_REPLACEMENTS, BAN_APPLICANT_REPLACEMENTS, patch_mask_surface
        def apply(edits):
            return patch_mask_surface("\n".join(old for old, _ in edits), edits)
        a, b = map(apply, (BAN_AUTHORS_REPLACEMENTS, BAN_APPLICANT_REPLACEMENTS))
        for guard in ("selectedMessagesIds[1].size() != 0", "makuLargeSelection()", "message.messageOwner.from_id.user_id",
                      "VentryModeration.MAX_AUTHORS", "seen.add(id)", "ids.equals(current)", "VentryModeration.confirm"):
            self.assertIn(guard, a)
        for guard in ("makuApplicantPresent(id)", "makuFreshRequests", "makuIndividualPending == 0",
                      "makuQuickBanAllowed()", "Collections.singletonList(user)", "makuBulkBusy || makuQuickBanBusy"):
            self.assertIn(guard, b)
        self.assertNotIn("deleteMessages(", a + b)

class NewbieBadgeOverlayTest(unittest.TestCase):
    def test_native_name_hook_and_width_guard(self):
        from apply_overlay import NEWBIE_NAME_ANCHOR, patch_newbie_badge
        result = patch_newbie_badge(NEWBIE_NAME_ANCHOR)
        for token in ('!viaBot', '!viaGuestBot', 'adminString == null', 'currentPosition == null',
                      'VentrySettings.newbieBadgeLabel', 'remaining >= dp(24)', 'TextUtils.concat'):
            self.assertIn(token, result)
        self.assertEqual(result.count(NEWBIE_NAME_ANCHOR), 1)
        for bad in ('', NEWBIE_NAME_ANCHOR + '\n' + NEWBIE_NAME_ANCHOR, result):
            with self.assertRaises(ValueError):
                patch_newbie_badge(bad)

    def test_membership_and_account_scope(self):
        root = pathlib.Path(__file__).resolve().parents[1] / 'src/org/telegram/ventrygram'
        settings = (root / 'VentrySettings.java').read_text(encoding='utf-8')
        activity = (root / 'VentrySettingsActivity.java').read_text(encoding='utf-8')
        policy = settings.split('public static String newbieBadgeLabel(', 1)[1].split('public static boolean massBanSelectedMessages', 1)[0]
        for token in ('message.currentAccount != account', 'user.id != message.getFromChatId()',
                      'shouldConcealMessage', 'isFullyHiddenIncomingMessage', 'getChatFull(chat.id)',
                      'TL_channelParticipant', 'TL_chatParticipant', 'member.date', 'NewbiePeriod.isNewbie'):
            self.assertIn(token, policy)
        self.assertNotIn('sendRequest', policy)
        self.assertIn('getBoolean("showNewbieBadge", false)', settings)
        self.assertIn('getInt("newbiePeriodDays", NewbiePeriod.DEFAULT_DAYS)', settings)
        self.assertIn('putInt("newbiePeriodDays", days)', activity)
        self.assertIn('if (!NewbiePeriod.valid(days))', activity)

class MediaFitOverlayTest(unittest.TestCase):
    def test_draw_and_blur_anchors_and_scopes(self):
        from apply_overlay import MEDIA_FIT_REPLACEMENTS, patch_media_fit
        fixture = '\n\n'.join(old for old, _, count in MEDIA_FIT_REPLACEMENTS for _ in range(count))
        result = patch_media_fit(fixture)
        self.assertIn('!imagesArrLocals.isEmpty()', result)
        self.assertIn('pageBlocksAdapter != null', result)
        self.assertIn('switchingToMode != -1', result)
        self.assertIn('!isCurrentVideo && !drawTextureView', result)
        self.assertIn('currentIndex + 1', result)
        self.assertIn('currentIndex - 1', result)
        self.assertIn('VentrySettings.photoFitScale', result)
        self.assertEqual(result.count('if (!isCurrentVideo && !drawTextureView)'), 4)
        for bad in ('', fixture + '\n' + MEDIA_FIT_REPLACEMENTS[0][0], result):
            with self.assertRaises(ValueError):
                patch_media_fit(bad)

    def test_preference_wiring(self):
        root = pathlib.Path(__file__).resolve().parents[1] / 'src/org/telegram/ventrygram'
        settings = (root / 'VentrySettings.java').read_text(encoding='utf-8')
        activity = (root / 'VentrySettingsActivity.java').read_text(encoding='utf-8')
        self.assertIn('getBoolean("alwaysZoomMediaToScreen", true)', settings)
        self.assertIn('persist(mediaFit, "alwaysZoomMediaToScreen")', activity)
        self.assertIn('message.currentAccount != account', settings)
        self.assertIn('MediaFitPolicy.cap(nativeFit, bitmapWidth, bitmapHeight, w, h)', settings)

class MediaGeometrySourceTest(unittest.TestCase):
    def test_resolution_and_fit_share_non_placeholder_photo_dimensions(self):
        source = (pathlib.Path(__file__).resolve().parents[1] / 'src/org/telegram/ventrygram/VentrySettings.java').read_text(encoding='utf-8')
        helper = source.split('private static org.telegram.tgnet.TLRPC.PhotoSize largestDisplayPhotoSize(', 1)[1].split('public static boolean videoVolumeWheel(', 1)[0]
        for marker in ('photo == null || photo.sizes == null', 'TL_photoSizeEmpty',
                       'TL_photoStrippedSize', 'TL_photoPathSize', 'MediaFitPolicy.preferDimensions('):
            self.assertIn(marker, helper)
        self.assertEqual(source.count('largestDisplayPhotoSize(message.getPhoto())'), 2)
        self.assertIn('if (size == null) return nativeFit;', source)
        self.assertIn('if (w <= 0 || h <= 0) return nativeSubtitle;', source)
        self.assertIn('TL_documentAttributeVideo', source)

class OwnPeriodDeleteOverlayTest(unittest.TestCase):
    def test_scope_and_confirmation_precede_single_native_delete(self):
        from apply_overlay import OWN_PERIOD_DELETE_REPLACEMENTS, patch_own_period_delete
        fixture = '\n\n'.join(old for old, _ in OWN_PERIOD_DELETE_REPLACEMENTS)
        result = patch_own_period_delete(fixture)
        for token in ('currentChat.megagroup', '!ChatObject.isForum(currentChat)', '!isThreadChat()',
                      'owner == getUserConfig().getClientUserId()', 'dialog == dialog_id',
                      'message.isFromUser()', 'message.isOutOwner()', 'message.getGroupId() == 0',
                      'messagesDict[0].get(id)', 'current.canDeleteMessage(false, latest)',
                      'MAX_MESSAGES', 'setPositiveButton', 'new ArrayList<>(ids)'):
            self.assertIn(token, result)
        self.assertEqual(result.count('getMessagesController().deleteMessages('), 1)
        self.assertLess(result.index('setPositiveButton(LocaleController.getString(R.string.Delete)'), result.index('getMessagesController().deleteMessages('))
        self.assertNotIn('deleteDialog(', result)
        for bad in ('', fixture + '\n' + OWN_PERIOD_DELETE_REPLACEMENTS[0][0], result):
            with self.assertRaises(ValueError):
                patch_own_period_delete(bad)

    def test_default_off_and_persistence(self):
        root = pathlib.Path(__file__).resolve().parents[1] / 'src/org/telegram/ventrygram'
        settings = (root / 'VentrySettings.java').read_text(encoding='utf-8')
        activity = (root / 'VentrySettingsActivity.java').read_text(encoding='utf-8')
        self.assertIn('getBoolean("quickMassDeleteMyMessages", false)', settings)
        self.assertIn('persist(periodDelete, "quickMassDeleteMyMessages")', activity)

class GhostTypingOverlayTest(unittest.TestCase):
    def test_only_optional_plain_typing_is_suppressed(self):
        from apply_overlay import GHOST_TYPING_ANCHOR, patch_ghost_typing
        tail = '\n        LongSparseArray<LongSparseArray<Boolean>> dialogs = sendingTypings[action];'
        fixture = GHOST_TYPING_ANCHOR + tail
        result = patch_ghost_typing(fixture)
        self.assertIn('action == 0 && !DialogObject.isEncryptedDialog(dialogId)', result)
        self.assertIn('getUserConfig().getClientUserId()', result)
        self.assertLess(result.index('VentrySettings.hideTypingStatus('), result.index('sendingTypings[action]'))
        self.assertTrue(result.endswith(tail))
        for bad in ('', fixture + GHOST_TYPING_ANCHOR, result):
            with self.assertRaises(ValueError):
                patch_ghost_typing(bad)

    def test_native_privacy_actions_and_local_preference(self):
        root = pathlib.Path(__file__).resolve().parents[1] / 'src/org/telegram/ventrygram'
        settings = (root / 'VentrySettings.java').read_text(encoding='utf-8')
        activity = (root / 'VentrySettingsActivity.java').read_text(encoding='utf-8')
        self.assertIn('getBoolean("hideTypingStatus", false)', settings)
        self.assertIn('putBoolean("hideTypingStatus", hideTyping.isChecked())', activity)
        section = activity.split('case GHOST:', 1)[1].split('case STREAMER:', 1)[0]
        self.assertIn('PrivacyControlActivity', section)
        self.assertIn('PRIVACY_RULES_TYPE_LASTSEEN', section)
        self.assertIn('nativePrivacy.setCurrentAccount(getCurrentAccount())', section)
        self.assertIn('StealthModeAlert.TYPE_FROM_DIALOGS', section)
        self.assertEqual(section.count('UserConfig.selectedAccount != getCurrentAccount()'), 2)
        self.assertNotIn('sendRequest(', section)
        self.assertNotIn('putBoolean("ghostMode"', section)

class StreamerSurfaceOverlayTest(unittest.TestCase):
    def test_exact_anchors_and_no_reapply(self):
        from apply_overlay import (STREAMER_DIALOG_REPLACEMENTS, STREAMER_SEARCH_REPLACEMENTS,
                                   STREAMER_MESSAGE_REPLACEMENTS, STREAMER_HISTORY_REPLACEMENTS,
                                   STREAMER_PROFILE_REPLACEMENTS, patch_streamer_surface)
        for replacements in (STREAMER_DIALOG_REPLACEMENTS, STREAMER_SEARCH_REPLACEMENTS,
                             STREAMER_MESSAGE_REPLACEMENTS, STREAMER_HISTORY_REPLACEMENTS,
                             STREAMER_PROFILE_REPLACEMENTS):
            fixture = '\n\n'.join(old for old, _, count in replacements for _ in range(count))
            result = patch_streamer_surface(fixture, replacements)
            self.assertNotEqual(fixture, result)
            for bad in ('', fixture + '\n' + replacements[0][0], result):
                with self.assertRaises(ValueError):
                    patch_streamer_surface(bad, replacements)

    def test_avatar_draw_branches_and_account_policy(self):
        from apply_overlay import (STREAMER_DIALOG_REPLACEMENTS, STREAMER_SEARCH_REPLACEMENTS,
                                   STREAMER_MESSAGE_REPLACEMENTS, STREAMER_HISTORY_REPLACEMENTS,
                                   STREAMER_PROFILE_REPLACEMENTS)
        for replacements in (STREAMER_DIALOG_REPLACEMENTS, STREAMER_SEARCH_REPLACEMENTS):
            self.assertIn('StreamerAvatar.draw(canvas, currentAccount', replacements[0][1])
            self.assertIn('} else if (', replacements[0][1])
        for replacements in (STREAMER_MESSAGE_REPLACEMENTS, STREAMER_HISTORY_REPLACEMENTS):
            self.assertIn('if (!org.telegram.ventrygram.StreamerAvatar.draw(', replacements[0][1])
        profile = '\n'.join(new for _, new, _ in STREAMER_PROFILE_REPLACEMENTS)
        self.assertIn('PhoneHidden', profile)
        self.assertIn('getUserConfig().getClientUserId())) return true;', profile)
        root = pathlib.Path(__file__).resolve().parents[1] / 'src/org/telegram/ventrygram'
        source = (root / 'StreamerAvatar.java').read_text(encoding='utf-8')
        self.assertIn('UserConfig.getInstance(account).getClientUserId()', source)
        self.assertIn('0xff77838e', source)
        self.assertIn('canvas.drawOval', source)
        self.assertNotIn('receiver.draw(', source)
        self.assertNotIn('getBitmap(', source)
        settings = (root / 'VentrySettings.java').read_text(encoding='utf-8')
        self.assertIn('StreamerPreferences.enabled(prefs(context, owner))', settings)
        self.assertIn('StreamerPreferences.storiesHidden(prefs(context, owner))', settings)

class StreamerPhonebookTest(unittest.TestCase):
    def test_checked_sources_and_ambiguous_anchors(self):
        from apply_overlay import STREAMER_CONTACT_FILES, patch_streamer_surface
        workflow = (pathlib.Path(__file__).resolve().parents[1] / ".github/workflows/verify.yml").read_text()
        for path, digest, rules in STREAMER_CONTACT_FILES:
            self.assertIn("/org/telegram/" + path, workflow)
            self.assertRegex(digest, r"^[a-f0-9]{40}$")
            for old, new, count in rules:
                source = "\n".join([old] * count)
                result = patch_streamer_surface(source, [(old, new, count)])
                self.assertEqual(result, "\n".join([new] * count))
                with self.assertRaises(ValueError):
                    patch_streamer_surface(source + "\n" + old, [(old, new, count)])

    def test_projection_and_late_results(self):
        from apply_overlay import STREAMER_PHONEBOOK, STREAMER_CONTACT_SEARCH
        phonebook = "\n".join(new for _, new, _ in STREAMER_PHONEBOOK)
        self.assertIn("VentrySettings.visiblePhonebook", phonebook)
        self.assertIn("View.VISIBLE : View.INVISIBLE", phonebook)
        search = "\n".join(new for _, new, _ in STREAMER_CONTACT_SEARCH)
        for token in ("makuPhoneResults()", "makuLocalContacts()", "streamerGlobalRow", "allowPhoneNumbers && !",
                      "allUnregistredContacts = null", "? new ArrayList<>() : unregistredContacts"):
            self.assertIn(token, search)
        self.assertNotIn("phoneBookContacts.clear()", phonebook + search)

    def test_sms_invite_and_permission_callbacks(self):
        from apply_overlay import (STREAMER_CONTACT_ACTIONS, STREAMER_SMS_DIALOG,
                                   STREAMER_INVITE_ACTIONS, STREAMER_CONTACT_ATTACHMENT)
        for group in (STREAMER_CONTACT_ACTIONS, STREAMER_SMS_DIALOG):
            sms = next(new for _, new, _ in group if "Uri.fromParts" in new)
            self.assertLess(sms.index("blockPhonebookAction"), sms.index("Uri.fromParts"))
        for _, body, _ in STREAMER_INVITE_ACTIONS:
            self.assertIn("blockPhonebookAction", body)
        self.assertEqual(2, len(STREAMER_CONTACT_ATTACHMENT))
        for _, body in STREAMER_CONTACT_ATTACHMENT:
            self.assertIn("blockPhonebookAction", body)

class StreamerReceiptTest(unittest.TestCase):
    def test_receipt_surface_anchors_and_sparse_checkout(self):
        from apply_overlay import STREAMER_RECEIPT_FILES, STREAMER_READER_ACTIONS, patch_mask_surface
        workflow = (pathlib.Path(__file__).resolve().parents[1] / ".github/workflows/verify.yml").read_text()
        for path, digest, rules in STREAMER_RECEIPT_FILES:
            self.assertIn("/org/telegram/" + path, workflow)
            self.assertRegex(digest, r"^[a-f0-9]{40}$")
            source = "\n".join(old for old, _ in rules)
            result = patch_mask_surface(source, rules)
            self.assertIn("org.telegram.ventrygram.", result)
            with self.assertRaises(ValueError):
                patch_mask_surface(source + source, rules)
        for _, body in STREAMER_READER_ACTIONS:
            self.assertIn("streamerForAccount(getContext(), currentAccount)) return;", body)

    def test_counts_only_and_reaction_identity(self):
        from apply_overlay import STREAMER_READERS, STREAMER_REACTION_ROWS, STREAMER_REACTION_ACTIONS
        readers = "\n".join(new for _, new in STREAMER_READERS)
        for token in ("!makuPrivate && users.size()", "!makuPrivate && i < users.size()", "!makuPrivate && peerIds.size()"):
            self.assertIn(token, readers)
        rows = "\n".join(new for _, new in STREAMER_REACTION_ROWS)
        self.assertEqual(2, rows.count("StreamerIdentity.label("))
        self.assertIn("setRightDrawable(makuPrivate ? null", rows)
        self.assertLess(rows.index("StreamerIdentity.bind"), rows.index("if (u == null)"))
        for _, action in STREAMER_REACTION_ACTIONS:
            self.assertIn("!org.telegram.ventrygram.VentrySettings.streamerForAccount", action)

    def test_stack_uses_owner_for_both_draw_paths(self):
        from apply_overlay import STREAMER_AVATAR_STACK
        stack = "\n".join(new for _, new in STREAMER_AVATAR_STACK)
        self.assertEqual(2, stack.count("StreamerAvatar.draw(canvas, states[a].makuAccount, imageReceiver)"))
        self.assertIn("animatingStates[index].makuAccount = account", stack)
        self.assertIn("animated = false", stack)
        self.assertNotIn("selectedAccount", stack)

class StreamerAccountsTest(unittest.TestCase):
    def test_masked_bind_clears_identity_and_preserves_selection(self):
        from apply_overlay import STREAMER_ACCOUNT_SETTINGS, STREAMER_ACCOUNT_PICKER, patch_mask_surface
        for rules in [STREAMER_ACCOUNT_SETTINGS, STREAMER_ACCOUNT_PICKER]:
            source = "\n".join(old for old, _ in rules)
            patched = patch_mask_surface(source, rules)
            self.assertIn("accountAlias(account)", patched)
            self.assertIn("maskAccount(", patched)
            self.assertIn("INVISIBLE", patched)
            self.assertIn("VISIBLE", patched)
            with self.assertRaises(ValueError):
                patch_mask_surface(source + source, rules)
        settings = "\n".join(new for _, new in STREAMER_ACCOUNT_SETTINGS)
        for token in ('subtitleView.setText("")', 'counterView.setVisibility(View.GONE)',
                      'textView.setLeftDrawable(null)', 'textView.setRightDrawable(null)',
                      'VALIDATE_PHONE_NUMBER', 'setInfo();'):
            self.assertIn(token, settings)
        picker = "\n".join(new for _, new in STREAMER_ACCOUNT_PICKER)
        self.assertIn("check && account == UserConfig.selectedAccount", picker)

class StreamerViewsOverlayTest(unittest.TestCase):
    def test_scoped_view_anchors_and_no_reapply(self):
        from apply_overlay import (STREAMER_HEADER_V2, STREAMER_USER_V2, STREAMER_MANAGE_V2,
                                   STREAMER_GROUP_V2, STREAMER_SETTINGS_V2, STREAMER_PROFILE_V2,
                                   patch_streamer_views)
        for replacements in (STREAMER_HEADER_V2, STREAMER_USER_V2, STREAMER_MANAGE_V2,
                             STREAMER_GROUP_V2, STREAMER_SETTINGS_V2, STREAMER_PROFILE_V2):
            fixture = '\n\n'.join(old for old, _ in replacements)
            result = patch_streamer_views(fixture, replacements)
            self.assertIn('StreamerAvatar.drawView(', result)
            self.assertIn('return;', result)
            for bad in ('', fixture + '\n' + replacements[0][0], result):
                with self.assertRaises(ValueError):
                    patch_streamer_views(bad, replacements)

    def test_scope_and_gallery_fallback(self):
        from apply_overlay import (STREAMER_HEADER_V2, STREAMER_USER_V2, STREAMER_MANAGE_V2,
                                   STREAMER_GROUP_V2, STREAMER_SETTINGS_V2, STREAMER_PROFILE_V2)
        self.assertIn('baseFragment.getCurrentAccount()', STREAMER_HEADER_V2[0][1])
        for replacements in (STREAMER_USER_V2, STREAMER_MANAGE_V2, STREAMER_GROUP_V2):
            self.assertIn('currentObject instanceof TLGen_User || currentObject instanceof TLGen_Chat', replacements[0][1])
            self.assertIn('canvas, currentAccount', replacements[0][1])
        self.assertIn('SettingsActivity.this.getCurrentAccount()', STREAMER_SETTINGS_V2[0][1])
        self.assertIn('StreamerAvatar.drawGallery(', STREAMER_PROFILE_V2[1][1])
        self.assertIn('super.draw(canvas);', STREAMER_PROFILE_V2[1][1])
        root = pathlib.Path(__file__).resolve().parents[1] / 'src/org/telegram/ventrygram'
        source = (root / 'StreamerAvatar.java').read_text(encoding='utf-8')
        self.assertIn('canvas.drawRect(0, 0, width, height, PAINT.get())', source)
        self.assertIn('if (!enabled(account)) return false;', source)

class StreamerNotificationOverlayTest(unittest.TestCase):
    def test_generic_notification_before_native_publication(self):
        from apply_overlay import STREAMER_NOTIFICATION_REPLACEMENTS, patch_streamer_notifications
        fixture = '\n\n'.join(old for old, _ in STREAMER_NOTIFICATION_REPLACEMENTS)
        result = patch_streamer_notifications(fixture)
        self.assertIn('VentrySettings.maskAccount(ApplicationLoader.applicationContext, UserConfig.selectedAccount, currentAccount)', result)
        self.assertIn('makuPostStreamerNotification(mainNotification, isSilent);\n            return;', result)
        self.assertLess(result.index('makuPostStreamerNotification(mainNotification, isSilent);'), result.index('if (Build.VERSION.SDK_INT <= 19)'))
        for bad in ('', fixture + '\n' + STREAMER_NOTIFICATION_REPLACEMENTS[0][0], result):
            with self.assertRaises(ValueError):
                patch_streamer_notifications(bad)

    def test_fresh_payload_cancels_old_notifications(self):
        from apply_overlay import STREAMER_NOTIFICATION_REPLACEMENTS
        method = STREAMER_NOTIFICATION_REPLACEMENTS[1][1]
        for token in ('notificationManager.cancel(wearNotificationsIds.valueAt(i))',
                      'notificationManager.cancel(notificationId)', 'wearNotificationsIds.clear()',
                      'new NotificationCompat.Builder(', '.setContentTitle(title)', '.setContentText(text)',
                      '.setLocalOnly(true)', '.setVisibility(NotificationCompat.VISIBILITY_SECRET)',
                      'redacted.setChannelId(original.getChannelId())',
                      'notificationManager.notify(notificationId, redacted.build())'):
            self.assertIn(token, method)
        self.assertLess(method.index('notificationManager.cancel(notificationId)'), method.index('notificationManager.notify('))
        for forbidden in ('original.extras', '.setLargeIcon(', '.addPerson(', '.setStyle(', '.setShortcutId(',
                          '.addAction(', '.extend(', '.setTicker(', '.setSubText(', 'pushMessages.clear()',
                          'resetNotificationSound(', 'oauth_url'):
            self.assertNotIn(forbidden, method)
        root = pathlib.Path(__file__).resolve().parents[1]
        activity = (root / 'src/org/telegram/ventrygram/VentrySettingsActivity.java').read_text(encoding='utf-8')
        self.assertIn('if (changed) getNotificationsController().showNotifications();', activity)
        self.assertIn('notification_patched = patch_streamer_notifications(patch_hidden_notifications(', 
                      (root / 'scripts/apply_overlay.py').read_text(encoding='utf-8'))

class HiddenManagerActionsTest(unittest.TestCase):
    def test_local_sort_and_guarded_context_actions(self):
        root = pathlib.Path(__file__).resolve().parents[1] / 'src/org/telegram/ventrygram'
        activity = (root / 'VentrySettingsActivity.java').read_text(encoding='utf-8')
        settings = (root / 'VentrySettings.java').read_text(encoding='utf-8')
        self.assertIn('list.sortedKeys(search.getText().toString(), sort[0]', activity)
        self.assertIn('page[0] = 0;', activity)
        self.assertIn('AndroidUtilities.addToClipboard(key)', activity)
        self.assertIn('removeHiddenUserIfUnchanged(context, userId, mode, key, addedAt)', activity)
        self.assertIn('private boolean hiddenCardAvailable(', activity)
        self.assertIn('current.longValue() == addedAt', activity)
        self.assertIn('key.equals("streamerMode")', activity)
        self.assertIn('if (!accountValid() || VentrySettings.streamerMode(context, userId))', activity)
        self.assertIn('HiddenUsers next = old.removeIfUnchanged(key, expectedAddedAt);', settings)
        self.assertIn('if (next == old) return false;', settings)
        self.assertIn('public static synchronized boolean removeHiddenUserIfUnchanged(', settings)

class HiddenUsernameLookupSourceTest(unittest.TestCase):
    def test_explicit_scoped_lookup_and_cancellation(self):
        source = (pathlib.Path(__file__).resolve().parents[1] / 'src/org/telegram/ventrygram/VentrySettingsActivity.java').read_text(encoding='utf-8')
        method = source.split('private void resolveHiddenUsername(', 1)[1].split('private org.telegram.tlgen.TLGen_User cachedHiddenUser(', 1)[0]
        for marker in ('isPaused() || observedHiddenPrefs == null || hiddenLookup != null',
                       '!key.startsWith("@")', 'hiddenCardAvailable(context, mode, key, addedAt)',
                       'request.username = key.substring(1)', 'if (hiddenLookup != lookup) return;',
                       'result.peer instanceof org.telegram.tlgen.TLGen_Peer_peerUser',
                       'candidate.id == result.peer.user_id && candidate.id != userId',
                       'hiddenUsernameMatches(candidate, key)', 'getMessagesController().putUser(resolved, false)',
                       'FLOOD_WAIT', 'bindRequestToGuid(lookup.requestId, getClassGuid())'):
            self.assertIn(marker, method)
        self.assertEqual(method.count('sendRequest('), 1)
        self.assertLess(method.index('if (hiddenLookup != lookup) return;', method.index('sendRequest(')), method.index('putUser(resolved, false)'))
        self.assertNotIn('editHiddenUser(', method)
        self.assertNotIn('putUsers(', method)
        self.assertIn('if (old != null && old.requestId != 0) getConnectionsManager().cancelRequest(old.requestId, true);', source)
        self.assertIn('private void stopHiddenObservation() {\n        cancelHiddenLookup();', source)
        self.assertIn('else if (which == 2 && key.startsWith("@")) resolveHiddenUsername(', source)
        self.assertEqual(source.count('resolveHiddenUsername('), 2)
        self.assertIn('alias.active && username.equalsIgnoreCase(alias.username)', source)

class AboutPageSourceTest(unittest.TestCase):
    def test_licenses_version_and_client_identity(self):
        source = (pathlib.Path(__file__).resolve().parents[1] / 'src/org/telegram/ventrygram/VentrySettingsActivity.java').read_text(encoding='utf-8')
        about = source.split('private void showAbout()', 1)[1].split('private void hiddenManager(', 1)[0]
        self.assertIn('case ABOUT:\n                showAbout();', source)
        self.assertIn('open(Page.HISTORY)', about)
        history = source.split('private void history()', 1)[1].split('private TextView ghostHint', 1)[0]
        self.assertIn('VentrySupport.history(this)', history)
        self.assertEqual(history.count('openAboutLink("'), 1)
        self.assertEqual(about.count('action(R.drawable.'), 10)
        about += history
        for url in ('https://www.gnu.org/licenses/gpl-3.0.html',
                    'https://github.com/TelegramMessenger/Telegram-Android/tree/6121048fa20114a8a44534ffad0758a5587be63d',
                    'https://github.com/lolokeksu09/VentryGram/issues/new',
                    'https://github.com/lolokeksu09/VentryGram/blob/main/docs/PRIVACY.md',
                    'https://github.com/lolokeksu09/VentryGram/blob/main/CHANGELOG.md'):
            self.assertEqual(about.count('openAboutLink("' + url + '")'), 1)
        self.assertEqual(about.count('openAboutLink("https://github.com/lolokeksu09/VentryGram/tree/" + VentrySource.REVISION)'), 1)
        self.assertIn('openAboutLink("https://4pda.to/forum/")', about)
        general, credits = about.split('private void showCredits()', 1)
        self.assertIn('open(Page.CREDITS)', general)
        for token in ('makugram', 'adderly', 'youtube.com', 't.me/', 'boosty.to', 'makuadarii'):
            self.assertNotIn(token, about.lower())
        self.assertIn('GNU GPL v3', credits)
        root = pathlib.Path(__file__).resolve().parents[1]
        readme = (root / 'README.md').read_text(encoding='utf-8')
        self.assertIn('VentryGram', readme)
        self.assertNotIn('makugram', readme.casefold())
        self.assertIn('href="docs/ATTRIBUTION.md"', readme)
        notice = (root / 'docs/ATTRIBUTION.md').read_text(encoding='utf-8')
        for token in ('Mark Adderly', 'pon4ikisdonut', 'd66b02157f6402bb1da3c80b4f3efbfac9e0ed11', 'Telegram Android 13.5.0',
                      'fac5116004d05239311e5272d5779544205feacc', '6121048fa20114a8a44534ffad0758a5587be63d'):
            self.assertIn(token, notice)
        self.assertIn('page != Page.CREDITS', credits)
        self.assertIn('PortUpdater.pick(this)', about)
        for token in ('/actions/workflows/', 'Test builds', 'Тестовые сборки', 'A CI build',
                      'getLongVersionCode()', 'info.versionCode', 'Сборка ', 'Build '):
            self.assertNotIn(token, about)
        self.assertIn('VentryRelease.VERSION', general)
        self.assertIn('Unofficial Telegram client', general)
        self.assertIn('UpdatePackage.inspect(', (pathlib.Path(__file__).resolve().parents[1]
                      / 'src/org/telegram/ventrygram/PortUpdater.java').read_text(encoding='utf-8'))
        for marker in ('page != Page.ABOUT',
                       '!accountValid()', 'isPaused()', 'Intent.ACTION_VIEW', 'Intent.CATEGORY_BROWSABLE',
                       'ActivityNotFoundException | SecurityException', 'PortUpdater.check(this,true)'):
            self.assertIn(marker, about)
        for forbidden in ('sendRequest(', 'putExtra(', 'DownloadManager', 'ACTION_INSTALL_PACKAGE',
                          'ACTION_SEND', 'http://'):
            self.assertNotIn(forbidden, about)

    def test_version_only_on_about_and_no_internal_notes(self):
        src = pathlib.Path(__file__).resolve().parents[1] / 'src/org/telegram/ventrygram'
        screen = (src / 'VentrySettingsActivity.java').read_text(encoding='utf-8')
        home = screen.split('case HOME:', 1)[1].split('case MESSAGES:', 1)[0]
        self.assertIn('homeBanner = brand(null)', home)
        self.assertIn('identity.setOnClickListener(v -> open(Page.ABOUT))', screen)
        self.assertIn('identity.setContentDescription("VentryGram. " + tr(', screen)
        self.assertEqual(screen.count('VentryRelease.VERSION'), 1)
        for token in ('VentryGram 3', 'Telegram 13.', 'UTF-16', 'внутреннем формате', 'штатные',
                      'в поддерживаемых списках', 'тестовых сборок', 'github.com/lolokeksu09/VentryGram/actions'):
            self.assertNotIn(token, screen)
        updater = (src / 'PortUpdater.java').read_text(encoding='utf-8')
        self.assertNotIn('offer(p,user,host,verified,code)', updater)
        self.assertIn('VentryRelease.version(archive.versionName)', updater)
        self.assertIn('Не удаляйте приложение', updater)

class PhonePrivacyNavigationTest(unittest.TestCase):
    def test_phone_privacy_uses_native_account_scoped_screen(self):
        source = (pathlib.Path(__file__).resolve().parents[1] / 'src/org/telegram/ventrygram/VentrySettingsActivity.java').read_text(encoding='utf-8')
        privacy = source.split('case PRIVACY:', 1)[1].split('case PROFILE:', 1)[0]
        action = privacy.split('Who can see my phone number in Telegram', 1)[1].split('                });', 1)[0]
        for marker in ('!accountValid()', 'UserConfig.selectedAccount != getCurrentAccount()',
                       'isPaused()', 'getParentActivity() == null',
                       'getContactsController().loadPrivacySettings()',
                       'ContactsController.PRIVACY_RULES_TYPE_PHONE',
                       'nativePrivacy.setCurrentAccount(getCurrentAccount())',
                       'presentFragment(nativePrivacy)'):
            self.assertIn(marker, action)
        self.assertLess(action.index('!accountValid()'), action.index('loadPrivacySettings()'))
        for forbidden in ('sendRequest(', 'setPrivacyRules', 'prefs.edit()'):
            self.assertNotIn(forbidden, action)
        self.assertIn('This local setting does not change who can see your phone number in Telegram.', privacy)

class StoriesRingOverlayTest(unittest.TestCase):
    def test_account_scoped_rings_preserve_ordinary_avatar_and_live_community_paths(self):
        from apply_overlay import STORIES_DIALOG_RING_REPLACEMENTS, STORIES_HEADER_RING_REPLACEMENTS, patch_mask_surface
        for replacements in (STORIES_DIALOG_RING_REPLACEMENTS, STORIES_HEADER_RING_REPLACEMENTS):
            fixture = "\n".join(old for old, _ in replacements)
            result = patch_mask_surface(fixture, replacements)
            for marker in ('getClientUserId()', 'VentrySettings.disableStories(getContext()',
                           '.hasLiveStory(', 'if (makuHideStoryRing())',
                           'if (onDone != null) onDone.run();', 'MotionEvent.ACTION_CANCEL'):
                self.assertIn(marker, result)
            for bad in (fixture + "\n" + replacements[0][0], result):
                with self.assertRaises(ValueError):
                    patch_mask_surface(bad, replacements)
        dialog = patch_mask_surface("\n".join(old for old, _ in STORIES_DIALOG_RING_REPLACEMENTS), STORIES_DIALOG_RING_REPLACEMENTS)
        header = patch_mask_surface("\n".join(old for old, _ in STORIES_HEADER_RING_REPLACEMENTS), STORIES_HEADER_RING_REPLACEMENTS)
        for marker in ('currentDialogFolderId != 0', 'currentDialogCommunityId != 0',
                       'isShareToStoryCell', 'linked_community_id != 0', 'avatarImage.draw(canvas)',
                       'storyParams.drawnLive = false', '!makuHideStoryRing() && rightFragmentOpenedProgress'):
            self.assertIn(marker, dialog)
        self.assertIn('parentFragment.getChatMode() != ChatActivity.MODE_DEFAULT', header)
        self.assertIn('baseFragment.getCurrentAccount()', header)
        self.assertIn('allowDrawStories && animatedEmojiDrawable == null && !makuHideStoryRing()', header)

class StoriesProfileOverlayTest(unittest.TestCase):
    def test_profile_hides_rings_and_story_tab_without_changing_editors(self):
        from apply_overlay import STORIES_PROFILE_REPLACEMENTS, STORIES_PROFILE_INITIAL_TAB_REPLACEMENTS, patch_mask_surface
        for replacements in (STORIES_PROFILE_REPLACEMENTS, STORIES_PROFILE_INITIAL_TAB_REPLACEMENTS):
            fixture = "\n".join(old for old, _ in replacements)
            result = patch_mask_surface(fixture, replacements)
            for bad in (fixture + "\n" + replacements[0][0], result):
                with self.assertRaises(ValueError):
                    patch_mask_surface(bad, replacements)
        profile = patch_mask_surface("\n".join(old for old, _ in STORIES_PROFILE_REPLACEMENTS), STORIES_PROFILE_REPLACEMENTS)
        for marker in ('did == owner || myProfile || isTopic || initialStoryAlbum >= 0',
                       'chat == null || chat.creator || ChatObject.hasAdminRights(chat)',
                       'VentrySettings.disableStories(getContext(), owner)', '.hasLiveStory(did)',
                       '!makuHideProfileStories() && getMessagesController()',
                       'if (!makuHideProfileStories()) super.dispatchDraw(canvas)',
                       'return makuHideProfileStories() || super.isEmpty()',
                       'MotionEvent.ACTION_CANCEL', 'if (makuHideProfileStories()) return;',
                       'protected boolean includeStories()', 'return !makuHideProfileStories();'):
            self.assertIn(marker, profile)
        shared = patch_mask_surface("\n".join(old for old, _ in STORIES_PROFILE_INITIAL_TAB_REPLACEMENTS), STORIES_PROFILE_INITIAL_TAB_REPLACEMENTS)
        self.assertEqual(shared.count('else if (includeStories() &&'), 2)
        self.assertIn('main_tab == TLGen_ProfileTab.profileTabPosts', shared)

class ChannelRefreshOverlayTest(unittest.TestCase):
    def test_header_refresh_is_scoped_to_visible_member_broadcast_and_native_updates(self):
        from apply_overlay import CHANNEL_HEADER_REFRESH_REPLACEMENTS, patch_mask_surface
        fixture = "\n".join(old for old, _ in CHANNEL_HEADER_REFRESH_REPLACEMENTS)
        result = patch_mask_surface(fixture, CHANNEL_HEADER_REFRESH_REPLACEMENTS)
        for marker in ('!makuChannelResumed || !isFullyVisible', 'chatMode != MODE_DEFAULT',
                       'currentChat.megagroup', 'ChatObject.isNotInChat(currentChat)',
                       'dialog_id != -currentChat.id', 'ChatObject.isNotInChat(latest)',
                       'VentrySettings.autoRefreshChannelSubscribers(getContext(), getUserConfig().getClientUserId())',
                       'makuChannelPolicy.delay(owner, chatId, now, latest)',
                       'android.os.SystemClock.elapsedRealtime()', 'getMessagesController().loadFullChat(chatId, classGuid, true)',
                       'AndroidUtilities.cancelRunOnUIThread(makuChannelRefresh)'):
            self.assertIn(marker, result)
        self.assertGreaterEqual(result.count('makuStopChannelRefresh();'), 4)
        self.assertEqual(result.count('makuScheduleChannelRefresh();'), 2)
        for bad in (fixture + "\n" + CHANNEL_HEADER_REFRESH_REPLACEMENTS[0][0], result):
            with self.assertRaises(ValueError):
                patch_mask_surface(bad, CHANNEL_HEADER_REFRESH_REPLACEMENTS)

class UnifiedSearchSpamTest(unittest.TestCase):
    def test_shared_matcher_and_safe_search_scope(self):
        root = pathlib.Path(__file__).resolve().parents[1]
        source = (root / 'src/org/telegram/ventrygram/VentrySettings.java').read_text(encoding='utf-8')
        script = (root / 'scripts/apply_overlay.py').read_text(encoding='utf-8')
        method = source.split('public static boolean hideSearchSpam(', 1)[1]
        for marker in ('message.currentAccount != account', 'message.messageOwner == null',
                       'message.isSecretMedia()', 'message.isSponsored()', 'message.isStory()',
                       'message.isOauthPush', 'TLGen_MessageAction_messageActionEmpty', 'dialog == 777000L',
                       'message.messageOwner.translatedText != null',
                       'message.messageOwner.translatedText.text',
                       'filter.shouldHideInSearch(true, message.messageOwner.message,',
                       'message.caption, translation)'):
            self.assertIn(marker, method)
        self.assertNotIn('updateTranslation(', method)
        self.assertNotIn('sendRequest(', method)
        self.assertNotIn('message.messageText', method)
        self.assertIn('HISTORY_SPAM_CACHE.read(userId, p.getString("spamKeywords", ""))', source)
        self.assertIn('!org.telegram.ventrygram.VentrySettings.hideSearchSpam(makuSearchFilter, currentAccount, value)', script)
        self.assertIn('!org.telegram.ventrygram.VentrySettings.hideSearchSpam(makuMediaSpam, account, message)', script)

class HiddenReplyPresentationTest(unittest.TestCase):
    def test_reply_preview_and_gallery_reuse_ordinary_scope(self):
        root = pathlib.Path(__file__).resolve().parents[1]
        source = (root / 'src/org/telegram/ventrygram/VentrySettings.java').read_text(encoding='utf-8')
        for marker in ('message.currentAccount != account', 'message.isSecretMedia()', 'message.isStory()',
                       'message.hasRevealedExtendedMedia()', 'HiddenUsers.validEntityRange(text, entity.offset, entity.length)',
                       'ordinaryHiddenPresentation(account, reply)', 'shouldConcealMessage(context, account, reply)',
                       'message.messageOwner.reply_to.quote_text, message.messageOwner.reply_to.quote_entities',
                       'message.messageOwner.reply_to.story_id != 0'):
            self.assertIn(marker, source)
        self.assertIn('if (context == null || !ordinaryHiddenPresentation(account, message)', source)

class RequestRefreshOverlayTest(unittest.TestCase):
    def test_refresh_generation_and_individual_dedup(self):
        from apply_overlay import REQUEST_REFRESH_REPLACEMENTS, REQUEST_ACTIVITY_REPLACEMENTS, patch_mask_surface
        fixture = "\n".join(old for old, _ in REQUEST_REFRESH_REPLACEMENTS)
        result = patch_mask_surface(fixture, REQUEST_REFRESH_REPLACEMENTS)
        for marker in ('++makuLoadEpoch', 'epoch != makuLoadEpoch', 'owner != org.telegram.messenger.UserConfig.getInstance(currentAccount).getClientUserId()',
                       '!forceFirstPage && isEmptyQuery', '!fromCache && isEmptyOffset',
                       'makuIndividualUsers.contains(importer.user_id)', 'makuIndividualUsers.add(importer.user_id)',
                       'makuIndividualUsers.remove(importer.user_id)', 'response instanceof TLGen_messages_ChatInviteImporters',
                       'response instanceof TLGen_Updates_updates', 'controller.makuInvalidateRequests(chatId)',
                       'makuReloadRequests();', 'setPositiveButton(makuTr("Обновить список", "Refresh list")'):
            self.assertIn(marker, result)
        activity = patch_mask_surface("\n".join(old for old, _ in REQUEST_ACTIVITY_REPLACEMENTS), REQUEST_ACTIVITY_REPLACEMENTS)
        self.assertIn('delegate.makuReloadRequests()', activity)
        self.assertIn('MAKU_REFRESH_REQUESTS', activity)
        self.assertNotIn('sendRequest(req', result.split('public void makuReloadRequests()', 1)[1].split('public void setQuery', 1)[0])
        with self.assertRaises(ValueError):
            patch_mask_surface("", REQUEST_REFRESH_REPLACEMENTS)

class MediaQualityAndFormattedCurrencyTest(unittest.TestCase):
    def test_video_quality_preserves_explicit_and_native_constraints(self):
        from apply_overlay import MEDIA_VIDEO_QUALITY_REPLACEMENTS, patch_mask_surface
        fixture = "\n".join(old for old, _ in MEDIA_VIDEO_QUALITY_REPLACEMENTS)
        result = patch_mask_surface(fixture, MEDIA_VIDEO_QUALITY_REPLACEMENTS)
        for marker in ('sendPhotoType == 0 && !isDocumentsPicker', '!isLivePhoto && !isAnimation',
                       '((MediaController.PhotoEntry) object).editedInfo == null',
                       'parentChatActivity.getCurrentAccount() == currentAccount', 'compressQuality == -1',
                       'makuHighVideoQuality && compressionsCount > 0 ? compressionsCount - 1 : selectCompression()',
                       ': compressQuality;', 'final boolean makuHighVideoQuality'):
            self.assertIn(marker, result)
        self.assertNotIn('getGlobalMainSettings()', result)
        with self.assertRaises(ValueError):
            patch_mask_surface(result, MEDIA_VIDEO_QUALITY_REPLACEMENTS)

    def test_formatted_currency_excludes_semantic_spans(self):
        root = pathlib.Path(__file__).resolve().parents[1]
        source = (root / 'src/org/telegram/ventrygram/VentrySettings.java').read_text(encoding='utf-8')
        method = source.split('visibleCurrencyAmounts(', 1)[1].split('public static java.util.List<String> currencyTargets', 1)[0]
        for marker in ('HiddenUsers.validEntityRange', 'TL_messageEntityBold', 'TL_messageEntityItalic',
                       'TL_messageEntityUnderline', 'TL_messageEntityStrike', 'excluded.add(new CurrencyAmounts.Range',
                       'CurrencyAmounts.findVisible(text, excluded)'):
            self.assertIn(marker, method)

class StreamerExtraAvatarsTest(unittest.TestCase):
    def test_share_hint_request_and_preview_mask_original_draw(self):
        from apply_overlay import (STREAMER_SHARE_CELL_REPLACEMENTS, STREAMER_HINT_CELL_REPLACEMENTS,
                                   STREAMER_REQUEST_CELL_REPLACEMENTS, STREAMER_REQUEST_PREVIEW_REPLACEMENTS,
                                   patch_mask_surface)
        def apply(edits):
            fixture = "\n".join(old for old, _ in edits)
            result = patch_mask_surface(fixture, edits)
            with self.assertRaises(ValueError):
                patch_mask_surface("", edits)
            return result
        share, hint, request, preview = map(apply, (STREAMER_SHARE_CELL_REPLACEMENTS,
                STREAMER_HINT_CELL_REPLACEMENTS, STREAMER_REQUEST_CELL_REPLACEMENTS, STREAMER_REQUEST_PREVIEW_REPLACEMENTS))
        for result in (share, hint, request):
            self.assertIn('public void draw(Canvas canvas)', result)
            self.assertIn('StreamerAvatar.drawView', result)
            self.assertIn('super.draw(canvas);', result)
        self.assertIn('currentDialog != Long.MAX_VALUE', share)
        self.assertIn('dialogId != Long.MAX_VALUE', hint)
        self.assertIn('makuStreamerAccount = -1', request)
        self.assertNotIn('UserConfig.selectedAccount', request)
        self.assertEqual(preview.count('cell.makuBindStreamerAccount(currentAccount)'), 2)
        self.assertIn('StreamerAvatar.drawGallery(canvas, currentAccount', preview)
        self.assertIn('layout.imageView.setVisibility(INVISIBLE)', preview)
        self.assertIn('layout.imageView.setForUserOrChat(user, new AvatarDrawable(user))', preview)
        self.assertNotIn('sendRequest(', preview)

class Android135Test(unittest.TestCase):
    def test_pins_match_isolated_checkout_and_apk(self):
        import apply_overlay, build_metadata
        root = pathlib.Path(__file__).resolve().parents[1]
        for path in ('prepare.sh', '.github/workflows/verify.yml',
                     '.github/workflows/android-debug.yml'):
            self.assertIn(apply_overlay.BASE, (root / path).read_text(), path)
        config = (root / 'scripts/configure_test_build.py').read_text()
        self.assertIn('from build_metadata import UPSTREAM', config)
        self.assertIn('.strip() != UPSTREAM:', config)
        self.assertEqual(apply_overlay.BASE, build_metadata.UPSTREAM)
        self.assertEqual(build_metadata.UPSTREAM_VERSION, '13.5.0')
        self.assertNotIn(build_metadata.PREVIEW_PACKAGE, {build_metadata.PACKAGE, 'dev.ventry.makugram.preview.web'})

    def test_settings_keeps_native_resume_and_privacy_refresh(self):
        from apply_overlay import STREAMER_ACCOUNT_SETTINGS, patch_mask_surface
        result = patch_mask_surface("\n".join(old for old, _ in STREAMER_ACCOUNT_SETTINGS), STREAMER_ACCOUNT_SETTINGS)
        self.assertEqual(result.count("GramWalletStaking.getInstance(currentAccount).load(false)"), 1)
        self.assertLess(result.index('setInfo();'), result.index('if (listView.adapter != null)'))

class ExtendedCompactAndReactionTest(unittest.TestCase):
    def test_archive_folder_scope_preserves_special_row_guards(self):
        from apply_overlay import COMPACT_ADAPTER_REPLACEMENTS, COMPACT_CELL_REPLACEMENTS
        adapter = "\n".join(new for _, new in COMPACT_ADAPTER_REPLACEMENTS)
        cell = "\n".join(new for _, new in COMPACT_CELL_REPLACEMENTS)
        for marker in ('folderId == 0 || folderId == 1', 'DIALOGS_TYPE_FOLDER1',
                       'DIALOGS_TYPE_FOLDER2', '!isOnlySelect && !collapsedView && !isTransitionSupport',
                       'controller.folderTags', 'item.isFolder || item.isForumCell',
                       'CompactDialogPolicy.eligible(true, ordinaryList, special)'):
            self.assertIn(marker, adapter)
        for marker in ('currentDialogFolderId == 0', '!isTopic && !isForumCell()',
                       '!collapsed && !hasTags()', '!isSavedDialogCell && !isShareToStoryCell'):
            self.assertIn(marker, cell)
        self.assertIn('cell.setMakuCompactRequested(makuCompactFor(itemInternals.get(i)))', adapter)

    def test_inline_reaction_guard_does_not_change_reaction_state(self):
        from apply_overlay import REACTION_INLINE_REPLACEMENTS, patch_mask_surface
        result = patch_mask_surface(REACTION_INLINE_REPLACEMENTS[0][0], REACTION_INLINE_REPLACEMENTS)
        for marker in ('!tags && !reaction.isStar && !reaction.isEffect', 'messageObject != null',
                       'UserConfig.getInstance(messageObject.currentAccount).getClientUserId()',
                       'VentrySettings.disableReactionAnimations', 'animatedReactions.get(reaction) == null'):
            self.assertIn(marker, result)
        self.assertLess(result.index('VentrySettings.disableReactionAnimations'), result.index('animatedReactions.get(reaction)'))
        with self.assertRaises(ValueError):
            patch_mask_surface(result, REACTION_INLINE_REPLACEMENTS)

    def test_sparse_checkout_contains_every_pinned_java_surface(self):
        import re
        root = pathlib.Path(__file__).resolve().parents[1]
        source = (root / 'scripts/apply_overlay.py').read_text(encoding='utf-8')
        workflow = (root / '.github/workflows/verify.yml').read_text(encoding='utf-8')
        required = set(re.findall(r"""['"]((?:ui|messenger)/[A-Za-z0-9_/]+\.java)['"]""", source))
        self.assertGreaterEqual(len(required), 30)
        missing = [path for path in sorted(required) if "'/TMessagesProj/src/main/java/org/telegram/" + path + "'" not in workflow]
        self.assertEqual(missing, [], "Sparse checkout must include all pinned Java overlay surfaces")

class OverlayWritePlanTest(unittest.TestCase):
    def test_write_plan_rolls_back_after_partial_write(self):
        import tempfile
        from unittest.mock import patch
        from apply_overlay import apply_write_plan
        with tempfile.TemporaryDirectory() as root:
            root = pathlib.Path(root)
            a, b = root / 'a.java', root / 'b.java'
            a.write_bytes(b'old a')
            b.write_bytes(b'old b')
            added = root / 'new' / 'icon.png'
            failed = root / 'new' / 'fail.png'
            original_write = pathlib.Path.write_bytes
            def fail_once(target, data):
                if target == failed:
                    original_write(target, b'partial')
                    raise OSError('injected write failure')
                return original_write(target, data)
            with patch.object(pathlib.Path, 'write_bytes', fail_once):
                with self.assertRaises(OSError):
                    apply_write_plan([(a, b'new a'), (b, b'new b')], [(added, b'icon'), (failed, b'new')])
            self.assertEqual(a.read_bytes(), b'old a')
            self.assertEqual(b.read_bytes(), b'old b')
            self.assertFalse((root / 'new').exists())

    def test_collision_prevents_all_writes_and_success_applies(self):
        import tempfile
        from apply_overlay import apply_write_plan
        with tempfile.TemporaryDirectory() as root:
            root = pathlib.Path(root)
            a, b = root / 'a.java', root / 'b.java'
            a.write_bytes(b'old')
            b.write_bytes(b'existing')
            with self.assertRaises(ValueError):
                apply_write_plan([(a, b'new')], [(b, b'new')])
            self.assertEqual(a.read_bytes(), b'old')
            self.assertEqual(b.read_bytes(), b'existing')
            added = root / 'new' / 'icon.png'
            apply_write_plan([(a, b'new')], [(added, b'icon')])
            self.assertEqual(a.read_bytes(), b'new')
            self.assertEqual(added.read_bytes(), b'icon')

    def test_all_patches_precede_write_plan(self):
        root = pathlib.Path(__file__).resolve().parents[1]
        source = (root / 'scripts/apply_overlay.py').read_text(encoding='utf-8')
        main = source.split('def main():', 1)[1]
        self.assertNotIn('.write_text(', main)
        self.assertNotIn('.write_bytes(', main)
        self.assertNotIn('shutil.copytree(', main)
        self.assertLess(main.index('patch_media_fit(gallery_viewer_source)'), main.index('apply_write_plan(updates, additions)'))
        self.assertLess(main.index('streamer_view_source_3 = patch_streamer_views'), main.index('apply_write_plan(updates, additions)'))

class StoredSettingsGuardTest(unittest.TestCase):
    def test_render_and_local_policy_guards(self):
        root = pathlib.Path(__file__).resolve().parents[1]
        settings = (root / 'src/org/telegram/ventrygram/VentrySettings.java').read_text(encoding='utf-8')
        activity = (root / 'src/org/telegram/ventrygram/VentrySettingsActivity.java').read_text(encoding='utf-8')
        for method, fallback in (('disableReactionAnimations', 'false'), ('compactChatList', 'false'),
                                 ('messageTime', 'upstreamTime'), ('hidePhoneInSettings', 'true'),
                                 ('showProfileDetails', 'false')):
            body = settings.split(' '+method+'(', 1)[1].split('    public static ', 1)[0]
            self.assertIn('catch (ClassCastException invalid) { return '+fallback+'; }', body)
        self.assertIn('try {\n            if (!hiddenUsersEnabled', settings)
        self.assertIn('Stored settings have an invalid type. Data has not been changed.', activity)
        self.assertIn('content.removeAllViews();', activity)

class AccountAndProfileRegressionTest(unittest.TestCase):
    def test_phone_action_guard_consumes_boolean_handler(self):
        from apply_overlay import STREAMER_PROFILE_REPLACEMENTS, patch_streamer_surface
        replacements = [item for item in STREAMER_PROFILE_REPLACEMENTS
                        if 'position == phoneRow || position == numberRow' in item[0]]
        self.assertEqual(len(replacements), 1)
        result = patch_streamer_surface(replacements[0][0], replacements)
        self.assertIn('return true;', result)
        self.assertNotIn('return;', result)

    def test_hidden_message_policy_rejects_cross_account_inputs(self):
        root = pathlib.Path(__file__).resolve().parents[1]
        settings = (root / 'src/org/telegram/ventrygram/VentrySettings.java').read_text(encoding='utf-8')
        body = settings.split('public static boolean muteHiddenMessage(', 1)[1].split('public static ', 1)[0]
        self.assertIn('message.currentAccount != account', body)
        self.assertLess(body.index('message.currentAccount != account'), body.index('matchesHiddenPeer('))
        listed = settings.split('public static boolean isListed(', 1)[1].split('public static ', 1)[0]
        self.assertIn('getClientUserId() != owner) return false;', listed)
        self.assertLess(listed.index('getClientUserId() != owner'), listed.index('hiddenUsers(context'))

class MediaGeometryRegressionTest(unittest.TestCase):
    def test_local_resolution_and_wheel_scope(self):
        root = pathlib.Path(__file__).resolve().parents[1]
        settings = (root / 'src/org/telegram/ventrygram/VentrySettings.java').read_text(encoding='utf-8')
        local = settings.split('public static CharSequence localMediaResolutionSubtitle(', 1)[1].split('public static ', 1)[0]
        self.assertIn('MediaFitPolicy.resolution(entry.width, entry.height,', local)
        self.assertIn('entry.isVideo ? 0 : entry.orientation', local)
        from apply_overlay import MEDIA_VIEWER_REPLACEMENTS
        self.assertIn('currentMessageObject.currentAccount == currentAccount', MEDIA_VIEWER_REPLACEMENTS[1][1])

class ModerationResultRegressionTest(unittest.TestCase):
    def test_explicit_report_and_stale_callbacks(self):
        root = pathlib.Path(__file__).resolve().parents[1]
        source = (root / 'src/org/telegram/ventrygram/VentryModeration.java').read_text(encoding='utf-8')
        self.assertIn('if (started[0] || !valid.getAsBoolean()', source)
        self.assertIn('if (ended || next != item) return;', source)
        self.assertIn('int attempted = 0;', source)
        self.assertIn('ModerationResult.of(targets.size(), attempted, applied, skipped)', source)
        self.assertIn('report.unconfirmed', source)
        self.assertIn('report.notAttempted', source)

class StreamerPreferenceRecoveryTest(unittest.TestCase):
    def test_invalid_streamer_preference_uses_conservative_rendering(self):
        root = pathlib.Path(__file__).resolve().parents[1]
        settings = (root / 'src/org/telegram/ventrygram/VentrySettings.java').read_text(encoding='utf-8')
        method = settings.split('public static boolean streamerMode(', 1)[1].split('public static ', 1)[0]
        self.assertIn('StreamerPreferences.enabled(prefs(context, owner))', method)
        policy = (root / 'src/org/telegram/ventrygram/StreamerPreferences.java').read_text(encoding='utf-8')
        self.assertNotIn('.edit()', policy)
        method = policy.split('static boolean enabled(', 1)[1].split('static boolean storiesHidden', 1)[0]
        self.assertIn('getBoolean("streamerMode", false)', method)
        self.assertIn('catch (ClassCastException invalid) { return true; }', method)
        self.assertNotIn('.edit()', method)
        for name in ('hidePhoneInSettings', 'showProfileDetails'):
            body = settings.split('public static boolean '+name+'(', 1)[1].split('public static ', 1)[0]
            self.assertIn('streamerMode(context, userId)', body)

    def test_explicit_repair_and_safe_preview(self):
        root = pathlib.Path(__file__).resolve().parents[1]
        source = (root / 'src/org/telegram/ventrygram/VentrySettingsActivity.java').read_text(encoding='utf-8')
        page = source.split('case STREAMER:', 1)[1].split('case ABOUT:', 1)[0]
        self.assertIn('VentrySettings.streamerMode(context, userId)', page)
        self.assertIn('repairStreamer ||', page)
        self.assertEqual(page.count('.putBoolean("streamerMode"'), 1)
        self.assertIn('if (!accountValid()) return;', page)
        preview = source.split('private String streamerPreviewText(', 1)[1].split('private String title()', 1)[0]
        self.assertIn('catch (ClassCastException invalid) { configuredPhoneHidden = true; }', preview)
        self.assertIn('catch (ClassCastException invalid) { configuredProfileVisible = false; }', preview)

class SettingsHomeSearchTest(unittest.TestCase):
    def test_read_only_switch_and_category_search(self):
        root = pathlib.Path(__file__).resolve().parents[1]
        source = (root / 'src/org/telegram/ventrygram/VentrySettingsActivity.java').read_text(encoding='utf-8')
        home = source.split('case HOME:', 1)[1].split('case MESSAGES:', 1)[0]
        self.assertEqual(home.count('category(tr('), 20)
        self.assertNotIn('MakuGram', home)
        import re
        pages = re.findall(r'category\(tr\(.*?Page\.(\w+),', home)
        aliases = (root / 'src/org/telegram/ventrygram/SettingsCategorySearch.java').read_text(encoding='utf-8')
        self.assertEqual(len(set(pages)), 20)
        retired = source.split('private void legacyPin(', 1)[1].split('private void loadPins(', 1)[0]
        old = set(re.findall(r'case (\w+): category', retired))
        self.assertEqual(len(old), 16)
        self.assertTrue(set(pages).isdisjoint(old))
        self.assertEqual(set(pages) | old | {'HISTORY'}, set(re.findall(r'case "(\w+)": return', aliases)))
        self.assertIn('categorySearch.setSaveEnabled(false)', home)
        self.assertIn('categorySearch.addTextChangedListener', home)
        self.assertIn('ACCESSIBILITY_LIVE_REGION_POLITE', home)
        self.assertNotIn('.edit()', home)
        method = source.split('private void updateCategorySearch(', 1)[1].split('private String categoryDetail(', 1)[0]
        self.assertIn('SettingsCategorySearch.matches', method)
        self.assertIn('View.VISIBLE : View.GONE', method)
        self.assertNotIn('.edit()', method)
        self.assertIn('row.setMinimumHeight(AndroidUtilities.dp(64))', source)
        self.assertIn('categoryRows.clear()', source)

if __name__ == '__main__': unittest.main()
