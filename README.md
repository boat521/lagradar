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
[Lag Radar] SEVERE - performance degraded 2m 10s ago
  MSPT 78.4ms  |  TPS 14.2  |  peak 130ms
  Most suspicious: Area near -408, 1176 in world
    -> This area grew 4.7x shortly before performance degraded  [correlated]
  Investigate: /lagradar hotspots
```

You follow it up:

```
-- Lag Radar | Hotspots --------------------
  1. Area near 24, -8 in world  (moderate evidence)
    -> 3,000 items, 450 villagers, 39 containers, 58 other blocks across 30 chunks  [observed]
    -> Far more loaded than a typical chunk on this server  [observed]
    -> Villagers are among the most expensive entities to tick, because of brain and
       workstation processing  [known pattern]
    -> Large numbers of dropped items are a common source of tick cost, especially when
       they cannot stack together  [known pattern]
```

And check the health of the server at a glance:

```
-- Lag Radar | Status ----------------------
  Warning - performance is degraded for 58s
  TPS 20.0   MSPT 35.7ms   p95 46.6ms
  Last minute  ▁▁▂▂▃▃▄▄▅▅▆▆▇▇██▇▆▅▄▃▂▁▁▂▃▄▅▆
  Memory ████······ 35%   GC 0%   Players 12
  Entities 3,484   Block entities 129   Chunks 121
  Most suspicious  Area near 24, -8 in world
  Lag Radar 1.0.0 | own cost 0.033ms/tick | uptime 2m 23s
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
| `known pattern` | General knowledge about what tends to be expensive. Not a measurement of *your* server. | "Hoppers poll for items every tick whether or not anything is moving" |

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
which `/lagradar status` shows you continuously so you can audit the claim rather than
trust it. Method and caveats: [docs/COMPATIBILITY.md](docs/COMPATIBILITY.md).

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

`/lagradar`, or `/lr`, or `/radar`.

| Command | What it answers |
|---|---|
| `status` | Is my server all right? |
| `perf [1m\|5m\|15m]` | How bad is the tick time, including percentiles |
| `hotspots [world] [limit]` | Which areas are suspicious, and why |
| `entities [world]` | What is loaded, by category and estimated cost |
| `worlds` | Which dimension carries the load |
| `incidents [id]` | Has this happened before, and what changed |
| `inspect here \| <world> <x> <z>` | Everything in one chunk, by exact type |
| `report` | Write a shareable diagnostic report |
| `reload` | Re-read config without restarting |

Full reference with real output: [docs/COMMANDS.md](docs/COMMANDS.md)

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
