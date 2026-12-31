// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.makugram;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.CRC32;

public class VentryBackupDataTest {
    private static void require(boolean value) {
        if (!value) throw new AssertionError();
    }
    private static Map<String,Object> decode(byte[] input) throws IOException {
        return VentryBackupData.decode(new ByteArrayInputStream(input));
    }
    private static void invalid(byte[] input) throws Exception {
        try {
            decode(input);
            throw new AssertionError("Invalid input accepted");
        } catch (IOException expected) {}
    }
    private static byte[] example(String entries) {
        String body = "VentryGram-settings/1\n" + entries;
        CRC32 c = new CRC32();
        c.update(body.getBytes(StandardCharsets.US_ASCII));
        return (body + "CRC32=" + Long.toHexString(c.getValue()) + "\n").getBytes(StandardCharsets.US_ASCII);
    }
    public static void main(String[] args) throws Exception {
        Map<String,Object> expected = Map.of("v3Amoled", true, "v3Accent", 0, "showExactTime", false,
                "pinnedSettingsSections", "MESSAGES,GHOST,DESIGN,PERFORMANCE", "v3HighRefresh", true);
        HashMap<String,Object> values = new HashMap<>(expected);
        for (String key : new String[]{"hiddenDialogIds","streamerMode","ghostMode","ghostHideOnline",
                "hideTypingStatus","quickMassDeleteMyMessages","spamKeywords","api_hash","my_profile",
                "updateSeen","autoUpdate","hidePhoneNumberInSettings","recentReadPostsEnabled","v3FutureFlag"}) {
            values.put(key, "secret");
        }
        byte[] encoded = VentryBackupData.encode(values);
        require(!new String(encoded, StandardCharsets.US_ASCII).contains("secret"));
        require(decode(encoded).equals(expected));
        require(Arrays.equals(encoded, VentryBackupData.encode(expected)));
        require(decode(example("v3Accent=4\nv3Glass=true\n")).equals(Map.of("v3Accent",4,"v3Glass",true)));
        for (String entry : new String[]{"ghostMode=true","streamerMode=false","v3Amoled=1","v3Amoled=True",
                "v3Amoled=true\nv3Amoled=false", "v3Accent=-1","v3Accent=5","v3Accent=00","targetUser=12",
                "pinnedSettingsSections=MESSAGES,MESSAGES","pinnedSettingsSections=HOME",
                "pinnedSettingsSections=MESSAGES,PRIVACY,ABOUT,SIDE,LIVE","pinnedSettingsSections=SIDEX",
                "pinnedSettingsSections=SIDE,", "pinnedSettingsSections=GHOST\nsecret=true",
                "v3Motion=true\u0000","v3Accent= 2","v3Accent=3=1","", "v3Glass=false\r"}) {
            invalid(example(entry + "\n"));
        }
        for (String section : new String[]{"STUDIO","CONTROL","FOCUS","VAULT","INSIGHTS","WORKSPACE","SUPPORT"}) {
            HashMap<String,Object> themed = new HashMap<>(expected);
            themed.put("pinnedSettingsSections", "MESSAGES," + section);
            themed.put("studioPreset",5);
            themed.put("studioRadius",4);
            themed.put("studioOpacity",55);
            themed.put("studioAvatar",56);
            themed.put("studioMotion",0);
            themed.put("v21UnreadMark",false);
            Map<String,Object> all = new HashMap<>(themed);
            all.put("v20Insights",true);
            all.put("v20Time4",10L);
            all.put("v20FocusUntil",1234L);
            all.put("ventryVaultPeers20","private");
            all.put("v30Snapshot1","private");
            all.put("v30SnapshotDate1",99999L);
            all.put("v30PresetTitle1","private");
            all.put("v30AutoBackup",true);
            all.put("v30Hours2","private");
            all.put("v30Views2",522);
            all.put("v30FocusOptions0",31);
            all.put("v30FocusExceptions",java.util.Set.of("private"));
            all.put("v30Time1",123L);
            require(decode(VentryBackupData.encode(all)).equals(themed));
            for (String key : new String[]{"studioPreset","studioRadius","studioOpacity","studioAvatar","studioMotion","v3Accent"}) {
                Map<String,Object> incomplete = new HashMap<>(themed);
                incomplete.remove(key);
                try {
                    VentryBackupData.encode(incomplete);
                    throw new AssertionError("Incomplete Studio bundle exported");
                } catch (IllegalArgumentException correct) {}
            }
        }
        String bundle = "studioPreset=1\nstudioRadius=28\nstudioOpacity=100\nstudioAvatar=40\nstudioMotion=150\nv3Accent=2\n";
        require(decode(example(bundle)).size()==6);
        String extras = "studioHex=16777215\nstudioShape=2\nstudioTabs=2\nstudioTight=1\n" +
                "studioInBubble=17\nstudioOutBubble=17\nstudioSpacing=6\nstudioProfileMini=1\nstudioClock=2\n";
        Map<String,Object> full = decode(example(bundle + extras));
        require(full.size() == 15 && decode(VentryBackupData.encode(full)).equals(full));
        require(decode(example(bundle+"studioHex=-1\n")).get("studioHex").equals(-1));
        for (String field : extras.split("\n")) {
            String[] parts = field.split("=");
            String key = parts[0];
            require(VentryBackupData.group(key)==VentryBackupData.Group.STYLE);
            invalid(example(field+"\n"));
            for (String v : new String[]{"-2", "+0", "00", "true", "1.5", "999999999", ""+(1+Integer.parseInt(parts[1]))}) {
                invalid(example(bundle+key+"="+v+"\n"));
            }
            if (!key.equals("studioHex")) invalid(example(bundle+key+"=-1\n"));
        }
        HashMap<String,Object> current = new HashMap<>(full);
        current.put("showExactTime", true);
        current.put("v3Glass", true);
        current.put("ghostMode", true);
        current.put("v30Snapshot1", "private");
        Map<String,Object> fromFile = Map.of("v3Glass",true, "showExactTime",false, "v3AutoPower",true);
        Map<String,Object> changed = VentryBackupData.differences(current, fromFile, false);
        require(changed.equals(Map.of("showExactTime", false, "v3AutoPower", true)));
        // A saved local preset can return to defaults, but never touches unlisted fields.
        Map<String,Object> preset = VentryBackupData.differences(current, fromFile, true);
        require(preset.size()==full.size()+2 && !preset.containsKey("ghostMode") && !preset.containsKey("v30Snapshot1"));
        for(String key:full.keySet()) require(preset.containsKey(key) && preset.get(key)==null);
        require(VentryBackupData.group("v3AutoPower")==VentryBackupData.Group.SYSTEM);
        require(VentryBackupData.group("showExactTime")==VentryBackupData.Group.CHAT);
        require(VentryBackupData.group("v21Shortcuts")==VentryBackupData.Group.LAYOUT);
        require(VentryBackupData.group("sendMediaHighQuality")==VentryBackupData.Group.MEDIA);
        require(VentryBackupData.group("format_mono")==VentryBackupData.Group.MENU);
        require(VentryBackupData.differences(full,full,true).isEmpty());
        require(VentryBackupData.differences(full,decode(example(bundle)),false).equals(Map.of("studioHex",-1)));
        require(VentryBackupData.differences(full,Map.of("v3Accent",3),false).equals(Map.of("studioHex",-1,"v3Accent",3)));
        // A reset starts with no selected sections. Exercise the exact apply and undo payloads.
        Map<String,Object> defaults = VentryBackupData.defaults();
        require(defaults.size()==9 && defaults.get("sendMediaHighQuality").equals(true)
                && defaults.get("archiveShortcut").equals(true) && defaults.get("nativeWallet").equals(false));
        require(VentryBackupData.differences(defaults,defaults,true).isEmpty());
        Map<String,Object> reset = VentryBackupData.differences(current, defaults, true);
        VentryBackupData.Edit style = new VentryBackupData.Edit(41, current, reset,
                java.util.EnumSet.of(VentryBackupData.Group.STYLE));
        require(style.after.equals(Map.of("showExactTime", true)));
        require(style.checkedDelta(42, current, false)==null);
        HashMap<String,Object> live = new HashMap<>(current);
        Map<String,Object> delta = style.checkedDelta(41, live, false);
        require(delta.size()==full.size()+1 && !delta.containsKey("ghostMode") && !delta.containsKey("v30Snapshot1"));
        for (Map.Entry<String,Object> item : delta.entrySet()) {
            require(item.getValue()==null);
            live.remove(item.getKey());
        }
        live.put("ghostMode",false);
        require(style.checkedDelta(42,live,true)==null);
        live.put("v3Amoled",true);
        require(style.checkedDelta(41,live,true)==null);
        live.remove("v3Amoled");
        Map<String,Object> undo = style.checkedDelta(41,live,true);
        require(!undo.containsKey("ghostMode") && !undo.containsKey("v30Snapshot1"));
        live.putAll(undo);
        require(!(boolean) live.get("ghostMode") && live.get("v30Snapshot1").equals("private"));
        require(VentryBackupData.snapshot(live).equals(style.before));
        VentryBackupData.Edit restore = new VentryBackupData.Edit(41, current, changed,
                java.util.EnumSet.of(VentryBackupData.Group.SYSTEM));
        require(restore.checkedDelta(41,current,false).equals(Map.of("v3AutoPower",true)));
        require(restore.checkedDelta(41,current,true)==null);
        undo = restore.checkedDelta(41,restore.after,true);
        require(undo.size()==1 && undo.containsKey("v3AutoPower") && undo.get("v3AutoPower")==null);
        VentryBackupData.Edit local = new VentryBackupData.Edit(41,current,preset,
                java.util.EnumSet.allOf(VentryBackupData.Group.class));
        require(local.after.equals(fromFile) && local.checkedDelta(41,current,false).equals(preset));
        require(local.checkedDelta(41,fromFile,true).equals(VentryBackupData.differences(fromFile,current,true)));
        VentryBackupData.Edit ignored = new VentryBackupData.Edit(41,current,
                Map.of("ghostMode",false,"v30FocusOptions1",31),java.util.EnumSet.allOf(VentryBackupData.Group.class));
        require(ignored.checkedDelta(41,current,false).isEmpty());
        for (String bad : new String[]{"studioPreset=0","studioRadius=29","studioOpacity=54","studioAvatar=041",
                "studioMotion=151","studioMotion=-1","studioMotion=+1","studioMotion=99999999999999"}) {
            invalid(example(bundle.replaceAll(bad.split("=")[0]+"=[0-9]+",bad)));
        }
        invalid(example("studioAvatar=52\nv3Accent=2\n"));
        for (int slot = 0; slot < 4; slot++) {
            for (VentryShortcuts.Target target : VentryShortcuts.Target.values()) {
                String output = VentryShortcuts.assign(VentryShortcuts.DEFAULT, slot, target);
                require(VentryShortcuts.valid(output) && output.split(",")[slot].equals(target.name()));
                Map<String,Object> buttons = Map.of(VentryShortcuts.KEY, output);
                require(decode(VentryBackupData.encode(buttons)).equals(buttons));
            }
        }
        require(VentryShortcuts.assign(VentryShortcuts.DEFAULT,0,VentryShortcuts.Target.STUDIO).equals("STUDIO,GHOST,CONTROL,ACTIONS"));
        for (String invalid : new String[]{"", "STUDIO,VAULT,STUDIO,ACTIONS", "GHOST,HOME,VAULT,DESIGN", "ACTIONS,CONTROL,STUDIO"}) {
            invalid(example(VentryShortcuts.KEY + "=" + invalid + "\n"));
        }
        invalid(new byte[0]);
        invalid(new byte[33000]);
        invalid(Arrays.copyOf(encoded, encoded.length - 1));
        invalid(Arrays.copyOf(encoded, encoded.length + 1));
        for (int i = 0; i < encoded.length; i++) {
            byte[] copy = encoded.clone();
            copy[i] ^= 1;
            invalid(copy);
        }
        String exact = new String(example("v3Glass=true\n"), StandardCharsets.US_ASCII);
        invalid(exact.replace("settings/1","settings/2").getBytes(StandardCharsets.US_ASCII));
        for (Object bad : new Object[] {1L,5,"2",true}) {
            try {
                VentryBackupData.encode(Map.of("v3Accent",bad));
                throw new AssertionError("Incorrect type accepted");
            } catch (IllegalArgumentException expectedError) {}
        }
        System.out.println("VentryBackupData passed: allowlist, no private fields, limits, types, checksum, corruptions");
    }
}
