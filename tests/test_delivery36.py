# SPDX-License-Identifier: GPL-3.0-only
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]
J = ROOT / 'src/org/telegram/ventrygram'
sys.path.insert(0,str(ROOT/'scripts'))
import delivery36

class Delivery36(unittest.TestCase):
    def test_connections_independent_and_anchored(self):
        default = 'preferences.getBoolean("pushConnection", getMessagesController().config.backgroundConnection.get())'
        result = delivery36.settings(default+"\n"+default)
        self.assertEqual(result.count("VentryDelivery.enabled(currentAccount)"),2)
        with self.assertRaises(ValueError):
            delivery36.settings(result)
        policy = '    public boolean isPushConnectionEnabled() {\ngetGlobalNotificationsSettings();getMainSettings(UserConfig.selectedAccount);\n    }'
        self.assertIn('VentryDelivery.enabled(currentAccount)',delivery36.connection(policy))
        with self.assertRaises(ValueError):
            delivery36.connection(delivery36.connection(policy))

    def test_no_downgrade_to_raw_id(self):
        anchor='String accountUserID = data.getQueryParameter("account_user_id");'
        s=delivery36.reminder(anchor)
        self.assertLess(s.index('return true;'),s.index('userID = target'))
        self.assertIn("accountUserID = null;", s)
        text=(J/'VentryReminder.java').read_text()
        self.assertIn('tg://openmessage?ventry_ref=',text)
        self.assertNotIn('account_user_id=',text)
        self.assertIn('new VentryChatActions.Visibility',text)
        self.assertIn('v30Work.reminder.',text)

    def test_checked_revision(self):
        if (ROOT/'.git').exists():
            expected=subprocess.check_output(['git','-C',str(ROOT),'rev-parse','HEAD'],text=True).strip()
            self.assertEqual(delivery36.revision(ROOT),expected)
        with tempfile.TemporaryDirectory() as td:
            self.assertEqual(delivery36.revision(Path(td)),'port/026-forward-without-author')

    def test_calendar_record_expiry_and_projection(self):
        text=(J/'VentryReminder.java').read_text()
        method=text[text.index('    static long[] decode('):text.index('    public static long[] resolve')]
        with tempfile.TemporaryDirectory() as td:
            src=Path(td)/'Probe.java'
            src.write_text('package org.telegram.ventrygram; final class Probe {\n'+method+"""
public static void main(String[] args) {
    long[] result=decode("-878930/2341/110",109);
    assert result[0]==-878930 && result[1]==2341;
    assert decode("878930/2341/110",109)[0]==878930;
    for(Object bad:new Object[]{null,5,"","3/4/0","0/3/150","3/-1/150","3/5/110/30","3/5/109","1/a/200",
                               "-9223372036854775808/1/200","5/2147483648/200"}) assert decode(bad,109)==null;
    for(int i=-850;i<=850;i++) {
        double n=i/10.0;
        assert Math.abs(VentryProjection.lat(VentryProjection.y(n))-n)<0.000001;
        assert Math.abs(VentryProjection.lon(VentryProjection.x(n))-n)<0.000001;
    }
    assert Math.abs(VentryProjection.delta(VentryProjection.x(-179)-VentryProjection.x(179))-2./360)<1e-10;
    assert VentryProjection.zoom(-8)==2 && VentryProjection.zoom(20)==19;
    assert VentryProjection.world(15)==8388608;
    assert Double.isFinite(VentryProjection.y(90));
}
}
""")
            subprocess.run(['javac','--release','17','-d',td,J/'VentryProjection.java',src],check=True)
            subprocess.run(['java','-ea','-cp',td,'org.telegram.ventrygram.Probe'],check=True)

if __name__ == '__main__':
    unittest.main()
