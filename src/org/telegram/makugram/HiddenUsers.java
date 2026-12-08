/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

import java.util.*;

 /** Independent immutable user lists. Positive user IDs never match negative chat IDs. */
public final class HiddenUsers {
    public enum Mode { MASK, FULL }
    private final Map<String, Long> entries;
    private HiddenUsers(Map<String, Long> entries) {
        this.entries = Collections.unmodifiableMap(new LinkedHashMap<>(entries));
    }
    public static HiddenUsers empty() { return new HiddenUsers(Collections.emptyMap()); }
    public static String normalize(String value) {
        if (value == null) throw new IllegalArgumentException("Empty user");
        String s = value.trim().toLowerCase(Locale.ROOT);
        if (s.startsWith("@")) s = s.substring(1);
        if (s.matches("[0-9]+")) {
            try {
                long id = Long.parseLong(s);
                if (id > 0) return Long.toString(id);
            } catch (NumberFormatException ignored) {}
            throw new IllegalArgumentException("Invalid user ID");
        }
        if (!s.matches("[a-z][a-z0-9_]{0,31}")) throw new IllegalArgumentException("Invalid username");
        return "@" + s;
    }
    public Map<String, Long> entries() { return entries; }
    public HiddenUsers add(String input, long addedAt) {
        if (addedAt <= 0) throw new IllegalArgumentException("Invalid date");
        String key = normalize(input);
        if (entries.containsKey(key)) return this;
        if (entries.size() >= 1000) throw new IllegalArgumentException("List full");
        Map<String, Long> copy = new LinkedHashMap<>(entries);
        copy.put(key, addedAt);
        return new HiddenUsers(copy);
    }
    public HiddenUsers remove(String input) {
        String key = normalize(input);
        Map<String, Long> copy = new LinkedHashMap<>(entries);
        copy.remove(key);
        return new HiddenUsers(copy);
    }
    public boolean matches(long ownerId, long peerId, Collection<String> usernames) {
        if (ownerId <= 0 || peerId <= 0 || ownerId == peerId) return false;
        if (entries.containsKey(Long.toString(peerId))) return true;
        if (usernames != null) for (String name : usernames) {
            if (name == null || name.isEmpty()) continue;
            try { if (entries.containsKey(normalize("@" + name))) return true; }
            catch (IllegalArgumentException ignored) {}
        }
        return false;
    }
    public HiddenUsers removePeer(long ownerId, long peerId, Collection<String> usernames) {
        if (ownerId <= 0 || peerId <= 0 || ownerId == peerId) return this;
        HiddenUsers result = remove(Long.toString(peerId));
        if (usernames != null) for (String name : usernames) {
            if (name == null || name.isEmpty()) continue;
            try { result = result.remove("@" + name); } catch (IllegalArgumentException ignored) {}
        }
        return result;
    }
    public String encode() {
        StringBuilder out = new StringBuilder();
        entries.forEach((key, date) -> out.append(key).append('\t').append(date).append('\n'));
        return out.toString();
    }
    public static HiddenUsers decode(String raw) {
        HiddenUsers result = empty();
        if (raw == null || raw.isEmpty()) return result;
        if (raw.length() > 100000) throw new IllegalArgumentException("List too long");
        for (String row : raw.split("\\n")) {
            String[] parts = row.split("\\t", -1);
            if (parts.length != 2) throw new IllegalArgumentException("Invalid saved entry");
            result = result.add(parts[0], Long.parseLong(parts[1]));
        }
        return result;
    }
}
