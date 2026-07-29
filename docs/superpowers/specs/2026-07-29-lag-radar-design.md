# Lag Radar — Design Specification

**Date:** 2026-07-29
**Status:** Approved
**Tagline:** Find what's causing the lag.

---

## 0. Locked Decisions

| Decision | Value |
|---|---|
| Display name | **Lag Radar** (with a space) — used in all human-facing text, docs, and the Modrinth listing |
| Technical identifiers | Paper plugin name `LagRadar`; Fabric mod id `lagradar`; Java package `com.lagradar` |
| Data directory | Paper `plugins/LagRadar/`; Fabric `config/lagradar/` |
| Commands | `/lagradar`, aliases `/lr` and `/radar` |
| Licence | **Apache 2.0** |
| Target audience | All server types — defaults are baseline-relative rather than tuned to one server style |
| Alert audience | Administrators and console only; never broadcast to ordinary players |
| Telemetry | **None.** No bStats, no update checker, no outbound call of any kind |
| Repository | Public GitHub repo, created and pushed **after** the project builds and passes testing |

**Zero outbound network calls** is a product guarantee, not merely a default. The only network
activity Lag Radar can ever perform is the Discord webhook, which is disabled until an
administrator supplies their own URL. For a tool that reads server internals, this is worth more
than usage analytics.

Because the product must suit every server type, thresholds are **relative to each server's own
observed baseline** wherever possible, rather than fixed absolute numbers. The absolute values in
§5 act as outer bounds and safety rails; the baseline comparison is what makes the same defaults
sensible on both a four-player survival world and a three-hundred-player network.

---

## 1. Product Definition

Lag Radar is a server-side performance **diagnostics** tool for Minecraft. It answers five
questions for a server administrator:

1. What is causing poor performance?
2. Where is the problem occurring?
3. When did it start?
4. What factors are likely contributing?
5. What should be investigated next?

Lag Radar is **observational only**. It never alters gameplay, never modifies the world, never
kills entities, and never changes server settings. It reports; the administrator decides.

### Non-goals

- Not a JVM profiler. Lag Radar does not sample stack traces or attribute time to methods.
  (Spark already does that well; Lag Radar answers "where in the *world*", not "where in the *code*".)
- Not a lag *fixer*. No entity culling, no chunk unloading, no auto-clear.
- Not a metrics exporter. No Prometheus/InfluxDB endpoints in v1.0.0.

### Design priorities, in order

1. Accurate diagnostics
2. Extremely low overhead
3. Useful hotspot identification
4. Clear explanations
5. Administrator UX
6. Paper support
7. Fabric support
8. Minecraft 26.x support
9. Stability
10. Modrinth readiness

---

## 2. Target Environment (verified 2026-07-29)

| Item | Value | Verification |
|---|---|---|
| Minecraft stable | **26.2** (released 2026-06-16) | Mojang `version_manifest_v2.json` |
| MC 26.2 Java runtime | **Java 25** (`java-runtime-epsilon`) | Mojang version metadata |
| Paper API | `io.papermc.paper:paper-api:26.2.build.87-stable` | `repo.papermc.io` maven-metadata |
| Paper API bytecode | major 69 = **Java 25** | `Bukkit.class` header inspection |
| Fabric Loader | `0.19.3` (stable) | `meta.fabricmc.net/v2/versions/loader` |
| Fabric Loom | `1.17.17` (stable) | `maven.fabricmc.net` |
| Fabric API | `0.156.0+26.2` | `maven.fabricmc.net` |
| Yarn mappings | **unavailable for 26.x** (stop at 1.21.11) | `meta.fabricmc.net/v2/versions/yarn` |
| Local JDK | 21 only → JDK 25 provisioned via Gradle toolchains | `java -version` |

**Consequences:**

- The project targets **Java 25**. Gradle toolchain auto-provisioning (foojay resolver) supplies
  JDK 25; the repo does not vendor a JDK.
