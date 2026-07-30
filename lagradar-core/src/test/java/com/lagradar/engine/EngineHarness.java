package com.lagradar.engine;

import com.lagradar.alert.AlertMessage;
import com.lagradar.census.EntityCategory;
import com.lagradar.config.LagRadarConfig;
import com.lagradar.fake.FakeClock;
import com.lagradar.fake.FakePlatformBridge;
import com.lagradar.fake.FakeWorld;
import java.nio.file.Path;
import java.util.List;

/**
 * Drives a real {@link DiagnosticsEngine} over a fake server on controllable time.
 *
 * <p>Everything below the platform boundary is the genuine production code path:
 * real statistics, real detectors, real scoring, real incidents, real alerts. Only
 * the server is simulated. That is what makes the scenario tests meaningful rather
 * than a restatement of the implementation.
 */
final class EngineHarness {

    private final FakeClock clock = new FakeClock(1_000_000L);
    private final FakePlatformBridge bridge;
    private final DiagnosticsEngine engine;

    /** Milliseconds of simulated tick time currently being produced. */
    private double currentMspt = 20.0;

    private EngineHarness(LagRadarConfig config, Path dataDir, List<FakeWorld> worlds) {
        this.bridge = new FakePlatformBridge(clock, dataDir);
        worlds.forEach(bridge::addWorld);
        this.engine = new DiagnosticsEngine(bridge, config,
                clock.millisSupplier(), clock.nanosSupplier());
        this.engine.start();
    }

    static EngineHarness create(Path dataDir) {
        return create(LagRadarConfig.defaults(), dataDir,
                List.of(new FakeWorld("world", "overworld")));
    }

    static EngineHarness create(LagRadarConfig config, Path dataDir, List<FakeWorld> worlds) {
        return new EngineHarness(config, dataDir, worlds);
    }

    DiagnosticsEngine engine() {
        return engine;
    }

    FakePlatformBridge bridge() {
        return bridge;
    }

    FakeClock clock() {
        return clock;
    }

    EngineState state() {
        return engine.state();
    }

    void setMspt(double mspt) {
        this.currentMspt = mspt;
    }

    void setHeapFraction(double fraction) {
        bridge.setHeapFraction(fraction);
    }

    void setPlayers(int players) {
        bridge.setPlayers(players);
    }

    /** Sets the item count in a chunk, simulating a cluster appearing or growing. */
    void setItems(String world, int chunkX, int chunkZ, int count) {
        bridge.world(world).setEntities(chunkX, chunkZ, EntityCategory.ITEM, count);
    }

    /**
     * Runs {@code seconds} of simulated server time at the current tick cost.
     *
     * @param gcFractionPerSecond fraction of each second to accrue as GC time
     */
    void run(int seconds, double gcFractionPerSecond) {
        for (int second = 0; second < seconds; second++) {
            for (int tick = 0; tick < 20; tick++) {
                engine.onTickStart();
                clock.advanceNanos((long) (currentMspt * 1_000_000.0));
                engine.onTickEnd();
            }
            // Advance to the next whole second of wall time.
            long remainder = 1000L - (long) (currentMspt * 20.0);
            if (remainder > 0L) {
                clock.advanceMillis(remainder);
            }
            bridge.accrueGc(1L, (long) (1000 * gcFractionPerSecond));
            engine.onSecond();
        }
    }

    void run(int seconds) {
        run(seconds, 0.005);
    }

    /** Ramps tick cost linearly, for simulating a gradual slowdown. */
    void ramp(double toMspt, int seconds) {
        double from = currentMspt;
        for (int second = 0; second < seconds; second++) {
            currentMspt = from + (toMspt - from) * (second + 1) / seconds;
            run(1);
        }
    }

    /** Produces one tick far above the spike threshold. */
    void spike(double millis) {
        for (int tick = 0; tick < 19; tick++) {
            engine.onTickStart();
            clock.advanceNanos((long) (currentMspt * 1_000_000.0));
            engine.onTickEnd();
        }
        engine.onTickStart();
        clock.advanceNanos((long) (millis * 1_000_000.0));
        engine.onTickEnd();
        clock.advanceMillis(Math.max(1L, 1000L - (long) millis - (long) (currentMspt * 19)));
        engine.onSecond();
    }

    List<AlertMessage> alerts() {
        return bridge.dispatchedAlerts();
    }

    int alertsSent() {
        return bridge.dispatchedAlerts().size();
    }

    String lastAlertText() {
        List<AlertMessage> alerts = bridge.dispatchedAlerts();
        return alerts.isEmpty() ? "" : alerts.get(alerts.size() - 1).plainSummary();
    }

    String allAlertText() {
        StringBuilder sb = new StringBuilder();
        bridge.dispatchedAlerts().forEach(alert -> sb.append(alert.plainSummary()).append('\n'));
        return sb.toString();
    }
}
