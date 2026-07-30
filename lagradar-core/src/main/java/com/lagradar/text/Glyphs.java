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

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

/**
 * The decorative characters Lag Radar draws with, and an ASCII fallback.
 *
 * <p>Sparklines, arrows and rules make the output far easier to scan, but a Windows
 * console running a legacy code page renders every one of them as {@code ?}. That was
 * verified on a real Paper server: the ANSI colours came through and the box drawing
 * did not, leaving unreadable rows of question marks.
 *
 * <p>So the glyph set is chosen once at startup from what the console can actually
 * encode. A UTF-8 terminal — which is to say almost every Linux server — is unaffected;
 * a legacy Windows console gets output it can print. Falling back everywhere rather
 * than only for console output is a deliberate simplification: it costs players on
 * such servers slightly plainer text, and avoids threading a destination flag through
 * every view for a case that barely arises.
 */
public final class Glyphs {

    private static final char[] SPARK_UNICODE = {'▁', '▂', '▃', '▄', '▅', '▆', '▇', '█'};
    private static final char[] SPARK_ASCII = {'_', '.', ',', '-', '=', '+', '*', '#'};

    private static volatile boolean ascii = !canEncodeUnicode(consoleCharset());

    private Glyphs() {
        throw new AssertionError("No instances.");
    }

    /** Overrides the auto-detected mode. Intended for tests and for a config override. */
    public static void useAscii(boolean value) {
        ascii = value;
    }

    public static boolean isAscii() {
        return ascii;
    }

    /** Whether the detected console encoding can represent the decorative glyphs. */
    public static boolean consoleSupportsUnicode() {
        return canEncodeUnicode(consoleCharset());
    }

    public static char[] sparkGlyphs() {
        return ascii ? SPARK_ASCII : SPARK_UNICODE;
    }

    /** Leader before a reason line. */
    public static String arrow() {
        return ascii ? "-> " : "→ ";
    }

    /** Separator between the product name and a section title. */
    public static String middot() {
        return ascii ? "|" : "·";
    }

    /** Dash used in verdict lines. */
    public static String dash() {
        return ascii ? "-" : "—";
    }

    public static String rule() {
        return ascii ? "-" : "─";
    }

    public static String ellipsis() {
        return ascii ? "..." : "…";
    }

    /** Filled and empty segments of a proportional bar. */
    public static String barFilled() {
        return ascii ? "#" : "█";
    }

    public static String barEmpty() {
        return ascii ? "." : "░";
    }

    private static Charset consoleCharset() {
        // Java 18+ exposes the console encoding separately from file.encoding, and on
        // Windows they routinely differ.
        String encoding = System.getProperty("stdout.encoding",
                System.getProperty("native.encoding", "UTF-8"));
        try {
            return Charset.forName(encoding);
        } catch (RuntimeException e) {
            return StandardCharsets.UTF_8;
        }
    }

    private static boolean canEncodeUnicode(Charset charset) {
        if (!charset.canEncode()) {
            return false;
        }
        var encoder = charset.newEncoder();
        for (char glyph : SPARK_UNICODE) {
            if (!encoder.canEncode(glyph)) {
                return false;
            }
        }
        return encoder.canEncode('→') && encoder.canEncode('─') && encoder.canEncode('·');
    }
}
