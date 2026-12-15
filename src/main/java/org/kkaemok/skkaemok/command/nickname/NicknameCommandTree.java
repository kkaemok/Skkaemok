package org.kkaemok.skkaemok.command.nickname;

import com.github.retrooper.packetevents.protocol.chat.Node;
import com.github.retrooper.packetevents.protocol.chat.Parsers;
import com.github.retrooper.packetevents.resources.ResourceLocation;

import org.kkaemok.skkaemok.name.NameIndex;

import java.util.*;

/**
 * Rewrites the command tree a viewer receives, and only as far as the nicknames that viewer can see
 * require. A viewer who sees no nicknames receives the native tree unchanged, so its suggestions,
 * usage hints and errors are the vanilla ones.
 *
 * <p>Otherwise, at each node whose children complete player names on the client, the first such
 * child asks the server instead (keeping its name, parser and properties) and its siblings stop
 * completing locally, so the client never lists an account name the viewer should see as a
 * nickname. The server answers for exactly those children (see {@link NativeBrigadierAdapter}).
 * Extra parser branches are added only for nicknames the native parsers cannot read.
 */
public final class NicknameCommandTree {
    private static final ResourceLocation ASK = new ResourceLocation("minecraft:ask_server");
    private static final ResourceLocation POST_EFFECTS = new ResourceLocation("minecraft:post_effects");
    private static final Set<ResourceLocation> LOCAL = Set.of(new ResourceLocation("minecraft:available_sounds"), new ResourceLocation("minecraft:summonable_entities"));
    /** The longest name the native entity parser accepts; longer nicknames need an alias branch. */
    static final int ENTITY_NAME_LIMIT = 16;
    /**
     * Ends the name of each alias branch. Sibling nodes need distinct names (the client merges
     * siblings that share one), and usage hints show them, as {@code <targets (nickname)>}.
     */
    static final String ALIAS_SUFFIX = " (nickname)";

    /** What one viewer's nicknames require from the client tree. */
    public record Needs(boolean nicknames, boolean longNames, boolean spacedNames) {
        public static final Needs NONE = new Needs(false, false, false);

        public static Needs of(NameIndex index) {
            var nicknames = index.visibleNicknames();
            // The client completes from GameProfile, even when every preferred alias
            // fell back to an account name. Never give it that job for synthetic profiles.
            if (nicknames.isEmpty() && !index.usesCustomProfiles()) return NONE;
            boolean longNames = false, spacedNames = false;
            // Chat and nametag aliases can differ. The client must also be able to
            // parse a manually typed secondary alias, including its original spelling.
            for (var identity : index.identities()) {
                if (!identity.visible()) continue;
                for (String alias : identity.aliases()) {
                    boolean longer = !longNames && alias.length() > ENTITY_NAME_LIMIT;
                    boolean spaced = !spacedNames && alias.indexOf(' ') >= 0;
                    if (!(longer || spaced) || index.resolve(alias) != identity) continue;
                    longNames |= longer;
                    spacedNames |= spaced;
                    if (longNames && spacedNames) return new Needs(true, true, true);
                }
            }
            return new Needs(true, longNames, spacedNames);
        }
    }

    /** Whether the client completes a node with this suggestion provider itself. */
    static boolean localProvider(String provider, boolean postEffectsLocal) {
        return LOCAL.stream().anyMatch(local -> local.toString().equals(provider))
                || (postEffectsLocal && POST_EFFECTS.toString().equals(provider));
    }

    public List<Node> transform(List<Node> nodes, boolean postEffectsLocal, Needs needs) {
        if (!needs.nicknames()) return nodes;
        List<Node> result = new ArrayList<>(nodes);
        Map<Integer, Integer> asking = new HashMap<>();
        Map<Integer, Integer> quiet = new HashMap<>();
        Map<String, Integer> aliases = new HashMap<>();
        boolean changed = false;
        // Copies are appended and visited too, so their own children are rewritten as well.
        for (int index = 0; index < result.size(); index++) {
            Node node = result.get(index);
            List<Integer> children = node.getChildren();
            if (children.stream().map(result::get).noneMatch(NicknameCommandTree::nameArgument)) continue;
            boolean asks = children.stream().map(result::get).anyMatch(child -> asksServer(child, postEffectsLocal));
            Integer first = asks ? null : children.stream().filter(child -> completesNames(result.get(child))).findFirst().orElse(null);
            Set<String> names = new HashSet<>();
            children.forEach(child -> result.get(child).getName().ifPresent(names::add));
            List<Integer> next = new ArrayList<>(children.size());
            for (Integer child : children) {
                Node original = result.get(child);
                boolean quieted = !child.equals(first) && completesNames(original);
                if (child.equals(first)) next.add(asking.computeIfAbsent(child, key -> append(result, withSuggestions(original, ASK))));
                else if (quieted) next.add(quiet.computeIfAbsent(child, key -> append(result, quiet(original))));
                else next.add(child);
                for (Node alias : aliases(original, needs, quieted)) {
                    String name = alias.getName().orElseThrow();
                    if (names.add(name)) next.add(aliases.computeIfAbsent(child + "/" + name, key -> append(result, alias)));
                }
            }
            if (!next.equals(children)) {
                result.set(index, new Node(node.getFlags(), next, node.getRedirectNodeIndex(), node.getName().orElse(null),
                        node.getParser().orElse(null), node.getProperties().orElse(null), node.getSuggestionsType().orElse(null)));
                changed = true;
            }
        }
        return changed ? result : nodes;
    }

