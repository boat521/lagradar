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
package com.lagradar.stats;

/**
 * A running estimate of this server's own healthy tick time.
 *
 * <p>This is what lets one set of shipped defaults suit a four-player survival world
 * and a three-hundred-player network alike. A fixed "45 ms is bad" threshold is wrong
 * for most servers in one direction or the other; "twice this server's normal is bad"
 * travels.
 *
 * <p>Adaptation is deliberately asymmetric:
 *
 * <ul>
 *   <li><b>Downward, quickly.</b> When an admin fixes a problem or removes a plugin,
 *       the improvement is real and should be adopted within minutes.
 *   <li><b>Upward, very slowly.</b> This is the important half. If an hour of lag
 *       could become the new normal, Lag Radar would quietly stop reporting the exact
 *       problem it exists to find. Sustained degradation must stay visible as
 *       degradation.
 * </ul>
 *
 * <p>The estimate seeds from the first observation rather than from zero, so a server
 * whose normal is 35 ms is understood immediately instead of spending an hour
 * climbing toward the truth.
 *
 * <p>Callers should additionally skip observations while an incident is open; the
 * asymmetry alone is sufficient, but not feeding known-bad data is cheaper still.
 */
public final class Baseline {

    /**
     * Observations required before the estimate is trusted. At 1 Hz this is five
     * minutes, which is long enough to see a server's routine variation.
     */
    private static final int ESTABLISHED_AFTER = 300;

    /** Downward step. Roughly a one-minute time constant at 1 Hz. */
    private static final double DOWN_FACTOR = 0.05;

    /** Upward step, ~300x slower than downward. Genuine regressions take hours to normalise. */
    private static final double UP_FACTOR = 0.00015;

    private double normal;
    private long observations;

    public void observe(double mspt) {
        if (!Double.isFinite(mspt) || mspt <= 0.0) {
            return;
        }
        observations++;
        if (observations == 1L) {
            normal = mspt;
            return;
        }
        double factor = mspt < normal ? DOWN_FACTOR : UP_FACTOR;
        normal += factor * (mspt - normal);
    }

    /** True once enough observations exist for {@link #normalMspt()} to be meaningful. */
    public boolean isEstablished() {
        return observations >= ESTABLISHED_AFTER;
    }

    public long observations() {
        return observations;
    }

    /** This server's learned healthy tick time in milliseconds. */
    public double normalMspt() {
        return normal;
    }

    /**
     * Floor applied when the baseline is used as a threshold reference.
     *
     * <p>An empty server idles near zero. A live server learned a normal of 0.7 ms, which
     * made an entirely healthy 12 ms read as seventeen times worse than usual and produced
     * warnings on a server delivering full tick rate. Below this floor the baseline
     * describes an idle machine rather than a working one, and multiplying it is meaningless.
     */
    private static final double USABLE_FLOOR_MSPT = 12.0;

    /**
     * The baseline as a threshold reference, floored so a near-idle server cannot make
     * ordinary load look like a regression.
     */
    public double referenceMspt() {
        return Math.max(normal, USABLE_FLOOR_MSPT);
    }

    /** Whether the learned normal is high enough to be worth showing to a person. */
    public boolean isMeaningful() {
        return isEstablished() && normal >= 3.0;
    }

    /**
     * How many times its normal the server is currently running at.
     *
     * <p>Returns 1.0 (neutral) until the baseline is established, so detectors fall
     * back to their absolute thresholds rather than acting on a guess.
     */
    public double relativeToNormal(double mspt) {
        if (!isEstablished() || normal <= 0.0) {
            return 1.0;
        }
        return mspt / normal;
    }

    /** Resets after a reload only if the admin explicitly asks; normally history is kept. */
    public void reset() {
        normal = 0.0;
        observations = 0L;
    }
}
