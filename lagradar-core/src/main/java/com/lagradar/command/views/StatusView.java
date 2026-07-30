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

import com.lagradar.LagRadar;
import com.lagradar.engine.EngineState;
import com.lagradar.hotspot.Contributor;
import com.lagradar.hotspot.ContributorType;
import com.lagradar.stats.HealthSample;
import com.lagradar.text.Glyphs;
import com.lagradar.text.LrColor;
import com.lagradar.text.LrText;
import com.lagradar.text.Palette;
import com.lagradar.text.Texts;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The one-screen answer to "is my server all right".
 *
 * <p>Deliberately short. An admin runs this while something is going wrong and needs
 * a verdict in one glance, not a wall of numbers to interpret. The verdict line comes
 * first and says what it means in words; the numbers back it up underneath.
 */
public final class StatusView {

    private StatusView() {
        throw new AssertionError("No instances.");
    }

    /**
     * @param nowMillis current time, passed in rather than read from the system
     *                  clock: core takes its time injected so every view is
     *                  deterministic under test
     */
    public static LrText render(EngineState state, long nowMillis) {
        List<LrText> lines = new ArrayList<>(10);

        lines.add(Views.title("Status"));
        lines.add(verdict(state, nowMillis));
        lines.add(performanceLine(state));
        lines.add(sparklineLine(state));
        memoryLine(state).ifPresent(lines::add);
        worldLine(state).ifPresent(lines::add);
        topSuspect(state).ifPresent(lines::add);
        lines.add(footer(state));

        return LrText.lines(lines);
    }

    /** The headline: a plain-English verdict rather than a number to decode. */
    private static LrText verdict(EngineState state, long nowMillis) {
        LrColor color = Palette.forSeverity(state.severity());

        if (state.isHealthy()) {
            return LrText.concat(
                    LrText.of("  Healthy", color).bold(),
                    LrText.of(" " + Glyphs.dash() + " nothing needs attention", LrColor.GRAY));
        }

        String detail = state.currentIncident()
                .map(incident -> " for " + Texts.durationText(incident.duration(nowMillis)))
                .orElse("");

        return LrText.concat(
                LrText.of("  " + state.severity().displayName(), color).bold(),
                LrText.of(" " + Glyphs.dash() + " performance is degraded" + detail, LrColor.GRAY));
    }

    private static LrText performanceLine(EngineState state) {
        var window = state.window1m();
        LrText line = LrText.concat(
                LrText.of("  TPS ", LrColor.GRAY),
                LrText.of(Texts.decimalText(window.tps()), Palette.forTps(window.tps())),
                LrText.of("   MSPT ", LrColor.GRAY),
                LrText.of(Texts.decimalText(window.meanMspt()) + "ms", Palette.forMspt(window.meanMspt())),
                LrText.of("   p95 ", LrColor.GRAY),
                LrText.of(Texts.decimalText(window.p95()) + "ms", Palette.forMspt(window.p95())));

        // Only mention the learned normal once it means something.
        if (state.baselineEstablished()) {
            line = line.append(LrText.concat(
                    LrText.of("   normal ", LrColor.DARK_GRAY),
                    LrText.of(Texts.decimalText(state.baselineNormalMspt()) + "ms", LrColor.DARK_GRAY)));
        }
        return line;
    }

    private static LrText sparklineLine(EngineState state) {
        double[] history = state.msptHistory();
        if (history.length < 2) {
            return LrText.of("  Collecting history" + Glyphs.ellipsis(), LrColor.DARK_GRAY);
        }
        return LrText.concat(
                LrText.of("  Last minute  ", LrColor.GRAY),
                Texts.sparkline(history, 35.0, 50.0));
    }

    private static java.util.Optional<LrText> memoryLine(EngineState state) {
        HealthSample health = state.health();
        if (health == null) {
            return java.util.Optional.empty();
        }
        double fraction = health.heapFraction();
        return java.util.Optional.of(LrText.concat(
                LrText.of("  Memory ", LrColor.GRAY),
                Texts.bar(fraction, 10, Palette.forHeapFraction(fraction)),
                LrText.of(" " + Texts.percentText(fraction), Palette.forHeapFraction(fraction)),
                LrText.of("   GC ", LrColor.GRAY),
                LrText.of(Texts.percentText(state.gcTimeFraction()),
                        state.gcTimeFraction() >= 0.15 ? LrColor.GOLD : LrColor.GREEN),
                LrText.of("   Players ", LrColor.GRAY),
                LrText.of(String.valueOf(health.players()), LrColor.WHITE)));
    }

    private static java.util.Optional<LrText> worldLine(EngineState state) {
        if (!state.hasCensusData()) {
            return java.util.Optional.of(LrText.of("  Counting entities" + Glyphs.ellipsis(), LrColor.DARK_GRAY));
        }
        var totals = state.census().totals();
        HealthSample health = state.health();
        return java.util.Optional.of(LrText.concat(
                LrText.of("  Entities ", LrColor.GRAY),
                LrText.of(Texts.numberText(totals.totalEntities()), LrColor.WHITE),
                LrText.of("   Block entities ", LrColor.GRAY),
                LrText.of(Texts.numberText(totals.totalBlockEntities()), LrColor.WHITE),
                LrText.of("   Chunks ", LrColor.GRAY),
                LrText.of(Texts.numberText(health == null ? 0 : health.loadedChunks()), LrColor.WHITE)));
    }

    /** Named only while something is actually wrong, and only with evidence. */
    private static java.util.Optional<LrText> topSuspect(EngineState state) {
        if (!state.isDegraded() || state.contributors().isEmpty()) {
            return java.util.Optional.empty();
        }
        Contributor top = state.contributors().get(0);
        if (top.type() == ContributorType.UNKNOWN) {
            return java.util.Optional.of(
                    LrText.of("  No clear contributor " + Glyphs.dash() + " see /lagradar hotspots", LrColor.GRAY));
        }
        return java.util.Optional.of(LrText.concat(
                LrText.of("  Most suspicious  ", LrColor.GRAY),
                LrText.of(top.title(), Palette.forConfidence(top.confidence()))
                        .runOnClick("/lagradar hotspots")
                        .hover(top.confidenceLabel() + ", click for detail")));
    }

    /**
     * Lag Radar's own cost, shown so admins can audit the low-overhead claim rather
     * than take it on trust.
     */
    private static LrText footer(EngineState state) {
        return LrText.of(String.format(Locale.ROOT,
                "  %s %s " + Glyphs.middot() + " own cost %.3fms/tick " + Glyphs.middot() + " uptime %s",
                LagRadar.NAME, LagRadar.VERSION, state.selfCostMillisPerTick(),
                Texts.durationText(Duration.ofMillis(state.uptimeMillis()))), LrColor.DARK_GRAY);
    }
}
