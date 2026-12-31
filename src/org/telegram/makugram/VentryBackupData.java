// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.makugram;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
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
    private static final int LIMIT = 16384;
    private static final Set<String> FLAGS = new TreeSet<>(Arrays.asList(
            "v3Amoled", "v3Glass", "v3Motion", "v3Haptics", "v3ChatStyle", "v3ProfileStyle", "v21UnreadMark",
            "v3CleanStories", "v3CleanCompose", "v3CleanArchive", "v3CleanSearch",
            "v3Lite", "v3AutoPower", "v3HighRefresh",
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
            "CONTROL", "STUDIO", "FOCUS", "VAULT", "INSIGHTS"));

    private VentryBackupData() {}

    private static boolean validPins(String value) {
        if (value.isEmpty() || value.length() > 80) return false;
        String[] parts = value.split(",", -1);
        Set<String> distinct = new HashSet<>();
        if (parts.length > 4) return false;
        for (String part : parts) if (!SECTIONS.contains(part) || !distinct.add(part)) return false;
        return true;
    }

    // Import the entire theme or none of it. V1 documents may contain the accent alone.
    private static boolean validTheme(Map<String,?> data) {
        int count = 0;
        for (int i = 0; i < STUDIO.length; i++) {
            if (!data.containsKey(STUDIO[i])) continue;
            if (!(data.get(STUDIO[i]) instanceof Integer value) || value < LOW[i] || value > HIGH[i]) return false;
            count++;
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
        if (source.containsKey(ACCENT)) {
            Object value = source.get(ACCENT);
            if (!(value instanceof Integer i) || i < 0 || i > 4) throw new IllegalArgumentException("Invalid accent");
            result.put(ACCENT, value);
        }
        if (!validTheme(source)) throw new IllegalArgumentException("Invalid Studio theme");
        for (String key : STUDIO) if (source.containsKey(key)) result.put(key, source.get(key));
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
        if (lines.length > FLAGS.size() + 3 + STUDIO.length) throw new IOException("Too many entries");
        Map<String,Object> result = new LinkedHashMap<>();
        for (String line : lines) {
            int split = line.indexOf('=');
            if (split <= 0) throw new IOException("Malformed entry");
            String key = line.substring(0,split), value = line.substring(split + 1);
            if (result.containsKey(key)) throw new IOException("Duplicate entry");
            if (FLAGS.contains(key) && ("true".equals(value) || "false".equals(value))) {
                result.put(key, Boolean.valueOf(value));
            } else if (ACCENT.equals(key) && value.length() == 1 && value.charAt(0) >= '0' && value.charAt(0) <= '4') {
                result.put(key, value.charAt(0) - '0');
            } else if (Arrays.asList(STUDIO).contains(key) && value.matches("0|[1-9][0-9]{0,2}")) {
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
