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
package com.lagradar.alert;

import com.lagradar.config.LagRadarConfig;
import com.lagradar.detect.Severity;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.LongSupplier;

/**
 * Decides whether an alert is worth interrupting an admin for.
 *
 * <p>Restraint is treated as a correctness requirement rather than a nicety. An
 * administrator who mutes Lag Radar because it repeats itself receives exactly none
 * of its value, so suppressing a redundant message is as important as sending a
 * useful one.
 *
 * <p>Rules, in order:
 *
 * <ol>
 *   <li><b>Resolution always passes.</b> Being told a problem started and never that
 *       it ended is worse than not being told at all.
 *   <li><b>Escalation passes even inside a cooldown.</b> Getting worse is new
 *       information.
 *   <li><b>Everything else</b> must clear the cooldown and the hourly cap.
 * </ol>
 */
public final class AlertGate {

    private final LagRadarConfig config;
    private final LongSupplier clock;

    /** Timestamps of allowed alerts inside the trailing hour. */
    private final Deque<Long> recent = new ArrayDeque<>();

    private long lastAllowedMillis = Long.MIN_VALUE;
    private Severity lastSeverity = Severity.OK;

    public AlertGate(LagRadarConfig config, LongSupplier clock) {
        this.config = config;
        this.clock = clock;
    }

    public boolean allow(AlertMessage message) {
        if (!config.alerts().enabled()) {
            return false;
        }

        long now = clock.getAsLong();
        pruneOlderThanAnHour(now);

        switch (message.kind()) {
            case RESOLVED -> {
                record(now, Severity.OK);
                return true;
            }
            case ESCALATED -> {
                if (message.severity().isWorseThan(lastSeverity)) {
                    record(now, message.severity());
                    return true;
                }
                return false;
            }
            case OPENED -> {
                if (recent.size() >= config.alerts().maxPerHour()) {
                    return false;
                }
                if (lastAllowedMillis != Long.MIN_VALUE
                        && now - lastAllowedMillis < config.alerts().cooldownSeconds() * 1000L) {
                    return false;
                }
                record(now, message.severity());
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    /** Clears state, e.g. after a configuration reload. */
    public void reset() {
        recent.clear();
        lastAllowedMillis = Long.MIN_VALUE;
        lastSeverity = Severity.OK;
    }

    private void record(long now, Severity severity) {
        lastAllowedMillis = now;
        lastSeverity = severity;
        recent.addLast(now);
    }

    private void pruneOlderThanAnHour(long now) {
        while (!recent.isEmpty() && now - recent.peekFirst() >= 3_600_000L) {
            recent.removeFirst();
        }
    }
}
