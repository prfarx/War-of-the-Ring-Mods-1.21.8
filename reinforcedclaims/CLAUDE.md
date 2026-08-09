# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project

A Fabric mod for Minecraft 1.21.8 (Yarn mappings, Java 21) implementing block reinforcement,
territory claims, and intrusion logging. Runs entirely server-side — there is no client sourceset
and no client-only code, despite `splitEnvironmentSourceSets()` in the build script.

`README.md` documents the player-facing mechanics, the full `/fs` and `/clm` command trees, and the
config schema. Read it before changing gameplay behavior; don't duplicate it here.

## Commands

```powershell
.\gradlew.bat build          # compile + remap; jar lands in build/libs/  (./gradlew on Linux/macOS)
.\gradlew.bat runServer      # dedicated server in run/ — the realistic test environment
.\gradlew.bat runClient      # client, for singleplayer testing of the menus
.\gradlew.bat clean build
```

There is no test suite and no linter. **`build` is the only correctness gate**, and mixins in
particular cannot be validated any other way — they only fail at apply time with Minecraft on the
classpath. Always run a build after touching `src/main/java/dev/reinforcedclaims/mixin/`.

Version/dependency knobs live in `gradle.properties`, not `build.gradle`.

## Architecture

### Two overlapping protection systems

1. **Reinforcement** — per block, works anywhere. Owner + shared fellowships + HP, stored per position.
2. **Claims** — an area claim: the configured claim block on a configured resource block, giving
   a `2x+1` square column (any Y) whose tier comes from the resource block.

`ClaimManager` is the single authority for both. `canInteract()` encodes the precedence rule the
rest of the mod depends on:

> An **explicit** reinforcement (one with an owner) overrides any claim covering that block.
> Otherwise every covering claim must authorize the player.

`ProtectionManager` is only a thin accessor for the persistent stores — access logic does **not**
live there despite the name.

### Explicit vs. base reinforcements

`Reinforcement.isExplicit()` (owner present) is the load-bearing distinction:

- **Explicit** — created by auto-reinforce on placement. Persisted, owns its own access rules.
  One made *inside a claim* is owned by the **claim's owner**, not the placer, who instead gets a
  full-category grant on it — same rule as a claim overlapping another claim. Both are gated on the
  placer holding every `InteractionType` in the covering claim, but they refuse differently: a
  reinforcement is stopped at `place` HEAD (the material would otherwise be spent), a claim lets the
  block place and just never records a claim. Every `FAIL` out of a placement or use path must call
  `playerScreenHandler.syncState()` — the client has already predicted the placement.
- **Base** — owner empty, materialized lazily by `onBreakAttempt` when a claim-covered block is
  first chipped, purely to carry HP. Access still governed by the claim; **deleted on chunk
  unload**, while explicit records are only healed back to full.

`INFINITE = -1`; test with `Reinforcement.isInfinite(hp)` (`hp < 0`), never `== -1`. The same
sentinel means "unbreakable" for tier `defaultHealth` and for reinforcement materials in config.

### Multi-block objects

A reinforcement is per position, but a door or statue is one object. `util/MultiBlock.parts()`
resolves the positions an object occupies (vanilla `half`/`part` states → `compat/`'s Middle-earth
layouts → config `multiBlocks` groups), and `ClaimManager`'s `putParts`/`removeParts` write **one
identical record to every part**. Anything that creates, damages, edits or drops a reinforcement
must go through them — a per-position `store.put`/`store.remove` on one part of an object leaves
the rest disagreeing with it. Resolve parts *before* the block breaks: once it's air the shape is
gone.

### Persistence

All state is vanilla `PersistentState` reached through `PersistentStateManager`, with a `Codec` and a
`PersistentStateType` constant per class:

| Store | Scope |
| --- | --- |
| `ReinforcementState`, `ClaimState` | **per dimension** — `world.getPersistentStateManager()` |
| `FellowshipState`, `InviteState` | **server-wide** — deliberately pinned to the overworld save |

Position-keyed maps are serialized as a list of `{pos, data}` entries and rebuilt on load (NBT has
no non-string map keys) — follow that pattern for any new keyed store. Every mutation must call
`markDirty()`; batched loops set a `dirty` flag and call it once.

