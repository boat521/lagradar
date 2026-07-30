# Commands

Five commands, plus `reload`. Type them as `/lagradar`, `/lr`, or `/radar`.

There is no `help` screen — with five commands, `/lr` lists the rest at the bottom.

All output below is **real**, captured from a Paper 26.2 server. It is shown in the ASCII
form Lag Radar falls back to on consoles that cannot render block characters; in game you
get proper sparklines and box drawing.

| Command | Question it answers | Permission |
|---|---|---|
| `/lr` | Is anything wrong? | `lagradar.use` |
| `/lr info` | Tell me everything | `lagradar.use` |
| `/lr here` | What's in this spot? | `lagradar.use` |
| `/lr history` | Has this happened before? | `lagradar.use` |
| `/lr report` | Give me something to share | `lagradar.report` |
| `/lr reload` | Re-read the config | `lagradar.admin` |

---

## `/lr`

The answer. Verdict, two numbers, one likely cause.

```
-- Lag Radar ------------------------

  Server is LAGGING   started 2m 48s ago

  Tick time  73ms
  TPS        13.7

  Likely cause
    2,940 items at x24 z8
    It appeared just before things slowed down.

  /lr info     everything, with evidence
  /lr here     what is in this chunk
  /lr history  past lag
  /lr report   a file you can share
```

**`Server is`** has exactly three values:

| | Means |
|---|---|
| `HEALTHY` | Nothing needs attention |
| `SLOW` | Ticks are running long, but tick rate is holding |
| `LAGGING` | Tick rate is actually dropping — players can feel this |

It's tied to measured impact, so it **cannot** say `LAGGING` while TPS is 20. An earlier
build could, and that's the worst kind of wrong.

**`Likely cause`** shows one suspect, only while something is wrong, and only when the
evidence supports naming it. On a healthy server the whole cause section is absent.

Coordinates are **block** coordinates — teleport straight to them.

---

## `/lr info`

Everything. This is the long screen, and the only detail screen — it replaced what used to
be `perf`, `entities`, `worlds`, `hotspots` and `why`.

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

Things worth knowing:

- **`Worst tick`** is here because a server can average a healthy figure while stuttering
  badly several times a minute. The average alone hides that completely.
- **`Loaded`** is ordered by estimated **cost**, not by count. 479 villagers matter more
  than 2,940 signs would, and ordering by count buries that.
- **The labels are explained at the bottom**, right where they're used, so there's nothing
  to memorise.
- Each suspicious area is clickable and runs `/lr here` on it.
- When performance is degraded but nothing stands out, it says so and points at a code
  profiler. That's a useful answer, not a failure.

---

## `/lr here`

Exactly what is in one chunk, by type name rather than category — because once you've
narrowed it down you need to know it's zombies specifically, not "hostile mobs".

```
-- Lag Radar | Here ------------------------
  Block coordinates 8, 8   Entities 3,131   Block entities 3

  Entities
    item      2,940
    villager    191

  Block entities
    vault          1
    dispenser      1
    trial_spawner  1
```

Bare `/lr here` uses where you're standing. From console, use
`/lr here <world> <chunkX> <chunkZ>` — the console isn't standing anywhere and says so
rather than failing silently.

This is the one scan that isn't time-budgeted, which is fine because it only runs when you
ask for it.

---

## `/lr history`

Past lag, including anything happening right now.

```
-- Lag Radar | History ---------------------
  #1 IN PROGRESS  Lagging  for 2m 53s  130ms peak

  Click one to see what the server looked like at the time.
```

`/lr history 1` opens one in full: how long it lasted, how bad it got, what the server
looked like when it started, what was detected, and what was suspicious **at the time**.

Conditions are captured when the incident starts, and suspicious areas while it's
happening — analysing a finished incident is close to useless, because whatever caused it
has usually stopped.

---

## `/lr report`

Writes a shareable report to `plugins/LagRadar/reports/` as Markdown (for Discord, GitHub,
your host) and JSON (for tooling).

```
[Lag Radar] Writing report...
[Lag Radar] Report written to plugins/LagRadar/reports/lagradar-20260730-034627.md
```

Contains platform and JVM detail, installed plugins, performance across all windows, memory
and GC, per-world breakdown, ranked contributors with evidence, recent incidents, Lag
Radar's own overhead, and an explicit **"What this does not prove"** section.

Player names, IP addresses and home paths are **stripped by default**, since these are
meant to be pasted somewhere public. Version strings, JVM flags, world names and counts are
kept — without them the report is useless.

Writing happens off the server thread, and the snapshot is taken the moment you ask.

---

## `/lr reload`

Re-reads `config.yml`.

```
[Lag Radar] Config reloaded. History was kept.
```

Thresholds and detectors are rebuilt. Statistics, the learned baseline and incident history
are **preserved** — correcting a typo shouldn't cost you fifteen minutes of measurements.

---

## What happened to the old commands

There were twelve. They're gone, and nothing was lost:

| Old | Now |
|---|---|
| `status` | Just `/lr` |
| `perf` `entities` `worlds` `hotspots` `where` `why` | All folded into `/lr info` |
| `inspect` | `/lr here` |
| `incidents` | `/lr history` |
| `help` | `/lr` lists the commands at the bottom |
