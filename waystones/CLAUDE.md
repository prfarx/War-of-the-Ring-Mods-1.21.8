# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this subproject.
See the root `CLAUDE.md` for how this fits into the wider repo.

## Project

A Fabric mod for Minecraft 1.21.8 (Yarn mappings, Java 21) adding placeable waystones with a
config-defined named teleport network. `README.md` documents the player/admin-facing commands and
config schema; don't duplicate it here.

**Server-only, vanilla-client compatible.** `fabric.mod.json` declares `"environment": "server"` —
there is no client sourceset and there must never be one. This is not just a policy: it's why the
waystone's visuals are built the way they are (see below). A player with a stock vanilla client can
join a server running this mod and see and use waystones normally.

## Commands

```powershell
.\gradlew.bat :waystones:build          # from the repo root; jar lands in build/libs/
.\gradlew.bat :waystones:runServer      # dedicated server in run/ for manual testing
```

There is no test suite and no linter. `build` is the only correctness gate.

## Architecture

### The waystone has no custom block or item registry entry

A vanilla client can only render block/item ids it already knows. Registering a new `Block` would
require the mod client-side too. So a placed waystone is **not** a custom block: its real world
blocks are a column of `WaystoneStructure.HEIGHT` `barrier` blocks stacked up from `pos` (for
collision and as the thing a player right-clicks), topped with vanilla display entities — decorative entities that render an arbitrary
vanilla block/text at an arbitrary position/scale. The visible body is a wall block and a slab, both
`block_display` (so each keeps its real block shape rather than an item's icon model, at their normal
1x size), and the "rune band" is a regular-block `block_display` wrapped by 4 `text_display` entities
— one per side — showing that skin's config-defined rune text in its config-defined color. None of
this requires a resource pack or a mod on the client.

Because the barriers sit above the stored `pos`, `WaystoneState`'s `(dimension, pos)` index carries
**every** position the structure occupies, not just its base — so anything resolving a waystone from
a clicked/broken `BlockPos` (`WaystoneEvents.onUseBlock`, `onBreakAttempt`) is a single
`WaystoneState.at` call. Change `WaystoneStructure.HEIGHT` and the index follows automatically.

`waystone/WaystoneStructure` builds/tears down this entity group. Because `DisplayEntity`'s own
setters (`setTransformation`, etc.) are private, parts are spawned by handing
`EntityType.loadEntityWithPassengers` a hand-built NBT compound (`id`, `transformation`, plus
`block_state` for `block_display` or `text`/`billboard`/`background` for `text_display`) — exactly
what the equivalent `/summon` command does internally. This is the *only* public entry point for
this; don't try to construct/mutate a display entity directly from outside its package.
`transformation` NBT is not statically checked —
Minecraft's codec silently discards the whole compound (falling back to an untransformed default) if
any of its four fields (`translation`, `scale`, `left_rotation`, `right_rotation`) is missing, so a
mistake here only surfaces as a `Serialization errors` warning in the server log, not a compile error
or an exception. Always place a test waystone and check the log after touching this code.

A `Waystone`'s persisted record stores the UUIDs of every entity its structure spawned
(`Waystone.displayEntities`), so removal never has to re-derive the layout — it just discards those
entities and clears both barriers.

### Skins are config-defined, not hardcoded

`WaystoneSkin` is a registry (`WaystoneSkin.load(Config)`, called once at startup after `Config.load()`),
not an enum — every skin's block ids (`base`/`wall`/`slab`) and rune-band appearance (`runeText`,
`textColor`) live in `Config#skins`, seeded with 7 defaults on first run and freely editable; adding a
new entry to that map adds a new skin with no code change.

### Persistence

`WaystoneState` is a single, server-wide `PersistentState` (pinned to the overworld save, like
`reinforcedclaims`'s `FellowshipState`/`InviteState`) because a waystone's name must be globally
unique and the config's connection graph references names across dimensions freely — there's no
reason to split it per-dimension. Keyed by lowercased name in a `LinkedHashMap`, with a
non-serialized `(dimension, pos) -> name` index for O(1) right-click lookups, rebuilt on load.
Mutate only through `WaystoneState.put`/`remove` so that index stays correct, and see
`reinforcedclaims/CLAUDE.md`'s persistence section for why maps are serialized as they are.

### Teleport network is config-defined

Unlike the original datapack (any waystone is a valid destination from any other), this mod uses a
**directed connection graph** from config: from waystone A, waystone B is offered as a destination
only if config lists `A -> B` and B is named. See `config/Config.java` and
`teleport/TeleportService.java`.

### GUI

Same two vanilla-screen-handler tricks `reinforcedclaims/gui` uses, reimplemented here independently
(no shared source between the two subprojects): `gui/NamePromptScreen` is an `AnvilScreenHandler`
used purely as a text-input box (rename flow, permission-level-4 only), and `gui/TravelMenu` is a
`GenericContainerScreenHandler` chest listing valid destinations, with every click intercepted so
nothing in it is a real item. Both are vanilla screen-handler types, so a vanilla client renders them
correctly with no mod installed.

## Conventions

Same as `reinforcedclaims`: actionbar messages (`sendMessage(text, true)`) for interaction feedback,
chat (`false`) for command output; waystone names are compared and stored case-insensitively.
