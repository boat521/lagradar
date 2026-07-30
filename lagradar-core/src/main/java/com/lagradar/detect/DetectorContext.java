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
package com.lagradar.detect;

import com.lagradar.config.LagRadarConfig;
import com.lagradar.stats.Baseline;
import com.lagradar.stats.HealthRing;
import com.lagradar.stats.StatsStore;
import java.util.List;

/**
 * Everything a detector may read.
 *
 * <p>Detectors receive measurement, never the engine. That keeps them pure enough to
 * test in isolation and stops one detector reaching into another's state.
 *
 * @param incidentStartTimes onset times of recent incidents, oldest first, used only
 *                           by the recurring-problem detector
 */
public record DetectorContext(
        StatsStore stats,
        HealthRing health,
        Baseline baseline,
        LagRadarConfig config,
        long nowMillis,
        long uptimeMillis,
        List<Long> incidentStartTimes) {

    public DetectorContext {
        incidentStartTimes = List.copyOf(incidentStartTimes);
    }

    public static DetectorContext of(
            StatsStore stats,
            HealthRing health,
            Baseline baseline,
            LagRadarConfig config,
            long nowMillis) {
        return new DetectorContext(stats, health, baseline, config, nowMillis,
                Long.MAX_VALUE, List.of());
    }
}
