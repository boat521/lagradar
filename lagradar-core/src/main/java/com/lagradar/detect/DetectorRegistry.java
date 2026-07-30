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
import com.lagradar.detect.detectors.MemoryPressureDetector;
import com.lagradar.detect.detectors.RecurringDetector;
import com.lagradar.detect.detectors.SpikeStormDetector;
import com.lagradar.detect.detectors.SuddenChangeDetector;
import com.lagradar.detect.detectors.SustainedHighMsptDetector;
import com.lagradar.detect.detectors.TickSpikeDetector;
import com.lagradar.detect.detectors.TpsDegradationDetector;
import java.util.ArrayList;
import java.util.List;

/**
 * Runs every detector once per second and collects what they find.
 *
 * <p>Overlapping findings are <b>not</b> deduplicated here. Sustained high tick time
 * and a sudden change are genuinely different observations about the same event, and
 * both belong in the incident record and the report. Presenting them as one coherent
 * message is the alert composer's job, so this class can stay a plain fan-out.
 */
public final class DetectorRegistry {

    private final List<Detector> detectors;

    public DetectorRegistry(LagRadarConfig config) {
        this.detectors = List.of(
                new SustainedHighMsptDetector(config),
                new TpsDegradationDetector(config),
                new TickSpikeDetector(config),
                new SpikeStormDetector(config),
                new SuddenChangeDetector(config),
                new MemoryPressureDetector(config),
                new RecurringDetector(config));
    }

    public List<Finding> evaluateAll(DetectorContext context) {
        List<Finding> findings = new ArrayList<>(2);
        for (Detector detector : detectors) {
            detector.evaluate(context).ifPresent(findings::add);
        }
        // Worst first, so every consumer can take element zero as the headline.
        findings.sort((a, b) -> b.severity().compareTo(a.severity()));
        return List.copyOf(findings);
    }

    /** The server's overall severity is the worst thing currently true about it. */
    public Severity overallSeverity(List<Finding> findings) {
        Severity worst = Severity.OK;
        for (Finding finding : findings) {
            worst = Severity.max(worst, finding.severity());
        }
        return worst;
    }

    /** Clears all gate state, e.g. after a configuration reload. */
    public void reset() {
        detectors.forEach(Detector::reset);
    }
}
