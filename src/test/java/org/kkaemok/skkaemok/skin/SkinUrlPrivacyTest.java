package org.kkaemok.skkaemok.skin;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitScheduler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.kkaemok.skkaemok.appearance.AppearanceScope;
import org.kkaemok.skkaemok.appearance.AppearanceService;
import org.kkaemok.skkaemok.appearance.ChangeResult;
import org.kkaemok.skkaemok.display.NametagManager;
import org.kkaemok.skkaemok.event.SkinRequestFailedEvent;
import org.kkaemok.skkaemok.name.NameManager;
import org.kkaemok.skkaemok.storage.SkinStorage;
import org.kkaemok.skkaemok.storage.ViewerSkinStorage;
import org.mockito.MockedStatic;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * A skin URL's query can hold the token of a private link. Every request path sends the full URL
 * to MineSkin, a stand-in on the loopback interface here, but the stored source, failure events,
 * request status, logs and inspection never show the query.
 */
class SkinUrlPrivacyTest {
    private static final String SECRET = "token=SECRET-42";
    private static final String URL = "https://cdn.example.invalid/skins/knight.png?" + SECRET + "&v=2";
    private static final String LABEL = "mineskin:url:https://cdn.example.invalid/skins/knight.png";
    private static final String SKIN_BODY =
            "{\"skin\":{\"texture\":{\"data\":{\"value\":\"tex\",\"signature\":\"sig\"}}}}";

    @TempDir Path folder;
    private HttpServer server;
    private final List<String> requestBodies = Collections.synchronizedList(new ArrayList<>());
    private final List<String> logs = Collections.synchronizedList(new ArrayList<>());
    private final List<Object> events = Collections.synchronizedList(new ArrayList<>());
    private final Deque<Runnable> work = new ArrayDeque<>();
    private final Deque<Runnable> later = new ArrayDeque<>();
    /** What the stand-in answers to queue, job status and generate requests. */
    private volatile int queueStatus = 200;
    private volatile String jobStatus = "completed";
    private volatile int generateStatus = 200;
    private MockedStatic<Bukkit> bukkit;
    private JavaPlugin plugin;
    private YamlConfiguration config;
    private AppearanceService appearances;
    private final AppearanceScope scope = new AppearanceScope(UUID.randomUUID(), UUID.randomUUID());

