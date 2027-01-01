"""Navigation contract, bilingual search and restore of shortcuts from the 3.3 menu."""
from pathlib import Path
import re
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / 'src/org/telegram/ventrygram'

class Settings34(unittest.TestCase):
    def test_sections_and_old_pins(self):
        src = (SRC / 'VentrySettingsActivity.java').read_text()
        home = src[src.index('group(tr("Закреплено"'):src.index('loadPins(prefs);')]
        groups = home.split('group(tr(')[2:]
        expected = [['GHOST','STREAMER','VAULT','HIDDEN_DIALOGS','PRIVACY'],
                    ['STUDIO','PROFILE','MENU'],
                    ['MESSAGES','TRANSLATE','FEEDS','FIND','NOTICES','MODERATION'],
                    ['MEDIA','DOWNLOADS','BACKUP'],
                    ['PERFORMANCE','INSIGHTS','ABOUT']]
        self.assertEqual([re.findall(r'Page\.([A-Z_]+), 0x', block) for block in groups], expected)
        self.assertIn('row.group == 0',src)
        self.assertIn('pins.contains(row.key)',src)
        self.assertNotIn('persist(compact, "compactChatList")',src)
        self.assertEqual(src.count('putInt("v3Accent"'),0)
        self.assertEqual((SRC / 'VentryStudio.java').read_text().count('putInt("v3Accent"'),1)

    def test_actual_index(self):
        with tempfile.TemporaryDirectory() as work:
            probe = Path(work)/'Settings34Probe.java'
            probe.write_text(PROBE)
            subprocess.run(['javac','--release','17','-encoding','UTF-8','-d',work,probe]+
                [SRC/(name+'.java') for name in ('SettingsCategorySearch','VentrySearch','VentryShortcuts','VentryBackupData')], check=True)
            subprocess.run(['java','-ea','-cp',work,'org.telegram.ventrygram.Settings34Probe'], check=True)

    def test_currency_result_tags_in_android_probe(self):
        # Exercise the actual row tag expression and index. Keep the offline
        # Android check tied to both specific actions, even when a label repeats.
        ui = (SRC / 'VentrySettingsActivity.java').read_text()
        expression = re.search(r'label\.setTag\(("v3-hit-".*?)\);', ui).group(1)
        device = (ROOT / 'tests/offline/PrivacyCheck.java').read_text()
        currency = device.split('search.setText("Конвертер валют");')[1].split('"-search".equals')[0]
        tags = re.findall(r'findViewWithTag\("(v3-hit-[^"]+)"\)', currency)
        self.assertEqual(len(tags), 2)
        java = """package org.telegram.ventrygram;
class ResultTags {
    enum Page { MESSAGES, CONTEXT }
    public static void main(String[] args) {
        for (boolean ru : new boolean[]{true,false}) {
            var results = VentrySearch.hits(ru ? "Конвертер валют" : "Currency converter",ru);
            assert results.size()>=2;
            for (int i=0;i<2;i++) {
                String[] hit = results.get(i);
                Page section = Page.valueOf(hit[0]);
                String id = """ + expression + """;
                assert id.equals(args[i]) : id + " vs " + args[i];
            }
        }
    }
}"""
        with tempfile.TemporaryDirectory() as work:
            probe = Path(work)/'ResultTags.java'
            probe.write_text(java)
            subprocess.run(['javac','--release','17','-d',work,probe,SRC/'SettingsCategorySearch.java',
                            SRC/'VentrySearch.java'],check=True)
            subprocess.run(['java','-ea','-cp',work,'org.telegram.ventrygram.ResultTags',*tags],check=True)

    def test_history_status_row(self):
        # Compile the actual row against the host signature and require a non-heading status.
        host=(SRC/'VentrySettingsActivity.java').read_text()
        actions=(SRC/'VentryChatActions.java').read_text()
        signature=re.search(r'TextView label\([^)]+\)',host).group()
        row=re.search(r'page\.label\(editSummary\(page\).*?;',actions).group()
        code="""
        class HistoryRow {
            static class TextView { String tag; void setTag(String value){ tag=value; } }
            TextView view = new TextView();
            String editSummary(HistoryRow page){ return "status"; }
            %s {
                assert !heading && "status".equals(text);
                return view;
            }
            void render(HistoryRow page) { %s }
            public static void main(String[] args) {
                HistoryRow page = new HistoryRow();
                page.render(page);
                assert "edits-summary".equals(page.view.tag);
            }
        }
        """ % (signature, row)
        with tempfile.TemporaryDirectory() as work:
            probe=Path(work)/'HistoryRow.java'
            probe.write_text(code)
            subprocess.run(['java','-ea','--source','17',probe],check=True)
        self.assertIn('form.findViewWithTag("edits-summary")', actions)
        self.assertIn('summary.setText(editSummary(page))', actions)

    def test_independent_saves(self):
        src=(SRC/'VentrySettingsActivity.java').read_text()
        currency=src.split('button(tr("Сохранить валюты",',1)[1].split('}).setTag("save-',1)[0]
        rules=src.split('button(tr("Сохранить правила",',1)[1].split('}).setTag("save-',1)[0]
        for body,key,validation,field in [(currency,'currencyConverterTargets','validatedTargets','currencyTargets'),
                                          (rules,'spamKeywords','validateDraft','rules')]:
            self.assertLess(body.index(validation),body.index('putString("'+key+'"'))
            self.assertIn('track('+field+')',body)
            self.assertIn('accountValid()',body)
            self.assertNotIn('finishFragment()',body)
        self.assertNotIn('SpamFilter',currency)
        self.assertNotIn('currencyTargets',rules)

