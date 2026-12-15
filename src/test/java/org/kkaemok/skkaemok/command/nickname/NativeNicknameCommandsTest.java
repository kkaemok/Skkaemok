package org.kkaemok.skkaemok.command.nickname;

import com.mojang.brigadier.*;
import com.mojang.brigadier.arguments.*;
import com.mojang.brigadier.tree.*;
import net.kyori.adventure.text.Component;
import org.junit.jupiter.api.*;
import org.kkaemok.skkaemok.name.NameIndex;

import java.util.*;

import static com.mojang.brigadier.builder.LiteralArgumentBuilder.literal;
import static com.mojang.brigadier.builder.RequiredArgumentBuilder.argument;
import static org.junit.jupiter.api.Assertions.*;

/** Opt-in fixtures run the actual Paper argument implementations, not imitation parsers. */
class NativeNicknameCommandsTest {
    private static final UUID STEVE=UUID.fromString("12345678-1234-1234-1234-123456789abc");
    @BeforeAll static void setup() throws Exception {
        Assumptions.assumeTrue(Boolean.getBoolean("skkaemok.nativeCommands"));
        Class.forName("net.minecraft.SharedConstants").getMethod("tryDetectVersion").invoke(null);
        Class.forName("net.minecraft.server.Bootstrap").getMethod("bootStrap").invoke(null);
    }
    @SuppressWarnings("unchecked") private ArgumentType<Object> nativeType(String name,String factory) throws Exception {
        return (ArgumentType<Object>)Class.forName("net.minecraft.commands.arguments."+name).getMethod(factory).invoke(null);
    }
    private NameIndex names(boolean alice) {
        String name=alice?"깨묵 이름":"Other";
        return new NameIndex(List.of(new NameIndex.Identity(STEVE,"Steve",name,Set.of(name,"깨묵"),Component.text(name),true)));
    }
    @Test void nativeResultTypesSelectorsAndFakeScoreHoldersSurviveAliasParsing() throws Exception {
        for(var type:List.of(nativeType("EntityArgument","entities"),nativeType("GameProfileArgument","gameProfile"),nativeType("ScoreHolderArgument","scoreHolders"))) {
            var alias=new AliasArgumentType<>(type,input->names(true).aliasAccount(input));
            Object nativeResult=type.parse(new StringReader("Steve"));
            StringReader reader=new StringReader("\"깨묵 이름\" next");
            assertEquals(nativeResult.getClass(),alias.parse(reader).getClass()); assertEquals(" next",reader.getRemaining());
            for(String selector:List.of("@a","@p","@r","@s")) {
                StringReader source=new StringReader(selector), next=new StringReader(selector);
                Object expected;
                try { expected=type.parse(source); }
                catch (com.mojang.brigadier.exceptions.CommandSyntaxException error) {
                    var actual=assertThrows(com.mojang.brigadier.exceptions.CommandSyntaxException.class,()->alias.parse(next));
                    assertEquals(error.getMessage(),actual.getMessage()); continue;
                }
                assertEquals(expected.getClass(),alias.parse(next).getClass()); assertEquals(source.getCursor(),next.getCursor());
            }
        }
        var holder=new AliasArgumentType<>(nativeType("ScoreHolderArgument","scoreHolders"),input->names(true).aliasAccount(input));
        for(String input:List.of("*","#counter","fake-holder","@e[type=zombie,limit=1]")) {
            StringReader reader=new StringReader(input); assertNotNull(holder.parse(reader)); assertEquals(input.length(),reader.getCursor());
        }
    }
    @Test void authoritativeTreeResolvesAliasesAndPreservesExecutionAndRedirects() throws Exception {
        CommandDispatcher<Object> dispatcher=new CommandDispatcher<>();
        ArgumentType<Object> entity=nativeType("EntityArgument","entities");
        var give=dispatcher.register(literal("give").then(argument("targets",entity).then(argument("item",StringArgumentType.greedyString())
                .suggests((context,builder)->builder.suggest("minecraft:stone").buildFuture()).executes(context->7))));
        dispatcher.register(literal("alias").redirect(give));
        dispatcher.register(literal("execute").then(literal("as").then(argument("targets",entity).then(literal("run").redirect(dispatcher.getRoot())))));
        var adapter=new NativeBrigadierAdapter();
        adapter.install(dispatcher.getRoot(),source->names(!"Bob".equals(source)),ignored->{});
        assertSame(give,dispatcher.getRoot().getChild("alias").getRedirect());
        for(String command:List.of("give 깨묵 minecraft:stone","give \"깨묵 이름\" minecraft:stone","give Steve minecraft:stone",
                "alias 깨묵 minecraft:stone","execute as 깨묵 run give Steve minecraft:stone")) {
            var result=dispatcher.parse(command,"Alice"); assertFalse(result.getReader().canRead(),command+result.getExceptions()); assertTrue(result.getExceptions().isEmpty(),command);
            assertEquals(7,dispatcher.execute(result));
        }
        var completed=dispatcher.getCompletionSuggestions(dispatcher.parse("give \"깨묵 이름\" ","Alice")).join();
        assertEquals(List.of("minecraft:stone"),completed.getList().stream().map(com.mojang.brigadier.suggestion.Suggestion::getText).toList());
        String selectorCommand="give @e[type=zombie,limit=1] minecraft:stone";
        var wrappedSelector=dispatcher.parse(selectorCommand,"Alice");
        adapter.restore();
        var nativeSelector=dispatcher.parse(selectorCommand,"Alice");
        assertEquals(nativeSelector.getReader().getCursor(),wrappedSelector.getReader().getCursor());
        assertEquals(nativeSelector.getExceptions().values().stream().map(Exception::getMessage).toList(),
                wrappedSelector.getExceptions().values().stream().map(Exception::getMessage).toList());
        assertSame(entity,((ArgumentCommandNode<?,?>)give.getChild("targets")).getType());
    }
    @Test void viewerSpecificSourceReachesNativeAliasParser() throws Exception {
        CommandDispatcher<Object> dispatcher=new CommandDispatcher<>();
        java.util.concurrent.atomic.AtomicReference<Object> selected=new java.util.concurrent.atomic.AtomicReference<>();
        dispatcher.register(literal("target").then(argument("player",nativeType("EntityArgument","players")).executes(context->{selected.set(context.getArgument("player",Object.class));return 1;})));
        var adapter=new NativeBrigadierAdapter(); adapter.install(dispatcher.getRoot(),source->names("Alice".equals(source)),ignored->{});
        assertEquals(1,dispatcher.execute("target \"깨묵 이름\"","Alice"));
        Object alice=selected.get();
        assertEquals("Steve",playerName(alice));
        dispatcher.execute("target \"깨묵 이름\"","Bob");
        assertEquals("깨묵 이름",playerName(selected.get()));
        adapter.restore();
    }

