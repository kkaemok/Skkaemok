package org.kkaemok.skkaemok.command.nickname;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.context.CommandContextBuilder;
import com.mojang.brigadier.context.StringRange;
import com.mojang.brigadier.context.SuggestionContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.*;
import com.mojang.brigadier.tree.*;

import org.bukkit.entity.Player;
import org.kkaemok.skkaemok.name.NameIndex;

import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.*;

/** Native field access is isolated here; serializers continue seeing the native argument types. */
final class NativeBrigadierAdapter {
    private static final Set<String> TYPES =
            Set.of(
                    "net.minecraft.commands.arguments.EntityArgument",
                    "net.minecraft.commands.arguments.GameProfileArgument",
                    "net.minecraft.commands.arguments.ScoreHolderArgument");
    private final Field typeField = accessible(ArgumentCommandNode.class, "type");
    private final Field suggestionsField =
            accessible(ArgumentCommandNode.class, "customSuggestions");

    private record Change(
            Field field,
            ArgumentType<?> original,
            SuggestionProvider<?> provider,
            ArgumentType<?> decorated,
            SuggestionProvider<?> suggestions) {}

    private final Field redirectField = accessible(CommandNode.class, "redirect");
    private Set<CommandNode<?>> serverNodes = Collections.emptySet();
    private final Map<ArgumentCommandNode<?, ?>, Change> changes = new IdentityHashMap<>();
    /** The dispatcher the server parses suggestion requests with. */
    private CommandDispatcher<?> dispatcher;

    static UUID viewer(Object source) {
        if (source == null) return null;
        Object sender;
        if (source instanceof io.papermc.paper.command.brigadier.CommandSourceStack stack)
            sender = stack.getSender();
        else {
            try {
                sender = source.getClass().getMethod("getBukkitSender").invoke(source);
            } catch (ReflectiveOperationException ex) {
                throw new IllegalStateException("Unsupported native command source", ex);
            }
        }
        return sender instanceof Player player ? player.getUniqueId() : null;
    }

    synchronized void install(
            CommandNode<?> root, Function<Object, NameIndex> index, Consumer<String> debug) {
        install(root, index, source -> null, debug);
    }

