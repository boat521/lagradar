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
| Loaders | `paper` |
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

  Server is LAGGING   started 2m 51s ago

  Tick time   73ms
  TPS         13.7
  Worst tick  388ms   in the last minute
  Memory      34%   GC 1%

  Suspicious
   1. 2,940 items at x24 z8  moderate evidence
    -> 2,940 items, 479 villagers, more across 35 chunks  [observed]
    -> Far busier than a normal chunk here  [observed]
    -> Appeared just before the slowdown  [correlated]
    -> Villagers are the most expensive mob to tick  [pattern]

  Loaded
   Items         2,940
   Villagers       479
   Hoppers          11

  observed        measured. reliable.
  correlated      same time. not proof.
  pattern         usually expensive.
```

Coordinates are block coordinates — click to inspect, or teleport straight there.

### Why the labels matter

Most tools show you entity counts and let you assume the biggest number is the culprit.
That assumption is wrong often enough to waste a lot of evenings.

Lag Radar labels every claim with what it establishes:

- **observed** — directly measured. Reliable.
- **correlated** — happened at the same time. Suggestive, not proof.
- **pattern** — general knowledge about what tends to be expensive, not a measurement
  of your server.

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

- **Paper 26.2**
- **Java 25** (which Minecraft 26.2 already requires)

Lag Radar **refuses to start** on other Minecraft versions. That's deliberate: it reports
conclusions you'd act on, and on an untested version the failure mode isn't a crash, it's
confidently wrong diagnostics.

**Fabric is planned for 1.1.0.** It's not here yet because Fabric's build tooling doesn't
support Minecraft 26.x — Minecraft now ships unobfuscated and Fabric's replacement for Loom
is unpublished, so a Fabric build couldn't be runtime-tested. Rather than ship something
unverified, it waits.

### Install

Drop the jar in `plugins/`, restart. There is nothing you need to configure.
