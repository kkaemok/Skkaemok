package org.kkaemok.skkaemok.appearance;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import org.bukkit.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.plugin.*;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitScheduler;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.kkaemok.skkaemok.chat.*;
import org.kkaemok.skkaemok.display.NametagManager;
import org.kkaemok.skkaemok.event.*;
import org.kkaemok.skkaemok.name.*;
import org.kkaemok.skkaemok.skin.*;
import org.kkaemok.skkaemok.storage.*;
import org.kkaemok.skkaemok.tablist.TablistNameManager;
import org.mockito.MockedStatic;

import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Logger;

class AppearanceServiceTest {
    @TempDir Path folder;
    private MockedStatic<Bukkit> bukkit;
    private JavaPlugin plugin;
    private YamlConfiguration config;
    private NameManager names;
    private ChatNameManager chat;
    private ChatNameStorage chatStorage;
    private TablistNameManager tabs;
    private SkinManager skins;
    private SkinService skinService;
    private ChatNameService chatService;
    private NametagManager renderer;
    private NameSnapshots snapshots;
    private PluginManager events;
    private AppearanceService service;
    private AppearanceStorage storage;
    private final AtomicLong now = new AtomicLong(1000);
    private final UUID target = UUID.randomUUID(), viewer = UUID.randomUUID();
    private final AppearanceScope global = new AppearanceScope(target, null),
            personal = new AppearanceScope(target, viewer);
    private final List<Event> fired = new ArrayList<>();

    @BeforeEach
    void setup() throws Exception {
        plugin = mock(JavaPlugin.class);
        config = new YamlConfiguration();
        when(plugin.getConfig()).thenReturn(config);
        when(plugin.getLogger()).thenReturn(Logger.getAnonymousLogger());
        ViewerNameManager viewerNames = new ViewerNameManager(mock(ViewerNameStorage.class));
        names = new NameManager(mock(NameStorage.class), viewerNames);
        chatStorage = mock(ChatNameStorage.class);
        chat = new ChatNameManager(chatStorage, viewerNames);
        tabs = new TablistNameManager(mock(TablistNameStorage.class), viewerNames);
        skins = new SkinManager(mock(SkinStorage.class), mock(ViewerSkinStorage.class));
        skinService = mock(SkinService.class);
        chatService = mock(ChatNameService.class);
        renderer = mock(NametagManager.class);
        snapshots = mock(NameSnapshots.class);
        doAnswer(
                        call -> {
                            call.getArgument(0, Runnable.class).run();
                            return null;
                        })
                .when(snapshots)
                .batch(any());
        when(snapshots.forViewer(any())).thenReturn(new NameIndex(List.of()));
        doAnswer(
                        call -> {
                            skins.store(
                                    call.getArgument(0), call.getArgument(1), call.getArgument(2));
                            return null;
                        })
                .when(skinService)
                .commitSkin(any(), nullable(UUID.class), nullable(SkinData.class));
        events = mock(PluginManager.class);
        doAnswer(
                        call -> {
                            fired.add(call.getArgument(0));
                            return null;
                        })
                .when(events)
                .callEvent(any());
        bukkit = mockStatic(Bukkit.class);
        bukkit.when(Bukkit::isPrimaryThread).thenReturn(true);
        bukkit.when(Bukkit::getPluginManager).thenReturn(events);
        bukkit.when(Bukkit::getScheduler).thenReturn(mock(BukkitScheduler.class));
        storage = new AppearanceStorage(folder);
        service = create();
    }

    private AppearanceService create() throws Exception {
        return new AppearanceService(
                plugin,
                names,
                chat,
                tabs,
                skins,
                skinService,
                chatService,
                renderer,
                snapshots,
                storage,
                now::get);
    }

    private Player online(UUID id) {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(id);
        bukkit.when(() -> Bukkit.getPlayer(id)).thenReturn(player);
        return player;
    }

    @AfterEach
    void cleanup() {
        if (service != null) service.close();
        if (bukkit != null) bukkit.close();
    }

