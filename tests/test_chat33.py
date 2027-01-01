# SPDX-License-Identifier: GPL-3.0-only
"""Run the chat summary and actual native opt-in flow with a deterministic controller."""
from pathlib import Path
import tempfile
import subprocess
import unittest

ROOT = Path(__file__).resolve().parents[1]
J = ROOT / 'src/org/telegram/ventrygram'
ACTION = (J/'VentryChatActions.java').read_text(encoding="utf-8")
HOOK = (ROOT/'scripts/chat_actions30.py').read_text(encoding="utf-8")


def probe(java):
    with tempfile.TemporaryDirectory() as work:
        (Path(work)/'Probe.java').write_text(java, encoding='utf-8')
        subprocess.run(['javac','--release','17','-encoding','UTF-8','Probe.java'], cwd=work, check=True)
        subprocess.run(['java','-ea','Probe'], cwd=work, check=True)


class Chat33(unittest.TestCase):
    def test_statistics_local_days_direction_and_range(self):
        src = (J/'VentryConversation.java').read_text(encoding='utf-8')
        self.assertNotIn('SharedPreferences', src)
        self.assertNotIn('messageOwner.message', src)
        probe('import java.util.*; import java.time.*;\n' + src[src.index('final class VentryConversation'):] + """
class MessageObject {
    static final int TYPE_PHOTO=1, TYPE_VIDEO=3, TYPE_ROUND_VIDEO=5, TYPE_VOICE=2, TYPE_FILE=9;
}
class Probe {
    public static void main(String[] args) {
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Moscow"));
        VentryConversation s = new VentryConversation();
        assert s.total()==0 && s.days()==0;
        long base = Instant.parse("2026-12-31T21:00:00Z").getEpochSecond();
        s.add(0, true, 2);
        assert s.total()==0;
        s.add(base+3, true, 1);
        s.add(base-1, false, 2);
        s.add(base+2, true, 3);
        s.add(base+1, false, 5);
        s.add(base, true, 9);
        s.add(base+3603, false, 0);
        assert s.total()==6 && s.sent==3 && s.received==3;
        assert s.days()==2 && s.peak()==0;
        assert s.first==base-1 && s.last==base+3603;
        assert s.photos==1 && s.video==1 && s.voice==1 && s.round==1 && s.files==1;
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"));
        s = new VentryConversation();
        s.add(Instant.parse("2026-11-01T05:30:00Z").getEpochSecond(),false,0);
        s.add(Instant.parse("2026-11-01T06:30:00Z").getEpochSecond(),false,0);
        assert s.days()==1 && s.peak()==1 && s.total()==2;
        s.add(2147483647L,true,0);
        assert s.last==2147483647L && s.days()==2;
    }
}
""")

    def test_translation_rechecks_consent_before_changing_native_state(self):
        methods = ACTION[ACTION.index('    private boolean autoEligible('):ACTION.index('    private void automaticChats(')]
        probe("""
import java.util.*;
class Probe {
    final long owner=101, peer=202;
    final int account=2;
    boolean protectedPeer, hidden, enabled, access=true, translatable=true, valid=true, dialog=true;
    boolean changed, cleared, languageHidden;
    String lang="ru";
    Runnable consent;
    Object activity;
    Probe mc=this, bridge=this;
    static class Visibility { Visibility(Object a,int b,long c){} }
    String title(long id,Visibility v){return !hidden && dialog && id==peer ? "sample" : "";}
    String title(long id){return title(id,null);}
    boolean isPeerNoForwards(long id){return protectedPeer;}
    boolean isPeerNoForwards(){return protectedPeer;}
    Probe getTranslateController(){return this;}
    boolean isFeatureAvailable(long id){return access;}
    boolean isDialogTranslatable(long id){return translatable;}
    boolean isTranslateDialogHidden(long id){return languageHidden;}
    boolean isTranslatingDialog(long id){return enabled;}
    String getDialogTranslateTo(long id){return lang;}
    boolean toggleTranslatingDialog(long id,boolean to){
        assert valid && access && id==peer && enabled!=to && !changed;
        changed=true;enabled=to;return true;
    }
    boolean valid(){return valid;}
    Probe inline(){return this;}
    void clear(){cleared=true;}
    void confirm(String a,String b,String c,Runnable action){consent=action;}
    String tr(String a,String b){return b;}
    void toast(String text){}
    public static void main(String[] args){
        for(int step=0;step<2;step++) for(int state=0;state<9;state++) for(boolean old:new boolean[]{false,true}){
            Probe p=new Probe();p.enabled=old;
            if(step==1) p.changeAutomatic(p.peer,old);
            assert !p.changed;
            switch(state){
                case 1->p.hidden=true;
                case 2->p.access=false;
                case 3->p.enabled=!old;
                case 4->p.protectedPeer=true;
                case 5->p.dialog=false;
                case 6->p.valid=false;
                case 7->p.languageHidden=true;
                case 8->p.translatable=false;
            }
            if(step==0) p.changeAutomatic(p.peer,old);
            if(p.consent!=null){p.consent.run();p.consent.run();}
            boolean allowed=state==0 || (old && state==8);
            assert p.changed==allowed && p.cleared==allowed : state+" "+old;
        }
        Probe p=new Probe();
        p.changeAutomatic(p.peer,false);
        p.lang="en";p.consent.run();
        assert !p.changed && !p.cleared;
        p.changeAutomatic(p.owner,false);
        assert !p.changed;
    }
"""+methods+"}\n")

    def test_selected_list_and_loaded_message_identity(self):
        # Exercise the generated accessors against a replacement or a deleted entry, not a local clone.
        start = HOOK.index('            @Override public int[] recentIds')
        end = HOOK.index('            @Override public boolean isPeerNoForwards()', start)
        methods = HOOK[start:end].replace('@Override ', '')
        probe("""
import java.util.*;
class Probe {
    boolean ready=true, blocked;
    boolean ready(){return ready;}
    boolean makuRejectAlbum(MessageObject m,Object group){return blocked;}
    Object getValidGroupedMessage(MessageObject m){return null;}
    static class MessageObject {
        int id; Object messageOwner=new Object();
        MessageObject(int id){this.id=id;}
        int getId(){return id;}
    }
    static class Dict {
        final TreeMap<Integer,MessageObject> values=new TreeMap<>();
        MessageObject get(int key){return values.get(key);}
        int keyAt(int i){return (int)values.keySet().toArray()[i];}
        int size(){return values.size();}
    }
    final Dict[] messagesDict={new Dict(),new Dict()};
"""+methods+"""
    public static void main(String[] args) {
        Probe p=new Probe();
        for(int i=-1;i<=600;i++){
            p.messagesDict[0].values.put(i,new MessageObject(i));
            p.messagesDict[1].values.put(i+1000,new MessageObject(i+1000));
        }
        int[] ids=p.recentIds(500);
        assert ids.length==500 && ids[0]==600 && ids[499]==101;
        p.messagesDict[0].values.remove(501);
        assert p.loaded(501)==null && p.loaded(502).id==502;
        p.messagesDict[0].values.put(502,new MessageObject(503));
        assert p.loaded(502)==null;
        p.messagesDict[0].get(504).messageOwner=null;
        assert p.loaded(504)==null && p.loaded(0)==null && p.loaded(-1)==null;
        p.blocked=true;
        assert p.loaded(506)==null;
        p.ready=false;
        assert p.recentIds(500).length==0;
    }
}
""")

    def test_actual_message_policy(self):
        # Test that a private chat aggregate uses the same exclusions as the single-message tools.
        methods = ACTION[ACTION.index('    private static boolean usableMessage('):ACTION.index('    private boolean valid()')]
        methods = methods.replace('org.telegram.tlgen.TLGen_MessageAction_messageActionEmpty', 'Empty')
        probe("""
class Probe {
    static class Empty {}
    static class Context {}
    static class ChatActivity {boolean isPeerNoForwards(){return false;}}
    static class MessagesController {
        static MessagesController getInstance(int a){return new MessagesController();}
        boolean isPeerNoForwards(long id){return false;}
    }
    static class MessageObject {
        static final int TYPE_PAID_MEDIA=4;
        int currentAccount=1,type=1,id=4;
        long dialog=33;
        MessageObject messageOwner=this;
        Object action;
        boolean noforwards,deleted,preview,isRepostPreview,isBotPendingDraft,scheduled,isRestrictedMessage;
        long getDialogId(){return dialog;} long getFromChatId(){return dialog;}
        int getId(){return id;} boolean canForwardMessage(){return true;}
        boolean isEditing(){return false;} boolean isSending(){return false;}
        boolean isSendError(){return false;} boolean isSponsored(){return false;}
        boolean isQuickReply(){return false;} boolean isStory(){return false;}
        boolean isEphemeral(){return false;} boolean isSecret(){return false;}
        boolean isSecretMedia(){return false;} boolean isHiddenSensitive(){return false;}
        boolean hasMediaSpoilers(){return false;} boolean isPaid(){return false;}
        boolean isPaidSuggestedPostProtected(){return false;} boolean hasExtendedMedia(){return false;}
        boolean hasRevealedExtendedMedia(){return false;} boolean isVoiceOnce(){return false;}
        boolean isRoundOnce(){return false;}
    }
    static class Visibility {
        boolean hidden(long id){return flag==10;}
        boolean safeForward(MessageObject m){return flag!=11;}
    }
    static class VentrySettings {
        static boolean shouldConcealMessage(Context c,int a,MessageObject m){return flag==12;}
        static boolean isFullyHiddenIncomingMessage(Context c,int a,MessageObject m){return flag==13;}
        static boolean hideReplyPreview(Context c,int a,MessageObject m){return flag==14;}
        static boolean hideOrdinaryHistoryMessage(Context c,int a,boolean group,MessageObject m){return flag==15;}
    }
    static int flag;
"""+methods+"""
    public static void main(String[] args) {
        for(flag=0;flag<17;flag++){
            MessageObject m=new MessageObject();
            switch(flag){
                case 1->m.currentAccount++;
                case 2->m.dialog++;
                case 3->m.id=-1;
                case 4->m.action=new Object();
                case 5->m.deleted=true;
                case 6->m.preview=true;
                case 7->m.noforwards=true;
                case 8->m.type=4;
                case 9->m.isRestrictedMessage=true;
                case 16->m.action=new Empty();
            }
            boolean pass=usableMessage(new ChatActivity(),m,new Context(),1,33L,new Visibility());
            assert pass==(flag==0 || flag==16) : flag;
        }
    }
}
""")

    def test_only_loaded_private_history_and_native_controller(self):
        self.assertIn('messagesDict[0].keyAt(', HOOK)
        self.assertIn('!makuRejectAlbum(m, getValidGroupedMessage(m))', HOOK)
        self.assertIn('NotificationCenter.dialogTranslate', HOOK)
        self.assertIn('ventryInline.clear()', HOOK[HOOK.index('NotificationCenter.dialogTranslate'):])
        self.assertIn('v33AutoTranslate', ACTION)
        part=ACTION[ACTION.index('    private boolean autoEligible('):ACTION.index('    private void additionalActions(')]
        for token in ['!user.deleted', '!user.bot', 'DialogObject.isUserDialog(peer)', 'peer == owner',
                      'valid()', 'Visibility(', 'isFeatureAvailable(', 'isDialogTranslatable(', 'isTranslateDialogHidden(',
                      'isPeerNoForwards(', 'getDialogTranslateTo(', 'bridge.recentIds(', 'bridge.loaded(',
                      'm.messageOwner.ttl_period', 'm.messageOwner.destroyTimeMillis', 'usableMessage(',
                      'result.isAttachedToWindow()', 'postOnAnimation(', 'isShowing()']:
            self.assertIn(token,part)
        for token in ['setHideTranslateDialog(', 'setDialogTranslateTo(', 'setChatTranslateEnabled(',
                      'getMessagesStorage(', 'sendRequest(', 'sendRequestTyped(', 'startActivity(', 'edit().put']:
            self.assertNotIn(token,part)


if __name__ == '__main__':
    unittest.main()
