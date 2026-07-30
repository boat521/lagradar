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

import com.lagradar.engine.EngineState;
import com.lagradar.hotspot.Contributor;
import com.lagradar.hotspot.ContributorType;
import com.lagradar.hotspot.EvidenceGrade;
import com.lagradar.hotspot.Reason;
import com.lagradar.text.LrColor;
import com.lagradar.text.LrText;
import com.lagradar.text.Palette;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Where the load is, one line each.
 *
 * <p>The previous version printed four reasons per area, each wrapping across two or three
 * lines of chat. With three areas that is a screen of text nobody reads. Here each area
 * gets one line and at most one short note; the complete evidence, with grades, lives on
 * {@code /lr why}.
 */
public final class HotspotsView {

    /** More than this and the list stops being a shortlist. */
    private static final int MAX_SHOWN = 3;

    private HotspotsView() {
        throw new AssertionError("No instances.");
    }

    public static LrText render(EngineState state, String worldFilter, int limit) {
        List<LrText> lines = new ArrayList<>(10);
        lines.add(Views.title("Where"));
        lines.add(LrText.empty());

        if (!state.hasCensusData()) {
            lines.add(Views.nothingToShow("Still counting. Try again in a few seconds."));
            return LrText.lines(lines);
        }

        List<Contributor> shown = state.contributors().stream()
                .filter(contributor -> contributor.type() != ContributorType.UNKNOWN)
                .filter(contributor -> matchesWorld(contributor, worldFilter))
                .limit(Math.min(limit, MAX_SHOWN))
                .toList();

        if (shown.isEmpty()) {
            addEmpty(lines, state);
            return LrText.lines(lines);
        }

        int rank = 1;
        for (Contributor contributor : shown) {
            lines.add(entry(rank++, contributor));
        }

        lines.add(LrText.empty());
        lines.add(LrText.concat(
                LrText.of("  /lr why", LrColor.AQUA).runOnClick("/lr why").hover("Run /lr why"),
                LrText.of("   why these, and how sure", LrColor.DARK_GRAY)));
        return LrText.lines(lines);
    }

    /**
     * One area, one line, plus at most one short note.
     *
     * <p>The note is only added when there is temporal evidence, because that is the only
     * thing that says anything about <em>this</em> slowdown rather than merely describing
     * what exists.
     */
    private static LrText entry(int rank, Contributor contributor) {
        LrText headline = LrText.concat(
                LrText.of("  " + rank + ". ", LrColor.GRAY),
                LrText.of(StatusView.plainSummary(contributor),
                        Palette.forConfidence(contributor.confidence())));

        LrText clickable = contributor.hotspot()
                .map(hotspot -> headline.runOnClick(hotspot.inspectCommand())
                        .hover("Look inside this area"))
                .orElse(headline);

        boolean correlated = contributor.reasons().stream()
                .anyMatch(reason -> reason.grade() == EvidenceGrade.CORRELATED);
        if (!correlated) {
            return clickable;
        }
        return LrText.lines(clickable,
                LrText.of("     appeared just before the slowdown", LrColor.YELLOW));
    }

    private static void addEmpty(List<LrText> lines, EngineState state) {
        if (!state.isDegraded()) {
            lines.add(Views.nothingToShow("Nothing unusual. The server is running fine."));
            return;
        }
        lines.add(Views.nothingToShow("Nothing in the world looks unusual."));
        lines.add(LrText.empty());
        lines.add(LrText.of("  The cost is probably in code rather than a place.", LrColor.GRAY));
        lines.add(LrText.of("  A profiler such as /spark will show which code.", LrColor.DARK_GRAY));
    }

    /** The full evidence, for when somebody wants to know how sure Lag Radar is. */
    public static LrText renderWhy(EngineState state) {
        List<LrText> lines = new ArrayList<>(20);
        lines.add(Views.title("Why"));
        lines.add(LrText.empty());

        List<Contributor> contributors = state.contributors();
        if (contributors.isEmpty()) {
            lines.add(Views.nothingToShow("Nothing to explain. The server is running fine."));
            return LrText.lines(lines);
        }

        for (Contributor contributor : contributors) {
            lines.add(LrText.concat(
                    LrText.of("  " + StatusView.plainSummary(contributor), LrColor.WHITE),
                    LrText.of("  " + confidencePhrase(contributor), LrColor.DARK_GRAY)));
            for (Reason reason : contributor.reasons()) {
                lines.add(Views.reason(reason));
            }
            lines.add(LrText.empty());
        }

        lines.add(LrText.of("  What the labels mean", LrColor.GRAY));
        lines.add(LrText.of("    observed        measured. reliable.", LrColor.WHITE));
        lines.add(LrText.of("    correlated      happened at the same time. not proof.",
                LrColor.YELLOW));
        lines.add(LrText.of("    known pattern   generally expensive. not measured here.",
                LrColor.GRAY));
        lines.add(LrText.empty());
        lines.add(LrText.of("  A big number does not prove it is the cause.", LrColor.DARK_GRAY));
        return LrText.lines(lines);
    }

    private static String confidencePhrase(Contributor contributor) {
        return String.format(Locale.ROOT, "(%s)", contributor.confidenceLabel());
    }

    private static boolean matchesWorld(Contributor contributor, String worldFilter) {
        if (worldFilter == null || worldFilter.isBlank()) {
            return true;
        }
        return contributor.hotspot()
                .map(hotspot -> hotspot.world().name().equalsIgnoreCase(worldFilter))
                .orElse(false);
    }
}
