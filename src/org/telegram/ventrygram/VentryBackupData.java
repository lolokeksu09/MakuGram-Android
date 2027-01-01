// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.ventrygram;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.zip.CRC32;

/** Versioned, portable UI preferences only. No raw preference names or values from unrelated entries. */
public final class VentryBackupData {
    private static final String MAGIC = "VentryGram-settings/1\n";
    private static final String PINS = "pinnedSettingsSections";
    private static final String ACCENT = "v3Accent";
    private static final String[] STUDIO = {"studioPreset", "studioRadius", "studioOpacity", "studioAvatar", "studioMotion"};
    private static final int[] LOW = {1, 4, 55, 40, 0}, HIGH = {5, 28, 100, 56, 150};
    private static final String[] EXTRAS = {"studioHex", "studioShape", "studioTabs", "studioTight",
            "studioInBubble", "studioOutBubble", "studioSpacing", "studioProfileMini", "studioClock",
            "studioInTint", "studioOutTint", "studioNavTint", "studioPreviewSize", "studioRowGap",
            "studioNavOrder", "studioNavIcons", "studioGlassMode"};
    private static final int[] MAX_EXTRA = {0xffffff, 2, 2, 1, 17, 17, 6, 1, 2, 0xffffff, 0xffffff, 0xffffff, 3, 4, 24, 1, 2};
    private static final List<String> GESTURES = Arrays.asList("v30Swipe", "v30Tap", "v30Work.hold");
    private static final String FIRST = "v33MenuPriority";
    private static final int LIMIT = 16384;
    private static final Set<String> FLAGS = new TreeSet<>(Arrays.asList(
            "v3Amoled", "v3Glass", "v3Motion", "v3Haptics", "v3ChatStyle", "v3ProfileStyle", "v21UnreadMark",
            "v3CleanStories", "v3CleanCompose", "v3CleanArchive", "v3CleanSearch",
            "v3Lite", "v3AutoPower", "v3HighRefresh", "v30DownloadWifi",
            "compactSettingsSections", "compactChatList", "disableNewsFeed", "disableReactionNotifications",
            "disableReactionAnimations", "showExactTime", "showUnreadFilterButton", "showChannelForwards",
            "alwaysZoomMediaToScreen", "showMediaResolution", "videoVolumeWheel", "fullscreenMediaSelection",
            "expandMediaSendDialog", "sendMediaHighQuality", "increaseMessageSelectLimit",
            "archiveShortcut", "nativeCalls", "nativeContacts", "nativeNewGroup", "nativeNight", "nativeSaved",
            "nativeWallet", "newChannel", "panelAddAccount", "panelProfile", "panelProxy", "panelSettings",
            "quickSwitch", "ghostShortcut", "streamerShortcut", "gridDivider", "gridTyping",
            "showAdminLogButtonInTopBar", "hideMenuBlock", "hideMenuBoost", "hideMenuClear", "hideMenuDelete",
            "hideMenuDirect", "hideMenuFolder", "hideMenuListClear", "hideMenuRead", "hideMenuReport",
            "hideMenuSearch", "hideMenuStories", "hideMenuTodo", "hideSelectionCopy", "hideSelectionDelete",
            "hideSelectionEdit", "hideSelectionSave", "hideSelectionShare", "hideSelectionStar",
            "format_bold", "format_copy", "format_cut", "format_date", "format_delete", "format_italic",
            "format_link", "format_mono", "format_paste", "format_quote", "format_redo", "format_regular",
            "format_selectAll", "format_spoiler", "format_strike", "format_underline", "format_undo",
            "promoteFormattingMenu", "menuHide1", "menuHide2", "menuHide3", "menuHide4", "menuHide6",
            "menuHide7", "menuHide8", "menuHide10", "menuHide12", "menuHide13", "menuHide14", "menuHide22",
            "menuHide23", "menuHide27", "menuHide32", "menuHide19012", "menuHide19013", "menuHide19014",
            "menuHide19122", "menuHide19123"));
    private static final Set<String> SECTIONS = new HashSet<>(Arrays.asList(
            "MESSAGES", "PRIVACY", "MODERATION", "PROFILE", "HIDDEN_DIALOGS", "APPEARANCE", "MEDIA",
            "GHOST", "STREAMER", "ABOUT", "LIVE", "FAVORITES", "SIDE", "CONTEXT", "RECENT", "NOTICES",
            "TOOLS", "PROFILES", "DESIGN", "CLEAN", "BACKUP", "DOWNLOADS", "DIAGNOSTICS", "PERFORMANCE", "UPDATES",
            "CONTROL", "STUDIO", "FOCUS", "VAULT", "INSIGHTS", "WORKSPACE", "SUPPORT", "MENU", "TRANSLATE", "FEEDS", "FIND"));

