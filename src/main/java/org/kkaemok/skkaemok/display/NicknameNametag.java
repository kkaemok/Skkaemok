package org.kkaemok.skkaemok.display;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * Allocates protocol names and their visible fragments on the server thread.
 * The maps are deliberately unsynchronized; {@link #checkThread()} fails fast when
 * a caller reaches them from another thread instead of corrupting them silently.
 */
final class NicknameNametag {
    private static final int PROFILE_LIMIT = 16;
    private static final Pattern GRAPHEME = Pattern.compile("\\X");
    private static final String LEGACY_COLORS = "0123456789abcdef";

    record Parts(Component prefix, String profileName, Component suffix) {}

    private record Allocation(Component nickname, Parts parts) {}

    private final Map<UUID, Map<String, UUID>> entries = new HashMap<>();
    private final Map<ClientPlayerInfo.Pair, Allocation> profiles = new HashMap<>();
    private final BooleanSupplier ownerThread;
    // Grapheme ends per plain nickname, so a change seen by many viewers is segmented once.
    private final Map<String, int[]> graphemeEnds = new java.util.LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, int[]> eldest) {
            return size() > 256;
        }
    };

    /** Confines the allocator to the constructing thread (the server thread in production). */
    NicknameNametag() {
        Thread owner = Thread.currentThread();
        this.ownerThread = () -> Thread.currentThread() == owner;
    }

    NicknameNametag(BooleanSupplier ownerThread) {
        this.ownerThread = ownerThread;
    }

    private void checkThread() {
        if (!ownerThread.getAsBoolean())
            throw new IllegalStateException(
                    "Nickname profile allocation must run on the server thread, not "
                            + Thread.currentThread().getName());
    }

    Parts resolve(ClientPlayerInfo.Pair pair, String account, Component nickname,
                  Predicate<String> otherAccount) {
        checkThread();
        if (nickname == null) {
            release(pair);
            return new Parts(Component.empty(), account, Component.empty());
        }

        Allocation existing = profiles.get(pair);
        if (existing != null && nickname.equals(existing.nickname())
                && !otherAccount.test(existing.parts().profileName())) {
            return existing.parts();
        }

        boolean accountNickname = nickname.equals(Component.text(account));
        Parts parts = split(nickname, this::graphemeEnds, candidate -> (accountNickname || !account.equals(candidate))
                && available(pair, candidate, otherAccount));
        if (parts == null) {
            // The vanilla text renderer consumes these legacy formatting codes.
            // Keep the formatted nickname in a component so RGB and gradients survive.
            int token = pair.target().hashCode();
            String candidate;
            do {
                candidate = formattingToken(token++);
            } while (!available(pair, candidate, otherAccount));
            parts = new Parts(nickname, candidate, Component.empty());
        }

        release(pair);
        profiles.put(pair, new Allocation(nickname, parts));
        entries.computeIfAbsent(pair.viewer(), ignored -> new HashMap<>())
                .put(key(parts.profileName()), pair.target());
        return parts;
    }

    private int[] graphemeEnds(String plain) {
        return graphemeEnds.computeIfAbsent(plain,
                text -> GRAPHEME.matcher(text).results().mapToInt(match -> match.end()).toArray());
    }

    static Parts split(Component nickname, java.util.function.Function<String, int[]> graphemes,
                       Predicate<String> available) {
        Component compact = nickname.compact();
        if (!(compact instanceof TextComponent text) || !text.style().isEmpty()
                || !text.children().isEmpty()) return null;
        String plain = text.content();
        if (plain.isBlank() || plain.indexOf('§') >= 0) return null;
        if (plain.length() <= PROFILE_LIMIT && available.test(plain)) {
            return new Parts(Component.empty(), plain, Component.empty());
        }

        int[] ends = graphemes.apply(plain);
        int start = 0;
        int endIndex = 0;
        for (int nextStart : ends) {
            while (endIndex < ends.length && ends[endIndex] - start <= PROFILE_LIMIT) endIndex++;
            if (endIndex > 0 && ends[endIndex - 1] > start) {
                int end = ends[endIndex - 1];
                String middle = plain.substring(start, end);
                if (!middle.isBlank() && available.test(middle)) {
                    return new Parts(Component.text(plain.substring(0, start)), middle,
                            Component.text(plain.substring(end)));
                }
            }
            start = nextStart;
        }
        return null;
    }

    private static String formattingToken(int token) {
        StringBuilder value = new StringBuilder(PROFILE_LIMIT);
        for (int shift = 28; shift >= 0; shift -= 4) {
            value.append('§').append(LEGACY_COLORS.charAt((token >>> shift) & 15));
        }
        return value.toString();
    }

    private boolean available(ClientPlayerInfo.Pair pair, String candidate, Predicate<String> otherAccount) {
        UUID holder = entries.getOrDefault(pair.viewer(), Map.of()).get(key(candidate));
        return (holder == null || holder.equals(pair.target())) && !otherAccount.test(candidate);
    }

    private void release(ClientPlayerInfo.Pair pair) {
        Allocation previous = profiles.remove(pair);
        if (previous == null) return;
        Map<String, UUID> names = entries.get(pair.viewer());
        names.remove(key(previous.parts().profileName()));
        if (names.isEmpty()) entries.remove(pair.viewer());
    }

    /** The profile name currently allocated for the pair, or null when it uses its account name. */
    String profileName(ClientPlayerInfo.Pair pair) {
        checkThread();
        Allocation allocation = profiles.get(pair);
        return allocation == null ? null : allocation.parts().profileName();
    }

    List<ClientPlayerInfo.Pair> conflicts(UUID target, String account) {
        checkThread();
        String name = key(account);
        return entries.entrySet().stream()
                .filter(view -> view.getValue().containsKey(name))
                .map(view -> new ClientPlayerInfo.Pair(view.getValue().get(name), view.getKey()))
                .filter(pair -> !pair.target().equals(target))
                .toList();
    }

    void remove(UUID player) {
        checkThread();
        profiles.keySet().stream()
                .filter(pair -> pair.target().equals(player) || pair.viewer().equals(player))
                .toList().forEach(this::release);
    }

    void clear() {
        checkThread();
        graphemeEnds.clear();
        entries.clear();
        profiles.clear();
    }

    private static String key(String name) {
        return name.toLowerCase(Locale.ROOT);
    }
}
