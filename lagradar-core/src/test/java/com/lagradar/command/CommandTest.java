package com.lagradar.command;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.lagradar.census.EntityCategory;
import com.lagradar.config.LagRadarConfig;
import com.lagradar.engine.DiagnosticsEngine;
import com.lagradar.fake.FakeClock;
import com.lagradar.fake.FakePlatformBridge;
import com.lagradar.fake.FakeWorld;
import com.lagradar.platform.Pos;
import com.lagradar.platform.WorldRef;
import com.lagradar.text.LrText;
import com.mojang.brigadier.CommandDispatcher;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.Test;

/**
 * Drives the real Brigadier dispatcher with a fake source, so parsing, permission
 * gating, and rendering are all exercised exactly as they will be on a server.
 */
class CommandTest {

    /** A command source that is just a permission set and an optional position. */
    private static final class TestSource {

        private final Set<String> permissions = new HashSet<>();
        private final List<String> received = new ArrayList<>();
        private Pos position;

        TestSource grant(String... nodes) {
            permissions.addAll(List.of(nodes));
            return this;
        }

        TestSource at(Pos pos) {
            this.position = pos;
            return this;
        }

        String output() {
            return String.join("\n", received);
        }

        void clear() {
            received.clear();
        }
    }

    private static final class TestAdapter implements SourceAdapter<TestSource> {

        @Override
        public boolean hasPermission(TestSource source, String node) {
            return source.permissions.contains(node);
        }

        @Override
        public void send(TestSource source, LrText text) {
            source.received.add(text.plain());
        }

        @Override
        public String displayName(TestSource source) {
            return "test";
        }

        @Override
        public Optional<Pos> position(TestSource source) {
            return Optional.ofNullable(source.position);
        }

        @Override
        public List<String> onlinePlayerNames() {
            return List.of();
        }
    }

