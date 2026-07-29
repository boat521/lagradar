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
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.snakeyaml.engine.v2.api.Load;
import org.snakeyaml.engine.v2.api.LoadSettings;

/**
 * Reads {@code config.yml}, and never gets in the way of a server starting.
 *
 * <p>Everything here degrades rather than throws. A missing file, a damaged file, a
 * misspelled key, a string where a number belongs — each produces a warning and a
 * default. A diagnostics tool that prevented a server from booting because of a typo
 * in its own configuration would be a worse problem than the one it was installed to
 * solve.
 *
 * <p>Values are also validated for coherence, not just type. An exit threshold above
 * its enter threshold would make the corresponding detector oscillate forever, so it
 * is clamped rather than obeyed.
 */
public final class ConfigLoader {

    private ConfigLoader() {
        throw new AssertionError("No instances.");
    }

    /** Loads configuration, writing the commented default file when absent. */
    public static LagRadarConfig load(Path file) {
        return load(file, message -> { });
    }

    public static LagRadarConfig load(Path file, Consumer<String> warn) {
        try {
            if (!Files.exists(file)) {
                writeDefault(file, warn);
                return LagRadarConfig.defaults();
            }
            String content = Files.readString(file, StandardCharsets.UTF_8);
            if (content.isBlank()) {
                return LagRadarConfig.defaults();
            }
            Object parsed = new Load(LoadSettings.builder().build()).loadFromString(content);
            if (!(parsed instanceof Map<?, ?> root)) {
                warn.accept("config.yml is not a valid YAML document; using defaults.");
                return LagRadarConfig.defaults();
            }
            return validate(read(new Section(root, "", warn)), warn);
        } catch (IOException | RuntimeException e) {
            warn.accept("config.yml could not be read (" + e.getMessage() + "); using defaults.");
            return LagRadarConfig.defaults();
        }
    }

    /** Copies the shipped, commented config file into place. */
    public static void writeDefault(Path file, Consumer<String> warn) {
        try {
            Files.createDirectories(file.getParent());
            try (InputStream in = ConfigLoader.class.getResourceAsStream("/config.yml")) {
                if (in == null) {
                    warn.accept("Bundled config.yml is missing from the jar; using defaults.");
                    return;
                }
                Files.write(file, in.readAllBytes());
            }
        } catch (IOException e) {
            warn.accept("Could not write config.yml: " + e.getMessage());
        }
    }

