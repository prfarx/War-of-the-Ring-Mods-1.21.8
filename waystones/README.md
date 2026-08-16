# Waystones (Fabric 1.21.8)

Server-side placeable waystones with a config-defined teleport network.

## Commands

| Command | Effect |
| --- | --- |
| `/waystone give <skin> [player]` | get a waystone-placer item (op 4) |
| `/waystone list` | list every placed waystone and its position (op 4) |
| `/waystone remove <name>` | delete a waystone and its structure (op 4) |

## Interactions

| Action | Effect |
| --- | --- |
| Right-click a block face with a placer | place a waystone (op 4) |
| Shift-right-click a waystone | rename it (op 4) |
| Right-click a named waystone | open its travel menu |
| Break a waystone | remove it (op 4) |

## Config (`config/waystones.json`)

| Key | Effect |
| --- | --- |
| `xpCost` | experience levels per teleport; `0` disables |
| `tpCooldownSeconds` | seconds between teleports; `0` disables |
| `waystoneConnections` | directed graph of `name -> [destinations]` |
| `skins` | per-skin `base`/`wall`/`slab` block ids, `runeText`, `textColor` |

## Build

```
./gradlew :waystones:build
```
