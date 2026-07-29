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
package com.lagradar.engine;

import com.lagradar.census.CensusResult;
import com.lagradar.detect.Finding;
import com.lagradar.detect.Severity;
import com.lagradar.hotspot.Contributor;
import com.lagradar.hotspot.Hotspot;
import com.lagradar.incident.Incident;
import com.lagradar.stats.HealthSample;
import com.lagradar.stats.WindowStats;
import java.util.List;
import java.util.Optional;

/**
 * An immutable snapshot of everything Lag Radar currently knows.
 *
 * <p>Published through a {@code volatile} reference and read by every view. Views
 * therefore need no locks and cannot see a half-updated picture — a command run in
 * the middle of a census gets the last consistent state rather than a torn one.
 *
 * @param selfCostMillisPerTick Lag Radar's own measured overhead
 * @param censusIntervalSeconds current cadence, which tightens while degraded
 */
public record EngineState(
        Severity severity,
        WindowStats window1m,
        WindowStats window5m,
        WindowStats window15m,
        double[] msptHistory,
        HealthSample health,
        double gcTimeFraction,
        double chunkChurnPerSecond,
        boolean baselineEstablished,
        double baselineNormalMspt,
        CensusResult census,
        List<Hotspot> hotspots,
        List<Contributor> contributors,
        List<Finding> findings,
        Optional<Incident> currentIncident,
        List<Incident> recentIncidents,
        double selfCostMillisPerTick,
        long censusIntervalSeconds,
        long uptimeMillis) {

    public EngineState {
        hotspots = List.copyOf(hotspots);
        contributors = List.copyOf(contributors);
        findings = List.copyOf(findings);
        recentIncidents = List.copyOf(recentIncidents);
        msptHistory = msptHistory == null ? new double[0] : msptHistory.clone();
    }

    /**
     * A safe state for the first moments after startup.
     *
     * <p>A status command run one second after boot must render, not throw.
     */
    public static EngineState initial() {
        return new EngineState(
                Severity.OK,
                WindowStats.empty(), WindowStats.empty(), WindowStats.empty(),
                new double[0],
                null, 0.0, 0.0,
                false, 0.0,
                CensusResult.empty(),
                List.of(), List.of(), List.of(),
                Optional.empty(), List.of(),
                0.0, 20L, 0L);
    }

    public boolean isDegraded() {
        return severity.warrantsIncident();
    }

    public boolean isHealthy() {
        return severity == Severity.OK;
    }

    /** True once a census has completed, so views can say "still measuring" honestly. */
    public boolean hasCensusData() {
        return census.hasData();
    }

    public double[] msptHistory() {
        return msptHistory.clone();
    }
}
