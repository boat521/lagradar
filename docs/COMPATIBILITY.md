# Compatibility

## Supported versions

| Platform | Minecraft | Java | Status |
|---|---|---|---|
| **Paper** | **26.2** | **25** | Supported — built and runtime-tested |
| **Fabric** | **26.2** | **25** | Supported — built and runtime-tested |

Fabric requires Fabric Loader 0.19.3 or newer and Fabric API.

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
Every generated report includes this figure, so the claim can be checked rather than
taken on trust.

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

Supported and runtime-tested. Notes for anyone building on this, because the 26.x
toolchain changed substantially and the old instructions are actively misleading.

**Minecraft 26.x ships unobfuscated.** Class names in the server jar are already Mojang
names, and Mojang publishes no mapping files — the version manifest for 26.1 and 26.2 has
only `client` and `server`, where 1.21.11 still had `server_mappings`. Yarn stops at
1.21.11 and Fabric's intermediary for 26.2 is the placeholder `0.0.0`.

The consequence for a Gradle build:

```kotlin
plugins {
    id("net.fabricmc.fabric-loom") version "1.17-SNAPSHOT"
}

dependencies {
    minecraft("com.mojang:minecraft:26.2")
    // No mappings(...) declaration. There is nothing to remap, and declaring a mapping
    // source makes Loom fail during setup looking for files that do not exist.
    implementation("net.fabricmc:fabric-loader:0.19.3")
    implementation("net.fabricmc.fabric-api:fabric-api:0.156.0+26.2")
}
```

Two further 26.2 changes that affected this project:

- **Loaded chunks cannot be enumerated.** `ChunkMap.getVisibleChunkIfPresent` is
  protected. Lag Radar tracks chunks from Fabric's `ServerChunkEvents`, and additionally
  folds in any chunk holding an entity — spawn chunks load before a mod initialises, so
  their load events are never seen, and without that fallback a farm in a spawn chunk is
  invisible to the census.
- **Integer operator levels are gone**, replaced by `PermissionSet`. The vanilla fallback
  checks `Permissions.COMMANDS_GAMEMASTER` and `COMMANDS_ADMIN`, the old levels 2 and 3.
  `fabric-permissions-api` is still used when present, resolved reflectively so it is not
  a build dependency.

Roughly 90% of Lag Radar is platform-agnostic — sampling, detection, hotspot scoring,
incidents, text and the whole command tree live in `lagradar-core`, which compiles against
no Minecraft API at all. A build check fails if a platform import ever leaks in. Both
platforms therefore produce identical output by construction rather than by discipline.

## NeoForge

Not implemented, and not currently planned for a specific release. The `PlatformBridge`
SPI was designed with a third platform in mind, so it remains a realistic addition.

## Folia

Untested. Lag Radar checks Paper's regionised-threading APIs
(`isGlobalTickThread`, `isOwnedByCurrentRegion`) where relevant, but a region-threaded
server changes what "tick time" even means, and until that has been thought through
properly and tested, Folia is not claimed as supported.
