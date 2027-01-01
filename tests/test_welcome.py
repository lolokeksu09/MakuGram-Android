"""First-launch content must stay paired with the right graphic in both directions."""
from pathlib import Path
import tempfile
import subprocess
import unittest

SRC = Path(__file__).resolve().parents[1] / "src/org/telegram/ventrygram"


class WelcomeTest(unittest.TestCase):
    def test_pager(self):
        with tempfile.TemporaryDirectory() as work:
            probe = Path(work) / "Probe.java"
            probe.write_text('''
import org.telegram.ventrygram.VentryWelcome;
public class Probe {
    public static void main(String[] args) {
        for (boolean ru : new boolean[]{true, false}) {
            String[] titles = ru ? new String[]{"VentryGram","Лента каналов","Перевод в чате"}
                                 : new String[]{"VentryGram","Channel feed","In-chat translation"};
            for (boolean rtl : new boolean[]{true, false}) {
                VentryWelcome[] pages = VentryWelcome.pages(ru, rtl);
                assert pages.length == titles.length;
                for (int i = 0; i < titles.length; ++i) {
                    VentryWelcome page = pages[rtl ? titles.length - 1 - i : i];
                    assert titles[i].equals(page.title);
                    assert page.image == i + 1;
                    assert !page.message.isEmpty() && !page.message.contains("Telegram");
                    assert ru == page.message.matches(".*[а-яё].*");
                }
            }
        }
    }
}''')
            stub = Path(work) / 'R.java'
            stub.write_text('''package org.telegram.messenger;
public class R { public static class drawable {
    public static final int ventry_mark=1, ventry_feed=2, ventry_translate=3;
}}''')
            subprocess.run(['javac','--release','17','-d',work,stub,SRC/'VentryWelcome.java',probe],check=True)
            subprocess.run(['java','-ea','-cp',work,'Probe'],check=True)