    /**
     * @param selected the UUID of the entity a source's player looks at, as the client finds it,
     *     or null; vanilla clients suggest it for arguments that accept any entity
     */
    synchronized void install(
            CommandNode<?> root,
            Function<Object, NameIndex> index,
            Function<Object, String> selected,
            Consumer<String> debug) {
        dispatcher = nativeDispatcher(root);
        serverNodes = walk(
                root,
                true,
                node -> {
                    if (!(node instanceof ArgumentCommandNode<?, ?> argument)
                            || changes.containsKey(argument)
                            || !TYPES.contains(argument.getType().getClass().getName())) return;
                    installArgument(argument, index, selected, debug);
                });
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private void installArgument(
            ArgumentCommandNode<?, ?> node,
            Function<Object, NameIndex> index,
            Function<Object, String> selected,
            Consumer<String> debug) {
        try {
            Field field =
                    node.getClass()
                                    .getName()
                                    .equals(
                                            "io.papermc.paper.command.brigadier.argument.WrappedArgumentCommandNode")
                            ? accessible(node.getClass(), "pureArgumentType")
                            : typeField;
            ArgumentType<Object> original = (ArgumentType<Object>) field.get(node);
            SuggestionProvider<Object> provider =
                    (SuggestionProvider<Object>) node.getCustomSuggestions();
            String typeName = node.getType().getClass().getName();
            boolean uuid =
                    typeName.equals("net.minecraft.commands.arguments.EntityArgument")
                            && !accessible(node.getType().getClass(), "playersOnly")
                                    .getBoolean(node.getType());
            boolean completesNames =
                    provider == null && !typeName.equals("net.minecraft.commands.arguments.ScoreHolderArgument");
            AliasArgumentType<Object> decorated =
                    new AliasArgumentType<>(
                            original,
                            (input, source) -> {
                                NameIndex names = index.apply(source);
                                String account = names.aliasAccount(input);
                                return account != null && uuid
                                        ? names.resolve(input).id().toString()
                                        : account;
                            });
            AliasSuggestions suggestions =
                    new AliasSuggestions(original, provider, index, completesNames,
                            uuid && provider == null ? selected : null);
            field.set(node, decorated);
            suggestionsField.set(node, suggestions);
            changes.put(node, new Change(field, original, provider, decorated, suggestions));
            debug.accept(
                    "node=" + node.getName() + " parser=" + node.getType().getClass().getName());
        } catch (IllegalAccessException ex) {
            throw new IllegalStateException("Could not adapt native command argument", ex);
        }
    }

    synchronized void prepareClient(CommandNode<?> root) {
        if (serverNodes.contains(root)) return;
        Map<CommandNode<?>, CommandNode<?>> copies = new IdentityHashMap<>();
        if (dispatcher != null) copies.put(dispatcher.getRoot(), root);
        walk(
                root,
                false,
                node -> {
                    try {
                        detachServerLinks(node, copies);
                        if (!(node instanceof ArgumentCommandNode<?, ?> argument)) return;
                        if (argument.getType() instanceof AliasArgumentType<?> alias)
                            typeField.set(argument, alias.delegate);
                        if (argument.getCustomSuggestions() instanceof AliasSuggestions alias)
                            suggestionsField.set(argument, alias.provider);
                    } catch (IllegalAccessException ex) {
                        throw new IllegalStateException(
                                "Could not restore client argument serialization", ex);
                    }
                });
    }

    /**
     * Paper expands a redirect whose destination has no client copy yet by attaching
     * the server's children directly (e.g. /w when a plugin owns /msg). Unwrapping
     * those nodes in place would remove the live parser for every player. Detach
     * shared edges before walking them, preserving repeated references and cycles.
     */
    private <S> void detachServerLinks(CommandNode<S> node, Map<CommandNode<?>, CommandNode<?>> copies)
            throws IllegalAccessException {
        CommandNode<S> redirect = node.getRedirect();
        if (redirect != null && serverNodes.contains(redirect))
            redirectField.set(node, clientCopy(redirect, copies));
        List<CommandNode<S>> replacements = null;
        for (var it = node.getChildren().iterator(); it.hasNext(); ) {
            CommandNode<S> child = it.next();
            if (!serverNodes.contains(child)) continue;
            if (replacements == null) replacements = new ArrayList<>();
            replacements.add(clientCopy(child, copies));
            it.remove();
        }
        // Re-add through Brigadier so its literal and argument indexes agree.
        if (replacements != null) replacements.forEach(node::addChild);
    }

    @SuppressWarnings("unchecked")
    private static <S> CommandNode<S> clientCopy(CommandNode<S> node, Map<CommandNode<?>, CommandNode<?>> copies) {
        return (CommandNode<S>) copies.computeIfAbsent(node, ignored -> {
            CommandNode<S> copy = node.createBuilder().build();
            node.getChildren().forEach(copy::addChild);
            return copy;
        });
    }

    synchronized void restore() {
        changes.forEach(
                (node, change) -> {
                    try {
                        if (change.field.get(node) == change.decorated)
                            change.field.set(node, change.original);
                        if (suggestionsField.get(node) == change.suggestions)
                            suggestionsField.set(node, change.provider);
                    } catch (IllegalAccessException ex) {
                        throw new IllegalStateException(
                                "Could not restore native command argument", ex);
                    }
                });
        changes.clear();
        serverNodes = Collections.emptySet();
        dispatcher = null;
    }

    @SuppressWarnings("unchecked")
    private static CommandDispatcher<?> nativeDispatcher(CommandNode<?> root) {
        for (Class<?> type = root.getClass(); type != null; type = type.getSuperclass()) {
            if (!type.getName().equals("io.papermc.paper.command.brigadier.ApiMirrorRootNode")) continue;
            try {
                return (CommandDispatcher<?>) type.getMethod("getDispatcher").invoke(root);
            } catch (ReflectiveOperationException ex) {
                throw new IllegalStateException("Unsupported Paper command facade", ex);
            }
        }
        return root instanceof RootCommandNode<?> node
                ? new CommandDispatcher<>((RootCommandNode<Object>) node)
                : null;
    }

    private static Field accessible(Class<?> owner, String name) {
        try {
            Field field = owner.getDeclaredField(name);
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(
                    "Unsupported Brigadier field " + owner.getName() + "." + name, ex);
        }
    }

    private static Set<CommandNode<?>> walk(CommandNode<?> root, boolean unwrap, Consumer<CommandNode<?>> action) {
        Set<CommandNode<?>> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        Deque<CommandNode<?>> pending = new ArrayDeque<>();
        pending.add(root);
        while (!pending.isEmpty()) {
            CommandNode<?> node = pending.removeFirst();
            Class<?> boundary = null;
            for (Class<?> type = node.getClass(); type != null; type = type.getSuperclass()) {
                if (type.getName().equals("io.papermc.paper.command.brigadier.ApiMirrorRootNode")
                        || type.getName()
                                .equals("io.papermc.paper.command.brigadier.ShadowBrigNode")) {
                    boundary = type;
                    break;
                }
            }
            if (boundary != null) {
                if (!unwrap) continue;
                try {
                    node =
                            boundary.getName().endsWith("ApiMirrorRootNode")
                                    ? ((CommandDispatcher<?>)
                                                    boundary.getMethod("getDispatcher")
                                                            .invoke(node))
                                            .getRoot()
                                    : (CommandNode<?>) boundary.getMethod("getHandle").invoke(node);
                } catch (ReflectiveOperationException ex) {
                    throw new IllegalStateException("Unsupported Paper command facade", ex);
                }
            }
            if (!visited.add(node)) continue;
            action.accept(node);
            pending.addAll(node.getChildren());
            if (node.getRedirect() != null) pending.add(node.getRedirect());
        }
        return visited;
    }

    /**
     * The reply to a suggestion request from a node this plugin made ask the server, or null when
     * the request came from a node that asks natively and the server's full reply is the vanilla one.
     *
     * <p>A vanilla client completes entity and profile arguments itself. When such a node is made to
     * ask the server, the server's reply would also carry what every sibling suggests on the server,
     * for example {@code ~ ~ ~} for coordinates the client completes from where it looks. So the
     * reply holds only what the name arguments suggest, computed as Brigadier computes it.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    synchronized CompletableFuture<Suggestions> localNameSuggestions(
            String buffer, Object source, Predicate<SuggestionProvider<?>> asksServer) {
        if (dispatcher == null) return null;
        StringReader reader = new StringReader(buffer);
        if (reader.canRead() && reader.peek() == '/') reader.skip();
        ParseResults<Object> parse = ((CommandDispatcher<Object>) dispatcher).parse(reader, source);
        int cursor = buffer.length();
        CommandContextBuilder<Object> context = parse.getContext();
        SuggestionContext<Object> position = context.findSuggestionContext(cursor);
        List<ArgumentCommandNode<Object, ?>> names = new ArrayList<>();
        for (CommandNode<Object> child : position.parent.getChildren()) {
            if (!child.canUse(source) || !(child instanceof ArgumentCommandNode<Object, ?> argument)) continue;
            SuggestionProvider<?> provider = argument.getCustomSuggestions();
            if (provider instanceof AliasSuggestions alias) {
                if (alias.provider == null) {
                    if (alias.completesNames) names.add(argument);
                    continue;
                }
                provider = alias.provider;
            }
            if (provider != null && asksServer.test(provider)) return null;
        }
        if (names.isEmpty()) return null;
        int start = Math.min(position.startPos, cursor);
        String lower = buffer.toLowerCase(Locale.ROOT);
        CompletableFuture<Suggestions>[] futures = new CompletableFuture[names.size()];
        for (int i = 0; i < futures.length; i++) {
            try {
                futures[i] = names.get(i).listSuggestions(context.build(buffer), new SuggestionsBuilder(buffer, lower, start));
            } catch (CommandSyntaxException ignored) {
                futures[i] = Suggestions.empty();
            }
        }
        return CompletableFuture.allOf(futures).thenApply(ignored ->
                Suggestions.merge(buffer, Arrays.stream(futures).map(CompletableFuture::join).toList()));
    }

    /** Vanilla's name filter: the input starts the text, or starts it after a '.' or '_'. */
    static boolean matchesSubStr(String input, String text) {
        for (int i = 0; !text.startsWith(input, i); i++) {
            int dot = text.indexOf('.', i), underscore = text.indexOf('_', i);
            if (Math.max(dot, underscore) < 0) return false;
            i = dot >= 0 && underscore >= 0 ? Math.min(dot, underscore) : Math.max(dot, underscore);
        }
        return true;
    }

    /**
     * The native suggestions, with every account name the viewer sees as a nickname replaced by
     * that nickname. Only names the native provider offers are replaced, so a provider's own filter
     * (only operators for {@code /deop}, for example) still applies, and the typed text is matched
     * against nicknames the way vanilla matches names, never against the hidden account names.
     */
    private static final class AliasSuggestions implements SuggestionProvider<Object> {
        final ArgumentType<Object> original;
        final SuggestionProvider<Object> provider;
        final Function<Object, NameIndex> index;
        /** Whether the client completes this argument itself from its player list. */
        final boolean completesNames;
        /** The crosshair entity as the client reports it, for arguments that accept any entity. */
        final Function<Object, String> selected;

        AliasSuggestions(
                ArgumentType<Object> original,
                SuggestionProvider<Object> provider,
                Function<Object, NameIndex> index,
                boolean completesNames,
                Function<Object, String> selected) {
            this.original = original;
            this.provider = provider;
            this.index = index;
            this.completesNames = completesNames;
            this.selected = selected;
        }

        private CompletableFuture<Suggestions> nativeSuggestions(
                CommandContext<Object> context, SuggestionsBuilder builder)
                throws CommandSyntaxException {
            return provider == null
                    ? original.listSuggestions(context, builder)
                    : provider.getSuggestions(context, builder);
        }

        @Override
        public CompletableFuture<Suggestions> getSuggestions(
                CommandContext<Object> context, SuggestionsBuilder builder)
                throws CommandSyntaxException {
            CompletableFuture<Suggestions> actual = nativeSuggestions(context, builder);
            String remaining = builder.getRemaining();
            if (remaining.startsWith("@")) return actual;
            Object source = context.getSource();
            NameIndex names = index.apply(source);
            Map<String, String> renamed = names.visibleNicknames();
            // The native server provider can include vanished accounts that the
            // client no longer has in its player list. Keep custom providers intact.
            boolean hideAccounts = completesNames && names.hasHiddenAccounts();
            boolean quoted = !remaining.isEmpty() && StringReader.isQuotedStringStart(remaining.charAt(0));
            String entity = selected == null || quoted ? null : selected.apply(source);
            if (renamed.isEmpty() && entity == null && !hideAccounts) return actual;
            // Every name the provider offers, so a nickname is found by its own text.
            CompletableFuture<Suggestions> offered =
                    renamed.isEmpty()
                            ? Suggestions.empty()
                            : remaining.isEmpty()
                                    ? actual
                                    : nativeSuggestions(context, new SuggestionsBuilder(
                                            builder.getInput().substring(0, builder.getStart()), builder.getStart()));
            String typed = NameIndex.key(AliasArgumentType.suggestionPrefix(remaining));
            StringRange range = StringRange.between(builder.getStart(), builder.getInput().length());
            return actual.thenCombine(offered, (nativeResult, all) -> {
                List<Suggestion> result = new ArrayList<>();
                for (Suggestion suggestion : nativeResult.getList()) {
                    String name = unquote(suggestion.getText());
                    if (!renamed.containsKey(lower(name)) && !(hideAccounts && names.hiddenAccount(name)))
                        result.add(suggestion);
                }
                for (Suggestion suggestion : all.getList()) {
                    String preferred = renamed.get(lower(unquote(suggestion.getText())));
                    if (preferred != null && matchesSubStr(typed, NameIndex.key(preferred)))
                        result.add(new Suggestion(range, AliasArgumentType.suggestion(preferred, remaining), suggestion.getTooltip()));
                }
                if (entity != null && matchesSubStr(lower(remaining), lower(entity)))
                    result.add(new Suggestion(range, entity));
                return Suggestions.create(builder.getInput(), result);
            });
        }

        private static String lower(String text) {
            return text.toLowerCase(Locale.ROOT);
        }

        private static String unquote(String text) {
            return text.length() > 1 && text.startsWith("\"") && text.endsWith("\"")
                    ? text.substring(1, text.length() - 1)
                    : text;
        }
    }
}
