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
package com.lagradar.detect.detectors;

import com.lagradar.config.LagRadarConfig;
import com.lagradar.detect.Detector;
import com.lagradar.detect.DetectorContext;
import com.lagradar.detect.Finding;
import com.lagradar.detect.FindingType;
import com.lagradar.detect.Hysteresis;
import com.lagradar.detect.Severity;
import java.util.Locale;
import java.util.Optional;

/**
 * The JVM is spending too much of its time collecting garbage.
 *
 * <p>Included because this is one of the most commonly misdiagnosed causes of
 * Minecraft server lag, and entity-focused tools miss it completely. Heap exhaustion
 * presents as tick lag, so an admin looking at an entity list sees a big mob farm and
 * blames it, when the farm has been there harmlessly for weeks and the real change is
 * that the heap filled up.
 *
 * <p>Both conditions are required. A large heap being collected calmly is a server
 * using the memory it was given, not a server in trouble; and heavy collection of a
 * small heap is usually just allocation churn the JVM is handling fine.
 */
public final class MemoryPressureDetector implements Detector {

    private static final int GC_WINDOW_SECONDS = 60;

    private final Hysteresis gate;

    public MemoryPressureDetector(LagRadarConfig config) {
        // The gate runs on a normalised "how far past both thresholds are we" score,
        // which reaches 1.0 exactly when both conditions are met.
        this.gate = new Hysteresis(1.0, 0.8, config.thresholds().memoryDurationSeconds() * 1000L);
    }

    @Override
    public FindingType type() {
        return FindingType.MEMORY_PRESSURE;
    }

    @Override
    public Optional<Finding> evaluate(DetectorContext context) {
        LagRadarConfig.Thresholds thresholds = context.config().thresholds();
        double heapFraction = context.health().heapUsedFraction();
        double gcFraction = context.health().gcTimeFraction(GC_WINDOW_SECONDS);

        // The weaker of the two signals governs, so one alone can never trip it.
        double score = Math.min(
                heapFraction / Math.max(thresholds.memoryHeapFraction(), 0.001),
                gcFraction / Math.max(thresholds.memoryGcFraction(), 0.001));

        if (!gate.update(score, context.nowMillis())) {
            return Optional.empty();
        }

        return Optional.of(Finding.of(type(), severityFor(heapFraction, gcFraction), gate.activeSinceMillis())
                .headline(String.format(Locale.ROOT,
                        "Heap is %.0f%% full and %.0f%% of wall-clock time is being spent in GC",
                        heapFraction * 100.0, gcFraction * 100.0))
                .fact("Heap used", heapFraction * 100.0, "%")
                .fact("GC time", gcFraction * 100.0, "%")
                .build());
    }

    private static Severity severityFor(double heapFraction, double gcFraction) {
        if (heapFraction >= 0.95 || gcFraction >= 0.30) {
            return Severity.LAGGING;
        }
        return Severity.SLOW;
    }

    @Override
    public void reset() {
        gate.reset();
    }
}
