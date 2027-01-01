"""Own-message queue logic, server revalidation and overlay invariants. No live account."""
import pathlib
import subprocess
import sys
import tempfile
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
import own120

SRC = ROOT / 'src/org/telegram/ventrygram'
JAVA = (SRC / 'OwnHistory.java').read_text(encoding='utf-8')


class OwnHistoryTest(unittest.TestCase):
    def test_exact_ledger(self):
        # Compile the actual Android-independent nested class, without an Android SDK.
        a = JAVA.index('    static final class Ledger {')
        b = JAVA.index('    private static final Set<String> WRITES', a)
        code = '''package org.telegram.ventrygram;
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
                            str(SRC/'DiscoveryPolicy.java'),str(SRC/'OwnMessagePeriod.java'),str(path)],check=True)
            subprocess.run(['java','-cp',work,'org.telegram.ventrygram.OwnLedgerCheck'],check=True)

    def test_read_only_before_consent(self):
        self.assertNotIn('deleteHistory',JAVA)
        self.assertNotIn('deleteUserHistory',JAVA)
        self.assertEqual(JAVA.count('new TLMethod_channels_deleteMessages()'),1)
        self.assertIn('if (!ledger.sealed || !valid()) return;',JAVA)
        self.assertIn('lookup.id = MessagesController.getInputMessages(ids)',JAVA)
        self.assertIn('!ledger.same(m.id, m.date, m.edit_date)',JAVA)
        self.assertIn('!pendingIds.remove(m.id)',JAVA)
        self.assertIn('m.from_id.user_id == owner',JAVA)
        self.assertIn('m.peer_id.channel_id == -dialog',JAVA)
        self.assertIn('request.id.addAll(ids)',JAVA)
        self.assertIn('ChatActivity.MODE_DEFAULT, true)',JAVA)
        self.assertIn('cm.cancelRequest(readToken, true)',JAVA)
        self.assertIn('TLMethod_messages_getMessages lookup',JAVA)
        self.assertIn('TLMethod_messages_deleteMessages request',JAVA)
        self.assertIn('request.revoke = forAll;',JAVA)
        self.assertIn('m.peer_id.user_id == dialog',JAVA)
        self.assertIn('m.peer_id.chat_id == -dialog',JAVA)
        self.assertIn('if (onlyMedia &&',JAVA)
        self.assertIn('OwnMessagePeriod.canRevoke',JAVA)
        self.assertIn('TLRPC.TL_messageMediaPaidMedia',JAVA)
        self.assertIn('server ? tr("За всё время"',JAVA)
        self.assertIn('ledger.ordered.size() >= OwnMessagePeriod.MAX_MESSAGES',JAVA)
        self.assertNotIn('server && start == 0',JAVA)

    def test_bounded_private_cleanup(self):
        # Compile and exercise the real overlay against an in-memory Telegram callback/queue.
        code = '''import java.util.*;