- Fabric uses **official Mojang mappings** (`officialMojangMappings()`), not Yarn. Both platforms
  therefore share Mojang naming, which simplifies cross-platform reasoning.

### Version support policy

v1.0.0 advertises **26.2 only** — the single version actually built and tested. The Modrinth
listing, `paper-plugin.yml`, and `fabric.mod.json` all declare 26.2 and nothing more.

`docs/COMPATIBILITY.md` states the policy explicitly: a version appears in the supported list only
after the full build + test matrix has been run against it. Untested 26.x releases are documented
as "likely compatible, unverified" and are never advertised as supported.

---

## 3. Architecture

### 3.1 Module layout

```
lagradar/
├── settings.gradle.kts
├── build.gradle.kts                 root conventions
├── gradle/libs.versions.toml        version catalog (single source of truth)
├── lagradar-core/                   pure Java 25, ZERO Minecraft dependencies
├── lagradar-paper/                  Paper plugin adapter
├── lagradar-fabric/                 Fabric mod adapter
└── docs/
```

**`lagradar-core` contains all product intelligence:** sampling aggregation, statistics,
detectors, incident lifecycle, hotspot scoring, report generation, configuration, the text model,
and the command tree. It compiles against no Minecraft API whatsoever.

**Rationale.** Three payoffs:

1. **Testability.** The entire diagnostic engine is exercised by JUnit without booting a server.
   Detection logic is the part most likely to be wrong and hardest to test in-game; putting it
   behind a pure interface makes it directly testable.
2. **Consistency.** One implementation of formatting, one of scoring, one of config. Paper and
   Fabric cannot drift.
3. **NeoForge later.** Adding NeoForge means implementing one interface, not reimplementing a
   product.

The platform modules are deliberately thin: bridge implementation, event wiring, command
registration, permission lookup, text rendering. No diagnostic logic lives there.

### 3.2 The platform boundary

Core defines a single SPI implemented once per platform:

```java
public interface PlatformBridge {
    PlatformInfo        info();                          // brand, MC version, mod/plugin list, flags
    ServerSample        sampleServer();                  // O(1) health values only
    List<WorldRef>      worlds();
    WorldTotals         worldTotals(WorldRef world);     // O(1) counts where the platform offers them
    ChunkCensusSink     beginCensus(WorldRef world);     // incremental, budget-aware
    ChunkDetail         inspectChunk(WorldRef world, int chunkX, int chunkZ);
    void                dispatchAlert(AlertMessage message);
    LrScheduler         scheduler();                     // main-thread + async submission
    Path                dataDirectory();
    LrLogger            logger();
}
```

Core never touches a Bukkit or Minecraft class. Platform-specific types (`World`, `Chunk`,
`Entity`) never cross the boundary — only value objects (`WorldRef`, `ChunkKey`, `CategoryCounts`).

### 3.3 Shared text model

Core emits `LrText`, a small immutable styled-text tree (content, colour, bold/italic, hover text,
click-to-run command, newline). Each platform renders it once:

- Paper → Adventure `Component`
- Fabric → vanilla `Text` / `MutableText`

This means every table, sparkline, colour threshold, and layout decision is written once and
looks identical on both platforms. It also makes command output **snapshot-testable in core**
(render `LrText` to plain string and assert), which would be impossible if formatting lived in
the platform modules.

### 3.4 Shared command tree

Both Paper and Fabric use Brigadier (verified: Paper exposes
`CommandDispatcher<CommandSourceStack>` via `io.papermc.paper.command.brigadier.Commands`;
Fabric uses `CommandDispatcher<ServerCommandSource>`). Core therefore builds the command tree
generically:

```java
public final class LagRadarCommands<S> {
    public LiteralCommandNode<S> build(SourceAdapter<S> adapter, DiagnosticsEngine engine);
}

public interface SourceAdapter<S> {
    boolean       hasPermission(S source, String node);
    void          send(S source, LrText text);
    String        displayName(S source);
    Optional<Pos> position(S source);   // for `/lagradar inspect here`
}
```

