# SPDX-License-Identifier: GPL-3.0-only
"""Regression checks for the native Telegram settings surface."""
from pathlib import Path
import sys
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "scripts"))
from apply_overlay import PHONE, ROW, SWITCH, patch_settings
from ventry_build import VERSION
from ventry_native_settings import settings


class NativeSettingsTest(unittest.TestCase):
    def setUp(self):
        self.base = patch_settings('\n'.join((
            PHONE, '            sb.append(" • @").append(username);',
            '            versionView.setText(getVersionName());',
            '        versionView.setText(getVersionName());',
            '        versionView.setOnClickListener(v -> {',
            '            presentFragment(new DebugSettingsActivity());',
            '        });', ROW, SWITCH,
            '    private boolean onLongClick(UItem item, View view, int position, float x, float y) {',
            '        if (item.object instanceof TLGen_AttachMenuBot_attachMenuBot) {',
        )))

    def test_isolated_native_card_and_footer(self):
        result = settings(self.base)
        self.assertEqual(result.count(f'versionView.setText("VentryGram {VERSION}");'), 2)
        self.assertNotIn('versionView.setText(getVersionName())', result)
        self.assertIn('presentFragment(new DebugSettingsActivity());', result)
        self.assertIn('hidePhoneInSettings(', result)
        self.assertEqual(result.count('SettingCell.Factory.of(19001,'), 1)
        self.assertIn('VentryStyle.accent(currentAccount)', result)
        self.assertIn('items.add(UItem.asShadow(null));\n' + ROW, result)
        self.assertIn('presentSettingFragment(maku);', result)

    def test_shortcuts_check_identity_and_leave_other_rows_alone(self):
        result = settings(self.base)
        self.assertIn('item.id == 19001 && item.iconResId == R.drawable.ventry_glyph', result)
        self.assertIn('if (item.object instanceof TLGen_AttachMenuBot_attachMenuBot)', result)
        for option in ('DESIGN', 'UPDATES'):
            self.assertIn(f'openVentrySection(owner, "{option}")', result)
        for guard in ('isPaused()', 'getParentActivity() == null', 'owner <= 0',
                      'getUserConfig().getClientUserId() != owner', 'currentAccount != UserConfig.selectedAccount'):
            self.assertLess(result.index(guard), result.index('VentrySettingsActivity.forSection('))

    def test_refuse_drift_or_double_patch(self):
        for changed in (self.base.replace('19001', '19002'), self.base.replace('getVersionName()', 'null'),
                        self.base.replace('boolean onLongClick(', 'boolean changed('), settings(self.base)):
            with self.assertRaises(ValueError):
                settings(changed)


if __name__ == '__main__':
    unittest.main()
