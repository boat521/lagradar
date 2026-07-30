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

import com.lagradar.detect.Severity;
import com.lagradar.hotspot.EvidenceGrade;

/**
 * The one place colour is decided.
 *
 * <p>Consistency matters more than the specific choices: once an admin learns that
 * gold means "worth a look" on the status screen, it has to mean the same thing in
 * the hotspot list, the incident view, and the alert. Scattering colour decisions
 * across nine views guarantees that breaks.
 */
public final class Palette {

    private Palette() {
        throw new AssertionError("No instances.");
    }

    public static LrColor forSeverity(Severity severity) {
        return switch (severity) {
            // NOTICE displays as healthy, so it shares the healthy colour. A lone tick
            // spike should not paint the screen amber.
            case OK, NOTICE -> LrColor.GREEN;
            case SLOW -> LrColor.GOLD;
            case LAGGING -> LrColor.RED;
        };
    }

    /**
     * Colour for a tick time.
     *
     * <p>Thresholds are relative to the tick budget rather than to the alert
     * thresholds, so the colour answers "is the server keeping up" rather than
     * "has Lag Radar decided to alert", which is a different and less useful question.
     */
    public static LrColor forMspt(double mspt) {
        if (mspt >= 50.0) {
            return LrColor.RED;
        }
        if (mspt >= 35.0) {
            return LrColor.GOLD;
        }
        if (mspt >= 25.0) {
            return LrColor.YELLOW;
        }
        return LrColor.GREEN;
    }

    public static LrColor forTps(double tps) {
        if (tps < 15.0) {
            return LrColor.RED;
        }
        if (tps < 18.0) {
            return LrColor.GOLD;
        }
        if (tps < 19.5) {
            return LrColor.YELLOW;
        }
        return LrColor.GREEN;
    }

    public static LrColor forHeapFraction(double fraction) {
        if (fraction >= 0.90) {
            return LrColor.RED;
        }
        if (fraction >= 0.75) {
            return LrColor.GOLD;
        }
        return LrColor.GREEN;
    }

    /**
     * Colour for an evidence grade.
     *
     * <p>Measurements read plainly; inferences are visually softer. The reader should
     * be able to tell fact from inference without reading the tag.
     */
    public static LrColor forEvidence(EvidenceGrade grade) {
        return switch (grade) {
            case OBSERVED -> LrColor.WHITE;
            case CORRELATED -> LrColor.YELLOW;
            case KNOWN_PATTERN -> LrColor.GRAY;
        };
    }

    /** Confidence shown as words rather than a bare decimal. */
    public static LrColor forConfidence(double confidence) {
        if (confidence >= 0.75) {
            return LrColor.GOLD;
        }
        if (confidence >= 0.5) {
            return LrColor.YELLOW;
        }
        return LrColor.GRAY;
    }
}
