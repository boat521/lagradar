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
import com.lagradar.engine.EngineState;
import com.lagradar.hotspot.Contributor;
import com.lagradar.hotspot.ContributorType;
import com.lagradar.hotspot.Reason;
import com.lagradar.stats.HealthSample;
import com.lagradar.stats.WindowStats;
import com.lagradar.text.LrColor;
import com.lagradar.text.LrText;
import com.lagradar.text.Palette;
import com.lagradar.text.Texts;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Everything, on one screen.
 *
 * <p>This replaces what used to be five separate commands — {@code perf}, {@code entities},
 * {@code worlds}, {@code hotspots} and {@code why} — which between them offered five doors
 * onto much the same information with nothing to indicate which one you wanted.
 *
 * <p>It is deliberately the long screen, because it is the one you type when you want
 * detail. Sections are separated by blank lines so it can be skimmed, and every line is
 * kept short enough not to wrap in a default chat window, since wrapped lines were what
 * made the old output unreadable.
 */
public final class InfoView {

    /** Areas worth listing. Beyond three this stops being a shortlist. */
    private static final int MAX_AREAS = 3;

    /** Entity categories worth a row. Beyond this it is noise. */
    private static final int MAX_CATEGORIES = 5;

    private InfoView() {
        throw new AssertionError("No instances.");
    }

    public static LrText render(EngineState state, long nowMillis) {
        List<LrText> lines = new ArrayList<>(24);

        lines.add(Views.title("Info"));
        lines.add(LrText.empty());
        addVerdict(lines, state, nowMillis);
        lines.add(LrText.empty());
        addNumbers(lines, state);
        addAreas(lines, state);
        addLoaded(lines, state);
        addLabels(lines, state);

        return LrText.lines(lines);
    }

    private static void addVerdict(List<LrText> lines, EngineState state, long nowMillis) {
        String since = state.currentIncident()
                .map(incident -> "   started " + Texts.durationText(incident.duration(nowMillis))
                        + " ago")
                .orElse("");
        lines.add(LrText.concat(
                LrText.of("  Server is ", LrColor.GRAY),
                LrText.of(state.severity().displayName().toUpperCase(Locale.ROOT),
                        Palette.forSeverity(state.severity())).bold(),
                LrText.of(since, LrColor.DARK_GRAY)));
    }

    /**
     * The numbers, four lines.
     *
     * <p>Worst tick is included because a server can average a healthy figure while
     * stuttering badly, and the average alone conceals that completely.
     */
    private static void addNumbers(List<LrText> lines, EngineState state) {
        WindowStats window = state.window1m();

        LrText tick = LrText.concat(
                LrText.of("  Tick time   ", LrColor.GRAY),
                LrText.of(String.format(Locale.ROOT, "%.0fms", window.meanMspt()),
                        Palette.forMspt(window.meanMspt())));
        if (state.baselineEstablished()) {
            tick = tick.append(LrText.of(String.format(Locale.ROOT,
                    "   normally %.0fms", state.baselineNormalMspt()), LrColor.DARK_GRAY));
        }
        lines.add(tick);

        lines.add(LrText.concat(
                LrText.of("  TPS         ", LrColor.GRAY),
                LrText.of(String.format(Locale.ROOT, "%.1f", window.tps()),
                        Palette.forTps(window.tps()))));

        lines.add(LrText.concat(
                LrText.of("  Worst tick  ", LrColor.GRAY),
                LrText.of(String.format(Locale.ROOT, "%.0fms", window.maxMspt()),
                        Palette.forMspt(window.maxMspt())),
                LrText.of("   in the last minute", LrColor.DARK_GRAY)));

        HealthSample health = state.health();
        if (health != null) {
            lines.add(LrText.concat(
                    LrText.of("  Memory      ", LrColor.GRAY),
                    LrText.of(Texts.percentText(health.heapFraction()),
                            Palette.forHeapFraction(health.heapFraction())),
                    LrText.of("   GC " + Texts.percentText(state.gcTimeFraction()),
                            state.gcTimeFraction() >= 0.15 ? LrColor.GOLD : LrColor.DARK_GRAY)));
        }
    }

