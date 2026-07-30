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
import com.lagradar.stats.WindowStats;
import java.util.Locale;
import java.util.Optional;

/**
 * The workhorse: tick time has been high for a while.
 *
 * <p>The threshold is the higher of an absolute floor and a multiple of the server's
 * own learned normal. Both halves matter:
 *
 * <ul>
 *   <li>Without the baseline multiple, a network that normally runs at 40ms would sit
 *       permanently alarmed and its admins would stop reading alerts.
 *   <li>Without the absolute floor, a server whose normal is 5ms would be flagged for
 *       running at 15ms, which is objectively fine.
 * </ul>
 */
public final class SustainedHighMsptDetector implements Detector {

    private final LagRadarConfig config;
    private Hysteresis gate;
    private double effectiveEnter;

    public SustainedHighMsptDetector(LagRadarConfig config) {
        this.config = config;
    }

    @Override
    public FindingType type() {
        return FindingType.SUSTAINED_HIGH_MSPT;
    }

    @Override
    public Optional<Finding> evaluate(DetectorContext context) {
        LagRadarConfig.Thresholds thresholds = context.config().thresholds();
        WindowStats window = context.stats().window(60);
        if (!window.hasData()) {
            return Optional.empty();
        }

        double enter = thresholds.msptEnter();
        if (context.baseline().isEstablished()) {
            enter = Math.max(enter,
                    context.baseline().referenceMspt() * thresholds.msptBaselineMultiplier());
        }

        // Rebuild the gate when the effective threshold moves, preserving the shape
        // of the configured band so the anti-flap margin scales with it.
        if (gate == null || Math.abs(enter - effectiveEnter) > 0.001) {
            double exitRatio = thresholds.msptExit() / Math.max(thresholds.msptEnter(), 0.001);
            gate = new Hysteresis(enter, enter * exitRatio, thresholds.msptDurationSeconds() * 1000L);
            effectiveEnter = enter;
        }

        if (!gate.update(window.meanMspt(), context.nowMillis())) {
            return Optional.empty();
        }

        return Optional.of(Finding.of(type(), severityFor(window.meanMspt(), enter), gate.activeSinceMillis())
                .headline(String.format(Locale.ROOT,
                        "Tick time has averaged %.1fms over the last minute (threshold %.1fms)",
                        window.meanMspt(), enter))
                .fact("Mean MSPT", window.meanMspt(), "ms")
                .fact("p95 MSPT", window.p95(), "ms")
                .fact("Threshold", enter, "ms")
                .build());
    }

    private static Severity severityFor(double mspt, double enter) {
        if (mspt >= enter * 4.0) {
            return Severity.LAGGING;
        }
        if (mspt >= enter * 2.0) {
            return Severity.LAGGING;
        }
        return Severity.SLOW;
    }

    @Override
    public void reset() {
        gate = null;
        effectiveEnter = 0.0;
    }
}
