# SPDX-License-Identifier: GPL-3.0-only
"""Regression checks for the pinned overlay's projection of a mixed private/public batch."""
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'scripts'))
import dialogs120


class LocalFolders(unittest.TestCase):
    dialogs = (Path(__file__).resolve().parents[1] /
               'src/org/telegram/ventrygram/VentryDialogs.java').read_text(encoding='utf-8')

    def test_removal_requires_unlocked_folder(self):
        source = self.dialogs
        listing = source[source.index('private void folderList('):source.index('private EditText pinField(')]
        prompt = source[source.index('private void pin('):source.index('private void unlocked(')]
        unlocked = source[source.index('private void unlocked('):source.index('private void confirmRemoval(')]
        self.assertIn('pin(folder, false)', listing)
        self.assertNotIn('confirmRemoval(', listing)
        self.assertNotIn('saveMembers(', listing)
        self.assertIn('Восстановить PIN в приложении нельзя', prompt)
        self.assertIn('The app cannot recover it', prompt)
        self.assertLess(prompt.index('if (token.isEmpty())'), prompt.index('else unlocked(folder)'))
        self.assertIn('confirmRemoval(folder)', unlocked)
        self.assertEqual(source.count('confirmRemoval('), 2)  # declaration and unlocked command
        self.assertEqual(source.count('saveMembers(folder, null)'), 1)

    def test_panel_after_desktop_shortcut_patch(self):
        import desktop121
        source = desktop121.panel(self.dialogs)
        panel = source[source.index('private void side()'):source.index('private boolean streaming()')]
        self.assertIn('Port120.applyGhost(account,owner,prefs', panel)
        self.assertIn('shortcut(list, "streamerMode"', panel)
        self.assertIn('if (getChildCount() == start) return start;', source)
        self.assertIn('if (!streaming()) {', panel)
        self.assertLess(panel.index('if (!streaming()) {'), panel.index('favorites(key)'))
        self.assertLess(panel.index('if (name.isEmpty()) continue;'), panel.index('avatar(did, 38)'))
        self.assertIn('showMenu(list, false);', panel)
        self.assertIn('showMenu(list, true);', source)
        self.assertIn('R.drawable.ventry_mark', source)
        self.assertNotIn('MakuGram', source)

    def test_streamer_shortcut(self):
        method = self.dialogs[self.dialogs.index('    private void shortcut('):self.dialogs.index('    private void side()')]
        fixture = """
package org.telegram.messenger;
class NotificationsController {
    static int calls;
    static NotificationsController getInstance(int a) {
        if (a!=2) throw new AssertionError();
        return new NotificationsController();
    }
    void showNotifications(){calls++;}
}
class Shortcut {
    int account=2, owner=100, refreshes, settings;
    static class LinearLayout {}
    static class VentrySettingsActivity {VentrySettingsActivity(int a,long user,Runnable r){}}
    Shortcut prefs=this, parent=this;
    Object stored=false;
    Runnable tap;
    boolean getBoolean(String key,boolean fallback){return (Boolean)stored;}
    Shortcut edit(){return this;}
    Shortcut putBoolean(String key,boolean value){stored=value;return this;}
    void apply(){}
    void refresh(){refreshes++;}
    void say(String text){}
    void presentFragment(VentrySettingsActivity settingsScreen){settings++;}
    String tr(String ru,String en){return en;}
    void command(LinearLayout list,String title,Runnable run){tap=run;}
""" + method + """
    public static void main(String[] args) {
        Shortcut s = new Shortcut();
        s.shortcut(null,"streamerMode","streamer"); s.tap.run();
        if(!Boolean.TRUE.equals(s.stored)||NotificationsController.calls!=1)throw new AssertionError();
        s.tap.run(); // stale command
        s.shortcut(null,"streamerMode","streamer"); s.tap.run();
        if(!Boolean.FALSE.equals(s.stored)||NotificationsController.calls!=2)throw new AssertionError();
        s.shortcut(null,"ghostMode","ghost"); s.tap.run();
        if(s.refreshes!=3 || NotificationsController.calls!=2)throw new AssertionError();
        s.shortcut(null,"streamerMode","streamer"); s.stored="bad"; s.tap.run();
        s.shortcut(null,"streamerMode","streamer"); s.tap.run();
        if(!"bad".equals(s.stored)||s.settings!=1||s.refreshes!=3||NotificationsController.calls!=2)
            throw new AssertionError();
    }
}
"""
        with tempfile.TemporaryDirectory() as tmp:
            src = Path(tmp) / 'Shortcut.java'
            src.write_text(fixture, encoding='utf-8')
            subprocess.run(['javac', '-d', tmp, str(src)], check=True)
            subprocess.run(['java', '-cp', tmp, 'org.telegram.messenger.Shortcut'], check=True)

    def test_controller_projection(self):
        # Independent reduced controller; compile the actual generated Java guards.
        from apply_overlay import NOTIFICATION_GUARD
        src = Path(__file__).resolve().parents[1] / 'src/org/telegram/ventrygram'
        cfg = (src / 'VentrySettings.java').read_text()
        policy = cfg[cfg.index('    public static boolean matchesHiddenPeer('):cfg.index('    /** Shared-media')]
        policy = policy.replace('org.telegram.messenger.', '').replace('org.telegram.tlgen.', '')
        incoming = NOTIFICATION_GUARD.split('            if (makuVisible.isEmpty())')[0].split('() -> {')[1]
        fixture = '''
package org.telegram.ventrygram;
import java.util.*;
class VentryDialogs {
    static Set<String> secretIds(int a) {
        return a == 0 ? Collections.singleton("-17") : Collections.emptySet();
    }
    static boolean isSecret(int a, long did) {return secretIds(a).contains(Long.toString(did));}
}
class Controller {
    int currentAccount;
    static class Context {}
    static class ApplicationLoader {static Context applicationContext = new Context();}
    static class UserConfig {
        static UserConfig getInstance(int a){return new UserConfig();}
        long getClientUserId(){return 101;}
    }
    static class TLGen_MessageAction_messageActionEmpty {}
    static class VentrySettings {
        static HiddenUsers.Mode mode;
        static List<String> usernames(int a,long peer){return List.of();}
        static HiddenUsers activeHiddenUsers(Context c,long owner,HiddenUsers.Mode m) {
            return m == mode ? HiddenUsers.empty().add("202",1) : HiddenUsers.empty();
        }
''' + policy + '''
    }
    static class MessageObject {
        long id;
        int currentAccount;
        MessageObject messageOwner=this;
        Object action;
        boolean isOauthPush,isStoryPush,isStoryReactionPush,isReactionPush;
        boolean isOutOwner(){return false;}
        boolean isFcmMessage(){return false;}
        long getFromChatId(){return id==-500 ? 202 : id;}
        MessageObject(long d) {id=d;}
        MessageObject(int account, long message,boolean x,boolean y){id=message;}
        long getDialogId(){return id;}
    }
    static class StoryNotification {
        long dialogId;
        StoryNotification(long d){dialogId=d;}
    }
    ArrayList<MessageObject> pushMessages = new ArrayList<>();
    ArrayList<StoryNotification> storyPushMessages = new ArrayList<>();
    int posted;
    boolean hidden;
    static class FileLog {static void d(String s){}}
    void hideNotifications(){hidden=true;}
    void incoming(ArrayList<MessageObject> messageObjects) {
''' + incoming + '''
        pushMessages.addAll(makuVisible);
    }
    class Ids { int size(){return 0;} long keyAt(int i){return -17;} }
    public void processLoadedUnreadMessages(ArrayList<MessageObject> push, ArrayList<StoryNotification> stories) {
        pushDialogs.clear();
        Ids dialogs = new Ids();
        for (long message : restored) {
            MessageObject messageObject = new MessageObject(currentAccount, message, false, false);
            pushMessages.add(messageObject);
        }
        for (int a=0;a<dialogs.size();a++) {
            long dialog_id = dialogs.keyAt(a);
        }
        for (int a=0;a<push.size();a++) {
            MessageObject messageObject = push.get(a);
            pushMessages.add(messageObject);
        }
        for (StoryNotification notification:stories) {
            long dialogId = notification.dialogId;
            storyPushMessages.add(notification);
        }
            int pushDialogsCount = pushDialogs.size();
    }
    long[] restored={-17,11};
    ArrayList<Integer> pushDialogs = new ArrayList<>();
    private void showOrUpdateNotification(boolean notifyAboutLast) {
        posted=pushMessages.size()+storyPushMessages.size();
    }
    private void extra() {
        FileLog.d("showExtraNotifications pushMessages.size()=" + pushMessages.size());
    }
    static class Pair<A,B> {}
    private Pair<Integer, Boolean> parseStoryPushes(ArrayList<String> names, ArrayList<Object> avatars) {
        return null;
    }
    public static void main(String[] args) {
        Controller c=new Controller();
        ArrayList<MessageObject> all=new ArrayList<>(Arrays.asList(new MessageObject(-17),new MessageObject(11)));
        ArrayList<StoryNotification> stories=new ArrayList<>(Arrays.asList(new StoryNotification(-17),new StoryNotification(11)));
        c.incoming(all);
        if(c.pushMessages.size()!=1 || c.pushMessages.get(0).id!=11 || all.size()!=2)throw new AssertionError();
        c.processLoadedUnreadMessages(all,stories);
        if(c.pushMessages.size()!=3 || c.storyPushMessages.size()!=1)throw new AssertionError();
        c.pushMessages.clear(); c.storyPushMessages.clear();
        c.pushMessages.add(all.get(0)); c.storyPushMessages.add(stories.get(0));
        c.showOrUpdateNotification(false);
        if(!c.hidden || c.posted!=0 || c.pushMessages.isEmpty())throw new AssertionError();
        c.currentAccount=1;
        c.showOrUpdateNotification(false);
        if(c.posted!=2)throw new AssertionError();
        for (HiddenUsers.Mode mode:HiddenUsers.Mode.values()) {
            VentrySettings.mode=mode;
            c=new Controller();
            MessageObject service=new MessageObject(202);service.action=new Object();
            ArrayList<MessageObject> batch=new ArrayList<>(List.of(new MessageObject(-500),
                new MessageObject(202),new MessageObject(11),service));
            c.incoming(batch);
            if(!c.pushMessages.equals(batch.subList(2,4)))throw new AssertionError();
            c.pushMessages.clear();
            c.restored=new long[]{-500,202,-17,11};
            c.processLoadedUnreadMessages(batch,new ArrayList<>());
            if(c.pushMessages.size()!=3 || c.pushMessages.get(0).id!=11 || !c.pushMessages.contains(service))
                throw new AssertionError();
            c.pushMessages.clear();
            c.pushMessages.addAll(batch);
            c.showOrUpdateNotification(false);
            if(c.posted!=2 || c.pushMessages.size()!=4)throw new AssertionError();
        }
    }
}
'''
        result = dialogs120._notifications(fixture).replace('org.telegram.ventrygram.VentrySettings.', 'VentrySettings.')
        with tempfile.TemporaryDirectory() as tmp:
            f = Path(tmp) / 'Controller.java'
            f.write_text(result, encoding='utf-8')
            subprocess.run(['javac', '-d', tmp, str(f), str(src / 'HiddenUsers.java')], check=True)
            subprocess.run(['java', '-cp', tmp, 'org.telegram.ventrygram.Controller'], check=True)

    def test_grid_lifecycle(self):
        # Exercise the generated hooks in a deterministic tab/fragment harness.
        fixture = """
package org.telegram.ventrygram;
class VentryDialogs {
    static boolean enabled;
    static class Dock {
        ViewPage page;
        int type, tab, position;
        boolean closed;
        Runnable exit;
        void close() {closed=true;}
        boolean matches(ViewPage p,int t,int slot) {return page==p && type==t && tab==slot && !closed;}
        int position() {return position;}
        void refresh() {}
    }
    static boolean wantsGrid(Screen s,int account,boolean useList,boolean scope,boolean busy) {
        return enabled && scope && !useList && !busy;
    }
    static Dock install(Screen s,int account,ViewPage p,Object list,int type,int tab,int pos,
                       java.util.function.Supplier<Object> rows,Runnable exit) {
        Dock d=new Dock();
        d.page=p; d.type=type; d.tab=tab; d.position=pos; d.exit=exit;
        return d;
    }
}
class ViewPage {
    int selectedType,dialogsType;
    Object listView=new Object();
    boolean isDefaultDialogType(){return dialogsType==0 || dialogsType==7;}
}
class AndroidUtilities {
    static Runnable callback;
    static void cancelRunOnUIThread(Runnable r){if(callback==r) callback=null;}
    static void runOnUIThread(Runnable r,int delay){callback=r;}
    static void frame(){if(callback!=null){Runnable r=callback;callback=null;r.run();}}
}
class ScreenBase {
    public void onResume(){}
    public void onBecomeFullyVisible(){}
}
class Screen extends ScreenBase {
    int currentAccount,folderId;
    ViewPage[] viewPages={new ViewPage()};
    boolean searching,searchIsShowed,inPreviewMode,startedTracking,tabsAnimationInProgress;
    String searchString;
    static class View {static int VISIBLE=0;}
    static class Context {}
    static class Bar {
        boolean isEditing(){return false;}
        boolean isActionModeShowed(){return false;}
        boolean isAnimatingIndicator(){return false;}
        boolean isFirstTabSelected(){return true;}
        int getVisibility(){return 0;}
    }
    Bar actionBar=new Bar(),filterTabsView=new Bar();
    boolean makuMainUnreadScope(){return true;}
    boolean isPaused(){return false;}
    Object getDialogsArray(int account,int type,int folder,boolean frozen){return new Object();}
    static class Watch {
        void start(Object context,long id,Runnable r){}
        void stop(){}
    }
    Watch makuHiddenWatch=new Watch();
    Screen getUserConfig(){return this;}
    Object getContext(){return this;}
    long getClientUserId(){return 1;}
    private void updateMakuUnreadButton() {
    }
    public void onResume() {
        super.onResume();
        makuHiddenWatch.start(getContext(), getUserConfig().getClientUserId(), () -> {
        });
    }
    public void onPause() {
        makuHiddenWatch.stop();
    }
    public void onFragmentDestroy() {
        makuHiddenWatch.stop();
    }
    public void onBecomeFullyVisible() {
        super.onBecomeFullyVisible();
    }
    public View createView(final Context context) {
        return null;
    }
    public boolean onBackPressed(boolean invoked) {
        if (false) {
        } else if (filterTabsView != null && filterTabsView.getVisibility() == View.VISIBLE && !tabsAnimationInProgress && !filterTabsView.isAnimatingIndicator() && !startedTracking && !filterTabsView.isFirstTabSelected()) {
            return false;
        }
        return true;
    }
    static void require(boolean good){if(!good)throw new AssertionError();}
    public static void main(String[] args) {
        Screen s=new Screen();
        s.onResume(); AndroidUtilities.frame();
        require(s.makuGrid==null);
        VentryDialogs.enabled=true;
        s.updateMakuUnreadButton(); AndroidUtilities.frame();
        VentryDialogs.Dock initial=s.makuGrid;
        initial.position=32;
        ViewPage original=s.viewPages[0];
        s.viewPages[0]=new ViewPage(); s.viewPages[0].selectedType=3; s.viewPages[0].dialogsType=7;
        s.updateMakuUnreadButton(); AndroidUtilities.frame();
        require(initial.closed && s.makuGrid.tab==3 && s.makuGrid.position()==0);
        s.viewPages[0]=original; s.updateMakuUnreadButton(); AndroidUtilities.frame();
        require(s.makuGrid.position()==32);
        s.searching=true; s.updateMakuUnreadButton(); AndroidUtilities.frame();
        require(s.makuGrid==null);
        s.searching=false; s.updateMakuUnreadButton(); AndroidUtilities.frame();
        require(!s.onBackPressed(false) && s.makuGrid!=null);
        require(!s.onBackPressed(true) && s.makuGrid==null && s.onBackPressed(true));
        s.updateMakuUnreadButton(); AndroidUtilities.frame();
        require(s.makuGrid==null && VentryDialogs.enabled);
        s.onPause();s.onResume();AndroidUtilities.frame();
        require(s.makuGrid.position()==32);
        s.updateMakuUnreadButton();s.onPause();AndroidUtilities.frame();
        require(s.makuGrid==null && AndroidUtilities.callback==null);
        s.onResume();s.onFragmentDestroy();AndroidUtilities.frame();
        require(s.makuGrid==null && s.makuGridPosition.isEmpty());
    }
}
"""
        result = dialogs120._grid_lifecycle(fixture).replace('android.util.SparseIntArray', 'java.util.HashMap<Integer,Integer>')
        result = result.replace('makuGridPosition.get(makuGridTab,0)', 'makuGridPosition.getOrDefault(makuGridTab,0)')
        with tempfile.TemporaryDirectory() as tmp:
            src = Path(tmp) / 'Screen.java'
            src.write_text(result, encoding='utf-8')
            subprocess.run(['javac', '-d', tmp, str(src)], check=True)
            subprocess.run(['java', '-cp', tmp, 'org.telegram.ventrygram.Screen'], check=True)

    def test_compact_archive_and_forum_heights(self):
        import apply_overlay
        header = apply_overlay.COMPACT_ADAPTER_REPLACEMENTS[0][1].split('    public int fixScrollGap')[0]
        fixture = """
package org.telegram.ventrygram;
class VentrySettings {
    static boolean enabled;
    static boolean compactChatList(Object ctx, long owner){return enabled;}
}
class Adapter {
    static class AndroidUtilities {static int dp(int d){return d;}}
    static class SharedConfig {static boolean useThreeLinesLayout;}
    static class UserConfig {
        static UserConfig getInstance(int account){return new UserConfig();}
        long getClientUserId(){return 1;}
    }
    static class TLGen_Dialog_dialogFolder {}
    static class ItemInternal {Object dialog; int viewType; boolean isFolder,isForumCell;}
    static class DialogsActivity {
        static final int DIALOGS_TYPE_DEFAULT=0, DIALOGS_TYPE_FOLDER1=7, DIALOGS_TYPE_FOLDER2=8;
    }
    java.util.List<ItemInternal> itemInternals=new java.util.ArrayList<>();
    boolean isOnlySelect, collapsedView, isTransitionSupport;
    int dialogsType,folderId,currentAccount;
    static final int VIEW_TYPE_DIALOG=1;
    Object mContext;
""" + header + """
    int probe(int position, boolean hasArchive, boolean hasHiddenArchive) {
        int i=position, top=0, cellHeight=70;
        int archiveHeight = (hasArchive ? cellHeight + 1 : 0);
        if (hasHiddenArchive) {
            top += cellHeight;
        }
        if (itemInternals.get(i).isForumCell && !collapsedView) {return 91;}
        if (itemInternals.get(position).isForumCell && !collapsedView) {return 91;}
        return hasHiddenArchive ? top : archiveHeight;
    }
    static void require(boolean good){if(!good)throw new AssertionError();}
    public static void main(String[] args) {
        Adapter a = new Adapter();
        ItemInternal item = new ItemInternal();
        a.itemInternals.add(item);
        item.dialog=new TLGen_Dialog_dialogFolder(); item.isFolder=true; item.viewType=1;
        require(!a.makuCompactFor(item) && a.probe(0,true,false)==71);
        VentrySettings.enabled=true;
        require(a.makuCompactFor(item) && a.probe(0,true,false)==61 && a.probe(0,true,true)==60);
        item.isFolder=false; item.isForumCell=true; item.dialog=new Object();
        require(a.makuCompactFor(item) && a.probe(0,true,false)==61);
        SharedConfig.useThreeLinesLayout=true;
        require(a.makuRowHeight()==66);
        a.folderId=1; require(a.makuCompactFor(item));
        a.folderId=0; a.dialogsType=7; require(a.makuCompactFor(item));
        a.isOnlySelect=true; require(!a.makuCompactFor(item) && a.makuRowHeight()==76);
        a.isOnlySelect=false; a.isTransitionSupport=true; require(!a.makuCompactFor(item));
        a.isTransitionSupport=false; a.collapsedView=true; require(!a.makuCompactFor(item));
        a.collapsedView=false; a.dialogsType=2; require(!a.makuCompactFor(item));
    }
}
"""
        result = dialogs120._compact_adapter(fixture)
        with tempfile.TemporaryDirectory() as tmp:
            src = Path(tmp) / 'Adapter.java'
            src.write_text(result, encoding='utf-8')
            policy = apply_overlay.ROOT / 'src/org/telegram/ventrygram/CompactDialogPolicy.java'
            subprocess.run(['javac', '-d', tmp, str(src), str(policy)], check=True)
            subprocess.run(['java', '-cp', tmp, 'org.telegram.ventrygram.Adapter'], check=True)

    def test_unrecognized_anchor_is_rejected(self):
        for fn in (dialogs120._adapter, dialogs120._dialogs, dialogs120._search,
                   dialogs120._notifications, dialogs120._launch, dialogs120._profile, dialogs120._cell,
                   dialogs120._profile_search, dialogs120._contact, dialogs120._chat_header):
            with self.assertRaises(ValueError):
                fn('unknown revision')


if __name__ == '__main__':
    unittest.main()
