# SPDX-License-Identifier: GPL-3.0-only
"""Android privacy guards: run real generated Java against isolated lifecycle and popup models."""
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts'))
import privacy121


class Privacy121(unittest.TestCase):
    def run_java(self, name, java):
        with tempfile.TemporaryDirectory() as work:
            source = Path(work) / (name + '.java')
            source.write_text(java.replace('org.telegram.ventrygram.', ''), encoding='utf-8')
            subprocess.run(['javac', '-d', work, str(source)], check=True)
            subprocess.run(['java', '-cp', work, name], check=True)

    def test_gate_before_loading_or_launching_bot(self):
        result = privacy121.chat("""
class Screen {
    void onResume() {}
}
class Activity extends Screen {
    static class Args {long chat, user; boolean getBoolean(String key,boolean fallback){return "from_news".equals(key);} long getLong(String key,int fallback){return "chat_id".equals(key)?chat:user;}}
    static class VentryDialogs {
        static boolean granted;
        static boolean isSecret(int account,long did){return account==0 && (did==17 || did==-18);}
        static boolean canStay(Activity a,int account,long did){return !isSecret(account,did)||granted;}
        static boolean allowOpen(Activity a,int account,long did){return canStay(a,account,did);}
    }
    static class View {static int INVISIBLE=4; int state; void setVisibility(int value){state=value;}}
    static class AndroidUtilities {static void runOnUIThread(Runnable r){r.run();}}
    static class FlagSecureReason {
        boolean state;
        FlagSecureReason(Object window, java.util.function.BooleanSupplier check){state=check.getAsBoolean();}
    }
    FlagSecureReason flagSecure;
    Args arguments=new Args();
    int currentAccount, started, resumed;
    boolean joinForNews, finished;
    long dialog_id;
    View fragmentView=new View();
    Activity getParentActivity(){return this;}
    Object getWindow(){return this;}
    boolean isPaused(){return false;}
    void finishFragment(boolean animate){finished=true;}
    public boolean onFragmentCreate() {
        if (arguments.getBoolean("from_news", false)) {
            joinForNews = true;
        }
        started++;
        dialog_id=arguments.chat!=0 ? -arguments.chat : arguments.user;
        flagSecure = new FlagSecureReason(getParentActivity().getWindow(), () ->
            false);
        return true;
    }
    public void onResume() {
        super.onResume();
        resumed++;
    }
    public static void main(String[] args) {
        Activity a=new Activity();
        a.arguments.user=17;
        if(a.onFragmentCreate() || a.started!=0 || a.joinForNews)throw new AssertionError();
        a.arguments.chat=18; a.arguments.user=7;
        if(a.onFragmentCreate() || a.started!=0)throw new AssertionError();
        VentryDialogs.granted=true;
        if(!a.onFragmentCreate() || !a.joinForNews || !a.flagSecure.state)throw new AssertionError();
        a.onResume(); VentryDialogs.granted=false; a.onResume();
        if(a.resumed!=1 || !a.finished || a.fragmentView.state!=4)throw new AssertionError();
        Activity b=new Activity(); b.currentAccount=1; b.arguments.chat=18;
        if(!b.onFragmentCreate() || b.flagSecure.state)throw new AssertionError();
    }
}
""")
        self.run_java('Activity', result)

    def test_legacy_replies_do_not_restore_private_messages(self):
        result = privacy121.notifications("""
import java.util.*;
class Notices {
    int currentAccount;
    static class VentryDialogs {static Set<String> secretIds(int a){return Collections.singleton("-17");}}
    static class Port120 {static boolean mute; static boolean muted(){return mute;}}
    static class UserConfig {static int selectedAccount=1;}
    static class VentrySettings {
        static boolean hidden,active;
        static boolean maskAccount(Object c,int a,int b){
            if(a!=1 || b!=0) throw new AssertionError();
            return hidden || active;
        }
        static java.util.function.Predicate<MessageObject> notificationFilter(int account){
            return m -> VentryDialogs.secretIds(account).contains(Long.toString(m.did)) || m.did==202;
        }
    }
    static class ApplicationLoader {static Object applicationContext;}
    static class AndroidUtilities {static void runOnUIThread(Runnable r){r.run();}}
    static class MessageObject {long did; MessageObject(long id){did=id;} long getDialogId(){return did;}}
    ArrayList<MessageObject> popupMessages=new ArrayList<>(),popupReplyMessages=new ArrayList<>();
    ArrayList<MessageObject> makuPublicPushes(){return new ArrayList<>();}
    public boolean hasMessagesToReply() {
        return !pushMessages.isEmpty();
    }
    void reply(ArrayList<MessageObject> popupArray){
                    popupReplyMessages = popupArray;
    }
    void push(ArrayList<MessageObject> popupArrayAdd){
                    popupMessages.addAll(0, popupArrayAdd);
    }
    public void showNotifications() {
    }
    static ArrayList<MessageObject> rows(){return new ArrayList<>(Arrays.asList(new MessageObject(-17),new MessageObject(13),new MessageObject(202)));}
    public static void main(String[] args) {
        Notices n=new Notices();
        n.reply(rows()); n.push(rows());
        if(n.popupMessages.size()!=1 || n.popupReplyMessages.get(0).did!=13 || n.hasMessagesToReply())throw new AssertionError();
        VentrySettings.hidden=true; n.showNotifications(); n.reply(rows()); n.push(rows());
        if(!n.popupMessages.isEmpty()||!n.popupReplyMessages.isEmpty())throw new AssertionError();
        for(boolean a:new boolean[]{false,true})for(boolean b:new boolean[]{false,true}){
            VentrySettings.active=a;VentrySettings.hidden=b;
            if(n.makuSuppressPopups()!=(a||b))throw new AssertionError();
        }
        VentrySettings.active=false;
        VentrySettings.hidden=false; Port120.mute=true;n.push(rows());
        if(!n.popupMessages.isEmpty())throw new AssertionError();
    }
}
""")
        self.run_java('Notices', result)

    def test_folder_changes_and_account_switch_revoke_access(self):
        src = (ROOT / 'src/org/telegram/ventrygram/VentryDialogs.java').read_text(encoding='utf-8')
        self.assertIn('grants.get(page)',src)
        self.assertIn('grants.put(target, new VentryDialogPolicy.Access(owner, did,',src)
        self.assertIn('self.pin(folder, false, () -> self.open(did, folder, message))',src)
        self.assertIn('public static void switched(int previous, int next) {\n        lockFolders();',src)
        self.assertIn('pin(folders.get(index), false, () -> confirmDisable(',src)
        self.assertEqual(src.count('updateFolders(false)'),1)
        self.assertIn('p.contains(FOLDERS) || p.contains(SECRET)',src)
        self.assertIn('VentryDialogPolicy.folderCandidate(',src)
        self.assertIn('change.putStringSet("localPeers120." + folder, new HashSet<>(members(existing)))',src)
        self.assertNotIn('putString("localPin120." + folder, code',src)
        self.assertIn('lockFolders()',privacy121.launch('    protected void onPause() {\n        super.onPause();'))

    def test_avatar_binding_does_not_cover_regular_media(self):
        source = """
import java.io.File;
class Receiver {
    private int currentAccount;
    boolean isVisible=true;
    int unmasked;
    static class Canvas {}
    static class RectF {RectF(float x,float y,float a,float b){}}
    static class Drawable {}
    static class ImageLocation {}
    static class ApplicationLoader {static Object applicationContext;}
    static class TLGen_User {} static class TLGen_Chat {}
    static class VentrySettings {
        static boolean streamerForAccount(Object c,int a){return a==0;}
    }
    static class StreamerAvatar {
        static boolean draw(Canvas canvas,int account,Object image){return account==0;}
    }
    void avatar(Object object) {
        setImageBitmap(new Drawable());
    }

    public static File getAvatarLocalFile(int currentAccount, TLObject obj) {
        return null;
    }
    static class TLObject {}
    public void setImageBitmap(Drawable bitmap) {
    }
    public void setImage(ImageLocation mediaLocation, String mediaFilter, ImageLocation imageLocation, String imageFilter, ImageLocation thumbLocation, String thumbFilter, Drawable thumb, long size, String ext, Object parentObject, int cacheType) {
    }
    static class Temp {ImageLocation mediaLocation;}
    void restore(Temp temp) {
            setImage(temp.mediaLocation,null,null,null,null,null,null,0,null,null,0);
    }
    void reload(ImageLocation currentMediaLocation) {
        setImage(currentMediaLocation,null,null,null,null,null,null,0,null,null,0);
    }
    public boolean draw(Canvas canvas) {
        unmasked++;
        return true;
    }
    public static void main(String[] args) {
        Receiver r=new Receiver();
        r.avatar(new TLGen_User()); r.restore(new Temp()); r.reload(null); r.draw(null);
        r.avatar(new TLGen_Chat()); r.draw(null);
        if(r.unmasked!=0)throw new AssertionError();
        r.setImage(null,null,null,null,null,null,null,0,null,null,0);
        r.draw(null);
        if(r.unmasked!=1)throw new AssertionError();
        r.avatar(new TLGen_User()); r.setImageBitmap(new Drawable()); r.draw(null);
        r.currentAccount=1; r.avatar(new TLGen_User()); r.draw(null);
        if(r.unmasked!=3)throw new AssertionError();
        r.currentAccount=0; r.draw(null);
        if(r.unmasked!=3)throw new AssertionError();
    }
}
"""
        self.run_java('Receiver', privacy121.image_receiver(source))
        with self.assertRaisesRegex(ValueError, 'background draw paths'):
            privacy121.image_receiver(source + 'class BackgroundThreadDrawHolder {}')

    def test_overlay_fails_closed(self):
        for patch in privacy121.PATCHES.values():
            with self.subTest(patch=patch.__name__), self.assertRaises(ValueError):
                patch('unrecognized source')


if __name__ == '__main__':
    unittest.main()
