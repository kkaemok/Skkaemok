package org.kkaemok.skkaemok.command.nickname;

import com.destroystokyo.paper.event.brigadier.AsyncPlayerSendCommandsEvent;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.*;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDeclareCommands;
import com.mojang.brigadier.tree.CommandNode;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.server.ServerLoadEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.kkaemok.skkaemok.name.NameSnapshots;

import com.destroystokyo.paper.event.brigadier.AsyncPlayerSendSuggestionsEvent;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import org.bukkit.event.player.PlayerQuitEvent;

import java.lang.reflect.Method;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.logging.Level;

public final class NicknameCommands implements Listener, AutoCloseable {
    private final JavaPlugin plugin;
    private final NameSnapshots names;
    private final NativeBrigadierAdapter adapter = new NativeBrigadierAdapter();
    private final NicknameCommandTree transformer = new NicknameCommandTree();
    private CommandNode<?> root;
    private volatile boolean active;
    private volatile boolean closed;
    private final PacketListenerAbstract packets = new PacketListenerAbstract(PacketListenerPriority.HIGHEST) {
        @Override public void onPacketSend(PacketSendEvent event) {
            if (closed || event.isCancelled() || event.getUser() == null || event.getPacketType() != PacketType.Play.Server.DECLARE_COMMANDS) return;
            UUID viewer = event.getUser().getUUID();
            NicknameCommandTree.Needs needs = viewer == null ? NicknameCommandTree.Needs.NONE : trees.record(viewer);
            if (!needs.nicknames()) return;
            if (!active) needs = new NicknameCommandTree.Needs(true, false, false);
            WrapperPlayServerDeclareCommands packet = new WrapperPlayServerDeclareCommands(event);
            var original = packet.getNodes();
            var rewritten = transformer.transform(original, postEffectsLocal(), needs);
            if (original != rewritten) { packet.setNodes(rewritten); event.markForReEncode(true); }
        }
    };
    /** What each viewer's command tree was last built for. */
    private final CommandTreeNeeds trees;
    private final Consumer<Set<UUID>> namesChanged = this::namesChanged;
    private final Predicate<SuggestionProvider<?>> asksServer = asksServer();
    /** The server's {@code ServerPlayer#createCommandSourceStack}, found once per player class. */
    private static final ClassValue<Method[]> COMMAND_SOURCE = new ClassValue<>() {
        @Override protected Method[] computeValue(Class<?> type) {
            try {
                Method handle = type.getMethod("getHandle");
                return new Method[] {handle, handle.getReturnType().getMethod("createCommandSourceStack")};
            } catch (NoSuchMethodException ex) {
                return null;
            }
        }
    };

    public NicknameCommands(JavaPlugin plugin, NameSnapshots names) {
        this.plugin = plugin;
        this.names = names;
        this.trees = new CommandTreeNeeds(names::forViewer);
    }

    private static boolean postEffectsLocal() {
        return PacketEvents.getAPI().getServerManager().getVersion().isNewerThanOrEquals(ServerVersion.V_26_3);
    }

    /** Whether the client asks the server for a provider's suggestions, as the server serializes it. */
    private static Predicate<SuggestionProvider<?>> asksServer() {
        try {
            Method name = Class.forName("net.minecraft.commands.synchronization.SuggestionProviders")
                    .getMethod("getName", SuggestionProvider.class);
            return provider -> {
                try {
                    return !NicknameCommandTree.localProvider(String.valueOf(name.invoke(null, provider)), postEffectsLocal());
                } catch (ReflectiveOperationException ex) {
                    return true;
                }
            };
        } catch (ReflectiveOperationException | LinkageError ex) {
            // Unknown server internals: treat every provider as asking, so replies stay as built.
            return provider -> true;
        }
    }

