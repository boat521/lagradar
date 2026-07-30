# Modrinth project description

Paste the section below into the Modrinth project body.

**Project settings**

| Field | Value |
|---|---|
| Name | `Lag Radar` |
| Slug | `lagradar` |
| Summary | `Find what's causing the lag. Server performance diagnostics that show you where, when, and why.` |
| Categories | `utility`, `optimization`, `management` |
| Environment | Server: required · Client: unsupported |
| Loaders | `paper`, `fabric` |
| Game versions | `26.2` |
| Licence | `Apache-2.0` |
| Source | `https://github.com/boat521/lagradar` |
| Issues | `https://github.com/boat521/lagradar/issues` |

---

## Your server is lagging. Lag Radar helps you find out why.

Lag Radar watches your server, notices when performance degrades, works out **where** and
**when** it started, and tells you which areas are worth investigating — along with how
much the evidence actually supports.

It is **observational only**. It never kills entities, unloads chunks, or changes your
world. It reports; you decide.

### An alert that actually tells you something

Not "server lag detected":

```
[Lag Radar] LAGGING - performance worsened 30s ago
  MSPT 70ms  |  TPS 14.4  |  peak 389ms
  Most suspicious: 2,940 items at x24 z-8
    -> This area appeared shortly before performance degraded  [correlated]
  Investigate: /lr where
```

### Then you investigate

```
-- Lag Radar | Info ------------------------

  Server is LAGGING   started 3m 20s ago

  Tick time   253ms
  TPS         3.9
  Worst tick  363ms   in the last minute
  Memory      10%   GC 1%

  Suspicious
   1. 2,520 villagers at x8 z8  moderate evidence
    -> 2,520 villagers, 46 containers across 36 chunks  Observed
    -> About 12x the load of a normal chunk here  Observed
    -> Villagers are the most expensive mob to tick  Pattern

  Loaded
   Villagers     2,520
   Hoppers           7
   Spawners         10

  Observed     Measured directly
  Correlated   Same timing, not proof
  Pattern      Usually expensive
```

Coordinates are block coordinates — click to inspect, or teleport straight there.

### Why the labels matter

Most tools show you entity counts and let you assume the biggest number is the culprit.
That assumption is wrong often enough to waste a lot of evenings.

Lag Radar labels every claim with what it establishes:

- **Observed** — directly measured. Reliable.
- **Correlated** — happened at the same time. Suggestive, not proof.
- **Pattern** — general knowledge about what tends to be expensive, not a measurement of
  your server.

And it takes that seriously:

- **A farm that hasn't changed is not accused.** Growth is weighted heavily, because a
  build that has stood for months is rarely why things changed ten minutes ago.
- **Memory pressure competes with locations.** If your heap is thrashing, Lag Radar says
  so instead of sending you to demolish an innocent mob farm.
- **"I don't know" is a real answer.** When nothing clears the evidence bar, Lag Radar says
  the world looks unremarkable and points you at a code profiler.

### What it monitors

TPS · tick time · worst tick · memory and GC · entities and block entities by category ·
per-dimension load.

### What it detects

Sustained high tick time · TPS degradation · tick spikes · **spike storms** (a cluster of
stutters while the average looks fine — the case most tools miss) · sudden baseline changes
· memory pressure · recurring problems on a schedule.

Every detector uses hysteresis and a minimum duration, so a value hovering near a threshold
produces one alert rather than dozens.

### Thresholds that fit your server

Lag Radar learns your server's **own normal** tick time and scales against it. A busy
network isn't permanently alarmed; a quiet survival world still catches real regressions.
One set of defaults, no tuning required.

### Extremely low overhead, and you can check

Tick recording is allocation-free. The entity census is a **resumable cursor with a hard
per-tick time budget** — it spreads work across ticks rather than exceeding the budget, so
per-tick cost is capped by configuration, not by world size. A 20,000-chunk world costs the
same per tick as a 100-chunk one.

Measured on Paper 26.2 under identical load, the overhead was **smaller than the
measurement's own run-to-run variance**. Internal instrumentation reports 0.033 ms/tick,
included in every `/lr report`, so you can check it rather than trust it.

### No telemetry. At all.

**Lag Radar makes no outbound network connections.** No usage analytics, no update checks.
The only network feature is an optional Discord webhook that does nothing until you paste
in a URL.

For a tool you're trusting with your server's internals, that seemed worth more than
download statistics.

### Commands

`/lagradar` · `/lr` · `/radar`

Five commands: `info` · `here` · `history` · `report` · `reload`

Four permission nodes, all defaulting to operator.

### Works alongside Spark

They answer different questions, and Paper bundles Spark already.

- **Spark** tells you which **code** is spending time.
- **Lag Radar** tells you where in your **world** the load is, when it changed, and what
  correlates with it.

If Lag Radar finds no clear contributor, that's a genuine signal to reach for Spark — and
it tells you so.

### Requirements

- **Paper 26.2** or **Fabric** (Loader 0.19.3+ with Fabric API)
- **Java 25** (which Minecraft 26.2 already requires)

Both platforms have been built and runtime-tested on real 26.2 servers.

Lag Radar **refuses to start** on other Minecraft versions. That's deliberate: it reports
conclusions you'd act on, and on an untested version the failure mode isn't a crash, it's
confidently wrong diagnostics.

### Install

Paper: drop the jar in `plugins/`. Fabric: drop it in `mods/` alongside Fabric API.
Restart. There is nothing you need to configure.