    private static int append(List<Node> nodes, Node node) {
        nodes.add(node);
        return nodes.size() - 1;
    }

    private static boolean argument(Node node) {
        return (node.getFlags() & Node.TYPE_MASK) == Node.TYPE_ARGUMENT;
    }

    private static boolean nameArgument(Node node) {
        var parser = node.getParser().orElse(null);
        return argument(node) && (parser == Parsers.ENTITY || parser == Parsers.GAME_PROFILE || parser == Parsers.SCORE_HOLDER);
    }

    private static boolean hasFlagByte(Node node) {
        List<?> properties = node.getProperties().orElse(List.of());
        return !properties.isEmpty() && properties.getFirst() instanceof Byte;
    }

    /** A node the client completes from its own player list: entity or profile, no custom provider. */
    private static boolean completesNames(Node node) {
        var parser = node.getParser().orElse(null);
        return argument(node) && (node.getFlags() & Node.FLAG_CUSTOM_SUGGESTIONS) == 0
                && ((parser == Parsers.ENTITY && hasFlagByte(node)) || parser == Parsers.GAME_PROFILE);
    }

    private static boolean asksServer(Node node, boolean postEffectsLocal) {
        if ((node.getFlags() & Node.FLAG_CUSTOM_SUGGESTIONS) == 0) return false;
        ResourceLocation provider = node.getSuggestionsType().orElse(null);
        return provider == null || !localProvider(provider.toString(), postEffectsLocal);
    }

    private static Node withSuggestions(Node node, ResourceLocation provider) {
        return new Node((byte) (node.getFlags() | Node.FLAG_CUSTOM_SUGGESTIONS), node.getChildren(),
                node.getRedirectNodeIndex(), node.getName().orElseThrow(),
                node.getParser().orElseThrow(), node.getProperties().orElse(null), provider);
    }

    /** The same branch without local name suggestions: score holders accept selectors and names. */
    private static Node quiet(Node node) {
        return new Node(node.getFlags(), node.getChildren(), node.getRedirectNodeIndex(), node.getName().orElseThrow(),
                Parsers.SCORE_HOLDER, List.of((byte) (multiple(node) ? 1 : 0)), null);
    }

    private static boolean multiple(Node node) {
        return node.getParser().orElse(null) == Parsers.GAME_PROFILE
                || (node.getParser().orElse(null) == Parsers.ENTITY ? (((Byte) node.getProperties().orElseThrow().getFirst()) & 1) == 0
                    : (((Byte) node.getProperties().orElseThrow().getFirst()) & 1) != 0);
    }

    /**
     * A quotable-string branch for nicknames the client-side parser rejects. Entity parsers read
     * quoted names up to {@value #ENTITY_NAME_LIMIT} characters; profile and score-holder parsers,
     * and the quiet branches built on the latter, stop at the first space. A quotable string reads
     * long unquoted names and quoted names of any length, and suggestions quote every other name.
     */
    private static List<Node> aliases(Node node, Needs needs, boolean quieted) {
        if (!nameArgument(node)) return List.of();
        var parser = node.getParser().orElseThrow();
        if (parser != Parsers.GAME_PROFILE && !hasFlagByte(node)) return List.of();
        boolean entity = parser == Parsers.ENTITY && !quieted;
        if (entity ? !needs.longNames() : !needs.spacedNames()) return List.of();
        byte flags = (byte) (node.getFlags() & ~Node.FLAG_CUSTOM_SUGGESTIONS);
        return List.of(new Node(flags, node.getChildren(), node.getRedirectNodeIndex(),
                node.getName().orElse("target") + ALIAS_SUFFIX, Parsers.BRIGADIER_STRING, List.of(1), null));
    }
}
