package com.lagradar;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import org.junit.jupiter.api.Test;

class LagRadarTest {

    @Test
    void displayNameHasSpaceAndIdDoesNot() {
        assertEquals("Lag Radar", LagRadar.NAME);
        assertEquals("lagradar", LagRadar.ID);
    }

    @Test
    void technicalIdentifiersContainNoSpaces() {
        // Minecraft rejects plugin names and mod ids containing whitespace, so a
        // well-meaning rename of NAME must never leak into these.
        assertFalse(LagRadar.ID.contains(" "));
        assertFalse(LagRadar.PLUGIN_NAME.contains(" "));
    }

    @Test
    void advertisesOnlyTheTestedMinecraftVersion() {
        assertEquals("26.2", LagRadar.SUPPORTED_MINECRAFT);
    }
}
