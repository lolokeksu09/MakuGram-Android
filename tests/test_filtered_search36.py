# SPDX-License-Identifier: GPL-3.0-only
"""Run the page reducer and visibility rules used by the filtered Android search."""
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))


class FilteredSearchTest(unittest.TestCase):
    def test_pagination_privacy_and_cancellation(self):
        import filtered_search36 as overlay
        java = '''
import java.util.*;
class SearchProbe {
    static class MessageObject {
        final long peer;
        final int id;
        Object messageOwner = this;
        boolean deleted;
        int currentAccount = 1;
        MessageObject(long chat, int id) {peer=chat;this.id=id;}
        long getDialogId(){return peer;}
        int getId(){return id;}
    }
    static class VentryDialogs {
        static boolean isSecret(int account,long peer){return peer == -11;}
    }
    static class VentrySettings {
        static boolean rejectSearch(Object context,int account, MessageObject item) {
            assert account == 1;
            if (item.peer == -13) throw new IllegalStateException("Unreadable settings");
            return item.peer == -12 || item.peer == -14 || item.id == 27;
        }
        static Set<Long> hiddenDialogs(Object context,long owner){return Set.of(-14L);}
        static boolean isFullyHiddenUser(Object context,int account, TLGen_User u){return u.id == 99;}
    }
    static class TLGen_User {long id; TLGen_User(long id){this.id=id;}}
    static class TLGen_Chat {long id; TLGen_Chat(long id){this.id=id;}}
    record MessageHashId(int id,long peer){}
    static class ChatObject {static boolean isChannel(long chat,int a){return chat != 10;}}
    static class UserConfig {
        static int selectedAccount=1;
        static long owner=5;
        static UserConfig getInstance(int a){return new UserConfig();}
        long getClientUserId(){return owner;}
    }
    Object getContext(){return this;}
    int getCurrentAccount(){return 1;}
    final SearchProbe parentFragment = this;
    final int ventryAccount=1;
    final long ventryOwner=5;
    int requestIndex=3;
''' + overlay.POLICY.replace('org.telegram.ventrygram.', '') + '''
    static ArrayList<MessageObject> page(MessageObject... items) {return new ArrayList<>(Arrays.asList(items));}
    void run() {
        var p=new VentryCursor();
        var hidden=page(new MessageObject(-11,11),new MessageObject(-12,10),
                        new MessageObject(-13,9),new MessageObject(-14,8));
        assert p.accept(hidden,8,this::ventryVisible);
        assert hidden.isEmpty() && p.id==8 && p.peer==-14L && p.read==4;
        assert p.needsNext(hidden.size());
        var mixed=page(new MessageObject(21,3),new MessageObject(-11,2));
        assert p.accept(mixed,8,this::ventryVisible);
        assert mixed.size()==1 && mixed.get(0).id==3 && p.id==2 && p.peer==-11;
        assert !p.needsNext(mixed.size());
        var last=page(new MessageObject(-18,1),new MessageObject(-19,1));
        assert !p.accept(last,8,this::ventryVisible) && last.size()==2;
        assert !p.needsNext(last.size());
        p=new VentryCursor();
        assert p.accept(page(new MessageObject(-11,88)),777,this::ventryVisible);
        assert !p.accept(page(new MessageObject(-11,88)),777,this::ventryVisible);
        assert !p.needsNext(0);
        assert !new VentryCursor().accept(page(),777,this::ventryVisible);
        p = new VentryCursor();
        for (int i=0;i<4;i++) {
            var empty=page(new MessageObject(-11,20-i));
            assert p.accept(empty,100,this::ventryKeep);
            assert empty.isEmpty() && p.needsNext(0)==(i<3) && p.paused()==(i==3);
        }
        p.hiddenPages=0;
        var continued=page(new MessageObject(9,16));
        assert p.accept(continued,100,this::ventryKeep);
        assert continued.size()==1 && !p.paused();
        // Keep edits and delete events for the next page, scoped to the correct peer.
        long channel = 8_000_000_002L;
        ventryPage.deniedEdits.add(new MessageHashId(5, -channel));
        ventryPage.deleted.add(new MessageHashId(4, channel));
        ventryPage.deleted.add(new MessageHashId(3, 0));
        var one=page(new MessageObject(-channel,5),new MessageObject(-channel,4));
        assert ventryPage.accept(one,7,this::ventryKeep) && one.isEmpty();
        var two=page(new MessageObject(-channel,4), new MessageObject(-channel,3),
                     new MessageObject(9,3), new MessageObject(-8,5), new MessageObject(-8,4));
        assert !ventryPage.accept(two,7,this::ventryKeep);
        assert two.size()==3 && two.get(0).id==3 && two.get(1).peer==-8 && two.get(2).id==4;
        ventryPage = new VentryCursor();
        assert ventryKeep(new MessageObject(-channel,5)) && ventryKeep(new MessageObject(-channel,4));
        assert !ventryTip(new TLGen_User(99)) && !ventryTip(new TLGen_Chat(11));
        assert ventryTip(new TLGen_User(7)) && !ventryTip(new TLGen_Chat(14));
        assert !ventryVisible(null);
        var item = new MessageObject(10,48);
        assert ventryVisible(item);
        item.deleted=true;
        assert !ventryVisible(item);
        assert ventryCurrent(3);
        requestIndex++;
        assert !ventryCurrent(3);
        UserConfig.selectedAccount=2;
        assert !ventryCurrent(4) && !ventryVisible(new MessageObject(10,48));
        UserConfig.selectedAccount=1;
        UserConfig.owner=9;
        assert !ventryCurrent(4) && !ventryTip(new TLGen_User(7));
    }
    public static void main(String[] args) {new SearchProbe().run();}
}
'''
        with tempfile.TemporaryDirectory() as work:
            path = Path(work) / 'SearchProbe.java'
            path.write_text(java)
            subprocess.run(['javac', '--release', '17', '-d', work, path], check=True)
            subprocess.run(['java', '-ea', '-cp', work, 'SearchProbe'], check=True)


if __name__ == '__main__':
    unittest.main()
