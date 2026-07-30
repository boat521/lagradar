package com.lagradar.fake;

import java.time.Duration;
import java.util.function.LongSupplier;

/**
 * Controllable time.
 *
 * <p>Core takes its clocks as {@link LongSupplier}s precisely so tests can drive them.
 * Nothing in core calls {@code System.currentTimeMillis()} or {@code System.nanoTime()}
 * directly; if it did, every detector test would be timing-dependent and flaky.
 */
public final class FakeClock {

    private long millis;
    private long nanos;

    public FakeClock() {
        this(0L);
    }

    public FakeClock(long startMillis) {
        this.millis = startMillis;
        this.nanos = startMillis * 1_000_000L;
    }

    public LongSupplier millisSupplier() {
        return this::millis;
    }

    public LongSupplier nanosSupplier() {
        return this::nanos;
    }

    public long millis() {
        return millis;
    }

    public long nanos() {
        return nanos;
    }

    public void advance(Duration duration) {
        advanceMillis(duration.toMillis());
    }

    public void advanceSeconds(long seconds) {
        advanceMillis(seconds * 1000L);
    }

    public void advanceMillis(long deltaMillis) {
        millis += deltaMillis;
        nanos += deltaMillis * 1_000_000L;
    }

    /** Advances only the nanosecond clock, for simulating sub-millisecond work costs. */
    public void advanceNanos(long deltaNanos) {
        nanos += deltaNanos;
        millis = nanos / 1_000_000L;
    }
}
