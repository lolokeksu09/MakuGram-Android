"""Run the actual forwarding helper against a fake picker, consent and transport."""
import pathlib
import subprocess
import sys
import tempfile
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0,str(ROOT / 'scripts'))
import selection120
import selection121

# Android APIs are unavailable in the local JVM. Keep the two confirmation
# callbacks separate so tests can cancel, change owners or revoke rights.
STUBS = '''
class Bundle { void putLong(String s,long d){} }
class TextUtils { static boolean isEmpty(CharSequence c){return c==null || c.length()==0;} }
class Toast { static int LENGTH_LONG; static Toast makeText(Object a,String s,int d){return new Toast();} void show(){} }
class TLGen_Chat {boolean slowmode_enabled;}
class TLGen_User {}
class TLGen_UserFull {boolean voice_messages_forbidden;}
class TLGen_RequirementToContact {long stars_amount;}
class TLRPC {
    static class Message {int edit_date; boolean noforwards;}
}
class MessageObject {
    static final int TYPE_TEXT=0;
    int type=1, currentAccount=1, id;
    boolean deleted;
    long group;
    MessageObject(int id,long g){this.id=id;group=g;}
    long getGroupId(){return group;}
    long getDialogId(){return 5L;}
    int getId(){return id;}
    boolean isVoice(){return false;}
    boolean isRoundVideo(){return false;}
    boolean isEditing(){return false;}
    boolean isSending(){return false;}
    boolean canForwardMessage(){return !deleted;}
    TLRPC.Message messageOwner=new TLRPC.Message();
}
class MessagesController {
    static boolean locked;
    static long price;
    static TLGen_RequirementToContact restriction;
    boolean isFrozen(){return locked;}
    boolean isMonoForum(long did){return false;}
    TLGen_User getUser(long did){return new TLGen_User();}
    TLGen_Chat getChat(long did){return new TLGen_Chat();}
    TLGen_UserFull getUserFull(long did){return null;}
    boolean checkCanOpenChat(Bundle b,DialogsActivity p){return true;}
    long getSendPaidMessagesStars(long did){return price;}
    TLGen_RequirementToContact isUserContactBlocked(long did){return restriction;}
}
class ChatObject {
    static boolean isForum(TLGen_Chat c){return false;}
    static boolean isNotInChat(TLGen_Chat c){return false;}
    static boolean canWriteToChat(TLGen_Chat c){return true;}
    static boolean canSendPlain(TLGen_Chat c){return true;}
    static boolean hasAdminRights(TLGen_Chat c){return false;}
}
class VentryDialogs {static boolean isSecret(int a,long d){return d==72;}}
class DialogObject {
    static boolean isEncryptedDialog(long did){return did==73;}
    static long getMessagesStarsPrice(TLGen_RequirementToContact b){return b==null ? 0 : b.stars_amount;}
    static String getName(int a,long did){return ""+did;}
}
class UserObject {static boolean isDeleted(TLGen_User u){return false;}}
class R {static class string {static int Cancel,Send;}}
class VentrySettings {
    static boolean ordinaryViewerMedia(MessageObject o){return o.type==1;}
    static boolean streamerForAccount(Object c,int a){return false;}
}
class LocaleController {
    static LocaleController getInstance(){return new LocaleController();}
    java.util.Locale getCurrentLocale(){return java.util.Locale.US;}
    static String getString(int n){return "";}
}
class UserConfig {static int selectedAccount=1; long getClientUserId(){return 55;}}
class MessagesStorage {static class TopicKey {long dialogId,topicId; TopicKey(long did){dialogId=did;}}}
class AndroidUtilities {static void runOnUIThread(Runnable r){r.run();}}
class AlertsCreator {
    static java.util.function.Consumer<HashMap<Long,Long>> pay;
    static int count;
    static void ensurePaidMessagesMultiConfirmation(int a,ArrayList<Long> recipients,int n,
            java.util.function.Consumer<HashMap<Long,Long>> ok){count=n;pay=ok;}
}
class AlertDialog {
    interface Button {void press(Object dialog,int which);}
    static Button accept;
    static class Builder {
        Builder(Object a,Object r){}
        Builder setTitle(String s){return this;}
        Builder setMessage(CharSequence s){return this;}
        Builder setNegativeButton(String s, Button b){return this;}
        Builder setPositiveButton(String s, Button b){accept=b;return this;}
        AlertDialog create(){return new AlertDialog();}
    }
}
class SendMessagesHelper {
    static int blocked;
    static int canSendMessageToChat(TLGen_Chat c,MessageObject m){return blocked;}
    static class SendMessageParams {
        static SendMessageParams of(Object... args){return new SendMessageParams();}
        long payStars;
    }
    static ArrayList<String> calls = new ArrayList<>();
    void sendMessage(SendMessageParams p){calls.add("note"+p.payStars);}
    int sendMessage(ArrayList<MessageObject> list,long d,boolean hidden,boolean caption,boolean n,int date,long p){
        calls.add(d+"/"+list.size()+"/"+hidden+"/"+p);
        return 0;
    }
}
class DialogsActivity {
    int getCurrentAccount(){return 1;}
    Object getParentActivity(){return this;}
    Object getResourceProvider(){return null;}
    boolean isPaused(){return false;}
    boolean isLastFragment(){return true;}
    void showDialog(AlertDialog dialog){}
    void setDelegate(Object delegate){}
    void finishFragment(){}
    MessagesController getMessagesController(){return new MessagesController();}
    UserConfig getUserConfig(){return new UserConfig();}
    SendMessagesHelper getSendMessagesHelper(){return new SendMessagesHelper();}
}
'''

