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
package com.lagradar.text;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Builders for the visual vocabulary Lag Radar renders with.
 *
 * <p>Everything an admin reads is assembled from these, in core, once. Sparklines and
 * column alignment are not decoration: a number tells you the current state, and a
 * sparkline tells you whether it is getting worse, which is usually the more useful
 * of the two at a glance.
 */
public final class Texts {

    /** Sparkline glyphs, lowest to highest. */
    private static final char[] SPARK = {'▁', '▂', '▃', '▄',
                                         '▅', '▆', '▇', '█'};

    public enum Alignment {
        LEFT,
        RIGHT
    }

    private Texts() {
        throw new AssertionError("No instances.");
    }

    // ------------------------------------------------------------------ numbers

    /** Thousands-separated integer, e.g. {@code 3,412}. */
    public static String numberText(long value) {
        return String.format(Locale.ROOT, "%,d", value);
    }

    public static LrText number(long value) {
        return LrText.of(numberText(value));
    }

    /** One decimal place, e.g. {@code 78.4}. */
    public static String decimalText(double value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }

    public static String percentText(double fraction) {
        return String.format(Locale.ROOT, "%.0f%%", fraction * 100.0);
    }

    /**
     * Compact human duration, e.g. {@code 2m 10s}, {@code 1h 5m}, {@code 45s}.
     *
     * <p>Two units at most: an admin scanning an alert wants a sense of scale, not
     * {@code 1h 5m 12s}.
     */
    public static String durationText(Duration duration) {
        long totalSeconds = Math.max(0L, duration.toSeconds());
        if (totalSeconds < 60L) {
            return totalSeconds + "s";
        }
        long hours = totalSeconds / 3600L;
        long minutes = (totalSeconds % 3600L) / 60L;
        long seconds = totalSeconds % 60L;
        if (hours > 0L) {
            return minutes == 0L ? hours + "h" : hours + "h " + minutes + "m";
        }
        return seconds == 0L ? minutes + "m" : minutes + "m " + seconds + "s";
    }

    public static LrText duration(Duration duration) {
        return LrText.of(durationText(duration));
    }

    // --------------------------------------------------------------- sparklines

    /**
     * A sparkline coloured by threshold, so trend and severity read together.
     *
     * <p>Scaled to the observed range rather than to the thresholds, because the
     * shape of the change is what carries the information. A flat series renders as
     * a flat line rather than dividing by zero.
     */
    public static LrText sparkline(double[] values, double warnAt, double severeAt) {
        return sparkline(values, warnAt, severeAt, MAX_SPARKLINE_WIDTH);
    }

    /** Widest sparkline that still fits comfortably in a default chat window. */
    private static final int MAX_SPARKLINE_WIDTH = 30;

    public static LrText sparkline(double[] raw, double warnAt, double severeAt, int maxWidth) {
        if (raw == null || raw.length == 0) {
            return LrText.empty();
        }
        // Decimate rather than truncate, so a 15-minute series still shows its whole
        // shape instead of only its most recent quarter.
        double[] values = decimate(raw, maxWidth);

        double min = Double.MAX_VALUE;
        double max = -Double.MAX_VALUE;
        for (double value : values) {
            min = Math.min(min, value);
            max = Math.max(max, value);
        }
        double range = max - min;

        List<LrText> glyphs = new ArrayList<>(values.length);
        for (double value : values) {
            int level = range <= 0.0001
                    ? 0
                    : (int) Math.round((value - min) / range * (SPARK.length - 1));
            glyphs.add(LrText.of(String.valueOf(SPARK[Math.clamp(level, 0, SPARK.length - 1)]),
                    thresholdColor(value, warnAt, severeAt)));
        }
        return LrText.concat(glyphs);
    }

    /** Averages the series down to at most {@code maxWidth} buckets. */
    private static double[] decimate(double[] values, int maxWidth) {
        if (values.length <= maxWidth) {
            return values;
        }
        double[] out = new double[maxWidth];
        for (int i = 0; i < maxWidth; i++) {
            int from = (int) ((long) i * values.length / maxWidth);
            int to = (int) ((long) (i + 1) * values.length / maxWidth);
            double sum = 0.0;
            for (int j = from; j < Math.max(to, from + 1); j++) {
                sum += values[Math.min(j, values.length - 1)];
            }
            out[i] = sum / Math.max(1, Math.max(to, from + 1) - from);
        }
        return out;
    }

    private static LrColor thresholdColor(double value, double warnAt, double severeAt) {
        if (value >= severeAt) {
            return LrColor.RED;
        }
        if (value >= warnAt) {
            return LrColor.GOLD;
        }
        return LrColor.GREEN;
    }

    // -------------------------------------------------------------------- layout

    /** A {@code label: value} line with consistent colouring. */
    public static LrText kv(String label, LrText value) {
        return LrText.concat(
                LrText.of(label + ": ", LrColor.GRAY),
                value);
    }

    public static LrText kv(String label, String value) {
        return kv(label, LrText.of(value, LrColor.WHITE));
    }

    /** Section heading. */
    public static LrText header(String title) {
        return LrText.of(title, LrColor.AQUA).bold();
    }

    /** Muted explanatory text, used for evidence grades and caveats. */
    public static LrText muted(String text) {
        return LrText.of(text, LrColor.DARK_GRAY);
    }

    /**
     * A fixed-width column table.
     *
     * <p>Column widths are measured across all rows so numeric columns line up on
     * their last digit, which is what makes a table scannable rather than merely
     * present.
     */
    public static LrText table(List<String[]> rows, Alignment[] alignments) {
        if (rows.isEmpty()) {
            return LrText.empty();
        }

        int columns = alignments.length;
        int[] widths = new int[columns];
        for (String[] row : rows) {
            for (int i = 0; i < columns && i < row.length; i++) {
                widths[i] = Math.max(widths[i], row[i] == null ? 0 : row[i].length());
            }
        }

        List<LrText> lines = new ArrayList<>(rows.size());
        for (String[] row : rows) {
            StringBuilder line = new StringBuilder();
            for (int i = 0; i < columns; i++) {
                String cell = i < row.length && row[i] != null ? row[i] : "";
                if (i > 0) {
                    line.append("  ");
                }
                line.append(alignments[i] == Alignment.RIGHT
                        ? " ".repeat(widths[i] - cell.length()) + cell
                        : cell + " ".repeat(widths[i] - cell.length()));
            }
            lines.add(LrText.of(line.toString().stripTrailing()));
        }
        return LrText.lines(lines);
    }

    /** A proportional bar, e.g. for heap usage. */
    public static LrText bar(double fraction, int width, LrColor color) {
        int filled = (int) Math.round(Math.clamp(fraction, 0.0, 1.0) * width);
        return LrText.concat(
                LrText.of("█".repeat(filled), color),
                LrText.of("░".repeat(Math.max(0, width - filled)), LrColor.DARK_GRAY));
    }
}
