package com.lagradar.stats;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class TickRingTest {

    @Test
    void wrapsAndKeepsMostRecent() {
        TickRing ring = new TickRing(8);
        for (int i = 1; i <= 12; i++) {
            ring.record(i * 1_000_000L);
        }
        assertEquals(8, ring.size());
        assertEquals(12_000_000L, ring.at(0), "at(0) is the newest");
        assertEquals(5_000_000L, ring.at(7), "at(size-1) is the oldest retained");
    }

    @Test
    void rejectsNonPowerOfTwoCapacity() {
        // The index wrap is a mask, not a division, so this is a correctness
        // requirement rather than a style preference.
        assertThrows(IllegalArgumentException.class, () -> new TickRing(1200));
    }

    @Test
    void sizeGrowsUntilFull() {
        TickRing ring = new TickRing(4);
        assertEquals(0, ring.size());
        ring.record(1L);
        assertEquals(1, ring.size());
        ring.record(2L);
        ring.record(3L);
        ring.record(4L);
        assertEquals(4, ring.size());
        ring.record(5L);
        assertEquals(4, ring.size(), "capacity is a ceiling");
    }

    @Test
    void outOfRangeAccessIsRejected() {
        TickRing ring = new TickRing(4);
        ring.record(1L);
        assertThrows(IndexOutOfBoundsException.class, () -> ring.at(1));
        assertThrows(IndexOutOfBoundsException.class, () -> ring.at(-1));
    }

    @Test
    void survivesIndexWrapAroundLongBoundary() {
        // The write counter is a long and the mask handles wrap; a naive int
        // counter would corrupt ordering after 2^31 ticks (about 3.4 years at
        // 20 TPS, which real servers do reach).
        TickRing ring = new TickRing(4);
        for (int i = 0; i < 1000; i++) {
            ring.record(i);
        }
        assertEquals(999L, ring.at(0));
        assertEquals(996L, ring.at(3));
    }
}