import java.util.function.Consumer;
public class BoundedCheck {
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    static class UserConfig { static int selectedAccount = 1; }
    static class DialogObject { static boolean isUserDialog(long did) { return did > 0; } }
    static class UserObject { static boolean isService(long did) { return did == 777000; } }
    static class TLGen_DraftMessage_draftMessage {}
    static class TLGen_Dialog { int top_message; Object draft; }
    static class TLGen_InputPeer { long user_id; }
    static class TLGen_InputPeer_inputPeerUser extends TLGen_InputPeer {}
    static class TLMethod_messages_deleteHistory { TLGen_InputPeer peer; boolean just_clear, revoke; int max_id; }
    static class TLGen_messages_AffectedHistory { int offset, pts, pts_count; }
    static class MessageObject { boolean deleted; long getDialogId() { return 7; } }
    static class NotificationCenter { static int messagesDeleted; }
    static class AndroidUtilities {
        static void runOnUIThread(Runnable r) { r.run(); }
        static void runOnUIThread(Runnable r, long delay) { r.run(); }
    }
    static class ConnectionsManager { static int RequestFlagInvokeAfter = 1, RequestFlagFailOnServerErrors = 2; }
    final Map<Integer, MessageObject> dialogMessagesByIds = new HashMap<>();
    final ArrayList<Integer> cached = new ArrayList<>(Arrays.asList(-3,0,1,6,9));
    final TLGen_Dialog local = new TLGen_Dialog();
    int currentAccount = 1, sent, callbacks;
    boolean enabled = true, success;
    long owner = 42;
    Runnable answer;
    int offset;
    Object draft, error;
    BoundedCheck getConnectionsManager() { return this; }
    BoundedCheck getMessagesStorage() { return this; }
    BoundedCheck getStorageQueue() { return this; }
    BoundedCheck getUserConfig() { return this; }
    BoundedCheck getMediaDataController() { return this; }
    BoundedCheck getNotificationCenter() { return this; }
    long getClientUserId() { return owner; }
    boolean isFrozen() { return false; }
    TLGen_Dialog getDialog(long did) { return local; }
    Object getDraft(long did, long id) { return draft; }
    TLGen_InputPeer getInputPeer(long did) { TLGen_InputPeer p = new TLGen_InputPeer_inputPeerUser(); p.user_id = did; return p; }
    void postRunnable(Runnable r) { r.run(); }
    void processNewDifferenceParams(int a,int b,int c,int d) {}
    void onDeleteQueryComplete(long id) { check(id == 7); }
    void deletePushMessages(long id, ArrayList<Integer> ids) { check(id == 7 && ids.stream().allMatch(n -> n > 0 && n <= 9)); }
    void markMessagesAsDeleted(long id,ArrayList<Integer> ids,boolean a,boolean b,int c,int d) {
        check(id == 7 && !a && !b);
        cached.removeAll(ids);
    }
    void postNotificationName(Object... args) {}
    void updateDialogsWithDeletedMessages(long did,long channel,ArrayList<Integer> ids,Object unused) { check(did == 7 && channel == 0); }
    ArrayList<Integer> getCachedMessagesInRange(long did,int a,int b) { check(did == 7); return cached; }
    void sendRequest(TLMethod_messages_deleteHistory req, java.util.function.BiConsumer<Object,Object> handler, int flags) {
        check(req.peer.user_id == 7 && req.max_id == 9 && !req.revoke && !req.just_clear);
        sent++;
        answer = () -> {
            TLGen_messages_AffectedHistory result = new TLGen_messages_AffectedHistory();
            result.offset = offset;
            handler.accept(result, error);
        };
    }
''' + own120.BOUNDED_CACHE + own120.BOUNDED_DELETE + '''
    boolean submit(int top) {
        return makuDeleteConfirmedDialog(42, 7, top, () -> enabled, ok -> { callbacks++; success = ok; });
    }
    public static void main(String[] args) {
        BoundedCheck t = new BoundedCheck();
        check(!t.submit(0) && !t.submit(-2) && !t.submit(Integer.MAX_VALUE) && !t.submit(9));
        t.local.top_message = 10;
        check(!t.submit(9));
        t.local.top_message = 9;
        t.draft = new Object();
        check(!t.submit(9));
        t.draft = null;
        t.owner = 43;
        check(!t.submit(9));
        t.owner = 42;
        check(t.submit(9) && t.sent == 1 && t.callbacks == 0);
        t.offset = 1;
        t.answer.run();
        check(t.sent == 2 && t.callbacks == 0 && t.cached.contains(1));
        t.cached.add(10);
        t.local.top_message = 10;
        t.enabled = false;  // stop cannot retract an acknowledged write
        t.offset = 0;
        t.answer.run();
        check(t.callbacks == 1 && t.success && t.cached.equals(Arrays.asList(-3,0,10)));
        for (int i=0;i<4;i++) {
            BoundedCheck u = new BoundedCheck();
            u.local.top_message = 9;
            check(u.submit(9));
            u.offset = 1;
            if (i==0) u.enabled = false;
            if (i==1) u.local.top_message = 10;
            if (i==2) u.error = new Object();
            if (i==3) u.owner = 43;
            u.answer.run();
            check(u.sent == 1 && u.cached.contains(9) && !u.success);
        }
    }
}
'''
        with tempfile.TemporaryDirectory() as work:
            path = pathlib.Path(work)/'BoundedCheck.java'
            path.write_text(code, encoding='utf-8')
            subprocess.run(['javac','--release','17','-encoding','UTF-8','-d',work,str(path)],check=True)
            subprocess.run(['java','-cp',work,'BoundedCheck'],check=True)
        tools = (SRC/'ChannelTools.java').read_text(encoding='utf-8')
        self.assertNotIn('mc.deleteDialog(',tools)
        self.assertIn('mc.makuDeleteConfirmedDialog(owner, p.id, p.top,',tools)
        self.assertIn('token == generation && cleaning && active() && visible(p.id)',tools)
        self.assertNotIn('.deleteDialog(',own120.BOUNDED_DELETE)

    def test_media_and_keyword_privacy(self):
        tools = (SRC/'ChannelTools.java').read_text(encoding='utf-8')
        for guard in ['VentrySettings.rejectSearch(', 'VentrySettings.shouldConcealMessage(',
                      'VentrySettings.rejectRow(', 'm.noforwards', 'VentryDialogs.isSecret(account, did)',
                      'TL_messageEntitySpoiler', 'TL_messageMediaPaidMedia', 'shown.isHiddenSensitive()',
                      'p.preview.clear()', 'p.hits = null', 'if (visualGeneration != token || !active()) return;']:
            self.assertIn(guard, tools)
        for hook in ['TLGen_MessagesFilter_inputMessagesFilterDocument()', 'item.score < (item.exact ? 74 : 76)',
                     'getStrippedPhotoBitmap(size.bytes, "")', 'referenceVideo(reader, ms, refs)',
                     'q.users_only = true;', 'fastSearch.isChecked()', 'incoming.isChecked() && m.out',
                     'mc.getAllDialogs()', 'q.offset_rate = rate;', 'mc.getChatFull(-id)',
                     'tool == Tool.BOTS ? 12 : 6', 'ChannelToolsPolicy.staleBot(']:
            self.assertIn(hook, tools)
        self.assertNotIn('.uploadFile(', tools)
        self.assertNotIn('.loadFile(', tools)

    def test_minimized_scan_lifecycle(self):
        src = (SRC / 'ChannelTools.java').read_text(encoding="utf-8")
        a = src.index('    static boolean canMinimize(')
        b = src.index('    private boolean active()', a)
        code = '''public class ScanLifecycle {
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }
''' + src[a:b] + '''
    public static void main(String[] args) {
        check(canMinimize(true,false,false,false,false));
        check(canMinimize(false,false,false,false,true));
        check(!canMinimize(false,false,false,false,false));
        check(!canMinimize(true,true,false,false,true));
        check(!canMinimize(true,false,true,false,true));
        check(!canMinimize(true,false,false,true,true));
        check(canContinue(true,false,true,true,true,true));
        check(canContinue(true,true,false,false,true,true));
        check(!canContinue(true,true,true,true,true,true));
        check(!canContinue(true,false,true,false,true,true));
        check(!canContinue(true,false,true,true,true,false));
        check(!canContinue(true,false,true,true,false,true));
        check(!canContinue(false,false,true,true,true,true));
    }
}
'''
        with tempfile.TemporaryDirectory() as work:
            path = pathlib.Path(work)/'ScanLifecycle.java'
            path.write_text(code, encoding='utf-8')
            subprocess.run(['javac','--release','17','-encoding','UTF-8','-d',work,str(path)],check=True)
            subprocess.run(['java','-cp',work,'ScanLifecycle'],check=True)
        for hook in ['task.cover == parent', 'task.owner != owner', 'task.restore()',
                     'NotificationCenter.appDidLogout', 'getNotificationCenter().removeObserver(logout',
                     'getParentLayout().getBackgroundFragment() != this', 'cover.finishFragment()',
                     'if (cover == null || cleaning || closing || !valid())', 'cancelRunOnUIThread(taskTick)',
                     'watchedSettings.unregisterOnSharedPreferenceChangeListener(privacyChanged)',
                     'taskProgress.setText(tool.title()', 'if (destroyed || closing) return;']:
            self.assertIn(hook, src)

    def test_incompatible_overlay_rejected(self):
        with self.assertRaises(ValueError):
            own120.controller('    protected void processNewChannelDifferenceParams(int pts, int pts_count, long channelId) {')
        with self.assertRaises(ValueError):
            own120.chat('no pinned scope')
        s = (SRC/'VentrySettingsActivity.java').read_text(encoding='utf-8')
        self.assertIn('search Telegram by date', own120.settings(s))
        with self.assertRaises(ValueError):
            own120.settings(s+s)


if __name__ == '__main__':
    unittest.main()
