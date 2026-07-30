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
package com.lagradar.command;

import com.lagradar.LagRadar;
import com.lagradar.command.views.HelpView;
import com.lagradar.command.views.HotspotsView;
import com.lagradar.command.views.IncidentsView;
import com.lagradar.command.views.InspectView;
import com.lagradar.command.views.PerfView;
import com.lagradar.command.views.StatusView;
import com.lagradar.command.views.WorldsView;
import com.lagradar.engine.DiagnosticsEngine;
import com.lagradar.platform.ChunkDetail;
import com.lagradar.platform.Pos;
import com.lagradar.platform.WorldRef;
import com.lagradar.text.LrColor;
import com.lagradar.text.LrText;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * The entire command surface, written once.
 *
 * <p>Paper and Fabric both drive Brigadier, differing only in their source type, so
 * this tree is generic over {@code S} and each platform simply registers it. Parsing,
 * permissions, tab completion, and every line of output are therefore shared, and the
 * two platforms cannot drift apart.
 *
 * <p>Arguments are idiomatic Brigadier nodes — literals and typed arguments — rather
 * than {@code --flag} strings, which Brigadier neither parses nor completes.
 *
 * @param <S> the platform's Brigadier command source
 */
public final class LagRadarCommands<S> {

    private final SourceAdapter<S> adapter;
    private final DiagnosticsEngine engine;
    private final Runnable reloadAction;
    private final Consumer<S> reportAction;

    /**
     * @param reloadAction re-reads config and applies it; supplied by the platform
     *                     because config lives in a platform-specific directory
     * @param reportAction writes a report and tells the source where it went
     */
    public LagRadarCommands(
            SourceAdapter<S> adapter,
            DiagnosticsEngine engine,
            Runnable reloadAction,
            Consumer<S> reportAction) {
        this.adapter = adapter;
        this.engine = engine;
        this.reloadAction = reloadAction;
        this.reportAction = reportAction;
    }

    public LiteralCommandNode<S> build() {
        return LiteralArgumentBuilder.<S>literal(LagRadar.ID)
                .requires(source -> can(source, Permissions.USE))
                // A bare /lagradar shows status: the question people actually have.
                .executes(context -> send(context, StatusView.render(engine.state(), now())))
                .then(literal("status", Permissions.USE,
                        context -> send(context, StatusView.render(engine.state(), now()))))
                .then(perf())
                .then(hotspots("hotspots"))
                .then(hotspots("where"))
                .then(literal("why", Permissions.HOTSPOTS,
                        context -> send(context, HotspotsView.renderWhy(engine.state()))))
                .then(entities())
                .then(literal("worlds", Permissions.USE,
                        context -> send(context, WorldsView.renderWorlds(engine.state()))))
                .then(incidents())
                .then(inspect())
                .then(literal("report", Permissions.REPORT, context -> {
                    reportAction.accept(context.getSource());
                    return 1;
                }))
                .then(literal("reload", Permissions.RELOAD, context -> {
                    reloadAction.run();
                    return send(context, info("Configuration reloaded. "
                            + "Measurement history was kept."));
                }))
                .then(literal("help", Permissions.USE, context -> send(context, HelpView.render())))
                .build();
    }

    // ------------------------------------------------------------------ subtrees

    private LiteralArgumentBuilder<S> perf() {
        LiteralArgumentBuilder<S> node = LiteralArgumentBuilder.<S>literal("perf")
                .requires(source -> can(source, Permissions.USE))
                .executes(context -> send(context, PerfView.render(engine.state(), "1m")));

        for (String window : new String[] {"1m", "5m", "15m"}) {
            node = node.then(LiteralArgumentBuilder.<S>literal(window)
                    .executes(context -> send(context, PerfView.render(engine.state(), window))));
        }
        return node;
    }

    private LiteralArgumentBuilder<S> hotspots(String name) {
        return LiteralArgumentBuilder.<S>literal(name)
                .requires(source -> can(source, Permissions.HOTSPOTS))
                .executes(context -> send(context, HotspotsView.render(
                        engine.state(), null, engine.config().hotspots().limit())))
                .then(worldArgument()
                        .executes(context -> send(context, HotspotsView.render(
                                engine.state(), StringArgumentType.getString(context, "world"),
                                engine.config().hotspots().limit())))
                        .then(RequiredArgumentBuilder.<S, Integer>argument("limit",
                                        IntegerArgumentType.integer(1, 25))
                                .executes(context -> send(context, HotspotsView.render(
                                        engine.state(),
                                        StringArgumentType.getString(context, "world"),
                                        IntegerArgumentType.getInteger(context, "limit"))))));
    }