    @Test void longAliasesCompleteAndExecuteThroughTheNativeArgumentTree() throws Exception {
        String longName = "TheLegendaryPlayerOfEclipse";
        String quoted = "전설의 \"Moon\" Warrior 👩‍🚀";
        UUID alex = UUID.randomUUID();
        CommandDispatcher<Object> dispatcher = new CommandDispatcher<>();
        var entity = nativeType("EntityArgument", "player");
        dispatcher.register(literal("tp").then(argument("target", entity).executes(context ->
                "Steve".equals(playerName(context.getArgument("target", Object.class))) ? 1 : 0)));
        dispatcher.register(literal("give").then(argument("target", nativeType("EntityArgument", "players"))
                .then(argument("item", StringArgumentType.greedyString()).executes(context ->
                        "Steve".equals(playerName(context.getArgument("target", Object.class))) ? 1 : 0))));
        var adapter = new NativeBrigadierAdapter();
        adapter.install(dispatcher.getRoot(), source -> new NameIndex(List.of(
                new NameIndex.Identity(STEVE, "Steve", longName, Set.of(longName, quoted),
                        Component.text(longName), !"Hidden".equals(source)),
                new NameIndex.Identity(alex, "Alex", quoted,
                        "Duplicate".equals(source) ? Set.of(longName, quoted) : Set.of(),
                        Component.text(quoted), "Duplicate".equals(source)))), ignored -> {});
        assertEquals(1, dispatcher.execute("tp " + longName, "Alice"));
        assertEquals(1, dispatcher.execute("give " + longName + " minecraft:diamond", "Alice"));
        assertEquals(1, dispatcher.execute("tp " + AliasArgumentType.suggestion(quoted, ""), "Alice"));
        assertEquals(1, dispatcher.execute("tp Steve", "Hidden"));
        assertThrows(com.mojang.brigadier.exceptions.CommandSyntaxException.class,
                () -> dispatcher.execute("tp " + longName, "Duplicate"));
        assertThrows(com.mojang.brigadier.exceptions.CommandSyntaxException.class,
                () -> dispatcher.execute("tp " + longName, "Hidden"));
        adapter.restore();
        adapter.install(dispatcher.getRoot(), source -> new NameIndex(List.of(
                new NameIndex.Identity(STEVE, "Steve", longName, Set.of(longName), Component.text(longName),
                        !"Hidden".equals(viewer(source))))), ignored -> {});
        assertEquals(List.of(longName), texts(dispatcher, "tp TheLeg", source("Alice", "Steve")));
        assertEquals(List.of(), texts(dispatcher, "tp TheLeg", source("Hidden", "Steve")));
        adapter.restore();
    }

