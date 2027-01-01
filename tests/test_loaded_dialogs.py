# SPDX-License-Identifier: GPL-3.0-only
"""Run the actual chat selectors with local, archived, News-only and malformed dialog rows."""
from pathlib import Path
import subprocess
import tempfile
import unittest

SRC = Path(__file__).resolve().parents[1] / 'src/org/telegram/ventrygram'


def between(src, first, last):
    pos = src.index(first)
    return src[pos:src.index(last, pos)]


class LoadedDialogTest(unittest.TestCase):
    def test_selectors(self):
        picker = between((SRC / 'ChannelTools.java').read_text(),
                         '        HashSet<Long> visited = new HashSet<>();\n        for (TLGen_Dialog dialog : mc.getAllDialogs())',
                         '        shown.addAll(available);')
        favorites = between((SRC / 'VentryDialogs.java').read_text(),
                            '    private LinkedHashSet<Long> allPeers()', '    private void favoriteMenu()')
        helper = SRC / 'LoadedDialogs.java'
        resolver = helper.read_text().split('final class LoadedDialogs', 1)[1]
        subscriptions = between((SRC / 'VentryDiscovery.java').read_text(),
                                '        var ids = new ArrayList<Long>();', '        AlertDialog.Builder box =')
        actions = (SRC / 'VentryChatActions.java').read_text()
        folders = between(actions, '        var loaded = LoadedDialogs.collect(mc);', '        AlertDialog.Builder builder = box(rule.optString')
        rules = between(actions, '        static String single(', '        static Set<String> tags(')
        src = '''package org.telegram.ventrygram;
import java.util.*;
import java.text.DateFormat;
public class Selectors {
    static class TLGen_Dialog {
        long id;
        Long peer;
        int folder_id, last_message_date, unread_count;
        boolean unread_mark;
    }
    static class TLGen_Dialog_dialog extends TLGen_Dialog {
        TLGen_Dialog_dialog(long local, Long remote){
            id=local; peer=remote;
            folder_id=local==-103?1:0;
            last_message_date=local==-103?120:local==-101?100:150;
            unread_count=local==-102?0:1;
        }
    }
    static class TLGen_Dialog_dialogFolder extends TLGen_Dialog {
        TLGen_Dialog_dialogFolder(){ id=-117; peer=id; }
    }
    static class DialogObject {
        static long getPeerDialogId(Long id){return id==null?0:id;}
        static boolean isChatDialog(long id){return id<0;}
        static boolean isUserDialog(long id){return id>0 && id<1000000000;}
    }
    static class TLGen_Chat {boolean broadcast=true; String title="channel";}
    static class ChatObject {
        static boolean isNotInChat(TLGen_Chat chat){return false;}
        static boolean isMonoForum(TLGen_Chat chat){return false;}
        static boolean isChannelAndNotMegaGroup(TLGen_Chat chat){return true;}
    }
    static class User { boolean bot; }
    static class UserObject {static String getUserName(User user){return "user";}}
    static class MessagesController {
        List<TLGen_Dialog> main=Arrays.asList(new TLGen_Dialog_dialog(-101,null), new TLGen_Dialog_dialog(9,null),
                new TLGen_Dialog_dialog(-102,-102L),null,new TLGen_Dialog_dialogFolder());
        List<TLGen_Dialog> archive=List.of(new TLGen_Dialog_dialog(-103,null),new TLGen_Dialog_dialog(-101,-101L));
        List<TLGen_Dialog> getDialogs(int folder){return folder==0?main:archive;}
        boolean isNewsOnlyDialog(long id){return id==-104||id==-105;}
        List<TLGen_Dialog> getAllDialogs(){
            var rows=new ArrayList<>(main);
            rows.addAll(archive);
            rows.addAll(List.of(new TLGen_Dialog_dialog(0,-104L),new TLGen_Dialog_dialog(-105,null),
                    new TLGen_Dialog_dialog(-106,-107L), new TLGen_Dialog_dialog(0,null),
                    new TLGen_Dialog_dialog(1L<<62,null),new TLGen_Dialog_dialog(-113,null)));
            return rows;
        }
        TLGen_Chat getChat(long id){return new TLGen_Chat();}
        boolean isPeerNoForwards(long id){return id==-103;}
        User getUser(long id){return new User();}
        boolean isDialogMuted(long id, int topic){return id==-101;}
    }
    static final class LoadedDialogs ''' + resolver + '''
    static class ChannelToolsPolicy {static String safeName(String name){return name;}}
    static class Peer {long id;String name;}
    static MessagesController mc=new MessagesController();
    static boolean visible(long id){return id!=0 && id!=-105 && id!=-113;}
    boolean ranked;
    boolean ranked(){return ranked;}
    boolean media(){return !ranked;}
    List<Long> picker(boolean rank){
        ranked=rank;
        ArrayList<Peer> available=new ArrayList<>();
''' + picker + '''
        return available.stream().map(p->p.id).toList();
    }
''' + favorites + '''
    static class Rules {
''' + rules + '''
    }
    static class VentryChatActions {static class Rules extends Selectors.Rules {}}
    String tr(String ru, String en){return ru;}
    boolean channel(long id, int days, Object visible){return id<0 && visible(id);}
    String title(long id, Object visible){return visible(id)?"channel "+id:"";}
    static class rule {
        static int optInt(int key,int fallback){return key==2?3:fallback;}
        static boolean optBoolean(int key){return key==3;}
    }
    void subscriptions(String query){
        Object visible=null;
        int days=0;
''' + subscriptions + '''
        assert ids.equals(List.of(-101L,-102L,-103L,-104L)): ids;
        assert labels.get(0).contains("Без звука");
        assert labels.get(2).contains("Архив") && !labels.get(3).contains("Архив");
    }
    void folders(){
        List<Long> rows=new ArrayList<>();
        long now=200;
        int period=1;
        Map<Long,String> labels=new HashMap<>();
        Object visibility=null;
        String[] tokens=Rules.words("channel");
''' + folders + '''
        assert rows.equals(List.of(-104L,-103L,-101L)): rows;
        assert names.get(0).startsWith("channel -104"): names;
    }
    public static void main(String[] args) {
        Selectors x=new Selectors();
        if (args[0].equals("media")) {
            assert x.picker(false).equals(List.of(-101L,9L,-102L,-104L)): x.picker(false);
        } else if (args[0].equals("ranking")) {
            assert x.picker(true).equals(List.of(-101L,-102L,-103L,-104L)): x.picker(true);
        } else if (args[0].equals("subscriptions")) {
            x.subscriptions("CHANnel");
        } else if (args[0].equals("folders")) {
            x.folders();
        } else {
            // Keep the main and archive ordering, append only News channels, never hidden community rows.
            assert new ArrayList<>(x.allPeers()).equals(List.of(-101L,9L,-102L,-103L,-104L,-105L)): x.allPeers();
        }
    }
}'''
        with tempfile.TemporaryDirectory() as work:
            path = Path(work) / 'Selectors.java'
            path.write_text(src)
            subprocess.run(['javac','--release','17','-d',work,path,SRC / 'DiscoveryPolicy.java'], check=True)
            for mode in ('media','ranking','favorites','subscriptions','folders'):
                with self.subTest(mode=mode):
                    subprocess.run(['java','-ea','-cp',work,'org.telegram.ventrygram.Selectors',mode], check=True)


if __name__ == '__main__':
    unittest.main()
