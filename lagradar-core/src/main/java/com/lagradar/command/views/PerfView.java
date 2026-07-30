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
import com.lagradar.stats.WindowStats;
import com.lagradar.text.LrColor;
import com.lagradar.text.Glyphs;
import com.lagradar.text.LrText;
import com.lagradar.text.Texts;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Tick timing in detail.
 *
 * <p>Percentiles are shown alongside the mean because they answer a different and
 * often more useful question. A server averaging 22 ms with a p99 of 180 ms is
 * stuttering badly, and the mean alone conceals that completely.
 */
public final class PerfView {

    /** Placeholder for a window with no samples yet. */
    private static final String NO_DATA = Glyphs.dash();

    private PerfView() {
        throw new AssertionError("No instances.");
    }

    public static LrText render(EngineState state, String window) {
        List<LrText> lines = new ArrayList<>(12);
        lines.add(Views.title("Performance"));

        if (!state.window1m().hasData()) {
            lines.add(Views.nothingToShow("No tick data yet. Give it a few seconds."));
            return LrText.lines(lines);
        }

        List<String[]> rows = new ArrayList<>(4);
        rows.add(new String[] {"Window", "TPS", "Mean", "p95", "p99", "Worst"});
        addRow(rows, "1m", state.window1m());
        addRow(rows, "5m", state.window5m());
        addRow(rows, "15m", state.window15m());

        lines.add(Texts.table(rows, new Texts.Alignment[] {
            Texts.Alignment.LEFT, Texts.Alignment.RIGHT, Texts.Alignment.RIGHT,
            Texts.Alignment.RIGHT, Texts.Alignment.RIGHT, Texts.Alignment.RIGHT}));

        lines.add(LrText.empty());
        lines.add(LrText.concat(
                LrText.of("  Last minute  ", LrColor.GRAY),
                Texts.sparkline(state.msptHistory(), 35.0, 50.0)));

        lines.add(Views.hint("A tick has 50ms of budget. Below that the server keeps full TPS."));

        if (state.baselineEstablished()) {
            lines.add(Views.hint(String.format(Locale.ROOT,
                    "This server's learned normal is %.1fms, which is what alert thresholds "
                            + "scale against.", state.baselineNormalMspt())));
        }
        return LrText.lines(lines);
    }

    private static void addRow(List<String[]> rows, String label, WindowStats stats) {
        if (!stats.hasData()) {
            rows.add(new String[] {label, NO_DATA, NO_DATA, NO_DATA, NO_DATA, NO_DATA});
            return;
        }
        rows.add(new String[] {
            label,
            Texts.decimalText(stats.tps()),
            Texts.decimalText(stats.meanMspt()) + "ms",
            Texts.decimalText(stats.p95()) + "ms",
            Texts.decimalText(stats.p99()) + "ms",
            String.format(Locale.ROOT, "%.0fms", stats.maxMspt())});
    }
}
