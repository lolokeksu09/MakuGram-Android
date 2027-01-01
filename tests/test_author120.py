"""Offline regression checks for native topic scope and actual membership evidence."""
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
import author120

SRC = ROOT / 'src/org/telegram/ventrygram'


class AuthorTest(unittest.TestCase):
    def test_scoped_search_and_dates(self):
        period = author120.period((SRC / 'NewbiePeriod.java').read_text(encoding="utf-8"))
        settings = author120.settings((SRC / 'VentrySettings.java').read_text(encoding="utf-8"))
        start = settings.index('        if (chat.megagroup) {', settings.index('// Conflicting records'))
        cache = settings[start:settings.index('        if (!found && joined == 0', start)]
        java = '''package org.telegram.ventrygram;

public class AuthorCheck {
    private static void check(boolean ok) { if (!ok) throw new AssertionError(); }
''' + author120.SCOPE + '''
    static final class User { long id = 3900000001L; }
    static final class Chat { boolean megagroup=true; long id=3; }
    static final NewbiePeriod.Recent RECENT_MEMBERS = new NewbiePeriod.Recent();
    static boolean hasMembership(User user, Chat chat) {
        int now=200, account=0, joined=0;
        long owner=1;
        boolean found=false;
''' + cache + '''
        return found;
    }
    public static void main(String[] args) {
        User user=new User();
        Chat chat=new Chat();
        RECENT_MEMBERS.reset(0,1,chat.id,200);
        check(!hasMembership(user,chat));
        RECENT_MEMBERS.record(user.id,0);
        check(hasMembership(user,chat));
        user.id++;
        check(!hasMembership(user,chat));
        check(makuAuthorScope(false,false,false,false,0,0,0,0));
        check(makuAuthorScope(false,true,false,false,0,0,0,0));
        check(!makuAuthorScope(false,false,true,false,0,0,0,0));
        check(!makuAuthorScope(false,true,false,false,7,0,0,0));
        check(makuAuthorScope(true,true,true,false,1,1,1,0));
        check(makuAuthorScope(true,true,true,false,75,75,75,0));
        check(!makuAuthorScope(true,false,true,false,75,75,75,0));
        check(!makuAuthorScope(true,true,true,true,75,75,75,0));
        check(!makuAuthorScope(true,true,true,false,75,75,75,-3));
        check(!makuAuthorScope(true,true,true,false,75,74,75,0));
        check(!makuAuthorScope(true,true,true,false,75,75,74,0));
        check(!makuAuthorScope(true,true,true,false,0,0,0,0));
        long wide = (long) Integer.MAX_VALUE + 1;
        check(!makuAuthorScope(true,true,true,false,wide,wide,wide,0));

        NewbiePeriod.Recent r = new NewbiePeriod.Recent();
        r.reset(0,1,3,200);
        r.record(7,150);
        check(r.joined(0,1,3,7,200)==150);
        check(r.resolve(0,1,3,7,200,true,149)==0);
        check(r.resolve(0,1,3,7,200,true,0)==0);
        check(r.resolve(0,1,3,7,200,true,150)==150);
        check(r.resolve(0,1,3,7,200,false,0)==150);
        check(r.resolve(0,1,3,8,200,true,150)==150);
        check(r.joined(0,1,3,8,200)==0);
        r.record(8,201);
        check(r.joined(0,1,3,8,202)==0);
        r.record(9,0);
        check(r.joined(0,1,3,9,202)==0);
        r.record(1,159);
        check(r.joined(0,1,3,1,202)==0);
        check(!NewbiePeriod.isNewbie(150,149,200,7));
        check(!NewbiePeriod.isNewbie(150,201,200,7));
        check(!NewbiePeriod.isNewbie(150,160,150+7*86400,7));
        check(NewbiePeriod.isNewbie(150,160,200,7));
        check(r.joined(0,1,3,7,319)==150);
        check(r.joined(0,1,3,7,320)==0);
        check(r.joined(0,1,3,7,210)==0);
        r.reset(0,1,3,200);
        r.record(7,150);
        r.record(7,180);
        check(r.joined(0,1,3,7,205)==0);
        for (int i=0;i<4;i++) {
            r.reset(0,1,3,200);
            r.record(7,150);
            check(r.joined(i==0?1:0,i==1?2:1,i==2?4:3,7,i==3?199:202)==0);
            check(r.joined(0,1,3,7,202)==0);
        }
        r.reset(0,1,3,200);
        for (int i=2;i<=202;i++) r.record(i,144);
        check(r.joined(0,1,3,201,207)==144);
        check(r.joined(0,1,3,202,207)==0);
    }
}
'''
        with tempfile.TemporaryDirectory() as work:
            for name, src in [('NewbiePeriod', period), ('AuthorCheck', java)]:
                (Path(work) / (name + '.java')).write_text(src, encoding="utf-8")
            subprocess.run(['javac', '--release', '17', '-encoding', 'UTF-8', '-d', work,
                            'AuthorCheck.java', 'NewbiePeriod.java'], cwd=work, check=True)
            subprocess.run(['java', '-cp', work, 'org.telegram.ventrygram.AuthorCheck'], check=True)

    def test_ordinary_members_only(self):
        settings = author120.settings((SRC / 'VentrySettings.java').read_text(encoding='utf-8'))
        method = settings[settings.index('private static int membershipDate('):settings.index('/** Only optional outgoing')]
        for guard in ['TLRPC.TL_channelParticipant && !member.left', 'member.peer.user_id == user',
                      'full.participants_hidden', 'UserConfig.selectedAccount', 'getClientUserId() != owner',
                      'VentryDialogs.isSecret(', 'streamerForAccount(', 'RECENT_MEMBERS.resolve(',
                      'NewbiePeriod.isNewbie(joined, message.messageOwner.date, now,']:
            self.assertIn(guard, method)
        for banned in ['sendRequest(', 'TL_channelParticipantAdmin', 'putLong(', 'currentTimeMillis(']:
            self.assertNotIn(banned, method)
        labels = author120.labels((SRC / 'VentrySettingsActivity.java').read_text(encoding="utf-8"))
        self.assertIn('In a topic, results stay within that topic.', labels)

    def test_incompatible_overlay_rejected(self):
        for fn in (author120.members, author120.chat, author120.settings, author120.labels, author120.period):
            with self.assertRaises(ValueError):
                fn('incompatible source')


if __name__ == '__main__':
    unittest.main()
