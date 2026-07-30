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

import com.lagradar.census.EntityCategory;
import com.lagradar.config.LagRadarConfig;
import com.lagradar.engine.EngineState;
import com.lagradar.hotspot.Contributor;
import com.lagradar.hotspot.ContributorType;
import com.lagradar.hotspot.EvidenceGrade;
import com.lagradar.hotspot.Hotspot;
import com.lagradar.text.LrColor;
import com.lagradar.text.LrText;
import com.lagradar.text.Palette;
import com.lagradar.text.Texts;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The whole answer, in as few lines as will carry it.
 *
 * <p>An earlier version packed in percentiles, a sparkline, memory, GC, entity totals,
 * chunk counts, uptime and self-cost. Every number was accurate and the result was
 * unreadable; a real user's reaction to it was "how do I understand this".
 *
 * <p>This screen answers three questions only: is anything wrong, how bad, and what
 * should I look at. Everything else moved to {@code /lr why} and {@code /lr perf}, where
 * whoever wants it can go and find it. Nothing here wraps.
 */
public final class StatusView {

    private StatusView() {
        throw new AssertionError("No instances.");
    }

    public static LrText render(EngineState state, long nowMillis) {
        List<LrText> lines = new ArrayList<>(12);

        lines.add(Views.banner());
        lines.add(LrText.empty());
        lines.add(headline(state, nowMillis));
        lines.add(LrText.empty());
        lines.add(tickLine(state));
        lines.add(tpsLine(state));

        if (state.isDegraded()) {
            addCause(lines, state);
        }

        lines.add(LrText.empty());
        addFooter(lines, state);
        return LrText.lines(lines);
    }

    /** One line, in words, saying whether anything is wrong. */
    private static LrText headline(EngineState state, long nowMillis) {
        if (!state.isDegraded()) {
            return LrText.concat(
                    LrText.of("  Server is ", LrColor.GRAY),
                    LrText.of("HEALTHY", LrColor.GREEN).bold());
        }
        String since = state.currentIncident()
                .map(incident -> "   started " + Texts.durationText(
                        incident.duration(nowMillis)) + " ago")
                .orElse("");
        return LrText.concat(
                LrText.of("  Server is ", LrColor.GRAY),
                LrText.of(state.severity().displayName().toUpperCase(Locale.ROOT),
                        Palette.forSeverity(state.severity())).bold(),
                LrText.of(since, LrColor.DARK_GRAY));
    }

    private static LrText tickLine(EngineState state) {
        double mspt = state.window1m().meanMspt();
        LrText line = LrText.concat(
                LrText.of("  Tick time  ", LrColor.GRAY),
                LrText.of(String.format(Locale.ROOT, "%.0fms", mspt), Palette.forMspt(mspt)));

        // Shown only when the learned normal is high enough to mean anything. An idle
        // server learns a normal near zero, and printing "normal 0.7ms" next to a
        // perfectly healthy 12ms made the tool look broken.
        if (state.baselineEstablished()) {
            line = line.append(LrText.of(String.format(Locale.ROOT,
                    "   (normal %.0fms)", state.baselineNormalMspt()), LrColor.DARK_GRAY));
        }
        return line;
    }

    private static LrText tpsLine(EngineState state) {
        double tps = state.window1m().tps();
        return LrText.concat(
                LrText.of("  TPS        ", LrColor.GRAY),
                LrText.of(String.format(Locale.ROOT, "%.1f", tps), Palette.forTps(tps)));
    }

    /**
     * The single most likely cause, in plain words.
     *
     * <p>One suspect, not five. A ranked list belongs on {@code /lr hotspots}; someone
     * asking "is my server all right" wants the one thing to go and look at.
     */
    private static void addCause(List<LrText> lines, EngineState state) {
        lines.add(LrText.empty());

        Contributor top = state.contributors().isEmpty() ? null : state.contributors().get(0);
        if (top == null || top.type() == ContributorType.UNKNOWN) {
            lines.add(LrText.of("  Cause", LrColor.GRAY));
            lines.add(LrText.of("    Nothing in the world looks unusual", LrColor.WHITE));
            lines.add(LrText.of("    Likely in code rather than a place", LrColor.DARK_GRAY));
            return;
        }

        lines.add(LrText.of("  Likely cause", LrColor.GRAY));
        lines.add(LrText.concat(
                LrText.of("    ", LrColor.GRAY),
                LrText.of(plainSummary(top), LrColor.WHITE)));

        // A short human sentence rather than an evidence tag. The tags still exist on
        // /lr why, where there is room to explain what they mean.
        boolean correlated = top.reasons().stream()
                .anyMatch(reason -> reason.grade() == EvidenceGrade.CORRELATED);
        if (correlated) {
            lines.add(LrText.of("    Appeared just before things slowed down",
                    LrColor.YELLOW));
        }
    }

    /**
     * A contributor as one short phrase.
     *
     * <p>"3,732 villagers at x472 z-40" rather than a comma-separated inventory of every
     * category present. The dominant thing is what somebody acts on.
     */
    static String plainSummary(Contributor contributor) {
        Hotspot hotspot = contributor.hotspot().orElse(null);
        if (hotspot == null) {
            return contributor.title();
        }

        EntityCategory dominant = hotspot.counts()
                .dominantEntityCategory(LagRadarConfig.defaults().hotspots().entityWeightArray());
        String what = dominant == null
                ? Texts.numberText(hotspot.counts().total()) + " block entities"
                : Texts.numberText(hotspot.counts().of(dominant)) + " "
                        + dominant.displayName().toLowerCase(Locale.ROOT);

        return what + " at x" + hotspot.blockX() + " z" + hotspot.blockZ();
    }

    /**
     * The command list, so there is nothing to discover elsewhere.
     *
     * <p>With five commands a help screen is more overhead than help, so they are simply
     * listed here where somebody will already be looking.
     */
    private static void addFooter(List<LrText> lines, EngineState state) {
        lines.add(command("/lr info", "Everything, with evidence"));
        lines.add(command("/lr here", "What is in this chunk"));
        lines.add(command("/lr history", "Past lag"));
        lines.add(command("/lr report", "A file you can share"));
    }

    /** Command hints are padded to a fixed column so the descriptions line up. */
    private static final int COMMAND_COLUMN = 13;

    private static LrText command(String command, String description) {
        String padding = " ".repeat(Math.max(1, COMMAND_COLUMN - command.length()));
        return LrText.concat(
                LrText.of("  " + command, LrColor.AQUA)
                        .runOnClick(command)
                        .hover("Run " + command),
                LrText.of(padding + description, LrColor.DARK_GRAY));
    }
}
