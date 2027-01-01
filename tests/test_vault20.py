# SPDX-License-Identifier: GPL-3.0-only
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / 'src/org/telegram/ventrygram'
sys.path.insert(0, str(ROOT / 'scripts'))
import media120
import vault20


class Vault20(unittest.TestCase):
    def test_fragment_identity_account_relock_and_peer_projection(self):
        java = """package org.telegram.ventrygram;
import java.util.*;
public class VaultTest {
    public static void main(String[] args) {
        Object screen = new Object();
        VentryVaultPolicy.Grant<Object> grant = new VentryVaultPolicy.Grant<>(screen, 1, 200L, -987L);
        assert grant.permits(screen, 1, 200L, -987L, false);
        assert !grant.permits(screen, 0, 200L, -987L, false);
        assert !grant.permits(screen, 1, 201L, -987L, false);
        assert !grant.permits(screen, 1, 200L, 987L, false);
        assert !grant.permits(screen, 1, 200L, -987L, true);
        assert !grant.permits(new Object(), 1, 200L, -987L, false);
        grant.revoke();
        assert !grant.permits(screen, 1, 200L, -987L, false);
        assert !grant.permits(null, 1, 200L, -987L, false);
        Set<String> legacy = Collections.singleton("7");
        Set<String> vault = Collections.singleton("-987");
        Set<String> joined = VentryVaultPolicy.combine(legacy, vault);
        assert joined.size() == 2 && joined.contains("7") && joined.contains("-987");
        assert legacy.size() == 1 && vault.size() == 1;
        assert VentryVaultPolicy.combine(Collections.emptySet(), vault).equals(vault);
        assert VentryVaultPolicy.combine(legacy, Collections.emptySet()).equals(legacy);
        assert VentryVaultPolicy.combine(vault, vault).size() == 1;
        assert VentryVaultPolicy.fresh(1,120001);
        assert !VentryVaultPolicy.fresh(1,120002);
        assert !VentryVaultPolicy.fresh(100,50);
        assert !VentryDialogPolicy.folderCandidate(200, 200, true, false);
        assert !VentryDialogPolicy.folderCandidate(200, 777000, true, false);
        assert !VentryDialogPolicy.folderCandidate(200, -987, true, true);
        assert VentryDialogPolicy.folderCandidate(200, -987, true, false);
    }
}"""
        with tempfile.TemporaryDirectory() as work:
            runner = Path(work) / 'VaultTest.java'
            runner.write_text(java, encoding='utf-8')
            subprocess.run(['javac', '-d', work, SRC / 'VentryVaultPolicy.java',
                            SRC / 'VentryDialogPolicy.java', runner], check=True)
            subprocess.run(['java', '-ea', '-cp', work, 'org.telegram.ventrygram.VaultTest'], check=True)

    def test_integration_fail_closed_and_preserve_legacy(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            stage = root / vault20.PACKAGE
            stage.mkdir(parents=True)
            dialogs = stage / 'VentryDialogs.java'
            settings = stage / 'VentrySettingsActivity.java'
            before = (SRC / dialogs.name).read_text(encoding='utf-8')
            dialogs.write_text(before, encoding='utf-8')
            original = (SRC / settings.name).read_text(encoding='utf-8')
            settings.write_text(original, encoding='utf-8')
            # If the result dispatcher is missing, neither file is patched.
            with self.assertRaises(ValueError):
                vault20.apply(root)
            self.assertEqual(dialogs.read_text(encoding='utf-8'), before)
            settings.write_text(media120.patch(original, media120.SETTINGS), encoding='utf-8')
            vault20.apply(root)
            d = dialogs.read_text(encoding='utf-8')
            s = settings.read_text(encoding='utf-8')
            self.assertIn('VentryVaultPolicy.combine(folders, VentryVault.ids(p))', d)
            self.assertIn('VentryVault.lock();', d)
            self.assertIn('VentryVault.cancelChallenge();', d)
            self.assertLess(d.index('return VentryVault.canStay('), d.index('VentryDialogPolicy.Access access = grants.get(page)'))
            self.assertLess(d.index('VentryVault.denied();'), d.index('self.pin(folder'))
            self.assertIn('putStringSet(SECRET, total)', d)
            self.assertIn('VentryVault.result(this, requestCode, resultCode)', s)
            self.assertEqual(s.count('VentryVault.destroy(this)'), 2)
            self.assertEqual(s.count('VentryVault.pause(this)'), 1)
            self.assertEqual(s.count('VentryVault.resume(this)'), 1)
            with self.assertRaises(ValueError):
                vault20.apply(root)

    def test_authentication_and_no_credential_storage(self):
        text = (SRC / 'VentryVault.java').read_text(encoding='utf-8')
        tools = (SRC / 'VentryChatActions.java').read_text(encoding='utf-8')
        self.assertIn('FLAG_SECURE', tools)
        self.assertIn('Rules.privacyChanged(key) && d.isShowing()', tools)
        self.assertIn('!SharedConfig.isWaitingForPasscodeEnter', text)
        self.assertIn('target.setCurrentAccount(account)', text)
        for anchor in ('VentryChatActions.protectDialog(next, prefs)', 'createConfirmDeviceCredentialIntent', 'onAuthenticationSucceeded',
                       'code != Activity.RESULT_OK', 'challenge != pending', 'content.get() == host.content',
                       'VentrySettings.matchesHiddenPeer', 'notifications.hideNotifications()'):
            self.assertIn(anchor, text)
        self.assertNotIn('sendRequest(', text)
        self.assertNotIn('putString(', text)
        self.assertNotIn('ventryVaultPeers20', (SRC / 'VentryBackupData.java').read_text(encoding='utf-8'))


if __name__ == '__main__':
    unittest.main()
