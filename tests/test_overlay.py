#!/usr/bin/env python3
import sys, pathlib, unittest
sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1] / 'scripts'))
from apply_overlay import patch_settings, ROW, SWITCH, PHONE
class OverlayTest(unittest.TestCase):
    def fixture(self):
        # Exact anchors inspected from upstream, not the full source or a compile test.
        return '\n'.join([ROW, SWITCH, PHONE, '            sb.append(" • @").append(username);'])
    def test_hooks(self):
        result = patch_settings(self.fixture())
        self.assertIn('SettingCell.Factory.of(19001,', result)
        self.assertIn('case 19001:', result)
        self.assertIn('getUserConfig().getClientUserId()', result)
        self.assertIn('MakuSettings.hidePhoneInSettings', result)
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
if __name__ == '__main__': unittest.main()
