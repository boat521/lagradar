package com.lagradar.detect;

import static com.lagradar.detect.Fixtures.SETTLED_UPTIME;
import static com.lagradar.detect.Fixtures.baselineAt;
import static com.lagradar.detect.Fixtures.context;
import static com.lagradar.detect.Fixtures.defaults;
import static com.lagradar.detect.Fixtures.feed;
import static com.lagradar.detect.Fixtures.feedSpike;
import static com.lagradar.detect.Fixtures.feedSpikes;
import static com.lagradar.detect.Fixtures.health;
import static com.lagradar.detect.Fixtures.healthyMemory;
import static com.lagradar.detect.Fixtures.steady;
import static com.lagradar.detect.Fixtures.unestablishedBaseline;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.lagradar.detect.detectors.MemoryPressureDetector;
import com.lagradar.detect.detectors.RecurringDetector;
import com.lagradar.detect.detectors.SpikeStormDetector;
import com.lagradar.detect.detectors.SuddenChangeDetector;
import com.lagradar.detect.detectors.SustainedHighMsptDetector;
import com.lagradar.detect.detectors.TickSpikeDetector;
import com.lagradar.detect.detectors.TpsDegradationDetector;
import com.lagradar.stats.StatsStore;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class DetectorsTest {

    /** Drives a detector across a span of seconds, returning its final verdict. */
    private static Optional<Finding> settle(Detector detector, DetectorContext base, int seconds) {
        Optional<Finding> last = Optional.empty();
        for (int second = 0; second <= seconds; second++) {
            last = detector.evaluate(new DetectorContext(
                    base.stats(), base.health(), base.baseline(), base.config(),
                    base.nowMillis() + second * 1000L, SETTLED_UPTIME, base.incidentStartTimes()));
        }
        return last;
    }

    // ---------------------------------------------------------------- tick spikes

    @Test
    void loneSpikeIsOnlyANotice() {
        // One 300ms tick is a curiosity, not an incident. Treating it as a problem
        // is exactly how performance tools train admins to ignore them.
        StatsStore stats = steady(20.0, 60);
        feedSpike(stats, 300.0);

        Finding finding = new TickSpikeDetector(defaults())
                .evaluate(context(stats, 60_000L)).orElseThrow();
        assertEquals(Severity.NOTICE, finding.severity());
    }

    @Test
    void loneSpikeDoesNotTriggerASpikeStorm() {
        StatsStore stats = steady(20.0, 60);
        feedSpike(stats, 300.0);
        assertTrue(new SpikeStormDetector(defaults()).evaluate(context(stats, 60_000L)).isEmpty());
    }

    @Test
    void tickSpikeIsDebouncedSoAJitteryServerDoesNotFloodFindings() {
        TickSpikeDetector detector = new TickSpikeDetector(defaults());
        StatsStore stats = steady(20.0, 60);
        feedSpike(stats, 300.0);

        assertTrue(detector.evaluate(context(stats, 60_000L)).isPresent());
        feedSpike(stats, 300.0);
        assertTrue(detector.evaluate(context(stats, 61_000L)).isEmpty(),
                "a second spike one second later is the same story, not a new one");
    }

    @Test
    void fiveSpikesInAMinuteIsAStorm() {
        // The distinction that matters: a cluster of spikes is a real problem
        // even when the average tick time looks perfectly healthy.
        StatsStore stats = steady(20.0, 60);
        feedSpikes(stats, 5, 200.0, 60);

        Finding finding = new SpikeStormDetector(defaults())
                .evaluate(context(stats, 120_000L)).orElseThrow();
        assertEquals(FindingType.SPIKE_STORM, finding.type());
        assertTrue(finding.severity().atLeast(Severity.SLOW));
    }

    @Test
    void manySpikesEscalateSeverity() {
        StatsStore stats = steady(20.0, 60);
        feedSpikes(stats, 45, 200.0, 60);
        Finding finding = new SpikeStormDetector(defaults())
                .evaluate(context(stats, 120_000L)).orElseThrow();
        assertTrue(finding.severity().atLeast(Severity.LAGGING));
    }

    // ------------------------------------------------------- sustained tick time

    @Test
    void busyServerRunningAtItsOwnNormalIsNotFlagged() {
        // A network that always runs at 35ms is not lagging, even though 35 is
        // close to the absolute threshold. Flagging it would make Lag Radar
        // useless on exactly the servers that need it most.
        StatsStore stats = steady(35.0, 600);
        DetectorContext ctx = context(stats, healthyMemory(), baselineAt(35.0), 600_000L);

        assertTrue(settle(new SustainedHighMsptDetector(defaults()), ctx, 60).isEmpty());
    }

    @Test
    void sameBusyServerDoublingItsNormalDoesGetFlagged() {
        StatsStore stats = steady(35.0, 600);
        feed(stats, 85.0, 60);
        DetectorContext ctx = context(stats, healthyMemory(), baselineAt(35.0), 660_000L);

        Finding finding = settle(new SustainedHighMsptDetector(defaults()), ctx, 60).orElseThrow();
        assertTrue(finding.severity().atLeast(Severity.SLOW));
    }

    @Test
    void quietServerStillUsesTheAbsoluteFloorRatherThanItsTinyBaseline() {
        // A server whose normal is 5ms running at 15ms has tripled, but 15ms is
        // objectively fine. The absolute threshold is the floor that stops
        // baseline-relative logic producing nonsense on very fast servers.
        StatsStore stats = steady(5.0, 600);
        feed(stats, 15.0, 60);
        DetectorContext ctx = context(stats, healthyMemory(), baselineAt(5.0), 660_000L);

        assertTrue(settle(new SustainedHighMsptDetector(defaults()), ctx, 60).isEmpty());
    }

    @Test
    void unestablishedBaselineFallsBackToAbsoluteThresholds() {
        StatsStore stats = steady(90.0, 60);
        DetectorContext ctx = context(stats, healthyMemory(), unestablishedBaseline(), 60_000L);

        assertTrue(settle(new SustainedHighMsptDetector(defaults()), ctx, 60).isPresent(),
                "before a baseline exists, 90ms must still be reported");
    }

    @Test
    void sustainedHighMsptEscalatesWithMagnitude() {
        StatsStore stats = steady(250.0, 120);
        DetectorContext ctx = context(stats, healthyMemory(), unestablishedBaseline(), 120_000L);
        Finding finding = settle(new SustainedHighMsptDetector(defaults()), ctx, 60).orElseThrow();
        assertTrue(finding.severity().atLeast(Severity.LAGGING), "got " + finding.severity());
    }

    // ------------------------------------------------------------------------ TPS

    @Test
    void tpsDegradationFiresOnlyWhenTheTickBudgetIsGenuinelyExceeded() {
        assertTrue(settle(new TpsDegradationDetector(defaults()),
                context(steady(45.0, 120), 120_000L), 60).isEmpty(),
                "45ms is high but still 20 TPS; this detector is about TPS specifically");

        assertTrue(settle(new TpsDegradationDetector(defaults()),
                context(steady(80.0, 120), 120_000L), 60).isPresent(),
                "80ms per tick is 12.5 TPS");
    }

    // -------------------------------------------------------------- sudden change

    @Test
    void suddenChangeReportsOnsetAtTheStepNotAtDetection() {
        StatsStore stats = steady(20.0, 600);
        feed(stats, 70.0, 60);
        // The step happened 60s before "now".
        long now = 660_000L;
        DetectorContext ctx = context(stats, healthyMemory(), unestablishedBaseline(), now);

        Finding finding = settle(new SuddenChangeDetector(defaults()), ctx, 30).orElseThrow();
        assertTrue(finding.startedAtMillis() <= now,
                "onset must not be in the future");
        assertTrue(finding.startedAtMillis() >= now - 90_000L,
                "onset should be near the step, got " + (now - finding.startedAtMillis()) + "ms ago");
    }

    @Test
    void suddenChangeNeedsEnoughHistoryToHaveAnOpinion() {
        // With 90 seconds of data there is no trustworthy long median to compare
        // against, and guessing would produce a confident-sounding false alarm.
        StatsStore stats = steady(20.0, 60);
        feed(stats, 70.0, 30);
        DetectorContext ctx = context(stats, 90_000L);

        assertTrue(settle(new SuddenChangeDetector(defaults()), ctx, 30).isEmpty());
    }

    @Test
    void suddenChangeIgnoresSmallAbsoluteMovementsOnFastServers() {
        // 3ms to 6ms is a doubling, but it is not a problem and saying so would be
        // noise. Both the ratio and the absolute gap must be met.
        StatsStore stats = steady(3.0, 600);
        feed(stats, 6.0, 60);
        DetectorContext ctx = context(stats, healthyMemory(), unestablishedBaseline(), 660_000L);

        assertTrue(settle(new SuddenChangeDetector(defaults()), ctx, 30).isEmpty());
    }

    // ------------------------------------------------------------------- memory

    @Test
    void memoryPressureNeedsBothHighHeapAndHighGcTime() {
        // A large heap that is being collected calmly is not pressure; it is a
        // server using the memory it was given.
        DetectorContext calm = context(steady(20.0, 200), health(0.92, 0.02, 200),
                unestablishedBaseline(), 200_000L);
        assertTrue(settle(new MemoryPressureDetector(defaults()), calm, 90).isEmpty());

        DetectorContext thrashing = context(steady(20.0, 200), health(0.92, 0.25, 200),
                unestablishedBaseline(), 200_000L);
        assertTrue(settle(new MemoryPressureDetector(defaults()), thrashing, 90).isPresent());
    }

    @Test
    void heavyGcOnASmallHeapIsNotFlagged() {
        DetectorContext ctx = context(steady(20.0, 200), health(0.30, 0.25, 200),
                unestablishedBaseline(), 200_000L);
        assertTrue(settle(new MemoryPressureDetector(defaults()), ctx, 90).isEmpty());
    }

    // ---------------------------------------------------------------- recurring

    @Test
    void recurringDetectsEvenlySpacedIncidents() {
        List<Long> everyTenMinutes = List.of(0L, 600_000L, 1_200_000L, 1_800_000L);
        DetectorContext ctx = new DetectorContext(steady(20.0, 60), healthyMemory(),
                unestablishedBaseline(), defaults(), 1_900_000L, SETTLED_UPTIME, everyTenMinutes);

        Finding finding = new RecurringDetector(defaults()).evaluate(ctx).orElseThrow();
        assertEquals(Severity.NOTICE, finding.severity(),
                "a pattern is information, not an emergency, and must never alert");
    }

    @Test
    void recurringIgnoresRandomlySpacedIncidents() {
        List<Long> irregular = List.of(0L, 60_000L, 900_000L, 2_400_000L);
        DetectorContext ctx = new DetectorContext(steady(20.0, 60), healthyMemory(),
                unestablishedBaseline(), defaults(), 2_500_000L, SETTLED_UPTIME, irregular);

        assertTrue(new RecurringDetector(defaults()).evaluate(ctx).isEmpty(),
                "three unrelated incidents are not a pattern; claiming otherwise is astrology");
    }

    @Test
    void recurringNeedsAtLeastThreeIncidents() {
        DetectorContext ctx = new DetectorContext(steady(20.0, 60), healthyMemory(),
                unestablishedBaseline(), defaults(), 700_000L, SETTLED_UPTIME, List.of(0L, 600_000L));
        assertTrue(new RecurringDetector(defaults()).evaluate(ctx).isEmpty());
    }

    // ---------------------------------------------------------------- registry

    @Test
    void overallSeverityIsTheMaximumAcrossFindings() {
        List<Finding> findings = List.of(
                Finding.of(FindingType.TICK_SPIKE, Severity.NOTICE, 0L).build(),
                Finding.of(FindingType.SPIKE_STORM, Severity.LAGGING, 0L).build(),
                Finding.of(FindingType.MEMORY_PRESSURE, Severity.SLOW, 0L).build());

        assertEquals(Severity.LAGGING, new DetectorRegistry(defaults()).overallSeverity(findings, context(steady(90.0, 120), 120_000L)));
    }

    @Test
    void overallSeverityOfNothingIsHealthy() {
        assertEquals(Severity.OK, new DetectorRegistry(defaults()).overallSeverity(List.of(), context(steady(20.0, 120), 120_000L)));
    }

    @Test
    void healthyServerProducesNoFindingsAtAll() {
        DetectorRegistry registry = new DetectorRegistry(defaults());
        DetectorContext ctx = context(steady(18.0, 900), healthyMemory(), baselineAt(18.0), 900_000L);

        List<Finding> findings = List.of();
        for (int second = 0; second <= 120; second++) {
            findings = registry.evaluateAll(new DetectorContext(ctx.stats(), ctx.health(),
                    ctx.baseline(), ctx.config(), ctx.nowMillis() + second * 1000L, SETTLED_UPTIME, List.of()));
        }
        assertTrue(findings.isEmpty(), "a healthy server must be silent, got " + findings);
    }

    @Test
    void registryResetClearsAllDetectorState() {
        DetectorRegistry registry = new DetectorRegistry(defaults());
        // 60ms is sustained lag but stays under the 150ms spike threshold, so the
        // only findings are the duration-gated ones this test is about.
        DetectorContext ctx = context(steady(60.0, 120), 120_000L);
        for (int second = 0; second <= 60; second++) {
            registry.evaluateAll(new DetectorContext(ctx.stats(), ctx.health(), ctx.baseline(),
                    ctx.config(), ctx.nowMillis() + second * 1000L, SETTLED_UPTIME, List.of()));
        }
        assertFalse(registry.evaluateAll(ctx).isEmpty());

        registry.reset();
        assertTrue(registry.evaluateAll(ctx).isEmpty(),
                "after reset nothing has been sustained yet");
    }
}
