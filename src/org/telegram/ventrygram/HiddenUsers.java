/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.ventrygram;

import java.util.*;

 /** Independent immutable user lists. Positive user IDs never match negative chat IDs. */
public final class HiddenUsers {
    public enum Mode { MASK, FULL }
    public enum Sort { INSERTION, NEWEST, OLDEST, NAME }
    private static final HiddenUsers EMPTY = new HiddenUsers(Collections.emptyMap());
    private static final java.util.regex.Pattern NUMERIC = java.util.regex.Pattern.compile("[0-9]+");
    private static final java.util.regex.Pattern USERNAME = java.util.regex.Pattern.compile("[a-z][a-z0-9_]{0,31}");
    private final Map<String, Long> entries;
    private final boolean containsUsernames;
    private HiddenUsers(Map<String, Long> entries) {
        this.entries = Collections.unmodifiableMap(new LinkedHashMap<>(entries));
        this.containsUsernames = this.entries.keySet().stream().anyMatch(key -> key.startsWith("@"));
    }
    public static HiddenUsers empty() { return EMPTY; }
    public boolean containsUsernames() { return containsUsernames; }
    public static String normalize(String value) {
        if (value == null) throw new IllegalArgumentException("Empty user");
        String s = value.trim().toLowerCase(Locale.ROOT);
        if (s.startsWith("@")) s = s.substring(1);
        if (NUMERIC.matcher(s).matches()) {
            try {
                long id = Long.parseLong(s);
                if (id > 0) return Long.toString(id);
            } catch (NumberFormatException ignored) {}
            throw new IllegalArgumentException("Invalid user ID");
        }
        if (!USERNAME.matcher(s).matches()) throw new IllegalArgumentException("Invalid username");
        return "@" + s;
    }
    public Map<String, Long> entries() { return entries; }

    /** Preserve native input, order and item identity. Only the displayed copy is filtered. */
    /** Project an indexed media list while retaining its explicitly opened item.
     * The selected position belongs to the source, not the progressively filtered result. */
    public static final class IndexedProjection<T> {
        public final ArrayList<T> items;
        public final int selectedIndex;
        private IndexedProjection(ArrayList<T> items, int selectedIndex) {
            this.items = items;
            this.selectedIndex = selectedIndex;
        }
    }
    public static <T> IndexedProjection<T> projectSelected(List<T> source, int selected, java.util.function.Predicate<T> visible) {
        if (selected < 0 || selected >= source.size()) throw new IllegalArgumentException("Invalid media index");
        ArrayList<T> items = new ArrayList<>(source.size());
        int projected = -1;
        for (int i = 0; i < source.size(); i++) {
            T item = source.get(i);
            if (i == selected) {
                projected = items.size();
                items.add(item);
            } else if (visible.test(item)) {
                items.add(item);
            }
        }
        return new IndexedProjection<>(items, projected);
    }

    public static <T> ArrayList<T> project(Collection<T> source, java.util.function.Predicate<T> visible) {
        ArrayList<T> result = new ArrayList<>(source.size());
        for (T item : source) if (visible.test(item)) result.add(item);
        return result;
    }

    /** Telegram entity offsets are UTF-16; reject ranges that split a surrogate pair. */
    public static boolean validEntityRange(CharSequence text, int offset, int length) {
        if (text == null || offset < 0 || length <= 0 || offset > text.length() || length > text.length() - offset) return false;
        int end = offset + length;
        return !(offset > 0 && offset < text.length() && Character.isHighSurrogate(text.charAt(offset - 1)) && Character.isLowSurrogate(text.charAt(offset)))
                && !(end > 0 && end < text.length() && Character.isHighSurrogate(text.charAt(end - 1)) && Character.isLowSurrogate(text.charAt(end)));
    }

    /** Explicit username entity: validate UTF-16 boundaries, never match arbitrary substrings. */
    public boolean matchesMention(CharSequence text, int offset, int length) {
        if (length < 2 || !validEntityRange(text, offset, length)) return false;
        String token = text.subSequence(offset, offset + length).toString();
        if (!token.startsWith("@")) return false;
        try {
            String key = normalize(token);
            return key.startsWith("@") && entries.containsKey(key);
        } catch (IllegalArgumentException invalid) { return false; }
    }

    /** Immutable render snapshot; detects account switches and changed active lists. */
    public static final class ViewState {
        private final long owner;
        private final HiddenUsers mask, full;
        public ViewState(long owner, HiddenUsers mask, HiddenUsers full) {
            this.owner = owner;
            this.mask = Objects.requireNonNull(mask);
            this.full = Objects.requireNonNull(full);
        }
        public boolean sameAs(ViewState previous) {
            return previous != null && owner == previous.owner
                    && (mask == previous.mask || mask.entries.equals(previous.mask.entries))
                    && (full == previous.full || full.entries.equals(previous.full.entries));
        }
    }