    private VentryBackupData() {}

    private static boolean validPins(String value) {
        if (value.isEmpty() || value.length() > 80) return false;
        String[] parts = value.split(",", -1);
        Set<String> distinct = new HashSet<>();
        if (parts.length > 4) return false;
        for (String part : parts) if (!SECTIONS.contains(part) || !distinct.add(part)) return false;
        return true;
    }

    static boolean portable(String key) {
        if (key == null) return false;
        if (FLAGS.contains(key) || GESTURES.contains(key) || key.equals(FIRST) || key.equals(ACCENT)
                || key.equals(PINS) || key.equals(VentryShortcuts.KEY)) return true;
        for (String name : STUDIO) if (name.equals(key)) return true;
        for (String name : EXTRAS) if (name.equals(key)) return true;
        return false;
    }

    // Import the entire theme or none of it. V1 documents may contain the accent alone.
    private static boolean validTheme(Map<String,?> data) {
        int count = 0;
        for (int i = 0; i < STUDIO.length; i++) {
            if (!data.containsKey(STUDIO[i])) continue;
            if (!(data.get(STUDIO[i]) instanceof Integer value) || value < LOW[i] || value > HIGH[i]) return false;
            count++;
        }
        for (int i = 0; i < EXTRAS.length; i++) {
            if (!data.containsKey(EXTRAS[i])) continue;
            if (count == 0 || !(data.get(EXTRAS[i]) instanceof Integer value)
                    || value < (MAX_EXTRA[i] == 0xffffff ? -1 : 0) || value > MAX_EXTRA[i]) return false;
        }
        return count == 0 || count == STUDIO.length && data.containsKey(ACCENT);
    }

    /** Absent keys remain absent. Import must never reset other settings on the target. */
    static Map<String,Object> snapshot(Map<String,?> source) {
        Map<String,Object> result = new LinkedHashMap<>();
        for (String key : FLAGS) {
            if (!source.containsKey(key)) continue;
            Object value = source.get(key);
            if (!(value instanceof Boolean)) throw new IllegalArgumentException("Invalid flag");
            result.put(key, value);
        }
        for (String key : GESTURES) if (source.containsKey(key)) {
            if (!(source.get(key) instanceof Integer command) || command < 0 || command > 7)
                throw new IllegalArgumentException("Invalid gesture action");
            result.put(key, command);
        }
        if (source.containsKey(FIRST)) {
            if (!(source.get(FIRST) instanceof Integer choice) || choice < 0 || choice > 5)
                throw new IllegalArgumentException("Invalid action priority");
            result.put(FIRST, choice);
        }
        if (source.containsKey(ACCENT)) {
            Object value = source.get(ACCENT);
            if (!(value instanceof Integer i) || i < 0 || i > 4) throw new IllegalArgumentException("Invalid accent");
            result.put(ACCENT, value);
        }
        if (!validTheme(source)) throw new IllegalArgumentException("Invalid Studio theme");
        for (String key : STUDIO) if (source.containsKey(key)) result.put(key, source.get(key));
        for (String key : EXTRAS) if (source.containsKey(key)) result.put(key, source.get(key));
        if (source.containsKey(VentryShortcuts.KEY)) {
            Object value = source.get(VentryShortcuts.KEY);
            if (!(value instanceof String text) || !VentryShortcuts.valid(text)) throw new IllegalArgumentException("Invalid shortcuts");
            result.put(VentryShortcuts.KEY, value);
        }
        if (source.containsKey(PINS)) {
            Object value = source.get(PINS);
            if (!(value instanceof String text) || !validPins(text)) throw new IllegalArgumentException("Invalid pins");
            result.put(PINS, value);
        }
        return result;
    }