Core depends on `com.mojang:brigadier` as `compileOnly`; both platforms provide it at runtime.
The entire command surface — parsing, subcommands, arguments, tab completion, output — is written
once.

### 3.5 Threading model

- Tick recording: main/server thread, lock-free.
- Census: main thread (entity and block-entity access requires it), strictly time-budgeted.
- Analysis, scoring, incident persistence, report writing, webhook delivery: **off-thread**, on a
  single dedicated daemon executor.
- Shared state between threads uses immutable snapshots published through `volatile` references.
  No locks on the tick path.

Paper's regionised-threading APIs (`isGlobalTickThread()`, `isOwnedByCurrentRegion()`) are checked
so behaviour stays correct if the server is region-threaded; census work is submitted to the
correct region context where required.

---

## 4. Sampling — Tiered by Cost

Overhead is bounded **by construction**, not by hope. Work is divided into four tiers, each with
an explicit cost ceiling.

### Tier 0 — Tick recorder (every tick)

Hooks: Paper `ServerTickStartEvent` / `ServerTickEndEvent`; Fabric
`ServerTickEvents.START_SERVER_TICK` / `END_SERVER_TICK`.

Per tick: two `System.nanoTime()` calls and one store into a preallocated `long[]`.
**Zero allocation, no locks, no branching beyond bounds arithmetic.**

Storage is two levels, both fixed-size and allocated once at startup:

1. **Raw tick ring** — `long[1200]`, the most recent 60 seconds of individual tick durations
   (9.6 KB). Used for spike detail and short-window precision.
2. **Per-second buckets** — `SecondBucket { int tickCount; long sumNanos; long maxNanos;
   short[32] histogram; }` in a ring of 900 seconds (15 minutes), ≈ 75 KB. The histogram uses 32
   fixed log-spaced buckets covering 0–500 ms+, giving p50/p95/p99.

Each second, the completed raw ticks are folded into the current bucket; raw ticks are never
rescanned for window statistics. Window statistics (5 s / 1 m / 5 m / 15 m) fold at most 900
buckets on demand. Total Tier 0 footprint is under 100 KB and does not grow.

Paper's native `Server.getTPS()` / `getTickTimes()` are read for cross-validation only; the
platform-neutral recorder is the source of truth so Paper and Fabric report identically.

### Tier 1 — Health sample (1 Hz)

Strictly O(1) values only: online player count, heap used/max/committed (`MemoryMXBean`), GC
collection count and time deltas (`GarbageCollectorMXBean`), loaded chunk count
(`World.getChunkCount()` — verified O(1) on Paper), world count.

Stored in a 900-entry ring. Cost: microseconds per second.

### Tier 2 — Census (adaptive cadence, time-budgeted, resumable)

The only genuinely expensive operation, and the one that must never spike.

**Cadence:** every 20 s while healthy, tightening to every 5 s while degraded (so that an incident
captures hotspot evolution at useful resolution).

**Budget:** the census is an *incremental cursor*, not a loop. Each tick it processes chunks until
its time budget (default **1.5 ms**) is exhausted, then yields and resumes next tick from exactly
where it stopped. A census over a large world spans many ticks. This makes a census-induced spike
structurally impossible — the work per tick is capped regardless of world size.

**Per chunk:** `Chunk.getEntities()` and `Chunk.getTileEntities(false)`.
The `false` argument is important — verified on the 26.2 API to return live `BlockState`s rather
than snapshot copies, avoiding a large allocation per chunk.

Entities are bucketed into categories with per-category cost weights:

