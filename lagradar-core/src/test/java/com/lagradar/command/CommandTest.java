package com.lagradar.command;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.lagradar.census.EntityCategory;
import com.lagradar.config.LagRadarConfig;
import com.lagradar.engine.DiagnosticsEngine;
import com.lagradar.engine.EngineState;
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
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Drives the real Brigadier dispatcher with a fake source, so parsing, permission gating
 * and rendering are exercised exactly as they will be on a server.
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
        // Several categories in one place: a single-category world hid a 94-character
        // reason line that wrapped in chat.
        world.withEntities(0, 0, EntityCategory.VILLAGER, 480);
        world.withEntities(0, 0, EntityCategory.PASSIVE, 120);
        world.withBlockEntities(0, 0, com.lagradar.census.BlockEntityCategory.HOPPER, 90);
        world.withBlockEntities(0, 0, com.lagradar.census.BlockEntityCategory.CHEST_LIKE, 60);

        FakeWorld nether = new FakeWorld("world_nether", "the_nether");
        nether.withEntities(0, 0, EntityCategory.HOSTILE, 25);

        FakePlatformBridge bridge = new FakePlatformBridge(clock, dir)
                .addWorld(world)
                .addWorld(nether);

        DiagnosticsEngine engine = new DiagnosticsEngine(bridge, LagRadarConfig.defaults(),
                clock.millisSupplier(), clock.nanosSupplier());
        engine.start();

        // Enough data that the views render their populated form.
        for (int second = 0; second < 120; second++) {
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
        var root = new LagRadarCommands<>(new TestAdapter(), engine,
                () -> reloads.add("reloaded"), source -> { }).build();
        dispatcher.getRoot().addChild(root);
        // The platform registers /lr and /radar as aliases. Registering one here means
        // clickable commands written as "/lr ..." are parsed the way a player runs them.
        dispatcher.register(com.mojang.brigadier.builder.LiteralArgumentBuilder
                .<TestSource>literal("lr").redirect(root));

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
    void everyCommandRendersForAnAdmin(@TempDir Path dir) {
        Harness h = harness(dir);
        TestSource admin = admin();

        for (String sub : new String[] {"", "info", "here", "here world 0 0", "history", "reload"}) {
            String out = h.run(admin, ("lagradar " + sub).trim());
            assertFalse(out.isBlank(), "'" + sub + "' produced no output");
            assertFalse(out.startsWith("SYNTAX:"), "'" + sub + "' failed to parse: " + out);
        }
    }

    @Test
    void theCommandSurfaceIsExactlyFivePlusReload(@TempDir Path dir) {
        // Deliberately small. Twelve commands was unusable; if this grows it should be
        // a decision rather than accretion.
        Set<String> names = harness(dir).dispatcher().getRoot()
                .getChild("lagradar").getChildren().stream()
                .map(node -> node.getName())
                .collect(Collectors.toSet());

        assertEquals(Set.of("info", "here", "history", "report", "reload"), names);
    }

    @Test
    void theOldCrowdOfCommandsIsGone(@TempDir Path dir) {
        Harness h = harness(dir);
        for (String gone : new String[] {
            "status", "perf", "hotspots", "where", "why", "entities", "worlds",
            "incidents", "inspect", "help"}) {
            assertTrue(h.run(admin(), "lagradar " + gone).startsWith("SYNTAX:"),
                    "'" + gone + "' should no longer exist");
        }
    }

    @Test
    void unknownSubcommandIsRejected(@TempDir Path dir) {
        assertTrue(harness(dir).run(admin(), "lagradar wat").startsWith("SYNTAX:"));
    }

    // --------------------------------------------------------------- permissions

    @Test
    void lookingDoesNotGrantReportOrReload(@TempDir Path dir) {
        Harness h = harness(dir);
        TestSource viewer = new TestSource().grant(Permissions.USE);

        for (String allowed : new String[] {"", "info", "here", "history"}) {
            assertFalse(h.run(viewer, ("lagradar " + allowed).trim()).startsWith("SYNTAX:"),
                    "viewer was refused '" + allowed + "'");
        }
        assertTrue(h.run(viewer, "lagradar report").startsWith("SYNTAX:"));
        assertTrue(h.run(viewer, "lagradar reload").startsWith("SYNTAX:"),
                "a viewer must not be able to change configuration");
    }

    @Test
    void adminImpliesEverything(@TempDir Path dir) {
        Harness h = harness(dir);
        for (String sub : new String[] {"", "info", "here", "history", "report", "reload"}) {
            assertFalse(h.run(admin(), ("lagradar " + sub).trim()).startsWith("SYNTAX:"),
                    "admin was refused '" + sub + "'");
        }
    }

    @Test
    void noPermissionsMeansNoAccess(@TempDir Path dir) {
        assertTrue(harness(dir).run(new TestSource(), "lagradar").startsWith("SYNTAX:"));
    }

    // ---------------------------------------------------------------------- here

    @Test
    void hereFailsGracefullyFromConsole(@TempDir Path dir) {
        String out = harness(dir).run(admin(), "lagradar here");
        assertTrue(out.toLowerCase(Locale.ROOT).contains("console"), out);
        assertFalse(out.startsWith("SYNTAX:"));
    }

    @Test
    void hereWorksForAPositionedSource(@TempDir Path dir) {
        TestSource player = admin().at(new Pos(new WorldRef("world", "overworld"), 8, 64, 8));
        assertTrue(harness(dir).run(player, "lagradar here").contains("Here"));
    }

    @Test
    void hereRejectsAnUnknownWorld(@TempDir Path dir) {
        assertTrue(harness(dir).run(admin(), "lagradar here nowhere 0 0")
                .toLowerCase(Locale.ROOT).contains("no world called"));
    }

    @Test
    void hereSaysWhenAChunkIsNotLoaded(@TempDir Path dir) {
        assertTrue(harness(dir).run(admin(), "lagradar here world 9999 9999")
                .toLowerCase(Locale.ROOT).contains("not loaded"));
    }

    // ------------------------------------------------------------------- content

    @Test
    void statusFitsInAChatWindow(@TempDir Path dir) {
        String out = harness(dir).run(admin(), "lagradar");
        assertTrue(out.split("\n").length <= 14,
                "status is " + out.split("\n").length + " lines:\n" + out);
    }

    @Test
    void statusListsTheOtherCommands(@TempDir Path dir) {
        // With five commands a help screen is more overhead than help, so the main
        // screen has to carry discovery.
        String out = harness(dir).run(admin(), "lagradar");
        for (String command : new String[] {"/lr info", "/lr here", "/lr history", "/lr report"}) {
            assertTrue(out.contains(command), "status omits " + command);
        }
    }

    @Test
    void healthyServerSaysSoPlainly(@TempDir Path dir) {
        assertTrue(harness(dir).run(admin(), "lagradar")
                .toLowerCase(Locale.ROOT).contains("healthy"));
    }

    @Test
    void infoIsLongerButStillFitsAScreen(@TempDir Path dir) {
        String out = harness(dir).run(admin(), "lagradar info");
        assertTrue(out.split("\n").length <= 26,
                "info is " + out.split("\n").length + " lines:\n" + out);
    }

    @Test
    void infoCarriesWhatUsedToNeedFourCommands(@TempDir Path dir) {
        String out = harness(dir).run(admin(), "lagradar info");
        assertTrue(out.contains("Tick time"), out);
        assertTrue(out.contains("TPS"), out);
        assertTrue(out.contains("Worst tick"), out);
        assertTrue(out.contains("Loaded"), out);
    }

    @Test
    void nothingWrapsInADefaultChatWindow(@TempDir Path dir) {
        // Wrapped lines were the single biggest readability complaint, so this is
        // asserted rather than eyeballed.
        Harness h = harness(dir);
        for (String sub : new String[] {"", "info", "history"}) {
            for (String line : h.run(admin(), ("lagradar " + sub).trim()).split("\n")) {
                assertTrue(line.length() <= 70,
                        "line is " + line.length() + " chars in '" + sub + "': " + line);
            }
        }
    }

    @Test
    void historyOnACleanServerIsReassuring(@TempDir Path dir) {
        assertTrue(harness(dir).run(admin(), "lagradar history")
                .toLowerCase(Locale.ROOT).contains("no lag recorded"));
    }

    @Test
    void unknownHistoryEntrySuggestsTheList(@TempDir Path dir) {
        String out = harness(dir).run(admin(), "lagradar history 999");
        assertTrue(out.contains("#999"), out);
        assertTrue(out.contains("/lr history"), out);
    }

    @Test
    void reloadReportsThatHistoryWasKept(@TempDir Path dir) {
        Harness h = harness(dir);
        String out = h.run(admin(), "lagradar reload");
        assertTrue(h.reloads().contains("reloaded"));
        assertTrue(out.toLowerCase(Locale.ROOT).contains("history was kept"), out);
    }

    /** Collects every click-to-run command in a rendered tree. */
    private static void collectClickCommands(LrText text, List<String> into) {
        String command = text.clickCommandOrNull();
        if (command != null) {
            into.add(command);
        }
        text.children().forEach(child -> collectClickCommands(child, into));
    }

    @Test
    void everyClickableCommandActuallyExists(@TempDir Path dir) {
        // Clicking an area once produced "Incorrect argument for command" because the
        // link still pointed at a command that had been removed. A dead link is worse
        // than no link, so every clickable command is parsed here rather than trusted.
        Harness h = harness(dir);
        EngineState state = h.engine().state();

        List<LrText> rendered = List.of(
                com.lagradar.command.views.StatusView.render(state, 1_000L),
                com.lagradar.command.views.InfoView.render(state, 1_000L),
                com.lagradar.command.views.HistoryView.renderList(
                        h.engine().incidents().recent(10),
                        h.engine().incidents().current(), 1_000L));

        List<String> commands = new ArrayList<>();
        rendered.forEach(text -> collectClickCommands(text, commands));
        assertFalse(commands.isEmpty(), "no clickable commands were found to check");

        for (String command : commands) {
            String withoutSlash = command.startsWith("/") ? command.substring(1) : command;
            var parse = h.dispatcher().parse(withoutSlash, admin());
            assertTrue(parse.getExceptions().isEmpty(),
                    "clickable command does not parse: " + command + " -> "
                            + parse.getExceptions().values());
            assertTrue(parse.getReader().getRemaining().isEmpty(),
                    "clickable command has unparsed trailing input: " + command
                            + " (left over: " + parse.getReader().getRemaining() + ")");
        }
    }

    @Test
    void everyCommandMentionedInOutputActuallyExists(@TempDir Path dir) {
        // Covers text that names a command without being clickable, which is how
        // "use /hotspots" survived after /hotspots was deleted.
        Harness h = harness(dir);
        Set<String> known = Set.of("info", "here", "history", "report", "reload");

        for (String screen : new String[] {"", "info", "history"}) {
            String out = h.run(admin(), ("lagradar " + screen).trim());
            var matcher = java.util.regex.Pattern
                    .compile("/(?:lr|lagradar|radar)\s+([a-z]+)")
                    .matcher(out);
            while (matcher.find()) {
                assertTrue(known.contains(matcher.group(1)),
                        "output of '" + screen + "' mentions /lr " + matcher.group(1)
                                + ", which is not a command");
            }
        }
    }

    @Test
    void alertsOnlyPointAtCommandsThatExist(@TempDir Path dir) {
        Harness h = harness(dir);
        var incident = new com.lagradar.incident.Incident(1, 0L, 0L,
                com.lagradar.detect.Severity.LAGGING, 78.0, 130.0, 96.0, 14.0, 15.0,
                List.of("Sustained high tick time"), java.util.Map.of(), List.of());

        for (var kind : com.lagradar.alert.AlertMessage.AlertKind.values()) {
            var alert = new com.lagradar.alert.AlertComposer(LagRadarConfig.defaults())
                    .compose(incident, List.of(), kind, 130_000L);

            List<String> commands = new ArrayList<>();
            collectClickCommands(alert.body(), commands);
            for (String command : commands) {
                var parse = h.dispatcher().parse(command.substring(1), admin());
                assertTrue(parse.getExceptions().isEmpty(),
                        kind + " alert links to a command that does not parse: " + command);
            }
        }
    }

    @Test
    void everyViewRendersOnAFreshEngine(@TempDir Path dir) {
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

        for (String sub : new String[] {"", "info", "history"}) {
            String out = assertDoesNotThrow(() -> fresh.run(admin(), ("lagradar " + sub).trim()),
                    "'" + sub + "' threw on a fresh engine");
            assertFalse(out.isBlank(), "'" + sub + "' rendered nothing on a fresh engine");
        }
    }
}