In memory both stores key on the **packed `BlockPos.asLong()`** in fastutil `Long2Object` maps, not
on `BlockPos` objects: `ReinforcementState` holds hundreds of thousands of records on a busy server,
where a key object plus a boxed chunk key outweighs the records. `get`/`put`/`remove` take either
form; prefer the `long` overloads when you already have one, and only materialize a `BlockPos` for
something that actually needs one — the access, boundary and snitch scans all stay packed end to
end. Iterate a whole store with `fastIterator()`, whose entry object is reused: never retain it, and
snapshot keys before mutating mid-iteration.

### Two non-serialized indices per store

Both stores carry the same pair, rebuilt on load because loading goes through `put`:

| Index | Answers | Used by |
| --- | --- | --- |
| `candidatesAt(x, z)` / `inChunk(cx, cz)` | what is near this position | every access check, the overlay, chunk validation |
| `grantingTo(fellowshipId)` | which records grant to this fellowship | `pruneStaleGrants` |

`pruneStaleGrants` goes through the second one, so repairing grants after a kick, leave, disband or
faction change costs what those fellowships actually touched rather than a walk of every record in
every dimension. **Anything that removes a member from a fellowship must pass that fellowship's id**,
or grants naming it survive until the chunk next cycles through `pruneChunk`. Records it does reach
are still repaired in full — every grant whose fellowship the owner has left goes, not just the ones
named in the call.

Both indices are maintained inside `put`/`remove`, which is why nothing may write to the backing maps
directly. Note the asymmetry in `put`: the chunk index only changes when a position is new, but the
fellowship index reindexes on **every** put, since a replacement record can carry different grants.

`ProtectionModes` (op bypass, per-player reinforce mode) and `AccessLocks` (who currently has a
target's permissions open for editing) are deliberately **transient** — `ConcurrentHashMap`s, never
saved, cleared on disconnect.

### Events vs. mixins

Fabric API events are used wherever one exists (`event/ProtectionEvents` for break/use/chunk-unload/
disconnect, `event/ClaimEvents` for the tick scan and break teardown). The four mixins exist only
where Fabric has no hook:

- `BlockItemMixin` — player placement: anti-pillar at HEAD, claim creation / snitch linking at RETURN
- `ExplosionImplMixin` — removes protected blocks from blasts outright (no chipping)
- `PistonHandlerMixin` / `DispenserBlockMixin` — indirect placement across a claim edge
- `ServerWorldMixin` — `updateListeners`, the only place every block change passes through; marks a
  `/clm view` scene stale so the overlay can redraw on demand instead of on a timer
- `middleearth/LargeDoorBlockMixin` — a large door clears and re-lays itself when it swings, so the
  reinforcement records have to move with it

New mixins must be registered in `src/main/resources/reinforcedclaims.mixins.json`, or
`reinforcedclaims.middleearth.mixins.json` for the compile-only ones. The targeted methods (`place`,
`calculatePush`, `dispense`, `destroyBlocks`, `updateListeners`, `onUse`) are the most mapping-sensitive part of the mod
on a Minecraft version bump — check <https://linkie.shedaniel.dev> when one stops applying. The
Middle-earth config is `"required": false`, so a mixin that stops applying there fails **silently**.

### Config

`Config` is a Gson-mapped POJO of public fields loaded once at init from `config/reinforcedclaims.json`,
reachable via the `Config.get()` singleton. Loading is defensive: every field is null/empty-checked
and falls back to a default, since users hand-edit the file. Blocks, tiers, and reinforcement
materials are all referenced as string ids resolved through `Registries` at use time — never
hardcode a `Blocks.*`/`Items.*` constant where config already exposes the choice.

### GUI

`gui/` is not client code. Both menus are server-driven `SimpleNamedScreenHandlerFactory` chest
inventories built from decorative stacks in `Menus` (double chest, bottom row reserved for page
arrows); every click is intercepted, so nothing there is ever a real item.

## Conventions

- Player-facing feedback is `Text.literal(...).formatted(Formatting.X)` sent as an actionbar message
  (`sendMessage(text, true)`) for interaction feedback, chat (`false`) for command output.
- Fellowship names are compared and stored case-insensitively via `toLowerCase(Locale.ROOT)`.
- Fellowship lookups that fail — nonexistent fellowship vs. one you're not in — must return the *same* "Unknown
  fellowship" response, so the menus can't be used to enumerate other players' fellowships.
- Managers and utility classes are `final` with a private constructor and static methods.