    private record Harness(CommandDispatcher<TestSource> dispatcher, DiagnosticsEngine engine,
                           List<String> reloads) {

        String run(TestSource source, String command) {
            source.clear();
            try {
                dispatcher.execute(command, source);
            } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
                source.received.add("SYNTAX: " + e.getMessage());
            }
            return source.output();
        }
    }

    private static Harness harness(Path dir) {
        FakeClock clock = new FakeClock(1_000_000L);
        FakeWorld world = new FakeWorld("world", "overworld");
        for (int x = 0; x < 20; x++) {
            world.withEntities(x, 0, EntityCategory.ITEM, 40);
        }
        FakeWorld nether = new FakeWorld("world_nether", "the_nether");
        nether.withEntities(0, 0, EntityCategory.HOSTILE, 25);

        FakePlatformBridge bridge = new FakePlatformBridge(clock, dir)
                .addWorld(world)
                .addWorld(nether);

        DiagnosticsEngine engine = new DiagnosticsEngine(bridge, LagRadarConfig.defaults(),
                clock.millisSupplier(), clock.nanosSupplier());
        engine.start();

        // Give the engine some data so views render their populated form.
        for (int second = 0; second < 90; second++) {
            for (int tick = 0; tick < 20; tick++) {
                engine.onTickStart();
                clock.advanceNanos(20_000_000L);
                engine.onTickEnd();
            }
            clock.advanceMillis(600L);
            engine.onSecond();
        }

        List<String> reloads = new ArrayList<>();
        CommandDispatcher<TestSource> dispatcher = new CommandDispatcher<>();
        dispatcher.getRoot().addChild(new LagRadarCommands<>(new TestAdapter(), engine,
                () -> reloads.add("reloaded"), source -> { }).build());

        return new Harness(dispatcher, engine, reloads);
    }

    private static TestSource admin() {
        return new TestSource().grant(Permissions.ADMIN);
    }

    // ------------------------------------------------------------------- routing

    @Test
    void bareCommandShowsStatus(@TempDir Path dir) {
        String out = harness(dir).run(admin(), "lagradar");
        assertTrue(out.contains("Lag Radar"), out);
        assertTrue(out.contains("TPS"), out);
    }

    @Test
    void everySubcommandRendersForAnAdmin(@TempDir Path dir) {
        Harness h = harness(dir);
        TestSource admin = admin();

        for (String sub : new String[] {
            "status", "perf", "perf 1m", "perf 5m", "perf 15m", "hotspots", "hotspots world",
            "hotspots world 3", "entities", "entities world", "worlds", "incidents",
            "inspect world 0 0", "reload", "help"}) {
            String out = h.run(admin, "lagradar " + sub);
            assertFalse(out.isBlank(), "'" + sub + "' produced no output");
            assertFalse(out.startsWith("SYNTAX:"), "'" + sub + "' failed to parse: " + out);
        }
    }

    @Test
    void unknownSubcommandIsRejectedRatherThanIgnored(@TempDir Path dir) {
        assertTrue(harness(dir).run(admin(), "lagradar hotspts").startsWith("SYNTAX:"));
    }

    // --------------------------------------------------------------- permissions

    @Test
    void basicAccessDoesNotGrantHotspots(@TempDir Path dir) {
        Harness h = harness(dir);
        TestSource viewer = new TestSource().grant(Permissions.USE);

        assertFalse(h.run(viewer, "lagradar status").startsWith("SYNTAX:"));
        assertTrue(h.run(viewer, "lagradar hotspots").startsWith("SYNTAX:"),
                "hotspots must be gated separately from basic viewing");
    }

    @Test
    void adminImpliesEveryOtherNode(@TempDir Path dir) {
        Harness h = harness(dir);
        TestSource admin = admin();

        for (String sub : new String[] {
            "status", "perf", "hotspots", "entities", "worlds", "incidents", "reload"}) {
            assertFalse(h.run(admin, "lagradar " + sub).startsWith("SYNTAX:"),
                    "admin was refused '" + sub + "'");
        }
    }

    @Test
    void noPermissionsMeansNoAccessAtAll(@TempDir Path dir) {
        assertTrue(harness(dir).run(new TestSource(), "lagradar status").startsWith("SYNTAX:"));
    }

    @Test
    void reloadIsGatedSeparatelyFromViewing(@TempDir Path dir) {
        Harness h = harness(dir);
        TestSource viewer = new TestSource().grant(Permissions.USE, Permissions.HOTSPOTS);
        assertTrue(h.run(viewer, "lagradar reload").startsWith("SYNTAX:"),
                "a moderator with view access must not be able to change configuration");
    }

    // -------------------------------------------------------------------- inspect

    @Test
    void inspectHereFailsGracefullyWithoutAPosition(@TempDir Path dir) {
        // Console has no position. This must explain itself rather than throw.
        String out = harness(dir).run(admin(), "lagradar inspect here");
        assertTrue(out.toLowerCase(Locale.ROOT).contains("console"), out);
        assertFalse(out.startsWith("SYNTAX:"));
    }

    @Test
    void inspectHereWorksForAPositionedSource(@TempDir Path dir) {
        TestSource player = admin().at(new Pos(new WorldRef("world", "overworld"), 8, 64, 8));
        String out = harness(dir).run(player, "lagradar inspect here");
        assertTrue(out.contains("Inspect"), out);
    }

    @Test
    void inspectingAnUnknownWorldSaysSo(@TempDir Path dir) {
        String out = harness(dir).run(admin(), "lagradar inspect nowhere 0 0");
        assertTrue(out.contains("No world called"), out);
    }

    @Test
    void inspectingAnUnloadedChunkSaysSo(@TempDir Path dir) {
        String out = harness(dir).run(admin(), "lagradar inspect world 9999 9999");
        assertTrue(out.toLowerCase(Locale.ROOT).contains("not loaded"), out);
    }

    // ------------------------------------------------------------------- content

    @Test
    void statusFitsInAChatWindow(@TempDir Path dir) {
        String out = harness(dir).run(admin(), "lagradar status");
        assertTrue(out.split("\n").length <= 12,
                "status is " + out.split("\n").length + " lines:\n" + out);
    }

    @Test
    void healthyServerStatusSaysSoPlainly(@TempDir Path dir) {
        assertTrue(harness(dir).run(admin(), "lagradar status")
                .toLowerCase(Locale.ROOT).contains("healthy"));
    }

    @Test
    void hotspotsOnAHealthyServerExplainsWhyItIsEmpty(@TempDir Path dir) {
        // An empty list must read as an answer, not as a broken command.
        String out = harness(dir).run(admin(), "lagradar hotspots").toLowerCase(Locale.ROOT);
        assertTrue(out.contains("no suspicious areas") || out.contains("running normally"), out);
    }

    @Test
    void incidentsOnACleanServerIsReassuringNotEmpty(@TempDir Path dir) {
        assertTrue(harness(dir).run(admin(), "lagradar incidents")
                .toLowerCase(Locale.ROOT).contains("no incidents"));
    }

    @Test
    void requestingAnUnknownIncidentSuggestsTheList(@TempDir Path dir) {
        String out = harness(dir).run(admin(), "lagradar incidents 999");
        assertTrue(out.contains("No incident #999"), out);
        assertTrue(out.contains("/lagradar incidents"), out);
    }

    @Test
    void worldsListsEveryDimension(@TempDir Path dir) {
        String out = harness(dir).run(admin(), "lagradar worlds");
        assertTrue(out.contains("world"), out);
        assertTrue(out.contains("world_nether"), out);
    }

    @Test
    void entitiesCanBeFilteredToOneWorld(@TempDir Path dir) {
        Harness h = harness(dir);
        assertTrue(h.run(admin(), "lagradar entities world_nether").contains("Hostile"),
                "the nether has hostiles and no items");
    }

    @Test
    void filteringToAnUnknownWorldSaysSo(@TempDir Path dir) {
        assertTrue(harness(dir).run(admin(), "lagradar entities nowhere").contains("No world called"));
    }

    @Test
    void helpListsEveryCommandAndTheAliases(@TempDir Path dir) {
        String out = harness(dir).run(admin(), "lagradar help");
        for (String command : new String[] {
            "status", "perf", "hotspots", "entities", "worlds", "incidents", "inspect",
            "report", "reload"}) {
            assertTrue(out.contains(command), "help omits " + command);
        }
        assertTrue(out.contains("/lr"), "help should mention the aliases");
    }

    @Test
    void reloadReportsThatHistoryWasKept(@TempDir Path dir) {
        Harness h = harness(dir);
        String out = h.run(admin(), "lagradar reload");
        assertTrue(h.reloads().contains("reloaded"));
        assertTrue(out.toLowerCase(Locale.ROOT).contains("history was kept"),
                "admins should be told a reload is not destructive: " + out);
    }

    @Test
    void everyViewRendersOnACompletelyFreshEngine(@TempDir Path dir) {
        // A command run one second after startup must render, not throw.
        FakeClock clock = new FakeClock();
        FakePlatformBridge bridge = new FakePlatformBridge(clock, dir)
                .addWorld(new FakeWorld("world", "overworld"));
        DiagnosticsEngine engine = new DiagnosticsEngine(bridge, LagRadarConfig.defaults(),
                clock.millisSupplier(), clock.nanosSupplier());
        engine.start();

        CommandDispatcher<TestSource> dispatcher = new CommandDispatcher<>();
        dispatcher.getRoot().addChild(new LagRadarCommands<>(new TestAdapter(), engine,
                () -> { }, source -> { }).build());
        Harness fresh = new Harness(dispatcher, engine, new ArrayList<>());

        for (String sub : new String[] {
            "status", "perf", "hotspots", "entities", "worlds", "incidents", "help"}) {
            String out = assertDoesNotThrow(() -> fresh.run(admin(), "lagradar " + sub),
                    "'" + sub + "' threw on a fresh engine");
            assertFalse(out.isBlank(), "'" + sub + "' rendered nothing on a fresh engine");
        }
    }
}