    @Test
    void unifiedNickChangesThreeChannelsAndRefreshesOnlyOnce() {
        Player player = online(target);
        assertTrue(service.setNickname(global, "깨묵", null).success());
        Appearance actual = service.capture(global);
        assertEquals("깨묵", actual.nametag());
        assertEquals("깨묵", actual.chat());
        assertEquals("깨묵", actual.tablist());
        verify(renderer, times(1)).updateForAllViewers(player);
        verify(chatService).applyStoredChatName(player);
        assertEquals(2, fired.size());
        var before = (AppearanceChangeEvent) fired.get(0);
        assertEquals(
                Set.of(AppearanceField.NAMETAG, AppearanceField.CHAT, AppearanceField.TABLIST),
                before.getFields());
        assertNull(before.getPrevious().nametag());
        assertEquals("깨묵", ((AppearanceChangedEvent) fired.get(1)).getCurrent().chat());
    }

    @Test
    void viewerBatchDoesNotTouchGlobalOrOtherViewers() {
        Player player = online(target), recipient = online(viewer);
        service.setNickname(global, "Global", null);
        clearInvocations(renderer);
        service.setNickname(personal, "Private", null);
        assertEquals("Global", service.capture(global).nametag());
        assertEquals("Private", service.capture(personal).nametag());
        assertNull(service.capture(new AppearanceScope(target, UUID.randomUUID())).nametag());
        verify(renderer, times(1)).updateForViewer(player, recipient);
        verify(renderer, never()).updateForAllViewers(any());
    }

    @Test
    void invalidBatchDoesNotPartiallyWriteAnyChannelOrSkin() {
        Appearance before = service.capture(global);
        SkinData skin = new SkinData("texture", "signature", "test", 0);
        var result =
                service.apply(
                        global,
                        new Appearance("x".repeat(NameValidation.MAX_LENGTH + 1), "Chat", "Tab", skin),
                        null);
        assertEquals(ChangeResult.Status.TOO_LONG, result.status());
        assertEquals(before, service.capture(global));
        assertTrue(fired.isEmpty());
        verifyNoInteractions(renderer, skinService);
    }

    @Test
    void fullNicknameSurvivesViewerResetAndTemporaryExpiryWithoutChangingSkin() {
        String longName = "<gradient:red:blue>긴 이름 👩‍🚀 " + "A".repeat(100) + "</gradient>";
        SkinData skin = new SkinData("texture", "signature", "test", 0);
        skins.store(target, viewer, skin);
        assertTrue(service.setNickname(global, longName, null).success());
        assertEquals(new Appearance(longName, longName, longName, null), service.capture(global));

        assertTrue(service.setNickname(personal, "Private", null).success());
        assertTrue(service.setNickname(personal, "Temporary", Duration.ofSeconds(2)).success());
        now.addAndGet(3000);
        service.expire();
        assertEquals(new Appearance("Private", "Private", "Private", skin), service.capture(personal));

        assertTrue(service.setNickname(personal, null, null).success());
        assertEquals(new Appearance(null, null, null, skin), service.capture(personal));
        assertEquals(longName, service.capture(global).nametag());
    }

    @Test
    void cancellationRejectsTheCompleteBatchAndDoesNotCreateATemporaryLease() {
        doAnswer(
                        call -> {
                            Event event = call.getArgument(0);
                            if (event instanceof AppearanceChangeEvent change)
                                change.setCancelled(true);
                            return null;
                        })
                .when(events)
                .callEvent(any());
        assertEquals(
                ChangeResult.Status.CANCELLED,
                service.setNickname(global, "Cancelled", Duration.ofSeconds(5)).status());
        assertEquals(Appearance.EMPTY, service.capture(global));
        assertEquals(0, service.temporaryFields(global));
    }

    @Test
    void completeSkinBatchDelegatesOneProfileRefreshAfterNamesAreWritten() {
        online(target);
        SkinData skin = new SkinData("texture", "signature", "test", 0);
        doAnswer(
                        call -> {
                            assertEquals("Nick", names.raw(target, null));
                            assertEquals("Chat", chat.raw(target, null));
                            assertEquals("Tab", tabs.raw(target, null));
                            skins.store(target, null, call.getArgument(2));
                            return null;
                        })
                .when(skinService)
                .commitSkin(eq(target), isNull(), any());
        assertTrue(
                service.apply(global, new Appearance("Nick", "Chat", "Tab", skin), null).success());
        verify(skinService, times(1)).commitSkin(target, null, skin);
        verifyNoInteractions(renderer);
        assertSame(skin, skins.raw(target, null));
    }