    @Test void nicknamesReplaceOnlyTheNamesTheNativeProviderOffers() throws Exception {
        UUID alex = UUID.randomUUID();
        CommandDispatcher<Object> dispatcher = new CommandDispatcher<>();
        // Like /deop: the provider offers operators only, filtered by the typed prefix.
        dispatcher.register(literal("deop").then(argument("targets", nativeType("GameProfileArgument", "gameProfile"))
                .suggests((context, builder) -> {
                    if ("steve".startsWith(builder.getRemainingLowerCase())) builder.suggest("Steve");
                    return builder.buildFuture();
                }).executes(context -> 1)));
        var adapter = new NativeBrigadierAdapter();
        adapter.install(dispatcher.getRoot(), source -> new NameIndex(List.of(
                new NameIndex.Identity(STEVE, "Steve", "Knight", Set.of("Knight"), Component.text("Knight"), true),
                new NameIndex.Identity(alex, "Alex", "Sir Alex", Set.of("Sir Alex"), Component.text("Sir Alex"), true))), ignored -> {});
        Object viewer = source("Alice", "Steve", "Alex");
        assertEquals(List.of("Knight"), texts(dispatcher, "deop ", viewer));
        assertEquals(List.of("Knight"), texts(dispatcher, "deop kn", viewer));
        assertEquals(List.of(), texts(dispatcher, "deop Ste", viewer), "account names stay hidden");
        assertEquals(List.of(), texts(dispatcher, "deop Sir", viewer), "the provider did not offer Alex");
        adapter.restore();
    }

    @Test void serverCompletionDoesNotReintroduceVanishedAccounts() throws Exception {
        for (String alias : List.of("Sun", "Alex")) {
            var dispatcher = new CommandDispatcher<>();
            dispatcher.register(literal("w").then(argument("targets", nativeType("EntityArgument", "players"))
                    .executes(context -> 1)));
            var adapter = new NativeBrigadierAdapter();
            var index = new NameIndex(List.of(
                    new NameIndex.Identity(STEVE, "Steve", "Sun", Set.of("Sun"), Component.text("Sun"), false),
                    new NameIndex.Identity(UUID.randomUUID(), "Alex", alias, Set.of(alias),
                            Component.text(alias, net.kyori.adventure.text.format.NamedTextColor.RED), true)));
            adapter.install(dispatcher.getRoot(), source -> index, ignored -> {});
            Object viewer = source("Alice", "Steve", "Alex");
            var reply = adapter.localNameSuggestions("/w ", viewer, provider -> true).join().getList().stream()
                    .map(com.mojang.brigadier.suggestion.Suggestion::getText).toList();
            assertFalse(reply.contains("Steve"));
            assertTrue(reply.containsAll(List.of(alias, "@a")));
            assertEquals(List.of(), texts(dispatcher, "w Ste", viewer));
            assertEquals(1, dispatcher.execute("w Steve", viewer));
            adapter.restore();
        }
    }

