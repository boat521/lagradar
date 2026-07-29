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
package com.lagradar.config;

import com.lagradar.census.BlockEntityCategory;
import com.lagradar.census.EntityCategory;
import java.util.EnumMap;
import java.util.Map;

/**
 * All tunable behaviour, in one immutable object.
 *
 * <p>Defaults are chosen to suit every server type rather than a particular one.
 * Where a fixed number would be wrong for most servers, the corresponding detector
 * scales it against the learned baseline instead, so these act as outer bounds rather
 * than the whole rule.
 *
 * @param configVersion schema version, for future migrations
 */
public record LagRadarConfig(
        int configVersion,
        Thresholds thresholds,
        Alerts alerts,
        Diagnostics diagnostics,
        History history,
        Hotspots hotspots,
        Reports reports,
        Logging logging) {

    public static final int CURRENT_VERSION = 1;

    public static LagRadarConfig defaults() {
        return new LagRadarConfig(
                CURRENT_VERSION,
                Thresholds.defaults(),
                Alerts.defaults(),
                Diagnostics.defaults(),
                History.defaults(),
                Hotspots.defaults(),
                Reports.defaults(),
                Logging.defaults());
    }

    /**
     * When Lag Radar considers performance to be a problem.
     *
     * @param msptBaselineMultiplier a server is also flagged when it runs this many
     *                               times its own learned normal, which is what makes
     *                               one set of defaults work everywhere
     * @param spikeMillis            single-tick spike threshold; sits on a histogram
     *                               bucket edge so spike counts stay exact
     */
    public record Thresholds(
            double msptEnter,
            double msptExit,
            long msptDurationSeconds,
            double msptBaselineMultiplier,
            double tpsEnter,
            double tpsExit,
            long tpsDurationSeconds,
            double spikeMillis,
            int spikeStormCount,
            long spikeStormWindowSeconds,
            double suddenChangeRatio,
            double suddenChangeAbsoluteMillis,
            long suddenChangeDurationSeconds,
            double memoryHeapFraction,
            double memoryGcFraction,
            long memoryDurationSeconds) {

        public static Thresholds defaults() {
            return new Thresholds(
                    45.0, 35.0, 15L, 2.0,
                    18.0, 19.0, 20L,
                    150.0, 5, 60L,
                    1.6, 15.0, 20L,
                    0.85, 0.15, 60L);
        }

        public long spikeNanos() {
            return (long) (spikeMillis * 1_000_000.0);
        }
    }

    /**
     * Alert delivery and restraint.
     *
     * @param cooldownSeconds minimum gap between alerts at the same severity
     * @param maxPerHour      hard cap regardless of cooldown
     * @param webhookUrl      empty by default; the only outbound network call Lag Radar
     *                        can ever make, and only once an admin supplies a URL
     */
    public record Alerts(
            boolean enabled,
            boolean console,
            long cooldownSeconds,
            int maxPerHour,
            boolean webhookEnabled,
            String webhookUrl,
            long webhookTimeoutSeconds) {

        public static Alerts defaults() {
            return new Alerts(true, true, 300L, 6, false, "", 5L);
        }
    }

    /**
     * How hard Lag Radar works.
     *
     * @param censusBudgetMillis hard per-tick cap on census work; the census spreads
     *                           itself across ticks rather than exceeding this, which
     *                           is what makes a census-induced spike impossible
     */
    public record Diagnostics(
            long censusIntervalSeconds,
            long censusIntervalDegradedSeconds,
            double censusBudgetMillis,
            int topChunksPerWorld,
            boolean selfCostTracking) {

        public static Diagnostics defaults() {
            return new Diagnostics(20L, 5L, 1.5, 64, true);
        }

        public long censusBudgetNanos() {
            return (long) (censusBudgetMillis * 1_000_000.0);
        }
    }

    /** How much past Lag Radar keeps. All bounded; nothing grows without limit. */
    public record History(
            int statsRetentionSeconds,
            int maxIncidents,
            long maxIncidentAgeDays,
            long hotspotSnapshotIntervalSeconds,
            long incidentExitSeconds) {

        public static History defaults() {
            return new History(900, 50, 7L, 30L, 60L);
        }
    }

    /**
     * Hotspot ranking behaviour.
     *
     * @param growthWeight   how much a growing cluster outranks a static one; this is
     *                       the strongest false-positive filter available, because an
     *                       established farm is usually harmless and a new one is news
     * @param minConfidence  contributors below this are discarded rather than shown
     */
    public record Hotspots(
            int limit,
            double minScore,
            int maxClusterSpan,
            double growthWeight,
            double onsetCoincidenceMultiplier,
            double minConfidence,
            Map<EntityCategory, Double> entityWeights,
            Map<BlockEntityCategory, Double> blockEntityWeights) {

        public Hotspots {
            entityWeights = Map.copyOf(entityWeights);
            blockEntityWeights = Map.copyOf(blockEntityWeights);
        }

        public static Hotspots defaults() {
            Map<EntityCategory, Double> entities = new EnumMap<>(EntityCategory.class);
            for (EntityCategory category : EntityCategory.values()) {
                entities.put(category, category.defaultWeight());
            }
            Map<BlockEntityCategory, Double> blocks = new EnumMap<>(BlockEntityCategory.class);
            for (BlockEntityCategory category : BlockEntityCategory.values()) {
                blocks.put(category, category.defaultWeight());
            }
            return new Hotspots(5, 25.0, 8, 3.0, 1.5, 0.25, entities, blocks);
        }

        /** Weights as a dense array indexed by ordinal, for the hot scoring path. */
        public double[] entityWeightArray() {
            double[] out = new double[EntityCategory.values().length];
            for (EntityCategory category : EntityCategory.values()) {
                out[category.ordinal()] = entityWeights.getOrDefault(category, category.defaultWeight());
            }
            return out;
        }

        public double[] blockEntityWeightArray() {
            double[] out = new double[BlockEntityCategory.values().length];
            for (BlockEntityCategory category : BlockEntityCategory.values()) {
                out[category.ordinal()] = blockEntityWeights.getOrDefault(category, category.defaultWeight());
            }
            return out;
        }
    }

    /**
     * Report generation.
     *
     * @param redact on by default: these reports are meant to be pasted into public
     *               Discord servers and GitHub issues, so player names, IP addresses
     *               and home directory paths are stripped unless an admin opts out
     */
    public record Reports(boolean redact, boolean writeMarkdown, boolean writeJson, int maxStored) {

        public static Reports defaults() {
            return new Reports(true, true, true, 20);
        }
    }

    /** Logging verbosity. Excessive logging is itself a performance problem. */
    public record Logging(boolean debug, boolean logIncidents) {

        public static Logging defaults() {
            return new Logging(false, true);
        }
    }
}