    @Test
    void duplicateAndReservedAliasPoliciesExplainRejectedChanges() {
        assertEquals(
                ChangeResult.Status.RESERVED_ALIAS,
                service.setNickname(global, "@a", null).status());
        config.set("names.reject-reserved-aliases", false);
        assertTrue(service.setNickname(global, "@a", null).success());
        config.set("names.reject-ambiguous-aliases", true);
        var identity =
                new NameIndex.Identity(
                        UUID.randomUUID(),
                        "Other",
                        "Other",
                        Set.of("Other"),
                        net.kyori.adventure.text.Component.text("Other"),
                        true);
        when(snapshots.forViewer(null)).thenReturn(new NameIndex(List.of(identity)));
        assertEquals(
                ChangeResult.Status.AMBIGUOUS_ALIAS,
                service.setNickname(global, "Other", null).status());
        assertEquals("@a", service.capture(global).nametag());
    }

    @Test
    void controlsAndInvisibleNamesAreRejected() {
        for (String name : List.of("line\nbreak", "\u200B", "\u200Bname", "<red></red>"))
            assertEquals(
                    ChangeResult.Status.INVALID_NAME,
                    service.setNickname(global, name, null).status(),
                    name);
    }

    @Test
    void expiryRestoresOnlyFieldsStillOwnedByTheTemporaryChange() {
        service.setNickname(global, "Base", null);
        service.setNickname(global, "Temporary", Duration.ofSeconds(10));
        service.setName(global, NameChannel.CHAT, "NewChat");
        now.addAndGet(11000);
        service.expire();
        assertEquals("Base", service.capture(global).nametag());
        assertEquals("NewChat", service.capture(global).chat());
        assertEquals("Base", service.capture(global).tablist());
    }

    @Test
    void overlappingTemporaryChangesNeverResurrectAnExpiredOlderLayer() {
        service.setNickname(global, "Base", null);
        service.setNickname(global, "First", Duration.ofSeconds(10));
        now.addAndGet(1000);
        service.setNickname(global, "Second", Duration.ofSeconds(20));
        now.set(12000);
        service.expire();
        assertEquals("Second", service.capture(global).nametag());
        now.set(23000);
        service.expire();
        assertEquals("Base", service.capture(global).nametag());
    }

    @Test
    void sameValuePermanentWriteStillCancelsTemporaryRestoration() {
        service.setNickname(global, "Base", null);
        service.setNickname(global, "New", Duration.ofSeconds(10));
        service.setNickname(global, "New", null);
        now.addAndGet(11000);
        service.expire();
        assertEquals("New", service.capture(global).nametag());
        assertEquals(0, service.temporaryFields(global));
    }

    @Test
    void viewerExpiryRestoresInheritanceOfTheCurrentGlobalName() {
        service.setNickname(global, "Base", null);
        service.setNickname(personal, "Private", Duration.ofSeconds(10));
        service.setNickname(global, "NewGlobal", null);
        now.addAndGet(11000);
        service.expire();
        assertNull(service.capture(personal).nametag());
        assertEquals("NewGlobal", service.capture(global).nametag());
    }

    @Test
    void presetsRoundTripTexturesAndCanApplyToAnOfflineUuid() throws Exception {
        SkinData skin = new SkinData("texture", "signature", "saved", 7);
        service.apply(global, new Appearance("Nick", "Chat", "Tab", skin), null);
        assertTrue(service.savePreset("Knight", global).success());
        var restarted = create();
        var offline = new AppearanceScope(UUID.randomUUID(), null);
        assertTrue(restarted.applyPreset("KNIGHT", offline, null).success());
        Appearance result = restarted.capture(offline);
        assertEquals("Nick", result.nametag());
        assertEquals("signature", result.skin().getSignature());
        assertEquals(List.of("knight"), restarted.presetNames());
        assertEquals(
                ChangeResult.Status.INVALID_NAME, restarted.savePreset("../bad", global).status());
        assertTrue(restarted.deletePreset("knight").success());
        restarted.close();
    }

    @Test
    void crashRecoveryRestoresBaseValuesInsteadOfLeavingTemporaryNamesPermanent() throws Exception {
        service.setNickname(global, "Base", null);
        service.setNickname(global, "Temporary", Duration.ofMinutes(5));
        assertFalse(storage.recovery().isEmpty());
        var restarted = create();
        restarted.start();
        assertEquals("Base", restarted.capture(global).nametag());
        assertTrue(storage.recovery().isEmpty());
        restarted.close();
    }