    // Fresh-install overrides in DesktopOptions.initialize differ from some old per-key fallbacks.
    // Other portable keys go back to their normal absent/default state.
    static Map<String,Object> defaults() {
        Map<String,Object> values = new LinkedHashMap<>();
        for (String key : new String[]{"sendMediaHighQuality", "archiveShortcut", "quickSwitch", "newChannel",
                "showAdminLogButtonInTopBar"}) values.put(key, true);
        for (String key : new String[]{"increaseMessageSelectLimit", "panelProxy", "nativeWallet", "nativeNight"})
            values.put(key, false);
        return snapshot(values);
    }

    enum Group { STYLE, LAYOUT, MENU, CHAT, MEDIA, SYSTEM }

    // Studio is indivisible: changing only its preset would leave another theme's colours applied.
    static Group group(String key) {
        if (key.startsWith("studio") || key.equals(ACCENT) || key.equals("compactChatList")
                || key.equals("v3Amoled") || key.equals("v3Glass") || key.equals("v3Motion")
                || key.equals("v3Haptics") || key.equals("v3ChatStyle") || key.equals("v3ProfileStyle")
                || key.equals("v21UnreadMark")) return Group.STYLE;
        if (key.equals(PINS) || key.equals(VentryShortcuts.KEY) || key.equals("compactSettingsSections")
                || key.startsWith("v3Clean")) return Group.LAYOUT;
        if (key.equals(FIRST) || key.startsWith("hide") || key.startsWith("format_") || key.startsWith("menuHide")
                || key.startsWith("native") || key.startsWith("panel") || key.endsWith("Shortcut")
                || key.equals("quickSwitch") || key.equals("newChannel") || key.equals("promoteFormattingMenu"))
            return Group.MENU;
        if (key.equals("v3Lite") || key.equals("v3AutoPower") || key.equals("v3HighRefresh")) return Group.SYSTEM;
        if (key.equals("v30DownloadWifi") || key.equals("videoVolumeWheel") || key.equals("sendMediaHighQuality") || key.contains("Media"))
            return Group.MEDIA;
        return Group.CHAT;
    }

    /** Null denotes a return to the default. File imports never remove missing settings. */
    static Map<String,Object> differences(Map<String,?> from, Map<String,?> to, boolean local) {
        Map<String,Object> before = snapshot(from), after = snapshot(to), changes = new LinkedHashMap<>();
        for (Map.Entry<String,Object> entry : after.entrySet()) {
            if (!entry.getValue().equals(before.get(entry.getKey()))) changes.put(entry.getKey(), entry.getValue());
        }
        // An imported palette (including a 2.1 theme) must not be masked by a local custom accent.
        if (!local && after.containsKey(ACCENT) && !after.containsKey("studioHex")
                && before.get("studioHex") instanceof Integer hex && hex >= 0) changes.put("studioHex", -1);
        if (local) for (String key : before.keySet()) if (!after.containsKey(key)) changes.put(key, null);
        return changes;
    }

    /** A single in-memory edit. Both directions cross the allowlist and validate a complete theme. */
    static final class Edit {
        final long owner;
        final Map<String,Object> before, after;

        Edit(long owner, Map<String,?> from, Map<String,?> changes, Set<Group> selected) {
            if (owner <= 0) throw new IllegalArgumentException("Invalid owner");
            this.owner = owner;
            before = Collections.unmodifiableMap(snapshot(from));
            Map<String,Object> merged = new LinkedHashMap<>(before);
            for (Map.Entry<String,?> item : changes.entrySet()) {
                if (!selected.contains(group(item.getKey()))) continue;
                if (item.getValue() == null) merged.remove(item.getKey());
                else merged.put(item.getKey(), item.getValue());
            }
            after = Collections.unmodifiableMap(snapshot(merged));
        }

