// SPDX-License-Identifier: GPL-3.0-only
package dev.ventry.makugram.offlinetest;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.net.ConnectivityManager;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import org.telegram.makugram.MakuSettings;
import org.telegram.makugram.MakuSettingsActivity;
import org.telegram.makugram.Port120;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_stories;
import org.telegram.ui.ActionBar.BaseFragment;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Map;

/** CI only. No Telegram sessions, login, server responses or assertions about remote visibility. */
public final class PrivacyCheck extends Instrumentation {
    private static final long OWNER = 8000000000001L, OTHER = OWNER + 1;
    private static final String[] FLAGS = {"ghostHideOnline", "ghostMarkRead", "ghostHideStoriesView", "hideActivity"};
    private final Bundle report = new Bundle();
    private Throwable failure;
    private Context context;

    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        start();
    }

    @Override public void onStart() {
        runOnMainSync(() -> {
            try {
                context = getTargetContext();
                requireOffline();
                ApplicationLoader.postInitApplication();
                for (int i = 0; i < UserConfig.MAX_ACCOUNT_COUNT; i++)
                    check(!UserConfig.isValidAccount(i), "requires empty account slots");
                check(UserConfig.selectedAccount == 0, "fresh profile");
                for (int i = 0; i < 2; i++) {
                    TLRPC.TL_user u = new TLRPC.TL_user();
                    u.id = OWNER + i;
                    u.first_name = "Offline";
                    u.self = true;
                    UserConfig.getInstance(i).setCurrentUser(u);
                }
                checkCategories();
                checkGhost();
                requireOffline();
            } catch (Throwable error) {
                failure = error;
            }
        });
        if (failure != null) {
            report.putString("failure", android.util.Log.getStackTraceString(failure));
            finish(Activity.RESULT_CANCELED, report);
        } else {
            report.putString("offline", "PASS");
            finish(Activity.RESULT_OK, report);
        }
    }

    private void requireOffline() {
        check("dev.ventry.makugram.web".equals(context.getPackageName()), "wrong test target");
        check(Settings.Global.getInt(context.getContentResolver(), Settings.Global.AIRPLANE_MODE_ON, 0) == 1
                && context.getSystemService(ConnectivityManager.class).getActiveNetwork() == null, "requires offline AVD");
    }

    private static void check(boolean ok, String detail) {
        if (!ok) throw new AssertionError(detail);
    }

    // Construct the real native fragment without navigating through login or attaching a chat.
    private LinearLayout page(int slot, long owner, String name) throws Exception {
        Class<?> type = Class.forName(MakuSettingsActivity.class.getName() + "$Page");
        Constructor<MakuSettingsActivity> ctor = MakuSettingsActivity.class
                .getDeclaredConstructor(int.class, long.class, Runnable.class, type);
        ctor.setAccessible(true);
        Field value = type.getDeclaredField(name);
        value.setAccessible(true);
        MakuSettingsActivity fragment = ctor.newInstance(slot, owner, null, value.get(null));
        Field bar = BaseFragment.class.getDeclaredField("actionBar");
        bar.setAccessible(true);
        bar.set(fragment, fragment.createActionBar(context));
        ScrollView scroll = (ScrollView) fragment.createView(context);
        scroll.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY));
        scroll.layout(0, 0, 1080, 1920);
        return (LinearLayout) scroll.getChildAt(0);
    }

    private static <T extends View> ArrayList<T> rows(ViewGroup parent, Class<T> type) {
        ArrayList<T> result = new ArrayList<>();
        for (int i = 0; i < parent.getChildCount(); i++)
            if (type.isInstance(parent.getChildAt(i))) result.add(type.cast(parent.getChildAt(i)));
        return result;
    }

    private void checkCategories() throws Exception {
        LinearLayout home = page(0, OWNER, "HOME");
        ArrayList<LinearLayout> categories = rows(home, LinearLayout.class);
        check(categories.size() == 17, "category count");
        for (View row : categories) check(row.isClickable() && row.getHeight() > 0, "category row");
        EditText search = rows(home, EditText.class).get(0);
        boolean russian = categories.get(14).getTag().toString().contains("невидимки");
        search.setText(russian ? "НЕВИДИМКИ" : "GHOST");
        for (int i = 0; i < categories.size(); i++)
            check((categories.get(i).getVisibility() == View.VISIBLE) == (i == 14), "filter " + i);
        search.setText("zzzz_unmatched");
        for (View row : categories) check(row.getVisibility() == View.GONE, "no match");
        search.setText("");
        for (View row : categories) check(row.getVisibility() == View.VISIBLE, "reset");
        check(rows(page(0, OTHER, "GHOST"), CheckBox.class).isEmpty(), "wrong owner");
        report.putString("settings", "17 category rows, filter, empty result, reset, invalid owner");
    }

    private ArrayList<CheckBox> ghost(int slot) throws Exception {
        ArrayList<CheckBox> toggles = rows(page(slot, OWNER + slot, "GHOST"), CheckBox.class);
        check(toggles.size() == 7, "ghost count");
        return toggles;
    }

    private static void verify(ArrayList<CheckBox> boxes, int slot, int mask) {
        check(boxes.get(0).isChecked() == (mask == 15), "master " + mask);
        for (int i = 0; i < 4; i++) {
            boolean on = (mask & (1 << i)) != 0;
            check(boxes.get(i + 1).isChecked() == on, "checkbox " + mask + "/" + i);
            check(Port120.ghost(slot, FLAGS[i]) == on, "controller " + mask + "/" + i);
        }
        check(boxes.get(5).isEnabled() == ((mask & 8) == 0), "typing dependency " + mask);
        if ((mask & 8) != 0) check(boxes.get(5).isChecked(), "typing included");
    }

    private void checkGhost() throws Exception {
        ArrayList<CheckBox> boxes = ghost(0);
        verify(boxes, 0, 0);
        boxes.get(0).performClick();
        verify(boxes, 0, 15);
        check(!boxes.get(6).isChecked(), "master cannot turn on shortcut");
        boxes.get(6).performClick();
        boxes = ghost(0);
        verify(boxes, 0, 15);
        check(boxes.get(6).isChecked(), "shortcut after reopen");
        ArrayList<CheckBox> other = ghost(1);
        verify(other, 1, 0);
        check(!other.get(6).isChecked(), "separate shortcuts");
        checkController(true, OTHER);
        boxes.get(0).performClick();
        verify(boxes, 0, 0);
        checkController(false, OTHER + 1);
        // Gray code exercises each combination with one actual checkbox click per transition.
        for (int i = 0; i < 16; i++) {
            if (i > 0) boxes.get(1 + Integer.numberOfTrailingZeros(i)).performClick();
            int mask = i ^ (i >> 1);
            verify(boxes, 0, mask);
            boxes = ghost(0);
            verify(boxes, 0, mask);
            verify(other, 1, 0);
        }
        boxes.get(4).performClick();
        verify(boxes, 0, 0);
        boxes.get(5).performClick();
        verify(ghost(0), 0, 0);
        check(MakuSettings.hideTypingStatus(context, OWNER), "typing only");
        MessagesController mc = MessagesController.getInstance(0);
        check(!mc.sendTyping(OTHER + 2, 0, 0, 0) && mc.sendTyping(OTHER + 2, 0, 1, 0), "typing vs recording");
        check(!MakuSettings.hideTypingStatus(context, OTHER), "typing isolated");
        report.putString("ghost", "16 combinations, reopen, shortcut, typing only, two synthetic profiles");
        for (int i : new int[]{1, 2, 3, 4, 0}) {
            String name = i == 0 ? "ghostMode" : FLAGS[i - 1];
            boxes = ghost(0);
            check(boxes.get(5).isChecked(), "typing before " + name);
            boxes.get(i).performClick();
            int mask = i == 0 ? 15 : 1 << (i - 1);
            verify(boxes, 0, mask);
            boxes = ghost(0);
            verify(boxes, 0, mask);
            boxes.get(i).performClick();
            verify(boxes, 0, 0);
            check(MakuSettings.hideTypingStatus(context, OWNER) && boxes.get(5).isChecked()
                    && ghost(0).get(5).isChecked(), "typing lost after " + name);
            report.putString("typingRetainedAfter_" + name, "true");
        }
        boxes.get(5).performClick();
        boxes.get(0).performClick();
        boxes.get(0).performClick();
        check(!ghost(0).get(5).isChecked() && !MakuSettings.hideTypingStatus(context, OWNER), "typing off retained");
        checkLiveReceipts(boxes);
        checkTaps(boxes);
    }

    private static Field field(Object obj, String name) throws ReflectiveOperationException {
        Field f = obj.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    private void checkLiveReceipts(ArrayList<CheckBox> boxes) throws Exception {
        requireOffline();
        // Exercise the real read method. Never request location permission or start sharing.
        long peer = OTHER + 8;
        Class<?> type = Class.forName("org.telegram.messenger.LocationController");
        Object controller = type.getMethod("getInstance", int.class).invoke(null, 0);
        Object cache = field(controller, "locationsCache").get(controller);
        Object times = field(controller, "lastReadLocationTime").get(controller);
        Method get = times.getClass().getMethod("get", long.class);
        Method read = type.getMethod("markLiveLoactionsAsRead", long.class);
        TLRPC.TL_message message = new TLRPC.TL_message();
        message.id = 55;
        message.media = new TLRPC.TL_messageMediaGeoLive();
        ArrayList<TLRPC.Message> list = new ArrayList<>();
        list.add(message);
        cache.getClass().getMethod("put", long.class, Object.class).invoke(cache, peer, list);
        check(get.invoke(times, peer) == null, "fresh location");
        int before = Port120.readGeneration(0);
        boxes.get(2).performClick();
        read.invoke(controller, peer);
        check(get.invoke(times, peer) == null, "hidden map consumed receipt interval");
        boxes.get(2).performClick();
        check(Port120.readGeneration(0) != before && Port120.readGeneration(1) == 0, "read callback invalidation");
        read.invoke(controller, peer);
        check(get.invoke(times, peer) != null, "ordinary map did not mark content");
        report.putString("liveLocation", "hidden skipped, ordinary restored, independent accounts");
    }

    private void checkTaps(ArrayList<CheckBox> boxes) throws Exception {
        requireOffline();
        Class<?> type = Class.forName("org.telegram.ui.EmojiAnimationsOverlay");
        Object overlay = type.getConstructor(FrameLayout.class, int.class).newInstance(new FrameLayout(context), 0);
        field(overlay, "dialogId").setLong(overlay, OTHER + 9);
        Method allow = type.getDeclaredMethod("makuAllowTaps", boolean.class);
        allow.setAccessible(true);
        check((boolean) allow.invoke(overlay, true), "regular tap");
        Field pending = field(overlay, "lastTappedMsgId");
        pending.setInt(overlay, 60);
        check((boolean) allow.invoke(overlay, false), "regular tap can flush");
        int epoch = Port120.activityGeneration(0);
        boxes.get(4).performClick();
        boxes.get(4).performClick();
        check(epoch != Port120.activityGeneration(0) && Port120.activityGeneration(1) == 0, "tap isolation");
        check(!(boolean) allow.invoke(overlay, false) && pending.getInt(overlay) == 0, "late tap discarded");
        boxes.get(4).performClick();
        check(!(boolean) allow.invoke(overlay, true), "hidden tap");
        boxes.get(4).performClick();
        check((boolean) allow.invoke(overlay, true), "new tap restored");
        report.putString("emoji", "fresh allowed, hidden and stale suppressed, ordinary restored");
    }

    private void checkController(boolean hide, long peer) throws ReflectiveOperationException {
        requireOffline();
        MessagesController mc = MessagesController.getInstance(0);
        for (int action : new int[]{0, 1, 3, 4, 5, 6, 7, 8, 9, 10, 11})
            check(mc.sendTyping(peer, 0, action, "🙂", 0) == !hide, "activity " + action + " hide=" + hide);
        check(mc.sendTyping(peer, 0, 2, 0), "cancel remains available");
        // The app desugars ConcurrentHashMap to j$.util.concurrent.ConcurrentHashMap.
        // The standalone instrumentation DEX only knows the platform type. Resolve the
        // public field by name and read through their shared java.util.Map interface.
        Map<?, ?> inbox = (Map<?, ?>) MessagesController.class.getField("dialogs_read_inbox_max").get(mc);
        check(!inbox.containsKey(peer), "fresh inbox");
        mc.markDialogAsRead(peer, 41, 0, 0, false, 0, 0, false, 0);
        check(hide ? !inbox.containsKey(peer) : Integer.valueOf(41).equals(inbox.get(peer)), "inbox");
        TL_stories.TL_peerStories stories = new TL_stories.TL_peerStories();
        stories.peer = new TLRPC.TL_peerUser();
        stories.peer.user_id = peer;
        TL_stories.TL_storyItem story = new TL_stories.TL_storyItem();
        story.id = 42;
        check(mc.getStoriesController().markStoryAsRead(stories, story, true) == !hide
                && stories.max_read_id == (hide ? 0 : 42), "story view");
        TLRPC.TL_message msg = new TLRPC.TL_message();
        msg.id = 43;
        msg.dialog_id = peer;
        msg.peer_id = stories.peer;
        msg.media = new TLRPC.TL_messageMediaDocument();
        boolean[] seen = {false};
        NotificationCenter nc = NotificationCenter.getInstance(0);
        NotificationCenter.NotificationCenterDelegate listener = (id, account, args) -> {
            if (account == 0 && Long.valueOf(peer).equals(args[0])) seen[0] = true;
        };
        nc.addObserver(listener, NotificationCenter.messagesReadContent);
        try {
            mc.markMessageContentAsRead(new MessageObject(0, msg, "", "", "", false, false, false, false));
            check(seen[0] == !hide, "ordinary media");
            msg.id++;
            msg.media.ttl_seconds = 5;
            seen[0] = false;
            mc.markMessageContentAsRead(new MessageObject(0, msg, "", "", "", false, false, false, false));
            check(seen[0], "native handling of disappearing media");
        } finally {
            nc.removeObserver(listener, NotificationCenter.messagesReadContent);
        }
        report.putString(hide ? "hidden" : "normal", "11 activity types, cancel, inbox, story, ordinary and disappearing media");
    }
}
