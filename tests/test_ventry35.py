"""Device-free checks for the same policies used by the Android controls."""
import re
import subprocess
import tempfile
import unittest
from pathlib import Path

J = Path(__file__).resolve().parents[1] / 'src/org/telegram/ventrygram'


class Ventry35(unittest.TestCase):
    def run_java(self, files, body):
        with tempfile.TemporaryDirectory() as work:
            probe = Path(work) / 'Probe.java'
            probe.write_text('package org.telegram.ventrygram; import java.util.*; class Probe {'
                             'public static void main(String[] args) {' + body + '}}')
            subprocess.run(['javac', '--release', '17', '-d', work, probe,
                            *(J / (f+'.java') for f in files.split())], check=True)
            subprocess.run(['java', '-ea', '-cp', work, 'org.telegram.ventrygram.Probe'], check=True)

    def test_long_typos_and_exact_priority(self):
        self.run_java('SettingsCategorySearch VentrySearch', """
            assert SettingsCategorySearch.matches("уведомления", "уведамлния");
            assert SettingsCategorySearch.matches("конвертер", "канвертр");
            assert SettingsCategorySearch.matches("notifications", "notificatonsz");
            assert SettingsCategorySearch.matches("performance", "perfrmane");
            assert !SettingsCategorySearch.matches("меню", "меня");
            assert !SettingsCategorySearch.matches("перевод", "пeривод");
            assert !SettingsCategorySearch.matches("конвертер", "канварта");
            assert !SettingsCategorySearch.matches("таймер", "тиымар");
            assert !SettingsCategorySearch.matches("ghost", "x".repeat(300));
            assert VentrySearch.hits("канвертр валют", true).get(0)[0].equals("MESSAGES");
            assert VentrySearch.hits("конвертер валют", true).get(0)[0].equals("MESSAGES");
            assert VentrySearch.hits("АМОЛЕД", false).get(0)[0].equals("DESIGN");
            assert VentrySearch.hits("недавние изменения", true).get(0)[2].equals("back-recent");
            assert VentrySearch.hits("settings conflicts", false).get(0)[2].equals("check-options");
        """)

    def test_session_undo_and_account_boundaries(self):
        self.run_java('VentryShortcuts VentryBackupData VentryTuning', """
            var changes = new VentryTuning.Recent();
            var state = new HashMap<String,Object>();
            state.put("streamerMode", true); state.put("ghostMode", true);
            state.put("v30Work.color.99",2); state.put("v30Snapshot0", "never");
            state.put("spamKeywords","never"); state.put("vaultPin","never");
            changes.open(8, state);
            state.put("ghostMode", false); changes.changed(8, state);
            assert changes.items(8).isEmpty();
            state.put("v3Glass", false); state.put("v3Lite", true);
            changes.changed(8, state); changes.changed(8, state);
            assert changes.items(8).size()==1;
            var first=changes.last(8);
            assert first.before.isEmpty() && first.after.size()==2;
            assert first.checkedDelta(9, state, true)==null;
            assert first.checkedDelta(8, state, true).containsKey("v3Glass");
            assert first.checkedDelta(8, state, true).get("v3Glass")==null;
            state.put("v3Motion", false);
            assert first.checkedDelta(8, state, true)==null;
            changes.changed(8, state);
            assert changes.last(8)!=first && changes.last(9)==null;
            assert changes.items(9).isEmpty();
            for(int i=0;i<30;i++){
                state.put("v3Motion", i%2==0);
                changes.changed(8, state);
            }
            assert changes.items(8).size()==8;
            var last=changes.last(8);
            changes.undone(8,last);
            assert changes.last(8)!=last && changes.items(8).size()==7;
            changes.open(9, Map.of()); changes.changed(8, state);
            assert changes.items(9).isEmpty() && changes.items(8).isEmpty();
            changes.open(8,state); state.put("v3Glass", true); changes.changed(8,state);
            changes.open(8,Map.of("v3Glass",false));
            assert changes.last(8)==null;
        """)

    def test_profiles_conflicts_and_local_colors(self):
        self.run_java('VentryShortcuts VentryBackupData VentryTuning', """
            for(int i=0;i<3;i++){
                var p=VentryTuning.preset(i);
                assert p.size()==5 && VentryBackupData.snapshot(p).equals(p);
                assert VentryTuning.conflicts(p,0)==0;
                assert !p.containsKey("ghostMode") && !p.containsKey("v30Snapshot0");
            }
            assert VentryTuning.conflicts(Map.of("v3Lite",true,"v3HighRefresh",true),0)==1;
            assert VentryTuning.conflicts(Map.of("v3CleanArchive",true,"archiveShortcut",true),0)==2;
            assert VentryTuning.conflicts(Map.of("menuHide8",true),8)==4;
            assert VentryTuning.conflicts(Map.of("menuHide8",true),3)==0;
            assert VentryTuning.conflicts(Map.of("v3ChatStyle",false,"compactChatList",true),0)==0;
            assert VentryTuning.conflicts(Map.of("v3ChatStyle",false,"studioPreviewSize",2),0)==8;
            assert VentryTuning.conflicts(Map.of("v3ChatStyle",false,"studioRowGap",1),0)==8;
            assert VentryTuning.conflicts(Map.of("v3Lite",true,"v3HighRefresh",true,
               "v3CleanArchive",true,"archiveShortcut",true,"menuHide3",true),3)==7;
            for(int base=1;base<=5;base++) for(int a=0;a<=5;a++) for(int b=0;b<=5;b++){
                int tint=VentryTuning.tint(a,b);
                int packed=VentryTuning.chat(base,tint);
                assert (packed&15)==base && ((packed>>4)&15)==a && ((packed>>8)&15)==b;
                if(a==0 && b==0)assert packed==base;
            }
            assert VentryTuning.chat(0,42)==0 && VentryTuning.chat(6,0)==0;
            assert VentryTuning.chat(3, -1)==3 && VentryTuning.chat(3, 0x66)==3;
        """)

    def test_chat_bubble_contrast_including_selection(self):
        # Exercise the actual draw method. Supply only the Android key identifiers and
        # the ARGB interpolation used by ColorUtils. All palette entries are opaque.
        actions = (J/'VentryChatActions.java').read_text()
        paint = actions[actions.index('    public static int paint('):actions.index('    /** One snapshot per list.')]
        style = (J/'VentryStyle.java').read_text()
        colors = style[style.index('    static final int[] DAY'):style.index('    private static volatile')]
        palette = style[style.index('    static int palette('):style.index('    private static int tone(')]
        fields = sorted(set(re.findall(r'Theme[.](key_\w+)', paint)))
        keys = ''.join(f'static final int {k}={i};' for i,k in enumerate(fields))
        check = """
            class Theme { """ + keys + """ }
            class VentryStyle { """ + colors + palette + """ }
            class ColorUtils {
                static int blendARGB(int a,int b,float f) {
                    int c=0xff000000;
                    for (int s=0;s<24;s+=8)
                        c|=(int)(((a>>>s)&255)*(1-f)+((b>>>s)&255)*f)<<s;
                    return c;
                }
            }
            class Ink {
                static double luma(int c) {
                    double y=.05;
                    for (double w : new double[]{.0722,.7152,.2126}) {
                        double u=(c&255)/255.0;
                        y+=w*(u<=.04045 ? u/12.92 : Math.pow((u+.055)/1.055,2.4));
                        c>>>=8;
                    }
                    return y;
                }
                """ + paint.replace('androidx.core.graphics.ColorUtils','ColorUtils') + """
            }
            for (int base=1;base<=5;base++) for (int in=0;in<=5;in++) for (int out=0;out<=5;out++) {
                int local=VentryTuning.chat(base,VentryTuning.tint(in,out));
                for (boolean night:new boolean[]{false,true}) for (boolean sent:new boolean[]{false,true}) {
                    int normal=Ink.paint(local,sent?Theme.key_chat_outBubble:Theme.key_chat_inBubble,-1,night);
                    int active=Ink.paint(local,sent?Theme.key_chat_outBubbleSelected:Theme.key_chat_inBubbleSelected,-1,night);
                    assert normal!=active;
                    for (int bg:new int[]{normal,active}) for (int key:new int[]{
                            sent?Theme.key_chat_messageTextOut:Theme.key_chat_messageTextIn,
                            sent?Theme.key_chat_messageLinkOut:Theme.key_chat_messageLinkIn,
                            sent?Theme.key_chat_outTimeText:Theme.key_chat_inTimeText}) {
                        double a=Ink.luma(bg), b=Ink.luma(Ink.paint(local,key,-1,night));
                        double contrast=Math.max(a,b)/Math.min(a,b);
                        assert contrast>=4.5 : "ratio="+contrast+" base="+base+" in="+in+" out="+out+" dark="+night;
                    }
                }
            }
        """
        self.run_java('VentryTuning VentryBackupData VentryShortcuts VentryStudioData', check)

    def test_notice_copy_rechecks_sender_after_delivery(self):
        src=(J/'Port120.java').read_text()
        start=src.index('    static boolean copyAllowed(')
        method=src[start:src.index('    private static PendingIntent action',start)]
        self.assertIn('copyAllowed(c,a,did,', src[src.index("    public static boolean handle("):])
        self.assertIn('copyAllowed(app(),a,did,', src)
        with tempfile.TemporaryDirectory() as work:
            probe=Path(work)/'Notice.java'
            probe.write_text("""class Notice {
              static class Context {}
              static class UserConfig { static int selectedAccount=0; }
              static class UserObject { static long VERIFY=489000, OAUTH=489001; }
              static long owner(int a) { return a==0 ? 11 : a==1 ? 12 : 0; }
              static class HiddenUsers {
                 enum Mode {MASK, FULL}
                 long peer;
                 boolean containsUsernames(){return false;}
              }
              static class VentrySettings {
                 static boolean stream,broken;
                 static HiddenUsers mask=new HiddenUsers(), full=new HiddenUsers();
                 static boolean maskAccount(Context c,int a,int b){return stream;}
                 static boolean hiddenUsersEnabled(Context c,long user,HiddenUsers.Mode m){return true;}
                 static HiddenUsers hiddenUsers(Context c,long user,HiddenUsers.Mode m){
                   if(broken) throw new IllegalArgumentException();
                   return m==HiddenUsers.Mode.MASK ? mask : full;
                 }
                 static boolean matchesHiddenPeer(HiddenUsers h,int a,long u,long id){return id>0 && id==h.peer;}
              }
              static class MessagesController {
                 static MessagesController getInstance(int a){return new MessagesController();}
                 Object getUser(long peer){return null;}
              }
              """+method+"""
              public static void main(String[] args) {
                Context c=new Context();
                assert copyAllowed(c,0,-439,45);
                VentrySettings.mask.peer=45;
                assert !copyAllowed(c,0,-439,45);
                assert !copyAllowed(c,0,45,17);
                assert copyAllowed(c,0,-439,17);
                VentrySettings.full.peer=17;
                assert !copyAllowed(c,0,-439,17);
                assert !copyAllowed(c,1,777000,25);
                assert !copyAllowed(c,1,-1,489001);
                assert !copyAllowed(c,0,-439,0);
                assert !copyAllowed(c,2,10,10);
                VentrySettings.stream=true;
                assert !copyAllowed(c,1,-439,62);
                VentrySettings.stream=false; VentrySettings.broken=true;
                assert !copyAllowed(c,0,-439,62);
              }
            }""")
            subprocess.run(['java','-ea','--source','17',probe],check=True)


if __name__ == "__main__":
    unittest.main()