    /** Local manager filter and stable, bounded pagination. */
    public List<String> matchingKeys(String query) {
        return matchingKeys(query, key -> "");
    }
    /** Optional account-local display metadata; never changes the stored identity. */
    public List<String> matchingKeys(String query, java.util.function.Function<String, String> displayText) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        String[] tokens = q.isEmpty() ? new String[0] : q.split("\\s+");
        List<String> keys = new ArrayList<>();
        for (String key : entries.keySet()) {
            String metadata = null;
            boolean matches = true;
            for (String token : tokens) {
                if (token.startsWith("@")) token = token.substring(1);
                if (key.contains(token)) continue;
                if (metadata == null) {
                    String text = displayText.apply(key);
                    metadata = text == null ? "" : text.toLowerCase(Locale.ROOT);
                }
                if (!metadata.contains(token)) {
                    matches = false;
                    break;
                }
            }
            if (matches) keys.add(key);
        }
        return Collections.unmodifiableList(keys);
    }
    /** Filter and sort a local view; never rewrite persisted insertion order or dates. */
    public List<String> sortedKeys(String query, Sort sort, java.util.function.Function<String, String> displayText) {
        Objects.requireNonNull(sort);
        Objects.requireNonNull(displayText);
        Map<String, String> labels = new HashMap<>();
        java.util.function.Function<String, String> cached = key -> labels.computeIfAbsent(key, k -> {
            String label = displayText.apply(k);
            return label == null ? "" : label.trim();
        });
        List<String> result = new ArrayList<>(matchingKeys(query, cached));
        Comparator<String> comparator;
        switch (sort) {
            case NEWEST:
                comparator = Comparator.<String>comparingLong(entries::get).reversed().thenComparing(Comparator.naturalOrder());
                break;
            case OLDEST:
                comparator = Comparator.<String>comparingLong(entries::get).thenComparing(Comparator.naturalOrder());
                break;
            case NAME:
                comparator = Comparator.<String, String>comparing(key -> {
                    String value = cached.apply(key);
                    return (value.isEmpty() ? key : value).toLowerCase(Locale.ROOT);
                }).thenComparing(Comparator.naturalOrder());
                break;
            default:
                return Collections.unmodifiableList(result);
        }
        result.sort(comparator);
        return Collections.unmodifiableList(result);
    }

    /** A stale card must not remove a record with a different stored timestamp. */
    public HiddenUsers removeIfUnchanged(String input, long expectedAddedAt) {
        String key = normalize(input);
        Long stored = entries.get(key);
        return stored != null && stored.longValue() == expectedAddedAt ? remove(key) : this;
    }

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
        if (!entries.containsKey(key)) return this;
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
        if (raw == null || raw.isEmpty()) return empty();
        if (raw.length() > 100000) throw new IllegalArgumentException("List too long");
        Map<String, Long> parsed = new LinkedHashMap<>();
        // Android XML serialization can append indentation after the final LF.
        // Never trim a record or tolerate an incomplete field.
        int last = raw.length();
        while (last > 0 && raw.charAt(last - 1) == ' ') last--;
        if (last > 0 && last < raw.length() && raw.charAt(last - 1) == '\n') raw = raw.substring(0, last);
        // V1 uses literal LF and TAB. Do not rely on platform regex escape handling.
        for (int start = 0; start < raw.length();) {
            int end = raw.indexOf('\n', start);
            if (end < 0) end = raw.length();
            int tab = raw.indexOf('\t', start);
            if (tab <= start || tab >= end - 1) throw new IllegalArgumentException("Invalid saved entry");
            String key = normalize(raw.substring(start, tab));
            long date = Long.parseLong(raw.substring(tab + 1, end));
            start = end + 1;
            if (date <= 0) throw new IllegalArgumentException("Invalid date");
            if (!parsed.containsKey(key) && parsed.size() >= 1000) throw new IllegalArgumentException("List full");
            parsed.putIfAbsent(key, date);
        }
        return parsed.isEmpty() ? empty() : new HiddenUsers(parsed);
    }

    /** Bounded immutable parse cache, keyed by account, mode and exact stored value.
     * A bad value is cached too; UI/edit callers receive an error instead of silently replacing it. */
    public static final class ParseCache {
        private final LinkedHashMap<Key, Entry> values = new LinkedHashMap<>(16, 0.75f, true);
        private final int limit;
        public ParseCache(int limit) {
            if (limit <= 0) throw new IllegalArgumentException("Invalid cache limit");
            this.limit = limit;
        }
        private static final class Key {
            final long owner;
            final Mode mode;
            Key(long owner, Mode mode) { this.owner = owner; this.mode = mode; }
            @Override public int hashCode() { return 31 * Long.hashCode(owner) + mode.hashCode(); }
            @Override public boolean equals(Object other) {
                if (!(other instanceof Key)) return false;
                Key k = (Key) other;
                return owner == k.owner && mode == k.mode;
            }
        }
        private static final class Entry {
            final String raw;
            final HiddenUsers parsed;
            Entry(String raw) {
                this.raw = raw;
                HiddenUsers result;
                try { result = decode(raw); }
                catch (IllegalArgumentException invalid) { result = null; }
                this.parsed = result;
            }
        }
        public synchronized HiddenUsers read(long owner, Mode mode, String raw) {
            if (owner <= 0) return empty();
            Key key = new Key(owner, Objects.requireNonNull(mode));
            Entry entry = values.get(key);
            if (entry == null || !Objects.equals(entry.raw, raw)) {
                entry = new Entry(raw);
                values.put(key, entry);
                if (values.size() > limit) values.remove(values.keySet().iterator().next());
            }
            if (entry.parsed == null) throw new IllegalArgumentException("Invalid stored hidden-user list");
            return entry.parsed;
        }
    }
}