CASES = '''
class Exercise {
    static void check(boolean b){if(!b)throw new AssertionError();}
    static boolean selected=true;
    static int completed;
    static ArrayList<MessageObject> chosen=new ArrayList<>();
    static void select(long... recipients) {
        AlertDialog.accept=null;
        AlertsCreator.pay=null;
        ArrayList<MessagesStorage.TopicKey> keys=new ArrayList<>();
        for(long did:recipients)keys.add(new MessagesStorage.TopicKey(did));
        check(!SelectionForward.confirm(new DialogsActivity(),keys,55,chosen,true,"note",true,0,0,
              ()->selected,()->completed++));
        keys.clear();
    }
    public static void main(String[] args) {
        MessageObject a=new MessageObject(1,111), b=new MessageObject(2,111), c=new MessageObject(3,111);
        List<MessageObject> pair=List.of(a,b);
        check(SelectionForward.wholeAlbums(pair,pair,true,true,true));
        check(!SelectionForward.wholeAlbums(pair,pair,false,true,true));
        check(!SelectionForward.wholeAlbums(pair,pair,true,true,false));
        check(!SelectionForward.wholeAlbums(pair,List.of(a,b,c),true,true,true));
        check(!SelectionForward.wholeAlbums(List.of(a),List.of(a),true,true,true));
        for (int i=1;i<=1000;i++) chosen.add(new MessageObject(i,i>=99 && i<=102 ? 7 : 0));
        check(SelectionForward.closeBeforeAlbum(chosen,97,98));
        check(!SelectionForward.closeBeforeAlbum(chosen,97,96));
        check(!SelectionForward.closeBeforeAlbum(chosen,98,99));
        int used=0,requests=0;
        for(int i=0;i<chosen.size();i++){
            used++;
            if(used==100 || SelectionForward.closeBeforeAlbum(chosen,i,used) || i==chosen.size()-1){
                check(i<98 || i>=101);
                ++requests;used=0;
            }
        }
        check(requests==11);
        chosen.add(c);
        select(2,3);check(AlertDialog.accept==null);
        chosen.remove(c);
        select(2,2);check(AlertDialog.accept==null);
        select(72,3);check(AlertDialog.accept==null);
        select(73,3);check(AlertDialog.accept==null);
        SendMessagesHelper.blocked=1;
        select(2,-3);check(AlertDialog.accept==null);
        SendMessagesHelper.blocked=0;
        select(2,3);check(AlertDialog.accept!=null && AlertsCreator.pay==null);
        selected=false;
        AlertDialog.accept.press(null,1);check(AlertsCreator.pay==null);
        selected=true;
        select(2,3);
        chosen.get(0).messageOwner.edit_date++;
        AlertDialog.accept.press(null,1);check(AlertsCreator.pay==null);
        select(2,3);MessagesController.price=10L;
        AlertDialog.accept.press(null,1);check(AlertsCreator.pay==null);
        MessagesController.price=0L;
        select(2,3);
        MessagesController.restriction=new TLGen_RequirementToContact();
        MessagesController.restriction.stars_amount=3;
        AlertDialog.accept.press(null,1);check(AlertsCreator.pay==null);
        MessagesController.restriction=null;
        select(2,3);AlertDialog.accept.press(null,1);
        check(AlertsCreator.count==1001 && AlertsCreator.pay!=null);
        HashMap<Long,Long> prices=new HashMap<>();
        prices.put(2L,5L);prices.put(3L,5L);
        AlertsCreator.pay.accept(prices);
        MessagesController.price=5L;
        select(2,3);AlertDialog.accept.press(null,1);
        UserConfig.selectedAccount=2;
        AlertsCreator.pay.accept(prices);
        UserConfig.selectedAccount=1;
        select(2,3);AlertDialog.accept.press(null,1);
        chosen.get(0).messageOwner.noforwards=true;
        AlertsCreator.pay.accept(prices);
        chosen.get(0).messageOwner.noforwards=false;
        select(2,3);AlertDialog.accept.press(null,1);
        check(SendMessagesHelper.calls.isEmpty() && completed==0);
        AlertsCreator.pay.accept(prices);
        AlertsCreator.pay.accept(prices);
        check(completed==1 && SendMessagesHelper.calls.equals(List.of("note5","2/1000/true/5","note5","3/1000/true/5")));
    }
}
'''


