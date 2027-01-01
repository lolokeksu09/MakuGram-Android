import pathlib, subprocess, tempfile, unittest, sys
ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
import media120


class MediaTest(unittest.TestCase):
    def test_geometry_and_storage(self):
        with tempfile.TemporaryDirectory() as output:
            subprocess.run(['javac', '-source', '17', '-target', '17', '-d', output, ROOT / 'src/org/telegram/ventrygram/LiveCrop.java', ROOT / 'tests/org/telegram/ventrygram/LiveCropTest.java'], check=True)
            subprocess.run(['java', '-cp', output, 'org.telegram.ventrygram.LiveCropTest'], check=True)

    def test_chat_overlay(self):
        original = '\n'.join(a for a, _ in media120.CHAT)
        result = media120.patch(original, media120.CHAT)
        for marker in ('LiveWallpaper.attach(', 'LiveWallpaper.detach(', 'LiveWallpaper.result(', 'QuoteCreator.open('):
            self.assertIn(marker, result)
        for invalid in (original + original, result, ''):
            with self.assertRaises(ValueError):
                media120.patch(invalid, media120.CHAT)

    def test_wallpaper_stays_with_background(self):
        source = '\n'.join(before for before, _ in media120.CHAT
                           if before not in (media120.TOPICS_PUSH, media120.CLIP))
        source += '''
            final float push = child != topicsPanel && !isBackgroundChild(child) && child != chatActivityFadeView && !(child instanceof SimpleActionBarMenuOverlay) ? getTopicsPanelPush() : 0;
            contentView.backgroundView.setClipBounds(clipBoundsTmp);
            clipBoundsTmp.offset(0, -chatListView.getTop());'''
        patched = media120.patch(source, media120.CHAT)
        push = next(line for line in patched.splitlines() if 'final float push =' in line)
        self.assertIn('!isBackgroundChild(child)', push)
        self.assertIn('&& !(child instanceof org.telegram.ventrygram.LiveBackdrop)', push)
        self.assertTrue(push.endswith('? getTopicsPanelPush() : 0;'))
        clip = patched.split(media120.CLIP, 1)[1].split('clipBoundsTmp.offset(', 1)[0]
        self.assertIn('makuChild instanceof org.telegram.ventrygram.LiveBackdrop', clip)
        self.assertEqual(clip.count('makuChild.setClipBounds(clipBoundsTmp);'), 1)
        for anchor in (media120.TOPICS_PUSH, media120.CLIP):
            with self.assertRaises(ValueError):
                media120.patch(source.replace(anchor, ''), media120.CHAT)


    def test_video_fit_for_main_and_blurred_views(self):
        helper = '        return org.telegram.ventrygram.VentrySettings.photoFitScale(parentActivity, currentAccount, message, bitmapWidth, bitmapHeight, nativeFit);'
        gate = 'if (!isCurrentVideo && !drawTextureView) '
        fixture = '\n'.join([helper,
            gate+'scale = makuPhotoFitScale(currentMessageObject, width, height, scale);',
            gate+'scale = makuPhotoFitScale(currentMessageObject, originalWidth, originalHeight, scale);',
            gate+'scale = makuPhotoFitScale(currentMessageObject, originalWidth, originalHeight, scale);',
            gate+'S = makuPhotoFitScale(currentMessageObject, W, H, S);'])
        hooked = media120.fit_video(fixture)
        self.assertIn('usedSurfaceView || pipAnimationInProgress || switchingInlineMode', hooked)
        self.assertIn('LiveWallpaper.videoFit(', hooked)
        self.assertNotIn(gate, hooked)
        with self.assertRaises(ValueError):
            media120.fit_video(fixture.rsplit('\n', 1)[0])
        with self.assertRaises(ValueError):
            media120.fit_video(hooked)

    def test_picker_callback(self):
        settings = (ROOT / 'src/org/telegram/ventrygram/VentrySettingsActivity.java').read_text()
        hooked = media120.patch(settings,media120.SETTINGS)
        self.assertEqual(hooked.count('LiveWallpaper.result('),1)
        self.assertIn('super.onActivityResultFragment(', hooked)


    def test_quality_defaults(self):
        for operations in (media120.GRID,media120.SENDER,media120.ENTRY):
            fixture = '\n'.join(before for before,after in operations)
            updated = media120.patch(fixture,operations)
            with self.assertRaises(ValueError):
                media120.patch(fixture+fixture,operations)
            self.assertNotEqual(updated,fixture)
        sender = '\n'.join(after for _,after in media120.SENDER)
        self.assertIn('info.videoEditedInfo != null ? info.videoEditedInfo',sender)
        self.assertIn('return createCompressionSettings(videoPath,videoOffset,false)',sender)
        self.assertIn('makuBestVideoPreset ? compressionsCount :',sender)
        entry = '\n'.join(after for _,after in media120.ENTRY)
        self.assertIn('entry.highQuality == null',entry)
        self.assertIn('entry.editedInfo == null',entry)
        self.assertIn('!isStickerMode',entry)
        self.assertIn('!forceDocument',entry)

if __name__ == '__main__':
    unittest.main()
