"""Consistency of the in-app release links, searchable controls and repository guides."""
from pathlib import Path
import re
import unittest

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / 'src/org/telegram/ventrygram'


class ReleaseSurface(unittest.TestCase):
    def test_release_docs_and_links(self):
        app = (SRC / 'VentryRelease.java').read_text(encoding='utf-8')
        version = re.search(r'String VERSION = "([0-9.]+v)"', app)[1]
        readme = (ROOT / 'README.md').read_text(encoding='utf-8')
        self.assertIn('VentryGram-' + version + '-arm64.apk', readme)
        notes = (ROOT / 'CHANGELOG.md').read_text(encoding='utf-8')
        self.assertEqual(re.findall(r'^## (.+)$', notes, re.M), [version])
        self.assertIn(version, readme)
        self.assertNotRegex(readme + notes, r'(?<!GPL-)(?<!\d)[23]\.[0-9]')
        changes = (SRC / 'VentrySupport.java').read_text(encoding='utf-8')
        self.assertIn('VentryRelease.VERSION', changes.split('static void history(')[1])
        self.assertNotRegex(changes, r'"[0-9]+\.[0-9]+[^"]* · ')
        self.assertNotIn('История версий', changes)
        docs = [*ROOT.glob('*.md'), ROOT / 'src/README.md',
                *(ROOT / 'docs').rglob('*.md'), *(ROOT / 'quality').rglob('*.md')]
        for doc in docs:
            text = doc.read_text(encoding='utf-8')
            self.assertNotIn('makugram', text.casefold(), doc)
            links = re.findall(r'\]\(([^ )]+)\)', text)
            links += re.findall(r'<img\b[^>]*\bsrc="([^"]+)"', text)
            links += re.findall(r'<a\b[^>]*\bhref="([^"]+)"', text)
            for link in links:
                if not link.startswith(('https://', 'http://', '#')):
                    self.assertTrue((doc.parent / link.split('#')[0]).exists(), (doc, link))
        settings = (SRC / 'VentrySettingsActivity.java').read_text(encoding='utf-8')
        links = re.findall(r'/blob/main/([^"]+\.md)', settings)
        self.assertCountEqual(links, ['CHANGELOG.md', 'docs/PRIVACY.md'])
        for link in links:
            self.assertTrue((ROOT / link).is_file())

    def test_update_and_build_repository(self):
        slug = 'lolokeksu09/VentryGram'
        self.assertIn('https://api.github.com/repos/' + slug + '/releases/latest',
                      (SRC / 'PortUpdater.java').read_text(encoding='utf-8'))
        for name in ('feature_quality.py', 'owner_update.py', 'installed_preview.py', 'seal_test_candidate.sh'):
            self.assertIn(slug, (ROOT / 'scripts' / name).read_text(encoding='utf-8'), name)

    def test_local_settings_tags(self):
        index = (SRC / 'VentrySearch.java').read_text(encoding='utf-8')
        targets = re.findall(r'new Entry\("([A-Z_]+)", "[^"]+", "[^"]+", "([^"]+)"\)', index)
        self.assertGreaterEqual(len(targets), 38)
        bindings = {'STUDIO': 'VentryStudio', 'BACKUP': 'VentryBackup', 'SUPPORT': 'VentrySupport',
                    'INSIGHTS': 'VentryInsights', 'DOWNLOADS': 'VentryDownloads', 'FOCUS': 'VentryFocus',
                    'SIDE': 'VentryDialogs', 'CONTEXT': 'VentrySettingsActivity', 'UPDATES': 'VentrySettingsActivity',
                    'TRANSLATE': 'VentryChatActions', 'MESSAGES': 'VentryChatActions', 'MENU': 'VentryChatActions',
                    'FEEDS': 'VentryChatActions', 'DESIGN': 'VentrySettingsActivity', 'CLEAN':'VentrySettingsActivity',
                    'ABOUT': 'VentrySettingsActivity', 'HISTORY':'VentrySupport', 'DIAGNOSTICS':'VentryTools'}
        delegated = {
            ('SIDE', 'streamerShortcut'): 'VentryDialogs',
            ('NOTICES', 'v36-background-connection'): 'VentryDelivery',
            ('PERFORMANCE', 'check-options'): 'VentryTools',
            ('BACKUP', 'back-options'): 'VentryBackup',
            ('BACKUP', 'back-recent'): 'VentryBackup',
            ('CONTEXT', 'v33-menu-first'): 'VentryPriority',
            ('FEEDS', 'v32-feed'): 'VentryDiscovery',
            ('FEEDS', 'v31-subscriptions'): 'VentryDiscovery',
            ('FIND', 'v31-search'): 'VentryDiscovery',
            ('MEDIA', 'v32-media'): 'VentryDiscovery',
            ('VAULT', 'vault-folders'): 'VentryVault',
            ('VAULT', 'vault-choose'): 'VentryVault',
            ('GHOST', 'v32-ghost-peers'): 'VentryGhostPeers',
            ('VAULT', 'v32-pin-policy'): 'VentryVault',
        }
        self.assertTrue(delegated.keys() <= set(targets))
        settings = (SRC / 'VentrySettingsActivity.java').read_text(encoding='utf-8')
        self.assertIn('case WORKSPACE: VentryDiscovery.render(this); VentryChatActions.render(this);', settings)
        self.assertIn('case VAULT: VentryVault.render(this);', settings)
        self.assertIn('VentryGhost.render(this);', settings)
        self.assertIn('VentryGhostPeers.render(page,p);', (SRC/'VentryGhost.java').read_text())
        for section, tag in targets:
            renderer = delegated.get((section, tag)) or bindings[section]
            source = (SRC / (renderer + '.java')).read_text(encoding='utf-8')
            if tag == 'v30Work.color.':
                self.assertIn('host.chatThemes()', source)
                self.assertIn('VentryChatActions.themesRow(this)', settings)
                source = (SRC / 'VentryChatActions.java').read_text()
            if tag == 'v30Work.edits':
                self.assertIn('setTag(VentryEdits.KEY)', source)
                self.assertIn('"v30Work.edits"', (SRC / 'VentryEdits.java').read_text())
                continue
            if tag == 'studio-accent-0':
                self.assertIn('"studio-accent-" + id', source)
                continue
            if section == 'SIDE':
                self.assertIn('VentryDialogs.menu(this, getCurrentAccount(), tag)', settings)
                self.assertIn('list.findViewWithTag(target)', source)
                if tag == 'gridDefault120':
                    self.assertIn('option.setTag("gridDefault120")', source)
                else:
                    self.assertIn('check(list, "' + tag + '",', source)
                    self.assertIn('item.setTag(key)', source)
            elif (section, tag) in delegated:
                self.assertIn('.setTag("' + tag + '")', source)
            if tag.startswith('studio-slider-'):
                self.assertIn(tag[-1], '0123')
                tag = 'studio-slider-'
            if tag.startswith('v30Work.'):
                self.assertIn('"v30Work."', source)
                tag = tag.split('.', 1)[1]
            self.assertIn('"' + tag + '"', source, (section, tag))

    def test_menu_controls_have_real_targets(self):
        index = (SRC / 'VentrySearch.java').read_text(encoding='utf-8')
        for section, count in [('SIDE',21),('CONTEXT',58)]:
            rows = re.findall(r'new Entry\("' + section + r'", "[^"]+", "[^"]+", "([^"]+)"\)', index)
            self.assertEqual(len(set(rows)), count, section)
            self.assertEqual(len(rows), count)
        settings = (SRC / 'VentrySettingsActivity.java').read_text()
        self.assertIn('tag.startsWith("hideSelection")',settings)
        self.assertIn('tag.startsWith("format_")',settings)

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
