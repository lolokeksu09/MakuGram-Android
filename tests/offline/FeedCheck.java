// SPDX-License-Identifier: GPL-3.0-only
package dev.ventry.gram.welcomecheck;

import android.app.AlertDialog;
import android.app.Instrumentation;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;

import java.lang.reflect.Field;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.telegram.makugram.VentryFeed;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.TLGen_Chat_channel;
import org.telegram.tlgen.TLGen_Dialog_dialog;
import org.telegram.tlgen.TLGen_Peer_peerChannel;
import org.telegram.tlgen.TLGen_User_user;
import org.telegram.tlgen.TLGen_messages_Messages;
import org.telegram.tlgen.TLGen_messages_Messages_messages;
import org.telegram.ui.ActionBar.BaseFragment;

/** Isolated, disconnected Preview only. No account login, content capture or network replies. */
final class FeedCheck {
    private static final long OWNER = 8000000000036L;
    private static final long CHANNEL = 9000012L;
    private static final String KEY = "v30Work.feedChannels";
    private final Instrumentation test;
    private BaseFragment host;
    private SharedPreferences prefs;

    FeedCheck(Instrumentation test) { this.test = test; }

    private static void check(boolean ok, String detail) {
        if (!ok) throw new AssertionError(detail);
    }

    private void await(String stage, Callable<Boolean> step) throws Exception {
        long limit = SystemClock.elapsedRealtime() + 12000;
        while (SystemClock.elapsedRealtime() < limit) {
            FutureTask<Boolean> task = new FutureTask<>(step);
            test.runOnMainSync(task);
            if (task.get(4,TimeUnit.SECONDS)) return;
            SystemClock.sleep(120);
        }
        throw new AssertionError("Feed stage: " + stage);
    }