    @Test void entityNamesMatchLikeVanillaAndOfferTheCrosshairEntity() throws Exception {
        String looked = "2f4ec88d-4a49-378f-8af7-7a1101c5c2c4";
        CommandDispatcher<Object> dispatcher = new CommandDispatcher<>();
        dispatcher.register(literal("kill").then(argument("targets", nativeType("EntityArgument", "entities")).executes(context -> 1)));
        dispatcher.register(literal("msg").then(argument("targets", nativeType("EntityArgument", "players")).executes(context -> 1)));
        var adapter = new NativeBrigadierAdapter();
        adapter.install(dispatcher.getRoot(), source -> new NameIndex(List.of(
                new NameIndex.Identity(STEVE, "Steve", "Night_Bot", Set.of("Night_Bot"), Component.text("x"), true))),
                source -> looked, ignored -> {});
        Object viewer = source("Alice", "Steve", "Gradient_Bot");
        assertEquals(List.of("Gradient_Bot", "Night_Bot"), texts(dispatcher, "kill bot", viewer));
        assertEquals(List.of(), texts(dispatcher, "kill rad", viewer));
        assertEquals(List.of(looked), texts(dispatcher, "kill 2f4e", viewer));
        assertTrue(texts(dispatcher, "kill ", viewer).containsAll(List.of(looked, "@e", "Night_Bot", "Gradient_Bot")));
        assertFalse(texts(dispatcher, "kill ", viewer).contains("Steve"));
        assertFalse(texts(dispatcher, "msg ", viewer).contains(looked), "players-only arguments never list entities");
        assertFalse(texts(dispatcher, "kill @", viewer).contains(looked));
        adapter.restore();
    }

    @Test void repliesToNameArgumentsLeaveSiblingSuggestionsToTheClient() throws Exception {
        CommandDispatcher<Object> dispatcher = new CommandDispatcher<>();
        var entity = nativeType("EntityArgument", "entities");
        dispatcher.register(literal("tp").then(argument("targets", entity).executes(context -> 1))
                .then(argument("location", nativeType("coordinates.Vec3Argument", "vec3")).executes(context -> 1)));
        dispatcher.register(literal("op").then(argument("targets", nativeType("GameProfileArgument", "gameProfile"))
                .suggests((context, builder) -> builder.suggest("Steve").buildFuture()).executes(context -> 1)));
        var adapter = new NativeBrigadierAdapter();
        adapter.install(dispatcher.getRoot(), source -> new NameIndex(List.of(
                new NameIndex.Identity(STEVE, "Steve", "Knight", Set.of("Knight"), Component.text("x"), true))), ignored -> {});
        Object viewer = source("Alice", "Steve");
        assertTrue(texts(dispatcher, "tp ", viewer).contains("~"), "the server's own reply suggests coordinates");
        var reply = adapter.localNameSuggestions("/tp ", viewer, provider -> true).join().getList().stream()
                .map(com.mojang.brigadier.suggestion.Suggestion::getText).toList();
        assertTrue(reply.contains("Knight"));
        assertTrue(reply.contains("@a"));
        assertFalse(reply.contains("~"));
        assertFalse(reply.contains("Steve"));
        assertNull(adapter.localNameSuggestions("/op ", viewer, provider -> true), "native requests keep the full reply");
        adapter.restore();
    }

    @Test void preparingAnExpandedWhisperRedirectDoesNotUninstallTheServerParser() throws Exception {
        var server = new CommandDispatcher<Object>();
        var original = nativeType("EntityArgument", "players");
        var msg = server.register(literal("msg").then(argument("targets", original)
                .then(argument("text", StringArgumentType.greedyString()).executes(context ->
                        "Steve".equals(playerName(context.getArgument("targets", Object.class))) ? 1 : 0))));
        server.register(literal("w").redirect(msg));
        var run = server.register(literal("run").redirect(server.getRoot()));
        var adapter = new NativeBrigadierAdapter();
        adapter.install(server.getRoot(), source -> names(true), ignored -> {});
        var targets = (ArgumentCommandNode<Object, ?>) msg.getChild("targets");
        var provider = targets.getCustomSuggestions();
        // Paper expands an unmapped redirect (e.g. a plugin owns /msg) by attaching
        // the original children to a new literal, rather than cloning the arguments.
        for (int i = 0; i < 2; i++) {
            var client = new CommandDispatcher<Object>();
            var w = client.register(literal("w").then(targets));
            var tell = client.register(literal("tell").then(targets));
            var nested = client.register(literal("nested").then(run));
            adapter.prepareClient(client.getRoot());
            assertSame(client.getRoot(), nested.getChild("run").getRedirect());
            assertSame(server.getRoot(), run.getRedirect());
            var copy = (ArgumentCommandNode<Object, ?>) w.getChild("targets");
            assertNotSame(targets, copy);
            assertSame(copy, tell.getChild("targets"));
            assertSame(original, copy.getType());
            assertNull(copy.getCustomSuggestions());
            assertNotNull(copy.getChild("text"));
            assertSame(provider, targets.getCustomSuggestions());
            assertInstanceOf(AliasArgumentType.class, targets.getType());
            assertEquals(1, server.execute("w 깨묵 hello", "Alice"));
            assertTrue(texts(server, "w ", source("Alice", "Steve")).contains("\"깨묵 이름\""));
        }
        adapter.restore();
        assertSame(original, targets.getType());
        assertNull(targets.getCustomSuggestions());
    }

