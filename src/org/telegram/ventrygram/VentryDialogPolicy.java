/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.ventrygram;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

final class VentryDialogPolicy {
    private VentryDialogPolicy() {}

    /** One fragment instance, one peer and one local folder revision. Never serialize this. */
    static final class Access {
        private final long owner, did, version;
        Access(long owner, long did, long version) {
            this.owner = owner;
            this.did = did;
            this.version = version;
        }
        boolean matches(long user, long peer, long currentVersion, boolean streaming) {
            return !streaming && user > 0 && user == owner && peer != 0 && peer == did && version == currentVersion;
        }
    }

    static boolean folderCandidate(long owner, long did, boolean joined, boolean assigned) {
        return owner > 0 && owner != did && joined && !assigned && canList(did, false, false, false, false);
    }

    static int comparePeers(int category, int otherCategory, int size, int otherSize, String name, String otherName) {
        if (category != otherCategory) return Integer.compare(category, otherCategory);
        if (size != otherSize) return Integer.compare(otherSize, size);
        return name.compareToIgnoreCase(otherName);
    }

    static ArrayList<Long> decode(String source) {
        LinkedHashSet<Long> peers = new LinkedHashSet<>();
        for (String token : source.split(",")) {
            try {
                long id = Long.parseLong(token);
                if (id != 0) peers.add(id);
            } catch (NumberFormatException ignored) {}
        }
        return new ArrayList<>(peers);
    }

    static String encode(Iterable<Long> list) {
        StringBuilder text = new StringBuilder();
        for (long id : list) {
            if (text.length() > 0) text.append(',');
            text.append(id);
        }
        return text.toString();
    }

    static int columns(int requested, int widthDp) {
        return Math.max(2, Math.min(6, Math.min(requested, widthDp / 62)));
    }

    static boolean showGrid(boolean preference, boolean temporaryList, boolean streaming,
                            boolean mainScope, boolean busy, boolean sameOwner) {
        return preference && !temporaryList && !streaming && mainScope && !busy && sameOwner;
    }

    static boolean hideStoryRing(long owner, long peer, boolean managed, boolean live) {
        return owner > 0 && peer != 0 && owner != peer && !managed && !live;
    }

    static int previousAccount(int selected, long preferred, long[] owners) {
        if (selected < 0 || selected >= owners.length || owners[selected] <= 0) return -1;
        int other = -1;
        for (int i = 0; i < owners.length; i++) {
            if (i == selected || owners[i] <= 0 || owners[i] == owners[selected]) continue;
            if (owners[i] == preferred) return i;
            if (other == -1) other = i;
        }
        // Never switch into a different identity if the last account has been signed out.
        return preferred == 0 ? other : -1;
    }

    static boolean canList(long did, boolean streaming, boolean hidden, boolean privateView, boolean member) {
        if (did == 0 || did == 777000L || did == 489000L || did == 489001L || streaming) return false;
        return privateView ? hidden && member : !hidden;
    }

    static boolean move(ArrayList<Long> peers, long source, long target) {
        int at = peers.indexOf(source);
        int destination = peers.indexOf(target);
        if (at < 0 || destination < 0 || at == destination) return false;
        peers.remove(at);
        peers.add(destination, source);
        return true;
    }

    // Local visibility gate, not encryption of any Telegram data. Derive only on a worker.
    private static byte[] derive(char[] pin, byte[] salt) throws GeneralSecurityException {
        PBEKeySpec spec = new PBEKeySpec(pin, salt, 210000, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } finally {
            spec.clearPassword();
        }
    }

    private static String hex(byte[] data) {
        StringBuilder text = new StringBuilder();
        for (byte b : data) text.append(Character.forDigit((b & 255) >> 4, 16)).append(Character.forDigit(b & 15, 16));
        return text.toString();
    }

    private static byte[] decodeHex(String text) {
        byte[] raw = new byte[text.length() / 2];
        for (int i = 0; i < raw.length; i++) raw[i] = (byte) Integer.parseInt(text.substring(2*i, 2*i+2), 16);
        return raw;
    }

    static String enroll(char[] pin) throws GeneralSecurityException {
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        return hex(salt) + "." + hex(derive(pin, salt));
    }

    static boolean matches(char[] pin, String data) throws GeneralSecurityException {
        if (!data.matches("[0-9a-f]{32}\\.[0-9a-f]{64}")) return false;
        return MessageDigest.isEqual(decodeHex(data.substring(33)), derive(pin, decodeHex(data.substring(0,32))));
    }
}
