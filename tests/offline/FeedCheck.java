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

import org.telegram.ventrygram.VentryFeed;
import org.telegram.ventrygram.VentrySettingsActivity;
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
            try {
                if (task.get(4,TimeUnit.SECONDS)) return;
            } catch (java.util.concurrent.ExecutionException error) {
                throw new AssertionError("Feed stage: " + stage, error.getCause());
            }
            SystemClock.sleep(120);
        }
        throw new AssertionError("UI stage: " + stage);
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

    private static void addChannel(long id, String label, boolean remote, boolean protectedChat) throws Exception {
        var controller = MessagesController.getInstance(0);
        var chat = new TLGen_Chat_channel();
        chat.id = id;
        chat.title = label;
        chat.broadcast = true;
        chat.in_news = id == CHANNEL + 3;
        chat.noforwards = protectedChat;
        controller.putChat(chat,true);
        var row = new TLGen_Dialog_dialog();
        if (remote) {
            row.peer = new TLGen_Peer_peerChannel();
            row.peer.channel_id = id;
        } else {
            // Same shape as MessagesStorage.getDialogs(), including the absent peer.
            row.id = -id;
            row.folder_id = chat.in_news ? 0 : 1;
            row.peer = null;
        }
        controller.getAllDialogs().add(row);
        // The instrumentation APK does not ship a second copy of AndroidX.
        Object index=MessagesController.class.getField("dialogs_dict").get(controller);
        index.getClass().getMethod("put",long.class,Object.class).invoke(index,-id,row);
        if (!chat.in_news) {
            if (controller.dialogsByFolder.get(row.folder_id)==null)
                controller.dialogsByFolder.put(row.folder_id,new java.util.ArrayList<>());
            controller.getDialogs(row.folder_id).add(row);
        }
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

            return true;
        });
        section("FEEDS");
        press("Лента каналов");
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
        moreJourneys();
    }

    private void section(String section) throws Exception {
        await("navigate " + section, () -> {
            if (host.isPaused() || host.getVisibleDialog()!=null) return false;
            var next = VentrySettingsActivity.forSection(0, OWNER, null, section);
            if (!host.presentFragment(next,host instanceof VentrySettingsActivity,true)) return false;
            host=next;
            return true;
        });
        await("display " + section, () -> !host.isPaused() && host.getFragmentView()!=null &&
                host.getFragmentView().isShown() && host.getFragmentView().getHeight()>0);
    }

    private void press(String title) throws Exception {
        await(title, () -> {
            var d=host.getVisibleDialog();
            if (d!=null && !d.isShowing()) return false;
            View root=d==null ? host.getFragmentView() : d.getWindow().getDecorView();
            var view=find(root,TextView.class,title);
            if (view==null || !view.isEnabled() || !view.isClickable()) return false;
            view.requestRectangleOnScreen(new android.graphics.Rect(0,0,view.getWidth(),view.getHeight()), true);
            view.performClick();
            return true;
        });
    }

    private AlertDialog popup() {
        return host.getVisibleDialog() instanceof AlertDialog d && d.isShowing() ? d : null;
    }

    private void select(String title) throws Exception {
        await("select " + title, () -> {
            var d=popup();
            if (d==null) return false;
            var list=d.getListView();
            int i=position(list,title);
            if (i<0) return false;
            var row=list.getChildAt(i-list.getFirstVisiblePosition());
            if (row==null || row.getHeight()==0) {
                list.setSelection(i);
                return false;
            }
            tap(list,i);
            return true;
        });
    }

    private void closePopup() throws Exception {
        await("close popup", () -> {
            var d=host.getVisibleDialog();
            if (d==null || !d.isShowing()) return false;
            d.dismiss();
            return true;
        });
        await("closed", () -> host.getVisibleDialog()==null);
    }

    private static void collectFields(View view, java.util.List<EditText> fields) {
        if (view instanceof EditText e && e.isShown()) fields.add(e);
        if (view instanceof ViewGroup g) for (int i=0;i<g.getChildCount();i++) collectFields(g.getChildAt(i),fields);
    }

    private void fill(String a,String b,boolean submit) throws Exception {
        await("form " + a, () -> {
            var d=dialog();
            if (d==null) return false;
            var fields=new java.util.ArrayList<EditText>();
            collectFields(d.getWindow().getDecorView(),fields);
            if (fields.size()!=2 || fields.get(0).getHeight()==0 || fields.get(1).getHeight()==0 ||
                    !d.getWindow().getDecorView().hasWindowFocus()) return false;
            if (submit) {
                fields.get(0).setText(a);
                fields.get(1).setText(b);
                return d.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            }
            check(a.contentEquals(fields.get(0).getText()) && b.contentEquals(fields.get(1).getText()),"Reopened editor");
            return true;
        });
    }

    private void saved(String key, String name, String value) throws Exception {
        await("stored " + key, () -> {
            if (host.getVisibleDialog()!=null || !host.getFragmentView().hasWindowFocus()) return false;
            var rows=new org.json.JSONArray(prefs.getString("v30Work."+key, "[]"));
            if (rows.length()!=1) return false;
            var row=rows.getJSONArray(0);
            check(name.equals(row.getString(0)) && value.equals(row.getString(1)), "Saved fields " + key);
            return true;
        });
    }

    private void moreJourneys() throws Exception {
        await("news fixture", () -> {
            addChannel(CHANNEL + 3,"News only",false,false);
            return true;
        });
        press("Управление каналами");
        await("subscriptions query", () -> {
            var d=dialog();
            if (d==null) return false;
            var field=find(d.getWindow().getDecorView(),EditText.class,null);
            if (field==null) return false;
            field.setText("news");
            return d.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        });
        select("News only");
        await("one result", () -> {
            var d=dialog();
            check(d!=null && d.getListView().getCount()==1,"Filtered subscriptions");
            return d.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        });
        select("В архив");
        await("cancel sync", () -> {
            var d=dialog();
            if (d==null || find(d.getWindow().getDecorView(), TextView.class, "В архив  ·  1")==null) return false;
            return d.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
        });

        press("Умные папки");
        select("Создать папку");
        fill("Подборка","News",true);
        saved("filters","Подборка","News");
        press("Умные папки");
        await("saved folder in list", () -> {
            var d=dialog();
            if (d==null || d.getListView()==null || !d.getListView().hasWindowFocus()) return false;
            int index=position(d.getListView(),"Подборка");
            check(index>=0,"Stored folder absent from picker");
            d.getListView().setSelection(index);
            return true;
        });
        select("Подборка");
        await("folder result", () -> {
            var d=dialog();
            if (d==null || position(d.getListView(),"News only")<0) return false;
            check(d.getListView().getCount()==1, "Folder filter");
            return true;
        });
        closePopup();

        press("Любимые чаты и каналы");
        press("Добавить канал");
        select("News only");
        select("Добавить в любимые");
        await("favorite persisted", () -> {
            var d=dialog();
            return d!=null && find(d.getWindow().getDecorView(),TextView.class,"News only")!=null &&
                    Long.toString(-CHANNEL-3).equals(prefs.getString("favoriteChannels120",""));
        });
        closePopup();
        press("Любимые чаты и каналы");
        press("News only");
        select("Убрать");
        await("favorite removed", () -> prefs.getString("favoriteChannels120","?").isEmpty());
        closePopup();

        section("FOCUS");
        press("Исключения для всех режимов · 0");
        select("News only");
        await("save exception", () -> dialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick());
        press("Исключения для всех режимов · 1");
        await("exception rechecked", () -> {
            var d=dialog();
            if (d==null || position(d.getListView(),"News only")<0) return false;
            var l=d.getListView();
            return l.isItemChecked(position(l,"News only"));
        });
        closePopup();

        section("MESSAGES");
        press("Шаблоны ответов");
        fill("Шаблон","Тестовый ответ",true);
        saved("templates","Шаблон","Тестовый ответ");
        press("Шаблоны ответов");
        select("Шаблон");
        fill("Шаблон","Тестовый ответ",false);
        closePopup();
        press("История правок");
        await("confirm edits", () -> dialog()!=null && dialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick());
        await("edits enabled", () -> {
            TextView status=host.getFragmentView().findViewWithTag("edits-summary");
            return status.getText().toString().startsWith("Включена");
        });
        press("История правок");
        await("edits disabled", () -> {
            TextView status=host.getFragmentView().findViewWithTag("edits-summary");
            return status.getText().toString().startsWith("Выключена");
        });

        section("TRANSLATE");
        press("Язык перевода");
        select("English");
        press("Язык перевода");
        await("translation language", () -> popup()!=null && popup().getListView().isItemChecked(1));
        closePopup();
        section("MEDIA");
        press("Медиагалерея");
        fill("20","5",true);
        await("inverted range", () -> {
            var fields=new java.util.ArrayList<EditText>();
            collectFields(dialog().getWindow().getDecorView(),fields);
            return fields.get(1).getError()!=null;
        });
        closePopup();

        section("HOME");
        await("find side-menu shortcut", () -> {
            EditText search=host.getFragmentView().findViewWithTag("section-search");
            search.setText("Показывать переключатель в боковом меню");
            return true;
        });
        await("open shortcut result", () -> {
            View result=host.getFragmentView().findViewWithTag("v3-hit-SIDE");
            return result!=null && result.isShown() && result.performClick();
        });
        await("shortcut on screen", () -> {
            var d=dialog();
            if (d==null) return false;
            View item=d.getWindow().getDecorView().findViewWithTag("streamerShortcut");
            android.graphics.Rect rect=new android.graphics.Rect();
            return item!=null && item.getHeight()>0 && item.getGlobalVisibleRect(rect) && rect.height()>=item.getHeight()-1;
        });
        closePopup();
        section("MENU");
        press("Боковое меню");
        press("Мой профиль");
        await("panel edit", () -> prefs.contains("panelProfile"));
        closePopup();
        section("DESIGN");
        press("Живые обои");
        // A fresh profile gets the DesktopOptions defaults, including wallpapers off.
        await("wallpaper initial state", () -> popup()!=null &&
                position(popup().getListView(),"Живые обои · выкл.")>=0 &&
                !prefs.getBoolean("liveWallpapersEnabled",true));
        select("Живые обои · выкл.");
        await("wallpaper enabled", () -> popup()!=null &&
                position(popup().getListView(),"Живые обои · вкл.")>=0 &&
                prefs.getBoolean("liveWallpapersEnabled",false));
        select("Живые обои · вкл.");
        await("wallpaper restored", () -> popup()!=null &&
                position(popup().getListView(),"Живые обои · выкл.")>=0 &&
                !prefs.getBoolean("liveWallpapersEnabled",true));
        closePopup();
        section("FIND");
        press("Сообщения, файлы и ссылки");
        await("file search form", () -> dialog()!=null &&
                find(dialog().getWindow().getDecorView(),EditText.class,null)!=null);
        await("empty message search", () -> {
            var d=dialog();
            if (d==null) return false;
            EditText field=find(d.getWindow().getDecorView(),EditText.class,null);
            field.setText("   ");
            d.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            check(d.isShowing() && field.getError()!=null, "Blank search must keep form open");
            return true;
        });
        closePopup();
        press("Поиск по чатам и каналам");
        await("channel tools", () -> host.getVisibleDialog()!=null &&
                host.getVisibleDialog().isShowing() && find(host.getVisibleDialog().getWindow().getDecorView(),
                        TextView.class,"Поиск и очистка")!=null);
        closePopup();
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
