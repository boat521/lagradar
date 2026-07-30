# Configuration

`plugins/LagRadar/config.yml`, created on first start and fully commented in place.

**You do not need to change anything.** The defaults suit every server type, and Lag Radar
learns your server's own normal tick time rather than relying on fixed numbers. Read on
only if it is too chatty or not sensitive enough for you.

`/lagradar reload` applies changes without a restart. Measurement history, the learned
baseline, and incident records are all preserved across a reload.

**Nothing here can break your server.** Every value is validated: a typo falls back to the
default with a warning naming the key, and a setting that would misbehave (an inverted
threshold band, an absurd census budget) is corrected rather than obeyed. Lag Radar will
always start.

---

## `thresholds`

When Lag Radar considers performance to be a problem.

Lag Radar *also* compares against your server's own learned normal, so these act as an
outer limit rather than the whole rule. A server that normally runs at 35 ms is not flagged
for running at 35 ms.

| Setting | Default | What it does |
|---|---|---|
| `mspt-enter` | `45.0` | Average ms per tick that counts as a problem. A tick has 50 ms of budget, so above 50 the server cannot keep up. |
| `mspt-exit` | `35.0` | Drops back to healthy below this. **Deliberately lower than `mspt-enter`** — the gap is what stops alerts flickering on and off. |
| `mspt-duration` | `15` | Seconds the problem must last before it counts. Raise to make Lag Radar slower to react and harder to annoy. |
| `mspt-baseline-multiplier` | `2.0` | Also flag at this multiple of your server's learned normal. This is what lets one default suit both a small survival world and a busy network. Set very high to disable. |
| `tps-enter` / `tps-exit` | `18.0` / `19.0` | TPS considered degraded, and recovered. |
| `tps-duration` | `20` | Seconds before TPS degradation counts. |
| `spike-ms` | `150.0` | A single tick longer than this is a "spike". One spike alone is only ever a notice, never an alert — occasional spikes are normal. |
| `spike-storm-count` | `5` | This many spikes inside the window below is a real problem. A cluster of stutters is something players feel even when the average looks healthy. |
| `spike-storm-window` | `60` | Seconds. |
| `sudden-change-ratio` | `1.6` | Flag when the recent minute is this multiple of the 15-minute median. |
| `sudden-change-absolute-ms` | `15.0` | **And** at least this many ms worse. Both conditions must hold, so 3 ms becoming 6 ms is ignored. |
| `sudden-change-duration` | `20` | Seconds. |
| `memory-heap-fraction` | `0.85` | Heap fullness that counts toward memory pressure. |
| `memory-gc-fraction` | `0.15` | Fraction of wall-clock time in GC. **Both** this and the heap threshold must be met — a large heap being collected calmly is a server using the memory you gave it, not a server in trouble. |
| `memory-duration` | `60` | Seconds. |

**Cost of changing these:** none, they are comparisons. Lowering them makes Lag Radar more
sensitive and more talkative.

---

## `alerts`

| Setting | Default | What it does |
|---|---|---|
| `enabled` | `true` | Turn all alerts off. Detection and history still run; you just check `/lagradar` yourself. |
| `console` | `true` | Also print alerts to the console and log. |
| `cooldown` | `300` | Minimum seconds between alerts at the same severity. Alerts about a problem *getting worse*, and about it *ending*, always get through regardless. |
| `max-per-hour` | `6` | Hard cap whatever else happens. |
| `webhook-enabled` | `false` | Discord webhook delivery. |
| `webhook-url` | `""` | **The only thing in Lag Radar that ever makes a network connection**, and it does nothing until you paste a URL here. |
| `webhook-timeout` | `5` | Seconds. A failed webhook is logged and ignored; it never disturbs the server. |

**Cost of changing these:** none. Lowering `cooldown` or raising `max-per-hour` risks
training you to ignore alerts, which is the real danger.

---

## `diagnostics`

How hard Lag Radar works. **These are the settings with an actual performance cost.**

| Setting | Default | What it does |
|---|---|---|
| `census-interval` | `20` | Seconds between entity counts. Lower means fresher hotspot data and slightly more work. Raising to 60 is perfectly safe on a very large server. |
| `census-interval-degraded` | `5` | While your server is struggling, count more often, so the hotspot data recorded during an incident is actually useful afterwards. |
| `census-budget-ms` | `1.5` | **Maximum time per tick spent counting.** A hard cap, not a target. Lag Radar spreads work across many ticks rather than exceeding it, which is why it cannot cause a lag spike itself no matter how large your world is. Clamped to 0–10 ms. |
| `top-chunks-per-world` | `64` | How many individual chunks to remember per world. Higher finds smaller clusters and uses slightly more memory. Clamped to 8–512. |
| `self-cost-tracking` | `true` | Measure Lag Radar's own overhead and include it in generated reports, so you can check the claims rather than trust them. |

