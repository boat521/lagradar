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
import com.lagradar.detect.Severity;
import com.lagradar.stats.WindowStats;
import java.util.Locale;
import java.util.Optional;

/**
 * A single tick took far longer than it should have.
 *
 * <p>Deliberately capped at {@link Severity#NOTICE}. Individual spikes are routine:
 * a chunk save, a world autosave, a garbage collection pause. They are worth
 * recording and worth showing in the performance view, but a tool that raises the
 * alarm every time one occurs is a tool admins mute within a week. When spikes
 * genuinely matter they arrive in clusters, and that is
 * {@link SpikeStormDetector}'s job.
 *
 * <p>Debounced so a jittery server produces one finding rather than a stream.
 */
public final class TickSpikeDetector implements Detector {

    private static final long DEBOUNCE_MILLIS = 30_000L;

    private final LagRadarConfig config;

    // A boolean rather than a sentinel timestamp: subtracting Long.MIN_VALUE from a
    // current time overflows and silently suppresses the very first spike.
    private boolean hasReported;
    private long lastReportedAtMillis;

    public TickSpikeDetector(LagRadarConfig config) {
        this.config = config;
    }

    @Override
    public FindingType type() {
        return FindingType.TICK_SPIKE;
    }

    @Override
    public Optional<Finding> evaluate(DetectorContext context) {
        WindowStats recent = context.stats().window(2);
        if (!recent.hasData()) {
            return Optional.empty();
        }

        double spikeThreshold = context.config().thresholds().spikeMillis();
        if (recent.maxMspt() < spikeThreshold) {
            return Optional.empty();
        }
        if (hasReported && context.nowMillis() - lastReportedAtMillis < DEBOUNCE_MILLIS) {
            return Optional.empty();
        }
        hasReported = true;
        lastReportedAtMillis = context.nowMillis();

        return Optional.of(Finding.of(type(), Severity.NOTICE, context.nowMillis())
                .headline(String.format(Locale.ROOT,
                        "A single tick took %.0fms", recent.maxMspt()))
                .fact("Worst tick", recent.maxMspt(), "ms")
                .fact("Threshold", spikeThreshold, "ms")
                .build());
    }

    @Override
    public void reset() {
        hasReported = false;
        lastReportedAtMillis = 0L;
    }
}
