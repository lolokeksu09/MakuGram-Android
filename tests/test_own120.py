"""Own-message queue logic, server revalidation and overlay invariants. No live account."""
import pathlib
import subprocess
import sys
import tempfile
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
import own120

SRC = ROOT / 'src/org/telegram/makugram'
JAVA = (SRC / 'OwnHistory.java').read_text(encoding='utf-8')


class OwnHistoryTest(unittest.TestCase):
    def test_exact_ledger(self):
        # Compile the actual Android-independent nested class, without an Android SDK.
        a = JAVA.index('    static final class Ledger {')
        b = JAVA.index('    private static final Set<String> WRITES', a)
        code = '''package org.telegram.makugram;
import java.util.*;
public class OwnLedgerCheck {
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }
''' + JAVA[a:b] + '''
    public static void main(String[] args) {
        Ledger l = new Ledger();
        check(!l.add(-1, 200, 0) && !l.add(1, 0, 0));
        check(l.add(9, 100, 8) && l.add(9, 100, 8) && l.ordered.size()==1);
        check(!l.add(9, 100, 9) && !l.add(9, 101, 8));
        check(!l.same(10,100,8) && !l.same(9,100,-1) && l.same(9,100,8));
        check(l.advance(101) && !l.advance(101) && !l.advance(201) && !l.advance(0) && l.advance(45));
        check(l.pages==2 && l.cursor==45);
        Ledger cap = new Ledger();
        for (int i=0;i<100;i++) check(cap.advance(101-i));
        check(!cap.advance(1));
        try { l.batch(); throw new AssertionError(); } catch(IllegalStateException expected) {}
        for (int i=1;i<=1000;i++) if (i!=9) check(l.add(i, i, 0));
        check(!l.add(1001,1001,0) && l.ordered.size()==1000);
        l.sealed = true;
        check(!l.add(1001,1001,0) && !l.advance(10));
        ArrayList<Integer> wrong = l.batch();
        wrong.set(0, 5000);
        try { l.ack(wrong); throw new AssertionError(); } catch(IllegalStateException expected) {}
        check(l.confirmed==0 && l.batch().get(0)==9);
        Set<Integer> ids = new HashSet<>();
        for (int i=0;i<10;i++) {
            ArrayList<Integer> batch = l.batch();
            check(batch.size()==100);
            for (int id : batch) check(ids.add(id));
            l.ack(batch);
            check(l.confirmed==(i+1)*100);
            try { l.ack(batch); throw new AssertionError(); } catch(IllegalStateException expected) {}
        }
        check(ids.size()==1000 && l.batch().isEmpty());
        Ledger tail = new Ledger();
        for (int i=1;i<=103;i++) check(tail.add(i, i, 0));
        tail.sealed=true;
        tail.ack(tail.batch());
        check(tail.batch().equals(Arrays.asList(101,102,103)));
        check(!tail.add(104,104,0));
    }
}
'''
        with tempfile.TemporaryDirectory() as work:
            path = pathlib.Path(work)/'OwnLedgerCheck.java'
            path.write_text(code, encoding='utf-8')
            subprocess.run(['javac','--release','17','-encoding','UTF-8','-d',work,
                            str(SRC/'OwnMessagePeriod.java'),str(path)],check=True)
            subprocess.run(['java','-cp',work,'org.telegram.makugram.OwnLedgerCheck'],check=True)

    def test_read_only_before_consent(self):
        self.assertNotIn('deleteHistory',JAVA)
        self.assertNotIn('deleteUserHistory',JAVA)
        self.assertEqual(JAVA.count('new TLRPC.TL_channels_deleteMessages()'),1)
        self.assertIn('if (!ledger.sealed || !valid()) return;',JAVA)
        self.assertIn('lookup.id.addAll(ids)',JAVA)
        self.assertIn('!ledger.same(m.id, m.date, m.edit_date)',JAVA)
        self.assertIn('!pendingIds.remove(m.id)',JAVA)
        self.assertIn('m.from_id.user_id == owner',JAVA)
        self.assertIn('m.peer_id.channel_id == -dialog',JAVA)
        self.assertIn('request.id.addAll(ids)',JAVA)
        self.assertIn('ChatActivity.MODE_DEFAULT, true)',JAVA)
        self.assertIn('cm.cancelRequest(readToken, true)',JAVA)

    def test_incompatible_overlay_rejected(self):
        with self.assertRaises(ValueError):
            own120.controller('    protected void processNewChannelDifferenceParams(int pts, int pts_count, long channelId) {')
        with self.assertRaises(ValueError):
            own120.chat('no pinned scope')
        s = (SRC/'MakuSettingsActivity.java').read_text(encoding='utf-8')
        self.assertIn('search Telegram by date', own120.settings(s))
        with self.assertRaises(ValueError):
            own120.settings(s+s)


if __name__ == '__main__':
    unittest.main()
