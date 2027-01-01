"""Run the actual Android-free label matcher and check binding to the UI."""
from pathlib import Path
import re
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / 'src/org/telegram/ventrygram'


class VentrySearchTest(unittest.TestCase):
    def test_queries(self):
        with tempfile.TemporaryDirectory() as work:
            probe = Path(work) / 'Probe.java'
            probe.write_text(PROBE, encoding='utf-8')
            index = (SRC / 'VentrySearch.java').read_text(encoding='utf-8')
            entries = re.findall(r'new Entry\("([^"]+)", "([^"]+)", "([^"]+)"(?:, "([^"]+)")?\)', index)
            self.assertGreater(len(entries), 250)
            backup = (SRC / 'VentryBackup.java').read_text(encoding='utf-8')
            profiles = backup.split('String[] names = {', 1)[1].split('};', 1)[0]
            names = re.findall(r'host.tr\("([^"]+)", "([^"]+)"\)', profiles)
            self.assertEqual(len(names), 3)
            entries.extend(("BACKUP", ru, en, "back-options") for ru, en in names)
            matrix = Path(work) / 'labels.tsv'
            matrix.write_text(''.join('\t'.join(entry) + '\n' for entry in entries), encoding='utf-8')
            subprocess.run(['javac', '--release', '17', '-encoding', 'UTF-8', '-d', work,
                            str(SRC / 'SettingsCategorySearch.java'), str(SRC / 'VentrySearch.java'),
                            str(ROOT / 'tests/org/telegram/ventrygram/SettingsCategorySearchTest.java'),
                            str(probe)], check=True)
            for main in ('SettingsCategorySearchTest', 'Probe'):
                subprocess.run(['java', '-ea', '-cp', work, 'org.telegram.ventrygram.' + main, str(matrix)], check=True)

    def test_all_persistent_switches_indexed(self):
        index = (SRC / 'VentrySearch.java').read_text(encoding='utf-8')
        source = (SRC / 'VentrySettingsActivity.java').read_text(encoding='utf-8')
        pages = set(re.search(r'enum Page\s*\{([^}]+)', source).group(1).replace(',', ' ').split())
        rows = re.findall(r'new Entry\("([^"]+)", "([^"]+)", "([^"]+)"(?:, "[^"]+")?\)', index)
        self.assertEqual(len(rows), len(set(rows)))
        self.assertFalse(set(page for page, _, _ in rows) - pages)
        labels = {(ru, en) for _, ru, en in rows}
        source += (SRC / 'VentryDialogs.java').read_text(encoding='utf-8')
        source += (SRC / 'VentryTools.java').read_text(encoding='utf-8')
        pattern = (r'(?:toggle\(tr\(|instant\("\w+",\s*(?:true|false),\s*|typingTitle = tr\('
                   r'|styleOption\(prefs, "\w+", |option\([A-Z]+, |check\(list, "\w+", tr\()'
                   r'"([^"]+)",\s*"([^"]+)"')
        switches = set(re.findall(pattern, source))
        self.assertGreater(len(switches), 100)
        self.assertFalse(switches - labels, switches - labels)

    def test_quick_actions_wiring(self):
        src = (SRC / 'VentryDialogs.java').read_text(encoding='utf-8')
        for anchor in ('this::quickActions', 'VentryProfiles.apply(account, owner, key)',
                       'VentryProfiles.timer(account, owner, 30)', 'VentryProfiles.timer(account, owner, 0)',
                       'deadline == VentryProfiles.deadline(account, owner)', 'this::refresh, "DOWNLOADS"',
                       'this::refresh, "PROFILES"', 'if (!valid()) return;',
                       'if ("archiveShortcut".equals(key) && p.getBoolean("v3CleanArchive", false)) return false;'):
            self.assertIn(anchor, src)
        for key in ('normal', 'private', 'streamer'):
            self.assertIn('preset("' + key + '",', src)


