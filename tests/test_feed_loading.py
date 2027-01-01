# SPDX-License-Identifier: GPL-3.0-only
"""Run the actual channel picker loop against storage and live dialog shapes."""
from pathlib import Path
import subprocess
import tempfile
import unittest

SRC = Path(__file__).resolve().parents[1] / 'src/org/telegram/ventrygram'


def exercise(name, source):
    with tempfile.TemporaryDirectory() as work:
        path = Path(work) / (name + '.java')
        path.write_text(source)
        subprocess.run(['javac', '--release', '17', '-d', work, path], check=True)
        subprocess.run(['java', '-ea', '-cp', work, name], check=True)


class FeedLoading(unittest.TestCase):
    def test_local_and_remote_dialogs(self):
        src = (SRC / 'VentryFeed.java').read_text()
        start = src.index('        for (var row : mc.getAllDialogs())')
        loop = src[start:src.index('\n    }',start)]
        exercise('ChannelPicker', '''
import java.util.*;
public class ChannelPicker {
    record Peer(long id){}
    static class TLGen_Dialog {
        long id;
        Peer peer;
        TLGen_Dialog(long id,long remote){this.id=id;peer=remote==0?null:new Peer(remote);}
    }
    static class TLGen_Dialog_dialog extends TLGen_Dialog {
        TLGen_Dialog_dialog(long id,long remote){super(id,remote);}
    }
    static class TLGen_Dialog_dialogFolder extends TLGen_Dialog {
        TLGen_Dialog_dialogFolder(){super(-102,-102);}
    }
    static class DialogObject {
        static long getPeerDialogId(Peer p){return p==null?0:p.id();}
        static String getName(int a,long did){assert a==1;return "name "+did;}
    }
    static boolean channel(long did, Set<Long> allowed) {return did<0 && allowed.contains(did);}
    static class mc {
        static List<TLGen_Dialog> getAllDialogs() {
            return Arrays.asList(null,new TLGen_Dialog_dialog(-100,0), // local storage, no peer
                    new TLGen_Dialog_dialog(-101,-101),new TLGen_Dialog_dialogFolder(),
                    new TLGen_Dialog_dialog(0,-103),new TLGen_Dialog_dialog(0,0),
                    new TLGen_Dialog_dialog(-105,-106),new TLGen_Dialog_dialog(-104,0),
                    new TLGen_Dialog_dialog(7,7),new TLGen_Dialog_dialog(-101,0));
        }
    }
    public static void main(String[] args) {
        int account=1;
        var ids = new ArrayList<Long>();
        var labels = new ArrayList<String>();
        var found = new HashSet<Long>();
        Set<Long> visible=Set.of(-100L,-101L,-102L,-103L,-105L,-106L);
''' + loop + '''
        assert ids.contains(-100L): "Cached subscription was dropped: "+ids;
        assert ids.equals(List.of(-100L,-101L,-103L)): ids;
        assert labels.equals(List.of("name -100","name -101","name -103"));
    }
}
''')


    def test_load_more(self):
        src = (SRC / 'VentryFeed.java').read_text()
        start = src.index('        boolean canLoad()')
        methods = src[start:src.index('        void scheduleRefresh()',start)]
        exercise('ChannelLoad', '''
import java.util.*;
public class ChannelLoad {
    boolean waiting, timedOut, closed;
    Runnable timeout = () -> {};
    static class AndroidUtilities {
        static void runOnUIThread(Runnable task, int delay) {assert delay > 0;}
    }
    boolean showing(){return !closed;}
    void controls(){}
    void scheduleRefresh(){}
    static class mc {
        static boolean[] loading = {false,false}, localEnd = {false,false}, serverEnd = {false,false};
        static List<String> requests = new ArrayList<>();
        static boolean isLoadingDialogs(int i){return loading[i];}
        static boolean isDialogsEndReached(int i){return localEnd[i];}
        static boolean isServerDialogsEndReached(int i){return serverEnd[i];}
        static void loadDialogs(int i, int offset, int count, boolean cache) {
            assert offset == -1 && count > 0;
            requests.add(i + (cache ? " local" : " remote"));
        }
    }
''' + methods + '''
    public static void main(String[] args) {
        var p = new ChannelLoad();
        assert p.canLoad();
        p.requestMore();
        p.requestMore();
        assert mc.requests.equals(List.of("0 local","1 local")): mc.requests;
        mc.requests.clear();
        p.waiting=false;
        mc.loading[0]=true;
        mc.localEnd[1]=true;
        p.requestMore();
        assert mc.requests.equals(List.of("1 remote")): mc.requests;
        p.waiting=false;
        mc.loading[0]=false;
        mc.serverEnd[1]=true;
        mc.localEnd[0]=true;
        p.requestMore();
        assert mc.requests.equals(List.of("1 remote","0 remote")): mc.requests;
        mc.requests.clear();
        mc.serverEnd[0]=true;
        assert !p.canLoad();
        p.waiting=false;
        p.requestMore();
        p.waiting=false;
        p.closed=true;
        mc.localEnd[0]=false;
        p.requestMore();
        assert mc.requests.isEmpty();
    }
}
''')


if __name__ == '__main__':
    unittest.main()