    private static <T extends View> T find(View root, Class<T> type, String value) {
        if (type.isInstance(root) && root.isShown() &&
                (value == null || root instanceof TextView text && value.contentEquals(text.getText()))) {
            return type.cast(root);
        }
        if (root instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                T child = find(group.getChildAt(i),type,value);
                if (child != null) return child;
            }
        }
        return null;
    }

    private AlertDialog dialog() {
        if (!(host.getVisibleDialog() instanceof AlertDialog d) || !d.isShowing()) return null;
        check((d.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE) != 0,
                "Unprotected picker");
        return d;
    }

    private static void addChannel(long id, String label, boolean remote, boolean protectedChat) {
        var controller = MessagesController.getInstance(0);
        var chat = new TLGen_Chat_channel();
        chat.id = id;
        chat.title = label;
        chat.broadcast = true;
        chat.noforwards = protectedChat;
        controller.putChat(chat,true);
        var row = new TLGen_Dialog_dialog();
        if (remote) {
            row.peer = new TLGen_Peer_peerChannel();
            row.peer.channel_id = id;
        } else {
            // Same shape as MessagesStorage.getDialogs(), including the absent peer.
            row.id = -id;
            row.folder_id = 1;
            row.peer = null;
        }
        controller.getAllDialogs().add(row);
    }

    private static int position(ListView list, String title) {
        if (list != null) for (int i = 0; i < list.getCount(); i++) {
            if (String.valueOf(list.getItemAtPosition(i)).contains(title)) return i;
        }
        return -1;
    }

    private static void tap(ListView list, int index) {
        View row = list.getChildAt(index - list.getFirstVisiblePosition());
        check(row != null && row.isShown() && row.getHeight() > 0, "Picker row not laid out");
        list.performItemClick(row,index,list.getItemIdAtPosition(index));
    }

    void run() throws Exception {
        await("launch", () -> {
            host = (BaseFragment) Class.forName("org.telegram.ui.LaunchActivity").getMethod("getLastFragment").invoke(null);
            if (host == null || host.isPaused() || host.getParentActivity() == null) return false;
            for (int i=0; i<UserConfig.MAX_ACCOUNT_COUNT; i++) check(!UserConfig.isValidAccount(i),"Fresh preview required");
            check(UserConfig.selectedAccount == 0 && host.getCurrentAccount() == 0,"Account mismatch");
            var user = new TLGen_User_user();
            user.id = OWNER;
            user.first_name = "Offline";
            user.self = true;
            UserConfig.getInstance(0).setCurrentUser(user);
            prefs = test.getTargetContext().getSharedPreferences("makugram_user_" + OWNER,Context.MODE_PRIVATE);
            check(!prefs.contains(KEY + ".active"), "Unexpected feed state");
            addChannel(CHANNEL,"Offline A",false,false);
            addChannel(CHANNEL + 1,"Protected",false,true);
            VentryFeed.open(host,false);
            return true;
        });
        await("main picker", () -> {
            var d = dialog();
            if (d == null || d.getListView() == null || d.getListView().getChildCount() == 0) return false;
            check(position(d.getListView(),"Offline A") >= 0 && position(d.getListView(),"Protected") < 0,
                    "Cached and protected channels");
            return d.getButton(AlertDialog.BUTTON_NEUTRAL).performClick();
        });
        await("create", () -> {
            var d = dialog();
            if (d == null) return false;
            ListView list = d.getListView();
            int i = position(list,"Создать ленту");
            if (i < 0 || list.getChildCount() == 0) return false;
            tap(list,i);
            return true;
        });
        await("name", () -> {
            var d = dialog();
            if (d == null) return false;
            EditText input = find(d.getWindow().getDecorView(),EditText.class,null);
            if (input == null) return false;
            input.setText("Дайджест");
            return d.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        });
        await("choose cached channel", () -> {
            var d = dialog();
            if (d == null || find(d.getWindow().getDecorView(),TextView.class,"Дайджест") == null) return false;
            var list = d.getListView();
            int i = position(list,"Offline A");
            if (i < 0 || list.getChildCount() == 0) return false;
            check(!d.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled(),"Empty draft");
            tap(list,i);
            check(list.isItemChecked(i), "Channel choice");
            addChannel(CHANNEL + 2,"Offline B",true,false);
            NotificationCenter.getInstance(0).postNotificationName(NotificationCenter.dialogsNeedReload);
            return true;
        });
        await("reload and save", () -> {
            var d = dialog();
            if (d == null || position(d.getListView(),"Offline B") < 0) return false;
            ListView list = d.getListView();
            check(list.isItemChecked(position(list,"Offline A")) && position(list,"Protected") < 0,
                    "Selection and protection after reload");
            check(!prefs.contains(KEY + ".title.1"),"Premature write");
            return d.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        });
        await("selected feed", () -> {
            var d = dialog();
            if (d == null || d.getListView() != null ||
                    find(d.getWindow().getDecorView(),TextView.class,"Дайджест") == null) return false;
            check(prefs.getInt(KEY + ".active",0) == 1 && "Дайджест".equals(prefs.getString(KEY + ".title.1",null))
                    && Set.of(Long.toString(-CHANNEL)).equals(prefs.getStringSet(KEY + ".1",null)), "Saved feed");
            // Deliver one local page through the app's normal filtering, binding and rendering logic.
            injectPage();
            return true;
        });
        await("visible post", () -> {
            var d = dialog();
            if (d == null) return false;
            TextView post = find(d.getWindow().getDecorView(),TextView.class,"Offline post");
            if (post == null || post.getHeight() == 0) return false;
            d.dismiss();
            return true;
        });
    }

    private static Field field(String name) throws Exception {
        Field f = VentryFeed.class.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    private static void injectPage() throws Exception {
        var observers = NotificationCenter.getInstance(0).getObservers(NotificationCenter.messagesDeleted);
        VentryFeed feed = null;
        if (observers != null) for (var item : observers) if (item instanceof VentryFeed current) feed = current;
        check(feed != null && field("loadingPeer").getLong(feed) == -CHANNEL, "History source");
        int request = field("requestId").getInt(feed);
        check(request != 0,"Missing history request");
        ConnectionsManager.getInstance(0).cancelRequest(request,true);
        field("requestId").setInt(feed,0);
        var page = new TLGen_messages_Messages_messages();
        var message = new TLRPC.TL_message();
        message.id = 42;
        message.date = 1700000000;
        message.post = true;
        message.peer_id = new TLGen_Peer_peerChannel();
        message.peer_id.channel_id = CHANNEL;
        message.from_id = message.peer_id;
        message.message = "Offline post";
        page.messages.add(message);
        var ctor = Class.forName(VentryFeed.class.getName() + "$PageTask")
                .getDeclaredConstructor(VentryFeed.class,int.class,long.class,TLGen_messages_Messages.class);
        ctor.setAccessible(true);
        Runnable task = (Runnable) ctor.newInstance(feed,field("generation").getInt(feed),-CHANNEL,page);
        field("processing").set(feed,task);
        task.run();
    }
}
