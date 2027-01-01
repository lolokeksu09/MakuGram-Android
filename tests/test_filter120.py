"""Regression tests for local filtering and preserving raw search cursors."""
import pathlib
import subprocess
import sys
import tempfile
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
import filter120 as impl

SRC = ROOT / 'src/org/telegram/ventrygram'


class FilterTests(unittest.TestCase):
    def test_refilter_without_losing_pages(self):
        with tempfile.TemporaryDirectory() as work:
            folder = pathlib.Path(work)
            (folder/'SearchProjection.java').write_text(impl.projection((SRC/'SearchProjection.java').read_text()))
            (folder/'FilterCheck.java').write_text("""
import org.telegram.ventrygram.*;
import java.util.*;
public class FilterCheck {
    static void check(boolean yes) { if (!yes) throw new AssertionError(); }
    public static void main(String[] args) {
        SearchProjection<Integer> forum = new SearchProjection<>();
        List<Integer> shown = forum.visible();
        for (int i=0;i<20;i++) forum.add(i, x -> false);
        check(shown.isEmpty() && forum.raw().size()==20);
        for (int i=20;i<28;i++) forum.add(i, x -> x%2==0);
        check(shown.equals(Arrays.asList(20,22,24,26)));
        forum.refilter(x -> x==1 || x>=26);
        check(shown.equals(Arrays.asList(1,26,27)) && forum.raw().size()==28);
        forum.refilter(x -> true);
        check(shown.equals(forum.raw()));
        forum.clear();
        check(shown.isEmpty() && forum.raw().isEmpty());
        SpamFilter spam=SpamFilter.compile("spam*");
        check(spam.shouldHideInSearch(true,null,"spammer",null));
        check(spam.shouldHideInSearch(true,null,null,"spam"));
        check(!spam.shouldHideInSearch(false,"spammer","spam",null));
        check(HistoryFilter.hides(true,true,42,7,true,id -> id==7,null,null));
        check(!HistoryFilter.hides(true,false,42,7,true,id -> id==7,null,null));
    }
}""")
            subprocess.run(['javac', '--release', '17', '-encoding', 'UTF-8', '-d', work,
                            str(SRC/'SpamFilter.java'), str(SRC/'HistoryFilter.java'),
                            str(folder/'SearchProjection.java'), str(folder/'FilterCheck.java')], check=True)
            subprocess.run(['java', '-cp', work, 'FilterCheck'], check=True)

    def test_filter_boundary(self):
        original = (SRC/'VentrySettings.java').read_text()
        updated = impl.settings(original)
        self.assertIn('if (search) return rejectSearch(context, account, m)', updated)
        self.assertIn('VentryDialogs.isSecret(account, did)', updated)
        self.assertIn('DialogObject.isEncryptedDialog(m.getDialogId())', updated)
        self.assertIn('message.messageOwner.via_bot_id', updated)
        self.assertIn('!ordinaryHiddenPresentation(account, message)', updated)
        with self.assertRaises(ValueError):
            impl.settings(updated)

    def test_reject_ambiguous_patch(self):
        with self.assertRaises(ValueError):
            impl.projection((SRC/'SearchProjection.java').read_text()*2)


if __name__ == '__main__':
    unittest.main()
