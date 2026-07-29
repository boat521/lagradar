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
import com.lagradar.text.LrColor;
import com.lagradar.text.LrText;
import java.util.ArrayList;
import java.util.List;

/**
 * Command overview, ordered by the flow an admin actually follows: notice a problem,
 * find where it is, look closer, then get help.
 */
public final class HelpView {

    private record Entry(String usage, String description) {
    }

    private static final List<Entry> ENTRIES = List.of(
            new Entry("status", "Is the server all right? Start here."),
            new Entry("perf [1m|5m|15m]", "Tick timing in detail, with percentiles."),
            new Entry("hotspots [world] [limit]", "Ranked suspicious areas, with evidence."),
            new Entry("entities [world]", "What is loaded, broken down by category."),
            new Entry("worlds", "Load per dimension."),
            new Entry("incidents [id]", "Past lag, and the conditions at the time."),
            new Entry("inspect here|<world> <x> <z>", "Everything in one chunk, by exact type."),
            new Entry("report", "Write a shareable diagnostic report."),
            new Entry("reload", "Re-read config.yml without restarting."));

    private HelpView() {
        throw new AssertionError("No instances.");
    }

    public static LrText render() {
        List<LrText> lines = new ArrayList<>(14);
        lines.add(Views.title("Commands"));
        lines.add(LrText.of("  " + LagRadar.TAGLINE, LrColor.GRAY));
        lines.add(LrText.empty());

        int width = ENTRIES.stream().mapToInt(entry -> entry.usage().length()).max().orElse(20);
        for (Entry entry : ENTRIES) {
            String command = "/lagradar " + entry.usage().split(" ")[0];
            lines.add(LrText.concat(
                    LrText.of("  /lagradar ", LrColor.DARK_GRAY),
                    LrText.of(padded(entry.usage(), width), LrColor.AQUA)
                            .runOnClick(command)
                            .hover("Run " + command),
                    LrText.of("  " + entry.description(), LrColor.GRAY)));
        }

        lines.add(LrText.empty());
        lines.add(Views.hint("Aliases: /lr and /radar"));
        return LrText.lines(lines);
    }

    private static String padded(String text, int width) {
        return text + " ".repeat(Math.max(0, width - text.length()));
    }
}