PROBE = r"""
package org.telegram.ventrygram;

class Probe {
    static void first(String query, boolean ru, String section, String label) {
        var hits = VentrySearch.hits(query, ru);
        assert !hits.isEmpty() : query;
        assert hits.size() <= 5;
        assert hits.get(0)[0].equals(section) : query + " -> " + hits.get(0)[0];
        assert hits.get(0)[1].equals(label) : query + " -> " + hits.get(0)[1];
    }
    public static void main(String[] args) throws Exception {
        for (String line : java.nio.file.Files.readAllLines(java.nio.file.Path.of(args[0]))) {
            String[] entry = line.split("\t", -1);
            for (int i=1;i<=2;i++) {
                String query = entry[i];
                assert VentrySearch.hits(query,i==1).stream().anyMatch(hit -> entry[0].equals(hit[0]) &&
                        (entry[3].isEmpty() ? query.equals(hit[1]) : entry[3].equals(hit[2]))) : line;
            }
        }
        for (boolean ru : new boolean[]{true,false}) {
            for (String q : new String[]{"Экономия заряда","Плавная прокрутка","Battery saver","Smooth scrolling",
                    "экономия зар","плавная про","battery sav","smooth scro"}) {
                var hits = VentrySearch.hits(q,ru);
                assert !hits.isEmpty() && "back-options".equals(hits.get(0)[2]) : q;
            }
            for (String q : new String[]{"Выбрать защищённые чаты", "Choose protected chats", "выбрать защищ", "choose prot"}) {
                var hits = VentrySearch.hits(q,ru);
                assert !hits.isEmpty() && "vault-choose".equals(hits.get(0)[2]) : q;
            }
            var report = VentrySearch.hits("Report",ru);
            assert report.size() >= 2 && "menuHide23".equals(report.get(0)[2]);
            assert "hideMenuReport".equals(report.get(1)[2]);
            assert !report.get(0)[3].equals(report.get(1)[3]);
            assert "menuHide23".equals(VentrySearch.hits("Пожаловаться",ru).get(0)[2]);
            assert "hideMenuReport".equals(VentrySearch.hits("Жалоба",ru).get(0)[2]);
        }
        first("Лента каналов", false, "FEEDS", "Channel feed");
        first("Медиа по размеру", false, "MEDIA", "Media gallery");
        first("Невидимка по чатам", false, "GHOST", "Ghost by chat");
        first("Порядок вкладок", false, "STUDIO", "Tab order");
        assert "studio-nav-icons".equals(VentrySearch.hits("Значки панели", true).get(0)[2]);
        assert "v32-pin-policy".equals(VentrySearch.hits("Vault PIN", true).get(0)[2]);
        first("умные папки", false, "FEEDS", "Smart folders");
        first("История версий", false, "HISTORY", "Current release");
        first("Version history", true, "HISTORY", "Текущая версия");
        first("Текущая версия", false, "HISTORY", "Current release");
        first("сброс настроек", false, "BACKUP", "Reset settings");
        first("quick switch", true, "BACKUP", "Переключить набор");
        first("Message gap", true, "STUDIO", "Интервал сообщений");
        assert "studio-hex".equals(VentrySearch.hits("hex", true).get(0)[2]);
        assert "format_copy".equals(VentrySearch.hits("Copy in editor", false).get(0)[2]);
        first("AMOLED", true, "DESIGN", "Чёрный фон AMOLED");
        first("amoeld", false, "DESIGN", "AMOLED black");
        first("фьщдув", false, "DESIGN", "AMOLED black");
        first("черный фон", false, "DESIGN", "AMOLED black");
        first("ghjxntybt", true, "GHOST", "Скрывать прочтение и прослушивание");
        first("ghots mode", false, "GHOST", "Full ghost mode");
        first("ghost", false, "GHOST", "Full ghost mode");
        first("скрывть прочтение", true, "GHOST", "Скрывать прочтение и прослушивание");
        first("прочтениее", false, "GHOST", "Hide read and played receipts");
        first("облегченый", false, "PERFORMANCE", "Lite mode");
        first("hd фото", false, "MEDIA", "HD photos by default");
        first("style profile", true, "DESIGN", "Стиль профиля");
        first("архив убрать", false, "CLEAN", "Remove archive shortcut");
        first("плитками", false, "SIDE", "Use grid as default chat view");
        first("check daily", true, "UPDATES", "Проверять раз в сутки");
        assert SettingsCategorySearch.matches(SettingsCategorySearch.aliases("DESIGN"), "AMOLED");
        assert SettingsCategorySearch.matches(SettingsCategorySearch.aliases("PROFILES"), "таймре");
        assert VentrySearch.hits("show", false).size() == 5;
        assert VentrySearch.hits("несуществующийпереключатель", false).isEmpty();
        assert VentrySearch.hits(null, true).isEmpty();
        assert VentrySearch.hits("   /  ", true).isEmpty();
        assert VentrySearch.hits("x".repeat(4096), true).isEmpty();
        var copy = VentrySearch.hits("AMOLED", false);
        copy.get(0)[0] = "changed";
        first("AMOLED", false, "DESIGN", "AMOLED black");
    }
}
"""


if __name__ == '__main__':
    unittest.main()
