# Lag Radar

**Your server is lagging. Lag Radar helps you find out why.**

Lag Radar is a server-side performance diagnostics tool for Minecraft. It watches your
server, notices when performance degrades, works out *where* and *when* it started, and
tells you which areas are worth investigating — along with how much confidence the
evidence actually supports.

It is **observational only**. It never kills entities, unloads chunks, alters gameplay,
or changes your world. It reports; you decide.

---

## What it looks like

An alert arrives when something is genuinely wrong. Not "server lag detected" — an
explanation:

```
[Lag Radar] LAGGING - performance worsened 30s ago
  MSPT 70ms  |  TPS 14.4  |  peak 389ms
  Most suspicious: 2,940 items at x24 z-8
    -> This area appeared shortly before performance degraded  [correlated]
  Investigate: /lr where
```

You follow it up:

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

And check the health of the server at a glance:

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

*(All output above is real, captured from a Paper 26.2 test server.)*

---

## Why the evidence labels matter

Most tools show you a list of entity counts and leave you to conclude that the biggest
number is the culprit. That conclusion is wrong often enough to waste a lot of evenings.

Lag Radar labels every single claim with what it actually establishes:

| Label | Means | Example |
|---|---|---|
| `observed` | Directly measured. Reliable. | "3,000 items across 30 chunks" |
| `correlated` | Happened at the same time as the slowdown. Suggestive, not proof. | "This area grew 4.7x shortly before performance degraded" |
| `pattern` | General knowledge about what tends to be expensive. Not a measurement of *your* server. | "Hoppers poll for items every tick whether or not anything is moving" |

Some consequences of taking that seriously:

- **A big farm that hasn't changed is not accused.** Growth is weighted heavily, because
  a build that has stood for months is rarely why things changed ten minutes ago.
- **Memory pressure competes with locations.** If your heap is thrashing, Lag Radar says
  so instead of blaming the nearest mob farm — a mistake that sends you to demolish
  something innocent.
- **"I don't know" is a real answer.** When nothing clears the evidence bar, Lag Radar
  says the world looks unremarkable and points you at a code profiler, rather than
  nominating whichever number happened to be largest.
- **Alerts name a place only when timing links it.** A screen you chose to open can
  afford nuance; an alert interrupting you cannot.

---

## Features

**Performance monitoring** — TPS, MSPT, p95/p99 percentiles, tick spikes, memory, GC
time, loaded chunks, entities, block entities, per-dimension load. Current values plus
15 minutes of history rendered as inline sparklines.

**Three states, not five** — Healthy, Slow, Lagging, tied to whether TPS is actually
dropping and ticks are actually over budget. It cannot report Lagging on a server
delivering 20 TPS.

**Lag detection** — sustained high tick time, TPS degradation, tick spikes, spike
*storms* (a cluster of stutters while the average looks fine — something most tools
miss), sudden step changes in baseline, memory pressure, and recurring problems on a
schedule.

**Hotspot detection** — ranked suspicious areas with graded reasons. Adjacent busy
chunks merge into one *area*, so a farm reads as one place instead of nine rows.

**Incident history** — when lag happens, Lag Radar records when it started, how long it
lasted, how bad it got, the server conditions at the time, and what looked suspicious
*while it was happening*.

**Reports** — `/lagradar report` writes a shareable Markdown and JSON report for
Discord, GitHub issues, or your host. Player names, IPs and file paths are stripped by
default.

**Thresholds that learn your server** — Lag Radar learns your server's own normal tick
time and scales against it, so a busy network isn't permanently alarmed and a quiet
survival world still catches real regressions.

---

## Overhead

Lag Radar must never become a source of the lag it exists to diagnose. Two things
enforce that rather than merely hoping for it:

- Tick recording is allocation-free — two `nanoTime` calls and one array write.
- The entity census is a **resumable cursor with a hard per-tick time budget**
  (1.5 ms by default). It spreads work across many ticks rather than exceeding the
  budget, so per-tick cost is capped by *configuration*, not by world size. A
  20,000-chunk world costs the same per tick as a 100-chunk one.