    /** Suspicious areas with their evidence, at most three. */
    private static void addAreas(List<LrText> lines, EngineState state) {
        lines.add(LrText.empty());

        if (!state.hasCensusData()) {
            lines.add(LrText.of("  Still counting what is loaded.", LrColor.GRAY));
            return;
        }

        List<Contributor> areas = state.contributors().stream()
                .filter(contributor -> contributor.type() != ContributorType.UNKNOWN)
                .limit(MAX_AREAS)
                .toList();

        if (areas.isEmpty()) {
            if (state.isDegraded()) {
                lines.add(LrText.of("  Nothing in the world looks unusual.", LrColor.GRAY));
                lines.add(LrText.of("  Probably code. Try /spark profiler.", LrColor.DARK_GRAY));
            } else {
                lines.add(LrText.of("  Nothing suspicious.", LrColor.GRAY));
            }
            return;
        }

        lines.add(LrText.of("  Suspicious", LrColor.GRAY));
        int rank = 1;
        for (Contributor contributor : areas) {
            LrText headline = LrText.concat(
                    LrText.of("   " + rank++ + ". ", LrColor.GRAY),
                    LrText.of(StatusView.plainSummary(contributor),
                            Palette.forConfidence(contributor.confidence())),
                    LrText.of("  " + contributor.confidenceLabel(), LrColor.DARK_GRAY));

            lines.add(contributor.hotspot()
                    .map(hotspot -> headline.runOnClick(hotspot.inspectCommand())
                            .hover("Look inside this area"))
                    .orElse(headline));

            for (Reason reason : contributor.reasons()) {
                lines.add(Views.reason(reason));
            }
        }
    }

    /** What is loaded, by category, biggest cost first. */
    private static void addLoaded(List<LrText> lines, EngineState state) {
        if (!state.hasCensusData()) {
            return;
        }
        CategoryCounts totals = state.census().totals();
        if (totals.total() == 0) {
            return;
        }

        double[] entityWeights = com.lagradar.config.LagRadarConfig.defaults()
                .hotspots().entityWeightArray();
        double[] blockWeights = com.lagradar.config.LagRadarConfig.defaults()
                .hotspots().blockEntityWeightArray();

        record Row(String label, int count, double cost) {
        }
        List<Row> rows = new ArrayList<>();
        for (EntityCategory category : EntityCategory.values()) {
            int count = totals.of(category);
            if (count > 0) {
                rows.add(new Row(category.displayName(), count,
                        count * entityWeights[category.ordinal()]));
            }
        }
        for (BlockEntityCategory category : BlockEntityCategory.values()) {
            int count = totals.of(category);
            if (count > 0) {
                rows.add(new Row(category.displayName(), count,
                        count * blockWeights[category.ordinal()]));
            }
        }
        // Ordered by estimated cost, not by count: 480 villagers matter more than
        // 3,000 signs and ordering by count would bury that.
        rows.sort((a, b) -> Double.compare(b.cost(), a.cost()));

        lines.add(LrText.empty());
        lines.add(LrText.of("  Loaded", LrColor.GRAY));

        List<String[]> table = new ArrayList<>();
        for (Row row : rows.stream().limit(MAX_CATEGORIES).toList()) {
            table.add(new String[] {"   " + row.label(), Texts.numberText(row.count())});
        }
        lines.add(Texts.table(table,
                new Texts.Alignment[] {Texts.Alignment.LEFT, Texts.Alignment.RIGHT}));
    }

    /** What the evidence labels mean, explained where they are used. */
    private static void addLabels(List<LrText> lines, EngineState state) {
        boolean anyReasons = state.contributors().stream()
                .anyMatch(contributor -> !contributor.reasons().isEmpty());
        if (!anyReasons) {
            return;
        }

        lines.add(LrText.empty());
        lines.add(LrText.of("  observed", LrColor.WHITE)
                .append(LrText.of("        measured. reliable.", LrColor.DARK_GRAY)));
        lines.add(LrText.of("  correlated", LrColor.YELLOW)
                .append(LrText.of("      same time. not proof.", LrColor.DARK_GRAY)));
        lines.add(LrText.of("  pattern", LrColor.GRAY)
                .append(LrText.of("         usually expensive.", LrColor.DARK_GRAY)));
    }
}
