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
 * Immutable tick statistics over a time window.
 *
 * @param seconds   how many seconds of data this actually covers, which may be less
 *                  than the number requested when the server has just started
 * @param tickCount total ticks observed in the window
 */
public record WindowStats(
        int seconds,
        int tickCount,
        double meanMspt,
        double p50,
        double p95,
        double p99,
        double maxMspt,
        double tps,
        int badlyOverrunTicks) {

    /** Minecraft's target tick rate. */
    public static final double TARGET_TPS = 20.0;

    /** A tick has 50 ms of budget; exceeding it is what actually costs TPS. */
    public static final double TICK_BUDGET_MS = 50.0;

    /** Ticks at or beyond this are unambiguously a stutter a player would notice. */
    public static final double BADLY_OVERRUN_MS = 100.0;

    /** An empty window reads as healthy: absence of evidence is not evidence of lag. */
    public static WindowStats empty() {
        return new WindowStats(0, 0, 0.0, 0.0, 0.0, 0.0, 0.0, TARGET_TPS, 0);
    }

    /**
     * Derives TPS from mean MSPT.
     *
     * <p>TPS is not measured directly. A server that finishes its work in under 50 ms
     * sleeps for the remainder and still ticks 20 times a second, so TPS only falls
     * once the tick budget is genuinely exceeded.
     */
    public static double tpsFromMspt(double meanMspt) {
        return Math.min(TARGET_TPS, 1_000.0 / Math.max(meanMspt, TICK_BUDGET_MS));
    }

    public boolean hasData() {
        return tickCount > 0;
    }
}
