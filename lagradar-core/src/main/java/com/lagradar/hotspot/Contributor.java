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
package com.lagradar.hotspot;

import java.util.List;
import java.util.Optional;

/**
 * Something that may be contributing to the current slowdown, with its evidence.
 *
 * @param confidence how strongly the evidence supports this, in [0, {@value #MAX_CONFIDENCE}].
 *                   The ceiling is below 1.0 on purpose and is enforced by
 *                   {@link #of}: Lag Radar observes correlation and never has proof,
 *                   so a displayed certainty of 100% would be a lie.
 */
public record Contributor(
        ContributorType type,
        String title,
        double confidence,
        List<Reason> reasons,
        Optional<Hotspot> hotspot) {

    /** Nothing may ever claim certainty. */
    public static final double MAX_CONFIDENCE = 0.95;

    public Contributor {
        reasons = List.copyOf(reasons);
    }

    public static Contributor of(
            ContributorType type, String title, double confidence, List<Reason> reasons) {
        return new Contributor(type, title, clampConfidence(confidence), reasons, Optional.empty());
    }

    public static Contributor spatial(Hotspot hotspot, double confidence) {
        return new Contributor(
                ContributorType.SPATIAL,
                "Area near " + hotspot.locationLabel(),
                clampConfidence(confidence),
                hotspot.reasons(),
                Optional.of(hotspot));
    }

    private static double clampConfidence(double value) {
        return Math.clamp(value, 0.0, MAX_CONFIDENCE);
    }

    /** Plain-language confidence, since a bare decimal means little to most admins. */
    public String confidenceLabel() {
        if (confidence >= 0.75) {
            return "strong evidence";
        }
        if (confidence >= 0.5) {
            return "moderate evidence";
        }
        if (confidence >= 0.3) {
            return "weak evidence";
        }
        return "little evidence";
    }

    public boolean hasCorrelatedEvidence() {
        return reasons.stream().anyMatch(reason -> reason.grade() == EvidenceGrade.CORRELATED);
    }
}
