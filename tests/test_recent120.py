import pathlib
import re
import sqlite3
import unittest

root=pathlib.Path(__file__).resolve().parents[1]
src=(root/'src/org/telegram/makugram/RecentReads.java').read_text()


class RecentHistory(unittest.TestCase):
    def setUp(self):
        self.db=sqlite3.connect(':memory:')
        for stmt in re.findall(r'conn.execSQL\("([^"]+)"',src):
            self.db.execute(stmt)
        self.addCleanup(self.db.close)

    def test_removed_post_never_crosses_channels_or_accounts(self):
        records=[(5,-9,10),(5,-9,11),(5,-8,10),(6,-9,10)]
        self.db.executemany("INSERT INTO reads VALUES(?,?,?,1,'x')",records)
        clause=re.search(r'store.delete\("reads","([^"]+)"',src)[1]
        self.db.execute('DELETE FROM reads WHERE '+clause,(5,-9,10))
        self.assertCountEqual(self.db.execute("SELECT owner,peer,mid FROM reads").fetchall(),records[1:])
        clear=re.search(r'db\(\).delete\("reads","([^"]+)"',src)[1]
        self.db.execute('DELETE FROM reads WHERE '+clear,(5,))
        self.assertEqual(self.db.execute('SELECT owner,peer,mid FROM reads').fetchall(),[(6,-9,10)])

    def test_retention_and_cap_apply_to_one_owner(self):
        self.db.executemany("INSERT INTO reads VALUES(?,-1,?,?,'preview')",
                            [(1,i,i) for i in range(2200)]+[(2,1,1)])
        sql=re.search(r'db\(\).execSQL\("(DELETE FROM reads [^"]+)"',src)[1]
        self.db.execute(sql,(1,1,1))
        self.assertEqual(self.db.execute('SELECT count(*),min(mid) FROM reads WHERE owner=1').fetchone(),(2000,200))
        self.db.execute(sql,(1,2150,1))
        self.assertEqual(self.db.execute('SELECT count(*) FROM reads WHERE owner=1').fetchone(),(50,))
        self.assertEqual(self.db.execute('SELECT count(*) FROM reads WHERE owner=2').fetchone(),(1,))

    def test_channel_removal_and_same_millisecond_order(self):
        self.db.executemany("INSERT INTO reads VALUES(?,?,?,77,'preview')",
                            [(5,-9,10),(5,-9,11),(5,-8,10),(6,-9,10)])
        query=re.search(r'rawQuery\("(SELECT peer,mid,[^"]+)"',src)[1]
        self.assertEqual([r[:2] for r in self.db.execute(query,(5,))],[(-8,10),(-9,11),(-9,10)])
        where=re.search(r'forgetChannel.+?delete\("reads","([^"]+)"',src,re.S)[1]
        self.db.execute('DELETE FROM reads WHERE '+where,(5,-9))
        self.assertCountEqual(self.db.execute('SELECT owner,peer,mid FROM reads').fetchall(),
                              [(5,-8,10),(6,-9,10)])

    def test_previews_and_recording_guards(self):
        for token in ('ChatObject.getPublicUsername(chat)','msg.isPaid()','msg.hasMediaSpoilers()',
                      'TL_messageEntitySpoiler','channel(a,user,did)==null','!eligible(a,user,did,post)',
                      'getValidGroupedMessage(msg)','120000L : 3000L','token==revision(user)',
                      'avatar.setForUserOrChat(chat,fallback)','bound!=row || !valid.getAsBoolean()',
                      'MessagesStorage.getInstance(a).getMessage(row.peer,row.id)',
                      'channel(a,user,row.peer)==null','!eligible(a,user,row.peer,msg)',
                      'parent.getCurrentAccount()==a','!MakuSettings.streamerForAccount(c,a)',
                      'thumb.setImageDrawable(null)','source.id!=row.id'):
            self.assertIn(token,src)
        self.assertLess(src.index('previews.execute('),src.index('MessagesStorage.getInstance('))
        self.assertNotIn('.sendRequest(',src)
        self.assertIn('Math.min(900,raw.codePointCount(0,raw.length()))',src)


if __name__ == '__main__':
    unittest.main()
