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
package com.lagradar.incident;

import com.lagradar.detect.Severity;
import com.lagradar.hotspot.Contributor;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * A recorded period of degraded performance.
 *
 * <p>Written so that an admin reading it days later can reconstruct what happened
 * without having been present: when it began, how bad it got, what the server looked
 * like at the time, and what was suspicious while it was happening.
 *
 * @param endedAtMillis      0 while the incident is still open
 * @param conditionsAtOnset  server state when it began, which is often more
 *                           informative than the state when it ended
 * @param contributors       ranked suspects captured during the incident, not after,
 *                           because the cause frequently disappears when it ends
 */
public record Incident(
        int id,
        long startedAtMillis,
        long endedAtMillis,
        Severity peakSeverity,
        double msptMean,
        double msptPeak,
        double msptP95,
        double tpsMin,
        double tpsMean,
        List<String> triggers,
        Map<String, String> conditionsAtOnset,
        List<Contributor> contributors) {

    public Incident {
        triggers = List.copyOf(triggers);
        // LinkedHashMap, not Map.copyOf: the onset conditions are written in a
        // deliberate reading order and Map.copyOf does not preserve it.
        conditionsAtOnset = java.util.Collections.unmodifiableMap(
                new java.util.LinkedHashMap<>(conditionsAtOnset));
        contributors = List.copyOf(contributors);
    }

    public boolean isOpen() {
        return endedAtMillis <= 0L;
    }

    public Duration duration(long nowMillis) {
        long end = isOpen() ? nowMillis : endedAtMillis;
        return Duration.ofMillis(Math.max(0L, end - startedAtMillis));
    }

    /** Short reference an admin can type, e.g. {@code #7}. */
    public String reference() {
        return "#" + id;
    }

    /** The strongest suspect, or empty when nothing cleared the evidence bar. */
    public java.util.Optional<Contributor> topContributor() {
        return contributors.isEmpty()
                ? java.util.Optional.empty()
                : java.util.Optional.of(contributors.get(0));
    }
}
