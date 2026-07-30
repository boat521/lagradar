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
import com.lagradar.command.views.HereView;
import com.lagradar.command.views.HistoryView;
import com.lagradar.command.views.InfoView;
import com.lagradar.command.views.StatusView;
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
import java.util.function.Supplier;

/**
 * Five commands, written once and shared by every platform.
 *
 * <p>There were twelve. A real user's verdict was "way too crowded and too many commands
 * and you don't know what's going on", which was fair: {@code status}, {@code where},
 * {@code hotspots}, {@code why} and {@code perf} were five different doors onto largely
 * the same information, and nothing told you which one you wanted.
 *
 * <p>Now there is one door per question somebody actually asks:
 *
 * <ul>
 *   <li>{@code /lr} — is anything wrong?
 *   <li>{@code /lr info} — tell me everything.
 *   <li>{@code /lr here} — what is in this spot?
 *   <li>{@code /lr history} — has this happened before?
 *   <li>{@code /lr report} — give me something to share.
 *   <li>{@code /lr reload} — re-read the config.
 * </ul>
 *
 * <p>Both platforms drive Brigadier, so this tree is generic over the source type and each
 * platform simply registers it. Parsing, permissions, and every line of output are shared.
 *
 * @param <S> the platform's Brigadier command source
 */
public final class LagRadarCommands<S> {

    private final SourceAdapter<S> adapter;

    /**
     * Resolved when a command runs, not when the tree is built.
     *
     * <p>Fabric fires its command-registration callback <em>before</em> the server-started
     * event, so an engine captured at construction time would still be null and the tree
     * would silently fail to register. Looking it up lazily makes registration independent
     * of platform startup ordering.
     */
    private final Supplier<DiagnosticsEngine> engineSupplier;

    private final Runnable reloadAction;
    private final Consumer<S> reportAction;

    public LagRadarCommands(
            SourceAdapter<S> adapter,
            Supplier<DiagnosticsEngine> engineSupplier,
            Runnable reloadAction,
            Consumer<S> reportAction) {
        this.adapter = adapter;
        this.engineSupplier = engineSupplier;
        this.reloadAction = reloadAction;
        this.reportAction = reportAction;
    }

    /** Convenience for platforms that already have the engine when registering. */
    public LagRadarCommands(
            SourceAdapter<S> adapter,
            DiagnosticsEngine engine,
            Runnable reloadAction,
            Consumer<S> reportAction) {
        this(adapter, () -> engine, reloadAction, reportAction);
    }

    private DiagnosticsEngine engine() {
        return engineSupplier.get();
    }

    public LiteralCommandNode<S> build() {
        return LiteralArgumentBuilder.<S>literal(LagRadar.ID)
                .requires(source -> can(source, Permissions.USE))
                // A bare /lr answers the question people actually have.
                .executes(context -> send(context, StatusView.render(engine().state(), now())))
                .then(literal("info", Permissions.USE,
                        context -> send(context, InfoView.render(engine().state(), now()))))
                .then(here())
                .then(history())
                .then(literal("report", Permissions.REPORT, context -> {
                    reportAction.accept(context.getSource());
                    return 1;
                }))
                .then(literal("reload", Permissions.ADMIN, context -> {
                    reloadAction.run();
                    return send(context, info("Config reloaded. History was kept."));
                }))
                .build();
    }

    // ------------------------------------------------------------------ subtrees

    /**
     * {@code /lr here}, optionally with explicit coordinates.
     *
     * <p>The bare form uses the caller's position, which is what somebody standing in a
     * suspicious area wants. Coordinates exist so the console can use it too, and so a
     * clicked link from the info screen can point somewhere specific.
     */
    private LiteralArgumentBuilder<S> here() {
        return LiteralArgumentBuilder.<S>literal("here")
                .requires(source -> can(source, Permissions.USE))
                .executes(this::inspectAtSender)
                .then(worldArgument()
                        .then(RequiredArgumentBuilder.<S, Integer>argument("chunkX",
                                        IntegerArgumentType.integer())
                                .then(RequiredArgumentBuilder.<S, Integer>argument("chunkZ",
                                                IntegerArgumentType.integer())
                                        .executes(this::inspectAtCoordinates))));
    }

    private LiteralArgumentBuilder<S> history() {
        return LiteralArgumentBuilder.<S>literal("history")
                .requires(source -> can(source, Permissions.USE))
                .executes(context -> send(context, HistoryView.renderList(
                        engine().incidents().recent(10), engine().incidents().current(), now())))
                .then(RequiredArgumentBuilder.<S, Integer>argument("id",
                                IntegerArgumentType.integer(1))
                        .executes(context -> {
                            int id = IntegerArgumentType.getInteger(context, "id");
                            return engine().incidents().byId(id)
                                    .map(incident -> send(context,
                                            HistoryView.renderDetail(incident, now())))
                                    .orElseGet(() -> send(context, error(
                                            "No lag recorded as #" + id + ". "
                                                    + "Try /lr history.")));
                        }));
    }

    private int inspectAtSender(CommandContext<S> context) {
        Optional<Pos> position = adapter.position(context.getSource());
        if (position.isEmpty()) {
            return send(context, error("The console is not standing anywhere. "
                    + "Use /lr here <world> <chunkX> <chunkZ>."));
        }
        Pos pos = position.get();
        return send(context, HereView.render(engine().bridge()
                .inspectChunk(pos.world(), pos.chunk().x(), pos.chunk().z())));
    }

    private int inspectAtCoordinates(CommandContext<S> context) {
        String worldName = StringArgumentType.getString(context, "world");
        Optional<WorldRef> world = engine().worlds().stream()
                .filter(candidate -> candidate.name().equalsIgnoreCase(worldName))
                .findFirst();

        if (world.isEmpty()) {
            return send(context, error("There is no world called \"" + worldName + "\"."));
        }

        ChunkDetail detail = engine().bridge().inspectChunk(world.get(),
                IntegerArgumentType.getInteger(context, "chunkX"),
                IntegerArgumentType.getInteger(context, "chunkZ"));
        return send(context, HereView.render(detail));
    }

    // ------------------------------------------------------------------- helpers

    private RequiredArgumentBuilder<S, String> worldArgument() {
        return RequiredArgumentBuilder.<S, String>argument("world", StringArgumentType.word())
                .suggests((context, builder) -> {
                    String remaining = builder.getRemainingLowerCase();
                    engine().worlds().stream()
                            .map(WorldRef::name)
                            .filter(name -> name.toLowerCase(java.util.Locale.ROOT)
                                    .startsWith(remaining))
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
