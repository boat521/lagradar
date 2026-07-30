/*
 * Copyright 2026 the Lag Radar authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.lagradar.fabric;

import com.lagradar.LagRadar;
import com.lagradar.VersionGate;
import com.lagradar.command.LagRadarCommands;
import com.lagradar.command.SourceAdapter;
import com.lagradar.config.ConfigLoader;
import com.lagradar.config.LagRadarConfig;
import com.lagradar.engine.DiagnosticsEngine;
import com.lagradar.platform.LrLogger;
import com.lagradar.platform.Pos;
import com.lagradar.report.Report;
import com.lagradar.text.LrColor;
import com.lagradar.text.LrText;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Lag Radar on Fabric. */
public final class LagRadarMod implements DedicatedServerModInitializer {

    private static final Logger LOGGER = LoggerFactory.getLogger(LagRadar.PLUGIN_NAME);

    private static final DateTimeFormatter FILE_STAMP =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneOffset.UTC);

    private final FabricPermissions permissions = FabricPermissions.resolve();
    private final LrLogger logger = new FabricLogger();

    private FabricBridge bridge;
    private FabricScheduler scheduler;
    private DiagnosticsEngine engine;

    @Override
    public void onInitializeServer() {
        // Chunk tracking must be registered before the server starts, because chunks load
        // during startup and a missed load event means a chunk never gets counted.
        ServerChunkEvents.CHUNK_LOAD.register((level, chunk, newlyGenerated) -> {
            if (bridge != null) {
                bridge.onChunkLoad(level, chunk);
            }
        });
        ServerChunkEvents.CHUNK_UNLOAD.register((level, chunk) -> {
            if (bridge != null) {
                bridge.onChunkUnload(level, chunk);
            }
        });

        ServerLifecycleEvents.SERVER_STARTED.register(this::start);
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> shutdown());

        ServerTickEvents.START_SERVER_TICK.register(server -> {
            if (engine != null) {
                engine.onTickStart();
            }
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (engine == null) {
                return;
            }
            engine.onTickEnd();
            if (engine.secondElapsed()) {
                engine.onSecond();
            }
        });

        // Registered unconditionally. This callback fires before SERVER_STARTED, so
        // bailing out when the engine is null meant the commands never appeared at all --
        // the mod loaded, logged happily, and had no commands.
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, selection) -> {
            var root = commands().build();
            dispatcher.getRoot().addChild(root);
            // The aliases players actually type.
            dispatcher.register(com.mojang.brigadier.builder.LiteralArgumentBuilder
                    .<CommandSourceStack>literal("lr").redirect(root));
            dispatcher.register(com.mojang.brigadier.builder.LiteralArgumentBuilder
                    .<CommandSourceStack>literal("radar").redirect(root));
        });
    }

    private void start(MinecraftServer server) {
        VersionGate.Result version = VersionGate.check(server.getServerVersion());
        if (!version.supported()) {
            for (String line : version.message().split("\\R")) {
                LOGGER.warn(line);
            }
            return;
        }

        this.scheduler = new FabricScheduler(server);
        this.bridge = new FabricBridge(server, scheduler, logger, permissions);

        // Chunks loaded before this point were missed, so seed from what is loaded now.
        server.getAllLevels().forEach(level ->
                level.getChunkSource().chunkMap.size());

        this.engine = new DiagnosticsEngine(bridge, loadConfig(),
                System::currentTimeMillis, System::nanoTime);
        engine.start();

        LOGGER.info("{} {} enabled. {}", LagRadar.NAME, LagRadar.VERSION, LagRadar.TAGLINE);
        LOGGER.info("Permissions: {}", permissions.describe());
    }

    private void shutdown() {
        if (engine != null) {
            engine.shutdown();
        }
        if (scheduler != null) {
            scheduler.shutdown();
        }
    }

    private LagRadarCommands<CommandSourceStack> commands() {
        // The engine is supplied lazily because the tree is built before it exists.
        return new LagRadarCommands<>(new FabricSourceAdapter(), () -> engine,
                () -> engine.reload(loadConfig()), this::writeReport);
    }

    private LagRadarConfig loadConfig() {
        Path file = bridge.dataDirectory().resolve("config.yml");
        LagRadarConfig config = ConfigLoader.load(file,
                message -> LOGGER.warn("{} config: {}", LagRadar.NAME, message));

        for (String unknown : ConfigLoader.unknownTopLevelKeys(file)) {
            LOGGER.warn("{} config: unknown section \"{}\" was ignored.", LagRadar.NAME, unknown);
        }
        return config;
    }

    /**
     * Writes a report off the server thread and tells the caller where it went.
     *
     * <p>The snapshot is taken on the calling thread, so the report describes the moment
     * the admin asked rather than whenever the disk got around to it.
     */
    private void writeReport(CommandSourceStack source) {
        long now = System.currentTimeMillis();
        List<String> playerNames = bridge.onlinePlayerNames();
        Report report = engine.generateReport(now, playerNames);

        source.sendSystemMessage(FabricTextRenderer.render(LrText.of(
                "[" + LagRadar.NAME + "] Writing report" + com.lagradar.text.Glyphs.ellipsis(),
                LrColor.AQUA)));

        scheduler.runAsync(() -> {
            Path directory = bridge.dataDirectory().resolve("reports");
            String stamp = FILE_STAMP.format(Instant.ofEpochMilli(now));
            LrText result;
            try {
                Files.createDirectories(directory);
                Files.writeString(directory.resolve("lagradar-" + stamp + ".md"),
                        engine.renderReportMarkdown(report, playerNames), StandardCharsets.UTF_8);

                if (engine.config().reports().writeJson()) {
                    Files.writeString(directory.resolve("lagradar-" + stamp + ".json"),
                            engine.renderReportJson(report, playerNames), StandardCharsets.UTF_8);
                }
                pruneOldReports(directory, engine.config().reports().maxStored());

                result = LrText.concat(
                        LrText.of("[" + LagRadar.NAME + "] ", LrColor.AQUA),
                        LrText.of("Report written to config/" + LagRadar.ID + "/reports/lagradar-"
                                + stamp + ".md", LrColor.GREEN));
            } catch (IOException e) {
                logger.error("Could not write report", e);
                result = LrText.concat(
                        LrText.of("[" + LagRadar.NAME + "] ", LrColor.AQUA),
                        LrText.of("Could not write the report: " + e.getMessage(), LrColor.RED));
            }

            LrText message = result;
            scheduler.runOnServerThread(() ->
                    source.sendSystemMessage(FabricTextRenderer.render(message)));
        });
    }

    /** Deletes the oldest reports beyond {@code maxStored}, so nothing grows unbounded. */
    private void pruneOldReports(Path directory, int maxStored) {
        if (maxStored <= 0) {
            return;
        }
        try (var stream = Files.list(directory)) {
            List<String> stamps = stream
                    .map(path -> path.getFileName().toString())
                    .filter(name -> name.startsWith("lagradar-")
                            && (name.endsWith(".md") || name.endsWith(".json")))
                    .map(name -> name.substring("lagradar-".length(), name.lastIndexOf('.')))
                    .distinct()
                    .sorted()
                    .toList();

            for (int i = 0; i < stamps.size() - maxStored; i++) {
                Files.deleteIfExists(directory.resolve("lagradar-" + stamps.get(i) + ".md"));
                Files.deleteIfExists(directory.resolve("lagradar-" + stamps.get(i) + ".json"));
            }
        } catch (IOException e) {
            logger.warn("Could not prune old reports: " + e.getMessage());
        }
    }

    /** Bridges Minecraft's command source to the shared command tree. */
    private final class FabricSourceAdapter implements SourceAdapter<CommandSourceStack> {

        @Override
        public boolean hasPermission(CommandSourceStack source, String node) {
            return permissions.check(source, node);
        }

        @Override
        public void send(CommandSourceStack source, LrText text) {
            source.sendSystemMessage(FabricTextRenderer.render(text));
        }

        @Override
        public String displayName(CommandSourceStack source) {
            return source.getTextName();
        }

        @Override
        public Optional<Pos> position(CommandSourceStack source) {
            if (source.getEntity() == null) {
                return Optional.empty();
            }
            BlockPos pos = source.getEntity().blockPosition();
            return Optional.of(new Pos(FabricBridge.toRef(source.getLevel()),
                    pos.getX(), pos.getY(), pos.getZ()));
        }

        @Override
        public List<String> onlinePlayerNames() {
            return bridge.onlinePlayerNames();
        }
    }

    /** Routes core's logging through SLF4J, with debug gated by configuration. */
    private final class FabricLogger implements LrLogger {

        @Override
        public void info(String message) {
            LOGGER.info(message);
        }

        @Override
        public void warn(String message) {
            LOGGER.warn(message);
        }

        @Override
        public void error(String message, Throwable throwable) {
            LOGGER.error(message, throwable);
        }

        @Override
        public void debug(String message) {
            // Gated by config rather than log level: excessive logging on a busy server
            // is itself a performance problem.
            if (engine != null && engine.config().logging().debug()) {
                LOGGER.info("[debug] {}", message);
            }
        }
    }
}