    @Test
    void malformedPresetDataIsPreservedAndNotSilentlyOverwritten() throws Exception {
        Path file = folder.resolve("appearance-presets.json");
        Files.writeString(file, "{broken");
        assertThrows(java.io.IOException.class, this::create);
        assertEquals("{broken", Files.readString(file));
    }

    @Test
    void invalidDurationDoesNotChangeAnyState() {
        for (Duration duration :
                List.of(
                        Duration.ZERO,
                        Duration.ofSeconds(-1),
                        Duration.ofSeconds(Long.MAX_VALUE),
                        Duration.ofNanos(1)))
            assertEquals(
                    ChangeResult.Status.INVALID_DURATION,
                    service.setNickname(global, "Nick", duration).status());
        assertEquals(Appearance.EMPTY, service.capture(global));
    }

    @Test
    void reentrantPreChangeCannotOverwriteOrPartiallyApplyTheOuterChange() {
        doAnswer(
                        call -> {
                            if (call.getArgument(0) instanceof AppearanceChangeEvent)
                                assertEquals(
                                        ChangeResult.Status.BUSY,
                                        service.setNickname(global, "Inner", null).status());
                            return null;
                        })
                .when(events)
                .callEvent(any());
        assertTrue(service.setNickname(global, "Outer", null).success());
        assertEquals("Outer", service.capture(global).nametag());
    }

    @Test
    void shutdownRestoresSavedStateWithoutSendingPacketsFromADisabledPlugin() {
        service.setNickname(global, "Base", null);
        service.setNickname(global, "Temp", Duration.ofSeconds(10));
        clearInvocations(renderer, skinService);
        service.close();
        assertEquals("Base", service.capture(global).nametag());
        verifyNoInteractions(renderer, skinService);
        assertEquals(
                ChangeResult.Status.CLOSED, service.setNickname(global, "Later", null).status());
    }

    @Test
    void expiryDoesNotOverwriteValuesChangedThroughStorageOrAnotherInternalCaller() {
        service.setNickname(global, "Base", null);
        service.setNickname(global, "Temp", Duration.ofSeconds(1));
        chat.store(target, null, "External");
        now.addAndGet(2000);
        service.expire();
        assertEquals("External", service.capture(global).chat());
        assertEquals("Base", service.capture(global).nametag());
    }

    @Test
    void shorterNewTemporaryLayerRevealsAnOlderLayerThatHasNotExpired() {
        service.setNickname(global, "Base", null);
        service.setNickname(global, "Long", Duration.ofSeconds(10));
        service.setNickname(global, "Short", Duration.ofSeconds(2));
        now.addAndGet(3000);
        service.expire();
        assertEquals("Long", service.capture(global).nametag());
        now.addAndGet(8000);
        service.expire();
        assertEquals("Base", service.capture(global).nametag());
    }

    @Test
    void sameValueSkinResetStillCancelsPendingRemoteWork() {
        assertEquals(ChangeResult.Status.UNCHANGED, service.setSkin(global, null).status());
        verify(skinService).cancelRequest(target, null);
    }

    @Test
    void skinExpiryDoesNotCancelANewerRequestThatIsStillDownloading() {
        SkinData base = new SkinData("base", null, "base", 0),
                temp = new SkinData("temporary", null, "temporary", 0);
        service.setSkin(global, base);
        service.apply(global, new Appearance(null, null, null, temp), Duration.ofSeconds(1));
        clearInvocations(skinService);
        now.addAndGet(2000);
        service.expire();
        verify(skinService, never()).cancelRequest(any(), nullable(UUID.class));
        assertEquals("base", service.capture(global).skin().getValue());
    }

    @Test
    void malformedPresetReloadPreservesTheLoadedPresetsAndOriginalFile() throws Exception {
        service.setNickname(global, "Saved", null);
        service.savePreset("saved", global);
        Files.writeString(folder.resolve("appearance-presets.json"), "{broken");
        assertThrows(java.io.IOException.class, service::reload);
        service.setNickname(global, "Changed", null);
        assertTrue(service.applyPreset("saved", global, null).success());
        assertEquals("Saved", service.capture(global).nametag());
        assertEquals("{broken", Files.readString(folder.resolve("appearance-presets.json")));
    }

    @Test
    void transportFailureIsReportedAndDoesNotEmitAnAppliedEvent() {
        doThrow(new IllegalStateException("transport failed"))
                .when(skinService)
                .commitSkin(any(), nullable(UUID.class), any());
        var result =
                service.apply(
                        global,
                        new Appearance(
                                "Nick", "Chat", "Tab", new SkinData("value", null, "test", 0)),
                        null);
        assertEquals(ChangeResult.Status.APPLY_FAILED, result.status());
        assertEquals(1, fired.size());
        assertInstanceOf(AppearanceChangeEvent.class, fired.getFirst());
    }

