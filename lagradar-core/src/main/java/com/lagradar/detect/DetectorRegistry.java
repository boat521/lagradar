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

    /**
     * How long after startup to stay quiet.
     *
     * <p>World generation produces a burst of very long ticks — a fresh world was
     * observed peaking at 1554 ms — and reporting that as a server problem is both
     * wrong and the first thing a new user would see. Nothing is alerted on until the
     * server has settled.
     */
    private static final long WARMUP_MILLIS = 90_000L;

    public List<Finding> evaluateAll(DetectorContext context) {
        List<Finding> findings = new ArrayList<>(2);
        for (Detector detector : detectors) {
            detector.evaluate(context).ifPresent(findings::add);
        }

        // Nothing may claim more than the measurements support. A detector can be
        // certain something is unusual, but if the server is delivering full tick rate
        // inside budget then it is not lagging, and saying so would be false.
        Severity ceiling = Severity.fromImpact(context.stats().window(60));
        findings.replaceAll(finding -> finding.severity().atLeast(Severity.SLOW)
                ? finding.withSeverity(finding.severity().cappedBy(ceiling))
                : finding);

        // Worst first, so every consumer can take element zero as the headline.
        findings.sort((a, b) -> b.severity().compareTo(a.severity()));
        return List.copyOf(findings);
    }

    /**
     * The server's overall state.
     *
     * <p>Taken from measured impact, not from whichever detector is most excited. A
     * detector's job is to explain <em>why</em> something is happening; whether the
     * server is actually struggling is a question about TPS and tick time.
     */
    public Severity overallSeverity(List<Finding> findings, DetectorContext context) {
        if (context.uptimeMillis() < WARMUP_MILLIS) {
            return Severity.OK;
        }

        Severity impact = Severity.fromImpact(context.stats().window(60));
        if (impact == Severity.OK) {
            // Still surface informational findings, without claiming a problem.
            return findings.isEmpty() ? Severity.OK : Severity.NOTICE;
        }

        Severity worst = Severity.OK;
        for (Finding finding : findings) {
            worst = Severity.max(worst, finding.severity());
        }
        return Severity.max(worst, impact).cappedBy(impact);
    }

    /** Clears all gate state, e.g. after a configuration reload. */
    public void reset() {
        detectors.forEach(Detector::reset);
    }
}
