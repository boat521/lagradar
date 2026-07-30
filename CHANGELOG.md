# Changelog

All notable changes to Lag Radar are documented here.

The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this
project uses [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [1.0.0] — 2026-07-30

First release. **Paper 26.2 and Fabric 26.2**, both built and runtime-tested on real
servers.

### Commands

Five, plus `reload`. `/lagradar`, `/lr`, or `/radar`.

| Command | Answers |
|---|---|
| `/lr` | Is anything wrong? |
| `/lr info` | Tell me everything |
| `/lr here` | What is in this spot? |
| `/lr history` | Has this happened before? |
| `/lr report` | Give me something to share |
| `/lr reload` | Re-read the config |

Four permission nodes, all defaulting to operator.

### How it reports

Three states only — **Healthy**, **Slow**, **Lagging** — derived from measured impact
rather than from a ratio against a learned baseline. It is not possible for Lag Radar to
report a problem on a server delivering full tick rate inside its tick budget.

Every claim carries what it establishes:

- **Observed** — measured directly. Reliable.
- **Correlated** — happened at the same time. Suggestive, not proof.
- **Pattern** — generally expensive. Not a measurement of your server.

Consequences of taking that seriously: a farm that has not changed is not accused; memory
pressure competes with locations on equal footing, so GC thrashing is not blamed on a mob
farm; and when nothing clears the evidence bar Lag Radar says so and points at a code
profiler rather than nominating whichever number was largest. Confidence is capped below
certainty, because correlation is never proof.

### What it monitors and detects

TPS, tick time, worst tick, percentiles, memory and GC, players, loaded chunks, entities
and block entities by category, per-dimension load, with fifteen minutes of history.

Seven detectors: sustained high tick time, TPS degradation, tick spikes, spike storms,
sudden baseline changes, memory pressure, and recurring problems. Every one uses hysteresis
with a minimum duration, so a value hovering near a threshold produces one alert rather
than dozens. Spike storms are counted from badly overrun ticks directly, because six bad
ticks among twelve hundred do not move a percentile — yet players feel them.

### Incidents, alerts and reports

Incidents record onset, duration, peak, conditions at the time, and what was suspicious
*while it was happening*. A brief recovery inside a rough patch stays one incident. History
is bounded and written atomically; a corrupt file degrades to empty rather than blocking
startup.

Alerts state magnitude, onset, the top suspect and a next step. A **place** is named only
when timing links it to the slowdown, and a distant runner-up is dropped rather than listed
as though it were comparable.

Reports write Markdown and JSON with player names, IP addresses and file paths stripped by
default, plus an explicit "What this does not prove" section.

### Performance

Tick recording is allocation-free. The entity census is a resumable cursor with a hard
per-tick budget, so per-tick cost is capped by configuration rather than by world size — a
20,000-chunk world costs the same per tick as a 100-chunk one.

Measured overhead on Paper was below the run-to-run variance of an A/B comparison on
identical load; internal instrumentation reports 0.033 ms/tick, included in every report.

### Privacy

**No outbound network connections.** No usage analytics, no update checking, no telemetry.
The optional Discord webhook is the only network feature and does nothing until an
administrator supplies a URL.

### Notes for Fabric developers

Minecraft 26.x ships unobfuscated and publishes no mappings, so a Loom build must **omit
the `mappings(...)` declaration entirely** — declaring one makes setup fail. The plugin id
is `net.fabricmc.fabric-loom` on the `1.17-SNAPSHOT` line. Loaded chunks can no longer be
enumerated, and integer operator levels are replaced by a permission set. See
[docs/COMPATIBILITY.md](docs/COMPATIBILITY.md#fabric).

### Not included

- **NeoForge.** The platform SPI was designed with a third platform in mind, so this is an
  adapter rather than a rewrite whenever it happens.
- **Folia.** Untested. Region threading changes what "tick time" means, and that deserves
  thought before being claimed.

[1.0.0]: https://github.com/boat521/lagradar/releases/tag/v1.0.0