    @Test
    void failedPersistenceRollsBackAllInMemoryChannelsWithoutPublishingAnAppliedEvent()
            throws Exception {
        service.setNickname(global, "Base", null);
        fired.clear();
        clearInvocations(renderer);
        doThrow(new java.io.IOException("disk full"))
                .doNothing()
                .when(chatStorage)
                .saveChecked(anyMap());
        assertEquals(
                ChangeResult.Status.STORAGE_ERROR,
                service.setNickname(global, "New", null).status());
        assertEquals(new Appearance("Base", "Base", "Base", null), service.capture(global));
        verifyNoInteractions(renderer);
        assertEquals(1, fired.size());
        assertInstanceOf(AppearanceChangeEvent.class, fired.getFirst());
    }

    @Test
    void aFailedExpiryRetainsRecoveryAndRetriesAfterPersistenceRecovers() throws Exception {
        service.setNickname(global, "Base", null);
        service.setNickname(global, "Temp", Duration.ofSeconds(1));
        now.addAndGet(2000);
        doThrow(new java.io.IOException("temporarily unavailable"))
                .when(chatStorage)
                .saveChecked(anyMap());
        service.expire();
        assertEquals("Temp", service.capture(global).nametag());
        assertFalse(storage.recovery().isEmpty());
        assertTrue(service.temporaryFields(global) > 0);
        doNothing().when(chatStorage).saveChecked(anyMap());
        service.expire();
        assertEquals("Base", service.capture(global).nametag());
        assertTrue(storage.recovery().isEmpty());
    }

    @Test
    void malformedRecoveryIsPreservedEvenWhenFailedStartupIsFollowedByDisable() throws Exception {
        Path file = folder.resolve("temporary-appearances.json");
        Files.writeString(file, "{broken");
        var restarted = create();
        assertThrows(java.io.IOException.class, restarted::start);
        restarted.close();
        assertEquals("{broken", Files.readString(file));
    }

    @Test
    void nicknameCheckCountsTheGlobalValueForEveryViewer() {
        online(target);
        assertFalse(service.hasNickname(global));
        assertFalse(service.hasNickname(personal));
        assertTrue(service.setNickname(personal, "Stranger", null).success());
        assertFalse(service.hasNickname(global));
        assertTrue(service.hasNickname(personal));
        assertTrue(service.setNickname(personal, null, null).success());
        assertTrue(service.setNickname(global, "Knight", null).success());
        assertTrue(service.hasNickname(global));
        assertTrue(service.hasNickname(personal));
        assertTrue(service.hasNickname(new AppearanceScope(target, UUID.randomUUID())));
    }

    @Test
    void lookupByNickMatchesVisibleTextExactlyForTheViewer() {
        Player steve = online(target), alex = online(UUID.randomUUID()), bob = online(UUID.randomUUID()),
                carl = online(UUID.randomUUID());
        when(carl.getName()).thenReturn("Carl");
        bukkit.when(Bukkit::getOnlinePlayers).thenReturn(List.of(steve, alex, bob, carl));
        AppearanceScope alexScope = new AppearanceScope(alex.getUniqueId(), null);
        AppearanceScope bobForViewer = new AppearanceScope(bob.getUniqueId(), viewer);
        assertTrue(service.setNickname(global, "&aKnight", null).success());
        assertTrue(service.setNickname(alexScope, "<gradient:#fe1010:#1550ee>Knight</gradient>", null).success());
        assertTrue(service.setNickname(bobForViewer, "Knight", null).success());

        assertEquals(List.of(steve, alex), service.playersWithNickname("Knight", null));
        assertEquals(List.of(steve, alex), service.playersWithNickname("<red>Knight", null));
        assertEquals(List.of(steve, alex, bob), service.playersWithNickname("Knight", viewer));
        assertEquals(List.of(), service.playersWithNickname("knight", null), "case-sensitive");
        assertEquals(List.of(), service.playersWithNickname("Knigh", null), "exact");
        assertEquals(List.of(carl), service.playersWithNickname("Carl", null), "account name without a nick");
        assertEquals(List.of(), service.playersWithNickname(null, null));
    }

