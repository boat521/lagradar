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
package com.lagradar.paper;

import com.destroystokyo.paper.event.server.ServerTickEndEvent;
import com.destroystokyo.paper.event.server.ServerTickStartEvent;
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
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

/** Lag Radar on Paper. */
public final class LagRadarPlugin extends JavaPlugin implements Listener {

    private static final DateTimeFormatter FILE_STAMP =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneOffset.UTC);

    private PaperScheduler scheduler;
    private DiagnosticsEngine engine;
    private LrLogger logger;

    @Override
    public void onEnable() {
        // Checked before anything else starts. On an untested Minecraft version Lag
        // Radar could report confidently wrong conclusions, so it declines to run at
        // all rather than risk sending an admin after the wrong thing.
        VersionGate.Result version = VersionGate.check(getServer().getMinecraftVersion());
        if (!version.supported()) {
            for (String line : version.message().split("\\R")) {
                getLogger().warning(line);
            }
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        this.logger = new PaperLogger(this);
        this.scheduler = new PaperScheduler(this);

        LagRadarConfig config = loadConfig();
        PaperBridge bridge = new PaperBridge(this, scheduler, logger);

        this.engine = new DiagnosticsEngine(bridge, config,
                System::currentTimeMillis, System::nanoTime);
        engine.start();

        getServer().getPluginManager().registerEvents(this, this);
        registerCommands();

        getLogger().info(LagRadar.NAME + " " + LagRadar.VERSION + " enabled. "
                + LagRadar.TAGLINE);
    }

    @Override
    public void onDisable() {
        if (engine != null) {
            engine.shutdown();
        }
        if (scheduler != null) {
            scheduler.shutdown();
        }
    }

    // ------------------------------------------------------------------ hot path

    /**
     * Tick hooks.
     *
     * <p>{@link EventPriority#MONITOR} on both ends so Lag Radar brackets as much of
     * the tick as it can see, and so it never influences anything else's handling.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTickStart(ServerTickStartEvent event) {
        engine.onTickStart();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTickEnd(ServerTickEndEvent event) {
        engine.onTickEnd();
        if (engine.secondElapsed()) {
            engine.onSecond();
        }
    }

    // ------------------------------------------------------------------ commands

    private void registerCommands() {
        SourceAdapter<CommandSourceStack> adapter = new PaperSourceAdapter();
        LagRadarCommands<CommandSourceStack> commands = new LagRadarCommands<>(
                adapter, engine, this::reload, this::writeReport);

        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event ->
                event.registrar().register(
                        commands.build(),
                        LagRadar.TAGLINE,
                        List.of("lr", "radar")));
    }

    private LagRadarConfig loadConfig() {
        Path file = getDataFolder().toPath().resolve("config.yml");
        LagRadarConfig config = ConfigLoader.load(file,
                message -> getLogger().warning(LagRadar.NAME + " config: " + message));

        for (String unknown : ConfigLoader.unknownTopLevelKeys(file)) {
            getLogger().warning(LagRadar.NAME + " config: unknown section \"" + unknown
                    + "\" was ignored.");
        }
        return config;
    }

    private void reload() {
        engine.reload(loadConfig());
    }

    /**
     * Writes a report off the server thread and tells the caller where it went.
     *
     * <p>The snapshot is taken on the calling thread so the report describes the
     * moment the admin asked, not the moment the disk happened to be free.
     */
    private void writeReport(CommandSourceStack source) {
        long now = System.currentTimeMillis();
        List<String> playerNames = PaperBridge.onlinePlayerNames();
        Report report = engine.generateReport(now, playerNames);

        source.getSender().sendMessage(PaperTextRenderer.render(
                LrText.of("[" + LagRadar.NAME + "] Writing report"
                        + com.lagradar.text.Glyphs.ellipsis(), LrColor.AQUA)));

        scheduler.runAsync(() -> {
            Path directory = getDataFolder().toPath().resolve("reports");
            String stamp = FILE_STAMP.format(Instant.ofEpochMilli(now));
            LrText result;
            try {
                Files.createDirectories(directory);
                Path markdown = directory.resolve("lagradar-" + stamp + ".md");
                Files.writeString(markdown, engine.renderReportMarkdown(report, playerNames),
                        StandardCharsets.UTF_8);

                if (engine.config().reports().writeJson()) {
                    Files.writeString(directory.resolve("lagradar-" + stamp + ".json"),
                            engine.renderReportJson(report, playerNames), StandardCharsets.UTF_8);
                }
                pruneOldReports(directory, engine.config().reports().maxStored());
                result = LrText.concat(
                        LrText.of("[" + LagRadar.NAME + "] ", LrColor.AQUA),
                        LrText.of("Report written to plugins/" + LagRadar.PLUGIN_NAME
                                + "/reports/lagradar-" + stamp + ".md", LrColor.GREEN));
            } catch (IOException e) {
                logger.error("Could not write report", e);
                result = LrText.concat(
                        LrText.of("[" + LagRadar.NAME + "] ", LrColor.AQUA),
                        LrText.of("Could not write the report: " + e.getMessage(), LrColor.RED));
            }

            LrText message = result;
            scheduler.runOnServerThread(() ->
                    source.getSender().sendMessage(PaperTextRenderer.render(message)));
        });
    }

    /**
     * Deletes the oldest reports beyond {@code maxStored}.
     *
     * <p>Lag Radar bounds everything it writes, because a diagnostics tool that quietly
     * fills a disk has become the problem it was installed to find. Reports are the one
     * thing an administrator creates by hand, so they are pruned per generation rather
     * than on a timer.
     *
     * <p>Markdown and JSON are counted as one report and removed together.
     */
    private void pruneOldReports(Path directory, int maxStored) {
        if (maxStored <= 0) {
            return;
        }
        try (var stream = Files.list(directory)) {
            // The filename stamp sorts chronologically, so the name is the timestamp.
            java.util.List<String> stamps = stream
                    .map(path -> path.getFileName().toString())
                    .filter(name -> name.startsWith("lagradar-")
                            && (name.endsWith(".md") || name.endsWith(".json")))
                    .map(name -> name.substring("lagradar-".length(), name.lastIndexOf('.')))
                    .distinct()
                    .sorted()
                    .toList();

            int excess = stamps.size() - maxStored;
            for (int i = 0; i < excess; i++) {
                String stamp = stamps.get(i);
                Files.deleteIfExists(directory.resolve("lagradar-" + stamp + ".md"));
                Files.deleteIfExists(directory.resolve("lagradar-" + stamp + ".json"));
            }
        } catch (IOException e) {
            // Failing to prune is not worth disturbing the report that was just written.
            logger.warn("Could not prune old reports: " + e.getMessage());
        }
    }

    /** Bridges Paper's command source to the shared command tree. */
    private static final class PaperSourceAdapter implements SourceAdapter<CommandSourceStack> {

        @Override
        public boolean hasPermission(CommandSourceStack source, String node) {
            return source.getSender().hasPermission(node);
        }

        @Override
        public void send(CommandSourceStack source, LrText text) {
            source.getSender().sendMessage(PaperTextRenderer.render(text));
        }

        @Override
        public String displayName(CommandSourceStack source) {
            return source.getSender().getName();
        }

        @Override
        public Optional<Pos> position(CommandSourceStack source) {
            Entity executor = source.getExecutor();
            if (executor == null) {
                return Optional.empty();
            }
            var location = executor.getLocation();
            return Optional.of(new Pos(PaperBridge.toRef(location.getWorld()),
                    location.getBlockX(), location.getBlockY(), location.getBlockZ()));
        }

        @Override
        public List<String> onlinePlayerNames() {
            return PaperBridge.onlinePlayerNames();
        }
    }

    /** Routes core's logging through Bukkit's, with debug gated by configuration. */
    private final class PaperLogger implements LrLogger {

        private final JavaPlugin owner;

        PaperLogger(JavaPlugin owner) {
            this.owner = owner;
        }

        @Override
        public void info(String message) {
            owner.getLogger().info(message);
        }

        @Override
        public void warn(String message) {
            owner.getLogger().warning(message);
        }

        @Override
        public void error(String message, Throwable throwable) {
            owner.getLogger().log(java.util.logging.Level.SEVERE, message, throwable);
        }

        @Override
        public void debug(String message) {
            // Gated by config rather than log level: excessive logging on a busy
            // server is itself a performance problem.
            if (engine != null && engine.config().logging().debug()) {
                owner.getLogger().info("[debug] " + message);
            }
        }
    }
}
