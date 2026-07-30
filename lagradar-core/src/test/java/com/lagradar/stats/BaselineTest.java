package com.lagradar.stats;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class BaselineTest {

    private static Baseline observedAt(double mspt, int samples) {
        Baseline baseline = new Baseline();
        for (int i = 0; i < samples; i++) {
            baseline.observe(mspt);
        }
        return baseline;
    }

    @Test
    void notEstablishedUntilEnoughObservations() {
        Baseline baseline = observedAt(20.0, 100);
        assertFalse(baseline.isEstablished(), "100 samples is not enough to trust a baseline");

        for (int i = 0; i < 300; i++) {
            baseline.observe(20.0);
        }
        assertTrue(baseline.isEstablished());
    }

    @Test
    void learnsTheServersOwnNormal() {
        assertEquals(8.0, observedAt(8.0, 900).normalMspt(), 2.0);
        assertEquals(35.0, observedAt(35.0, 900).normalMspt(), 4.0,
                "a busy network's normal is 35ms and that must not itself read as lag");
    }

    @Test
    void relativeComparisonIsScaleFree() {
        // This property is the whole reason one set of defaults can suit every
        // server type: doubling is doubling, whatever the server's normal is.
        Baseline quiet = observedAt(10.0, 900);
        Baseline busy = observedAt(30.0, 900);
        assertEquals(quiet.relativeToNormal(20.0), busy.relativeToNormal(60.0), 0.15);
    }

    @Test
    void adaptsDownQuicklyWhenTheServerGenuinelyGetsFaster() {
        // An admin fixes the problem or removes a plugin: the new, better normal
        // should be learned promptly rather than over hours.
        Baseline baseline = observedAt(40.0, 900);
        for (int i = 0; i < 300; i++) {
            baseline.observe(12.0);
        }
        assertTrue(baseline.normalMspt() < 20.0,
                "should have tracked down to the new normal, still at " + baseline.normalMspt());
    }

    @Test
    void resistsBeingDraggedUpByProlongedLag() {
        // The critical property. If an hour of lag normalised the lag, Lag Radar
        // would quietly stop reporting the very problem it exists to find.
        Baseline baseline = observedAt(20.0, 900);
        for (int i = 0; i < 1800; i++) {
            baseline.observe(90.0);
        }
        assertTrue(baseline.normalMspt() < 45.0,
                "30 minutes of lag must not become the new normal, got " + baseline.normalMspt());
    }

    @Test
    void unestablishedBaselineReportsNeutralRatio() {
        Baseline baseline = new Baseline();
        assertEquals(1.0, baseline.relativeToNormal(50.0), 0.001,
                "before a baseline exists, detectors must fall back to absolute thresholds");
    }

    @Test
    void ignoresNonsenseSamples() {
        Baseline baseline = observedAt(20.0, 900);
        double before = baseline.normalMspt();
        baseline.observe(Double.NaN);
        baseline.observe(-5.0);
        assertEquals(before, baseline.normalMspt(), 0.001);
    }
}
