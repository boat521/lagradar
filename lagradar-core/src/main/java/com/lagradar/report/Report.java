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
package com.lagradar.report;

import com.lagradar.census.CensusResult;
import com.lagradar.detect.Finding;
import com.lagradar.detect.Severity;
import com.lagradar.hotspot.Contributor;
import com.lagradar.incident.Incident;
import com.lagradar.platform.PlatformInfo;
import com.lagradar.stats.HealthSample;
import com.lagradar.stats.WindowStats;
import java.util.List;
import java.util.Map;

/**
 * A complete diagnostic snapshot, ready to be written out and shared.
 *
 * <p>Assembled once and rendered twice, so the Markdown a human reads and the JSON a
 * tool parses can never disagree about what the server was doing.
 *
 * @param selfCostMillisPerTick Lag Radar's own measured overhead, included so admins
 *                              can check the low-overhead claim rather than trust it
 */
public record Report(
        String reportId,
        long generatedAtMillis,
        String lagRadarVersion,
        PlatformInfo platform,
        Severity severity,
        WindowStats window1m,
        WindowStats window5m,
        WindowStats window15m,
        HealthSample health,
        double gcTimeFraction,
        CensusResult census,
        List<Contributor> contributors,
        List<Finding> findings,
        List<Incident> recentIncidents,
        Map<String, String> serverConditions,
        double selfCostMillisPerTick,
        boolean redacted) {

    public Report {
        contributors = List.copyOf(contributors);
        findings = List.copyOf(findings);
        recentIncidents = List.copyOf(recentIncidents);
        serverConditions = Map.copyOf(serverConditions);
    }
}