| Category | Examples | Weight rationale |
|---|---|---|
| `ITEM` | dropped items | High — dense stacks are the classic cause |
| `HOSTILE` | zombies, skeletons | High — pathfinding and AI cost |
| `PASSIVE` | cows, sheep | Moderate |
| `VILLAGER` | villagers, wandering traders | Very high — brain/POI cost is disproportionate |
| `MINECART` | all minecart variants | High — especially hopper minecarts |
| `PROJECTILE` | arrows, tridents | Moderate |
| `XP_ORB` | experience orbs | Moderate — merges poorly in bulk |
| `DISPLAY` | item frames, armour stands, displays | Low |
| `OTHER` | everything else | Low |

Block entities:

| Category | Examples | Weight rationale |
|---|---|---|
| `HOPPER` | hoppers | Very high — polls every tick |
| `FURNACE_LIKE` | furnace, smoker, blast furnace | Moderate when lit |
| `BREWING` | brewing stands | Moderate |
| `SPAWNER` | mob spawners | High |
| `CHEST_LIKE` | chests, barrels, shulkers | Low (only ticking when open) |
| `OTHER` | signs, banners, etc. | Negligible |

**Retention:** only per-world totals plus the **top-N chunks by weighted score, per world**
(default N = 64) are retained, along with the previous census's values for the same chunks so growth deltas can be
computed. The full chunk map is never stored. Memory is bounded independently of world size.

### Tier 3 — Deep inspection (on demand only)

`/lagradar inspect` performs a full, uncapped scan of a specific chunk or small radius: exact
entity type histogram, block entity listing, neighbouring-chunk context. Runs only when an
administrator explicitly requests it, and is rate-limited per source.

### Overhead budget (acceptance criterion)

Measured mean MSPT increase attributable to Lag Radar must be **< 0.5 %** on an idle-to-moderate
server, and no single tick may be extended by more than the census budget (1.5 ms default).
Verified empirically during runtime testing; a `/lagradar status` footer reports Lag Radar's own
measured self-cost so administrators can audit this claim themselves.

---

## 5. Detection

Detectors are pure functions over the rolling statistics window, evaluated once per second on the
analysis thread. Every detector uses **hysteresis** — a higher enter threshold than exit
threshold, plus a minimum sustained duration. This is the entire anti-noise strategy, and it is
applied uniformly rather than ad hoc.

| Detector | Fires when | Default thresholds |
|---|---|---|
| `SustainedHighMspt` | mean MSPT over window ≥ enter, sustained | enter 45 ms, exit 35 ms, for 15 s |
| `TpsDegradation` | 1-minute TPS below threshold | enter 18.0, exit 19.0, for 20 s |
| `TickSpike` | single tick exceeds threshold | 150 ms, debounced |
| `SpikeStorm` | ≥ N spikes within a rolling window | 5 spikes in 60 s |
| `SuddenChange` | current 1 m mean vs 15 m median jumps | +60 % **and** +15 ms absolute |
| `MemoryPressure` | post-GC heap high **and** GC time fraction high | heap > 85 %, GC > 15 % of wall time, for 60 s |
| `Recurring` | incident inter-arrival times cluster | ≥ 3 incidents, gaps within ±20 % tolerance |

Notes on specific detectors:

- **`SpikeStorm` exists because a single spike is noise.** One 200 ms tick from a chunk save is
  not a problem; five in a minute is. Alerting on individual spikes is the most common way
  performance tools become ignorable.
- **`SuddenChange` answers "when did it start."** Comparing the current minute against the
  fifteen-minute median detects a *step change* in baseline, and the crossing timestamp is
  recorded as the onset — which is what an administrator actually wants to know.
- **`MemoryPressure` is included because it is a genuinely common cause** that entity-focused
  tools miss entirely. Heap exhaustion presents as tick lag, and blaming a mob farm for what is
  actually GC thrashing sends the administrator in the wrong direction.
- **`Recurring` is deliberately simple** — bucketed inter-arrival gaps, not signal processing.
  Over-engineering here would produce confident-sounding nonsense.

