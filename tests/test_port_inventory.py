#!/usr/bin/env python3
"""Port inventory contract, not device or functional acceptance."""
import pathlib
import re
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
# From MarkAdderly/MakuGram d66b02157f6402bb1da3c80b4f3efbfac9e0ed11,
# Telegram/SourceFiles/makugram/makugram_settings.cpp, s.value("key", ...).
EXPECTED = set("""alwaysZoomMediaToScreen autoRefreshChannelSubscribers bypassRestrictedContent compactChatList currencyConverter currencyConverterTargets disableReactionAnimations disableStories expandMediaSendDialog filterSpamInSearch forwardWithoutAuthor fullHiddenUsersEnabled fullHiddenUsersRaw fullscreenMediaSelection ghostHideOnline ghostHideStoriesView ghostMarkRead ghostMode hiddenUsersEnabled hiddenUsersRaw hideMessagesFromBlocked hidePhoneNumberInSettings hideTypingStatus increaseMessageSelectLimit massBanSelectedMessages massJoinRequests newbiePeriodDays quickBanInRequests quickMassDeleteMyMessages searchUserMessagesInChat sendMediaHighQuality showExactTime showMediaResolution showNewbieBadge showProfileDetails showUnreadFilterButton spamFilterEnabled spamKeywords streamerMode videoVolumeWheel""".split())


class InventoryTest(unittest.TestCase):
    def test_exact_desktop_inventory(self):
        matrix = (ROOT / "quality" / "PORT_MATRIX.md").read_text(encoding="utf-8")
        rows = re.findall(r"^\|\s*`([^`]+)`\s*\|[^|]*\|\s*([WPR])\s*\|", matrix, re.MULTILINE)
        self.assertEqual(len(rows), len(EXPECTED))
        self.assertEqual({name for name, status in rows}, EXPECTED)
        self.assertEqual({name for name, status in rows if status == "R"},
                         {"bypassRestrictedContent", "ghostMode", "ghostMarkRead"})

    def test_acceptance_push_has_no_credentials_or_upload(self):
        workflow = (ROOT / ".github/workflows/android-debug.yml").read_text(encoding="utf-8")
        self.assertIn("PORT_ACCEPTANCE: ${{ github.event_name == 'push'", workflow)
        self.assertIn("contains(github.event.head_commit.message, '[maku-acceptance]')", workflow)
        self.assertIn('if [[ "$PORT_ACCEPTANCE" == true ]]; then', workflow)
        self.assertIn("echo 'mode=personal-test'", workflow)
        self.assertIn("if: steps.config.outputs.compile_only == 'false' && steps.config.outputs.upload == 'true'", workflow)
        self.assertIn("echo 'upload=false'", workflow)

    def test_encrypted_handoff_follows_independent_apk_verification(self):
        workflow = (ROOT / ".github/workflows/android-debug.yml").read_text(encoding="utf-8")
        self.assertLess(workflow.index("name: Independently verify candidate before upload"),
                        workflow.index("name: Prepare encrypted handoff recipients after successful build"))
        self.assertIn("steps.recipients.outputs.ready == 'true' && steps.seal.outcome == 'success'", workflow)
        self.assertIn("if [[ \"$rc\" != 3 ]]; then exit \"$rc\"; fi", workflow)
        self.assertIn("echo 'ready=false'", workflow)


if __name__ == "__main__":
    unittest.main()
