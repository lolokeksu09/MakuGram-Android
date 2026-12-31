"""Consistency of the in-app release links, searchable controls and repository guides."""
from pathlib import Path
import re
import unittest

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / 'src/org/telegram/makugram'


class ReleaseSurface(unittest.TestCase):
    def test_release_docs_and_links(self):
        app = (SRC / 'VentryRelease.java').read_text(encoding='utf-8')
        version = re.search(r'String VERSION = "([0-9.]+)"', app)[1]
        readme = (ROOT / 'README.md').read_text(encoding='utf-8')
        self.assertIn('VentryGram-' + version + '-arm64.apk', readme)
        self.assertIn('## ' + version + '\n', (ROOT / 'CHANGELOG.md').read_text(encoding='utf-8'))
        for doc in [ROOT / 'README.md', ROOT / 'CHANGELOG.md', *(ROOT / 'docs').rglob('*.md')]:
            for link in re.findall(r'\]\(([^ )]+)\)', doc.read_text(encoding='utf-8')):
                if not link.startswith(('https://', 'http://', '#')):
                    self.assertTrue((doc.parent / link.split('#')[0]).exists(), (doc, link))
        settings = (SRC / 'MakuSettingsActivity.java').read_text(encoding='utf-8')
        links = re.findall(r'/blob/port/026-forward-without-author/([^"]+\.md)', settings)
        self.assertCountEqual(links, ['CHANGELOG.md', 'docs/PRIVACY.md'])
        for link in links:
            self.assertTrue((ROOT / link).is_file())

    def test_local_settings_tags(self):
        index = (SRC / 'VentrySearch.java').read_text(encoding='utf-8')
        targets = re.findall(r'new Entry\("([A-Z_]+)", "[^"]+", "[^"]+", "([^"]+)"\)', index)
        self.assertGreaterEqual(len(targets), 38)
        bindings = {'STUDIO': 'VentryStudio', 'BACKUP': 'VentryBackup', 'SUPPORT': 'VentrySupport',
                    'INSIGHTS': 'VentryInsights', 'DOWNLOADS': 'VentryDownloads', 'FOCUS': 'VentryFocus',
                    'CONTEXT': 'MakuSettingsActivity', 'UPDATES': 'MakuSettingsActivity',
                    'WORKSPACE': 'VentryChatActions'}
        delegated = {
            ('CONTEXT', 'v33-menu-first'): 'VentryPriority',
            ('WORKSPACE', 'v32-feed'): 'VentryDiscovery',
            ('WORKSPACE', 'v32-media'): 'VentryDiscovery',
            ('GHOST', 'v32-ghost-peers'): 'VentryGhostPeers',
            ('VAULT', 'v32-pin-policy'): 'VentryVault',
        }
        self.assertTrue(delegated.keys() <= set(targets))
        settings = (SRC / 'MakuSettingsActivity.java').read_text(encoding='utf-8')
        self.assertIn('case WORKSPACE: VentryDiscovery.render(this); VentryChatActions.render(this);', settings)
        self.assertIn('case VAULT: VentryVault.render(this);', settings)
        self.assertIn('VentryGhost.render(this);', settings)
        self.assertIn('VentryGhostPeers.render(page,p);', (SRC/'VentryGhost.java').read_text())
        for section, tag in targets:
            renderer = delegated.get((section, tag)) or bindings[section]
            source = (SRC / (renderer + '.java')).read_text(encoding='utf-8')
            if (section, tag) in delegated:
                self.assertIn('.setTag("' + tag + '")', source)
            if tag.startswith('studio-slider-'):
                self.assertIn(tag[-1], '0123')
                tag = 'studio-slider-'
            if tag.startswith('v30Work.'):
                self.assertIn('"v30Work."', source)
                tag = tag.split('.', 1)[1]
            self.assertIn('"' + tag + '"', source, (section, tag))

    def test_support_is_manual(self):
        src = (SRC / 'VentrySupport.java').read_text(encoding='utf-8')
        for forbidden in ('getCurrentUser(', 'getPhone(', 'getAll(', 'getClientUserId(',
                          'ACTION_SEND', 'openConnection(', 'sendRequest(', 'FileLog.'):
            self.assertNotIn(forbidden, src)
        self.assertLess(src.index('setMessage(preview)'), src.index('clipboard.setPrimaryClip'))
        self.assertIn('if (diagnostics.isChecked())', src)
        self.assertIn('if (environment.isChecked())', src)


if __name__ == '__main__':
    unittest.main()
