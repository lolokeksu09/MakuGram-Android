# SPDX-License-Identifier: GPL-3.0-only
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / 'src/org/telegram/ventrygram'
sys.path.insert(0, str(ROOT / 'scripts'))
import discovery31


class SearchForm36(unittest.TestCase):
    def test_blank_text_and_filter_only_search(self):
        with tempfile.TemporaryDirectory() as work:
            probe = Path(work) / 'Search.java'
            probe.write_text('''package org.telegram.ventrygram;
class Search {
    public static void main(String[] args) {
        assert !DiscoveryPolicy.canSearch(false, "", 0, false);
        assert !DiscoveryPolicy.canSearch(false, "  ", 0, false);
        assert DiscoveryPolicy.canSearch(true, "", 0, false);
        assert DiscoveryPolicy.canSearch(false, "отчёт", 0, false);
        assert DiscoveryPolicy.canSearch(false, "", 0, true);
        for (int type = 1; type <= 5; type++) assert DiscoveryPolicy.canSearch(false, "", type, false);
    }
}''', encoding='utf-8')
            subprocess.run(['javac','--release','17','-d',work,SRC/'DiscoveryPolicy.java',probe],check=True)
            subprocess.run(['java','-ea','-cp',work,'org.telegram.ventrygram.Search'],check=True)
        s = (SRC / 'VentryDiscovery.java').read_text()
        self.assertLess(s.index('DiscoveryPolicy.canSearch('),s.index('dialog.dismiss();',s.index('DiscoveryPolicy.canSearch(')))
        self.assertIn('query.setError(',s)

    def test_back_can_collapse_filter_only_search(self):
        with tempfile.TemporaryDirectory() as work:
            ui = Path(work) / discovery31.JAVA / 'ui'
            (ui / 'Adapters').mkdir(parents=True)
            (ui / 'Adapters/FiltersView.java').write_text('    public static class DateData {')
            page = ui / 'DialogsActivity.java'
            page.write_text('            showSearch(true, false, false);\n            fragmentSearchField.editText.setText(searchString);')
            discovery31.apply(Path(work))
            output = page.read_text()
        # The first showSearch consumes initialSearchType. The watcher normally
        # expands on a non-empty text transition, which never happens here.
        self.assertIn('fragmentSearchFieldWatcher.toggleSearch(true)', output)
        self.assertIn('searchString.isEmpty()',output)
        self.assertLess(output.index('showSearch('),output.index('fragmentSearchFieldWatcher.toggleSearch(true)'))
        self.assertLess(output.index('fragmentSearchFieldWatcher.toggleSearch(true)'),output.index('addSearchFilter('))
        self.assertLess(output.index('addSearchFilter('),output.index('editText.setText('))


if __name__ == '__main__':
    unittest.main()
