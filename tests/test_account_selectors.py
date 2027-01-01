# SPDX-License-Identifier: GPL-3.0-only
"""Focus exceptions and Vault must not lose channels from News or protected selections on refresh."""
from pathlib import Path
import tempfile
import subprocess
import unittest

SRC = Path(__file__).resolve().parents[1] / "src/org/telegram/ventrygram"


class AccountSelectors(unittest.TestCase):
    def test_account_channels(self):
        vault = (SRC / 'VentryVault.java').read_text()
        focus = (SRC / 'VentryFocus.java').read_text()
        vault = vault[vault.index('        Set<Long> candidates = selected();'):vault.index('        ArrayList<String> keys =',vault.index('private void manage()'))]
        focus = focus[focus.index('        ArrayList<String> names =',focus.index('private static void chooseExceptions')):focus.index('        AlertDialog.Builder chooser')]
        helper = SRC / 'LoadedDialogs.java'
        resolver = helper.read_text().split('final class LoadedDialogs',1)[1] if helper.exists() else '{}'
        src = '''import java.util.*;
public class Filters {
    static class TLGen_Dialog {long id; Long peer;}
    static class TLGen_Dialog_dialog extends TLGen_Dialog {TLGen_Dialog_dialog(long n){id=n;}}
    static class TLGen_Dialog_dialogFolder extends TLGen_Dialog {}
    static class DialogObject {
        static String getName(int slot,long id){return Long.toString(id);}
        static long getPeerDialogId(Long id){return id==null?0:id;}
        static boolean isChatDialog(long id){return id<0;}
        static boolean isUserDialog(long id){return id>0;}
    }
    static class MessagesController {
        static MessagesController getInstance(int a){assert a==1;return new MessagesController();}
        boolean isNewsOnlyDialog(long id){return id==-13 || id==-14;}
        List<TLGen_Dialog> getDialogs(int folder){return List.of(new TLGen_Dialog_dialog(-11-folder));}
        List<TLGen_Dialog> getAllDialogs(){return List.of(new TLGen_Dialog_dialog(-12), new TLGen_Dialog_dialog(-13),
                    new TLGen_Dialog_dialog(-14),new TLGen_Dialog_dialog(-13));}
    }
    static final class LoadedDialogs ''' + resolver + '''
    static class VentryChatActions {
        static class Visibility { Visibility(Object c,int a,long id){} }
    }
    static class page {
        static long userId=200;
        static class content {static Object getContext(){return null;}}
    }
    static boolean eligible(long owner,long did,Object v){return did!=-14;}
    static Set<Long> selected(){return new LinkedHashSet<>(List.of(-10L));}
    static int account=1;
    public static void main(String[] args) {
''' + vault + focus + '''
        assert candidates.equals(Set.of(-10L,-11L,-12L,-13L,-14L)): candidates;
        assert peers.equals(List.of(-11L,-12L,-13L)): peers;
        assert names.equals(List.of("-11","-12","-13")): names;
    }
}'''
        with tempfile.TemporaryDirectory() as work:
            path = Path(work)/'Filters.java'
            path.write_text(src)
            subprocess.run(['javac','--release','17','-d',work,path],check=True)
            subprocess.run(['java','-ea','-cp',work,'Filters'],check=True)


if __name__ == '__main__':
    unittest.main()
