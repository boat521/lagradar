package com.lagradar.detect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Hysteresis is the single anti-noise primitive every detector composes, so the
 * no-flapping guarantee is proven once here rather than re-argued seven times.
 */
class HysteresisTest {

    private static Hysteresis standard() {
        return new Hysteresis(45.0, 35.0, 15_000L);
    }

    @Test
    void requiresSustainedExceedanceBeforeActivating() {
        Hysteresis h = standard();
        assertFalse(h.update(50.0, 0L), "over the enter threshold but not yet sustained");
        assertFalse(h.update(50.0, 10_000L));
        assertTrue(h.update(50.0, 15_000L), "15s sustained, now active");
    }

    @Test
    void onsetIsFirstCrossingNotTheMomentWeBecameConfident() {
        // The admin asked when the server changed, not when Lag Radar made up its
        // mind. Incident start times depend on this distinction being right.
        Hysteresis h = standard();
        h.update(50.0, 1_000L);
        h.update(50.0, 20_000L);

        assertTrue(h.isActive());
        assertEquals(1_000L, h.activeSinceMillis());
    }

    @Test
    void staysActiveBetweenExitAndEnterThresholds() {
        Hysteresis h = standard();
        h.update(50.0, 0L);
        assertTrue(h.update(50.0, 15_000L));
        assertTrue(h.update(40.0, 20_000L), "40 is below enter but above exit, so it holds");
        assertFalse(h.update(30.0, 25_000L), "below exit clears it");
    }

    @Test
    void oscillationAroundTheEnterThresholdProducesOneActivationNotDozens() {
        // The band, not the enter line, is what arms and disarms. A value dithering
        // across the enter threshold stays armed, so it activates once and stays
        // there rather than firing on every upward crossing.
        Hysteresis h = standard();
        int activations = 0;
        boolean previouslyActive = false;

        for (int i = 0; i < 200; i++) {
            boolean active = h.update(i % 2 == 0 ? 46.0 : 44.0, i * 1000L);
            if (active && !previouslyActive) {
                activations++;
            }
            previouslyActive = active;
        }

        assertEquals(1, activations);
    }

    @Test
    void recoveringBelowExitBeforeTheDurationElapsesRestartsTheTimer() {
        Hysteresis h = standard();
        h.update(50.0, 0L);
        h.update(30.0, 5_000L);
        assertFalse(h.isActive(), "dropped below exit, so it disarmed");

        assertFalse(h.update(50.0, 12_000L), "re-armed at 12s, nothing sustained yet");
        assertFalse(h.update(50.0, 20_000L), "only 8s sustained");
        assertTrue(h.update(50.0, 27_000L), "15s after re-arming");
        assertEquals(12_000L, h.activeSinceMillis(), "onset is the second crossing");
    }

    @Test
    void aBriefDipAboveExitDoesNotRestartTheTimer() {
        // A one-second recovery in the middle of a rough patch is not a recovery.
        Hysteresis h = standard();
        h.update(50.0, 0L);
        h.update(38.0, 5_000L);
        assertTrue(h.update(50.0, 15_000L), "stayed armed through the dip");
        assertEquals(0L, h.activeSinceMillis());
    }

    @Test
    void zeroDurationActivatesImmediately() {
        Hysteresis h = new Hysteresis(45.0, 35.0, 0L);
        assertTrue(h.update(50.0, 0L));
    }

    @Test
    void resetClearsEverything() {
        Hysteresis h = standard();
        h.update(50.0, 0L);
        h.update(50.0, 20_000L);
        assertTrue(h.isActive());

        h.reset();
        assertFalse(h.isActive());
        assertFalse(h.update(50.0, 21_000L), "must sustain again from scratch");
    }

    @Test
    void rejectsAnInvertedBand() {
        // An exit above enter would arm and disarm on the same value forever.
        // Config clamps this, but the primitive refuses it outright as a backstop.
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> new Hysteresis(35.0, 45.0, 1000L));
    }

    @Test
    void ignoresNonFiniteValues() {
        Hysteresis h = standard();
        h.update(50.0, 0L);
        assertFalse(h.update(Double.NaN, 20_000L), "a NaN sample must not activate anything");
        assertTrue(h.update(50.0, 20_000L), "and must not have disturbed the armed state");
    }
}
