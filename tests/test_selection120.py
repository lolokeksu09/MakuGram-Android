import pathlib, sys, unittest

sys.path.insert(0,str(pathlib.Path(__file__).resolve().parents[1] / 'scripts'))
import selection120 as sel


class ExtendedSelection(unittest.TestCase):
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