Measured on a Paper 26.2 server under an identical synthetic load, with and without the
plugin installed:

| | Median tick time | Run-to-run spread |
|---|---|---|
| Without Lag Radar | 4.50 ms | ±0.92 ms |
| With Lag Radar | 3.90 ms | ±0.19 ms |

The difference is smaller than the measurement's own variance, so the overhead could not
be isolated above noise. Lag Radar's internal instrumentation reports **0.033 ms/tick**,
which every `/lr report` includes so you can check the claim rather than trust it. Method and caveats: [docs/COMPATIBILITY.md](docs/COMPATIBILITY.md).

---

## Privacy

**Lag Radar makes no outbound network connections.** No usage analytics, no update
checks, no telemetry of any kind. The only network feature is an optional Discord
webhook, which does nothing until you paste in a URL yourself.

For a tool you are trusting with your server's internals, that seemed worth more than
download statistics.

---

## Install

1. Requires **Paper 26.2** and **Java 25**.
2. Drop `lagradar-paper-1.0.0.jar` into `plugins/`.
3. Start the server. Configuration is written to `plugins/LagRadar/config.yml`.

That's it — there is nothing to configure to get value out of it.

Full guide: [docs/INSTALLATION.md](docs/INSTALLATION.md)

---

## Commands

Five commands. `/lagradar`, `/lr`, or `/radar`.

| Command | What it answers |
|---|---|
| **`/lr`** | Is anything wrong? Verdict, tick time, TPS, and the one likely cause |
| **`/lr info`** | Everything: evidence, suspicious areas, worst tick, memory, what's loaded |
| **`/lr here`** | Exactly what is in this chunk, by type name |
| **`/lr history`** | Past lag. `/lr history 3` opens one in full |
| **`/lr report`** | Writes a file to share, with names and IPs stripped |
| **`/lr reload`** | Re-read the config (admin) |

| `entities [world]` | What is loaded, by category and estimated cost |
| `worlds` | Which dimension carries the load |
| `incidents [id]` | Has this happened before, and what changed |
| `inspect here \| <world> <x> <z>` | Everything in one chunk, by exact type |
| `report` | Write a shareable diagnostic report |
| `reload` | Re-read config without restarting |

Full reference: [docs/COMMANDS.md](docs/COMMANDS.md)

---

## Documentation

- [Installation](docs/INSTALLATION.md)
- [Configuration](docs/CONFIGURATION.md) — every setting, its default, and what changing it costs
- [Commands](docs/COMMANDS.md)
- [Permissions](docs/PERMISSIONS.md)
- [Compatibility](docs/COMPATIBILITY.md) — supported versions and the testing policy
- [Changelog](CHANGELOG.md)

---

## Supported versions

**Minecraft 26.2 on Paper.** That is the only combination this release has been built and
runtime-tested against, and Lag Radar **refuses to start** on anything else.

That is deliberate. Lag Radar reads server internals and reports conclusions you would
act on. On an untested version the failure mode isn't a crash — it's *confidently wrong
diagnostics*, which is worse than none. A new Minecraft version means a new Lag Radar
release that has actually been tested.

**Fabric is planned for 1.1.0.** It is not in this release because Fabric's build
tooling does not yet support the 26.x line — Minecraft now ships unobfuscated, and
Fabric's replacement for Loom is still unpublished, so a Fabric build could not be
runtime-tested. Rather than ship something unverified, it waits.
[Full detail and evidence.](docs/COMPATIBILITY.md#fabric)

---

## Lag Radar and Spark

They answer different questions and work well together. Paper bundles Spark already.

- **Spark** tells you *which code* is spending time. It is a JVM profiler.
- **Lag Radar** tells you *where in your world* the load is, when it changed, and what
  correlates with it.

If Lag Radar reports no clear contributor, that is a genuine signal to reach for Spark —
and it says so.

---

## Licence

Apache License 2.0. See [LICENSE](LICENSE) and [NOTICE](NOTICE).
