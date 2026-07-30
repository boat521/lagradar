package com.lagradar.incident;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.lagradar.config.LagRadarConfig;
import com.lagradar.detect.Finding;
import com.lagradar.detect.FindingType;
import com.lagradar.detect.Severity;
import com.lagradar.fake.FakeClock;
import com.lagradar.hotspot.Contributor;
import com.lagradar.hotspot.ContributorType;
import com.lagradar.hotspot.Reason;
import com.lagradar.stats.WindowStats;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class IncidentTest {

    private static final LagRadarConfig CONFIG = LagRadarConfig.defaults();

    private static List<Finding> warn(long startedAt) {
        return List.of(Finding.of(FindingType.SUSTAINED_HIGH_MSPT, Severity.SLOW, startedAt)
                .headline("Tick time has averaged 78.4ms over the last minute")
                .build());
    }

    private static WindowStats stats(double mspt) {
        return new WindowStats(60, 1200, mspt, mspt, mspt * 1.2, mspt * 1.5, mspt * 2.0,
                WindowStats.tpsFromMspt(mspt), 0);
    }

    private static IncidentTracker tracker(FakeClock clock, Path dir) {
        return new IncidentTracker(CONFIG, new IncidentStore(dir.resolve("incidents.json")),
                clock.millisSupplier());
    }

    private static void feed(IncidentTracker tracker, List<Finding> findings, Severity severity, double mspt) {
        tracker.onEvaluation(findings, severity, stats(mspt), stats(mspt), List::of,
                () -> Map.of("Players", "12", "Loaded chunks", "5,400"));
    }

    // -------------------------------------------------------------- lifecycle

    @Test
    void opensOnSustainedWarnAndClosesAfterRecoveryHolds(@TempDir Path dir) {
        FakeClock clock = new FakeClock();
        IncidentTracker tracker = tracker(clock, dir);

        feed(tracker, warn(0L), Severity.SLOW, 78.0);
        assertTrue(tracker.current().isPresent());

        clock.advanceSeconds(120);
        feed(tracker, List.of(), Severity.OK, 20.0);
        assertTrue(tracker.current().isPresent(), "recovery must hold before it counts");

        clock.advanceSeconds(61);
        feed(tracker, List.of(), Severity.OK, 20.0);

        assertTrue(tracker.current().isEmpty());
        assertEquals(1, tracker.recent(10).size());
    }

    @Test
    void aNoticeAloneNeverOpensAnIncident(@TempDir Path dir) {
        FakeClock clock = new FakeClock();
        IncidentTracker tracker = tracker(clock, dir);

        feed(tracker, List.of(Finding.of(FindingType.TICK_SPIKE, Severity.NOTICE, 0L).build()),
                Severity.NOTICE, 25.0);

        assertTrue(tracker.current().isEmpty(),
                "a lone spike must not create a permanent record of a problem");
    }

    @Test
    void aBriefLullDoesNotSplitOneIncidentInTwo(@TempDir Path dir) {
        // A twenty-second calm patch inside a bad ten minutes is one problem.
        // Splitting it would double-alert and clutter the history.
        FakeClock clock = new FakeClock();
        IncidentTracker tracker = tracker(clock, dir);

        feed(tracker, warn(0L), Severity.SLOW, 78.0);
        clock.advanceSeconds(20);
        feed(tracker, List.of(), Severity.OK, 20.0);
        clock.advanceSeconds(10);
        feed(tracker, warn(0L), Severity.SLOW, 78.0);
        clock.advanceSeconds(200);
        feed(tracker, List.of(), Severity.OK, 20.0);
        clock.advanceSeconds(61);
        feed(tracker, List.of(), Severity.OK, 20.0);

        assertEquals(1, tracker.recent(10).size());
    }

    @Test
    void peakSeverityIsRecordedNotFinalSeverity(@TempDir Path dir) {
        FakeClock clock = new FakeClock();
        IncidentTracker tracker = tracker(clock, dir);

        feed(tracker, warn(0L), Severity.SLOW, 78.0);
        clock.advanceSeconds(30);
        feed(tracker, warn(0L), Severity.LAGGING, 300.0);
        clock.advanceSeconds(30);
        feed(tracker, warn(0L), Severity.SLOW, 78.0);
        clock.advanceSeconds(200);
        feed(tracker, List.of(), Severity.OK, 20.0);
        clock.advanceSeconds(61);
        feed(tracker, List.of(), Severity.OK, 20.0);

        assertEquals(Severity.LAGGING, tracker.recent(1).get(0).peakSeverity(),
                "how bad it got is the interesting part, not how it ended");
    }

    @Test
    void onsetComesFromTheFindingNotTheEvaluationTime(@TempDir Path dir) {
        FakeClock clock = new FakeClock(100_000L);
        IncidentTracker tracker = tracker(clock, dir);

        feed(tracker, warn(85_000L), Severity.SLOW, 78.0);

        assertEquals(85_000L, tracker.current().orElseThrow().startedAtMillis(),
                "the incident began when the server degraded, not when we evaluated");
    }

    @Test
    void conditionsAtOnsetAreCaptured(@TempDir Path dir) {
        FakeClock clock = new FakeClock();
        IncidentTracker tracker = tracker(clock, dir);
        feed(tracker, warn(0L), Severity.SLOW, 78.0);

        assertEquals("12", tracker.current().orElseThrow().conditionsAtOnset().get("Players"));
    }

    @Test
    void peakMsptTracksTheWorstMoment(@TempDir Path dir) {
        FakeClock clock = new FakeClock();
        IncidentTracker tracker = tracker(clock, dir);

        feed(tracker, warn(0L), Severity.SLOW, 60.0);
        clock.advanceSeconds(10);
        feed(tracker, warn(0L), Severity.LAGGING, 200.0);

        assertTrue(tracker.current().orElseThrow().msptPeak() >= 400.0,
                "stats() reports max as 2x mean in this fixture");
    }

    @Test
    void incidentIdsIncrement(@TempDir Path dir) {
        FakeClock clock = new FakeClock();
        IncidentTracker tracker = tracker(clock, dir);

        for (int i = 0; i < 3; i++) {
            feed(tracker, warn(clock.millis()), Severity.SLOW, 78.0);
            clock.advanceSeconds(30);
            feed(tracker, List.of(), Severity.OK, 20.0);
            clock.advanceSeconds(61);
            feed(tracker, List.of(), Severity.OK, 20.0);
            clock.advanceSeconds(600);
        }

        assertEquals(3, tracker.recent(10).size());
        assertEquals(3, tracker.recent(10).stream().map(Incident::id).distinct().count());
    }

    // ------------------------------------------------------------- persistence

    @Test
    void survivesARestart(@TempDir Path dir) {
        FakeClock clock = new FakeClock();
        IncidentTracker first = tracker(clock, dir);
        feed(first, warn(0L), Severity.SLOW, 78.0);
        clock.advanceSeconds(120);
        feed(first, List.of(), Severity.OK, 20.0);
        clock.advanceSeconds(61);
        feed(first, List.of(), Severity.OK, 20.0);

        IncidentTracker second = tracker(clock, dir);
        assertEquals(1, second.recent(10).size(), "history must outlive a restart");
    }

    @Test
    void newIdsDoNotCollideWithLoadedHistory(@TempDir Path dir) {
        FakeClock clock = new FakeClock();
        IncidentTracker first = tracker(clock, dir);
        feed(first, warn(0L), Severity.SLOW, 78.0);
        clock.advanceSeconds(200);
        feed(first, List.of(), Severity.OK, 20.0);
        clock.advanceSeconds(61);
        feed(first, List.of(), Severity.OK, 20.0);
        int firstId = first.recent(1).get(0).id();

        IncidentTracker second = tracker(clock, dir);
        clock.advanceSeconds(600);
        feed(second, warn(clock.millis()), Severity.SLOW, 78.0);

        assertTrue(second.current().orElseThrow().id() > firstId,
                "reusing an id after restart would silently overwrite history");
    }

    @Test
    void contributorsRoundTripThroughDisk(@TempDir Path dir) {
        FakeClock clock = new FakeClock();
        IncidentStore store = new IncidentStore(dir.resolve("incidents.json"));
        IncidentTracker tracker = new IncidentTracker(CONFIG, store, clock.millisSupplier());

        tracker.onEvaluation(warn(0L), Severity.SLOW, stats(78.0), stats(78.0),
                () -> List.of(Contributor.of(ContributorType.MEMORY_PRESSURE, "Memory pressure", 0.87,
                        List.of(Reason.observed("Heap is 94% full")))),
                Map::of);
        clock.advanceSeconds(200);
        feed(tracker, List.of(), Severity.OK, 20.0);
        clock.advanceSeconds(61);
        feed(tracker, List.of(), Severity.OK, 20.0);

        Incident loaded = new IncidentTracker(CONFIG, store, clock.millisSupplier()).recent(1).get(0);
        Contributor contributor = loaded.topContributor().orElseThrow();
        assertEquals(ContributorType.MEMORY_PRESSURE, contributor.type());
        assertEquals(0.87, contributor.confidence(), 0.01);
        assertEquals("Heap is 94% full", contributor.reasons().get(0).text());
    }

    @Test
    void historyIsBoundedByCount(@TempDir Path dir) {
        FakeClock clock = new FakeClock();
        IncidentTracker tracker = tracker(clock, dir);

        for (int i = 0; i < 70; i++) {
            feed(tracker, warn(clock.millis()), Severity.SLOW, 78.0);
            clock.advanceSeconds(30);
            feed(tracker, List.of(), Severity.OK, 20.0);
            clock.advanceSeconds(61);
            feed(tracker, List.of(), Severity.OK, 20.0);
            clock.advanceSeconds(120);
        }

        assertEquals(CONFIG.history().maxIncidents(), tracker.recent(1000).size(),
                "history must stay bounded rather than growing forever");
    }

    @Test
    void aCorruptFileDoesNotPreventStartup(@TempDir Path dir) throws Exception {
        // Losing lag history is an annoyance. Preventing a server from booting
        // because of it would be unforgivable.
        Path file = dir.resolve("incidents.json");
        Files.writeString(file, "{ this is not json ");

        List<Incident> loaded = assertDoesNotThrow(() -> new IncidentStore(file).load());
        assertTrue(loaded.isEmpty());
    }

    @Test
    void anEmptyFileDoesNotPreventStartup(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("incidents.json");
        Files.writeString(file, "");
        assertTrue(assertDoesNotThrow(() -> new IncidentStore(file).load()).isEmpty());
    }

    @Test
    void writesAreAtomicAndLeaveNoTempFile(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("incidents.json");
        new IncidentStore(file).save(List.of());

        assertTrue(Files.exists(file));
        try (var stream = Files.list(dir)) {
            assertFalse(stream.anyMatch(p -> p.getFileName().toString().endsWith(".tmp")),
                    "the temp file must be moved into place, not left behind");
        }
    }

    @Test
    void durationIsMeasuredFromOnset(@TempDir Path dir) {
        FakeClock clock = new FakeClock();
        IncidentTracker tracker = tracker(clock, dir);
        feed(tracker, warn(0L), Severity.SLOW, 78.0);
        clock.advanceSeconds(130);

        assertEquals(130L, tracker.current().orElseThrow().duration(clock.millis()).toSeconds());
    }
}
