# Permissions

Four nodes. Every one defaults to **operator only**, and Lag Radar never broadcasts alerts
to ordinary players.

| Node | Grants | Default |
|---|---|---|
| `lagradar.use` | `/lr`, `info`, `here`, `history` | op |
| `lagradar.report` | `report` | op |
| `lagradar.alerts` | receives lag alerts in chat | op |
| `lagradar.admin` | `reload`, and implies everything above | op |

## Why only four

An earlier version had eight, which meant an owner had to read documentation to work out
how to let a moderator look at the TPS. The split that actually matters is between
**looking**, **sharing server detail**, and **changing settings**.

- **`lagradar.use`** is the "let me look" permission. Safe for any staff member.
- **`lagradar.report`** is separate because reports contain server and JVM detail.
- **`lagradar.admin`** is separate so a moderator who can read diagnostics cannot change
  thresholds.

## Alerts

Holders of `lagradar.alerts` (or `lagradar.admin`) receive alerts in chat. Alerts always
also go to the console, which `alerts.console` can turn off.

There is no way to broadcast alerts to everyone, on purpose — telling ordinary players the
server is struggling helps nobody and tends to make a bad evening worse.

## Paper

Declared in `paper-plugin.yml`. Works with LuckPerms and every standard permission plugin.

```
/lp group moderator permission set lagradar.use true
/lp group admin permission set lagradar.admin true
```

`lagradar.admin` implies the rest, so you do not grant them individually.

## Fabric

Fabric has no permission system of its own, so Lag Radar uses
**`fabric-permissions-api`** when a permissions mod such as LuckPerms provides it — with
the **same four node names**, so one LuckPerms setup configures both platforms identically.

It is resolved reflectively rather than as a build dependency, so a server with no
permissions mod carries no unresolved references.

Without a permissions mod, it falls back to vanilla permissions. Note that Minecraft 26
replaced integer operator levels with a permission set, so the equivalents are:

| Lag Radar node | Vanilla permission | Old level |
|---|---|---|
| `use`, `report`, `alerts` | `COMMANDS_GAMEMASTER` | 2 |
| `admin` | `COMMANDS_ADMIN` | 3 |

The startup log states which mode is in use.