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
package com.lagradar.engine;

import com.lagradar.LagRadar;
import com.lagradar.alert.AlertComposer;
import com.lagradar.alert.AlertGate;
import com.lagradar.alert.AlertMessage;
import com.lagradar.census.CensusCursor;
import com.lagradar.census.CensusResult;
import com.lagradar.census.TopChunks;
import com.lagradar.census.WorldCensus;
import com.lagradar.config.LagRadarConfig;
import com.lagradar.detect.DetectorContext;
import com.lagradar.detect.DetectorRegistry;
import com.lagradar.detect.Finding;
import com.lagradar.detect.Severity;
import com.lagradar.hotspot.AreaClusterer;
import com.lagradar.hotspot.Contributor;
import com.lagradar.hotspot.ContributorRanker;
import com.lagradar.hotspot.Hotspot;
import com.lagradar.hotspot.HotspotScorer;
import com.lagradar.hotspot.RankingInputs;
import com.lagradar.hotspot.ReasonBuilder;
import com.lagradar.incident.Incident;
import com.lagradar.incident.IncidentStore;
import com.lagradar.incident.IncidentTracker;
import com.lagradar.platform.PlatformBridge;
import com.lagradar.platform.ServerSample;
import com.lagradar.platform.WorldRef;
import com.lagradar.report.JsonReportWriter;
import com.lagradar.report.MarkdownReportWriter;
import com.lagradar.report.Redactor;
import com.lagradar.report.Report;
import com.lagradar.stats.Baseline;
import com.lagradar.stats.HealthRing;
import com.lagradar.stats.HealthSample;
import com.lagradar.stats.StatsStore;
import com.lagradar.stats.WindowStats;
import com.lagradar.text.Texts;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.LongSupplier;

/**
 * Wires sampling, detection, hotspot analysis, incidents, and alerts together.
 *
 * <p>Platforms drive this with three calls — {@link #onTickStart}, {@link #onTickEnd},
 * and {@link #onSecond} — and read {@link #state()} to render anything. All diagnostic
 * decisions live here and below; nothing platform-specific does.
 *
 * <p><b>Cost discipline.</b> Only tick recording runs on every tick, and it is
 * allocation-free. The census runs on the server thread but under a hard per-tick
 * budget. Everything else — detection, ranking, persistence, reports — happens once a
 * second or on demand.
 */
public final class DiagnosticsEngine {