    @Test
    void resetForAllViewersClearsOnlyViewerOverridesInOneSnapshotUpdate() {
        Player player = online(target);
        UUID second = UUID.randomUUID(), timed = UUID.randomUUID();
        Player viewerOne = online(viewer), viewerTwo = online(second), viewerThree = online(timed);
        SkinData skin = new SkinData("texture", "signature", "test", 1);
        assertTrue(service.setNickname(global, "Knight", null).success());
        assertTrue(service.setNickname(personal, "Stranger", null).success());
        assertTrue(service.setName(new AppearanceScope(target, second), NameChannel.CHAT, "Sir").success());
        assertTrue(service.setNickname(new AppearanceScope(target, timed), "Brief", Duration.ofSeconds(30)).success());
        assertTrue(service.setSkin(personal, skin).success());
        clearInvocations(renderer, snapshots);

        ChangeResult result = service.resetViewerOverrides(target, AppearanceService.NAMES);
        assertEquals(ChangeResult.Status.SUCCESS, result.status());
        assertEquals(result, service.lastResult(global));
        assertEquals("Knight", names.raw(target, null));
        for (UUID id : List.of(viewer, second, timed)) {
            AppearanceScope scope = new AppearanceScope(target, id);
            assertNull(service.capture(scope).nametag());
            assertNull(service.capture(scope).chat());
            assertNull(service.capture(scope).tablist());
        }
        assertEquals(0, service.temporaryFields(new AppearanceScope(target, timed)));
        assertSame(skin, skins.raw(target, viewer), "a nick reset keeps the viewer's skin");
        verify(renderer, never()).updateForAllViewers(any());
        verify(renderer).updateForViewer(player, viewerOne);
        verify(renderer).updateForViewer(player, viewerTwo);
        verify(renderer).updateForViewer(player, viewerThree);
        // One outer batch around the three per-viewer changes, so snapshots flush once.
        verify(snapshots, times(4)).batch(any());

        assertEquals(ChangeResult.Status.UNCHANGED,
                service.resetViewerOverrides(target, AppearanceService.NAMES).status());
        assertTrue(service.resetViewerOverrides(target, EnumSet.allOf(AppearanceField.class)).success());
        assertNull(skins.raw(target, viewer));
        assertEquals("Knight", names.raw(target, null));
    }

    @Test
    void remainingTimeFollowsTheCurrentTemporaryLayer() {
        online(target);
        Set<AppearanceField> nick = EnumSet.of(AppearanceField.NAMETAG);
        Set<AppearanceField> all = EnumSet.allOf(AppearanceField.class);
        assertNull(service.remaining(global, nick));
        assertTrue(service.setNickname(global, "Knight", null).success());
        assertNull(service.remaining(global, nick), "a permanent nickname has no remaining time");

        assertTrue(service.setNickname(global, "Brief", Duration.ofSeconds(30)).success());
        now.addAndGet(10_000);
        assertEquals(Duration.ofSeconds(20), service.remaining(global, nick));
        assertEquals(Duration.ofSeconds(20), service.remaining(personal, nick), "the viewer sees the global timer");

        assertTrue(service.setNickname(personal, "Private", Duration.ofSeconds(5)).success());
        assertEquals(Duration.ofSeconds(5), service.remaining(personal, nick));
        assertTrue(service.setNickname(personal, "Permanent", null).success());
        assertNull(service.remaining(personal, nick), "a viewer's own permanent value is not timed");

        assertTrue(service.setSkin(global, new SkinData("texture", "signature", "test", 1)).success());
        assertTrue(service.apply(global, new Appearance("A", "B", "C", null), Duration.ofSeconds(60)).success());
        assertEquals(Duration.ofSeconds(60), service.remaining(global, all));
        now.addAndGet(61_000);
        service.expire();
        assertNull(service.remaining(global, all), "after expiry nothing is timed");
        assertEquals("Knight", names.raw(target, null));
    }

