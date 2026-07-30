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

/**
 * How much a given reason actually establishes.
 *
 * <p>This is a first-class part of the model rather than a presentation detail,
 * because the difference between "we counted this" and "this happened at the same
 * time" and "this is a known-expensive pattern" is the difference between a useful
 * diagnostic tool and a confident guess.
 *
 * <p>Lag Radar observes. It does not prove. No grade above {@link #CORRELATED} for
 * temporal evidence exists, and there is deliberately no {@code CAUSED} grade at all.
 */
public enum EvidenceGrade {

    /**
     * A directly measured fact. Always true.
     *
     * <p>Example: "3,412 item entities across 4 chunks."
     */
    OBSERVED("observed", "Something Lag Radar measured directly."),

    /**
     * Co-occurred in time with the degradation. Not causation.
     *
     * <p>Example: "This cluster grew 8x in the 90s before tick time rose."
     */
    CORRELATED("correlated", "Happened at the same time. That is suggestive, not proof."),

    /**
     * Matches a documented cost pattern. Domain knowledge, not measurement of this
     * specific server.
     *
     * <p>Example: "Dense hopper chains are a known tick-cost pattern."
     */
    KNOWN_PATTERN("known pattern", "A pattern known to be expensive in general.");

    private final String label;
    private final String explanation;

    EvidenceGrade(String label, String explanation) {
        this.label = label;
        this.explanation = explanation;
    }

    /** Short tag shown beside a reason, e.g. {@code [correlated]}. */
    public String label() {
        return label;
    }

    /** Shown on hover, so an admin can learn what the tag means in place. */
    public String explanation() {
        return explanation;
    }
}
