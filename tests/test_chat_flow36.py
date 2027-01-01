# SPDX-License-Identifier: GPL-3.0-only
"""Exercise message deletion routing and the exact spans exposed by inline prices."""
import ast
from pathlib import Path
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]


def exercise(name, source, *files):
    with tempfile.TemporaryDirectory() as work:
        path = Path(work) / (name + '.java')
        path.write_text(source)
        subprocess.run(['javac', '--release', '17', '-d', work, path, *files], check=True)
        subprocess.run(['java', '-ea', '-cp', work, name], check=True)


class ChatFlow(unittest.TestCase):
    def test_scope_edit_and_translation_removal(self):
        tree = ast.parse((ROOT / "scripts/chat_actions30.py").read_text())
        hook, = [node.value for node in ast.walk(tree) if isinstance(node, ast.Constant)
                 and isinstance(node.value, str) and 'ventryEdits.removed(' in node.value]
        exercise('DeleteEvent', '''
import java.util.*;
class DeleteEvent {
    static class ChatObject {
        static boolean isChannel(boolean channel) {return channel;}
    }
    static class State {
        Set<Integer> visible = new HashSet<>(List.of(21,22));
        void removed(List<Integer> ids) {visible.removeAll(ids);}
    }
    static void event(long dialog_id, boolean currentChat, long channelId, boolean same) {
        State ventryEdits = new State(), ventryInline = new State();
        var markAsDeletedMessages = new ArrayList<>(List.of(21));
''' + hook + '''
        for (State state : List.of(ventryEdits,ventryInline)) {
            assert state.visible.contains(21) != same : "Wrong deletion for chat " + dialog_id + " via " + channelId;
            assert state.visible.contains(22);
        }
    }
    public static void main(String[] args) {
        event(-8000000123L,true,0,false); // private or pre-migration ID reused in a channel
        event(-8000000123L,true,8000000123L,true);
        event(-8000000123L,true,8000000124L,false);
        event(-75,false,75,false); // basic groups use the non-channel namespace
        event(-75,false,0,true);
        event(75,false,0,true);
        event(75,false,80,false);
    }
}
''')

    def test_price_in_a_sentence(self):
        exercise('PriceText', '''
import org.telegram.ventrygram.CurrencyAmounts;
import java.util.*;
class PriceText {
    static void amount(String phrase, String selected, String expected) {
        var found = CurrencyAmounts.find(phrase);
        assert found.size() == 1 : phrase;
        var a = found.get(0);
        assert expected.equals(a.label()) : phrase + " became " + a.label();
        assert selected.equals(phrase.substring(a.start,a.end)) : phrase;
    }
    public static void main(String[] args) {
        amount("Осталось $20 к оплате","$20","20 USD");
        amount("€1 200,50 К 09:00","€1 200,50","1200.5 EUR");
        amount("Доход ₽5000\u00a0к январю","₽5000","5000 RUB");
        amount("Скидка $20  !","$20","20 USD");
        amount("$20к к вечеру","$20к","20000 USD");
        amount("$20k к вечеру","$20k","20000 USD");
        amount("$20 тыс. к пятнице","$20 тыс.","20000 USD");
        amount("20 к ₽","20 к ₽","20000 RUB");
        assert CurrencyAmounts.manual("$20 к").label().equals("20000 USD");
        assert CurrencyAmounts.manual("$20 к оплате") == null;
        assert CurrencyAmounts.findVisible("$20  !",List.of(new CurrencyAmounts.Range(3,5))).size()==1;
        assert CurrencyAmounts.findVisible("$20 к оплате",List.of(new CurrencyAmounts.Range(2,3))).isEmpty();
    }
}
''', ROOT / 'src/org/telegram/ventrygram/CurrencyAmounts.java')


if __name__ == '__main__':
    unittest.main()
