package com.lagradar.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.lagradar.census.EntityCategory;
import com.lagradar.config.LagRadarConfig;
import com.lagradar.fake.FakeWorld;
import com.lagradar.hotspot.Contributor;
import com.lagradar.hotspot.ContributorType;
import com.lagradar.hotspot.EvidenceGrade;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * End-to-end scenarios through the real engine.
 *
 * <p>These are the tests that decide whether the product is honest. Two of them exist
 * specifically to prove Lag Radar declines to blame a location when the evidence
 * points elsewhere or nowhere, and they must not be weakened to make an
 * implementation pass.
 */
class ScenarioTest {

    /** A world with a scattering of ordinary chunks plus one designated cluster site. */
    private static List<FakeWorld> worldWithBackground() {
        FakeWorld world = new FakeWorld("world", "overworld");
        for (int x = 0; x < 40; x++) {
            world.withEntities(x, 0, EntityCategory.PASSIVE, 6);
        }
        world.withEntities(-26, 73, EntityCategory.ITEM, 0);
        return List.of(world);
    }

    private static EngineHarness harness(Path dir) {
        return EngineHarness.create(LagRadarConfig.defaults(), dir, worldWithBackground());
    }

    // ------------------------------------------------------------- the good case

    @Test
    void itemFarmGrowsThenLagRises_farmRanksFirstWithCorrelatedEvidence(@TempDir Path dir) {
        EngineHarness h = harness(dir);
        h.run(600);

        // A cluster appears and grows over 90 seconds.
        for (int step = 1; step <= 9; step++) {
            h.setItems("world", -26, 73, 400 + step * 340);
            h.run(10);
        }
        h.ramp(80.0, 30);
        h.run(120);

        assertTrue(h.state().currentIncident().isPresent(), "sustained 80ms must open an incident");

        Contributor top = h.state().contributors().get(0);
        assertEquals(ContributorType.SPATIAL, top.type(),
                "expected the growing cluster, got: " + describe(h.state().contributors()));
        assertEquals(-26, top.hotspot().orElseThrow().center().x());
        assertTrue(top.reasons().stream().anyMatch(r -> r.grade() == EvidenceGrade.CORRELATED),
                "growth alongside the slowdown should be graded correlated: " + top.reasons());
        assertTrue(top.confidence() < 1.0, "nothing may claim certainty");
    }

    // ------------------------------------------------------------ noise rejection

    @Test
    void singleSpikeOnAHealthyServerProducesNoIncidentAndNoAlert(@TempDir Path dir) {
        // Alerting on one spike is how performance tools get muted.
        EngineHarness h = harness(dir);
        h.run(300);
        h.spike(300.0);
        h.run(300);

        assertTrue(h.state().currentIncident().isEmpty());
        assertTrue(h.state().recentIncidents().isEmpty());
        assertEquals(0, h.alertsSent(), "sent: " + h.allAlertText());
    }

    @Test
    void fiveSpikesInAMinuteOpensAnIncident(@TempDir Path dir) {
        // A server can average a healthy 20ms while stuttering badly, and players
        // feel the stutter even though the mean looks fine.
        EngineHarness h = harness(dir);
        h.run(300);
        for (int i = 0; i < 6; i++) {
            h.spike(200.0);
            h.run(4);
        }
        h.run(20);

        assertTrue(h.state().findings().stream()
                        .anyMatch(f -> f.type() == com.lagradar.detect.FindingType.SPIKE_STORM),
                "findings: " + h.state().findings());
        assertTrue(h.alertsSent() >= 1);
    }

    @Test
    void msptOscillatingAroundTheThresholdProducesOneIncidentNotMany(@TempDir Path dir) {
        EngineHarness h = harness(dir);
        h.run(300);

        for (int i = 0; i < 120; i++) {
            h.setMspt(i % 2 == 0 ? 46.0 : 44.0);
            h.run(1);
        }

        int total = h.state().recentIncidents().size()
                + (h.state().currentIncident().isPresent() ? 1 : 0);
        assertTrue(total <= 1, "dithering produced " + total + " incidents");
        assertTrue(h.alertsSent() <= 1, "dithering produced " + h.alertsSent() + " alerts");
    }

    // ------------------------------------------------------------- honesty tests

    @Test
    void gcThrashingWithAnUnchangedFarmBlamesMemoryNotTheFarm(@TempDir Path dir) {
        // The misdiagnosis this product exists to prevent. The farm has been there
        // all along; the heap is what changed.
        EngineHarness h = harness(dir);
        h.setItems("world", -26, 73, 3000);
        h.run(600);

        h.setHeapFraction(0.94);
        h.ramp(85.0, 30);
        h.run(180, 0.28);

        Contributor top = h.state().contributors().get(0);
        assertEquals(ContributorType.MEMORY_PRESSURE, top.type(),
                "expected memory, got: " + describe(h.state().contributors()));
        assertFalse(h.lastAlertText().contains("-408"),
                "the alert pointed at an innocent farm:\n" + h.lastAlertText());
    }

