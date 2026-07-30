# Commands

Root command: `/lagradar`. Aliases: `/lr` and `/radar`.

All output below is **real**, captured from a Paper 26.2 test server. It is shown in the
ASCII form Lag Radar falls back to on consoles that cannot render block characters; in
game, and on any UTF-8 terminal, you get proper sparklines and box drawing.

---

## `/lagradar status`

The one-screen answer to "is my server all right". Also what a bare `/lagradar` shows.

**Permission:** `lagradar.use`

```
-- Lag Radar ------------------------

  Server is LAGGING   started 2m 46s ago

  Tick time  70ms
  TPS        14.4

  Likely cause
    2,940 items at x24 z-8
    It appeared just before things slowed down.

  /lr where  the exact spot
  /lr why    how sure, and why
  Lag Radar 1.0.0 costs 0.05ms per tick
```

Reading it:

- **`Server is`** has three possible values and no others: `HEALTHY`, `SLOW` (ticks running
  long but tick rate holding), `LAGGING` (tick rate actually dropping). It is tied to
  measured impact, so it cannot say `LAGGING` while TPS is 20.
- **`Likely cause`** shows one suspect, not a list, and only while something is actually
  wrong. Everything else is on `/lr why`.
- **`normal`** appears once Lag Radar has learned your server's baseline *and* that
  baseline is high enough to mean anything.
- **`costs Xms per tick`** is Lag Radar's own measured overhead, so you can check the
  low-overhead claim rather than trust it.

Deliberately short. Percentiles, memory, GC, entity totals and history moved to
`/lr perf` and `/lr why` — an earlier version showed all of it at once and was unreadable.

---

## `/lagradar perf [1m|5m|15m]`

Tick timing in detail.

**Permission:** `lagradar.use`

```
-- Lag Radar | Performance -----------------
Window   TPS    Mean     p95     p99   Worst
1m      20.0  37.9ms  65.8ms  79.9ms    95ms
5m      20.0  36.3ms  80.0ms  98.9ms  2551ms
15m     20.0  36.3ms  80.0ms  98.9ms  2551ms

  Last minute  .....____________.____...,#***
  A tick has 50ms of budget. Below that the server keeps full TPS.
```

The `Worst` column catches one-off events — that 2551 ms tick was world generation during
startup. A single spike like that is recorded but never alerted on, because occasional
spikes are normal and a tool that cries wolf about them gets muted.

---

## `/lagradar where` (also `hotspots`)

Ranked suspicious areas, with graded evidence. **This is the command the product is built
around.**

**Permission:** `lagradar.hotspots`

```
-- Lag Radar | Where -----------------------

  1. 2,940 items at x24 z-8
     appeared just before the slowdown

  /lr why   why these, and how sure
```

- Coordinates are **block** coordinates — you can teleport straight to them.
- Adjacent busy chunks are merged into one **area**, so a farm reads as one place rather
  than thirty rows.
- Every area is clickable and runs `inspect` on it.
- On a healthy server this reads `No suspicious areas. The server is running normally.`
- When performance is degraded but nothing stands out, it says so and points you at a
  code profiler — which is a useful answer, not a failure.

Optional `world` filters to one dimension; optional `limit` (1–25) changes how many
appear. At most three are ever shown, because a shortlist that isn't short is just a list.

---

## `/lagradar why`

The complete evidence, and how confident Lag Radar is.

**Permission:** `lagradar.hotspots`

```
-- Lag Radar | Why -------------------------

  2,940 items at x24 z-8  (strong evidence)
    -> 2,940 items, 481 villagers, 41 containers across 35 chunks  [observed]
    -> Far more loaded than a typical chunk on this server  [observed]
    -> This area appeared shortly before performance degraded  [correlated]
    -> Villagers are among the most expensive entities to tick  [known pattern]

  What the labels mean
    observed        measured. reliable.
    correlated      happened at the same time. not proof.
    known pattern   generally expensive. not measured here.

  A big number does not prove it is the cause.
```

This is where the evidence labels are explained in place, so nobody has to remember what
they mean.

---

## `/lagradar entities [world]`

What is loaded, by category and estimated tick cost.

**Permission:** `lagradar.hotspots`

