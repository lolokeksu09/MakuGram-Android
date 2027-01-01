# SPDX-License-Identifier: GPL-3.0-only
"""Compile production handlers against controllable, offline Telegram/Android doubles."""
from pathlib import Path
import subprocess
import tempfile
import unittest

SRC = Path(__file__).resolve().parents[1] / 'src/org/telegram/ventrygram'


def section(name, start, end=None):
    text = (SRC / name).read_text()
    i = text.index(start)
    return text[i:] if end is None else text[i:text.index(end, i)]


class DataLifecycle36(unittest.TestCase):
    def run_java(self, name, java, *sources):
        with tempfile.TemporaryDirectory() as output:
            main = Path(output) / (name + '.java')
            main.write_text(java)
            subprocess.run(['javac', '--release', '17', '-d', output, main,
                            *(SRC / item for item in sources)], check=True)
            subprocess.run(['java', '-ea', '-cp', output, 'org.telegram.ventrygram.' + name], check=True)

    def test_stop_queue_at_both_stages_and_timeout(self):
        session = section('VentryModeration.java', '    private static final class Session {')
        self.run_java('ModerationCase', '''package org.telegram.ventrygram;
import java.util.*;
import java.util.function.*;
public class ModerationCase {
 static class Activity {boolean isFinishing(){return false;} boolean isDestroyed(){return false;}}
 static class BaseFragment {
    Activity a=new Activity();
    boolean isPaused(){return false;} Activity getParentActivity(){return a;}
    int getCurrentAccount(){return 0;} Object getResourceProvider(){return null;}
    AlertDialog showDialog(AlertDialog d) { d.show();return d; }
    AlertDialog showDialog(AlertDialog d,Consumer<Object> listener){d.dismiss=listener;return showDialog(d);}
 }
 static class AlertDialog {
    static int ALERT_TYPE_SPINNER=1; boolean shown;
    void setMessage(String text){}
    interface Button {void press(Object dialog,int which);}
    Consumer<Object> cancel, dismiss;
    void setOnCancelListener(Consumer<Object> c){cancel=c;}
    void setOnDismissListener(Consumer<Object> c){dismiss=c;}
    void setCanCancel(boolean c){}
    void show(){shown=true;} boolean isShowing(){return shown;}
    void dismiss(){shown=false;dismiss.accept(null);}
    void pressCancel(){cancel.accept(null);dismiss();}
    static class Builder {
      Builder(Activity a,Object o){}
      Builder setTitle(String s){return this;} Builder setMessage(String s){return this;}
      Builder setNegativeButton(String s,Button button){return this;}
      Builder setPositiveButton(String s,Object o){return this;} AlertDialog create(){return new AlertDialog();}
    }
 }
 static class TLGen_User {long id=4;}
 static class TLGen_InputChannel {}
 static class TLGen_InputChannel_inputChannel extends TLGen_InputChannel {}
 static class TLGen_InputPeer {long user_id=4;}
 static class TLGen_InputPeer_inputPeerUser extends TLGen_InputPeer {}
 static class TLMethod_channels_getParticipant {TLGen_InputChannel channel; TLGen_InputPeer participant;}
 static class TLMethod_channels_editBanned extends TLMethod_channels_getParticipant {TLRPC.TL_chatBannedRights banned_rights;}
 static class TLGen_Peer_peerUser {long user_id=4;}
 static class TLGen_Updates {}
 static class TLRPC {
    static class ChannelParticipant {TLGen_Peer_peerUser peer=new TLGen_Peer_peerUser();}
    static class TL_channelParticipant extends ChannelParticipant {}
    static class TL_channelParticipantBanned extends ChannelParticipant {TL_chatBannedRights banned_rights=new TL_chatBannedRights();}
    static class TL_chatBannedRights {boolean view_messages;int until_date;}
 }
 static class TLGen_channels_ChannelParticipant {TLRPC.ChannelParticipant participant=new TLRPC.TL_channelParticipant();}
 static class MessagesController {
    static MessagesController getInstance(int a){return new MessagesController();}
    TLGen_User getUser(long i){return new TLGen_User();}
    TLGen_InputChannel getInputChannel(long i){return new TLGen_InputChannel_inputChannel();}
    TLGen_InputPeer getInputPeer(TLGen_User u){return new TLGen_InputPeer_inputPeerUser();}
    void processUpdates(TLGen_Updates u,boolean b){} void loadFullChat(long id,int n,boolean b){}
 }
 static class Failure {String text;}
 static class ConnectionsManager {
    static BiConsumer<Object,Failure> response;
    static int sent,edits,cancelled;
    static ConnectionsManager getInstance(int a){return new ConnectionsManager();}
    int sendRequest(Object request,BiConsumer<Object,Failure> callback){if(request instanceof TLMethod_channels_editBanned) edits++;response=callback;return ++sent;}
    void cancelRequest(int token,boolean notify){cancelled++;}
 }
 static class AndroidUtilities {static void runOnUIThread(Runnable r){r.run();}
    static Runnable pending;
    static void runOnUIThread(Runnable r,long timeout){pending=r;}
    static void cancelRunOnUIThread(Runnable r){if(pending==r) pending=null;}}
 static class UserConfig {static int selectedAccount=0;static UserConfig getInstance(int a){return new UserConfig();} long getClientUserId(){return 7;}}
 static boolean canBan(int a,long user,long chat){return true;}
 static boolean candidate(TLGen_User u,long owner){return true;}
 static String tr(String ru,String en){return ru;}
 public static void main(String[] args) {
    for(boolean edit:new boolean[]{false,true}) for(boolean timeout:new boolean[]{false,true}){
      int[] finished={0};
      ConnectionsManager.sent=ConnectionsManager.edits=ConnectionsManager.cancelled=0;
      Session s=new Session(new BaseFragment(),0,7,10,List.of(new TLGen_User(),new TLGen_User()),
                            false,()->true,()->finished[0]++);
      s.begin();
      if(edit) ConnectionsManager.response.accept(new TLGen_channels_ChannelParticipant(),null);
      var late=ConnectionsManager.response;
      if(timeout) AndroidUtilities.pending.run();
      else s.progress.pressCancel();
      assert finished[0]==1 && s.ended && !s.progress.isShowing();
      assert ConnectionsManager.cancelled==(edit?0:1);
      assert ConnectionsManager.sent==(edit?3:1);
      if(edit && timeout) {
         var verified=new TLGen_channels_ChannelParticipant();
         var ban=new TLRPC.TL_channelParticipantBanned();
         ban.banned_rights.view_messages=true;
         verified.participant=ban;
         ConnectionsManager.response.accept(verified,null);
         assert s.applied==1;
      }
      late.accept(edit?new TLGen_Updates():new TLGen_channels_ChannelParticipant(),null);
      assert finished[0]==1 && s.applied==(edit?1:0) && ConnectionsManager.edits==(edit?1:0);
    }
 }
''' + session, 'ModerationResult.java')

    def test_replace_preview_filter_and_tombstone(self):
        event = section('VentryFeed.java', '        if (event==NotificationCenter.messagesDeleted &&',
                        '    private boolean rightsPending;')
        changed = section('VentryFeed.java', '    private boolean changed(MessageObject message)', '    private void load(')
        self.run_java('FeedCase', '''package org.telegram.ventrygram;
import java.util.*;
public class FeedCase {
    static class NotificationCenter {static int messagesDeleted=1, replaceMessagesObjects=2;}
    static class VentryChatActions {static class Visibility {}}
    static class TLRPC {
        record Peer(long id){}
        static class Message {int date=1,id,edit_date;Peer peer_id; String text; boolean allowed=true;}
        static class TL_messageEmpty extends Message {}
    }
    static class MessageObject {
        TLRPC.Message messageOwner;
        int currentAccount;
        MessageObject(int account,TLRPC.Message item,boolean a,boolean b) {messageOwner=item;currentAccount=account;}
        MessageObject(long did,int id,String text) {
            messageOwner=new TLRPC.Message();
            messageOwner.peer_id=new TLRPC.Peer(did);messageOwner.id=id;messageOwner.text=text;
        }
        long getDialogId(){return messageOwner.peer_id.id();}
        long getChannelId(){return -getDialogId();}
        int getId(){return messageOwner.id;}
        boolean isDocument(){return false;}
        boolean isVideo(){return false;}
        boolean isPhoto(){return true;}
    }
    record RowInfo(long id,long bytes){}
    static class Page {ArrayList<MessageObject> accepted=new ArrayList<>();}
    static class Window {void dismiss(){throw new AssertionError();}}
    Window window=new Window();
    Page processing=new Page();
    int account=0,kind;
    long min,max,from,until,loadingPeer=-31;
    boolean gallery,loading=true;
    Map<Long,Integer> offsets=Map.of(-31L,0,-32L,0);
    Map<String,MessageObject> pageEdits=new HashMap<>();
    Set<String> stale=new HashSet<>();
    ArrayList<MessageObject> rows=new ArrayList<>();
    Map<MessageObject,RowInfo> metadata=new IdentityHashMap<>();
    VentryChatActions.Visibility visibility(){return new VentryChatActions.Visibility();}
    boolean permitted(TLRPC.Message m, VentryChatActions.Visibility v){return m.allowed;}
    boolean safe(MessageObject m, VentryChatActions.Visibility v){return !changed(m);}
    long size(MessageObject m){return 1024*1024;}
    void render(){}
    void deliver(int event,Object...args) {
''' + event + changed + '''
    void edit(MessageObject m){deliver(NotificationCenter.replaceMessagesObjects,m.getDialogId(),List.of(m));}
    public static void main(String[] args) {
        FeedCase c=new FeedCase();
        var first=new MessageObject(-31,12,"hello");
        var other=new MessageObject(-32,12,"other");
        var pending=new MessageObject(-31,14,"before");
        c.rows.add(first);c.rows.add(other);
        c.processing.accepted.add(pending);
        c.metadata.put(first,new RowInfo(11,0));c.metadata.put(other,new RowInfo(12,0));c.metadata.put(pending,new RowInfo(13,0));
        c.edit(first);
        assert c.rows.size()==2 && c.rows.get(0)!=first && c.metadata.get(c.rows.get(0)).id==11;
        MessageObject current=new MessageObject(-31,12,"updated");
        current.messageOwner.edit_date=15;
        c.edit(current);
        c.edit(new MessageObject(-31,12,"stale preview"));
        assert c.rows.get(0).messageOwner.text.equals("updated") && c.rows.get(1)==other;
        // The outstanding history page may not have reached this message yet.
        assert c.pageEdits.get("-31:12")==current : "stale preview replaced the pending edit";
        var during=new MessageObject(-31,14,"during load");
        during.messageOwner.edit_date=16;
        var stale=new MessageObject(-31,14,"late thumbnail");
        c.deliver(NotificationCenter.replaceMessagesObjects,-31L,List.of(during,stale));
        assert c.processing.accepted.get(0).messageOwner.text.equals("during load");
        assert c.pageEdits.get("-31:14")==during;
        var restricted=new MessageObject(-31,15,"protected");
        restricted.messageOwner.allowed=false;
        c.edit(restricted);
        c.edit(new MessageObject(-31,15,"late preview"));
        assert c.pageEdits.get("-31:15")==restricted : "late preview restored a protected row";
        c.gallery=true;c.kind=2;
        pending.messageOwner.edit_date=17;
        c.edit(pending);
        assert c.processing.accepted.isEmpty();
        c.kind=1;
        MessageObject blocked=new MessageObject(-31,12,"closed");
        blocked.messageOwner.allowed=false;
        c.edit(blocked);
        assert c.rows.equals(List.of(other)) && c.metadata.size()==1;
        c.deliver(NotificationCenter.messagesDeleted,List.of(12),32L,false);
        c.edit(other);
        assert c.rows.isEmpty() && c.metadata.isEmpty() && c.changed(other);
        assert c.replacement(other,c.visibility(),1)==null;
    }
}
''', 'FeedPolicy.java')

    def test_hot_to_cool_no_resume_and_listener_release(self):
        watch = section('VentryPowerWatch.java', 'final class VentryPowerWatch')
        methods = section('VentryTools.java', '    private static final java.util.Map<BaseFragment',
                          '    static void render(').replace('org.telegram.ui.ChatActivity', 'ChatActivity')
        self.run_java('PowerCase', '''package org.telegram.ventrygram;
import java.util.*;
class Build {static class VERSION {static int SDK_INT=35;}}
class PowerManager {
    static String ACTION_POWER_SAVE_MODE_CHANGED="saver";
    interface OnThermalStatusChangedListener {void changed(int status);}
    OnThermalStatusChangedListener listener;
    void addThermalStatusListener(OnThermalStatusChangedListener x){assert listener==null;listener=x;}
    void removeThermalStatusListener(OnThermalStatusChangedListener x){assert listener==x;listener=null;}
}
class Context {
    static int RECEIVER_NOT_EXPORTED=4;
    static String POWER_SERVICE="power";
    PowerManager power=new PowerManager();
    Context getApplicationContext(){return this;}
    Object getSystemService(String key){return power;}
    BroadcastReceiver registered;
    void registerReceiver(BroadcastReceiver w,IntentFilter f,int... flags){assert registered==null;registered=w;}
    void unregisterReceiver(BroadcastReceiver w){assert registered==w;registered=null;}
}
abstract class BroadcastReceiver { public abstract void onReceive(Context c,Intent intent); }
class Intent {String getAction(){return "saver";}}
class IntentFilter {IntentFilter(String name){}}
''' + watch + '''
public class PowerCase {
    static class ApplicationLoader {static Context applicationContext=new Context();}
    static class UserConfig {static int selectedAccount=0;}
    static class BaseFragment {
        boolean isPaused(){return false;}
        int getCurrentAccount(){return 0;}
        Object getParentActivity(){return this;}
    }
    static class ChatActivity extends BaseFragment {}
    static class Port120 {
        static long owner(int account){return 1;}
        static boolean flag(int account,String name,boolean fallback){return true;}
    }
    static class View {
        static final float REQUESTED_FRAME_RATE_CATEGORY_HIGH=120;
        float rate=50;
        float getRequestedFrameRate(){return rate;}
        void setRequestedFrameRate(float x){rate=x;}
    }
    static boolean hot=true;
    static String FAST="fast";
    static long nextSample;
    static boolean lite(int a){return hot;}
    static boolean watchPower(int a){return true;}
    static class LiveWallpaper {static int restored;static void attach(ChatActivity c){restored++;}}
    static Map<View,Float> originalRates=new WeakHashMap<>();
''' + methods + '''
    public static void main(String[] args) {
        ChatActivity chat=new ChatActivity();
        View list=new View();
        Context context=ApplicationLoader.applicationContext;
        watchScreen(chat,true,list);
        int[] callbacks={0};
        VentryPowerWatch second=new VentryPowerWatch(context,()->callbacks[0]++);
        watchScreen(chat,true,list);
        hot=false;
        context.power.listener.changed(0);
        assert list.rate==120 && LiveWallpaper.restored==1 && callbacks[0]==1;
        hot=true;
        context.registered.onReceive(context,new Intent());
        assert list.rate==50 && LiveWallpaper.restored==1 && callbacks[0]==2;
        stopWatching(chat);
        hot=false;
        context.power.listener.changed(0);
        assert list.rate==50 && LiveWallpaper.restored==1 && callbacks[0]==3;
        second.close();second.close();
        assert context.registered==null && context.power.listener==null;
    }
}
''')


    def test_wifi_streamer_and_performance_sync(self):
        downloads = 'VentryDownloads.java'
        attached = section(downloads, '    private boolean attached()', '    int render()')
        wifi = section(downloads, '        wifi.setOnCheckedChangeListener', '        host.label(')
        sync = section('VentryTools.java', '    private boolean syncingOptions;', '    private int conflicts()')
        self.assertNotIn('host.openSetting("PERFORMANCE"', (SRC / 'VentryTools.java').read_text())
        self.run_java('PreferenceCase', '''package org.telegram.ventrygram;
import java.util.*;
import java.util.function.*;
public class PreferenceCase {
    static final String MANUAL="manual", AUTO="auto", FAST="fast", WIFI="wifi";
    static class UserConfig {static int selectedAccount=0;}
    static class CheckBox {
        String tag;
        boolean checked;
        BiConsumer<CheckBox,Boolean> listener;
        void setTag(String key){tag=key;}
        boolean isChecked(){return checked;}
        void setOnCheckedChangeListener(BiConsumer<CheckBox,Boolean> l){listener=l;}
        void setChecked(boolean value){
            if (value==checked) return;
            checked=value;
            if(listener!=null)listener.accept(this,value);
        }
    }
    static class SharedPreferences extends HashMap<String, Boolean> {
        int writes;
        SharedPreferences edit(){return this;}
        SharedPreferences putBoolean(String key,boolean value){put(key,value);writes++;return this;}
        void apply(){}
        boolean getBoolean(String key,boolean fallback){return getOrDefault(key,fallback);}
    }
    static class VentrySettings {
        static SharedPreferences values=new SharedPreferences();
        static SharedPreferences prefs(Object context,long id){return values;}
        static boolean streamerForAccount(Object context,int a){return true;}
    }
    static class Host {
        long userId=1;
        CheckBox option;
        Host content=this;
        Host getParent(){return this;}
        CheckBox findViewWithTag(String key){return key.equals(option.tag)?option:null;}
        CheckBox toggle(String text,boolean on){option=new CheckBox();option.checked=on;return option;}
        boolean accountValid(){return true;}
        boolean isPaused(){return false;}
        Object getParentActivity(){return this;}
    }
    Host host=new Host(), files=host;
    Object context=this;
    int account=0;
    CheckBox wifi=new CheckBox();
    Object getContext(){return context;}
    String tr(String ru,String en){return ru;}
    void watchPolicy(){}
    void refreshConflicts(){}
    void refresh(){}
    long nextSample;
    boolean wifiOnly(){return VentrySettings.values.getBoolean(WIFI,false);}
    void install(){
''' + wifi + '''
    }
''' + attached + sync + '''
    public static void main(String[] args) {
        var c=new PreferenceCase();c.install();
        assert c.attached() && !c.current();
        c.wifi.setChecked(true);
        assert c.wifiOnly() && c.wifi.isChecked() && VentrySettings.values.writes==1;
        UserConfig.selectedAccount=1;
        c.wifi.setChecked(false);
        assert c.wifiOnly() && c.wifi.isChecked() && VentrySettings.values.writes==1;
        UserConfig.selectedAccount=0;
        c.option(MANUAL,"lite","lite");
        VentrySettings.values.put(MANUAL,true);
        c.syncOptions();
        assert c.host.option.isChecked() && VentrySettings.values.writes==1;
        VentrySettings.values.put(MANUAL,false);
        c.syncOptions();
        assert !c.host.option.isChecked() && VentrySettings.values.writes==1;
    }
}
''')


if __name__ == '__main__':
    unittest.main()
