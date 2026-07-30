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

import com.lagradar.platform.ChunkDetail;
import com.lagradar.text.LrColor;
import com.lagradar.text.LrText;
import com.lagradar.text.Texts;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Full detail for one chunk.
 *
 * <p>The only screen that shows exact type names rather than categories. An admin who
 * has narrowed the problem to one chunk needs to know it is zombies specifically, not
 * "hostile mobs" — categories are for ranking, names are for acting.
 */
public final class HereView {

    /** Longest list worth printing into chat before it stops being readable. */
    private static final int MAX_TYPES = 12;

    private HereView() {
        throw new AssertionError("No instances.");
    }

    public static LrText render(ChunkDetail detail) {
        List<LrText> lines = new ArrayList<>(20);
        lines.add(Views.title("Here"));

        if (!detail.loaded()) {
            lines.add(Views.nothingToShow("That chunk is not loaded"));
            return LrText.lines(lines);
        }

        lines.add(LrText.concat(
                LrText.of("  Block coordinates ", LrColor.GRAY),
                LrText.of(detail.chunk().centerBlockX() + ", " + detail.chunk().centerBlockZ(),
                        LrColor.WHITE),
                LrText.of("   Entities ", LrColor.GRAY),
                LrText.of(Texts.numberText(detail.counts().totalEntities()), LrColor.WHITE),
                LrText.of("   Block entities ", LrColor.GRAY),
                LrText.of(Texts.numberText(detail.counts().totalBlockEntities()), LrColor.WHITE)));

        appendTypes(lines, "Entities", detail.entityTypes());
        appendTypes(lines, "Block entities", detail.blockEntityTypes());

        if (detail.counts().total() == 0) {
            lines.add(Views.nothingToShow("This chunk is empty"));
        }
        return LrText.lines(lines);
    }

    private static void appendTypes(List<LrText> lines, String heading, Map<String, Integer> types) {
        if (types.isEmpty()) {
            return;
        }
        lines.add(LrText.empty());
        lines.add(LrText.of("  " + heading, LrColor.GRAY));

        List<String[]> rows = types.entrySet().stream()
                .filter(entry -> entry.getValue() > 0)
                .sorted(Map.Entry.<String, Integer>comparingByValue(Comparator.reverseOrder()))
                .limit(MAX_TYPES)
                .map(entry -> new String[] {"    " + shortName(entry.getKey()),
                        Texts.numberText(entry.getValue())})
                .toList();

        if (rows.isEmpty()) {
            lines.add(Views.nothingToShow("  none"));
            return;
        }
        lines.add(Texts.table(rows,
                new Texts.Alignment[] {Texts.Alignment.LEFT, Texts.Alignment.RIGHT}));

        if (types.size() > MAX_TYPES) {
            lines.add(Views.hint("  and " + (types.size() - MAX_TYPES) + " more"));
        }
    }

    /**
     * Turns {@code minecraft:trial_spawner} into {@code Trial spawner}.
     *
     * <p>The namespace is noise in a chat window, and a raw identifier reads as debug
     * output rather than as something written for a person.
     */
    private static String shortName(String typeId) {
        int colon = typeId.indexOf(':');
        String name = (colon >= 0 ? typeId.substring(colon + 1) : typeId).replace('_', ' ');
        return name.isEmpty() ? name : Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }
}