class Forwarding(unittest.TestCase):
    def test_confirmed_forwarding_and_album_boundaries(self):
        src=(ROOT/'src/org/telegram/ventrygram/SelectionForward.java').read_text()
        imports='\n'.join(line for line in src.splitlines() if line.startswith('import java.'))
        java=imports+'\n'+STUBS+src[src.index('public final class SelectionForward'):]+CASES
        with tempfile.TemporaryDirectory() as tmp:
            file=pathlib.Path(tmp)/'SelectionForward.java'
            file.write_text(java)
            subprocess.run(['javac','--release','17','-d',tmp,str(file)],check=True)
            subprocess.run(['java','-cp',tmp,'Exercise'],check=True)

    def test_sender_and_shared_media_wiring(self):
        anchor='if (arr.size() == 100 || a == messages.size() - 1 ||'
        new=selection121.sender(anchor)
        self.assertIn('closeBeforeAlbum(messages,a,arr.size())',new)
        for invalid in [new,anchor*2,'']:
            with self.assertRaises(ValueError):
                selection121.sender(invalid)
        raw='\n'.join([selection120.LIMIT,selection120.DELETE,selection120.CLICK,selection120.DELEGATE])
        applied=selection120.shared(raw)
        self.assertIn('wholeAlbums(result,photos.messages',applied)
        self.assertIn('SelectionForward.confirm(fragment1',applied)
        self.assertIn('makuSameMediaSelection(makuConfirmedSelection,makuOwner,false)',applied)
        self.assertNotIn('.sendMessage(',applied)
        self.assertIn('makuExpandedSnapshot()',selection121.CHECK_DIRECT)
        self.assertIn('makuForwardGroupSnapshot(expected,forwardingMessageGroup)',selection121.CHECK_DIRECT)
        self.assertIn('count > MAKU_EXPANDED_SELECTION_LIMIT',selection121.ALBUM)


if __name__ == '__main__':
    unittest.main()