    @Test void paperWhisperRedirectsUseTheSamePlayerSuggestionsAndParseTheBody() throws Exception {
        CommandDispatcher<Object> dispatcher = new CommandDispatcher<>();
        Class.forName("net.minecraft.server.commands.MsgCommand")
                .getMethod("register", CommandDispatcher.class).invoke(null, dispatcher);
        var adapter = new NativeBrigadierAdapter();
        adapter.install(dispatcher.getRoot(), source -> names(true), ignored -> {});
        Object viewer = source("Alice", "Steve");
        for (String label : List.of("msg", "tell", "w")) {
            String input = "/" + label + " ";
            var suggestions = adapter.localNameSuggestions(input, viewer, provider -> true).join().getList();
            var nick = suggestions.stream().filter(s -> s.getText().equals("\"깨묵 이름\"")).findFirst().orElseThrow();
            assertFalse(suggestions.stream().anyMatch(s -> s.getText().contains("§") || s.getText().equals("Steve")));
            String selected = nick.apply(input).substring(1) + " hello Steve";
            var parsed = dispatcher.parse(selected, viewer);
            assertFalse(parsed.getReader().canRead(), parsed.getExceptions().toString());
            var context = parsed.getContext().getLastChild().build(selected);
            assertEquals("Steve", playerName(context.getArgument("targets", Object.class)));
            assertNotNull(context.getArgument("message", Object.class));
        }
        adapter.restore();
    }

    @Test void playerCompletionsCanBeAppliedAndExecutedWithoutTouchingTrailingText() throws Exception {
        String nick = "Knight of the Eclipse";
        var dispatcher = new CommandDispatcher<>();
        var player = nativeType("EntityArgument", "players");
        var selected = new java.util.concurrent.atomic.AtomicReference<String>();
        for (String label : List.of("msg", "tell", "w", "give", "kick", "plugin:target")) {
            dispatcher.register(literal(label).then(argument("targets", player)
                    .then(argument("rest", StringArgumentType.greedyString()).executes(context -> {
                        selected.set((String) playerName(context.getArgument("targets", Object.class)));
                        return context.getArgument("rest", String.class).equals("unchanged Steve") ? 1 : 0;
                    }))));
        }
        var adapter = new NativeBrigadierAdapter();
        var index = new NameIndex(List.of(new NameIndex.Identity(STEVE, "Steve", nick, Set.of(nick),
                net.kyori.adventure.text.minimessage.MiniMessage.miniMessage()
                        .deserialize("<gradient:red:blue>" + nick + "</gradient>"), true)));
        adapter.install(dispatcher.getRoot(), source -> index, ignored -> {});
        Object viewer = source("Alice", "Steve");
        for (var node : dispatcher.getRoot().getChildren()) {
            String input = node.getName() + " \"Kni";
            var suggestions = dispatcher.getCompletionSuggestions(dispatcher.parse(input, viewer)).join().getList();
            assertEquals(List.of("\"" + nick + "\""), suggestions.stream().map(s -> s.getText()).toList());
            for (String command : List.of(suggestions.getFirst().apply(input), node.getName() + " Steve")) {
                selected.set(null);
                assertEquals(1, dispatcher.execute(command + " unchanged Steve", viewer));
                assertEquals("Steve", selected.get());
            }
        }
        adapter.restore();
    }

