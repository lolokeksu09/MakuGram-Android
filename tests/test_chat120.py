import pathlib
import sys
import unittest

sys.path.insert(0,str(pathlib.Path(__file__).resolve().parents[1] / 'scripts'))
import chat120


class HistorySelection(unittest.TestCase):
    def test_controller_only_splits_regular_first_dispatch(self):
        changed=chat120.controller(chat120.DECL)
        for token in ('!movedToScheduled', '!cacheOnly', 'taskId == 0', 'taskRequest == null',
                      'mode == ChatActivity.MODE_DEFAULT', 'encryptedChat == null', 'randoms == null',
                      '!DialogObject.isEncryptedDialog(dialogId)', 'messages.size() <= 1000',
                      'increaseMessageSelectLimit', 'deleteBatches(messages)', 'dialogId, topicId, forAll, mode'):
            self.assertIn(token,changed)
        for case in ('',chat120.DECL*2):
            with self.assertRaises(ValueError):
                chat120.controller(case)

    def test_native_alert_receives_only_snapshot(self):
        source=chat120.LARGE
        self.assertIn('if (!makuCanDeleteSelection())',source)
        self.assertIn('selectedMessagesIds[0].clone()',source)
        self.assertIn('AlertsCreator.createDeleteMessagesAlert',source)
        self.assertIn('mergeDialogId, null, snapshot, null',source)
        self.assertNotIn('.deleteMessages(',source)
        self.assertNotIn('.sendRequest(',source)


if __name__ == '__main__':
    unittest.main()