    private LiteralArgumentBuilder<S> entities() {
        return LiteralArgumentBuilder.<S>literal("entities")
                .requires(source -> can(source, Permissions.HOTSPOTS))
                .executes(context -> send(context, WorldsView.renderEntities(engine.state(), null)))
                .then(worldArgument()
                        .executes(context -> send(context, WorldsView.renderEntities(
                                engine.state(), StringArgumentType.getString(context, "world")))));
    }

    private LiteralArgumentBuilder<S> incidents() {
        return LiteralArgumentBuilder.<S>literal("incidents")
                .requires(source -> can(source, Permissions.INCIDENTS))
                .executes(context -> send(context, IncidentsView.renderList(
                        engine.incidents().recent(10), engine.incidents().current(), now())))
                .then(RequiredArgumentBuilder.<S, Integer>argument("id",
                                IntegerArgumentType.integer(1))
                        .executes(context -> {
                            int id = IntegerArgumentType.getInteger(context, "id");
                            return engine.incidents().byId(id)
                                    .map(incident -> send(context,
                                            IncidentsView.renderDetail(incident, now())))
                                    .orElseGet(() -> send(context, error(
                                            "No incident #" + id + ". "
                                                    + "Run /lagradar incidents to see recent ones.")));
                        }));
    }

    private LiteralArgumentBuilder<S> inspect() {
        return LiteralArgumentBuilder.<S>literal("inspect")
                .requires(source -> can(source, Permissions.INSPECT))
                .then(LiteralArgumentBuilder.<S>literal("here")
                        .executes(this::inspectHere))
                .then(worldArgument()
                        .then(RequiredArgumentBuilder.<S, Integer>argument("chunkX",
                                        IntegerArgumentType.integer())
                                .then(RequiredArgumentBuilder.<S, Integer>argument("chunkZ",
                                                IntegerArgumentType.integer())
                                        .executes(this::inspectAt))));
    }

    /**
     * Inspects the chunk the caller is standing in.
     *
     * <p>Console has no position, so this explains itself rather than throwing or
     * silently doing nothing.
     */
    private int inspectHere(CommandContext<S> context) {
        Optional<Pos> position = adapter.position(context.getSource());
        if (position.isEmpty()) {
            return send(context, error("\"inspect here\" needs a position, and the console "
                    + "does not have one. Use /lagradar inspect <world> <chunkX> <chunkZ>."));
        }
        Pos pos = position.get();
        return send(context, InspectView.render(engine.bridge()
                .inspectChunk(pos.world(), pos.chunk().x(), pos.chunk().z())));
    }

    private int inspectAt(CommandContext<S> context) {
        String worldName = StringArgumentType.getString(context, "world");
        Optional<WorldRef> world = engine.worlds().stream()
                .filter(candidate -> candidate.name().equalsIgnoreCase(worldName))
                .findFirst();

        if (world.isEmpty()) {
            return send(context, error("No world called \"" + worldName + "\"."));
        }

        ChunkDetail detail = engine.bridge().inspectChunk(world.get(),
                IntegerArgumentType.getInteger(context, "chunkX"),
                IntegerArgumentType.getInteger(context, "chunkZ"));
        return send(context, InspectView.render(detail));
    }

    // ------------------------------------------------------------------- helpers

    private RequiredArgumentBuilder<S, String> worldArgument() {
        return RequiredArgumentBuilder.<S, String>argument("world", StringArgumentType.word())
                .suggests((context, builder) -> {
                    String remaining = builder.getRemainingLowerCase();
                    engine.worlds().stream()
                            .map(WorldRef::name)
                            .filter(name -> name.toLowerCase(java.util.Locale.ROOT).startsWith(remaining))
                            .forEach(builder::suggest);
                    return builder.buildFuture();
                });
    }

    private LiteralArgumentBuilder<S> literal(
            String name, String permission, com.mojang.brigadier.Command<S> action) {
        return LiteralArgumentBuilder.<S>literal(name)
                .requires(source -> can(source, permission))
                .executes(action);
    }

    /** {@code lagradar.admin} implies every other node. */
    private boolean can(S source, String permission) {
        return adapter.hasPermission(source, permission)
                || adapter.hasPermission(source, Permissions.ADMIN);
    }

    private int send(CommandContext<S> context, LrText text) {
        adapter.send(context.getSource(), text);
        return 1;
    }

    private static LrText error(String message) {
        return LrText.concat(
                LrText.of("[" + LagRadar.NAME + "] ", LrColor.AQUA),
                LrText.of(message, LrColor.RED));
    }

    private static LrText info(String message) {
        return LrText.concat(
                LrText.of("[" + LagRadar.NAME + "] ", LrColor.AQUA),
                LrText.of(message, LrColor.WHITE));
    }

    private static long now() {
        return System.currentTimeMillis();
    }
}