Severity ladder: `OK` → `NOTICE` → `WARN` → `SEVERE` → `CRITICAL`. Each detector maps its
magnitude onto this ladder; the server's overall severity is the maximum across active detectors.

---

## 6. Hotspots

The most important feature, and the one where honesty matters most.

### 6.1 Evidence grading

A hotspot is a ranked location accompanied by **reasons**, and every reason carries an explicit
evidence grade. This is a first-class type in the model, not a presentation detail:

```java
public enum EvidenceGrade {
    OBSERVED,       // A directly measured fact. Always true.
    CORRELATED,     // Co-occurred in time with degradation. Not causation.
    KNOWN_PATTERN,  // Matches a documented cost pattern. Domain knowledge, not proof.
}
```

Examples of each, as rendered:

- `OBSERVED` — "3,412 item entities across 4 chunks."
- `CORRELATED` — "This cluster grew 8× in the 90 s before MSPT rose."
- `KNOWN_PATTERN` — "Dense hopper chains adjacent to full containers are a known tick-cost pattern."

**Language discipline is a requirement, not a style preference.** Hotspots are described as
"suspicious"; relationships as "correlates with" or "consistent with". The words "caused by",
"responsible for", and "the problem is" never appear in generated output about a hotspot. Reports
carry an explicit **"What this does not prove"** section. A unit test asserts that forbidden
causal phrasing never appears in rendered hotspot output.

### 6.2 Scoring

Each chunk receives a weighted score:

```
score = Σ (categoryCount × categoryWeight)                    // absolute cost proxy
      × densityMultiplier(count vs. server-wide median)        // is this abnormal for this server?
      × growthMultiplier(delta since previous census)          // is it getting worse?
      × onsetCoincidence(did it grow near the degradation onset?)
```

- **Density relative to the server's own median** matters more than absolute count. Four hundred
  items is unremarkable on a farm server and alarming on a survival server. Comparing against the
  server's own distribution avoids a fixed threshold that is wrong for most servers.
- **Growth rate** is weighted heavily. A static cluster of 2,000 items that has existed for hours
  is far less suspicious than one that appeared in the last two minutes. This single signal
  eliminates most false positives from established, harmless builds.
- **Onset coincidence** ties spatial evidence to temporal evidence, and is the only mechanism that
  produces a `CORRELATED` grade.

Weights are configurable; defaults are documented with their reasoning.

### 6.3 Area clustering

Adjacent high-scoring chunks are merged by flood-fill (8-connectivity over the retained top-N
set) into a single `Hotspot` covering an area, reported with a representative centre coordinate,
chunk span, and aggregate counts.

Without this, a single farm reports as nine near-identical chunk rows and buries everything else.
Administrators think in terms of *places*, not chunk coordinates.

### 6.4 Non-spatial contributors

Ranked **alongside** spatial hotspots, because frequently the problem is not a location:

- `MEMORY_PRESSURE` — heap and GC behaviour
- `CHUNK_CHURN` — high chunk load/unload rate (players exploring, elytra travel, chunk loaders)
- `PLAYER_LOAD` — player count materially above the recent baseline
- `WORLD_IMBALANCE` — one dimension holding a disproportionate share of entity cost
- `UNKNOWN` — **explicitly reported when no contributor meets the evidence bar**

The `UNKNOWN` case is important. When Lag Radar cannot find a credible contributor, it says so
plainly and suggests next steps (e.g. run a JVM profiler such as Spark) rather than inventing a
plausible-sounding culprit. Manufacturing a suspect is worse than admitting uncertainty.

---

## 7. Incidents

An incident opens when any detector sustains at `WARN` or above, and closes after the server has
been healthy for the configured exit period (default 60 s).

Recorded per incident:

| Field | Detail |
|---|---|
| `id` | short human-typable identifier (e.g. `#7`) |
| `startedAt` / `endedAt` | wall-clock, ISO-8601 |
| `duration` | seconds |
| `peakSeverity` | max severity reached |
| `msptMean`, `msptPeak`, `msptP95` | during the incident |
| `tpsMin`, `tpsMean` | during the incident |
| `triggers` | which detectors fired, with values |
| `conditionsAtOnset` | players, loaded chunks, entities, heap, world totals |
| `hotspotSnapshots` | top hotspots sampled *during* the incident |
| `contributors` | ranked contributors with evidence grades |

Hotspots are captured during the incident, not after it — which is why census cadence tightens
while degraded. Post-hoc hotspot analysis of a finished incident would be worthless, because the
cause frequently disappears when the incident ends.

**Persistence:** `incidents.json`, written asynchronously and atomically (temp file + move).
Bounded by both count (default 50) and age (default 7 days). Loaded on startup so history
survives restarts.

---

## 8. Alerts

Delivered to: online players holding `lagradar.alerts`, the server console, and optionally a
Discord webhook (**disabled by default**, administrator supplies their own URL).

### Content

An alert explains the situation. The bad example from the requirements — "Server lag detected." —
is precisely what this design forbids. An alert states:

1. Severity and what specifically degraded, with numbers
2. When it started
3. The top one or two suspicious contributors, **only when evidence supports naming them**
4. A clickable next step (`/lagradar hotspots`)

Illustrative rendering:

```
[Lag Radar]  SEVERE — performance degraded 2m 10s ago
  MSPT 78.4ms (baseline 21.3ms) · TPS 14.2 (1m)
  Most suspicious: area near -412, 68, 1180 in world
    → 3,412 item entities, grew 8x since onset  [CORRELATED]
  Also elevated: GC time 22% of wall clock       [OBSERVED]
  Investigate: /lagradar hotspots
```

### Anti-spam

- One alert when an incident opens.
- A further alert **only if severity escalates a level** — never a repeat at the same level.
- One resolution message when the incident closes, with duration and peak values.
- Global cooldown (default 5 min) and an hourly cap (default 6).

An administrator who mutes Lag Radar because it is noisy receives no benefit from it, so alert
restraint is treated as a correctness requirement.

---

## 9. Commands

Root: `/lagradar`, aliases `/lr` and `/radar`.

| Command | Permission | Purpose |
|---|---|---|
| `status` (default) | `lagradar.use` | One-screen health verdict: severity, TPS/MSPT, memory, counts, active findings, self-cost |
| `perf [1m\|5m\|15m]` | `lagradar.use` | TPS/MSPT means, p95/p99, spike count, sparkline history |
| `hotspots [world] [limit]` | `lagradar.hotspots` | Ranked suspicious areas with reasons and evidence grades |
| `entities [world]` | `lagradar.hotspots` | Category breakdown, worst chunks, totals |
| `worlds` | `lagradar.use` | Per-dimension table: entities, block entities, chunks, share of cost |
| `incidents [list\|<id>]` | `lagradar.incidents` | Recent incident list, or full detail for one |
| `inspect [here \| <world> <x> <z>] [radius]` | `lagradar.inspect` | Deep scan of a specific area |
| `report [webhook]` | `lagradar.report` | Generate full diagnostic report; optional `webhook` literal also delivers it |
| `reload` | `lagradar.reload` | Reload configuration |
| `help` | `lagradar.use` | Command overview |

### Output quality

- Colour thresholds are consistent everywhere: green healthy, yellow notice, gold warn, red
  severe, dark red critical.
- History renders as Unicode sparklines (`▁▂▃▄▅▆▇█`) coloured by threshold, so trend is visible
  at a glance in chat.
- Hotspot entries are clickable — clicking runs the corresponding `inspect` command; hovering
  shows full detail. This makes the investigation flow (alert → hotspots → inspect) a matter of
  clicking rather than transcribing coordinates.