        Map<String,Object> checkedDelta(long currentOwner, Map<String,?> current, boolean undo) {
            Map<String,Object> expected = undo ? after : before;
            if (owner != currentOwner || !expected.equals(snapshot(current))) return null;
            return differences(expected, undo ? before : after, true);
        }
    }

    // Checks accidental corruption. Restores still require an explicit confirmation.
    private static String footer(String body) {
        CRC32 crc = new CRC32();
        crc.update(body.getBytes(StandardCharsets.US_ASCII));
        return "CRC32=" + Long.toHexString(crc.getValue()) + "\n";
    }

    public static byte[] encode(Map<String,?> source) {
        Map<String,Object> allowed = snapshot(source);
        if (allowed.isEmpty()) throw new IllegalArgumentException("Empty backup");
        StringBuilder text = new StringBuilder(MAGIC);
        for (Map.Entry<String,Object> item : allowed.entrySet()) {
            text.append(item.getKey()).append('=').append(item.getValue()).append('\n');
        }
        return text.append(footer(text.toString())).toString().getBytes(StandardCharsets.US_ASCII);
    }

    public static Map<String,Object> decode(InputStream input) throws IOException {
        if (input == null) throw new IOException("No settings document");
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] buffer = new byte[1024];
        for (int n; (n = input.read(buffer)) != -1; ) {
            if (n <= 0 || bytes.size() + n > LIMIT) throw new IOException("Invalid size");
            bytes.write(buffer,0,n);
        }
        String text = new String(bytes.toByteArray(), StandardCharsets.US_ASCII);
        int end = text.lastIndexOf("CRC32=");
        if (!text.startsWith(MAGIC) || end <= MAGIC.length() || text.charAt(end - 1) != '\n'
                || !text.substring(end).equals(footer(text.substring(0,end)))) throw new IOException("Bad settings file");
        String[] lines = text.substring(MAGIC.length(),end - 1).split("\n",-1);
        if (lines.length > FLAGS.size() + 4 + GESTURES.size() + STUDIO.length + EXTRAS.length) throw new IOException("Too many entries");
        Map<String,Object> result = new LinkedHashMap<>();
        for (String line : lines) {
            int split = line.indexOf('=');
            if (split <= 0) throw new IOException("Malformed entry");
            String key = line.substring(0,split), value = line.substring(split + 1);
            if (result.containsKey(key)) throw new IOException("Duplicate entry");
            if (FLAGS.contains(key) && ("true".equals(value) || "false".equals(value))) {
                result.put(key, Boolean.valueOf(value));
            } else if (FIRST.equals(key) && value.matches("[0-5]")) {
                result.put(key, Integer.parseInt(value));
            } else if (GESTURES.contains(key) && value.matches("[0-7]")) {
                result.put(key, Integer.parseInt(value));
            } else if (ACCENT.equals(key) && value.length() == 1 && value.charAt(0) >= '0' && value.charAt(0) <= '4') {
                result.put(key, value.charAt(0) - '0');
            } else if (Arrays.asList(STUDIO).contains(key) && value.matches("0|[1-9][0-9]{0,2}")) {
                result.put(key, Integer.parseInt(value));
            } else if (Arrays.asList(EXTRAS).contains(key) && value.matches("-1|0|[1-9][0-9]{0,7}")) {
                result.put(key, Integer.parseInt(value));
            } else if (VentryShortcuts.KEY.equals(key) && VentryShortcuts.valid(value)) {
                result.put(key, value);
            } else if (PINS.equals(key) && validPins(value)) {
                result.put(key, value);
            } else {
                throw new IOException("Unknown key or invalid type");
            }
        }
        if (!validTheme(result)) throw new IOException("Invalid Studio theme");
        return Collections.unmodifiableMap(result);
    }
}
