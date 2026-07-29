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
import com.lagradar.hotspot.Hotspot;
import com.lagradar.hotspot.Reason;
import com.lagradar.text.LrColor;
import com.lagradar.text.LrText;
import com.lagradar.text.Palette;
import java.util.ArrayList;
import java.util.List;

/**
 * The ranked list of what looks suspicious, and why.
 *
 * <p>This is the screen the whole product points at. Three things it must get right:
 * every claim carries its evidence grade, every area is clickable through to
 * inspection so investigation is a click rather than transcribing coordinates, and
 * an empty list reads as an answer rather than as a broken command.
 */
public final class HotspotsView {

    private HotspotsView() {
        throw new AssertionError("No instances.");
    }

    public static LrText render(EngineState state, String worldFilter, int limit) {
        List<LrText> lines = new ArrayList<>(16);
        lines.add(Views.title("Hotspots"));

        if (!state.hasCensusData()) {
            lines.add(Views.nothingToShow("Still counting entities. Try again in a few seconds."));
            return LrText.lines(lines);
        }

        List<Contributor> contributors = state.contributors().stream()
                .filter(contributor -> matchesWorld(contributor, worldFilter))
                .limit(limit)
                .toList();

        if (contributors.isEmpty() || onlyUnknown(contributors)) {
            return LrText.lines(emptyResult(state, contributors, lines));
        }

        int rank = 1;
        for (Contributor contributor : contributors) {
            if (contributor.type() == ContributorType.UNKNOWN) {
                continue;
            }
            lines.add(headline(rank++, contributor));
            for (Reason reason : contributor.reasons()) {
                lines.add(Views.reason(reason));
            }
        }

        lines.add(LrText.empty());
        lines.add(Views.hint("Click an area to inspect it. Evidence grades: "
                + "observed is measured, correlated happened at the same time, "
                + "known pattern is general knowledge."));
        return LrText.lines(lines);
    }

    private static LrText headline(int rank, Contributor contributor) {
        LrText title = LrText.of(contributor.title(), Palette.forConfidence(contributor.confidence()));

        // Spatial results click through to their own inspection command.
        LrText clickable = contributor.hotspot()
                .map(hotspot -> title
                        .runOnClick(hotspot.inspectCommand())
                        .hover("Inspect this area\n" + summary(hotspot)))
                .orElse(title);

        return LrText.concat(
                LrText.of("  " + rank + ". ", LrColor.GRAY),
                clickable,
                LrText.of("  (" + contributor.confidenceLabel() + ")", LrColor.DARK_GRAY));
    }

    private static String summary(Hotspot hotspot) {
        return hotspot.chunkCount() == 1
                ? "1 chunk at " + hotspot.center()
                : hotspot.chunkCount() + " chunks around " + hotspot.center();
    }

    /**
     * The empty case, phrased as a finding.
     *
     * <p>"No suspicious areas" on a struggling server is genuinely useful
     * information — it points the admin at code rather than at the world — so it gets
     * a real explanation instead of a blank screen.
     */
    private static List<LrText> emptyResult(
            EngineState state, List<Contributor> contributors, List<LrText> lines) {
        if (!state.isDegraded()) {
            lines.add(Views.nothingToShow("No suspicious areas. The server is running normally."));
            return lines;
        }

        lines.add(Views.nothingToShow(
                "Performance is degraded, but no area stands out enough to name."));
        for (Contributor contributor : contributors) {
            for (Reason reason : contributor.reasons()) {
                lines.add(Views.reason(reason));
            }
        }
        return lines;
    }

    private static boolean onlyUnknown(List<Contributor> contributors) {
        return contributors.stream().allMatch(c -> c.type() == ContributorType.UNKNOWN);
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