    private static LagRadarConfig read(Section root) {
        Section thresholds = root.section("thresholds");
        Section alerts = root.section("alerts");
        Section diagnostics = root.section("diagnostics");
        Section history = root.section("history");
        Section hotspots = root.section("hotspots");
        Section reports = root.section("reports");
        Section logging = root.section("logging");

        LagRadarConfig.Thresholds defaultThresholds = LagRadarConfig.Thresholds.defaults();
        LagRadarConfig.Alerts defaultAlerts = LagRadarConfig.Alerts.defaults();
        LagRadarConfig.Diagnostics defaultDiagnostics = LagRadarConfig.Diagnostics.defaults();
        LagRadarConfig.History defaultHistory = LagRadarConfig.History.defaults();
        LagRadarConfig.Hotspots defaultHotspots = LagRadarConfig.Hotspots.defaults();
        LagRadarConfig.Reports defaultReports = LagRadarConfig.Reports.defaults();
        LagRadarConfig.Logging defaultLogging = LagRadarConfig.Logging.defaults();

        return new LagRadarConfig(
                (int) root.number("config-version", LagRadarConfig.CURRENT_VERSION),
                new LagRadarConfig.Thresholds(
                        thresholds.number("mspt-enter", defaultThresholds.msptEnter()),
                        thresholds.number("mspt-exit", defaultThresholds.msptExit()),
                        (long) thresholds.number("mspt-duration", defaultThresholds.msptDurationSeconds()),
                        thresholds.number("mspt-baseline-multiplier",
                                defaultThresholds.msptBaselineMultiplier()),
                        thresholds.number("tps-enter", defaultThresholds.tpsEnter()),
                        thresholds.number("tps-exit", defaultThresholds.tpsExit()),
                        (long) thresholds.number("tps-duration", defaultThresholds.tpsDurationSeconds()),
                        thresholds.number("spike-ms", defaultThresholds.spikeMillis()),
                        (int) thresholds.number("spike-storm-count", defaultThresholds.spikeStormCount()),
                        (long) thresholds.number("spike-storm-window",
                                defaultThresholds.spikeStormWindowSeconds()),
                        thresholds.number("sudden-change-ratio", defaultThresholds.suddenChangeRatio()),
                        thresholds.number("sudden-change-absolute-ms",
                                defaultThresholds.suddenChangeAbsoluteMillis()),
                        (long) thresholds.number("sudden-change-duration",
                                defaultThresholds.suddenChangeDurationSeconds()),
                        thresholds.number("memory-heap-fraction", defaultThresholds.memoryHeapFraction()),
                        thresholds.number("memory-gc-fraction", defaultThresholds.memoryGcFraction()),
                        (long) thresholds.number("memory-duration",
                                defaultThresholds.memoryDurationSeconds())),
                new LagRadarConfig.Alerts(
                        alerts.bool("enabled", defaultAlerts.enabled()),
                        alerts.bool("console", defaultAlerts.console()),
                        (long) alerts.number("cooldown", defaultAlerts.cooldownSeconds()),
                        (int) alerts.number("max-per-hour", defaultAlerts.maxPerHour()),
                        alerts.bool("webhook-enabled", defaultAlerts.webhookEnabled()),
                        alerts.string("webhook-url", defaultAlerts.webhookUrl()),
                        (long) alerts.number("webhook-timeout", defaultAlerts.webhookTimeoutSeconds())),
                new LagRadarConfig.Diagnostics(
                        (long) diagnostics.number("census-interval",
                                defaultDiagnostics.censusIntervalSeconds()),
                        (long) diagnostics.number("census-interval-degraded",
                                defaultDiagnostics.censusIntervalDegradedSeconds()),
                        diagnostics.number("census-budget-ms", defaultDiagnostics.censusBudgetMillis()),
                        (int) diagnostics.number("top-chunks-per-world",
                                defaultDiagnostics.topChunksPerWorld()),
                        diagnostics.bool("self-cost-tracking", defaultDiagnostics.selfCostTracking())),
                new LagRadarConfig.History(
                        (int) history.number("stats-retention", defaultHistory.statsRetentionSeconds()),
                        (int) history.number("max-incidents", defaultHistory.maxIncidents()),
                        (long) history.number("max-incident-age-days", defaultHistory.maxIncidentAgeDays()),
                        (long) history.number("hotspot-snapshot-interval",
                                defaultHistory.hotspotSnapshotIntervalSeconds()),
                        (long) history.number("incident-exit-seconds",
                                defaultHistory.incidentExitSeconds())),
                new LagRadarConfig.Hotspots(
                        (int) hotspots.number("limit", defaultHotspots.limit()),
                        hotspots.number("min-score", defaultHotspots.minScore()),
                        (int) hotspots.number("max-cluster-span", defaultHotspots.maxClusterSpan()),
                        hotspots.number("growth-weight", defaultHotspots.growthWeight()),
                        hotspots.number("onset-coincidence-multiplier",
                                defaultHotspots.onsetCoincidenceMultiplier()),
                        hotspots.number("min-confidence", defaultHotspots.minConfidence()),
                        entityWeights(hotspots.section("entity-weights")),
                        blockEntityWeights(hotspots.section("block-entity-weights"))),
                new LagRadarConfig.Reports(
                        reports.bool("redact", defaultReports.redact()),
                        reports.bool("write-markdown", defaultReports.writeMarkdown()),
                        reports.bool("write-json", defaultReports.writeJson()),
                        (int) reports.number("max-stored", defaultReports.maxStored())),
                new LagRadarConfig.Logging(
                        logging.bool("debug", defaultLogging.debug()),
                        logging.bool("log-incidents", defaultLogging.logIncidents())));
    }

    private static Map<EntityCategory, Double> entityWeights(Section section) {
        Map<EntityCategory, Double> weights = new EnumMap<>(EntityCategory.class);
        for (EntityCategory category : EntityCategory.values()) {
            weights.put(category, Math.max(0.0,
                    section.number(category.configKey(), category.defaultWeight())));
        }
        return weights;
    }

    private static Map<BlockEntityCategory, Double> blockEntityWeights(Section section) {
        Map<BlockEntityCategory, Double> weights = new EnumMap<>(BlockEntityCategory.class);
        for (BlockEntityCategory category : BlockEntityCategory.values()) {
            weights.put(category, Math.max(0.0,
                    section.number(category.configKey(), category.defaultWeight())));
        }
        return weights;
    }