PROBE = r"""
package org.telegram.ventrygram;
import java.util.*;
import java.io.*;
class Settings34Probe {
    static void first(String term,String page, String tag) {
        var list=VentrySearch.hits(term,true);
        assert !list.isEmpty() : term;
        var hit=list.get(0);
        assert page.equals(hit[0]) && tag.equals(hit[2]) : term+" "+Arrays.toString(hit);
    }
    public static void main(String[] args) throws Exception {
        first("What's new","ABOUT","about-history");
        first("What’s new","ABOUT","about-history");
        first("Управление каналами","FEEDS","v31-subscriptions");
        first("Лента каналов","FEEDS","v32-feed");
        first("Умные папки","FEEDS","v30Work.filters");
        first("Сообщения, файлы и ссылки","FIND","v31-search");
        first("Шаблоны ответов","MESSAGES","v30Work.templates");
        first("Закладки сообщений","MESSAGES","v30Work.bookmarks");
        first("История правок","MESSAGES","v30Work.edits");
        first("Темы отдельных чатов","STUDIO","v30Work.color.");
        first("Автоперевод чатов","TRANSLATE","v33AutoTranslate");
        first("Переводчик","TRANSLATE","v30Work.translator");
        first("Язык перевода","TRANSLATE","v30Work.target");
        first("Свайп для ответа","MENU","v30Swipe");
        first("Двойное касание","MENU","v30Tap");
        first("Команда при удержании","MENU","v30Work.hold");
        for (String term : new String[]{"Медиа по размеру и дате","Галерея по размеру и дате","Медиагалерея","Gallery by size and date","Media gallery"})
            first(term,"MEDIA","v32-media");
        first("Компактный список чатов","STUDIO","studio-density");
        first("Секретные папки в архиве","VAULT","vault-folders");
        first("Управление кэшем","DOWNLOADS","downloads-cache");
        first("Измерить плавность за 20 секунд","DIAGNOSTICS","diagnostics-measure");
        assert Arrays.deepEquals(VentrySearch.hits("кеш",true).toArray(),VentrySearch.hits("кэш",true).toArray());
        for (String s : new String[]{"Конвертер валют","Переслать без автора","Включено","Currency converter","Forward without author","Enabled"}) {
            for (boolean ru : new boolean[]{true,false}) {
                var hits=VentrySearch.hits(s,ru);
                assert hits.size()>=2 : s;
                assert !hits.get(0)[0].equals(hits.get(1)[0]) : s;
                assert !hits.get(0)[3].equals(hits.get(1)[3]) : s;
            }
        }
        assert VentryShortcuts.DEFAULT.equals("CONTROL,GHOST,STUDIO,FEED");
        for (String pins : new String[]{"DESIGN,APPEARANCE,STUDIO,CLEAN","FOCUS,DIAGNOSTICS,SUPPORT,UPDATES",
                "SIDE,CONTROL,WORKSPACE,FAVORITES","MENU,TRANSLATE,FEEDS,FIND","TOOLS,PROFILES,LIVE,RECENT"}) {
            for (String shortcuts : new String[]{"ACTIONS,CONTROL,STUDIO,WORKSPACE",VentryShortcuts.DEFAULT}) {
                var m=Map.<String,Object>of("pinnedSettingsSections",pins,VentryShortcuts.KEY,shortcuts);
                assert VentryBackupData.decode(new ByteArrayInputStream(VentryBackupData.encode(m))).equals(m);
            }
        }
    }
}
"""

if __name__ == '__main__':
    unittest.main()
