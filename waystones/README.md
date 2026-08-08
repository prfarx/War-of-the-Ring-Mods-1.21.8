# Waystones (Fabric 1.21.8)

A Fabric mod adding placeable waystones with a config-defined named teleport network. Runs entirely
on the server — works on a dedicated server with no client install needed, and in singleplayer.

## Placing a waystone

Only operators (permission level 4) can place or remove waystones. Get one with
`/waystone give <skin> [player]` (skins: `andesite`, `deepslate`, `mossy`, `nether`, `prismarine`,
`sand`, `tuff` by default — see `skins` below), then right-click a block face to place it.

A freshly placed waystone has no name yet, and an unnamed waystone can't be traveled to or from.
**Shift-right-click** it as an operator to open a rename prompt (a vanilla anvil-style text box).
You can rename it again later the same way.

## Traveling

Right-click a named waystone to open its travel menu, and to *discover* it (players must discover a
waystone at least once before it appears as someone else's destination). The menu only lists
waystones that are:

1. listed in `config/waystones.json` as a valid destination **from this waystone**, and
2. already discovered **by you**.

Traveling may cost experience levels and puts you on a short cooldown, both configurable below.

## Admin commands

All under `/waystone`, all permission level 4:

- `/waystone give <skin> [player]` — get a waystone-placer item.
- `/waystone list` — every placed waystone, named or not, with its position.
- `/waystone remove <name>` — deletes a waystone and its structure.

## Config (`config/waystones.json`)

```json
{
  "xpCost": 1,
  "tpCooldownSeconds": 5,
  "waystoneConnections": {
    "bree": ["rivendell", "weathertop"],
    "rivendell": ["bree"]
  }
}
```

- `xpCost` — flat experience levels charged per teleport (creative-mode players are never charged).
  `0` disables the cost.
- `tpCooldownSeconds` — seconds a player must wait between teleports. `0` disables the cooldown.
- `waystoneConnections` — **directed** graph of valid destinations by waystone name (matched
  case-insensitively). `"bree": ["rivendell"]` lets travelers *at* Bree go *to* Rivendell; it does
  not by itself allow the reverse trip — list `"rivendell": ["bree"]` too for a round trip. Renaming
  a waystone in-game does not rename it in this file — update the config to match.
- `skins` — every waystone skin, keyed by id. Each entry has `base`/`wall`/`slab` (block ids) and
  `runeText`/`textColor` (the rune band's text and its `#RRGGBB` color). A block id may be a bare
  vanilla name (`andesite`, assumed to be in the `minecraft` namespace) or a namespaced modded block
  (`create:brass_block`); an id no loaded mod provides falls back to a barrier. Edit an existing
  entry to restyle that skin, or add a new key to add a new one — no code change needed.

## Credits

The waystone's block-stack-and-display-entity visual technique was originally inspired by
KawaMood's `pk_waystones` datapack. The per-material look is now entirely config-defined.