    /**
     * Repairs values that are individually valid but collectively nonsensical.
     *
     * <p>An inverted hysteresis band is the important one: it would arm and disarm on
     * the same value forever, producing an endless stream of alerts. Refusing to
     * start would be worse, so it is corrected and reported.
     */
    private static LagRadarConfig validate(LagRadarConfig config, Consumer<String> warn) {
        LagRadarConfig.Thresholds t = config.thresholds();
        double msptExit = t.msptExit();
        if (msptExit > t.msptEnter()) {
            warn.accept("thresholds.mspt-exit (" + msptExit + ") is above mspt-enter ("
                    + t.msptEnter() + "), which would make alerts flicker. Using "
                    + (t.msptEnter() * 0.8) + " instead.");
            msptExit = t.msptEnter() * 0.8;
        }
        double tpsExit = t.tpsExit();
        if (tpsExit < t.tpsEnter()) {
            warn.accept("thresholds.tps-exit is below tps-enter, which would make alerts flicker. "
                    + "Using " + (t.tpsEnter() + 1.0) + " instead.");
            tpsExit = t.tpsEnter() + 1.0;
        }

        double censusBudget = t.spikeMillis() > 0 ? config.diagnostics().censusBudgetMillis() : 1.5;
        if (censusBudget <= 0.0 || censusBudget > 10.0) {
            warn.accept("diagnostics.census-budget-ms must be between 0 and 10; using 1.5.");
            censusBudget = 1.5;
        }

        LagRadarConfig.Thresholds fixedThresholds = new LagRadarConfig.Thresholds(
                t.msptEnter(), msptExit, Math.max(1L, t.msptDurationSeconds()),
                Math.max(1.0, t.msptBaselineMultiplier()),
                t.tpsEnter(), tpsExit, Math.max(1L, t.tpsDurationSeconds()),
                Math.max(1.0, t.spikeMillis()), Math.max(1, t.spikeStormCount()),
                Math.max(1L, t.spikeStormWindowSeconds()),
                Math.max(1.0, t.suddenChangeRatio()), Math.max(0.0, t.suddenChangeAbsoluteMillis()),
                Math.max(1L, t.suddenChangeDurationSeconds()),
                Math.clamp(t.memoryHeapFraction(), 0.1, 1.0),
                Math.clamp(t.memoryGcFraction(), 0.01, 1.0),
                Math.max(1L, t.memoryDurationSeconds()));

        LagRadarConfig.Diagnostics d = config.diagnostics();
        LagRadarConfig.Diagnostics fixedDiagnostics = new LagRadarConfig.Diagnostics(
                Math.max(1L, d.censusIntervalSeconds()),
                Math.max(1L, d.censusIntervalDegradedSeconds()),
                censusBudget,
                Math.clamp(d.topChunksPerWorld(), 8, 512),
                d.selfCostTracking());

        LagRadarConfig.History h = config.history();
        LagRadarConfig.History fixedHistory = new LagRadarConfig.History(
                Math.clamp(h.statsRetentionSeconds(), 60, 3600),
                Math.clamp(h.maxIncidents(), 1, 500),
                Math.max(1L, h.maxIncidentAgeDays()),
                Math.max(1L, h.hotspotSnapshotIntervalSeconds()),
                Math.max(1L, h.incidentExitSeconds()));

        if (config.configVersion() != LagRadarConfig.CURRENT_VERSION) {
            warn.accept("config.yml was written for version " + config.configVersion()
                    + " but this is version " + LagRadarConfig.CURRENT_VERSION
                    + ". Unknown settings were ignored and missing ones use defaults.");
        }

        return new LagRadarConfig(config.configVersion(), fixedThresholds, config.alerts(),
                fixedDiagnostics, fixedHistory, config.hotspots(), config.reports(), config.logging());
    }

    /** A YAML map, read defensively. */
    private record Section(Map<?, ?> map, String path, Consumer<String> warn) {

        Section section(String key) {
            Object value = map.get(key);
            if (value instanceof Map<?, ?> nested) {
                return new Section(nested, path.isEmpty() ? key : path + "." + key, warn);
            }
            if (value != null) {
                warn.accept(qualify(key) + " should be a section; using defaults for it.");
            }
            return new Section(Map.of(), path.isEmpty() ? key : path + "." + key, warn);
        }

        double number(String key, double fallback) {
            Object value = map.get(key);
            if (value == null) {
                return fallback;
            }
            if (value instanceof Number n) {
                return n.doubleValue();
            }
            try {
                return Double.parseDouble(String.valueOf(value).trim());
            } catch (NumberFormatException e) {
                warn.accept(qualify(key) + " should be a number but is \"" + value
                        + "\"; using " + fallback + ".");
                return fallback;
            }
        }

        boolean bool(String key, boolean fallback) {
            Object value = map.get(key);
            if (value == null) {
                return fallback;
            }
            if (value instanceof Boolean b) {
                return b;
            }
            String text = String.valueOf(value).trim().toLowerCase(java.util.Locale.ROOT);
            if (text.equals("true") || text.equals("yes")) {
                return true;
            }
            if (text.equals("false") || text.equals("no")) {
                return false;
            }
            warn.accept(qualify(key) + " should be true or false but is \"" + value
                    + "\"; using " + fallback + ".");
            return fallback;
        }

        String string(String key, String fallback) {
            Object value = map.get(key);
            return value == null ? fallback : String.valueOf(value);
        }

        private String qualify(String key) {
            return path.isEmpty() ? key : path + "." + key;
        }
    }

    /** Keys present in the file that Lag Radar does not recognise. */
    public static List<String> unknownTopLevelKeys(Path file) {
        List<String> unknown = new ArrayList<>();
        try {
            if (!Files.exists(file)) {
                return unknown;
            }
            Object parsed = new Load(LoadSettings.builder().build())
                    .loadFromString(Files.readString(file, StandardCharsets.UTF_8));
            if (parsed instanceof Map<?, ?> root) {
                List<String> known = List.of("config-version", "thresholds", "alerts", "diagnostics",
                        "history", "hotspots", "reports", "logging");
                for (Object key : root.keySet()) {
                    if (!known.contains(String.valueOf(key))) {
                        unknown.add(String.valueOf(key));
                    }
                }
            }
        } catch (IOException | RuntimeException e) {
            // Reporting unknown keys is a convenience; failing to do so is harmless.
        }
        return unknown;
    }
}