- Every screen fits a default chat window without scrolling.
- Console output degrades gracefully to plain text with aligned columns.

---

## 10. Permissions

| Node | Grants | Default |
|---|---|---|
| `lagradar.use` | status, perf, worlds, help | op |
| `lagradar.hotspots` | hotspots, entities | op |
| `lagradar.inspect` | inspect | op |
| `lagradar.incidents` | incident history | op |
| `lagradar.report` | generate reports | op |
| `lagradar.alerts` | receive in-game alerts | op |
| `lagradar.reload` | reload config | op |
| `lagradar.admin` | implies all of the above | op |

**Paper:** declared in `paper-plugin.yml` with `children` for `lagradar.admin`; works with
LuckPerms and every standard permission plugin.

**Fabric:** `fabric-permissions-api` (Lucko) as an *optional* soft dependency, using **identical
node names**, so a LuckPerms-on-Fabric setup configures Lag Radar the same way as on Paper. When
the API is absent, falls back to vanilla operator levels — level 2 for viewing, level 3 for
`reload` and `admin`. No hard dependency is introduced.

---

## 11. Configuration

One `config.yml` with identical semantics on both platforms:

- Paper: `plugins/LagRadar/config.yml`
- Fabric: `config/lagradar/config.yml`

Parsed in core via **shaded `snakeyaml-engine`** (~250 KB). Bukkit's bundled YAML is deliberately
not used, so that both platforms share exactly one config implementation and cannot diverge in
parsing behaviour or defaults.

Sections:

```yaml
thresholds:      # MSPT/TPS/spike/memory enter+exit values and durations
alerts:          # enabled, cooldown, hourly cap, webhook (off by default), console output
diagnostics:     # census cadence healthy/degraded, per-tick budget, top-N retention
history:         # stats retention, incident count/age limits
hotspots:        # category weights, minimum score, cluster radius, result limit
reports:         # output directory, formats, retention, redaction toggles
logging:         # log level, self-cost reporting, debug mode
```

Every key carries a comment explaining what it does **and what changing it costs**, written for a
server administrator rather than a developer. Unknown keys are warned about, not fatal. Missing
keys take documented defaults. A `config-version` key supports future migration; v1 config is
version 1.

`reload` re-reads configuration and reconfigures detectors live without restarting sampling —
tick history is preserved across a reload.

---

## 12. Reports

All command arguments use idiomatic Brigadier nodes — literals and typed arguments, never
`--flag` strings, which Brigadier neither parses nor completes well.

`/lagradar report` writes a timestamped report to the plugin data directory in two formats:

- **Markdown** — for Discord, GitHub issues, and support tickets. Human-readable, paste-ready.
- **JSON** — for programmatic consumption by hosts or developers.

Contents:

1. Header — Lag Radar version, generation time, report ID
2. Platform — server brand and version, Java version, OS, CPU count, JVM flags, uptime
3. Installed plugins/mods with versions
4. Current performance — TPS/MSPT/percentiles across all windows
5. Memory and GC — heap, GC collector names, collection counts and time fractions
6. World summary — per-dimension entities, block entities, chunks
7. Top hotspots with full reasons and evidence grades
8. Recent incidents (summarised)
9. Active findings
10. Lag Radar self-cost measurements
11. **"What this does not prove"** — explicit limits of the analysis and recommended next steps

**Privacy:** player names, IP addresses, and absolute filesystem paths are redacted by default
(`reports.redact: true`), because these reports are explicitly intended to be pasted into public
Discord servers and GitHub issues. Redaction can be disabled by administrators who need it.

Optional Discord webhook delivery is available for reports and alerts, **disabled by default**,
using an administrator-supplied URL. No data leaves the server unless the administrator
configures it to.

---

## 13. Testing Strategy

### 13.1 Core unit tests (JUnit 5)

The engine is tested without a server via `FakePlatformBridge` plus a scriptable scenario
generator that produces synthetic tick timings, entity distributions, and memory profiles.

