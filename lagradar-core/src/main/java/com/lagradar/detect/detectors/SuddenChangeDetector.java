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
 * Performance stepped to a new, worse level.
 *
 * <p>This is the detector that answers "when did it start", which is usually the
 * first thing an admin wants to know. Comparing the recent minute against the
 * fifteen-minute median finds a step change in the baseline rather than an absolute
 * threshold crossing, so it catches a regression on a server that was already
 * slow-but-stable.
 *
 * <p>Two guards keep it honest:
 *
 * <ul>
 *   <li><b>Both ratio and absolute gap must be met.</b> Three milliseconds becoming
 *       six is a doubling and completely irrelevant. Requiring a real absolute
 *       movement stops this firing constantly on fast servers.
 *   <li><b>Enough history is required.</b> With only ninety seconds of data there is
 *       no trustworthy median to compare against, and guessing would produce a
 *       confident-sounding false alarm.
 * </ul>
 */
public final class SuddenChangeDetector implements Detector {

    /** Below this much history the long median is not yet meaningful. */
    private static final int MINIMUM_HISTORY_SECONDS = 300;

    private static final int REFERENCE_WINDOW_SECONDS = 900;
    private static final int RECENT_WINDOW_SECONDS = 60;

    private final Hysteresis gate;

    public SuddenChangeDetector(LagRadarConfig config) {
        LagRadarConfig.Thresholds thresholds = config.thresholds();
        this.gate = new Hysteresis(
                thresholds.suddenChangeRatio(),
                // Clear once the ratio falls most of the way back, so a partially
                // recovered server does not keep re-triggering.
                Math.max(1.05, thresholds.suddenChangeRatio() * 0.75),
                thresholds.suddenChangeDurationSeconds() * 1000L);
    }

    @Override
    public FindingType type() {
        return FindingType.SUDDEN_CHANGE;
    }

    @Override
    public Optional<Finding> evaluate(DetectorContext context) {
        if (context.stats().retainedSeconds() < MINIMUM_HISTORY_SECONDS) {
            return Optional.empty();
        }

        LagRadarConfig.Thresholds thresholds = context.config().thresholds();
        double recent = context.stats().window(RECENT_WINDOW_SECONDS).meanMspt();
        double reference = context.stats().medianMsptOver(REFERENCE_WINDOW_SECONDS);
        if (reference <= 0.0) {
            return Optional.empty();
        }

        double ratio = recent / reference;
        boolean absoluteGapMet = recent - reference >= thresholds.suddenChangeAbsoluteMillis();

        // Feeding a neutral value when the absolute gap is unmet keeps the gate's
        // timing semantics intact rather than short-circuiting around it.
        if (!gate.update(absoluteGapMet ? ratio : 1.0, context.nowMillis())) {
            return Optional.empty();
        }

        return Optional.of(Finding.of(type(), severityFor(ratio), gate.activeSinceMillis())
                .headline(String.format(Locale.ROOT,
                        "Tick time stepped up from about %.1fms to %.1fms", reference, recent))
                .fact("Now (1m)", recent, "ms")
                .fact("Previously (15m median)", reference, "ms")
                .fact("Change", (ratio - 1.0) * 100.0, "%")
                .build());
    }

    private static Severity severityFor(double ratio) {
        if (ratio >= 5.0) {
            return Severity.LAGGING;
        }
        return Severity.SLOW;
    }

    @Override
    public void reset() {
        gate.reset();
    }
}
