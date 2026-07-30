# Permissions

Every node defaults to **operator only**. Lag Radar never broadcasts alerts to ordinary
players.

| Node | Grants | Default |
|---|---|---|
| `lagradar.use` | `status`, `perf`, `worlds`, `help` | op |
| `lagradar.hotspots` | `hotspots`, `entities` | op |
| `lagradar.inspect` | `inspect` | op |
| `lagradar.incidents` | `incidents` | op |
| `lagradar.report` | `report` | op |
| `lagradar.alerts` | receives lag alerts in chat | op |
| `lagradar.reload` | `reload` | op |
| `lagradar.admin` | implies every node above | op |

## Why they are split up

So you can give someone visibility without giving them everything:

- **`lagradar.use`** is the "let me look" permission. Safe to hand to any staff member.
- **`lagradar.hotspots`** is separate because entity breakdowns reveal build locations,
  which on some servers is information you would rather not spread.
- **`lagradar.inspect`** is separate because it is the one operation that is *not*
  time-budgeted. It scans a chunk fully and immediately, on request. That is fine when an
  admin asks for it and less fine if anyone can spam it.
- **`lagradar.report`** is separate because reports contain server and JVM detail.
- **`lagradar.reload`** is separate so a moderator who can read diagnostics cannot change
  thresholds.

## Alerts

Holders of `lagradar.alerts` (or `lagradar.admin`) receive lag alerts in chat. Alerts also
always go to the console, which you can turn off with `alerts.console` in the config.

There is no way to broadcast alerts to everyone, and that is on purpose — telling ordinary
players the server is struggling helps nobody and tends to make a bad evening worse.

## Example: LuckPerms

Give your moderators read-only diagnostics:

```
/lp group moderator permission set lagradar.use true
/lp group moderator permission set lagradar.hotspots true
```

Give a trusted admin everything and the alerts:

```
/lp group admin permission set lagradar.admin true
```

`lagradar.admin` implies the rest, so you do not need to grant them individually.

## Fabric

When Fabric support ships in 1.1.0 it will use the **same node names**, so a LuckPerms
setup will configure Lag Radar identically on both platforms. Where no permissions mod is
installed it will fall back to vanilla operator levels — level 2 to view, level 3 to
reload or administer.
