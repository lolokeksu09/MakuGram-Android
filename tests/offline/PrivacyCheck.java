// SPDX-License-Identifier: GPL-3.0-only
package dev.ventry.makugram.offlinetest;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.media.MediaExtractor;
import android.net.ConnectivityManager;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Base64;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.telegram.ventrygram.VentrySettings;
import org.telegram.ventrygram.VentrySettingsActivity;
import org.telegram.ventrygram.Port120;
import org.telegram.ventrygram.VentryBackupData;
import org.telegram.ventrygram.VentryProfiles;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.VideoEditedInfo;
import org.telegram.messenger.video.MediaCodecVideoConvertor;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_stories;
import org.telegram.tlgen.TLGen_PeerStories_peerStories;
import org.telegram.tlgen.TLGen_Peer_peerUser;
import org.telegram.tlgen.TLGen_User_user;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.VideoTimelinePlayView;
import org.telegram.utils.roundvideo.RoundVideoShapes;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Map;
import java.util.zip.GZIPInputStream;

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
                    TLGen_User_user u = new TLGen_User_user();
                    u.id = OWNER + i;
                    u.first_name = "Offline";
                    u.self = true;
                    UserConfig.getInstance(i).setCurrentUser(u);
                }
                checkDelivery36();
                checkCategories();
            } catch (Throwable error) {
                failure = error;
            }
        });
        if (failure == null) {
            try {
                captureSettings();
            } catch (Throwable error) {
                failure = error;
            }
        }
        if (failure == null) runOnMainSync(() -> {
            try {
                repeatSettings();
                checkGhost();
                checkProfiles();
                checkShapes();
                requireOffline();
            } catch (Throwable error) {
                failure = error;
            }
        });
        if (failure == null) {
            try {
                runOnMainSync(() -> {
                    try {
                        // The normal preference read after simulated expiry posts a UI callback.
                        check(VentryProfiles.deadline(0, OWNER) == 0, "expired deadline removed");
                        verify(ghost(0), 0, 1);
                        ghost(0).get(1).performClick();
                        verify(ghost(0), 0, 0);
                        verify(ghost(1), 1, 0);
                        report.putString("profiles", "privacy, streamer, reset, timer cancel and expiry, isolation");
                    } catch (Throwable error) {
                        failure = error;
                    }
                });
                if (failure == null) checkEditor();
                requireOffline();
            } catch (Throwable error) {
                failure = error;
            }
        }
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
        ScrollView scroll = settingsView(slot, owner, name, null, false);
        layoutSettings(scroll, false);
        return (LinearLayout) scroll.getChildAt(0);
    }

    // The dark captures use this local palette. Do not change global Telegram settings.
    private static final Theme.ResourcesProvider DARK = new Theme.ResourcesProvider() {
        @Override public boolean isDark() { return true; }
        @Override public boolean isCompactMode() { return false; }
        @Override public int getColor(int key) {
            if (key == Theme.key_windowBackgroundWhite) return 0xff171b24;
            if (key == Theme.key_windowBackgroundGray) return 0xff0d0f15;
            if (key == Theme.key_windowBackgroundWhiteBlackText) return 0xfff8f9ff;
            if (key == Theme.key_windowBackgroundWhiteGrayText) return 0xffadb6c9;
            if (key == Theme.key_windowBackgroundWhiteGrayIcon) return 0xffadb6c9;
            if (key == Theme.key_windowBackgroundWhiteValueText) return 0xff97b6ff;
            return Theme.getColor(key);
        }
    };

    private ScrollView settingsView(int slot, long owner, String name, Boolean russian, boolean dark) throws Exception {
        Class<?> type = Class.forName(VentrySettingsActivity.class.getName() + "$Page");
        Constructor<VentrySettingsActivity> ctor = VentrySettingsActivity.class
                .getDeclaredConstructor(int.class, long.class, Runnable.class, type);
        ctor.setAccessible(true);
        Field value = type.getDeclaredField(name);
        value.setAccessible(true);
        VentrySettingsActivity fragment = ctor.newInstance(slot, owner, null, value.get(null));
        if (russian != null) {
            Field ru = VentrySettingsActivity.class.getDeclaredField("ru");
            ru.setAccessible(true);
            ru.setBoolean(fragment, russian);
        }
        if (dark) fragment.setResourceProvider(DARK);
        return createSettingsView(fragment, name);
    }

    private ScrollView createSettingsView(VentrySettingsActivity fragment, String name) throws Exception {
        Field bar = BaseFragment.class.getDeclaredField("actionBar");
        bar.setAccessible(true);
        ActionBar actionBar = fragment.createActionBar(context);
        bar.set(fragment, actionBar);
        ScrollView scroll = (ScrollView) fragment.createView(context);
        checkCopy(actionBar.getTitle(), name);
        return scroll;
    }

    private static void layoutSettings(ScrollView scroll, boolean full) {
        scroll.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                full ? View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
                        : View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY));
        scroll.layout(0, 0, scroll.getMeasuredWidth(), scroll.getMeasuredHeight());
    }

    private static void checkCopy(CharSequence value, String name) {
        if (value == null) return;
        String text = value.toString().toLowerCase(java.util.Locale.ROOT);
        for (String token : new String[]{"makugram", "макуграм", "makuadarii", "adderly324",
                "boosty.to", "youtube.com", "поддержать автора", "support the original author"}) {
            check(!text.contains(token), "old label or promotion on " + name);
        }
        for (String token : new String[]{"сборка ", " · build ", "тестовые сборки", "test builds", "a ci build",
                "telegram 13.", "utf-16", "память java", "java heap", "ventrygram 3", "тестовых сборок"}) {
            check(!text.contains(token), "developer label on " + name + " (" + token + ")");
        }
        if ("HOME".equals(name) || "UPDATES".equals(name)) {
            check(!java.util.regex.Pattern.compile("[0-9]+[.][0-9]+[.][0-9]+").matcher(text).find(),
                    "version outside About on " + name);
        }
    }

    private static void checkSettingsCopy(View view, String name) {
        checkCopy(view.getContentDescription(), name);
        if (view instanceof TextView text) {
            checkCopy(text.getText(), name);
            checkCopy(text.getHint(), name);
            for (android.text.style.URLSpan link : text.getUrls()) checkCopy(link.getURL(), name);
        }
        if (view instanceof ViewGroup group)
            for (int i = 0; i < group.getChildCount(); i++) checkSettingsCopy(group.getChildAt(i), name);
    }

    // The four launchers LIVE, FAVORITES, SIDE and TOOLS open separate dialogs.
    // Draw real fragment views, never the device screen, status bar, dialogs or notifications.
    private static final String[] PAGES = {
            "HOME", "GHOST", "STREAMER", "HIDDEN_DIALOGS", "MASK_USERS", "FULL_USERS",
            "LEGACY_HIDDEN_DIALOGS", "PRIVACY", "MESSAGES", "NOTICES", "MEDIA", "RECENT",
            "APPEARANCE", "CONTEXT", "PROFILE", "MODERATION", "ABOUT", "CREDITS",
            "PROFILES", "DESIGN", "CLEAN", "BACKUP", "DOWNLOADS", "DIAGNOSTICS", "PERFORMANCE", "UPDATES",
            "CONTROL", "STUDIO", "FOCUS", "VAULT", "INSIGHTS", "WORKSPACE", "SUPPORT",
            "MENU", "TRANSLATE", "FEEDS", "FIND", "HISTORY"
    };

    private SharedPreferences settings() {
        return context.getSharedPreferences("makugram_user_" + OWNER, Context.MODE_PRIVATE);
    }

    private File captures() {
        return new File(context.getFilesDir(), "ventry-ui");
    }

    // Exercise Telegram's native drawable, not the Studio sample. The test only runs on
    // an isolated, network-disabled AVD. Do not persist the temporary Telegram theme.
    private void checkAmoledMessages() {
        Theme.ThemeInfo previous = Theme.getActiveTheme();
        org.telegram.ventrygram.VentryStyle.activate(0);
        Bitmap frame = Bitmap.createBitmap(640, 240, Bitmap.Config.ARGB_8888);
        try {
            Theme.applyTheme(Theme.getTheme("Dark Blue"), false, true);
            check(Theme.ventryAmoledChat(), "night AMOLED active");
            check(Theme.getColor(Theme.key_chat_messageTextIn) == 0xfff6f7fa, "light post text");
            check(Theme.getColor(Theme.key_chat_topPanelBackground) == 0xff101116, "dark pin");
            check(Theme.getColor(Theme.key_chat_messagePanelBackground) == 0xff101116, "dark composer");
            check(Theme.ventryChatColor(Theme.key_actionBarDefault, true) == 0xff101116, "dark chat header");
            for (boolean out : new boolean[]{false, true}) {
                org.telegram.ui.ActionBar.MessageDrawable bubble = new org.telegram.ui.ActionBar.MessageDrawable(
                        org.telegram.ui.ActionBar.MessageDrawable.TYPE_TEXT, out, false, null);
                frame.eraseColor(0);
                bubble.setBounds(0, 0, 640, 240);
                bubble.setTop(0, 640, 240, false, false);
                bubble.draw(new Canvas(frame));
                int center = frame.getPixel(320, 120);
                check(center == (out ? 0xff253454 : 0xff14161c), "unexpected bubble " + Integer.toHexString(center));
            }
            Theme.applyTheme(Theme.getTheme("Blue"), false, false);
            check(!Theme.ventryAmoledChat(), "day palette preserved");
            report.putString("amoled", "native incoming/outgoing pixels, text, pinned bar, header, composer and day restore");
        } finally {
            frame.recycle();
            Theme.applyTheme(previous, false, previous.isDark());
        }
    }

    private void captureSettings() {
        File directory = captures();
        check(directory.mkdir() || directory.isDirectory(), "UI fixture directory");
        // Yield between pages to drain posted UI callbacks and release large view trees.
        for (String name : PAGES) {
            runOnMainSync(() -> {
                try {
                    requireOffline();
                    ScrollView english = settingsView(0, OWNER, name, false, false);
                    checkFirstScreen(english, name);
                    layoutSettings(english, true);
                    checkSettingsCopy(english, name);
                    capturePage(directory, name, "");
                } catch (Throwable error) {
                    failure = new AssertionError("Rendering " + name, error);
                }
            });
            if (failure != null) return;
        }
        runOnMainSync(() -> {
            try {
                capturePage(directory, "HOME", "-dark");
                capturePage(directory, "GHOST", "-dark");
                capturePage(directory, "DESIGN", "-dark");
                capturePage(directory, "UPDATES", "-dark");
                capturePage(directory, "STUDIO", "-graphite");
                capturePage(directory, "STUDIO", "-midnight");
                capturePage(directory, "STUDIO", "-obsidian");
                capturePage(directory, "STUDIO", "-glacier");
                capturePage(directory, "STUDIO", "-glass");
                check(!settings().contains("studioPreset"), "preview changed saved theme");
                capturePersonalization(directory);
                capturePage(directory, "HOME", "-expanded");
                capturePage(directory, "GHOST", "-details");
                capturePage(directory, "BACKUP", "-details");
                capturePage(directory, "DOWNLOADS", "-details");
                capturePage(directory, "HOME", "-typo");
                capturePage(directory, "HOME", "-compact");
                capturePage(directory, "HOME", "-search");
                capturePage(directory, "HOME", "-currency");
                capturePage(directory, "MESSAGES", "-currencies");
                capturePage(directory, "MESSAGES", "-spam");
                SharedPreferences p = settings();
                check(!p.contains("v3Amoled"), "fresh AMOLED setting");
                page(0, OWNER, "DESIGN").findViewWithTag("v3Amoled").performClick();
                try {
                    check(p.getBoolean("v3Amoled", false), "AMOLED preference saved");
                    CheckBox enabled = page(0, OWNER, "DESIGN").findViewWithTag("v3Amoled");
                    check(enabled != null && enabled.isChecked(), "AMOLED switch reflects preferences");
                    capturePage(directory, "HOME", "-amoled");
                    checkAmoledMessages();
                    checkSwitches("CLEAN", "v3CleanStories", "v3CleanCompose", "v3CleanArchive", "v3CleanSearch");
                    checkSwitches("PERFORMANCE", "v3Lite", "v3AutoPower", "v3HighRefresh");
                    checkSwitches("MESSAGES", "replyPrivatelyEnabled");
                    checkSwitches("CONTEXT", "menuHide3");
                    checkBackup(p);
                } finally {
                    p.edit().remove("v3Amoled").apply();
                }
                report.putString("settingsDesign", PAGES.length + " RU/EN pages, dark, compact, AMOLED and search");
            } catch (Throwable error) {
                failure = error;
            }
        });
    }

    // These samples belong to the isolated, offline instrumentation APK only.
    private void capturePersonalization(File directory) throws Exception {
        SharedPreferences p = settings();
        requireOffline();
        String buttons = "STUDIO,VAULT,INSIGHTS,UPDATES";
        SharedPreferences.Editor seed = p.edit().putString("v21Shortcuts", buttons)
                .putInt("v21FocusDays0", 31).putInt("v21FocusDays1", 96)
                .putBoolean("v20FocusEnabled0", true).putBoolean("v20FocusEnabled1", true)
                .putBoolean("v20Insights", true);
        java.util.Calendar day = java.util.Calendar.getInstance();
        int[] minutes = {58, 47, 83, 27, 51, 32, 14}, opens = {19, 26, 10, 5, 21, 9, 13};
        for (int i = 0; i < 7; i++) {
            int j = day.get(java.util.Calendar.DAY_OF_WEEK) - 1;
            seed.putInt("v20Day" + j, day.get(java.util.Calendar.YEAR) * 1000 + day.get(java.util.Calendar.DAY_OF_YEAR))
                    .putLong("v20Time" + j, minutes[i] * 60_000L).putInt("v20ChatViews" + j, opens[i]);
            day.add(java.util.Calendar.DAY_OF_YEAR, -1);
        }
        seed.apply();
        try {
            for (String id : buttons.split(",")) {
                View item = page(0, OWNER, "HOME").findViewWithTag("shortcut-" + id);
                check(item != null && item.isClickable() && item.isLongClickable(), "custom button " + id);
            }
            check(page(1, OTHER, "HOME").findViewWithTag("shortcut-GHOST") != null, "button owner isolation");
            capturePage(directory, "FOCUS", "-week");
            capturePage(directory, "INSIGHTS", "-week");
            capturePage(directory, "INSIGHTS", "-views");
            // First verify migration from the old week-only data, then exercise the longer history.
            java.util.Calendar cursor = java.util.Calendar.getInstance();
            SharedPreferences.Editor month = p.edit();
            for (int i = 0; i < 30; i++) {
                long local = cursor.getTimeInMillis() + cursor.get(java.util.Calendar.ZONE_OFFSET)
                        + cursor.get(java.util.Calendar.DST_OFFSET);
                int slot = (int) (local / 86_400_000L % 30);
                long total = 0;
                int views = 0;
                StringBuilder details = new StringBuilder();
                for (int hour = 0; hour < 24; hour++) {
                    int visits = hour < 7 ? 0 : (hour * 7 + i) % 5;
                    long duration = visits * 90_000L;
                    if (hour != 0) details.append(',');
                    details.append(duration).append(',').append(visits);
                    total += duration;
                    views += visits;
                }
                month.putInt("v30Date" + slot, cursor.get(java.util.Calendar.YEAR) * 1000 + cursor.get(java.util.Calendar.DAY_OF_YEAR))
                        .putLong("v30Time" + slot, total).putInt("v30Views" + slot, views)
                        .putString("v30Hours" + slot, details.toString());
                cursor.add(java.util.Calendar.DAY_OF_YEAR, -1);
            }
            month.apply();
            capturePage(directory, "INSIGHTS", "-month");
            capturePage(directory, "INSIGHTS", "-hours");
            check(!context.getSharedPreferences("makugram_user_" + OTHER, Context.MODE_PRIVATE)
                    .contains("v20Insights"), "stats isolated");
            report.putString("personalization", "custom shortcuts, Studio list and chat, weekdays, time and views");
        } finally {
            SharedPreferences.Editor reset = p.edit().remove("v21Shortcuts").remove("v21FocusDays0").remove("v21FocusDays1")
                    .remove("v20FocusEnabled0").remove("v20FocusEnabled1").remove("v20Insights");
            for (int i = 0; i < 30; i++) reset.remove("v30Date" + i).remove("v30Time" + i)
                    .remove("v30Views" + i).remove("v30Hours" + i);
            for (int i = 0; i < 7; i++) reset.remove("v20Day"+i).remove("v20Time"+i).remove("v20ChatViews"+i);
            reset.apply();
        }
    }

    // A tall viewport can expand a decorative MATCH_PARENT layer even when measuring
    // the same ScrollView as a full-page screenshot looks correct.
    private void checkFirstScreen(ScrollView scroll, String name) {
        if (!"UPDATES".equals(name) && !"DESIGN".equals(name) &&
                !"ABOUT".equals(name) && !"HOME".equals(name)) return;
        for (int height : new int[]{1920, 2860, 3168}) {
            int width = height == 1920 ? 1080 : 1440;
            scroll.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
            scroll.layout(0, 0, width, height);
            View banner = scroll.findViewWithTag("ventry-brand");
            if ("HOME".equals(name) || "ABOUT".equals(name) || "UPDATES".equals(name)) {
                check(banner != null && banner.getHeight() > 0 && banner.getHeight() < height / 3,
                        "oversize brand on " + name);
                if (!"HOME".equals(name)) {
                    View checkUpdate = scroll.findViewWithTag("ventry-check-updates");
                    android.graphics.Rect bounds = new android.graphics.Rect();
                    checkUpdate.getDrawingRect(bounds);
                    scroll.offsetDescendantRectToMyCoords(checkUpdate, bounds);
                    check(checkUpdate.isClickable() && bounds.top >= 0 && bounds.bottom < height / 2,
                            "first update action off screen");
                }
            } else {
                check(banner == null, "decorative header on " + name);
                String tag = "studio-show-theme";
                check(scroll.findViewWithTag("studio-accent-0").isClickable(), "unified accent chooser");
                View control = scroll.findViewWithTag(tag);
                check(control != null && control.isClickable() && control.getHeight() > 0,
                        "missing first action on " + name);
                android.graphics.Rect bounds = new android.graphics.Rect();
                control.getDrawingRect(bounds);
                scroll.offsetDescendantRectToMyCoords(control, bounds);
                check(bounds.top >= 0 && bounds.bottom < height / 2, "first action off screen on " + name);
            }
        }
    }

    private ScrollView compactStudio(boolean tight) throws Exception {
        SharedPreferences p = settings();
        check(!p.contains("compactChatList") && !p.contains("studioTight") && !p.contains("studioShape")
                && !p.contains("v3Amoled") && !p.contains("studioNavTint") && !p.contains("studioPreviewSize")
                && !p.contains("studioRowGap"), "clean Studio fixture");
        try {
            p.edit().putBoolean("compactChatList", true).putInt("studioTight", tight ? 1 : 0)
                    .putInt("studioPreviewSize", tight ? 1 : 3).putInt("studioRowGap", tight ? 0 : 4)
                    .putInt("studioNavTint", tight ? 0x7de2df : 0xfcc485)
                    .putInt("studioNavOrder", tight ? 24 : 0).putInt("studioNavIcons", tight ? 1 : 0)
                    .putInt("studioShape", 2).putBoolean("v3Amoled", true).apply();
            return settingsView(0, OWNER, "STUDIO", true, true);
        } finally {
            p.edit().remove("compactChatList").remove("studioTight").remove("studioShape").remove("v3Amoled")
                    .remove("studioPreviewSize").remove("studioNavTint").remove("studioRowGap")
                    .remove("studioNavOrder").remove("studioNavIcons").apply();
            org.telegram.ventrygram.VentryStyle.activate(0);
        }
    }

    private ScrollView tintedStudio() throws Exception {
        SharedPreferences p = settings();
        check(!p.contains("studioInTint") && !p.contains("studioOutTint"), "clean bubble colors");
        try {
            p.edit().putInt("studioInTint", 0x211c35).putInt("studioOutTint", 0x123947).apply();
            return settingsView(0, OWNER, "STUDIO", true, true);
        } finally {
            p.edit().remove("studioInTint").remove("studioOutTint").apply();
            org.telegram.ventrygram.VentryStyle.activate(0);
        }
    }

    private int previewColor(ScrollView scroll, String tag) {
        android.graphics.drawable.GradientDrawable surface =
                (android.graphics.drawable.GradientDrawable) scroll.findViewWithTag(tag).getBackground();
        return surface.getColor().getDefaultColor();
    }

    private void capturePage(File directory, String name, String suffix) throws Exception {
        boolean compact = "-compact".equals(suffix);
        ScrollView scroll = settingsView(0, OWNER, name, true, "-dark".equals(suffix) || "-amoled".equals(suffix) || "-views".equals(suffix));
        if ("-details".equals(suffix)) {
            String[] tags = switch(name) {
                case "GHOST" -> new String[]{"ghost-info"};
                case "BACKUP" -> new String[]{"back-files","back-presets","back-auto","back-recovery"};
                default -> new String[]{"downloads-storage","downloads-network"};
            };
            for(String tag : tags) check(scroll.findViewWithTag(tag).performClick(),tag);
        }
        if ("-typo".equals(suffix)) {
            EditText input = scroll.findViewWithTag("section-search");
            input.setText("канвертр валют");
        }
        if ("-expanded".equals(suffix)) {
            check(scroll.findViewWithTag("section-expand").performClick(), "expand all settings");
        }
        if ("CONTEXT".equals(name)) {
            check(scroll.findViewWithTag("v33-menu-first").isClickable(), "priority action");
            View row = scroll.findViewWithTag("menuHide3");
            View heading = scroll.findViewWithTag("menu-heading");
            check(row.getVisibility() == View.VISIBLE && heading.performClick()
                    && row.getVisibility() == View.GONE && heading.performClick()
                    && row.getVisibility() == View.VISIBLE, "context menu group");
            EditText menuSearch = scroll.findViewWithTag("menu-filter");
            View reply = scroll.findViewWithTag("menuHide8");
            View batch = scroll.findViewWithTag("menu-batch-0");
            CheckBox hidden = scroll.findViewWithTag("menu-only-hidden");
            check(!menuSearch.isSaveEnabled() && !hidden.isChecked() && batch.isClickable(), "menu filter defaults");
            menuSearch.setText("Копировать");
            check(row.getVisibility() == View.VISIBLE && reply.getVisibility() == View.GONE
                    && batch.getVisibility() == View.GONE, "filter visible actions and suspend bulk editing");
            menuSearch.setText("");
            check(hidden.performClick() && row.getVisibility() == View.GONE && hidden.performClick()
                    && row.getVisibility() == View.VISIBLE && batch.getVisibility() == View.VISIBLE,
                    "hidden actions filter and group restore");
            report.putString("menu33", "filter, hidden actions, visible group controls");
        }
        if ("DIAGNOSTICS".equals(name) && android.os.Build.VERSION.SDK_INT >= 24) {
            check(scroll.findViewWithTag("diagnostics-measure").isClickable(), "window frame probe");
        }
        if ("BACKUP".equals(name)) {
            check(scroll.findViewWithTag("back-recovery") != null, "restore point");
        }
        if ("SUPPORT".equals(name)) {
            EditText input = scroll.findViewWithTag("support-text");
            CheckBox versions = scroll.findViewWithTag("support-versions");
            check(input != null && !input.isSaveEnabled() && input.length() == 0, "private report draft");
            CheckBox runtime = scroll.findViewWithTag("support-runtime");
            check(versions != null && !versions.isChecked() && runtime != null && !runtime.isChecked(), "opt-in diagnostics");
            check(scroll.findViewWithTag("support-preview").isClickable(), "report review");
        }
        if ("DOWNLOADS".equals(name)) {
            check(scroll.findViewWithTag("downloads-budget").isClickable(), "smart cache budget");
            check(scroll.findViewWithTag("downloads-gallery") != null, "media discovery control");
            View rate = scroll.findViewWithTag("downloads-bandwidth");
            check(rate != null && rate.isClickable(), "document rate control");
        }
        if ("VAULT".equals(name)) {
            check(scroll.findViewWithTag("v32-pin-policy") != null, "vault PIN policy");
            CheckBox privacy = scroll.findViewWithTag("v31PrivateRecents");
            check(privacy != null && privacy.isChecked(), "recents private by default");
        }
        if ("UPDATES".equals(name) || "ABOUT".equals(name)) {
            check(scroll.findViewWithTag("about-history").isClickable(), "single history link");
            check(scroll.findViewWithTag("update-local").isClickable(), "local update control");
        }
        if ("HISTORY".equals(name)) {
            TextView current = scroll.findViewWithTag("support-history");
            check(current != null && "VentryGram 1.0v".contentEquals(current.getText()), "current version");
            check(scroll.findViewWithTag("history-links").isClickable(), "current feature links");
            for (String legacy : new String[]{"v36-version", "v35-version", "v34-version", "v33-version", "v32-version"})
                check(scroll.findViewWithTag(legacy) == null, "previous release not displayed");
        }
        if ("FEEDS".equals(name)) {
            check(scroll.findViewWithTag("v32-feed").isClickable() && scroll.findViewWithTag("v31-subscriptions").isClickable()
                    && scroll.findViewWithTag("v30Work.filters").isClickable(), "subscriptions and folders");
        }
        if ("FIND".equals(name)) check(scroll.findViewWithTag("v31-search").isClickable(), "message search");
        if ("MEDIA".equals(name)) check(scroll.findViewWithTag("v32-media").isClickable(), "media gallery");
        if ("MENU".equals(name)) check(scroll.findViewWithTag("v30Work.hold").isClickable(), "hold command");
        if ("TRANSLATE".equals(name)) check(scroll.findViewWithTag("v33AutoTranslate").isClickable(), "translation");
        if ("MESSAGES".equals(name)) {
            check(scroll.findViewWithTag("v30Work.edits").isClickable(), "edit history");
            if ("-currencies".equals(suffix)) scroll.findViewWithTag("section-tab-messages-1").performClick();
            if ("-spam".equals(suffix)) scroll.findViewWithTag("section-tab-messages-2").performClick();
        }
        if ("GHOST".equals(name)) {
            check(scroll.findViewWithTag("v32-ghost-peers") != null, "per-peer controls");
        }
        if ("WORKSPACE".equals(name)) {
            check(scroll.findViewWithTag("v32-feed") != null && scroll.findViewWithTag("v32-media") != null, "feed and gallery");
            check(scroll.findViewWithTag("v33AutoTranslate").isClickable(), "chat translation preferences");
            report.putString("tools33", "auto-translate, cache budget, recovery, priority and 3.3 controls");
            report.putString("tools32", "feed, media and account controls");
            for (String tag : new String[]{"v30Swipe", "v30Tap", "v30Work.translator", "v30Work.target", "v30Work.hold", "v31-search", "v31-subscriptions"}) {
                View option = scroll.findViewWithTag(tag);
                check(option != null && option.isClickable(), "chat control " + tag);
            }
        }
        if ("STUDIO".equals(name)) {
            boolean denseList = "-obsidian".equals(suffix), compactList = "-graphite".equals(suffix);
            if (denseList || compactList) scroll = compactStudio(denseList);
            if ("-midnight".equals(suffix)) scroll = tintedStudio();
            String[] variants = {"-graphite", "-midnight", "-obsidian", "-glacier", "-glass"};
            for (int i = 0; i < variants.length; i++) {
                View preset = scroll.findViewWithTag("studio-preset-" + (i + 1));
                check(preset != null && preset.isClickable(), "missing Studio preset");
                if (suffix.equals(variants[i])) {
                    check(scroll.findViewWithTag("studio-show-theme").performClick() && preset.performClick(), "select Studio preset");
                    check(scroll.findViewWithTag("studio-show-list").performClick(), "return to list");
                }
            }
            check(scroll.findViewWithTag("studio-preview") != null && scroll.findViewWithTag("studio-apply") != null,
                    "Studio must have a preview and an explicit apply action");
            check(scroll.findViewWithTag("studio-glass-mode").isClickable(), "glass selector");
            if (denseList || compactList) {
                android.widget.Button lighting = scroll.findViewWithTag("studio-night");
                check(lighting != null && "День".contentEquals(lighting.getText())
                        && android.graphics.Color.green(lighting.getCurrentTextColor()) > 128,
                        "Studio follows the local dark provider, including the night button");
                check(scroll.findViewWithTag("studio-preview-size").getVisibility() == View.VISIBLE
                        && scroll.findViewWithTag("studio-row-gap").getVisibility() == View.VISIBLE
                        && scroll.findViewWithTag("studio-nav-order").getVisibility() == View.VISIBLE
                        && scroll.findViewWithTag("studio-nav-icons").getVisibility() == View.VISIBLE
                        && scroll.findViewWithTag("studio-nav-tint").getVisibility() == View.VISIBLE,
                        "Studio list options");
                layoutSettings(scroll, true);
                check(scroll.findViewWithTag("studio-list").getVisibility() == View.VISIBLE, "list preview");
                String[] expected = {"В семь у метро?", "Альбом из 6 фото"};
                for (int i = 0; i < expected.length; i++) {
                    TextView text = scroll.findViewWithTag("studio-snippet-" + i);
                    check(text != null && text.getVisibility() == View.VISIBLE && text.getWidth() > 0
                            && text.getHeight() > 0 && text.getLineCount() == 1
                            && expected[i].contentEquals(text.getText()) && (text.getCurrentTextColor() >>> 24) == 255,
                            "last message preview " + suffix + " at " + i);
                }
                report.putString(denseList ? "densePreview" : "compactPreview", "AMOLED, square avatars, both messages visible");
            }
            if ("-midnight".equals(suffix) || "-glacier".equals(suffix)) {
                check(scroll.findViewWithTag("studio-show-chat").performClick()
                        && scroll.findViewWithTag("studio-chat").getVisibility() == View.VISIBLE
                        && scroll.findViewWithTag("studio-list").getVisibility() == View.INVISIBLE, "chat preview");
                check(scroll.findViewWithTag("studio-message-editor").getVisibility() == View.VISIBLE,
                        "message editor visible");
                android.widget.SeekBar radius = scroll.findViewWithTag("studio-geometry-0");
                android.graphics.drawable.GradientDrawable bubble = (android.graphics.drawable.GradientDrawable)
                        scroll.findViewWithTag("studio-incoming").getBackground();
                int before = radius.getProgress();
                float oldRadius = bubble.getCornerRadius();
                radius.setProgress(before == 3 ? 8 : 3);
                check(bubble.getCornerRadius() != oldRadius && !settings().contains("studioInBubble"),
                        "live geometry without saving");
                radius.setProgress(before);
                check(bubble.getCornerRadius() == oldRadius, "restore message geometry");
                report.putString("studio33", "live message radius, revert, glass selector");
                if ("-midnight".equals(suffix)) {
                    check(previewColor(scroll, "studio-incoming") == 0xff211c35
                            && previewColor(scroll, "studio-outgoing") == 0xff123947, "independent chat tints");
                    View light = scroll.findViewWithTag("studio-night");
                    check(light.performClick() && previewColor(scroll, "studio-incoming") != 0xff211c35
                            && light.performClick() && previewColor(scroll, "studio-incoming") == 0xff211c35,
                            "preview lighting round trip");
                    report.putString("studioColors", "independent bubbles, day and night preview, no preference changes");
                }
            } else if (suffix.isEmpty()) {
                check(scroll.findViewWithTag("studio-show-theme").performClick(), "open theme tab");
                View reset = scroll.findViewWithTag("studio-reset");
                check(scroll.findViewWithTag("studio-preset-1").performClick() && reset.isEnabled()
                        && reset.performClick() && !reset.isEnabled(), "revert Studio draft");
                check(scroll.findViewWithTag("studio-show-profile").performClick()
                        && scroll.findViewWithTag("studio-profile").getVisibility() == View.VISIBLE
                        && scroll.findViewWithTag("studio-hex").isClickable(), "profile preview and custom accent");
            }
        }
        if ("-month".equals(suffix) || "-hours".equals(suffix)) {
            boolean month = "-month".equals(suffix);
            View period = scroll.findViewWithTag(month ? "insights-period-1" : "insights-period-2");
            check(period != null && period.performClick() && period.isSelected(), "switch statistics period");
            int count = month ? 30 : 24;
            for (int i = 0; i < count; i++) check(scroll.findViewWithTag("insights-day-" + i) != null, "bar " + i);
            check(scroll.findViewWithTag("insights-day-" + count) == null, "correct number of data points");
            check(scroll.findViewWithTag("insights-compare") != null, "weekly comparison");
        }
        if ("-views".equals(suffix)) {
            View views = scroll.findViewWithTag("insights-views"), day = scroll.findViewWithTag("insights-day-2");
            check(views != null && views.performClick() && views.isSelected()
                    && day != null && day.performClick() && day.isSelected(), "weekly graph selection");
        }
        if (compact) {
            View density = scroll.findViewWithTag("section-density");
            check(density != null && density.performClick(), "select compact view");
        }
        if ("-currency".equals(suffix)) {
            EditText search = scroll.findViewWithTag("section-search");
            search.setText("Конвертер валют");
            TextView feature = scroll.findViewWithTag("v3-hit-MESSAGES");
            TextView hidden = scroll.findViewWithTag("v3-hit-menuHide19013");
            check(feature != null && hidden != null && feature != hidden && feature.isClickable() && hidden.isClickable()
                    && feature.getVisibility() == View.VISIBLE && hidden.getVisibility() == View.VISIBLE,
                    "currency setting and hide-from-menu shortcut must both be reachable");
            check(feature.getText().toString().contains("Включить") && hidden.getText().toString().contains("Скрыть")
                    && feature.getText().toString().contains("›") && hidden.getText().toString().contains("›"), "search disambiguation");
        }
        if ("-search".equals(suffix)) {
            EditText search = scroll.findViewWithTag("section-search");
            search.setText("AMOLED");
            TextView direct = scroll.findViewWithTag("v3-hit-DESIGN");
            check(direct != null && direct.getVisibility() == View.VISIBLE && direct.isClickable()
                    && direct.getText().toString().contains("AMOLED"), "AMOLED direct search hit");
            boolean found = false;
            for (LinearLayout row : categories((LinearLayout) scroll.getChildAt(0)))
                if (row.getVisibility() == View.VISIBLE && String.valueOf(row.getTag())
                        .toLowerCase(java.util.Locale.ROOT).contains("amoled")) found = true;
            check(found, "AMOLED category hit");
        }
        try {
            if (!"-search".equals(suffix) && !"-currency".equals(suffix) && !"-typo".equals(suffix)) checkFirstScreen(scroll, name);
            layoutSettings(scroll, true);
            checkSettingsCopy(scroll, name);
            check(((ViewGroup) scroll.getChildAt(0)).getChildCount() != 0, "empty settings page " + name);
            check(scroll.getHeight() >= scroll.getChildAt(0).getHeight() && scroll.getHeight() > 0,
                    "clipped settings page " + name);
            scroll.jumpDrawablesToCurrentState();
            File png = new File(directory, name.toLowerCase(java.util.Locale.ROOT) + suffix + ".png");
            Bitmap bitmap = Bitmap.createBitmap(scroll.getWidth(), scroll.getHeight(), Bitmap.Config.ARGB_8888);
            try (FileOutputStream stream = new FileOutputStream(png)) {
                scroll.draw(new Canvas(bitmap));
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream), "PNG " + name);
            } finally {
                bitmap.recycle();
            }
        } finally {
            if (compact) check(scroll.findViewWithTag("section-density").performClick(), "restore normal density");
        }
    }

    private static <T extends View> ArrayList<T> rows(ViewGroup parent, Class<T> type) {
        ArrayList<T> result = new ArrayList<>();
        for (int i = 0; i < parent.getChildCount(); i++)
            if (type.isInstance(parent.getChildAt(i))) result.add(type.cast(parent.getChildAt(i)));
        return result;
    }

    private static ArrayList<LinearLayout> categories(ViewGroup home) {
        ArrayList<LinearLayout> result = rows(home, LinearLayout.class);
        result.removeIf(row -> row.findViewWithTag("section-detail") == null);
        return result;
    }

    private void checkCategories() throws Exception {
        LinearLayout home = page(0, OWNER, "HOME");
        ArrayList<LinearLayout> categories = categories(home);
        check(categories.size() == 20, "category count");
        check(home.findViewWithTag("section-jump").isClickable(), "section index");
        for (int i = 0; i < categories.size(); i++)
            check((categories.get(i).getVisibility() == View.VISIBLE) == (i < 5), "initial group " + i);
        for (int i = 1; i <= 5; i++) {
            View header = home.findViewWithTag("home-group-" + i);
            check(header != null && header.isClickable(), "interactive group " + i);
        }
        check(home.findViewWithTag("home-group-2").performClick()
                && categories.get(5).getVisibility() == View.VISIBLE, "expand design");
        check(home.findViewWithTag("home-group-2").performClick()
                && categories.get(5).getVisibility() == View.GONE, "collapse design");
        check(home.findViewWithTag("section-expand").performClick(), "expand all");
        layoutSettings((ScrollView) home.getParent(), false);
        for (View row : categories) check(row.isClickable() && row.getHeight() > 0, "category row");
        View density = home.findViewWithTag("section-density");
        check(density != null && !density.isSelected(), "default density");
        check(density.performClick() && density.isSelected(), "compact view");
        for (View row : categories) check(row.findViewWithTag("section-detail").getVisibility() == View.GONE,
                "compact details");
        check(page(0, OWNER, "HOME").findViewWithTag("section-density").isSelected(), "remember density");
        check(!page(1, OWNER + 1, "HOME").findViewWithTag("section-density").isSelected(), "separate density");
        check(density.performClick() && !density.isSelected(), "detailed view");
        for (View row : categories) check(row.findViewWithTag("section-detail").getVisibility() == View.VISIBLE,
                "restore details");
        checkState("Выкл.");
        EditText search = (EditText) home.findViewWithTag("section-search");
        check(search != null && !search.isSaveEnabled(), "transient category query");
        for (String query : new String[]{"НЕВИДИМКИ", "GHOST", "инкогнито online", "ghjxntybt"}) {
            search.setText(query);
            check(density.getVisibility() == View.GONE, "clear replaces density while searching");
            for (int i = 0; i < categories.size(); i++)
                check((categories.get(i).getVisibility() == View.VISIBLE) == (i == 0), "filter " + i + " " + query);
        }
        search.setText("zzzz_unmatched");
        for (View row : categories) check(row.getVisibility() == View.GONE, "no match");
        check(home.findViewWithTag("clear-search").performClick() && search.length() == 0, "clear search");
        check(density.getVisibility() == View.VISIBLE, "density back after search");
        for (View row : categories) check(row.getVisibility() == View.VISIBLE, "reset");
        search.setText("валюты");
        View messages = categories.get(8);
        check(messages.getVisibility() == View.VISIBLE && messages.performLongClick(), "pin while searching");
        check(categories(home).get(0) == messages && search.length() > 0, "retain query and move");
        LinearLayout again = page(0, OWNER, "HOME");
        check(categories(again).size() == 20, "never duplicate");
        check(categories(again).get(0).getTag().equals(messages.getTag()), "pin saved");
        check(categories(page(1, OWNER + 1, "HOME")).get(0).getTag()
                .equals(categories.get(0).getTag()), "private to current account");
        search.setText("");
        for (int i = 9; i <= 12; i++) check(categories.get(i).performLongClick(), "pin " + i);
        ArrayList<LinearLayout> capped = categories(home);
        check(capped.get(3) == categories.get(11) && capped.get(4) == categories.get(0), "four pin limit");
        for (int i = 8; i <= 11; i++) check(categories.get(i).performLongClick(), "unpin " + i);
        check(categories(home).equals(categories), "restore original order");
        check(categories(page(0, OWNER, "HOME")).get(0).getTag().equals(categories.get(0).getTag()),
                "unpin saved");
        check(rows(page(0, OTHER, "GHOST"), CheckBox.class).isEmpty(), "wrong owner");
        check(home.findViewWithTag("home-group-6") == null && home.findViewWithTag("shortcut-FEED") != null, "new structure");
        checkSettings34();
        checkSettings35();
        report.putString("settings", "20 category rows in 5 groups, RU/EN, layout, clear, density, pins, limit, restore, account isolation");
    }

    private void checkDelivery36() throws Exception {
        requireOffline();
        SharedPreferences a = MessagesController.getNotificationsSettings(0);
        SharedPreferences b = MessagesController.getNotificationsSettings(1);
        check(!a.contains("pushConnection") && !b.contains("pushConnection"), "need fresh notification state");
        try {
            check(org.telegram.ventrygram.VentryDelivery.enabled(0) && org.telegram.ventrygram.VentryDelivery.enabled(1),
                    "direct delivery without Firebase");
            a.edit().putBoolean("pushConnection", false).apply();
            check(!org.telegram.ventrygram.VentryDelivery.enabled(0) && org.telegram.ventrygram.VentryDelivery.enabled(1),
                    "background preference belongs to account");
            CheckBox off = page(0, OWNER, "NOTICES").findViewWithTag("v36-background-connection");
            check(off != null && !off.isChecked(), "delivery state reflected");
        } finally {
            a.edit().remove("pushConnection").apply();
        }
        Class<?> reminders = org.telegram.ventrygram.VentryReminder.class;
        Method create = reminders.getDeclaredMethod("create",Context.class,int.class,long.class,long.class,int.class,long.class);
        create.setAccessible(true);
        Method discard = reminders.getDeclaredMethod("discard",Context.class,long.class,String.class);
        discard.setAccessible(true);
        String url = (String)create.invoke(null,context,0,OWNER,1987L,91,System.currentTimeMillis()+3600000);
        check(url != null && url.matches("tg://openmessage[?]ventry_ref=[a-f0-9-]{36}"), "local calendar link");
        android.net.Uri uri = android.net.Uri.parse(url);
        try {
            long[] target = org.telegram.ventrygram.VentryReminder.resolve(context,0,uri);
            check(target != null && target[0]==1987L && target[1]==91L, "original account can resolve");
            check(org.telegram.ventrygram.VentryReminder.resolve(context,1,uri)==null, "other account rejected");
            check(org.telegram.ventrygram.VentryReminder.resolve(context,0,uri.buildUpon().appendQueryParameter("chat_id","42").build())==null,
                    "ambiguous calendar entry rejected");
        } finally {
            discard.invoke(null,context,OWNER,url);
        }
        check(org.telegram.ventrygram.VentryReminder.resolve(context,0,uri)==null, "expired reference rejected");

        org.telegram.messenger.IMapsProvider provider = ApplicationLoader.getMapsProvider();
        check(provider instanceof org.telegram.ventrygram.VentryMapProvider, "keyless provider");
        org.telegram.messenger.IMapsProvider.IMapView fixture = provider.onCreateMapView(context);
        try {
            fixture.onCreate(null);
            fixture.onResume();
            org.telegram.messenger.IMapsProvider.IMap map = (org.telegram.messenger.IMapsProvider.IMap)fixture;
            fixture.getView().layout(0,0,600,400);
            org.telegram.messenger.IMapsProvider.LatLng point = new org.telegram.messenger.IMapsProvider.LatLng(40.0,12.0);
            map.moveCamera(provider.newCameraUpdateLatLngZoom(point,15));
            android.graphics.Point xy = map.getProjection().toScreenLocation(point);
            check(xy.x==300 && xy.y==200 && map.getCameraPosition().zoom==15, "map center and projection");
            map.addMarker(provider.onCreateMarkerOptions().position(point)).remove();
            map.addCircle(provider.onCreateCircleOptions().center(point).radius(100)).remove();
            fixture.onPause();
        } finally { fixture.onDestroy(); }
        requireOffline();
        report.putString("delivery36","two account preferences, scoped reminder, offline map lifecycle and projection");
    }

    private void checkSettings35() throws Exception {
        requireOffline();
        SharedPreferences p = settings();
        LinearLayout form = page(0, OWNER, "BACKUP");
        for (String id : new String[]{"back-options","back-recent"}) check(form.findViewWithTag(id).isClickable(),id);
        View group = form.findViewWithTag("back-auto");
        check(!group.isSelected() && group.performClick() && group.isSelected()
                && group.performClick() && !group.isSelected(), "fold and reopen");
        check(page(0, OWNER, "GHOST").findViewWithTag("ghost-info").performClick(), "privacy details");
        EditText search = page(0, OWNER, "HOME").findViewWithTag("section-search");
        search.setText("канвертр валют");
        check(((ViewGroup)search.getRootView()).findViewWithTag("v3-hit-MESSAGES")!=null, "two edits");
        search.setText("");
        Map<String,?> prior = p.getAll();
        String[] keys = {"v3Lite","v3HighRefresh","v30Work.color.1987","v30Work.tints.1987",
                "streamerMode","hiddenUsersEntriesV1","fullHiddenUsersEntriesV1","hiddenUsersEnabled","fullHiddenUsersEnabled"};
        try {
            p.edit().putBoolean("v3Lite",true).putBoolean("v3HighRefresh",true)
                    .putInt("v30Work.color.1987",1).putInt("v30Work.tints.1987",0x32).apply();
            TextView conflicts = page(0, OWNER, "PERFORMANCE").findViewWithTag("check-options");
            check(conflicts != null && conflicts.isClickable() && conflicts.getText().toString().endsWith("1"), "power conflict");
            int local = org.telegram.ventrygram.VentryChatActions.theme(0,1987L);
            check(local == 0x321 && org.telegram.ventrygram.VentryChatActions.theme(1,1987L) == 0, "local tones");
            for (boolean night : new boolean[]{true,false}) {
                int a = org.telegram.ventrygram.VentryChatActions.paint(local,Theme.key_chat_inBubble,0xff121212,night);
                int b = org.telegram.ventrygram.VentryChatActions.paint(local,Theme.key_chat_outBubble,0xff121212,night);
                check(a!=b && a!=org.telegram.ventrygram.VentryChatActions.paint(1,Theme.key_chat_inBubble,0xff121212,night),
                        "independent chat tones");
            }
            // Worst-case dark selection in the Graphite palette, with teal bubbles.
            int selected = org.telegram.ventrygram.VentryChatActions.paint(0x551,Theme.key_chat_inBubbleSelected,-1,true);
            for (int key : new int[]{Theme.key_chat_messageTextIn,Theme.key_chat_inTimeText,Theme.key_chat_messageLinkIn}) {
                int foreground = org.telegram.ventrygram.VentryChatActions.paint(0x551,key,-1,true);
                check((android.graphics.Color.luminance(foreground) + .05)
                        / (android.graphics.Color.luminance(selected) + .05) >= 4.5, "selected chat contrast");
            }
            Method checkCopy = Port120.class.getDeclaredMethod("copyAllowed", Context.class,int.class,long.class,long.class);
            checkCopy.setAccessible(true);
            check((boolean)checkCopy.invoke(null,context,0,-998L,1987L), "unmasked peer");
            p.edit().putBoolean("hiddenUsersEnabled",true).putBoolean("fullHiddenUsersEnabled",true)
                    .putString("hiddenUsersEntriesV1","1987\t1700000000")
                    .putString("fullHiddenUsersEntriesV1","1988\t1700000000").apply();
            check(!(boolean)checkCopy.invoke(null,context,0,-998L,1987L)
                    && !(boolean)checkCopy.invoke(null,context,0,-998L,1988L), "reject stale notification copy");
            p.edit().putBoolean("streamerMode",true).apply();
            check(VentrySettings.maskAccount(context,0,1) && VentrySettings.maskAccount(context,1,0)
                    && !(boolean)checkCopy.invoke(null,context,1,-998L,2001L)
                    && org.telegram.ventrygram.VentryChatActions.theme(0,1987L)==0, "streamer switches");
        } finally {
            SharedPreferences.Editor restore=p.edit();
            for(String key:keys) {
                Object v=prior.get(key);
                if(v==null)restore.remove(key);
                else if(v instanceof Boolean b)restore.putBoolean(key,b);
                else if(v instanceof Integer i)restore.putInt(key,i);
                else restore.putString(key,(String)v);
            }
            restore.apply();
        }
        check(!VentrySettings.maskAccount(context,0,1) && !VentrySettings.maskAccount(context,1,0), "unmask on return");
        report.putString("settings35","folds, typo, profile conflict, local bubble colors, two mask lists, streamer and stale copy");
    }

    private void checkSettings34() throws Exception {
        SharedPreferences p = settings();
        check(!p.contains("pinnedSettingsSections") && !p.contains("currencyConverterTargets")
                && !p.contains("spamKeywords") && !p.contains("v21Shortcuts"), "empty test settings");
        try {
            checkRebuiltSettings(p);
            String pins = "STUDIO,DESIGN,APPEARANCE,CLEAN";
            p.edit().putString("pinnedSettingsSections", pins).putString("v21Shortcuts","ACTIONS,CONTROL,WORKSPACE,DESIGN").apply();
            LinearLayout old = page(0, OWNER, "HOME");
            check(categories(old).size() == 23 && old.findViewWithTag("shortcut-ACTIONS") != null
                    && old.findViewWithTag("shortcut-WORKSPACE") != null && pins.equals(p.getString("pinnedSettingsSections", "")),
                    "historic pins and buttons preserved");
            check(categories(old).get(1).performLongClick() && categories(old).size() == 22, "remove legacy pin");
            check(page(0, OWNER, "DESIGN").findViewWithTag("studio-show-theme").isSelected(), "legacy style opens theme");
            check(page(0, OWNER, "APPEARANCE").findViewWithTag("studio-show-list").isSelected(), "appearance opens list");
            for (String[] pair : new String[][]{{"GHOST","PROFILES"},{"MENU","CONTEXT"},{"FEEDS","RECENT"},
                    {"PERFORMANCE","DIAGNOSTICS"},{"NOTICES","FOCUS"}}) {
                ScrollView scroll = settingsView(0, OWNER, pair[0], true, false);
                View to = scroll.findViewWithTag("section-tab-" + pair[1]);
                check(to.performClick() && scroll.findViewWithTag("section-tab-" + pair[1]).isSelected(), "switch " + pair[1]);
                check(scroll.findViewWithTag("section-tab-" + pair[0]).performClick()
                        && scroll.findViewWithTag("section-tab-" + pair[0]).isSelected(), "return " + pair[0]);
            }
            LinearLayout msg = page(0, OWNER, "MESSAGES");
            EditText codes = msg.findViewWithTag("currency-draft"), rules = msg.findViewWithTag("spam-draft");
            check(msg.findViewWithTag("section-tab-messages-2").performClick() && rules.getVisibility() == View.VISIBLE, "spam pane");
            char[] chars = new char[257];
            Arrays.fill(chars, 'z');
            rules.setText(new String(chars));
            check(msg.findViewWithTag("section-tab-messages-1").performClick() && codes.getVisibility() == View.VISIBLE, "currency pane");
            codes.setText("USD,EUR");
            msg.findViewWithTag("save-currencies").performClick();
            check("USD,EUR".equals(p.getString("currencyConverterTargets", "")) && !p.contains("spamKeywords")
                    && rules.length() == 257, "currency save independent of invalid rules");
            codes.setText("!");
            msg.findViewWithTag("section-tab-messages-2").performClick();
            rules.setText("test*");
            msg.findViewWithTag("save-spam").performClick();
            check("test*".equals(p.getString("spamKeywords", "")) && "!".contentEquals(codes.getText())
                    && "USD,EUR".equals(p.getString("currencyConverterTargets", "")), "independent rule save");
            report.putString("settings34", "5 tab pairs, legacy pins, buttons and independent saves");
        } finally {
            p.edit().remove("pinnedSettingsSections").remove("v21Shortcuts").remove("currencyConverterTargets").remove("spamKeywords").apply();
        }
    }

    // Simulate the teardown/rebuild used after Telegram passcode unlock. No device lock or real account.
    private void checkRebuiltSettings(SharedPreferences p) throws Exception {
        VentrySettingsActivity home = new VentrySettingsActivity(0, OWNER, null);
        ScrollView root = createSettingsView(home,"HOME");
        ((EditText) root.findViewWithTag("section-search")).setText("курсы");
        home.clearViews();
        root = createSettingsView(home,"HOME");
        check("курсы".contentEquals(((EditText) root.findViewWithTag("section-search")).getText()),
                "Search query after rebuild");
        VentrySettingsActivity legacy = VentrySettingsActivity.forSection(0, OWNER, null, "LEGACY_HIDDEN_DIALOGS");
        ScrollView filter = createSettingsView(legacy,"LEGACY_HIDDEN_DIALOGS");
        boolean stored = p.getBoolean("hideDialogsInSearch",false);
        filter.findViewWithTag("hideDialogsInSearch").performClick();
        ((EditText)filter.findViewWithTag("dialog-ids-draft")).setText("-112");
        legacy.clearViews();
        filter = createSettingsView(legacy,"LEGACY_HIDDEN_DIALOGS");
        check(((CheckBox)filter.findViewWithTag("hideDialogsInSearch")).isChecked()!=stored &&
                "-112".contentEquals(((EditText)filter.findViewWithTag("dialog-ids-draft")).getText())
                && p.getBoolean("hideDialogsInSearch",false)==stored, "Legacy filter draft after rebuild");
        VentrySettingsActivity messages = VentrySettingsActivity.forSection(0, OWNER, null, "MESSAGES");
        ScrollView first = createSettingsView(messages, "MESSAGES");
        ((EditText) first.findViewWithTag("currency-draft")).setText("EUR,USD");
        first.findViewWithTag("section-tab-messages-2").performClick();
        ((EditText) first.findViewWithTag("spam-draft")).setText("draft-only*");
        messages.clearViews();
        messages.clearViews();
        ScrollView next = createSettingsView(messages, "MESSAGES");
        EditText rules = next.findViewWithTag("spam-draft");
        EditText codes = next.findViewWithTag("currency-draft");
        check(next.findViewWithTag("section-tab-messages-2").isSelected() &&
                "draft-only*".contentEquals(rules.getText()) && "EUR,USD".contentEquals(codes.getText())
                && !rules.isSaveEnabled() && !codes.isSaveEnabled() && !p.contains("currencyConverterTargets")
                && !p.contains("spamKeywords"), "view rebuild must retain both drafts in memory");
        for (int slot = 0; slot < 2; slot++) {
            LinearLayout other = page(slot, OWNER + slot, "MESSAGES");
            check(!"draft-only*".contentEquals(((EditText) other.findViewWithTag("spam-draft")).getText())
                    && !"EUR,USD".contentEquals(((EditText) other.findViewWithTag("currency-draft")).getText()),
                    "draft escaped its fragment or account");
        }
        VentrySettingsActivity studio = VentrySettingsActivity.forSection(0, OWNER, null, "STUDIO");
        ScrollView preview = createSettingsView(studio, "STUDIO");
        String preset = preview.findViewWithTag("studio-preset-1").isSelected() ? "studio-preset-2" : "studio-preset-1";
        preview.findViewWithTag("studio-show-theme").performClick();
        preview.findViewWithTag(preset).performClick();
        studio.clearViews();
        preview = createSettingsView(studio, "STUDIO");
        check(preview.findViewWithTag("studio-show-theme").isSelected() && preview.findViewWithTag(preset).isSelected()
                && preview.findViewWithTag("studio-reset").isEnabled(), "Studio draft and scene after rebuild");
        preview.findViewWithTag("studio-reset").performClick();
        check(!preview.findViewWithTag(preset).isSelected() && !preview.findViewWithTag("studio-reset").isEnabled(),
                "Studio revert returns to the saved theme");
        Field jump = VentrySettingsActivity.class.getDeclaredField("jumpTag");
        jump.setAccessible(true);
        for (String tag : new String[]{"menuHide23", "hideMenuReport"}) {
            VentrySettingsActivity menu = VentrySettingsActivity.forSection(0, OWNER, null, "CONTEXT");
            jump.set(menu, tag);
            ScrollView form = createSettingsView(menu, "CONTEXT");
            CheckBox message = form.findViewWithTag("menuHide23"), chat = form.findViewWithTag("hideMenuReport");
            check(message.getVisibility() == ("menuHide23".equals(tag) ? View.VISIBLE : View.GONE)
                    && chat.getVisibility() == ("hideMenuReport".equals(tag) ? View.VISIBLE : View.GONE)
                    && !message.getContentDescription().equals(chat.getContentDescription()), "report setting target " + tag);
        }
    }

    // Traverse the real fragment views, including collapsed action groups and non-default tabs.
    // These are preference round trips. Downstream server actions are intentionally separate.
    private CheckBox revealSwitch(ScrollView screen, String section, String key) {
        CheckBox option = screen.findViewWithTag(key);
        check(option != null, "Missing " + section + "/" + key);
        if (option.getVisibility() != View.VISIBLE && "CONTEXT".equals(section)) {
            LinearLayout parent = (LinearLayout) option.getParent();
            for (int i = parent.indexOfChild(option)-1; i >= 0; i--) {
                View header = parent.getChildAt(i);
                if ("menu-heading".equals(header.getTag())) {
                    if (!header.isSelected()) header.performClick();
                    break;
                }
            }
        }
        if ("MESSAGES".equals(section)) {
            int tab = key.equals("currencyConverter") ? 1 :
                    (key.equals("spamFilterEnabled") || key.equals("filterSpamInSearch")) ? 2 : 0;
            screen.findViewWithTag("section-tab-messages-" + tab).performClick();
        }
        if (key.equals("v3ProfileStyle")) screen.findViewWithTag("studio-show-profile").performClick();
        check(option.getVisibility() == View.VISIBLE && option.isEnabled() && option.isClickable(),
                "Unreachable switch " + key);
        return option;
    }

    private void roundTrip(String section, String keys) throws Exception {
        SharedPreferences p = settings();
        var original = p.getAll();
        SharedPreferences other = context.getSharedPreferences("makugram_user_" + OTHER, Context.MODE_PRIVATE);
        var second = other.getAll();
        var before = new java.util.LinkedHashMap<String, Boolean>();
        ScrollView first = settingsView(0, OWNER, section, true, false);
        for (String key : keys.split(" ")) {
            CheckBox item = revealSwitch(first, section, key);
            boolean initial = item.isChecked();
            before.put(key, initial);
            item.performClick();
            check(p.getBoolean(key, initial) != initial, "Not written " + key);
            check(java.util.Objects.equals(second.get(key),other.getAll().get(key)), "Cross-account " + key);
        }
        ScrollView reopened = settingsView(0, OWNER, section, true, false);
        for (var entry : before.entrySet()) {
            String key = entry.getKey();
            boolean initial = entry.getValue();
            CheckBox item = revealSwitch(reopened, section, key);
            check(item.isChecked() != initial, "Not restored " + key);
            item.performClick();
            check(p.getBoolean(key, !initial) == initial, "Not reverted " + key);
        }
        ScrollView last = settingsView(0, OWNER, section, true, false);
        SharedPreferences.Editor restore = p.edit();
        for (var entry : before.entrySet()) {
            String key = entry.getKey();
            CheckBox box = last.findViewWithTag(key);
            check(box != null && box.isChecked() == entry.getValue(), "Reopen after reset " + key);
            if (!original.containsKey(key)) restore.remove(key);
        }
        restore.apply();
        report.putString("roundTrip_" + section, String.join(",", before.keySet()));
    }

    private void repeatSettings() throws Exception {
        requireOffline();
        roundTrip("MESSAGES",
                "replyPrivatelyEnabled showUnreadFilterButton forwardWithoutAuthor increaseMessageSelectLimit " +
                "showExactTime quickMassDeleteMyMessages currencyConverter spamFilterEnabled filterSpamInSearch");
        roundTrip("MODERATION",
                "showAdminLogButtonInTopBar showNewbieBadge newbieIdEstimate quickBanInRequests massBanSelectedMessages " +
                "massJoinRequests searchUserMessagesInChat");
        roundTrip("PRIVACY",
                "hideMessagesFromBlocked hidePhoneNumberInSettings");
        roundTrip("PROFILE",
                "estimateRegistration showChannelForwards showProfileDetails disableStories " +
                "autoRefreshChannelSubscribers");
        roundTrip("MEDIA",
                "alwaysZoomMediaToScreen showMediaResolution videoVolumeWheel fullscreenMediaSelection " +
                "expandMediaSendDialog sendMediaHighQuality");
        roundTrip("CONTEXT",
                "menuHide8 menuHide3 menuHide2 menuHide19012 menuHide12 menuHide1 menuHide13 menuHide14 menuHide4 " +
                "menuHide7 menuHide10 menuHide6 menuHide19013 menuHide19014 menuHide19122 menuHide19123 menuHide22 " +
                "menuHide23 menuHide27 menuHide32 hideSelectionCopy hideSelectionShare hideSelectionDelete " +
                "hideSelectionSave hideSelectionStar hideSelectionEdit hideMenuSearch hideMenuReport hideMenuClear " +
                "hideMenuDelete hideMenuBoost hideMenuDirect hideMenuStories hideMenuTodo hideMenuRead hideMenuFolder " +
                "hideMenuBlock hideMenuListClear format_undo format_redo format_cut format_copy format_paste " +
                "format_delete format_selectAll promoteFormattingMenu format_quote format_spoiler format_bold " +
                "format_italic format_strike format_mono format_underline format_link format_date format_regular");
        roundTrip("NOTICES",
                "muteButton copyButton hideReplyButton");
        roundTrip("RECENT",
                "recentReadPostsEnabled");
        roundTrip("DESIGN",
                "v3Amoled v3Glass v3Motion v3Haptics");
        roundTrip("STUDIO",
                "v3ChatStyle v21UnreadMark disableNewsFeed disableReactionNotifications disableReactionAnimations " +
                "v3CleanStories v3CleanCompose v3CleanArchive v3CleanSearch v3ProfileStyle");
        roundTrip("ABOUT",
                "autoUpdate v20Beta");
        roundTrip("PERFORMANCE",
                "v3Lite v3AutoPower v3HighRefresh");
        requireOffline();
    }

    private void checkSwitches(String page, String... keys) throws Exception {
        LinearLayout form = page(0, OWNER, page);
        for (String key : keys) {
            CheckBox option = form.findViewWithTag(key);
            check(option != null && !option.isChecked(), "fresh switch " + key);
            option.performClick();
            check(option.isChecked() && Port120.flag(0, key, false) && !Port120.flag(1, key, false),
                    "switch account isolation " + key);
            CheckBox reopened = page(0, OWNER, page).findViewWithTag(key);
            check(reopened.isChecked(), "switch persisted " + key);
            reopened.performClick();
            check(!Port120.flag(0, key, true), "switch off " + key);
        }
    }

    private void checkProfiles() throws Exception {
        requireOffline();
        check(!VentryProfiles.apply(0, OTHER, "private") && !VentryProfiles.apply(1, OTHER, "streamer")
                && !VentryProfiles.timer(0, OTHER, 15) && !VentryProfiles.timer(0, OWNER, 1), "owner and duration");
        ghost(0).get(1).performClick();
        verify(ghost(0), 0, 1);
        check(VentryProfiles.apply(0, OWNER, "private"), "apply private");
        verify(ghost(0), 0, 15);
        check(!VentrySettings.streamerMode(context, OWNER), "private alone");
        check(VentryProfiles.apply(0, OWNER, "streamer") && VentrySettings.streamerMode(context, OWNER)
                && !VentrySettings.streamerMode(context, OTHER), "streamer isolated");
        verify(ghost(0), 0, 15);
        verify(ghost(1), 1, 0);
        check(VentryProfiles.apply(0, OWNER, "normal") && !VentrySettings.streamerMode(context, OWNER), "normal");
        verify(ghost(0), 0, 1);
        check(VentryProfiles.timer(0, OWNER, 15) && VentryProfiles.deadline(0, OWNER) > System.currentTimeMillis(),
                "15 minute timer");
        verify(ghost(0), 0, 15);
        check(VentryProfiles.timer(0, OWNER, 0) && VentryProfiles.deadline(0, OWNER) == 0, "cancel timer");
        verify(ghost(0), 0, 15);
        ghost(0).get(0).performClick();
        ghost(0).get(1).performClick();
        verify(ghost(0), 0, 1);
        check(VentryProfiles.timer(0, OWNER, 30) && VentryProfiles.timer(0, OWNER, 60), "extend timer");
        capturePage(captures(), "PROFILES", "-timed");
        // Simulate reopening after the saved deadline without changing the device clock.
        settings().edit().putLong("v3GhostUntil", System.currentTimeMillis() - 1000).apply();
        VentrySettings.streamerMode(context, OWNER);
    }

    private void checkBackup(SharedPreferences prefs) throws Exception {
        Map<String, ?> before = prefs.getAll();
        java.util.HashMap<String,Object> fixture = new java.util.HashMap<>(before);
        fixture.put("v3Accent", 3);
        fixture.put("v21Shortcuts", "VAULT,ACTIONS,STUDIO,GHOST");
        fixture.put("pinnedSettingsSections", "STUDIO,VAULT,INSIGHTS,FOCUS");
        fixture.put("studioPreset", 2);
        fixture.put("studioRadius", 18);
        fixture.put("studioOpacity", 88);
        fixture.put("studioAvatar", 52);
        fixture.put("studioMotion", 100);
        fixture.put("studioGlassMode", 1);
        fixture.put("v33MenuPriority", 5);
        fixture.put("v30DownloadWifi", true);
        fixture.put("v30Snapshot5", "private");
        fixture.put("hiddenUsersEntriesV1", "fixture");
        fixture.put("streamerMode", true);
        fixture.put("ghostMode", true);
        fixture.put("v3GhostUntil", 1L);
        byte[] bytes = VentryBackupData.encode(fixture);
        File file = File.createTempFile("settings", ".vgb", context.getCacheDir());
        try {
            try (FileOutputStream stream = new FileOutputStream(file)) { stream.write(bytes); }
            try (FileInputStream stream = new FileInputStream(file)) {
                Map<String,Object> copy = VentryBackupData.decode(stream);
                check(Boolean.TRUE.equals(copy.get("v3Amoled")) && Integer.valueOf(3).equals(copy.get("v3Accent")),
                        "export round trip");
                check(fixture.get("v21Shortcuts").equals(copy.get("v21Shortcuts"))
                        && fixture.get("pinnedSettingsSections").equals(copy.get("pinnedSettingsSections"))
                        && fixture.get("studioPreset").equals(copy.get("studioPreset")), "themed backup");
                for (String key : new String[]{"hiddenUsersEntriesV1", "streamerMode", "ghostMode", "v3GhostUntil"})
                    check(!copy.containsKey(key), "private key in export");
                check(Integer.valueOf(1).equals(copy.get("studioGlassMode"))
                        && Integer.valueOf(5).equals(copy.get("v33MenuPriority"))
                        && Boolean.TRUE.equals(copy.get("v30DownloadWifi")) && !copy.containsKey("v30Snapshot5"),
                        "3.3 portable settings");
                check(Arrays.equals(bytes, VentryBackupData.encode(copy)), "stable settings export");
            }
        } finally {
            check(file.delete(), "remove temporary backup fixture");
        }
        bytes[bytes.length / 2] ^= 1;
        try {
            VentryBackupData.decode(new ByteArrayInputStream(bytes));
            throw new AssertionError("corrupt backup accepted");
        } catch (IOException expected) {
            check(before.equals(prefs.getAll()), "export mutated preferences");
        }
        report.putString("backup", "local file round trip, exclusions, corrupt input, preferences unchanged");
    }

    private void checkState(String value) throws Exception {
        ScrollView root = settingsView(0, OWNER, "HOME", true, false);
        TextView ghost = root.findViewWithTag("ghost-state");
        TextView streamer = root.findViewWithTag("streamer-state");
        check(value.contentEquals(ghost.getText()), "ghost state " + value);
        check("Выкл.".contentEquals(streamer.getText()), "streamer independent");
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
        settings().edit().putStringSet("v32GhostRead", java.util.Collections.singleton(Long.toString(OTHER))).apply();
        try {
            checkState("Частично");
            check(org.telegram.ventrygram.VentryGhostPeers.read(0, OTHER)
                    && !org.telegram.ventrygram.VentryGhostPeers.read(1, OTHER), "per-chat account isolation");
        } finally {
            settings().edit().remove("v32GhostRead").apply();
        }
        checkState("Выкл.");
        ArrayList<CheckBox> boxes = ghost(0);
        verify(boxes, 0, 0);
        boxes.get(0).performClick();
        verify(boxes, 0, 15);
        checkState("Вкл.");
        check("android.widget.Switch".contentEquals(boxes.get(0).getAccessibilityClassName()), "accessible switch");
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
        check(VentrySettings.hideTypingStatus(context, OWNER), "typing only");
        checkState("Частично");
        MessagesController mc = MessagesController.getInstance(0);
        check(!mc.sendTyping(OTHER + 2, 0, 0, 0) && mc.sendTyping(OTHER + 2, 0, 1, 0), "typing vs recording");
        check(!VentrySettings.hideTypingStatus(context, OTHER), "typing isolated");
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
            check(VentrySettings.hideTypingStatus(context, OWNER) && boxes.get(5).isChecked()
                    && ghost(0).get(5).isChecked(), "typing lost after " + name);
            report.putString("typingRetainedAfter_" + name, "true");
        }
        boxes.get(5).performClick();
        boxes.get(0).performClick();
        boxes.get(0).performClick();
        check(!ghost(0).get(5).isChecked() && !VentrySettings.hideTypingStatus(context, OWNER), "typing off retained");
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
        TLGen_PeerStories_peerStories stories = new TLGen_PeerStories_peerStories();
        stories.peer = new TLGen_Peer_peerUser();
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

    // Test only the native outline geometry. Never enable the camera or change server/entitlement flags.
    private void checkShapes() {
        int[] shapes = {RoundVideoShapes.CIRCLE, RoundVideoShapes.HEART,
                RoundVideoShapes.HEXAGON, RoundVideoShapes.SQUIRCLE};
        for (int i = 0; i < shapes.length; i++) {
            float[] profile = RoundVideoShapes.profile(shapes[i]);
            for (int j = 0; j < i; j++) {
                check(!Arrays.equals(profile, RoundVideoShapes.profile(shapes[j])), "duplicate shape " + i);
            }
            Path outline = new Path();
            RoundVideoShapes.outline(outline, profile, 64, 64, 64);
            PathMeasure measure = new PathMeasure(outline, false);
            check(measure.isClosed() && measure.getLength() > 0, "empty shape " + i);
        }
        report.putString("shapes", "4 distinct closed contours, local geometry only");
    }

    // Eight synthetic black H.264 frames, no audio. Reproduce the gzip+base64 fixture with:
    // ffmpeg -f lavfi -i color=black:s=1920x1080:r=2:d=4 -vcodec libx264 -bf 0 -threads 1
    //   -bsf:v filter_units=remove_types=6 -fflags +bitexact -flags:v +bitexact -an clip.mp4
    // gzip -n -9c clip.mp4 | base64
    private static final String CLIP =
            "H4sIAAAAAAACA2NgYFBIK6ksyCzOz2VgYGIA0UBslFiWbJhbYGLIwMDAkVaUmsrAwHwwNyWxhIGBcXlqRwtr/b/vJ98fWPb6" +
            "9r2t+yef9/ijs93ukJZ9XrTwlldApciIMTz7jvN0wcPtv/hhYnUNDAyiExgY2DkYGFh0gELMASBCBUR0gIgfQPETQJszGBgE" +
            "BBgYJBYwMFijGTuK8CNGRmDUuTjOshYI///v2tIAcg0yA4Y9g7vjLH+OlFOJwGinxKiFQKM8HGcVVTifnHKgaT/FzgKaNQli" +
            "1vx/13o2kGtWriPErE1UNOsStcwCBv0niFnx/7ZqNZBpFuNqIKmRm59fBjQyJ7csI4UBBTC/YGDgX8AATDOMyMKMqKrQ+Q4M" +
            "eAETEJWXFCVmA9kxJdlgO5kxTeNfgKGTCHvZgUHBYgHmqqSmlBQDaZnUnOIShA6ouWC9jO9zUzITgQyF3BR0vzuA1YQeAXN0" +
            "M1JyimAyZZkpqcgqw4D8fI/EvJScVJAaxlm5mXlpQIZIWS7YUGRnqqRA5GRSilLTkLzBU1qUowBhM0YVlyTlANmHikuKU5DU" +
            "bAKVvjiCAuhxoLc9QKkMpoLHB6heISczqcLIzARbREj8/w8kLYCqnBlTGDT+P2SQTgfSazYxfGDxP90AKnIZOECEQsXBSQ6M" +
            "DGwZrw+fVjrw98cPkG6BgsTiAqhLQFgkqaQIGszssKCSKC4BRwHMxUDTQJ5kEAH6DFkchGWAYsloYhxQ2gQoV4XkcqA4KOmC" +
            "/eoNxD5o2BtiR3I+knkGQGxbmlICim7T3FQwDQKKyFELTA5FiQUFOcjBxJEJTD8A1L6QNxEHAAA=";

    private static void drag(VideoTimelinePlayView timeline, float from, float to) throws Exception {
        Method position = VideoTimelinePlayView.class.getDeclaredMethod("progressToX", float.class);
        position.setAccessible(true);
        long down = SystemClock.uptimeMillis();
        for (int action : new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP}) {
            float x = (float) position.invoke(timeline, action == MotionEvent.ACTION_DOWN ? from : to);
            MotionEvent event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, 60f, 0);
            try {
                check(timeline.onTouchEvent(event), "trim gesture " + action);
            } finally {
                event.recycle();
            }
        }
    }

    private static void checkFrames(File clip, int expected) throws Exception {
        MediaExtractor extractor = new MediaExtractor();
        try {
            extractor.setDataSource(clip.getPath());
            check(extractor.getTrackCount() == 1, "clip tracks");
            extractor.selectTrack(0);
            int count = 0;
            while (extractor.getSampleTime() >= 0) {
                check(++count <= expected, "extra frame");
                if (!extractor.advance()) break;
            }
            check(count == expected, "clip frames " + count);
        } finally {
            extractor.release();
        }
    }

    private void checkEditor() throws Throwable {
        requireOffline();
        File input = File.createTempFile("source-", ".mp4", context.getCacheDir());
        File output = File.createTempFile("trim-", ".mp4", context.getCacheDir());
        try {
            try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(Base64.decode(CLIP, Base64.DEFAULT)));
                 FileOutputStream out = new FileOutputStream(input)) {
                in.transferTo(out);
            }
            checkFrames(input, 8);
            // Use the VentryGram quality overload, without posting any send request.
            Method preset = Class.forName("org.telegram.messenger.SendMessagesHelper")
                    .getDeclaredMethod("createCompressionSettings", String.class, long.class, boolean.class);
            preset.setAccessible(true);
            VideoEditedInfo info = (VideoEditedInfo) preset.invoke(null, input.getPath(), 0L, true);
            check(info != null && info.originalWidth == 1920 && info.originalHeight == 1080, "source dimensions");
            check(info.resultWidth == 1280 && info.resultHeight == 720 && info.estimatedSize > 0, "HD preset");
            runOnMainSync(() -> {
                try {
                    checkTimeline(input, info);
                } catch (Throwable error) {
                    failure = error;
                }
            });
            if (failure != null) throw failure;
            VideoEditedInfo saved = new VideoEditedInfo();
            check(saved.parseString(info.getString()) && saved.startTime == 1_000_000L && saved.endTime == 3_000_000L
                    && saved.resultWidth == 1280 && saved.resultHeight == 720, "saved edit parameters");
            // Exercise the real end-trim/remux path at original resolution. No hardware encoder is required.
            long cut = saved.endTime - saved.startTime;
            MediaCodecVideoConvertor.ConvertVideoParams trim = MediaCodecVideoConvertor.ConvertVideoParams.of(
                    input.getPath(), output, 0L, 0, false, 1920, 1080, 1920, 1080,
                    2, info.bitrate, info.bitrate, -1L, cut, -1L, false, cut, null, new VideoEditedInfo());
            check(!new MediaCodecVideoConvertor().convertVideo(trim), "trim export");
            checkFrames(output, 4);
            report.putString("editor", "timeline 1-3s, HD preset 1280x720, original-size end trim 8 to 4 frames");
        } finally {
            input.delete();
            output.delete();
        }
    }

    private void checkTimeline(File input, VideoEditedInfo info) throws Exception {
        VideoTimelinePlayView timeline = new VideoTimelinePlayView(context);
        new FrameLayout(context).addView(timeline);
        try {
            timeline.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(120, View.MeasureSpec.EXACTLY));
            timeline.layout(0, 0, 1080, 120);
            timeline.setVideoPath(input.getPath(), 0L, 0f, 1f, 0L);
            check(timeline.getLength() == 4000, "timeline length " + timeline.getLength());
            drag(timeline, 0f, 0.25f);
            drag(timeline, 1f, 0.75f);
            info.startTime = Math.round(timeline.getLength() * timeline.getLeftProgress()) * 1000L;
            info.endTime = Math.round(timeline.getLength() * timeline.getRightProgress()) * 1000L;
        } finally {
            timeline.destroy();
        }
    }
}
