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
 * The server is not completing twenty ticks per second.
 *
 * <p>Distinct from high tick time on purpose. A server at 45 ms is working hard but
 * still delivering full TPS, and players notice nothing. TPS falling is the point at
 * which the game itself slows down, so it deserves its own signal.
 *
 * <p>The gate works on TPS deficit rather than TPS, so the shared
 * {@link Hysteresis} primitive applies unchanged instead of needing an inverted twin.
 */
public final class TpsDegradationDetector implements Detector {

    private final Hysteresis gate;

    public TpsDegradationDetector(LagRadarConfig config) {
        LagRadarConfig.Thresholds thresholds = config.thresholds();
        this.gate = new Hysteresis(
                WindowStats.TARGET_TPS - thresholds.tpsEnter(),
                WindowStats.TARGET_TPS - thresholds.tpsExit(),
                thresholds.tpsDurationSeconds() * 1000L);
    }

    @Override
    public FindingType type() {
        return FindingType.TPS_DEGRADATION;
    }

    @Override
    public Optional<Finding> evaluate(DetectorContext context) {
        WindowStats window = context.stats().window(60);
        if (!window.hasData()) {
            return Optional.empty();
        }

        double deficit = WindowStats.TARGET_TPS - window.tps();
        if (!gate.update(deficit, context.nowMillis())) {
            return Optional.empty();
        }

        return Optional.of(Finding.of(type(), severityFor(window.tps()), gate.activeSinceMillis())
                .headline(String.format(Locale.ROOT,
                        "TPS has averaged %.1f over the last minute (target 20.0)", window.tps()))
                .fact("TPS (1m)", window.tps(), "")
                .fact("Mean MSPT", window.meanMspt(), "ms")
                .build());
    }

    private static Severity severityFor(double tps) {
        if (tps < 10.0) {
            return Severity.CRITICAL;
        }
        if (tps < 15.0) {
            return Severity.SEVERE;
        }
        return Severity.WARN;
    }

    @Override
    public void reset() {
        gate.reset();
    }
}
