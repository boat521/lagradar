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
 * Spikes are arriving in a cluster.
 *
 * <p>This detector exists because of a gap that catches most performance tools out:
 * a server can average a perfectly healthy 20 ms while stuttering badly several times
 * a minute. Players feel that clearly; a mean does not show it at all.
 *
 * <p>One spike is noise and is left to {@link TickSpikeDetector} as a notice. Five in
 * a minute is a pattern, and a pattern is a problem.
 */
public final class SpikeStormDetector implements Detector {

    /**
     * Chunk loads per second above which spikes are attributed to world generation
     * rather than to a problem.
     */
    private static final double CHUNK_CHURN_SUPPRESSION = 15.0;

    private final Hysteresis gate;
    private final int enterCount;

    public SpikeStormDetector(LagRadarConfig config) {
        LagRadarConfig.Thresholds thresholds = config.thresholds();
        this.enterCount = thresholds.spikeStormCount();
        // Exit at half the entry count so a storm that is genuinely subsiding clears
        // promptly, without one stray spike re-opening it.
        this.gate = new Hysteresis(enterCount, Math.max(1.0, enterCount / 2.0), 0L);
    }

    @Override
    public FindingType type() {
        return FindingType.SPIKE_STORM;
    }

    @Override
    public Optional<Finding> evaluate(DetectorContext context) {
        LagRadarConfig.Thresholds thresholds = context.config().thresholds();
        int windowSeconds = (int) thresholds.spikeStormWindowSeconds();

        // Generating terrain produces long ticks by design. A fresh world was seen
        // peaking at 1554 ms, and reporting that as a server fault is simply wrong --
        // nothing is broken, the server is doing work the player asked for. High chunk
        // churn is the signal that this is what is happening.
        if (context.health().chunkChurnPerSecond(windowSeconds) >= CHUNK_CHURN_SUPPRESSION) {
            gate.reset();
            return Optional.empty();
        }

        int spikes = context.stats().spikeCount(windowSeconds, thresholds.spikeNanos());

        if (!gate.update(spikes, context.nowMillis())) {
            return Optional.empty();
        }

        return Optional.of(Finding.of(type(), severityFor(spikes), gate.activeSinceMillis())
                .headline(String.format(Locale.ROOT,
                        "%d tick spikes over %.0fms in the last %d seconds",
                        spikes, thresholds.spikeMillis(), windowSeconds))
                .fact("Spikes", String.valueOf(spikes))
                .fact("Window", windowSeconds + "s")
                .fact("Worst tick", context.stats().window(windowSeconds).maxMspt(), "ms")
                .build());
    }

    private Severity severityFor(int spikes) {
        if (spikes >= enterCount * 8) {
            return Severity.LAGGING;
        }
        if (spikes >= enterCount * 3) {
            return Severity.LAGGING;
        }
        return Severity.SLOW;
    }

    @Override
    public void reset() {
        gate.reset();
    }
}
