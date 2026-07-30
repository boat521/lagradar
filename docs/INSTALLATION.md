# Installation

## Requirements

| | |
|---|---|
| Server | **Paper 26.2** or **Fabric 26.2** |
| Fabric extras | Fabric Loader 0.19.3+ and Fabric API |
| Java | **25 or newer** |
| RAM | No additional allocation needed |

Minecraft 26.2 itself requires Java 25, so if your server runs at all you already have it.

Lag Radar refuses to start on other Minecraft versions and will tell you why in the
console. See [COMPATIBILITY.md](COMPATIBILITY.md) for the reasoning.

## Steps

**Paper**

1. Download `lagradar-paper-1.0.0.jar`.
2. Put it in `plugins/`.
3. Restart. Config is written to `plugins/LagRadar/config.yml`.

**Fabric**

1. Download `lagradar-fabric-1.0.0.jar`.
2. Put it in `mods/`, alongside Fabric API.
3. Restart. Config is written to `config/lagradar/config.yml`.

Both files are fully commented. A clean restart is what has been tested.

## Confirming it works

Run:

```
/lagradar
```

You should see the status screen. Immediately after startup a couple of lines will say
`Collecting history...` and `Counting entities...` — that is expected. Give it about
20 seconds for the first entity census, and around five minutes before the learned
baseline is trusted.

## Do I need to configure anything?

**No.** The defaults are chosen to suit every server type, and Lag Radar learns your
server's own normal tick time rather than relying on fixed numbers. Install it and leave
it alone.

Come back to [CONFIGURATION.md](CONFIGURATION.md) only if it turns out too chatty or not
sensitive enough for your server.

## Who can use it?

By default, **operators only** — every permission defaults to op. Lag Radar never
broadcasts alerts to ordinary players.

To let non-op staff view diagnostics, grant `lagradar.use` (and `lagradar.hotspots` for
the investigation screens) through LuckPerms or whichever permission plugin you use. See
[PERMISSIONS.md](PERMISSIONS.md).

## Files it creates

```
plugins/LagRadar/       (Paper)
config/lagradar/        (Fabric)
├── config.yml          your settings, commented
├── incidents.json      recorded lag history, bounded
└── reports/            reports you generate with /lr report
```

Nothing else, and nothing outside that folder.

## Uninstalling

Delete the jar. Optionally delete `plugins/LagRadar/`. Lag Radar changes nothing about
your world, so there is nothing to undo.

## Does it phone home?

No. Lag Radar makes **no outbound network connections at all** — no usage statistics, no
update checks. The only network feature is an optional Discord webhook that does nothing
until you paste a URL into the config yourself.

## Troubleshooting

**"has not started, because it has only been tested on Minecraft 26.2"** — you are running
a different Minecraft version. This is intentional; see
[COMPATIBILITY.md](COMPATIBILITY.md).

**The console shows `?????` instead of graphs** — your console cannot render block
characters. Lag Radar detects this and falls back to ASCII automatically; if you still see
question marks, your terminal is reporting a UTF-8 encoding it cannot actually display. In
game the graphs render correctly regardless.

**`/lagradar` says unknown command** — the plugin did not load. Check the console at
startup for a Lag Radar line, and confirm you are on Paper 26.2 with Java 25.

**Everything reads 0 or "still counting"** — Lag Radar has been running for less than
about 20 seconds. Wait for the first census.
