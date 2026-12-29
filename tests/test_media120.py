import pathlib, subprocess, tempfile, unittest, sys
ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
import media120


class MediaTest(unittest.TestCase):
    def test_geometry_and_storage(self):
        with tempfile.TemporaryDirectory() as output:
            subprocess.run(['javac', '-source', '17', '-target', '17', '-d', output, ROOT / 'src/org/telegram/makugram/LiveCrop.java', ROOT / 'tests/org/telegram/makugram/LiveCropTest.java'], check=True)
            subprocess.run(['java', '-cp', output, 'org.telegram.makugram.LiveCropTest'], check=True)

    def test_chat_overlay(self):
        original = '\n'.join(a for a, _ in media120.CHAT)
        result = media120.patch(original, media120.CHAT)
        for marker in ('LiveWallpaper.attach(', 'LiveWallpaper.detach(', 'LiveWallpaper.result(', 'QuoteCreator.open('):
            self.assertIn(marker, result)
        for invalid in (original + original, result, ''):
            with self.assertRaises(ValueError):
                media120.patch(invalid, media120.CHAT)


    def test_video_fit_for_main_and_blurred_views(self):
        helper = '        return org.telegram.makugram.MakuSettings.photoFitScale(parentActivity, currentAccount, message, bitmapWidth, bitmapHeight, nativeFit);'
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
        settings = (ROOT / 'src/org/telegram/makugram/MakuSettingsActivity.java').read_text()
        hooked = media120.patch(settings,media120.SETTINGS)
        self.assertEqual(hooked.count('LiveWallpaper.result('),1)
        self.assertIn('super.onActivityResultFragment(', hooked)


if __name__ == '__main__':
    unittest.main()
