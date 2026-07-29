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
import com.lagradar.text.Texts;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Incidents are arriving on a regular schedule.
 *
 * <p>Evenly spaced lag usually means something scheduled is doing it: an autosave, a
 * backup task, a plugin's timer, a restart warning. Telling an admin "this happens
 * every ten minutes" often solves the problem outright, because they immediately know
 * what runs on that interval.
 *
 * <p>Deliberately simple. Bucketed inter-arrival gaps, nothing more. A periodogram
 * over four data points would produce confident-sounding nonsense, and this detector
 * would rather say nothing than mislead.
 *
 * <p>Always {@link Severity#NOTICE}: a pattern is information about incidents that
 * have already been alerted on, so alerting again would be pure duplication.
 */
public final class RecurringDetector implements Detector {

    private static final int MINIMUM_INCIDENTS = 3;

    /** Gaps must agree within this fraction to count as a pattern. */
    private static final double TOLERANCE = 0.20;

    /** Anything faster than this is one rough patch, not a schedule. */
    private static final long MINIMUM_GAP_MILLIS = 60_000L;

    public RecurringDetector(LagRadarConfig config) {
        // Thresholds for this detector are fixed by design; config is accepted for
        // symmetry with the others and for future tuning.
    }

    @Override
    public FindingType type() {
        return FindingType.RECURRING;
    }

    @Override
    public Optional<Finding> evaluate(DetectorContext context) {
        List<Long> starts = context.incidentStartTimes();
        if (starts.size() < MINIMUM_INCIDENTS) {
            return Optional.empty();
        }

        List<Long> gaps = new ArrayList<>(starts.size() - 1);
        for (int i = 1; i < starts.size(); i++) {
            long gap = starts.get(i) - starts.get(i - 1);
            if (gap < MINIMUM_GAP_MILLIS) {
                return Optional.empty();
            }
            gaps.add(gap);
        }

        double mean = gaps.stream().mapToLong(Long::longValue).average().orElse(0.0);
        if (mean <= 0.0) {
            return Optional.empty();
        }
        for (long gap : gaps) {
            if (Math.abs(gap - mean) / mean > TOLERANCE) {
                return Optional.empty();
            }
        }

        String interval = Texts.durationText(Duration.ofMillis((long) mean));
        return Optional.of(Finding.of(type(), Severity.NOTICE, starts.get(0))
                .headline("Lag has recurred roughly every " + interval
                        + ". Something running on that schedule is worth checking.")
                .fact("Occurrences", String.valueOf(starts.size()))
                .fact("Interval", interval)
                .build());
    }
}
