# SPDX-License-Identifier: GPL-3.0-only
from pathlib import Path
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / 'src/org/telegram/ventrygram'


class Feed32(unittest.TestCase):
    def test_selection_date_order_and_file_limits(self):
        with tempfile.TemporaryDirectory() as out:
            probe = Path(out) / 'Probe.java'
            probe.write_text('''package org.telegram.ventrygram;
import java.util.*;
public class Probe {
    public static void main(String[] args) {
        Set<String> ids = new LinkedHashSet<>(Arrays.asList("1","0","abc","-9","-09","-4",Long.toString(Long.MIN_VALUE)));
        assert FeedPolicy.selected(ids).equals(Set.of(-9L,-4L));
        for (int i=1;i<=200;i++) ids.add("-"+i);
        assert FeedPolicy.selected(ids).size()==20;
        assert FeedPolicy.order(100,-30,3,200,-50,1)>0;
        assert FeedPolicy.order(200,-30,3,200,-30,1)<0;
        assert FeedPolicy.order(200,-30,3,200,-31,3)>0;
        assert FeedPolicy.order(200,-30,3,200,-30,3)==0;
        long mb=1048576L;
        assert FeedPolicy.accepts(0,0,0,1,0,0);
        assert !FeedPolicy.accepts(0,0,1,1,0,0);
        assert !FeedPolicy.accepts(0,0,0,0,0,0);
        assert FeedPolicy.accepts(mb,1,2,100,100,200);
        assert FeedPolicy.accepts(2*mb,1,2,200,100,200);
        assert !FeedPolicy.accepts(mb-1,1,2,100,100,200);
        assert !FeedPolicy.accepts(2*mb+1,1,2,100,100,200);
        assert !FeedPolicy.accepts(mb,1,2,99,100,200);
        assert !FeedPolicy.accepts(mb,1,2,201,100,200);
        assert FeedPolicy.accepts(4200*mb,4096,0,1,0,0);
    }
}''')
            subprocess.run(['javac','--release','17','-d',out,probe,SRC/'FeedPolicy.java'],check=True)
            subprocess.run(['java','-ea','-cp',out,'org.telegram.ventrygram.Probe'],check=True)

    def test_read_only_and_lifecycle(self):
        s=(SRC/'VentryFeed.java').read_text()
        for token in ('cm.cancelRequest', 'token!=generation', 'TLMethod_messages_getHistory',
                      'TLMethod_messages_searchGlobal', 'mc.isPeerNoForwards', 'VentrySettings.rejectSearch',
                      'VentrySettings.rejectRow', 'visible.safeForward', 'hasMediaSpoilers', 'protectDialog',
                      'visible.visible(did)', 'NotificationCenter.historyCleared', 'NotificationCenter.messagesDeleted',
                      'NotificationCenter.activeAccountChanged', 'window.dismiss()', 'owner', 'requestId'):
            self.assertIn(token,s)
        for token in ('markDialogAsRead','readHistory','putMessages(', 'FileOutputStream', '.putString('):
            self.assertNotIn(token,s)
        self.assertIn('v30Work.feedChannels',s)
        self.assertNotIn('v30Work.feedChannels',(SRC/'VentryBackupData.java').read_text())

    def test_feed_and_gallery_check_peer_before_display(self):
        src=(SRC/'VentryFeed.java').read_text()
        self.assertIn('mc.getAllDialogs()',src)
        self.assertIn('row instanceof TLGen_Dialog_dialogFolder',src)
        self.assertIn('mc.getRestrictionReason(reasons)',src)
        self.assertIn('mc.isSensitive(reasons)',src)
        self.assertEqual(src.count('unrestricted(chat.restriction_reason)'),2)
        self.assertIn('unrestricted(user.restriction_reason)',src)
        self.assertIn('mc.getUserFull(did)!=null',src)
        self.assertIn('NotificationCenter.userInfoDidLoad',src)
        self.assertNotIn('picked.retainAll(ids)',src)
        self.assertIn('unavailable.contains(peer)',src)
        self.assertLess(src.index('!permitted(item,visible)'),src.index('rows.add(message)'))

    def test_currency_account_change(self):
        code=(ROOT/'scripts/apply_overlay.py').read_text()
        self.assertIn('sourceAccount == UserConfig.selectedAccount && owner > 0',code)
        self.assertIn('SharedConfig.isWaitingForPasscodeEnter || messagesDict[0].get(selectedObject.getId()) != selectedObject',code)
        self.assertIn('switchedTo(account)',(ROOT/'scripts/fast31.py').read_text())

if __name__ == '__main__':
    unittest.main()