    private static final DateTimeFormatter REPORT_ID =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneOffset.UTC);

    private final PlatformBridge bridge;
    private final LongSupplier millisClock;
    private final LongSupplier nanoClock;

    private volatile LagRadarConfig config;

    private final StatsStore stats;
    private final HealthRing health;
    private final Baseline baseline = new Baseline();
    private final CensusCursor census;
    private final IncidentTracker incidents;

    private DetectorRegistry detectors;
    private AlertGate alertGate;
    private AlertComposer alertComposer;

    private final long startedAtMillis;
    private long lastSecondMillis;
    private long lastCensusStartMillis;
    private Severity lastAlertedSeverity = Severity.OK;

    /** Exponentially smoothed self-cost, so the reported figure is stable. */
    private double selfCostMillisPerTick;

    private volatile EngineState state = EngineState.initial();
    private volatile boolean running;

    private long tickStartNanos;

    public DiagnosticsEngine(
            PlatformBridge bridge,
            LagRadarConfig config,
            LongSupplier millisClock,
            LongSupplier nanoClock) {
        this.bridge = bridge;
        this.config = config;
        this.millisClock = millisClock;
        this.nanoClock = nanoClock;
        this.startedAtMillis = millisClock.getAsLong();
        this.lastSecondMillis = startedAtMillis;

        this.stats = new StatsStore(config.history().statsRetentionSeconds());
        this.health = new HealthRing(config.history().statsRetentionSeconds());
        this.census = new CensusCursor(bridge, config, nanoClock, millisClock);
        this.incidents = new IncidentTracker(config,
                new IncidentStore(bridge.dataDirectory().resolve("incidents.json"),
                        message -> bridge.logger().warn(message)),
                millisClock);

        this.detectors = new DetectorRegistry(config);
        this.alertGate = new AlertGate(config, millisClock);
        this.alertComposer = new AlertComposer(config);
    }

    public void start() {
        running = true;
        bridge.logger().info(LagRadar.NAME + " " + LagRadar.VERSION + " is watching. "
                + LagRadar.TAGLINE);
    }

    /** Persists any open incident and stops all work. Safe to call more than once. */
    public void shutdown() {
        if (!running) {
            return;
        }
        running = false;
        try {
            incidents.flush();
        } catch (RuntimeException e) {
            bridge.logger().error("Could not save incident history during shutdown", e);
        }
    }

    /**
     * Applies new configuration.
     *
     * <p>Detectors, gates and schedules are rebuilt; statistics, baseline and incident
     * history are deliberately preserved. Losing fifteen minutes of measurements
     * because an admin corrected a typo would be a bad trade.
     */
    public void reload(LagRadarConfig newConfig) {
        this.config = newConfig;
        this.detectors = new DetectorRegistry(newConfig);
        this.alertGate = new AlertGate(newConfig, millisClock);
        this.alertComposer = new AlertComposer(newConfig);
        this.census.reconfigure(newConfig);
        bridge.logger().info(LagRadar.NAME + " configuration reloaded.");
    }

    public LagRadarConfig config() {
        return config;
    }

    // ------------------------------------------------------------------ hot path

    /** Server thread, every tick. Allocation-free. */
    public void onTickStart() {
        tickStartNanos = nanoClock.getAsLong();
    }

    /** Server thread, every tick. Allocation-free apart from the budgeted census. */
    public void onTickEnd() {
        if (!running) {
            return;
        }
        long tickEnd = nanoClock.getAsLong();
        stats.recordTick(tickEnd - tickStartNanos);

        long ourStart = nanoClock.getAsLong();
        census.tick(config.diagnostics().censusBudgetNanos(),
                currentCensusIntervalSeconds() * 1000L);
        if (config.diagnostics().selfCostTracking()) {
            recordSelfCost(nanoClock.getAsLong() - ourStart);
        }
    }

    /** Called once per second from the server thread. */
    public void onSecond() {
        if (!running) {
            return;
        }
        long ourStart = nanoClock.getAsLong();
        long now = millisClock.getAsLong();

        stats.rollSecond();
        sampleHealth(now);
        observeBaseline();

        DetectorContext context = new DetectorContext(stats, health, baseline, config, now,
                now - startedAtMillis, incidents.startTimes());
        List<Finding> findings = detectors.evaluateAll(context);
        Severity severity = detectors.overallSeverity(findings, context);

        long onsetMillis = incidents.current().map(Incident::startedAtMillis).orElse(0L);
        List<Hotspot> hotspots = computeHotspots(onsetMillis);
        List<Contributor> contributors = rankContributors(hotspots, severity);

        updateIncidents(findings, severity, contributors, now);
        publish(severity, findings, hotspots, contributors, now);

        if (config.diagnostics().selfCostTracking()) {
            recordSelfCost(nanoClock.getAsLong() - ourStart);
        }
        lastSecondMillis = now;
    }

    /** Whether a second has elapsed, for platforms that only get a tick callback. */
    public boolean secondElapsed() {
        return millisClock.getAsLong() - lastSecondMillis >= 1000L;
    }

    public EngineState state() {
        return state;
    }

    // ----------------------------------------------------------------- internals

    private void sampleHealth(long now) {
        ServerSample sample = bridge.sampleServer();
        CensusResult latest = census.latest();
        health.add(new HealthSample(
                now,
                sample.players(),
                sample.heapUsed(),
                sample.heapMax(),
                sample.gcCount(),
                sample.gcTimeMillis(),
                sample.loadedChunks(),
                sample.worlds(),
                latest.totals().totalEntities(),
                latest.totals().totalBlockEntities()));
    }

    /**
     * Feeds the baseline only while healthy.
     *
     * <p>The baseline's asymmetry already resists being dragged upward, but not
     * feeding it known-bad data is cheaper and removes the question entirely.
     */
    private void observeBaseline() {
        WindowStats window = stats.window(60);
        if (window.hasData() && !state.isDegraded()) {
            baseline.observe(window.meanMspt());
        }
    }

    private List<Hotspot> computeHotspots(long onsetMillis) {
        CensusResult result = census.latest();
        if (!result.hasData()) {
            return List.of();
        }

        HotspotScorer scorer = new HotspotScorer(config);
        AreaClusterer clusterer = new AreaClusterer(config);
        ReasonBuilder reasonBuilder = new ReasonBuilder(config);
        double serverMedian = result.serverMedianWeightedPerChunk();

        List<Hotspot> all = new ArrayList<>();
        for (WorldCensus world : result.allWorlds()) {
            TopChunks top = world.topChunks();
            if (top.isEmpty()) {
                continue;
            }

            for (Hotspot draft : clusterer.cluster(top.entries(), world.world())) {
                // Summed over exactly this area's member chunks, so the comparison is
                // like for like even when the build is an irregular shape.
                double previousWeighted = draft.sumOverMembers(top::previousWeightedFor);
                boolean grewNearOnset = grewDuringRunUp(draft, top, scorer, onsetMillis);

                double score = scorer.score(draft.counts(), draft.chunkCount(), serverMedian,
                        previousWeighted, grewNearOnset);
                Hotspot scored = draft.withScore(score);
                // The reason text describes the same comparison the grade was based
                // on, so an admin reading "grew 8.5x" sees the number that decided it.
                double comparisonBase = grewNearOnset
                        ? weightedBeforeRunUp(draft, top, onsetMillis)
                        : previousWeighted;
                all.add(scored.withReasons(reasonBuilder.build(
                        scored, comparisonBase, grewNearOnset, serverMedian)));
            }
        }

        all.sort((a, b) -> Double.compare(b.score(), a.score()));
        return List.copyOf(all.subList(0, Math.min(all.size(), config.hotspots().limit() * 2)));
    }

    /**
     * How far before the onset to look when asking whether an area grew in the run-up.
     *
     * <p>A cluster generally stops growing shortly before tick time rises, so the
     * interesting comparison spans the period leading up to the slowdown rather than
     * the slowdown itself. Comparing at-onset against the immediately preceding pass
     * would find nothing and would never award the correlated grade to the very case
     * that most deserves it.
     */
    private static final long RUN_UP_MILLIS = 120_000L;

    /** Growth factor at which an area is considered to have materially grown. */
    private static final double MATERIAL_GROWTH = 1.5;

    /** Weighted cost above which an area that was previously absent counts as appeared. */
    private static final double APPEARED_THRESHOLD = 150.0;

    /**
     * Whether this area grew materially in the run-up to the slowdown.
     *
     * <p>Returns false whenever the comparison cannot actually be made — no incident,
     * no history reaching back far enough, or no prior record of the area. A
     * comparison that cannot be made must not be guessed at, since this is the single
     * check standing between an observation and a correlated claim.
     */
    private static boolean grewDuringRunUp(
            Hotspot area, TopChunks top, HotspotScorer scorer, long onsetMillis) {
        if (onsetMillis <= 0L) {
            return false;
        }
        long runUpStart = onsetMillis - RUN_UP_MILLIS;
        if (!top.hasHistoryBefore(runUpStart)) {
            return false;
        }

        double before = area.sumOverMembers(member -> top.weightedAtOrBefore(member, runUpStart));
        double now = scorer.weightedCost(area.counts());

        // Absent before the run-up and substantial now means it appeared during it, which
        // is the growth signal rather than an absence of one. History covering that time
        // exists (checked above), so this is not a retention artefact.
        if (before <= 0.0) {
            return now >= APPEARED_THRESHOLD;
        }

        double atOnset = area.sumOverMembers(member -> top.weightedAtOrBefore(member, onsetMillis));
        return HotspotScorer.growthFactor(Math.max(atOnset, now), before) >= MATERIAL_GROWTH;
    }

    /** The area's weighted cost before the run-up, for the reason text. */
    private static double weightedBeforeRunUp(Hotspot area, TopChunks top, long onsetMillis) {
        long runUpStart = onsetMillis - RUN_UP_MILLIS;
        return area.sumOverMembers(member -> top.weightedAtOrBefore(member, runUpStart));
    }

    private List<Contributor> rankContributors(List<Hotspot> hotspots, Severity severity) {
        return new ContributorRanker(config).rank(new RankingInputs(
                hotspots,
                census.latest(),
                severity.warrantsIncident(),
                health.heapUsedFraction(),
                health.gcTimeFraction(60),
                health.chunkChurnPerSecond(60),
                health.playerDelta(60),
                health.latest() == null ? 0 : health.latest().players()));
    }

    private void updateIncidents(
            List<Finding> findings, Severity severity, List<Contributor> contributors, long now) {
        Optional<Incident> closed = incidents.onEvaluation(
                findings, severity, stats.window(60), stats.window(3),
                () -> contributors, () -> conditions(now));

        closed.ifPresent(incident -> {
            if (config.logging().logIncidents()) {
                bridge.logger().info("Incident " + incident.reference() + " ended after "
                        + Texts.durationText(incident.duration(now)) + " (peak "
                        + Texts.decimalText(incident.msptPeak()) + "ms).");
            }
            dispatch(alertComposer.compose(incident, contributors,
                    AlertMessage.AlertKind.RESOLVED, now));
            lastAlertedSeverity = Severity.OK;
        });

        incidents.current().ifPresent(incident -> {
            boolean escalated = incident.peakSeverity().isWorseThan(lastAlertedSeverity)
                    && lastAlertedSeverity != Severity.OK;
            AlertMessage.AlertKind kind = escalated
                    ? AlertMessage.AlertKind.ESCALATED
                    : AlertMessage.AlertKind.OPENED;

            AlertMessage message = alertComposer.compose(incident, contributors, kind, now);
            if (dispatch(message)) {
                lastAlertedSeverity = incident.peakSeverity();
                if (config.logging().logIncidents() && kind == AlertMessage.AlertKind.OPENED) {
                    bridge.logger().warn("Incident " + incident.reference() + " opened: "
                            + message.plainSummary().lines().findFirst().orElse(""));
                }
            }
        });
    }

    private boolean dispatch(AlertMessage message) {
        if (!alertGate.allow(message)) {
            return false;
        }
        bridge.dispatchAlert(message);
        return true;
    }

    private Map<String, String> conditions(long now) {
        Map<String, String> conditions = new LinkedHashMap<>();
        HealthSample latest = health.latest();
        if (latest != null) {
            conditions.put("Players", String.valueOf(latest.players()));
            conditions.put("Loaded chunks", Texts.numberText(latest.loadedChunks()));
            conditions.put("Entities", Texts.numberText(latest.entities()));
            conditions.put("Block entities", Texts.numberText(latest.blockEntities()));
            conditions.put("Heap used", Texts.percentText(latest.heapFraction()));
        }
        conditions.put("GC time", Texts.percentText(health.gcTimeFraction(60)));
        conditions.put("Uptime", Texts.durationText(
                java.time.Duration.ofMillis(now - startedAtMillis)));
        return conditions;
    }

    private void publish(
            Severity severity,
            List<Finding> findings,
            List<Hotspot> hotspots,
            List<Contributor> contributors,
            long now) {
        state = new EngineState(
                severity,
                stats.window(60),
                stats.window(300),
                stats.window(900),
                stats.recentMsptPerSecond(60),
                health.latest(),
                health.gcTimeFraction(60),
                health.chunkChurnPerSecond(60),
                baseline.isMeaningful(),
                baseline.normalMspt(),
                census.latest(),
                hotspots,
                contributors,
                findings,
                incidents.current(),
                incidents.recent(10),
                selfCostMillisPerTick,
                currentCensusIntervalSeconds(),
                now - startedAtMillis);
    }

    /** Census cadence tightens while degraded, so incident hotspot data is useful. */
    public long currentCensusIntervalSeconds() {
        return state.isDegraded()
                ? config.diagnostics().censusIntervalDegradedSeconds()
                : config.diagnostics().censusIntervalSeconds();
    }

    private void recordSelfCost(long nanos) {
        double millis = nanos / 1_000_000.0;
        selfCostMillisPerTick = selfCostMillisPerTick == 0.0
                ? millis
                : selfCostMillisPerTick * 0.99 + millis * 0.01;
    }

    // ------------------------------------------------------------------- reports

    public IncidentTracker incidents() {
        return incidents;
    }

    public StatsStore stats() {
        return stats;
    }

    public Baseline baseline() {
        return baseline;
    }

    public PlatformBridge bridge() {
        return bridge;
    }

    public Report generateReport(long now, List<String> playerNames) {
        EngineState snapshot = state;
        return new Report(
                "LR-" + REPORT_ID.format(Instant.ofEpochMilli(now)),
                now,
                LagRadar.VERSION,
                bridge.info(),
                snapshot.severity(),
                snapshot.window1m(),
                snapshot.window5m(),
                snapshot.window15m(),
                snapshot.health(),
                snapshot.gcTimeFraction(),
                snapshot.census(),
                snapshot.contributors(),
                snapshot.findings(),
                snapshot.recentIncidents(),
                conditions(now),
                snapshot.selfCostMillisPerTick(),
                config.reports().redact());
    }

    public String renderReportMarkdown(Report report, List<String> playerNames) {
        return new MarkdownReportWriter(new Redactor(config.reports().redact(), playerNames))
                .write(report);
    }

    public String renderReportJson(Report report, List<String> playerNames) {
        return new JsonReportWriter(new Redactor(config.reports().redact(), playerNames))
                .write(report);
    }

    /** Worlds known to the platform, for command tab completion. */
    public List<WorldRef> worlds() {
        return bridge.worlds();
    }
}