    @BeforeEach
    void setup() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/v2/queue", exchange -> {
            String path = exchange.getRequestURI().getPath();
            if (exchange.getRequestMethod().equals("POST")) {
                record(exchange);
                switch (queueStatus) {
                    case 200 -> reply(exchange, 200, SKIN_BODY);
                    case 202 -> reply(exchange, 202, "{\"job\":{\"id\":\"job-1\",\"status\":\"waiting\"}}");
                    case 404 -> reply(exchange, 404, "{}");
                    default -> reply(exchange, queueStatus,
                            "{\"errors\":[{\"message\":\"Could not download " + URL + "\"}]}");
                }
            } else if (path.equals("/v2/queue/job-1")) {
                String body = jobStatus.equals("completed")
                        ? SKIN_BODY.replace("{\"skin\"", "{\"job\":{\"id\":\"job-1\",\"status\":\"completed\"},\"skin\"")
                        : "{\"job\":{\"id\":\"job-1\",\"status\":\"" + jobStatus + "\"},"
                                + "\"errors\":[{\"message\":\"Failed to fetch " + URL + "\"}]}";
                reply(exchange, 200, body);
            } else {
                reply(exchange, 404, "{}");
            }
        });
        server.createContext("/v2/generate", exchange -> {
            record(exchange);
            if (generateStatus == 200) reply(exchange, 200, SKIN_BODY);
            else reply(exchange, generateStatus,
                    "{\"errors\":[{\"message\":\"Invalid image at " + URL + "\"}]}");
        });
        server.start();

        config = new YamlConfiguration();
        config.set("skin.mineskin.api-base", "http://127.0.0.1:" + server.getAddress().getPort());
        config.set("skin.mineskin.api-key", "test-key");
        config.set("skin.mineskin.use-queue", true);
        config.set("skin.mineskin.max-poll-seconds", 1);
        plugin = mock(JavaPlugin.class);
        when(plugin.getConfig()).thenReturn(config);
        when(plugin.getName()).thenReturn("test");
        when(plugin.getDataFolder()).thenReturn(folder.toFile());
        Logger logger = Logger.getLogger("SkinUrlPrivacyTest-" + UUID.randomUUID());
        logger.setUseParentHandlers(false);
        logger.addHandler(new Handler() {
            @Override public void publish(LogRecord record) {
                logs.add(record.getMessage() + (record.getThrown() == null ? "" : " " + record.getThrown()));
            }
            @Override public void flush() {}
            @Override public void close() {}
        });
        when(plugin.getLogger()).thenReturn(logger);

        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        doAnswer(call -> { synchronized (work) { work.add(call.getArgument(1)); } return null; })
                .when(scheduler).runTaskAsynchronously(eq(plugin), any(Runnable.class));
        doAnswer(call -> { synchronized (work) { later.add(call.getArgument(1)); } return null; })
                .when(scheduler).runTaskLaterAsynchronously(eq(plugin), any(Runnable.class), anyLong());
        PluginManager pluginManager = mock(PluginManager.class);
        doAnswer(call -> events.add(call.getArgument(0))).when(pluginManager).callEvent(any());
        bukkit = mockStatic(Bukkit.class);
        bukkit.when(Bukkit::isPrimaryThread).thenReturn(true);
        bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);
        bukkit.when(Bukkit::getPluginManager).thenReturn(pluginManager);

        appearances = mock(AppearanceService.class);
        when(appearances.pendingSkin(any())).thenReturn(new ChangeResult(ChangeResult.Status.PENDING, "queued"));
        when(appearances.setSkin(any(), any())).thenReturn(ChangeResult.ok());
        when(appearances.reject(any(), any(), anyString()))
                .thenAnswer(call -> new ChangeResult(call.getArgument(1), call.getArgument(2)));
    }

    @AfterEach
    void cleanup() {
        if (bukkit != null) bukkit.close();
        server.stop(0);
    }

    private SkinService service() {
        SkinService service = new SkinService(plugin, mock(NameManager.class), mock(SkinManager.class), mock(NametagManager.class));
        service.setAppearanceService(appearances);
        return service;
    }

    private void record(HttpExchange exchange) throws IOException {
        requestBodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
    }

    private static void reply(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    /** Runs the scheduled request and poll tasks, waiting out poll delays, until none remain. */
    private void drain() throws InterruptedException {
        long stop = System.currentTimeMillis() + 10_000;
        while (System.currentTimeMillis() < stop) {
            Runnable next;
            synchronized (work) {
                next = work.poll();
                if (next == null) next = later.poll();
            }
            if (next == null) return;
            next.run();
            synchronized (work) {
                if (work.isEmpty() && !later.isEmpty()) {
                    // A poll waits at least a second in the plugin; a short pause keeps the
                    // timeout test to a few polls before its one-second deadline.
                    Thread.sleep(300);
                }
            }
        }
        fail("Skin request work did not finish");
    }

    private SkinData requestAndCaptureSkin() throws InterruptedException {
        SkinService service = service();
        assertEquals(ChangeResult.Status.PENDING, service.requestSkin(scope, URL, true).status());
        drain();
        AtomicReference<SkinData> applied = new AtomicReference<>();
        verify(appearances).setSkin(eq(scope), argThat(skin -> { applied.set(skin); return true; }));
        assertEquals("applied", service.requestStatus(scope.target(), scope.viewer()));
        service.close();
        return applied.get();
    }

    private void assertTheFullUrlWasRequested() {
        assertFalse(requestBodies.isEmpty());
        // The full URL, query included, still reaches the skin service. Gson escapes = as =.
        assertTrue(requestBodies.stream().allMatch(body -> body.contains("token\\u003dSECRET-42")
                || body.contains(SECRET)), requestBodies.toString());
    }

    private void assertNothingLeaked() {
        for (String line : logs) assertFalse(line.contains("SECRET"), "log: " + line);
        for (Object event : events) {
            if (event instanceof SkinRequestFailedEvent failed) {
                assertFalse(String.valueOf(failed.getSource()).contains("SECRET"), failed.getSource());
                assertFalse(String.valueOf(failed.getReason()).contains("SECRET"), failed.getReason());
            }
        }
    }

    @Test
    void anImmediateQueueResultRecordsOnlyTheRedactedUrl() throws Exception {
        SkinData skin = requestAndCaptureSkin();
        assertEquals(LABEL, skin.getSource());
        assertEquals("tex", skin.getValue());
        assertTheFullUrlWasRequested();
        assertNothingLeaked();
    }

    @Test
    void aQueuedJobThatCompletesRecordsOnlyTheRedactedUrl() throws Exception {
        queueStatus = 202;
        SkinData skin = requestAndCaptureSkin();
        assertEquals(LABEL, skin.getSource());
        assertTheFullUrlWasRequested();
        assertNothingLeaked();
    }

    @Test
    void theGenerateFallbackRecordsOnlyTheRedactedUrl() throws Exception {
        queueStatus = 404;
        SkinData skin = requestAndCaptureSkin();
        assertEquals(LABEL, skin.getSource());
        assertEquals(2, requestBodies.size(), "queue, then generate");
        assertTheFullUrlWasRequested();
        assertNothingLeaked();
    }

    @Test
    void directGenerationRecordsOnlyTheRedactedUrl() throws Exception {
        config.set("skin.mineskin.use-queue", false);
        SkinData skin = requestAndCaptureSkin();
        assertEquals(LABEL, skin.getSource());
        assertTheFullUrlWasRequested();
        assertNothingLeaked();
    }

    private void assertFailure(SkinService service) {
        verify(appearances, never()).setSkin(any(), any());
        SkinRequestFailedEvent failed = events.stream()
                .filter(SkinRequestFailedEvent.class::isInstance).map(SkinRequestFailedEvent.class::cast)
                .findFirst().orElseThrow();
        assertEquals("https://cdn.example.invalid/skins/knight.png", failed.getSource());
        String status = service.requestStatus(scope.target(), scope.viewer());
        assertTrue(status.startsWith("invalid_skin:"), status);
        assertFalse(status.contains("SECRET"), status);
        assertNothingLeaked();
    }

    @Test
    void aFailedQueuedJobLeaksNothing() throws Exception {
        queueStatus = 202;
        jobStatus = "failed";
        SkinService service = service();
        service.requestSkin(scope, URL, true);
        drain();
        assertFailure(service);
        assertTrue(logs.stream().anyMatch(line -> line.contains("Failed to fetch https://cdn.example.invalid/skins/knight.png")),
                logs.toString());
        service.close();
    }

    @Test
    void aTimedOutQueuedJobLeaksNothing() throws Exception {
        queueStatus = 202;
        jobStatus = "processing";
        SkinService service = service();
        service.requestSkin(scope, URL, true);
        drain();
        assertFailure(service);
        assertTrue(logs.stream().anyMatch(line -> line.contains("timed out")), logs.toString());
        service.close();
    }

    @Test
    void aRejectedRequestAndAFailedGenerateLeakNothing() throws Exception {
        queueStatus = 400;
        SkinService service = service();
        service.requestSkin(scope, URL, true);
        drain();
        assertFailure(service);
        events.clear();
        logs.clear();
        config.set("skin.mineskin.use-queue", false);
        generateStatus = 500;
        service.reloadConfig();
        service.requestSkin(scope, URL, true);
        drain();
        assertFailure(service);
        service.close();
    }

    @Test
    void anInvalidUrlIsReportedWithoutItsQuery() {
        SkinService service = service();
        service.requestSkin(scope, "ftp://cdn.example.invalid/a.png?" + SECRET, true);
        assertNothingLeaked();
        assertTrue(events.stream().anyMatch(SkinRequestFailedEvent.class::isInstance));
        service.close();
    }

    @Test
    void theOlderDirectPathReportsFailuresWithoutTheQuery() throws Exception {
        queueStatus = 202;
        jobStatus = "failed";
        SkinService service = new SkinService(plugin, mock(NameManager.class), mock(SkinManager.class), mock(NametagManager.class));
        Player target = mock(Player.class);
        when(target.getUniqueId()).thenReturn(scope.target());
        when(target.isOnline()).thenReturn(true);
        assertTrue(service.setSkinFromUrl(target, URL));
        drain();
        assertNothingLeaked();
        SkinRequestFailedEvent failed = events.stream()
                .filter(SkinRequestFailedEvent.class::isInstance).map(SkinRequestFailedEvent.class::cast)
                .findFirst().orElseThrow();
        assertEquals("https://cdn.example.invalid/skins/knight.png", failed.getSource());
        service.close();
    }

    @Test
    void savedRecordsFromOlderVersionsLoseTheirQuery() throws IOException {
        UUID target = scope.target(), viewer = scope.viewer();
        Files.writeString(folder.resolve("skins.json"), "{\"" + target + "\": {\"value\": \"tex\", \"signature\": \"sig\","
                + " \"source\": \"mineskin:url:" + URL + "\"}}");
        Files.writeString(folder.resolve("viewer-skins.json"), "{\"" + target + "\": {\"" + viewer
                + "\": {\"value\": \"tex\", \"signature\": \"sig\", \"source\": \"url:" + URL + "\"}}}");
        SkinStorage global = new SkinStorage(plugin);
        ViewerSkinStorage perViewer = new ViewerSkinStorage(plugin);
        assertEquals(LABEL, global.load().orElseThrow().get(target).getSource());
        assertEquals("url:https://cdn.example.invalid/skins/knight.png",
                perViewer.load().orElseThrow().get(target).get(viewer).getSource());
        // The next save writes the redacted record, so the token leaves the file.
        global.save(global.load().orElseThrow());
        perViewer.save(perViewer.load().orElseThrow());
        assertFalse(Files.readString(folder.resolve("skins.json")).contains("SECRET"));
        assertFalse(Files.readString(folder.resolve("viewer-skins.json")).contains("SECRET"));
        assertEquals("tex", global.load().orElseThrow().get(target).getValue());
    }

    @Test
    void theRedactionHelperKeepsOnlySchemeHostPortAndPath() {
        assertEquals("https://cdn.example.invalid/skins/knight.png", SkinSources.redactUrl(URL));
        assertEquals("https://h.example:8443/a.png", SkinSources.redactUrl("https://user:pass@h.example:8443/a.png?x=1#frag"));
        assertEquals("http://h.example/a b", SkinSources.redactUrl("http://user@h.example/a b?x=1"));
        assertEquals("not a url", SkinSources.redactUrl("not a url?secret=1"));
        assertEquals("see https://h.example/a.png and http://i.example/b.png here.",
                SkinSources.redactText("see https://h.example/a.png?t=1 and http://i.example/b.png#x here."));
        assertEquals("ftp://h.example/a.png", SkinSources.redactText("ftp://h.example/a.png?t=1"));
        assertEquals("player:Steve", SkinSources.redactText("player:Steve"));
        assertNull(SkinSources.redactText(null));
        assertEquals(LABEL, SkinSources.label("mineskin:url:", URL));
        Map<String, String> unchanged = Map.of("https://h.example/a.png", "https://h.example/a.png");
        unchanged.forEach((input, expected) -> assertEquals(expected, SkinSources.redactUrl(input)));
    }
}