```
-- Lag Radar | Entities --------------------
Category        Count  Est. cost
Items           3,000       3000
Passive mobs       19         10
Villagers         450       1125
Other entities     15          3
Hoppers            11         22
Spawners           19         23
Containers         41          2
Other blocks       58          1
  Estimated cost is relative, not milliseconds. It exists to rank categories against
  each other.
```

Note that 450 villagers cost more than 19 passive mobs by a much wider margin than the
counts suggest — that is the point of the cost column. Weights are configurable.

---

## `/lagradar worlds`

Per-dimension load.

**Permission:** `lagradar.use`

```
-- Lag Radar | Worlds ----------------------
World          Chunks  Entities  Block entities  Share
world             121     3,454             129    97%
world_nether        0         0               0     0%
world_the_end       0         0               0     0%
  Share is of estimated tick cost, not raw entity count, so a dimension full of item
  frames ranks lower than one full of villagers.
```

---

## `/lagradar incidents [id]`

Recorded lag. Without an argument, lists recent incidents including any currently in
progress.

**Permission:** `lagradar.incidents`

```
-- Lag Radar | Incidents -------------------
  #1 IN PROGRESS  Warning  for 1m 7s  141ms peak

  Click an incident for the conditions recorded at the time.
```

With an id, shows the full record:

```
-- Lag Radar | Incident #1 -----------------
  Started Jul 29 22:27   Lasted 3m 53s   Peak Severe
  MSPT mean 74.6ms  p95 84.3ms  peak 141ms   TPS low 12.8

  Conditions when it started
    Players: 0
    Loaded chunks: 121
    Entities: 3,484
    Block entities: 129
    Heap used: 35%
    GC time: 0%
    Uptime: 2m 23s

  What was detected
    Tick time stepped up from about 20.5ms to 78.4ms
    Tick time has averaged 78.4ms over the last minute (threshold 45.0ms)
    TPS has averaged 12.8 over the last minute (target 20.0)

  Suspicious at the time
    Area near 24, -8 in world  (moderate evidence)
    -> 3,000 items, 450 villagers across 30 chunks  [observed]
```

Conditions are captured **when the incident starts**, and suspicious areas are recorded
**while it is happening** — analysing a finished incident is close to useless, because
whatever caused it has usually stopped.

---

## `/lagradar inspect here` · `/lagradar inspect <world> <chunkX> <chunkZ>`

Everything in one chunk, by exact type. The only screen that shows type names rather than
categories, because once you have narrowed things down you need to know it is zombies
specifically, not "hostile mobs".

**Permission:** `lagradar.inspect`

```
-- Lag Radar | Inspect [0, 0] in world -----
  Block coordinates 8, 8   Entities 3,152   Block entities 3

  Entities
    item      2,940
    villager    212

  Block entities
    vault          1
    dispenser      1
    trial_spawner  1
```

`here` uses your current position. From console it explains that the console has no
position rather than failing silently.

This is the one unbudgeted scan in Lag Radar — it runs only when you ask, which is why it
has its own permission.

---

## `/lagradar report`

Writes a shareable diagnostic report to `plugins/LagRadar/reports/`, in Markdown (for
Discord, GitHub issues, your host) and JSON (for tooling).

**Permission:** `lagradar.report`

```
[Lag Radar] Writing report...
[Lag Radar] Report written to plugins/LagRadar/reports/lagradar-20260729-222322.md
```

The report contains platform and JVM detail, installed plugins, performance across all
windows, memory and GC, per-world breakdown, ranked contributors with evidence grades,
recent incidents, Lag Radar's own overhead, and an explicit **"What this does not prove"**
section.

Player names, IP addresses and home directory paths are **stripped by default**, because
these reports are meant to be pasted somewhere public. Version strings, JVM flags, world
names and counts are kept, because without them the report is useless. See
`reports.redact` in [CONFIGURATION.md](CONFIGURATION.md).

Writing happens off the server thread. The snapshot is taken the moment you ask, so the
report describes then, not whenever the disk got around to it.

---

## `/lagradar reload`

Re-reads `config.yml` and applies it.

**Permission:** `lagradar.reload`

```
[Lag Radar] Configuration reloaded. Measurement history was kept.
```

Thresholds, detectors and schedules are rebuilt. Statistics, the learned baseline and
incident history are **preserved** — correcting a typo should not cost you fifteen minutes
of measurements.

---

## `/lagradar help`

Lists every command with a one-line description of the question it answers. Each entry is
clickable.

**Permission:** `lagradar.use`
