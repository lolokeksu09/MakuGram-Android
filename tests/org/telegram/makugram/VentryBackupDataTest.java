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
