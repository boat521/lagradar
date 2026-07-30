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
package com.lagradar.incident;

import com.lagradar.config.LagRadarConfig;
import com.lagradar.detect.Finding;
import com.lagradar.detect.Severity;
import com.lagradar.hotspot.Contributor;
import com.lagradar.stats.WindowStats;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * Opens, accumulates, and closes incidents.
 *
 * <p>Three behaviours here matter more than they look:
 *
 * <ul>
 *   <li><b>Onset comes from the finding, not the evaluation tick.</b> Detectors
 *       report when the condition began, so an incident is stamped with when the
 *       server changed rather than when Lag Radar noticed.
 *   <li><b>A brief lull does not split one incident in two.</b> Recovery must hold
 *       for the configured exit period. A twenty-second calm patch in the middle of a
 *       bad ten minutes is not two problems.
 *   <li><b>Suspects are captured while it is happening.</b> Analysing a finished
 *       incident is close to useless, because whatever caused it has usually stopped.
 * </ul>
 */
public final class IncidentTracker {

    private final LagRadarConfig config;
    private final IncidentStore store;
    private final LongSupplier clock;

    private final List<Incident> history = new ArrayList<>();

    private OpenIncident open;
    private int nextId = 1;

    public IncidentTracker(LagRadarConfig config, IncidentStore store, LongSupplier clock) {
        this.config = config;
        this.store = store;
        this.clock = clock;
        history.addAll(store.load());
        history.stream().mapToInt(Incident::id).max().ifPresent(max -> nextId = max + 1);
    }

    /**
     * Feeds one evaluation cycle.
     *
     * <p>Suppliers rather than values, so the expensive hotspot analysis only runs
     * when a snapshot is actually due.
     *
     * @return the incident, if one just closed
     */
    public Optional<Incident> onEvaluation(
            List<Finding> findings,
            Severity severity,
            WindowStats window,
            WindowStats recent,
            Supplier<List<Contributor>> contributors,
            Supplier<Map<String, String>> conditions) {
        long now = clock.getAsLong();

        if (severity.warrantsIncident()) {
            if (open == null) {
                open = new OpenIncident(nextId++, onsetOf(findings, now), conditions.get());
            }
            open.accumulate(findings, severity, window, recent, now);
            maybeSnapshot(contributors, now);
            return Optional.empty();
        }

        if (open == null) {
            return Optional.empty();
        }

        // Recovery has to hold: a momentary dip below the threshold is not the end.
        if (open.healthySinceMillis < 0L) {
            open.healthySinceMillis = now;
            return Optional.empty();
        }
        if (now - open.healthySinceMillis < config.history().incidentExitSeconds() * 1000L) {
            return Optional.empty();
        }

        Incident closed = open.close(now);
        open = null;
        history.add(closed);
        trimAndPersist(now);
        return Optional.of(closed);
    }

    /** The incident currently in progress, if any. */
    public Optional<Incident> current() {
        return open == null ? Optional.empty() : Optional.of(open.snapshot(clock.getAsLong()));
    }

    /** Closed incidents, most recent first. */
    public List<Incident> recent(int limit) {
        List<Incident> recent = new ArrayList<>(history);
        recent.sort((a, b) -> Long.compare(b.startedAtMillis(), a.startedAtMillis()));
        return List.copyOf(recent.subList(0, Math.min(limit, recent.size())));
    }

    public List<Incident> all() {
        return List.copyOf(history);
    }

    /** Onset times, oldest first, for the recurring-problem detector. */
    public List<Long> startTimes() {
        return history.stream().map(Incident::startedAtMillis).sorted().toList();
    }

    public Optional<Incident> byId(int id) {
        return history.stream().filter(incident -> incident.id() == id).findFirst();
    }

    /** Persists any open incident, e.g. during shutdown. */
    public void flush() {
        long now = clock.getAsLong();
        if (open != null) {
            history.add(open.close(now));
            open = null;
        }
        trimAndPersist(now);
    }

    private void maybeSnapshot(Supplier<List<Contributor>> contributors, long now) {
        long interval = config.history().hotspotSnapshotIntervalSeconds() * 1000L;
        if (now - open.lastSnapshotMillis < interval && open.lastSnapshotMillis > 0L) {
            return;
        }
        open.lastSnapshotMillis = now;
        open.contributors = contributors.get();
    }

    private static long onsetOf(List<Finding> findings, long fallback) {
        return findings.stream()
                .mapToLong(Finding::startedAtMillis)
                .filter(millis -> millis > 0L)
                .min()
                .orElse(fallback);
    }

    private void trimAndPersist(long now) {
        long maxAgeMillis = config.history().maxIncidentAgeDays() * 24L * 60L * 60L * 1000L;
        history.removeIf(incident -> now - incident.startedAtMillis() > maxAgeMillis);

        history.sort((a, b) -> Long.compare(b.startedAtMillis(), a.startedAtMillis()));
        while (history.size() > config.history().maxIncidents()) {
            history.remove(history.size() - 1);
        }
        store.save(history);
    }

    /** Mutable accumulator for the incident in progress. */
    private static final class OpenIncident {

        private final int id;
        private final long startedAtMillis;
        private final Map<String, String> conditionsAtOnset;
        private final Map<String, String> triggers = new LinkedHashMap<>();

        private Severity peakSeverity = Severity.SLOW;
        private double msptSum;
        private double msptPeak;
        private double msptP95Peak;
        private double tpsMin = Double.MAX_VALUE;
        private double tpsSum;
        private int samples;
        private long healthySinceMillis = -1L;
        private long lastSnapshotMillis = -1L;
        private List<Contributor> contributors = List.of();

        OpenIncident(int id, long startedAtMillis, Map<String, String> conditionsAtOnset) {
            this.id = id;
            this.startedAtMillis = startedAtMillis;
            this.conditionsAtOnset = conditionsAtOnset;
        }

        /**
         * @param recent a short window, used for the peak. A 60-second window reaches
         *               back before the incident began, so world-generation spikes from
         *               startup were being recorded as an incident's peak tick time.
         */
        void accumulate(List<Finding> findings, Severity severity, WindowStats window,
                WindowStats recent, long now) {
            healthySinceMillis = -1L;
            peakSeverity = Severity.max(peakSeverity, severity);
            for (Finding finding : findings) {
                triggers.put(finding.type().displayName(), finding.headline());
            }
            if (window.hasData()) {
                samples++;
                msptSum += window.meanMspt();
                msptPeak = Math.max(msptPeak, recent.maxMspt());
                msptP95Peak = Math.max(msptP95Peak, window.p95());
                tpsMin = Math.min(tpsMin, window.tps());
                tpsSum += window.tps();
            }
        }

        Incident close(long now) {
            return build(now, now);
        }

        Incident snapshot(long now) {
            return build(0L, now);
        }

        private Incident build(long endedAtMillis, long now) {
            return new Incident(
                    id,
                    startedAtMillis,
                    endedAtMillis,
                    peakSeverity,
                    samples == 0 ? 0.0 : msptSum / samples,
                    msptPeak,
                    msptP95Peak,
                    tpsMin == Double.MAX_VALUE ? WindowStats.TARGET_TPS : tpsMin,
                    samples == 0 ? WindowStats.TARGET_TPS : tpsSum / samples,
                    List.copyOf(triggers.values()),
                    conditionsAtOnset,
                    contributors);
        }
    }
}
