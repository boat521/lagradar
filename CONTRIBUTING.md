# Contributing to Lag Radar

## Building

Requires **JDK 25**. Minecraft 26.2 needs it and `paper-api` is compiled to bytecode 69,
so an older JDK cannot build this project.

```bash
./gradlew build
```

That compiles both modules, runs the test suite, and produces
`lagradar-paper/build/libs/lagradar-paper-1.0.0.jar`.

## Architecture in one minute

```
lagradar-core     all the intelligence. No Minecraft dependency whatsoever.
lagradar-paper    a thin adapter: bridge, renderer, command registration.
```

`lagradar-core` holds sampling, detection, hotspot scoring, incidents, configuration,
reports, the text model **and the whole command tree**. It compiles against no Bukkit,
Paper, Minecraft, Fabric or Adventure type. A Gradle task (`checkCorePurity`) fails the
build if such an import ever appears.

Two payoffs: the diagnostic engine is fully testable without a server, and a new platform
is one adapter rather than a rewrite.

## The rules that matter

These are not style preferences — breaking them breaks the product.

**1. Never claim causation.** Lag Radar observes. Every reason carries an
`EvidenceGrade` (`OBSERVED`, `CORRELATED`, `KNOWN_PATTERN`) and the wording must match it.
`CausalLanguageTest` sweeps hundreds of generated strings and fails on phrases like
"caused by" or "due to". If it fails, the wording is wrong, not the test.

**2. `UNKNOWN` is a valid answer.** When nothing clears the evidence bar, say so and point
at a profiler. Never promote the largest number to fill the gap. Two scenario tests exist
to enforce this and must not be weakened to make an implementation pass.

**3. Nothing expensive on the tick path.** Tick recording must not allocate. Anything that
scans must be time-budgeted and resumable. If you add per-tick work, prove its cost.

**4. Time is injected.** Core takes `LongSupplier` clocks and never calls
`System.currentTimeMillis()` or `nanoTime()` directly, so every test is deterministic.

**5. Only advertise what is tested.** A Minecraft version goes in the supported list after
it has actually been booted and exercised, not because it ought to work.

## Testing

```bash
./gradlew :lagradar-core:test
```

`FakePlatformBridge` and `EngineHarness` run the real engine over a simulated server on
controllable time, so a ten-minute lag scenario runs in milliseconds. Prefer adding a
scenario test over a unit test when the behaviour is about how components interact — the
scenario suite caught four bugs that unit tests missed.

## Adding a platform

Implement `PlatformBridge`, a `SourceAdapter`, and a text renderer that maps `LrText` to
the platform's component type. Register the shared command tree. Do not reimplement
diagnostics, formatting, or command handling — if you find yourself needing to, the SPI is
missing something and that is the thing to fix.

## Before opening a pull request

- `./gradlew build` passes.
- New behaviour has a test.
- If you touched anything user-facing, check the rendered output by eye. Reading real
  output caught five defects that a green test suite did not.