Coverage:

- Ring buffer and per-second aggregation: correctness at boundaries, wraparound, partial windows
- Percentile accuracy against a known distribution, including histogram bucket edges
- Each detector's state machine: enter/exit hysteresis, minimum duration, no double-fire, no
  flapping at the threshold
- Incident lifecycle: open, escalate, accumulate, close, persist, reload
- Hotspot scoring determinism and ranking correctness
- Area clustering: adjacency merging, disjoint clusters, single-chunk clusters
- Evidence grading: correct grade assignment per reason type
- **Language discipline test:** rendered hotspot output never contains forbidden causal phrasing
- Alert anti-spam: cooldowns, escalation-only repeats, hourly cap
- Config: defaults, partial files, unknown keys, invalid values, reload semantics
- Report rendering: snapshot tests for Markdown and JSON
- Census budget: verifies the cursor yields at its budget and resumes correctly

### 13.2 Scenario tests

End-to-end replays through the real engine with a fake platform:

| Scenario | Asserted outcome |
|---|---|
| Item farm grows, then MSPT rises | Incident opens; the farm chunk ranks first; reason graded `CORRELATED` |
| Single 300 ms spike, otherwise healthy | **No incident, no alert** (noise rejection) |
| Five spikes in 60 s | `SpikeStorm` fires, incident opens |
| Heap climbs, GC time rises, no entity change | `MEMORY_PRESSURE` ranks first, **no spatial hotspot named** |
| Sustained lag with flat, unremarkable entity distribution | Contributor reported as `UNKNOWN` with next steps |
| MSPT oscillating around the enter threshold | Exactly one incident, not repeated open/close flapping |

The fourth and fifth scenarios are the honesty tests: the engine must decline to blame a location
when the evidence points elsewhere or nowhere.

### 13.3 Runtime verification

Authorised by the user, including EULA acceptance for local test servers only:

1. Provision JDK 25 via Gradle toolchains.
2. Boot a real **Paper 26.2** server; install the plugin; verify startup with no errors.
3. Execute every command; verify formatting, permissions, and click/hover behaviour.
4. Induce real lag (dense entity spawns, hopper arrays); verify detection, alerting, hotspot
   ranking, and incident recording.
5. Verify a generated report end to end.
6. Repeat 2–5 on a real **Fabric 26.2** server with Fabric Loader 0.19.3 and Fabric API.
7. Measure Lag Radar's own overhead against the < 0.5 % budget.

---

## 14. Distribution and Documentation

```
README.md            Leads with: "Your server is lagging. Lag Radar helps you find out why."
CHANGELOG.md         Keep a Changelog format, semantic versioning
LICENSE              Apache 2.0
docs/INSTALLATION.md
docs/CONFIGURATION.md   every key, its default, and its performance cost
docs/COMMANDS.md        every command with real example output
docs/PERMISSIONS.md
docs/COMPATIBILITY.md   supported versions + the "tested before advertised" policy
docs/modrinth.md        Modrinth project description
```

Build produces two artifacts: `lagradar-paper-1.0.0.jar` and `lagradar-fabric-1.0.0.jar`.

The Modrinth description leads with the problem, not the feature list — it opens with the lagging
server and the question "why", then shows real example output of a hotspot report, because the
output *is* the product.

---

## 15. Explicitly Out of Scope for v1.0.0

Deliberately excluded to keep the product focused, per the "do not overcomplicate" requirement:

- NeoForge implementation (architecture accommodates it; code does not ship)
- Velocity/BungeeCord proxy support
- Web dashboard or HTTP API
- Prometheus/InfluxDB metrics export
- JVM stack-trace profiling
- Automatic remediation of any kind
- Historical database beyond the bounded JSON files
- Bundled internationalisation (strings are centralised to make it possible later)
- Usage analytics (bStats) and update checking — excluded deliberately, see §0