    @Test
    void copyingAppearanceUsesThePresetPathAndResetRestoresTheOriginal() {
        UUID sourceId = UUID.randomUUID();
        online(target);
        online(sourceId);
        AppearanceScope source = new AppearanceScope(sourceId, null);
        SkinData skin = new SkinData("texture", "signature", "test", 1);
        assertTrue(service.apply(source, new Appearance("Knight", "Sir Knight", null, skin), null).success());
        assertTrue(service.setName(global, NameChannel.TABLIST, "Own tab").success());
        fired.clear();

        assertTrue(service.copyAppearance(source, global, null).success());
        Appearance copied = service.capture(global);
        assertEquals(new Appearance("Knight", "Sir Knight", null, skin).nametag(), copied.nametag());
        assertEquals("Sir Knight", copied.chat());
        assertNull(copied.tablist(), "a missing source value restores inheritance");
        assertSame(skin, copied.skin());
        assertEquals("copy", ((AppearanceChangeEvent) fired.getFirst()).getCause());

        assertTrue(service.copyAppearance(source, personal, Duration.ofSeconds(10)).success());
        assertEquals("Knight", service.capture(personal).nametag());
        now.addAndGet(11_000);
        service.expire();
        assertEquals(Appearance.EMPTY.nametag(), service.capture(personal).nametag(), "timed copy expires");

        assertTrue(service.reset(global).success());
        assertNull(service.capture(global).nametag());
        assertNull(service.capture(global).skin());
        assertEquals("Knight", service.capture(source).nametag(), "the source is untouched");

        assertEquals(ChangeResult.Status.INVALID_DURATION,
                service.copyAppearance(source, global, Duration.ZERO).status());
    }

    @Test
    void batchedChangesRefreshEachTargetOnceAfterEverythingIsStored() {
        List<UUID> ids = new ArrayList<>();
        List<Player> players = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            UUID id = UUID.randomUUID();
            ids.add(id);
            players.add(online(id));
        }
        List<Integer> storedAtRefresh = new ArrayList<>();
        doAnswer(call -> {
            storedAtRefresh.add((int) ids.stream().filter(id -> names.raw(id, null) != null).count());
            return null;
        }).when(renderer).updateForAllViewers(any());
        clearInvocations(snapshots);

        service.batch(() -> {
            for (UUID id : ids) assertTrue(service.setNickname(new AppearanceScope(id, null), "Knight", null).success());
            // A second change to the same target inside the batch is folded into its one refresh.
            assertTrue(service.setName(new AppearanceScope(ids.getFirst(), null), NameChannel.TABLIST, "Tab").success());
        });

        for (Player player : players) verify(renderer, times(1)).updateForAllViewers(player);
        assertEquals(50, storedAtRefresh.size());
        assertTrue(storedAtRefresh.stream().allMatch(count -> count == 50), "refreshes run after every store");
        // One outer snapshot batch around the 51 changes.
        verify(snapshots, times(52)).batch(any());

        clearInvocations(renderer);
        assertTrue(service.setNickname(new AppearanceScope(ids.getFirst(), null), "Single", null).success());
        verify(renderer, times(1)).updateForAllViewers(players.getFirst());
    }

    @Test
    void inspectShowsASkinUrlWithoutItsQuery() {
        online(target);
        org.bukkit.OfflinePlayer account = mock(org.bukkit.OfflinePlayer.class);
        when(account.getName()).thenReturn("Steve");
        bukkit.when(() -> Bukkit.getOfflinePlayer(target)).thenReturn(account);
        skins.store(target, null, new SkinData("tex", "sig",
                "mineskin:url:https://cdn.example.invalid/a.png?token=SECRET", 1L));
        List<String> lines = service.inspect(global);
        assertTrue(lines.stream().anyMatch(line -> line.contains("https://cdn.example.invalid/a.png")), lines.toString());
        assertTrue(lines.stream().noneMatch(line -> line.contains("SECRET")), lines.toString());
    }

    @Test
    void validationAlsoChecksTheTextInsertedByCompletion() {
        config.set("names.reject-ambiguous-aliases", true);
        var other = new NameIndex.Identity(UUID.randomUUID(), "Other", "Knight",
                Set.of("Knight"), net.kyori.adventure.text.Component.text("Knight"), true);
        when(snapshots.forViewer(null)).thenReturn(new NameIndex(List.of(other)));
        for (String alias : List.of("Kn\u200dight", "Other\ufe0f"))
            assertEquals(ChangeResult.Status.AMBIGUOUS_ALIAS, service.setNickname(global, alias, null).status());
        assertEquals(ChangeResult.Status.RESERVED_ALIAS, service.setNickname(global, "\u200d@a", null).status());
        assertEquals(ChangeResult.Status.INVALID_NAME, service.setNickname(global, "\ufe0f", null).status());
        assertTrue(service.setNickname(global, "Pilot 👩‍🚀", null).success());
    }
}
