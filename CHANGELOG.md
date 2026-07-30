# Changelog

All notable changes to Lag Radar are documented here.

The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this
project uses [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [1.0.0] — 2026-07-30

First release. Paper 26.2 only.

### Notes on the output

Lag Radar reports **three** states — Healthy, Slow, Lagging — and they are derived from
measured impact rather than from a ratio against a learned baseline. It is not possible for
it to report a problem on a server delivering full tick rate inside its tick budget.

The status screen is deliberately short: what is wrong, how bad, and the one thing to look
at. Percentiles, memory, GC and entity totals moved to `/lr perf` and `/lr why`. An earlier
build showed everything at once and a real user's reaction was, fairly, that it was
unreadable.

### Fixed before release

Found by running it on a live server rather than by testing:

- Reported a severe problem on a server running at 18ms with a full 20 TPS. Severity is now
  capped by measured impact.
- Learned a baseline of 0.7ms while idle, after which ordinary load looked like a
  seventeen-fold regression. The baseline reference is now floored, and is only displayed
  when it means something.
- Treated world generation as a server fault. A fresh world peaked at 1554ms; that is the
  server doing work that was asked of it. Startup is now given a warm-up period and spikes
  during heavy chunk loading are attributed to chunk loading.
- Recorded an incident peak of 1554ms taken from before the incident began, because the
  peak was read from a window reaching back past the onset.
- Split one villager farm into three separate suspects at adjacent coordinates.
- Ranked "61 other blocks" as a suspect, purely because the server-wide median chunk was
  almost empty. Signs and banners are free to tick.
- Rendered every box character, arrow and sparkline as `?` on a Windows console.
- Never enforced `reports.max-stored`, so generated reports accumulated without limit.

---

## [1.0.0-rc] — 2026-07-29

First release. Paper 26.2 only.

### Added

**Performance monitoring**
- TPS, mean MSPT, p50/p95/p99 percentiles and worst-tick tracking over 1, 5 and 15 minute
  windows.
- Memory, GC time fraction, player count, loaded chunks, entity and block entity counts.
- Fifteen minutes of history, rendered inline as sparklines.
- Per-server baseline learning: Lag Radar learns your server's own normal tick time and
  scales thresholds against it, so one set of defaults suits a small survival world and a
  busy network alike.

**Lag detection**
- Seven detectors: sustained high tick time, TPS degradation, tick spikes, spike storms,
  sudden baseline changes, memory pressure, and recurring problems.
- Every detector uses hysteresis with a minimum duration, so a value hovering around a
  threshold produces one alert rather than dozens.
- Spike storms catch the case most tools miss: a server averaging a healthy 20 ms while
  stuttering badly several times a minute.
- Memory pressure requires both a full heap *and* heavy GC time, so a large heap being
  collected calmly is not mistaken for a problem.

**Hotspot detection**
- Ranked suspicious areas with graded evidence: `observed`, `correlated`, `known pattern`.
- Adjacent busy chunks merge into a single area, so one farm reads as one place.
- Growth is weighted heavily — an area that just appeared is more suspicious than one that
  has stood for months.
- Non-spatial contributors (memory pressure, chunk churn, player influx, world imbalance)
  compete on equal footing with locations, so GC thrashing is not blamed on a mob farm.
- An explicit `UNKNOWN` verdict when nothing clears the evidence bar, which recommends a
  code profiler rather than nominating whichever number was largest.
- Confidence is capped below certainty, because Lag Radar observes correlation and never
  has proof.

**Incident history**
- Automatic recording of onset, duration, peak severity, MSPT and TPS statistics, server
  conditions at onset, and suspicious areas captured *while the incident is happening*.
- A brief recovery inside a rough patch stays one incident rather than several.
- Bounded and atomically persisted; a corrupt history file degrades to empty rather than
  blocking startup.

**Alerts**
- Alerts explain the situation: severity, magnitude, when it started, the top suspect with
  its evidence grade, and a clickable next step.
- A place is named only when timing links it to the slowdown. When nothing supports naming
  anything, the alert says so and prints no coordinates.
- Anti-spam: cooldown, hourly cap, escalation-only repeats, and a resolution message.
- Delivered to permitted staff and the console. Never broadcast to ordinary players.
- Optional Discord webhook, disabled by default.

**Commands** — `/lagradar` (`/lr`, `/radar`) with `status`, `perf`, `hotspots`, `entities`,
`worlds`, `incidents`, `inspect`, `report`, `reload` and `help`. Clickable areas and
incidents, tab completion for world names, and output that fits a chat window.

**Reports** — shareable Markdown and JSON diagnostic reports, with player names, IP
addresses and file paths stripped by default, and an explicit "What this does not prove"
section.

**Configuration** — a single commented `config.yml` covering thresholds, alerts,
diagnostic intensity, history retention, hotspot weights, reports and logging. Every load
path degrades to defaults with a warning naming the offending key, so a typo can never stop
a server booting. Incoherent values are corrected rather than obeyed.

**Permissions** — eight granular nodes, all defaulting to operator, with `lagradar.admin`
implying the rest.

### Performance

- Tick recording is allocation-free: two `nanoTime` calls and one array write.
- The entity census is a resumable cursor with a hard per-tick time budget (1.5 ms
  default), so per-tick cost is capped by configuration rather than by world size.
- Measured overhead was below the noise floor of an A/B comparison on identical load;
  internal instrumentation reports 0.033 ms/tick, shown continuously in
  `/lagradar status`.

### Privacy

- **No outbound network connections.** No usage analytics, no update checking, no
  telemetry. The optional Discord webhook is the only network feature and does nothing
  until an administrator supplies a URL.

### Compatibility

- Paper 26.2 and Java 25 only. Lag Radar refuses to start on untested Minecraft versions,
  because confidently wrong diagnostics are worse than none.

### Not included

- **Fabric.** Planned for 1.1.0. Held back by external tooling: Minecraft 26.x ships
  unobfuscated, Fabric Loom cannot yet configure a 26.x project, and no Fabric 26.2 server
  launcher is published — so a Fabric build could not be runtime-tested to the same
  standard as Paper. Roughly 90% of the codebase is already platform-agnostic, so this is
  an adapter rather than a rewrite. See
  [docs/COMPATIBILITY.md](docs/COMPATIBILITY.md#fabric).
- NeoForge. The platform SPI was designed with a third platform in mind.
- Folia. Untested; region threading changes what "tick time" means.

[1.0.0]: https://github.com/boat521/lagradar/releases/tag/v1.0.0