    @Test
    void sustainedLagWithAFlatWorldReportsUnknownAndRecommendsAProfiler(@TempDir Path dir) {
        // Manufacturing a plausible suspect here would be the most damaging thing
        // this tool could do.
        EngineHarness h = harness(dir);
        h.run(600);

        h.ramp(80.0, 30);
        h.run(180);

        assertTrue(h.state().currentIncident().isPresent(), "the lag is real and must be recorded");

        Contributor top = h.state().contributors().get(0);
        assertEquals(ContributorType.UNKNOWN, top.type(),
                "expected UNKNOWN, got: " + describe(h.state().contributors()));
        assertTrue(top.reasons().stream()
                        .anyMatch(r -> r.text().toLowerCase(Locale.ROOT).contains("profiler")),
                "should point at a profiler: " + top.reasons());
        assertTrue(h.lastAlertText().toLowerCase(Locale.ROOT).contains("no clear contributor"),
                "alert:\n" + h.lastAlertText());
    }

    // ------------------------------------------------------------ engine behaviour

    @Test
    void censusCadenceTightensWhileDegradedAndRelaxesAfterwards(@TempDir Path dir) {
        EngineHarness h = harness(dir);
        h.run(300);
        assertEquals(20L, h.engine().currentCensusIntervalSeconds());

        h.ramp(95.0, 30);
        h.run(60);
        assertEquals(5L, h.engine().currentCensusIntervalSeconds(),
                "hotspot data recorded during an incident is the data that matters");

        h.setMspt(20.0);
        h.run(200);
        assertEquals(20L, h.engine().currentCensusIntervalSeconds());
    }

    @Test
    void reloadPreservesMeasurementHistory(@TempDir Path dir) {
        EngineHarness h = harness(dir);
        h.run(600);

        double before = h.state().window1m().meanMspt();
        boolean baselineWasEstablished = h.state().baselineEstablished();

        h.engine().reload(LagRadarConfig.defaults());
        h.run(1);

        assertEquals(before, h.state().window1m().meanMspt(), 1.0,
                "correcting a typo in config must not discard fifteen minutes of measurements");
        assertTrue(h.state().baselineEstablished() == baselineWasEstablished);
    }

    @Test
    void incidentsSurviveARestart(@TempDir Path dir) {
        EngineHarness first = harness(dir);
        first.run(300);
        first.ramp(95.0, 30);
        first.run(60);
        first.setMspt(20.0);
        first.run(200);
        first.engine().shutdown();

        // Read the tracker directly: state() is only published on the first onSecond,
        // so a freshly constructed engine has not filled it in yet.
        EngineHarness second = harness(dir);
        assertFalse(second.engine().incidents().all().isEmpty(),
                "history must outlive a restart");
    }

    @Test
    void stateIsSafeToReadImmediatelyAfterStartup(@TempDir Path dir) {
        // A status command run one second after boot must render, not throw.
        EngineHarness h = harness(dir);
        EngineState state = h.state();

        assertEquals(com.lagradar.detect.Severity.OK, state.severity());
        assertTrue(state.hotspots().isEmpty());
        assertTrue(state.contributors().isEmpty());
        assertEquals(20.0, state.window1m().tps(), 0.01,
                "no evidence of trouble must read as healthy");
    }

    @Test
    void shutdownIsIdempotent(@TempDir Path dir) {
        EngineHarness h = harness(dir);
        h.run(30);
        h.engine().shutdown();
        h.engine().shutdown();
    }

    @Test
    void healthyServerStaysSilentForTenMinutes(@TempDir Path dir) {
        EngineHarness h = harness(dir);
        h.run(600);

        assertEquals(0, h.alertsSent(), "a healthy server must produce no alerts at all");
        assertTrue(h.state().findings().isEmpty(), "findings: " + h.state().findings());
        assertTrue(h.state().isHealthy());
    }

    @Test
    void selfCostStaysWellUnderTheBudget(@TempDir Path dir) {
        EngineHarness h = EngineHarness.create(LagRadarConfig.defaults(), dir, busyWorld());
        h.run(300);

        assertTrue(h.state().selfCostMillisPerTick() < 1.5,
                "self cost " + h.state().selfCostMillisPerTick() + "ms exceeds the census budget");
    }

    private static List<FakeWorld> busyWorld() {
        FakeWorld world = new FakeWorld("world", "overworld");
        for (int x = 0; x < 2000; x++) {
            world.withEntities(x % 50, x / 50, EntityCategory.PASSIVE, 8);
        }
        return List.of(world);
    }

    private static String describe(List<Contributor> contributors) {
        List<String> parts = new ArrayList<>();
        for (Contributor contributor : contributors) {
            parts.add(contributor.type() + "@" + String.format(Locale.ROOT, "%.2f", contributor.confidence()));
        }
        return parts.toString();
    }
}
