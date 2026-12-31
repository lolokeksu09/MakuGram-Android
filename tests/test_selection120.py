import pathlib, subprocess, sys, tempfile, unittest

sys.path.insert(0,str(pathlib.Path(__file__).resolve().parents[1] / 'scripts'))
import selection120 as sel


class ExtendedSelection(unittest.TestCase):
    def test_album_check_uses_current_grid_state(self):
        # Compile the actual argument passed to wholeAlbums against the 7494 API.
        original = '\n'.join((sel.LIMIT, sel.DELETE, sel.CLICK, sel.DELEGATE))
        overlay = sel.shared(original)
        condition = overlay.split('wholeAlbums(result,photos.messages,', 1)[1].split(',', 1)[0].strip()
        self.assertIn('profileActivity.getMessagesController().isFrozen()', overlay)
        program = '''
class GridCheck {
    static final int FILTER_PHOTOS_AND_VIDEOS = 0;
    static class SharedMediaData {
        int filterType;
        boolean loadingAfterFastScroll;
    }
    final SharedMediaData photos = new SharedMediaData();
    boolean zoom;
    boolean isGridZooming() { return zoom; }
    boolean stable() { return ''' + condition + '''; }
    public static void main(String[] args) {
        GridCheck layout = new GridCheck();
        for (int mask = 0; mask < 8; mask++) {
            layout.zoom = (mask & 1) != 0;
            layout.photos.loadingAfterFastScroll = (mask & 2) != 0;
            layout.photos.filterType = mask >> 2;
            if (layout.stable() != (mask == 0)) throw new AssertionError(mask);
        }
        layout.zoom = layout.photos.loadingAfterFastScroll = false;
        layout.photos.filterType = FILTER_PHOTOS_AND_VIDEOS;
        if (!layout.stable()) throw new AssertionError("grid did not recover");
    }
}'''
        with tempfile.TemporaryDirectory() as work:
            path = pathlib.Path(work) / 'GridCheck.java'
            path.write_text(program, encoding='utf-8')
            subprocess.run(['javac', '-d', work, path], check=True)
            subprocess.run(['java', '-cp', work, 'GridCheck'], check=True)

    def test_viewer_boundary(self):
        old = sel.BATCH_START + '\n' + sel.BATCH_LIMIT + '\n' + sel.BATCH_END
        updated = sel.chat(old)
        self.assertIn('!makuExpandedSelectionValid()',updated)
        self.assertIn('MAKU_EXPANDED_SELECTION_LIMIT',updated)
        self.assertIn('expected.equals(makuViewerForwardSelection',updated)
        with self.assertRaises(ValueError):
            sel.chat(updated)
        with self.assertRaises(ValueError):
            sel.chat(old + old)

    def test_confirmation_does_not_send(self):
        updated = sel.viewer(sel.OPEN)
        self.assertIn('batch.size() <= 100',updated)
        self.assertIn('showAlertDialog',updated)
        self.assertIn('closePhoto(false, false)',updated)
        self.assertNotIn('.sendMessage(',updated)
        self.assertIn('makuForwardLargeViewerBatch',updated)
        with self.assertRaises(ValueError):
            sel.viewer(updated)

    def test_exact_media_landing(self):
        original = sel.LIMIT + '\n' + sel.DELETE + '\n' + sel.CLICK + '\n' + sel.DELEGATE
        updated = sel.shared(original)
        self.assertIn('!makuCanExtendMedia(message)',updated)
        self.assertIn('makuSameMediaSelection',updated)
        self.assertIn('dids.size() != 1',updated)
        self.assertIn('message != null',updated)
        self.assertIn('makuConfirmedSelection',updated)
        self.assertIn('isPeerNoForwards',updated)
        self.assertIn('media.deleted',updated)
        self.assertIn('selectedFiles[0].clone()',updated)
        self.assertNotIn('.sendMessage(',updated)
        for invalid in [original+original,original.replace(sel.LIMIT,''),updated]:
            with self.assertRaises(ValueError):
                sel.shared(invalid)

if __name__ == '__main__':
    unittest.main()