**Cost of changing these:** `census-budget-ms` is the one that matters. It is the ceiling
on per-tick diagnostic work. Raising it to 5 ms would let Lag Radar use 10% of a tick;
there is no good reason to.

---

## `history`

All bounded — nothing grows without limit.

| Setting | Default | What it does |
|---|---|---|
| `stats-retention` | `900` | Seconds of performance history. 900 is 15 minutes. Clamped to 60–3600. |
| `max-incidents` | `50` | How many past incidents to keep. |
| `max-incident-age-days` | `7` | Incidents older than this are dropped. |
| `hotspot-snapshot-interval` | `30` | Seconds between recording suspicious areas during an incident. |
| `incident-exit-seconds` | `60` | How long the server must stay healthy before an incident is considered over. Stops one rough patch being recorded as several. |

**Cost of changing these:** memory only, and it is small. The tick statistics are under
100 KB at the default retention.

---

## `hotspots`

How suspicious areas are ranked.

| Setting | Default | What it does |
|---|---|---|
| `limit` | `5` | How many areas to show at once. |
| `min-score` | `25.0` | Areas scoring below this are not worth mentioning. |
| `max-cluster-span` | `8` | Maximum size of a merged area, in chunks. Adjacent busy chunks group into one area so a farm reads as one place. |
| `growth-weight` | `3.0` | How much extra weight a *growing* area gets. **The single most useful signal available** — a farm that has stood for months is rarely why things changed ten minutes ago, but one that just appeared might be. Set to 0 to rank purely on size. |
| `onset-coincidence-multiplier` | `1.5` | Extra weight when that growth lines up with when performance changed. |
| `min-confidence` | `0.25` | Contributors weaker than this are not shown. Lag Radar would rather say "no clear contributor" than name a suspect it cannot support. |

### `entity-weights` and `block-entity-weights`

Rough per-entity tick cost, used for ranking. **Relative weights, not milliseconds.**

```yaml
entity-weights:
  item: 1.0          # dropped items, the classic cause
  hostile: 0.9       # pathfinding and target selection
  passive: 0.5
  villager: 2.5      # highest: brain and workstation processing is genuinely expensive
  minecart: 1.4      # especially hopper minecarts
  projectile: 0.5
  xp-orb: 0.7
  display: 0.1       # item frames, armour stands — nearly free
  other: 0.2

block-entity-weights:
  hopper: 2.0        # highest: polls every tick whether or not anything is moving
  spawner: 1.2
  furnace-like: 0.5
  brewing: 0.4
  chest-like: 0.05   # free unless a player has one open
  other: 0.02
```

Raise a weight if a particular entity type is expensive on *your* server — heavily modded
servers may differ from these priors. Negative values are clamped to zero.

**Cost of changing these:** none, they are multipliers used in ranking.

---

## `reports`

| Setting | Default | What it does |
|---|---|---|
| `redact` | `true` | Strip player names, IP addresses and file paths. **On by default** because these reports are meant to be pasted into public Discord servers and GitHub issues. Version strings, JVM flags, world names and counts are always kept — without them a report is useless. |
| `write-markdown` | `true` | Write the human-readable report. |
| `write-json` | `true` | Write the machine-readable report. |
| `max-stored` | `20` | How many past reports to keep on disk. |

Turn `redact` off only if you are sending a report somewhere you trust and genuinely need
player names in it.

---

## `logging`

| Setting | Default | What it does |
|---|---|---|
| `debug` | `false` | Verbose internal logging. Off by default: excessive logging is itself a performance problem, and this tool exists to reduce those. |
| `log-incidents` | `true` | Log a line when an incident opens and closes. |

---

## Recipes

**Too chatty on a busy network:**

```yaml
thresholds:
  mspt-enter: 70.0
  mspt-duration: 30
alerts:
  cooldown: 900
  max-per-hour: 3
```

**More sensitive on a small survival server:**

```yaml
thresholds:
  mspt-enter: 35.0
  mspt-baseline-multiplier: 1.5
```

**Absolute minimum overhead:**

```yaml
diagnostics:
  census-interval: 60
  census-budget-ms: 0.75
  top-chunks-per-world: 32
```

Hotspot data becomes less precise, but detection and history are unaffected.

**Detection and history only, no alerts:**

```yaml
alerts:
  enabled: false
```
