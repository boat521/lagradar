# Compatibility

## Supported versions

| Platform | Minecraft | Java | Status |
|---|---|---|---|
| **Paper** | **26.2** | **25** | Supported — built and runtime-tested |

Nothing else is supported, and Lag Radar will refuse to start on anything else.

## The policy

**A version appears in the table above only after the full build and runtime test has
been run against it.** Not "should work", not "probably fine" — actually booted, every
command exercised, real lag induced, detection confirmed.

Lag Radar reads server internals and reports conclusions an administrator will act on.
If Minecraft changes something underneath it, the failure mode is not a crash — it is
**confidently wrong diagnostics**, which is materially worse than no diagnostics. Being
told your mob farm is the problem when it isn't costs you an evening and teaches you to
distrust the tool.

So `VersionGate` refuses to start on an untested version and logs an explanation. That
means a new Minecraft release requires a new Lag Radar release. That is a real cost, and
it is the right trade for a tool whose entire value is being trustworthy.

If you want to run Lag Radar on an untested version anyway, build from source and add the
version to `VersionGate.SUPPORTED` — but please don't report diagnostics from that build
as bugs without checking them first.

## Measured overhead

Lag Radar must never become a source of the lag it exists to diagnose.

### Method

A Paper 26.2 server (2 GB heap, view distance 4) was run twice with an identical
synthetic load: 3,600 inert dropped items force-loaded into one chunk area, with
`PickupDelay` and `Age` fixed so the load is reproducible and involves no AI, pathfinding
or breeding. After a 120-second settling period, tick timings were sampled five times at
12-second intervals using **Spark**, which Paper bundles — deliberately a measurement
that does not come from Lag Radar itself. No Lag Radar commands were run during the
measurement window.

### Results

| | Median tick time | Standard deviation |
|---|---|---|
| Without Lag Radar | 4.50 ms | 0.92 ms |
| With Lag Radar | 3.90 ms | 0.19 ms |

### Interpretation

The measured difference is **−0.60 ms**, i.e. the instrumented run was nominally *faster*.
Lag Radar obviously does not speed a server up. What this shows is that its overhead is
**smaller than the run-to-run variance of the measurement** (±0.92 ms baseline), so it
could not be isolated on this hardware.

Lag Radar's own instrumentation reports **0.033 ms/tick**, which is consistent with being
below that noise floor, and works out to roughly 0.1% of a 32 ms tick under heavier load.
`/lagradar status` displays this figure continuously so the claim can be audited rather
than taken on trust.

### Caveats

Measured on one machine, on a small world, with no players connected. Treat it as
evidence that the overhead is very small, not as a precise figure for your server. The
number in `/lagradar status` is the one that describes *your* server.

### Why the overhead is bounded by construction

Two design decisions do the work, rather than careful coding alone:

1. **Tick recording is allocation-free.** Two `System.nanoTime()` calls and one write
   into a preallocated array, with a bitmasked index. No allocation, no locks.
2. **The entity census is a resumable cursor with a hard per-tick budget.** It processes
   chunks until its budget (default 1.5 ms) is spent, then stops and resumes on the next
   tick from exactly where it left off. Overrun is bounded to a single chunk because the
   budget is checked *after* each chunk. Per-tick cost is therefore capped by
   configuration, not by world size — a 20,000-chunk world costs the same per tick as a
   100-chunk one, it simply takes more ticks to complete a pass.

## Fabric

**Fabric is planned for 1.1.0 and is not in this release.**

Roughly 90% of Lag Radar is already platform-agnostic — the sampling, detection, hotspot
scoring, incident tracking, text rendering and the entire command tree live in
`lagradar-core`, which compiles against no Minecraft API at all and is covered by 492
tests. A build check fails if a platform import ever leaks in. Fabric support is an
adapter, not a rewrite.

It is held back by external tooling, not by design. As of 2026-07-29:

| Finding | Evidence |
|---|---|
| Minecraft 26.x ships **unobfuscated** | Real Mojang class names inside `server-26.2.jar` (e.g. `net/minecraft/ChatFormatting`) |
| Mojang publishes **no mappings** for 26.x | Version manifest lists only `client`/`server`; 1.21.11 still has `server_mappings` |
| Yarn has no 26.x mappings | Yarn stops at 1.21.11 |
| Fabric intermediary for 26.2 is a placeholder | `meta.fabricmc.net` reports `net.fabricmc:intermediary:0.0.0` |
| **Fabric Loom cannot configure a 26.x project** | Both 1.17.17 and 1.18.0-alpha.9 fail during setup |
| Fabric's replacement tooling is unpublished | `fabric-loom-no-remap` exists in Fabric's maven as an empty placeholder |
| **No Fabric server launcher for 26.2** | `meta.fabricmc.net/v2/versions/loader/26.2/0.19.3/server/jar` returns 404 |
| Fabric *runtime* does support 26.2 | `fabric-loader:0.19.3` and `fabric-api:0.156.0+26.2` are both published |

Minecraft dropping obfuscation is good news long-term — it removes remapping entirely —
but Fabric's toolchain is mid-transition. A Fabric build could be *compiled* today by
bypassing Loom, but with no server launcher published it could not be **runtime-tested**,
and this project does not advertise what it has not verified.

Fabric support ships when it can be tested to the same standard as Paper.

## NeoForge

Not implemented, and not currently planned for a specific release. The `PlatformBridge`
SPI was designed with a third platform in mind, so it remains a realistic addition.

## Folia

Untested. Lag Radar checks Paper's regionised-threading APIs
(`isGlobalTickThread`, `isOwnedByCurrentRegion`) where relevant, but a region-threaded
server changes what "tick time" even means, and until that has been thought through
properly and tested, Folia is not claimed as supported.
