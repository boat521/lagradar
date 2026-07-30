package com.lagradar.alert;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.lagradar.alert.AlertMessage.AlertKind;
import com.lagradar.census.CategoryCounts;
import com.lagradar.census.EntityCategory;
import com.lagradar.config.LagRadarConfig;
import com.lagradar.detect.Severity;
import com.lagradar.fake.FakeClock;
import com.lagradar.hotspot.Contributor;
import com.lagradar.hotspot.ContributorType;
import com.lagradar.hotspot.Hotspot;
import com.lagradar.hotspot.Reason;
import com.lagradar.incident.Incident;
import com.lagradar.platform.ChunkKey;
import com.lagradar.platform.WorldRef;
import com.lagradar.text.LrText;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AlertTest {

    private static final LagRadarConfig CONFIG = LagRadarConfig.defaults();
    private static final WorldRef WORLD = new WorldRef("world", "overworld");

    private static Incident incident(Severity severity, double mspt, double tps, long startedAt) {
        return new Incident(7, startedAt, 0L, severity, mspt, mspt * 1.6, mspt * 1.2, tps, tps,
                List.of("Sustained high tick time"),
                Map.of("Players", "24", "Loaded chunks", "5,400"),
                List.of());
    }

    private static Contributor growingFarm() {
        CategoryCounts counts = CategoryCounts.empty();
        counts.addEntities(EntityCategory.ITEM, 3412);
        Hotspot hotspot = new Hotspot(WORLD, new ChunkKey(-26, 73), 2,
                List.of(new ChunkKey(-26, 73), new ChunkKey(-25, 73),
                        new ChunkKey(-26, 74), new ChunkKey(-25, 74)), 9000.0, counts,
                List.of(Reason.correlated("This area grew 8.5x shortly before performance degraded")));
        return Contributor.spatial(hotspot, 0.82);
    }

    private static Contributor unknown() {
        return Contributor.of(ContributorType.UNKNOWN, "No clear contributor identified", 0.0,
                List.of(Reason.knownPattern("A JVM profiler such as Spark will show which code "
                        + "is spending the time")));
    }

    private static AlertMessage alert(Severity severity, AlertKind kind) {
        return AlertMessage.of(severity, kind, LrText.of("test"));
    }

    // ------------------------------------------------------------------ composer

    @Test
    void alertExplainsTheSituationRatherThanAnnouncingIt() {
        String out = new AlertComposer(CONFIG)
                .compose(incident(Severity.LAGGING, 78.4, 14.2, 0L), List.of(growingFarm()),
                        AlertKind.OPENED, 130_000L)
                .plainSummary();

        assertNotEquals("Server lag detected.", out.trim());
        assertTrue(out.contains("78.4"), "must state how bad: " + out);
        assertTrue(out.contains("2m 10s"), "must state when it started: " + out);
        // Block coordinates, not chunk coordinates: an admin can teleport to these.
        assertTrue(out.contains("-408, 1176"), "must name the suspicious area: " + out);
        assertTrue(out.contains("/lagradar hotspots"), "must offer a next step: " + out);
        assertTrue(out.contains("correlated"), "must show what the evidence is worth: " + out);
    }

    @Test
    void namesNoLocationWhenEvidenceDoesNotSupportOne() {
        // Pointing an admin at coordinates Lag Radar cannot justify would waste
        // their evening and damage trust in every future alert.
        String out = new AlertComposer(CONFIG)
                .compose(incident(Severity.LAGGING, 78.4, 14.2, 0L), List.of(unknown()),
                        AlertKind.OPENED, 130_000L)
                .plainSummary();

        assertTrue(out.toLowerCase(Locale.ROOT).contains("no clear contributor"), out);
        assertFalse(out.matches("(?s).*-?\\d+,\\s*-?\\d+ in world.*"),
                "printed coordinates it cannot justify: " + out);
    }

    @Test
    void resolutionReportsDurationAndPeak() {
        String out = new AlertComposer(CONFIG)
                .compose(incident(Severity.LAGGING, 78.4, 14.2, 0L), List.of(),
                        AlertKind.RESOLVED, 300_000L)
                .plainSummary()
                .toLowerCase(Locale.ROOT);

        assertTrue(out.contains("recovered"));
        assertTrue(out.contains("peak"));
        assertTrue(out.contains("5m"));
    }

    @Test
    void alertFitsInAChatWindow() {
        String out = new AlertComposer(CONFIG)
                .compose(incident(Severity.LAGGING, 78.4, 14.2, 0L),
                        List.of(growingFarm(), growingFarm()), AlertKind.OPENED, 130_000L)
                .plainSummary();
        assertTrue(out.split("\n").length <= 8, "alert is " + out.split("\n").length + " lines");
    }

    // ---------------------------------------------------------------------- gate

    @Test
    void allowsTheOpeningAlertThenSuppressesRepeatsAtTheSameSeverity() {
        FakeClock clock = new FakeClock();
        AlertGate gate = new AlertGate(CONFIG, clock.millisSupplier());

        assertTrue(gate.allow(alert(Severity.SLOW, AlertKind.OPENED)));
        clock.advanceSeconds(30);
        assertFalse(gate.allow(alert(Severity.SLOW, AlertKind.OPENED)),
                "repeating the same message is how admins learn to ignore alerts");
    }

    @Test
    void allowsEscalationImmediatelyEvenInsideTheCooldown() {
        FakeClock clock = new FakeClock();
        AlertGate gate = new AlertGate(CONFIG, clock.millisSupplier());

        gate.allow(alert(Severity.SLOW, AlertKind.OPENED));
        clock.advanceSeconds(5);
        assertTrue(gate.allow(alert(Severity.LAGGING, AlertKind.ESCALATED)),
                "getting worse is news even during a cooldown");
    }

    @Test
    void doesNotRepeatAnEscalationAtTheSameLevel() {
        FakeClock clock = new FakeClock();
        AlertGate gate = new AlertGate(CONFIG, clock.millisSupplier());

        gate.allow(alert(Severity.SLOW, AlertKind.OPENED));
        clock.advanceSeconds(5);
        assertTrue(gate.allow(alert(Severity.LAGGING, AlertKind.ESCALATED)));
        clock.advanceSeconds(5);
        assertFalse(gate.allow(alert(Severity.LAGGING, AlertKind.ESCALATED)));
    }

    @Test
    void alwaysAllowsResolution() {
        FakeClock clock = new FakeClock();
        AlertGate gate = new AlertGate(CONFIG, clock.millisSupplier());

        gate.allow(alert(Severity.LAGGING, AlertKind.OPENED));
        clock.advanceSeconds(1);
        assertTrue(gate.allow(alert(Severity.OK, AlertKind.RESOLVED)),
                "being told it started but never that it ended is worse than silence");
    }

    @Test
    void enforcesTheHourlyCap() {
        FakeClock clock = new FakeClock();
        AlertGate gate = new AlertGate(CONFIG, clock.millisSupplier());

        int allowed = 0;
        for (int i = 0; i < 30; i++) {
            if (gate.allow(alert(Severity.SLOW, AlertKind.OPENED))) {
                allowed++;
            }
            clock.advanceSeconds(310);
        }
        assertTrue(allowed <= CONFIG.alerts().maxPerHour() * 3,
                "allowed " + allowed + " alerts across roughly 2.5 hours");
    }

    @Test
    void capRecoversAfterTheHourPasses() {
        FakeClock clock = new FakeClock();
        AlertGate gate = new AlertGate(CONFIG, clock.millisSupplier());

        for (int i = 0; i < 10; i++) {
            gate.allow(alert(Severity.SLOW, AlertKind.OPENED));
            clock.advanceSeconds(310);
        }
        clock.advanceSeconds(3700);
        assertTrue(gate.allow(alert(Severity.SLOW, AlertKind.OPENED)));
    }

    @Test
    void disabledAlertsSuppressEverything() {
        LagRadarConfig off = new LagRadarConfig(1, CONFIG.thresholds(),
                new LagRadarConfig.Alerts(false, true, 300L, 6, false, "", 5L),
                CONFIG.diagnostics(), CONFIG.history(), CONFIG.hotspots(),
                CONFIG.reports(), CONFIG.logging());

        AlertGate gate = new AlertGate(off, new FakeClock().millisSupplier());
        assertFalse(gate.allow(alert(Severity.LAGGING, AlertKind.OPENED)));
    }
}
