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
package com.lagradar.command.views;

import com.lagradar.census.BlockEntityCategory;
import com.lagradar.census.CategoryCounts;
import com.lagradar.census.EntityCategory;
import com.lagradar.census.WorldCensus;
import com.lagradar.engine.EngineState;
import com.lagradar.text.Glyphs;
import com.lagradar.text.LrText;
import com.lagradar.text.Texts;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Per-dimension load, and the entity breakdown behind it. */
public final class WorldsView {

    private WorldsView() {
        throw new AssertionError("No instances.");
    }

    public static LrText renderWorlds(EngineState state) {
        List<LrText> lines = new ArrayList<>(8);
        lines.add(Views.title("Worlds"));

        if (!state.hasCensusData()) {
            lines.add(Views.nothingToShow("Still counting entities. Try again in a few seconds."));
            return LrText.lines(lines);
        }

        double total = state.census().allWorlds().stream()
                .mapToDouble(WorldCensus::totalWeighted)
                .sum();

        List<String[]> rows = new ArrayList<>();
        rows.add(new String[] {"World", "Chunks", "Entities", "Block entities", "Share"});
        for (WorldCensus world : state.census().allWorlds()) {
            rows.add(new String[] {
                world.world().name(),
                Texts.numberText(world.chunksScanned()),
                Texts.numberText(world.counts().totalEntities()),
                Texts.numberText(world.counts().totalBlockEntities()),
                total <= 0.0 ? Glyphs.dash() : Texts.percentText(world.totalWeighted() / total)});
        }

        lines.add(Texts.table(rows, new Texts.Alignment[] {
            Texts.Alignment.LEFT, Texts.Alignment.RIGHT, Texts.Alignment.RIGHT,
            Texts.Alignment.RIGHT, Texts.Alignment.RIGHT}));

        lines.add(Views.hint("Share is of estimated tick cost, not raw entity count, so a "
                + "dimension full of item frames ranks lower than one full of villagers."));
        return LrText.lines(lines);
    }

    public static LrText renderEntities(EngineState state, String worldFilter) {
        List<LrText> lines = new ArrayList<>(20);
        lines.add(Views.title("Entities"));

        if (!state.hasCensusData()) {
            lines.add(Views.nothingToShow("Still counting entities. Try again in a few seconds."));
            return LrText.lines(lines);
        }

        CategoryCounts counts = countsFor(state, worldFilter);
        if (counts == null) {
            lines.add(Views.error("No world called \"" + worldFilter + "\"."));
            return LrText.lines(lines);
        }

        List<String[]> rows = new ArrayList<>();
        rows.add(new String[] {"Category", "Count", "Est. cost"});
        for (EntityCategory category : EntityCategory.values()) {
            int count = counts.of(category);
            if (count > 0) {
                rows.add(new String[] {
                    category.displayName(),
                    Texts.numberText(count),
                    String.format(Locale.ROOT, "%.0f", count * category.defaultWeight())});
            }
        }
        for (BlockEntityCategory category : BlockEntityCategory.values()) {
            int count = counts.of(category);
            if (count > 0) {
                rows.add(new String[] {
                    category.displayName(),
                    Texts.numberText(count),
                    String.format(Locale.ROOT, "%.0f", count * category.defaultWeight())});
            }
        }

        if (rows.size() == 1) {
            lines.add(Views.nothingToShow("Nothing loaded to count."));
            return LrText.lines(lines);
        }

        lines.add(Texts.table(rows, new Texts.Alignment[] {
            Texts.Alignment.LEFT, Texts.Alignment.RIGHT, Texts.Alignment.RIGHT}));
        lines.add(Views.hint("Estimated cost is relative, not milliseconds. It exists to rank "
                + "categories against each other."));
        return LrText.lines(lines);
    }

    private static CategoryCounts countsFor(EngineState state, String worldFilter) {
        if (worldFilter == null || worldFilter.isBlank()) {
            return state.census().totals();
        }
        for (WorldCensus world : state.census().allWorlds()) {
            if (world.world().name().equalsIgnoreCase(worldFilter)) {
                return world.counts();
            }
        }
        return null;
    }
}