    public void start() {
        // The server can still suggest real accounts if native alias parsing is unavailable.
        // Never let the client enumerate synthetic profile names as a fallback.
        Bukkit.getPluginManager().registerEvents(this, plugin);
        PacketEvents.getAPI().getEventManager().registerListener(packets);
        names.addListener(namesChanged);
        try {
            com.mojang.brigadier.arguments.ArgumentType.class.getMethod("parse", com.mojang.brigadier.StringReader.class, Object.class);
        } catch (NoSuchMethodException ex) {
            plugin.getLogger().warning("Nickname command aliases require a server with source-aware Brigadier parsing. Native commands remain available; update Paper to use aliases.");
            return;
        }
        plugin.getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> {
            if (closed) return;
            adapter.restore(); root = event.registrar().getDispatcher().getRoot(); install();
            Bukkit.getScheduler().runTask(plugin, () -> { if (!closed) { install(); refreshClients(); } });
        });
    }

    private void install() {
        if (root == null || closed) return;
        try {
            adapter.install(root, source -> names.forViewer(NativeBrigadierAdapter.viewer(source)), CrosshairTarget::of, text -> {
                if (plugin.getConfig().getBoolean("nickname-commands.debug", false)) plugin.getLogger().info("[NicknameCommands] " + text);
            });
            active = true;
        } catch (RuntimeException ex) {
            active = false;
            adapter.restore();
            plugin.getLogger().log(Level.SEVERE, "Nickname command arguments are unavailable on this server; native commands are retained", ex);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR) public void onLoad(ServerLoadEvent event) { install(); refreshClients(); }
    @EventHandler(priority = EventPriority.HIGHEST) public void onSend(AsyncPlayerSendCommandsEvent<?> event) {
        if (closed) return;
        if (!event.isAsynchronous()) install();
        if (active && (event.isAsynchronous() || !event.hasFiredAsync())) adapter.prepareClient(event.getCommandNode());
    }
    /**
     * Answers a request from a name argument this plugin made ask the server with only what the
     * client would have suggested there itself. Paper drops empty replies; a vanilla client then
     * shows the usage hint, so an empty reply is sent too.
     */
    @EventHandler(priority = EventPriority.LOWEST) public void onSuggestions(AsyncPlayerSendSuggestionsEvent event) {
        if (!active || closed) return;
        NicknameCommandTree.Needs needs = trees.sent(event.getPlayer().getUniqueId());
        if (needs == null || !needs.nicknames()) return;
        try {
            var reply = adapter.localNameSuggestions(event.getBuffer(), commandSource(event.getPlayer()), asksServer);
            if (reply == null) return;
            event.setSuggestions(reply.join());
            event.setCancelled(false);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            debug("Keeping original suggestions after " + ex.getClass().getSimpleName());
        }
    }

    private static Object commandSource(Player player) throws ReflectiveOperationException {
        Method[] methods = COMMAND_SOURCE.get(player.getClass());
        if (methods == null) throw new NoSuchMethodException(player.getClass().getName() + ".getHandle().createCommandSourceStack()");
        return methods[1].invoke(methods[0].invoke(player));
    }

    /** Resends the tree to the changed viewers whose visible nicknames now need a different one. */
    private void namesChanged(Set<UUID> viewers) {
        if (closed) return;
        for (UUID id : trees.changed(viewers)) {
            Player player = Bukkit.getPlayer(id);
            if (player != null) player.updateCommands();
        }
    }

    @EventHandler(priority = EventPriority.MONITOR) public void onQuit(PlayerQuitEvent event) { trees.forget(event.getPlayer().getUniqueId()); }

    private void debug(String text) {
        if (plugin.getConfig().getBoolean("nickname-commands.debug", false)) plugin.getLogger().info("[NicknameCommands] " + text);
    }

    private void refreshClients() { Bukkit.getOnlinePlayers().forEach(Player::updateCommands); }

    @Override public void close() {
        closed = true; active = false;
        names.removeListener(namesChanged);
        PacketEvents.getAPI().getEventManager().unregisterListener(packets);
        HandlerList.unregisterAll(this);
        adapter.restore(); root = null;
        refreshClients();
    }
}