    /** Per-keystroke cost with 500 players, against the vanilla tree. Written to build/suggestion-benchmark.txt. */
    @Test void suggestionCostWithFiveHundredPlayers() throws Exception {
        int count = 500;
        List<String> accounts = new ArrayList<>();
        List<NameIndex.Identity> identities = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            String account = "Player" + i;
            String preferred = i % 3 == 0 ? "Knight of the Eclipse " + i : account;
            accounts.add(account);
            identities.add(new NameIndex.Identity(UUID.nameUUIDFromBytes(account.getBytes()), account, preferred,
                    Set.of(preferred), Component.text(preferred), true));
        }
        NameIndex index = new NameIndex(identities);
        CommandDispatcher<Object> dispatcher = new CommandDispatcher<>();
        dispatcher.register(literal("tp").then(argument("targets", nativeType("EntityArgument", "entities")).executes(context -> 1))
                .then(argument("location", nativeType("coordinates.Vec3Argument", "vec3")).executes(context -> 1)));
        Object viewer = source("Alice", accounts.toArray(String[]::new));
        List<String> report = new ArrayList<>();
        int runs = 2000;
        for (String input : List.of("tp ", "tp Pla", "tp kn")) {
            double vanilla = perCall(runs, () -> dispatcher.getCompletionSuggestions(dispatcher.parse(input, viewer)).join());
            var adapter = new NativeBrigadierAdapter();
            adapter.install(dispatcher.getRoot(), source -> index, source -> null, ignored -> {});
            double full = perCall(runs, () -> dispatcher.getCompletionSuggestions(dispatcher.parse(input, viewer)).join());
            double reply = perCall(runs, () -> adapter.localNameSuggestions("/" + input, viewer, provider -> true).join());
            adapter.restore();
            report.add(String.format(Locale.ROOT, "%-8s vanilla %7.3f ms   with nicknames: server pass %7.3f ms + reply %7.3f ms",
                    "/" + input, vanilla, full, reply));
        }
        java.nio.file.Path output = java.nio.file.Path.of(System.getProperty("user.dir"), "suggestion-benchmark.txt");
        java.nio.file.Files.write(output, report);
        report.forEach(System.out::println);
    }

    private static double perCall(int runs, Runnable task) {
        for (int i = 0; i < runs / 4; i++) task.run(); // warm-up
        double[] samples = new double[5];
        for (int s = 0; s < samples.length; s++) {
            long start = System.nanoTime();
            for (int i = 0; i < runs / 5; i++) task.run();
            samples[s] = (System.nanoTime() - start) / 1e6 / (runs / 5);
        }
        Arrays.sort(samples);
        return samples[2];
    }

    private static final Map<Object, String> VIEWERS = Collections.synchronizedMap(new IdentityHashMap<>());

    /** A suggestion source like the server's: it lists online players and coordinates. */
    private static Object source(String viewer, String... players) throws Exception {
        Class<?> type = Class.forName("net.minecraft.commands.SharedSuggestionProvider");
        List<Class<?>> interfaces = new ArrayList<>(List.of(type));
        try {
            interfaces.add(Class.forName("net.minecraft.commands.PermissionSource"));
        } catch (ClassNotFoundException ignored) {
            // 1.21.5 checks SharedSuggestionProvider itself. 26.x uses PermissionSetSupplier.
        }
        Object proxy = java.lang.reflect.Proxy.newProxyInstance(type.getClassLoader(), interfaces.toArray(Class<?>[]::new), (self, method, args) -> {
            if (method.getName().equals("permissions")) return method.getReturnType().getField("ALL_PERMISSIONS").get(null);
            if (method.getName().equals("getOnlinePlayerNames")) return List.of(players);
            if (method.getName().startsWith("hasPermission")) return true; // an operator, who may use selectors
            if (method.isDefault()) return java.lang.reflect.InvocationHandler.invokeDefault(self, method, args);
            return switch (method.getName()) {
                case "equals" -> self == args[0];
                case "hashCode" -> System.identityHashCode(self);
                case "toString" -> viewer;
                default -> {
                    Class<?> result = method.getReturnType();
                    if (result == boolean.class) yield false;
                    if (result == Set.class) yield Set.of();
                    if (Collection.class.isAssignableFrom(result)) yield List.of();
                    if (result == java.util.stream.Stream.class) yield java.util.stream.Stream.empty();
                    if (result == java.util.concurrent.CompletableFuture.class) yield com.mojang.brigadier.suggestion.Suggestions.empty();
                    yield null;
                }
            };
        });
        VIEWERS.put(proxy, viewer);
        return proxy;
    }

    private static String viewer(Object source) { return VIEWERS.getOrDefault(source, String.valueOf(source)); }

    private static List<String> texts(CommandDispatcher<Object> dispatcher, String command, Object source) {
        return dispatcher.getCompletionSuggestions(dispatcher.parse(command, source)).join().getList().stream()
                .map(com.mojang.brigadier.suggestion.Suggestion::getText).toList();
    }
    private static Object playerName(Object selector) {
        try {
            var field=selector.getClass().getDeclaredField("playerName"); field.setAccessible(true); return field.get(selector);
        } catch (ReflectiveOperationException ex) {
            throw new AssertionError(ex);
        }
    }
}
