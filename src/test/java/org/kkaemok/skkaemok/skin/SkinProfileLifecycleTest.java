package org.kkaemok.skkaemok.skin;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.kkaemok.skkaemok.display.NametagManager;
import org.kkaemok.skkaemok.name.NameManager;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SkinProfileLifecycleTest {
    private final JavaPlugin plugin = mock(JavaPlugin.class);
    private final Player player = mock(Player.class);
    private final SkinManager skins = mock(SkinManager.class);
    private final NametagManager tags = mock(NametagManager.class);
    private final Set<ProfileProperty> original = Set.of(new ProfileProperty("textures", "original", "signed"));
    private final AtomicReference<Set<ProfileProperty>> nativeProperties = new AtomicReference<>(original);
    private final AtomicReference<SkinData> stored = new AtomicReference<>(new SkinData("custom", "signed", "", 0));
    private SkinService service;

    @BeforeEach
    void setup() {
        when(plugin.getConfig()).thenReturn(new YamlConfiguration());
        when(plugin.getName()).thenReturn("skkaemok");
        when(plugin.getLogger()).thenReturn(Logger.getAnonymousLogger());
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        when(player.getName()).thenReturn("Steve");
        when(player.isOnline()).thenReturn(true);
        when(player.getPlayerProfile()).thenAnswer(ignored -> profile(nativeProperties.get()));
        when(skins.getRawSkin(player)).thenAnswer(ignored -> stored.get());
        doAnswer(call -> {
            nativeProperties.set(Set.copyOf(call.getArgument(1, PlayerProfile.class).getProperties()));
            return null;
        }).when(tags).updateNativeProfile(eq(player), any());
        doAnswer(call -> {
            nativeProperties.set(Set.copyOf(call.getArgument(0, PlayerProfile.class).getProperties()));
            return null;
        }).when(player).setPlayerProfile(any());
        service = new SkinService(plugin, mock(NameManager.class), skins, tags);
    }

    @Test
    void storedSkinAppliesOnJoinAndStorageResetOnReloadRestoresLoginTextures() {
        service.applyStoredSkin(player);
        assertEquals(Set.of(new ProfileProperty("textures", "custom", "signed")), nativeProperties.get());
        service.reloadConfig();
        stored.set(null);
        service.applyStoredSkin(player);
        assertEquals(original, nativeProperties.get());
        service.applyStoredSkin(player);
        verify(tags, times(2)).updateNativeProfile(eq(player), any());
    }

    @Test
    void replacingStoredSkinRetainsTheFirstOriginalForSubsequentReset() {
        service.applyStoredSkin(player);
        stored.set(new SkinData("replacement", "signed", "", 1));
        service.applyStoredSkin(player);
        assertEquals(Set.of(new ProfileProperty("textures", "replacement", "signed")), nativeProperties.get());
        stored.set(null);
        service.applyStoredSkin(player);
        assertEquals(original, nativeProperties.get());
    }

    @Test
    void disableRestoresServerProfileBeforeAnotherEnableCanCaptureCustomAsOriginal() {
        service.applyStoredSkin(player);
        try (var bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getPlayer(player.getUniqueId())).thenReturn(player);
            service.close();
        }
        assertEquals(original, nativeProperties.get());
        service.applyStoredSkin(player);
        verify(tags, times(1)).updateNativeProfile(eq(player), any());
    }

    @Test
    void disableDoesNotOverwriteAProfileReplacedByAnotherPlugin() {
        service.applyStoredSkin(player);
        Set<ProfileProperty> external = Set.of(new ProfileProperty("textures", "external", "other"));
        nativeProperties.set(external);
        try (var bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getPlayer(player.getUniqueId())).thenReturn(player);
            service.close();
        }
        assertEquals(external, nativeProperties.get());
        verify(player, never()).setPlayerProfile(any());
    }

    @Test
    void resetKeepsASkinAnotherPluginAppliedAfterSkkaemok() {
        service.applyStoredSkin(player);
        Set<ProfileProperty> external = Set.of(new ProfileProperty("textures", "external", "other"));
        nativeProperties.set(external);
        stored.set(null);
        service.applyStoredSkin(player);
        assertEquals(external, nativeProperties.get(), "the newer texture is not replaced by the old snapshot");
    }

    @Test
    void aSkinAnotherPluginAppliedBecomesTheOneAResetGivesBack() {
        service.applyStoredSkin(player);
        Set<ProfileProperty> external = Set.of(new ProfileProperty("textures", "external", "other"));
        nativeProperties.set(external);
        stored.set(new SkinData("replacement", "signed", "", 1));
        service.applyStoredSkin(player);
        assertEquals(Set.of(new ProfileProperty("textures", "replacement", "signed")), nativeProperties.get());
        stored.set(null);
        service.applyStoredSkin(player);
        assertEquals(external, nativeProperties.get());
    }

    private static PlayerProfile profile(Set<ProfileProperty> values) {
        PlayerProfile profile = mock(PlayerProfile.class);
        Set<ProfileProperty> properties = new HashSet<>(values);
        when(profile.getProperties()).thenReturn(properties);
        doAnswer(call -> properties.removeIf(property -> property.getName().equals(call.getArgument(0))))
                .when(profile).removeProperty(anyString());
        doAnswer(call -> { properties.add(call.getArgument(0)); return null; })
                .when(profile).setProperty(any());
        return profile;
    }

    @Test
    void textureReturnsTheViewerOverrideThenGlobalThenTheAccountTexture() {
        UUID id = player.getUniqueId(), viewer = UUID.randomUUID();
        when(skins.raw(id, null)).thenReturn(null);
        assertEquals("original", service.texture(player, null));
        assertEquals("original", service.texture(player, viewer));

        when(skins.raw(id, null)).thenAnswer(ignored -> stored.get());
        service.applyStoredSkin(player);
        assertEquals("custom", service.texture(player, viewer));
        when(skins.raw(id, viewer)).thenReturn(new SkinData("private", null, "", 0));
        assertEquals("private", service.texture(player, viewer));
        assertEquals("custom", service.texture(player, null));

        when(skins.raw(id, null)).thenReturn(null);
        assertEquals("original", service.texture(player, null), "the login texture, not the native custom one");

        org.bukkit.OfflinePlayer offline = mock(org.bukkit.OfflinePlayer.class);
        when(offline.getUniqueId()).thenReturn(UUID.randomUUID());
        assertNull(service.texture(offline, null), "offline account textures are unknown");
    }

    @Test
    void skinUrlIsDecodedFromTheTextureValue() {
        String json = "{\"textures\":{\"SKIN\":{\"url\":\"http://textures.minecraft.net/texture/abc\"}}}";
        String value = java.util.Base64.getEncoder().encodeToString(json.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertEquals("http://textures.minecraft.net/texture/abc", SkinTextures.url(value));
        assertNull(SkinTextures.url("not base64 !"));
        assertNull(SkinTextures.url(java.util.Base64.getEncoder().encodeToString("{}".getBytes())));
        assertNull(SkinTextures.url(null));
    }
}
