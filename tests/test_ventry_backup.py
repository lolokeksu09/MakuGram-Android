# SPDX-License-Identifier: GPL-3.0-only
import pathlib
import subprocess
import tempfile
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
PACKAGE = pathlib.Path('org/telegram/ventrygram')

class VentryBackupTests(unittest.TestCase):
    def test_strict_codec(self):
        with tempfile.TemporaryDirectory() as work:
            subprocess.run(['javac', '--release', '17', '-encoding', 'UTF-8', '-d', work,
                            ROOT / 'src' / PACKAGE / 'VentryShortcuts.java',
                            ROOT / 'src' / PACKAGE / 'VentryBackupData.java',
                            ROOT / 'tests' / PACKAGE / 'VentryBackupDataTest.java'], check=True)
            subprocess.run(['java', '-cp', work, 'org.telegram.ventrygram.VentryBackupDataTest'], check=True)

    def test_document_picker_is_local_and_scoped(self):
        source = (ROOT / 'src' / PACKAGE / 'VentryBackup.java').read_text(encoding='utf-8')
        for required in ('Intent.ACTION_OPEN_DOCUMENT', 'Intent.ACTION_CREATE_DOCUMENT',
                         'Intent.EXTRA_LOCAL_ONLY', 'DocumentsContract.isDocumentUri',
                         'host.accountValid()', 'UserConfig.selectedAccount', 'session.owner',
                         'session.page.get()', 'setPositiveButton(', 'setNegativeButton(',
                         'VentryBackupData.decode(', 'openOutputStream(', 'openInputStream('):
            self.assertIn(required, source)
        for forbidden in ('getStringExtra(', 'new File(', 'takePersistableUriPermission',
                          'getPersistedUriPermissions', '.clear()', 'requestPermissions('):
            self.assertNotIn(forbidden, source)
        overlay = (ROOT / 'scripts/media120.py').read_text(encoding='utf-8')
        self.assertIn('VentryBackup.result(this,requestCode,resultCode,data)', ''.join(overlay.split()))

if __name__ == '__main__':
    unittest.main()
