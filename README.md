# Reinforced Claims (Fabric 1.21.8)

A Fabric mod for Minecraft 1.21.8 that adds block reinforcement, territory claims, and intrusion
logging (snitches).

Runs entirely on the server. Works on a dedicated server (no client install needed) and in
singleplayer.

## Two protection systems

**Reinforcement (per block, works anywhere).** Turn on reinforce mode with `/clm reinforce`, then
place a block while holding a reinforcement material in your **off hand** and the placed block
becomes reinforced, using up one item: `minecraft:stone` gives 32 HP, `minecraft:iron_nugget` gives
64 HP, `minecraft:netherite_ingot` gives **infinite** HP (all configurable). A reinforced block is
**private** to you by default. Other players have to break through its HP, one point per break
attempt. Share it by looking at it and running `/clm assign` (a menu of your fellowships, by rank) or
`/clm assign <player>`, then granting them categories in `/clm manage`.

**Claims (an area).** Place the configured **claim block on a resource block** (either order works)
to claim a square area. The claim block is a **Bone Block by default** (configurable). The resource
block decides the tier (by default: iron → BASIC size 8, gold → TOWN size 16, diamond → CITY size
32, netherite → FORTRESS size 32 and **unbreakable**). Inside a claim, non-members can't place,
break, open, or blow up anything, and every block gets that tier's default HP (16 by default;
infinite for netherite), created the first time it's interacted with. Share a claim the same way as
a block — look at the claim block and run `/clm assign`, then `/clm manage`.

Reinforcing a block by hand **overrides** the claim for that one block. That's how you set
finer-grained permissions inside your own claim.

## Reinforcement details

- **Reinforce mode:** `/clm reinforce` toggles individual block reinforcement for you. While off,
  reinforcement materials do nothing. Per-player, resets on disconnect.
- **The two flows are told apart by your off hand**, so materials that are also placeable blocks
  can be used for either without ambiguity:
  - **Auto-reinforce on placement** — block in your main hand, **material in your off hand**: the
    placed block is reinforced and one material is used up.
  - **Right-click to reinforce** — material in your main hand, **off hand empty**: right-clicking
    an already-placed block reinforces it, if it isn't explicitly reinforced already and you're
    allowed to build there. Consumes the right-click, so the material isn't placed.
- Both require reinforce mode on; with it off, neither happens and no material is consumed.
- **Inside a claim, reinforced blocks belong to the claim.** You may only reinforce there if the
  claim grants you **every** permission category — otherwise the placement is cancelled outright,
  so the block and material stay in your hands. When allowed, the reinforcement is **owned by the
  claim's owner**, and you're added as a grantee with every category on. Outside any claim, you own
  what you reinforce.
- **Regeneration:** when a chunk unloads, reinforced blocks reset to full HP, and claim-default HP
  records are dropped.

### Multi-block objects

Things that occupy more than one block — a door, a bed, a statue, a Middle-earth gate — are
reinforced as **one object**. Reinforcing any part reinforces all of them, for **one material**
whatever its size; they share one owner, one grant list and one HP pool, so chipping either half of
a door counts the same; and breaking any part clears the whole object's records, so nothing is left
protecting empty air. Sharing it with `/clm assign` and `/clm manage` applies to all of it too — you
can't end up able to open a door's top half but not its bottom.

What counts as one object:

- **Anything built on the vanilla `half`/`part` block states** — doors, tall plants and flowers,
  beds, and every modded block that reuses them. In Middle-earth that covers statues, spikes,
  drooping icicles and its tall flowers. A stack of doors or a row of beds is *not* merged: only the
  neighbour the object actually extends into is taken.
- **Middle-earth's large doors** (every `LargeDoor` and `LargeThickDoor` size, up to 10×5),
  **artisan tables** and **forges**, which use their own block states. A large door swings by
  clearing itself and laying itself out again along a different axis, so its reinforcement is moved
  with it when it opens or closes.
- **Anything named in the `multiBlocks` config groups** (see [Config](#config)) — for mods this
  doesn't know about.

If a multi-block straddles a claim's edge, reinforcing it needs every permission in **all** the
claims it reaches into, not just the one over the part you clicked.

### Sharing access

Reinforced blocks and claims share one access model, edited with the same commands — look at the
reinforced block or the claim block first.

- **Adding a grantee:** `/clm assign <player>` adds a player. Bare `/clm assign` opens a chest menu
  of the fellowships you're in — click one to add it. No way to *name* a fellowship here: display
  names aren't unique, so pointing at one is the only unambiguous way to say which you mean. Either
  way this only puts them on the list; **it grants nothing on its own.** The owner, a grantee with
  **MODIFY_PERMISSIONS**, or bypass can do it.

  Each fellowship gets **one row per rank scope** — the whole fellowship, Member and above, Guide
  and above, Owner (and Administrator, in a faction) — so you can add it already narrowed instead of
  adding it wide and cycling it down in `/clm manage`. Scopes the block or claim **already lists are
  left out**.

  You can only assign a fellowship **the owner is in** (any role, Guest included) — normally that's
  you. Bypass widens the menu to every fellowship on the server, but not this rule: the owner still
  has to be a member.

  There is no `unassign` command. Revoking is a button in `/clm manage`.
- **Granting permissions:** `/clm manage` opens a chest menu with one row per grantee — their icon
  on the left, a toggle button for each of the seven categories, and a revoke button on the right.
  A fellowship added whole reaches **every member**; clicking its icon narrows it one rank at a
  time — every member → Member and above → Guide and above → Owner (→ Administrator, in a faction)
  — and wraps back round, skipping any scope another row already holds. Seniority inherits, so a
  grant opened to Members also reaches the Guides and Owner above them. The same fellowship can sit
  on several rows at different ranks, and somebody matching more than one gets the union of them.
  Categories are **PLACE_BREAK**, **CONTAINER**, **DOOR**, **REDSTONE**, **ENDERCHEST**,
  **OTHER_INTERACT**, and **MODIFY_PERMISSIONS**. Every right-click is sorted into one of the first
  six by the block itself (ender chests, doors/trapdoors/fence gates,
  buttons/levers/repeaters/daylight detectors, anything with an inventory, then everything else);
  breaking and placing is always PLACE_BREAK.
- A grantee with every category off stays listed but can't do anything — the state `/clm assign`
  leaves them in.

#### Delegating permissions (MODIFY_PERMISSIONS)

**MODIFY_PERMISSIONS** is the odd one out: no block interaction ever falls into it. It lets somebody
who isn't the owner run `/clm assign` and `/clm manage` on that block or claim — so an owner can
hand day-to-day permission work to a lieutenant without handing over the claim itself. Together with
PLACE_BREAK and the rest it also decides who may reinforce blocks inside a claim or overlap it with
another claim (see below).

- **Granting it turns every other category on**, since it already implies them. Turning it back off
  leaves the others as they are — take them away individually.
- **You can't lock yourself out.** An edit that would revoke *your own* last route to
  MODIFY_PERMISSIONS on that target is refused. The owner and bypassing ops aren't held to this.
- **One editor at a time.** While somebody has `/clm manage` — or the `/clm assign` chooser — open
  on a block or claim, nobody else can manage or assign it; they're told who's editing. The lock is
  dropped when the menu closes or its holder disconnects, and `/clm manage` closes on its own if you
  walk out of reach.
- **Keeping grants honest.** A fellowship grant only lasts as long as **the owner is still in that
  fellowship**. If it's disbanded, or the owner leaves or is kicked out of it, the grant is dropped —
  immediately across every loaded dimension when that membership changes, and again as chunks load
  and unload. Promotion and demotion don't change membership, so they disturb nothing.

## Fellowships & invites

Nobody is added to a fellowship without agreeing to it. The **Invite** button on a fellowship's
roster only sends an invitation — the invited player joins only when they accept it.

Most of what you do to a fellowship, you do by pointing at it: `/fs list` is the way in, its rows
open rosters, and the roster carries the rest.

### Roles

Every member holds one of four roles. Factions add a fifth rank above Owner — see
[Factions](#factions) below.

| Role | Can do |
| --- | --- |
| Owner | Everything: invite, kick, PvP toggle, rename, icon, disband, promote up to Owner (hands the fellowship over) |
| Guide | Invite, kick (Member/Guest only — not the Owner or other Guides), PvP toggle, promote Guest→Member |
| Member | PvP toggle only |
| Guest | Nothing — the default rank a new member joins at |

New members always join as **Guest** when they accept an invite; the owner or a Guide promotes them
from there. Promotion and demotion happen in the roster GUI, not by command: each row you're
privileged to act on shows a green **Promote** button (moves that member up one rank) and,
separately, a **Demote**/**Kick** button (moves them down one rank, or removes them outright once
they're already a Guest). Both apply immediately and refresh the same screen. A button only appears
when it would do something valid: an Owner can promote anyone up to Owner and demote/kick anyone but
themself; a Guide can only promote a Guest to Member and can only demote/kick a Member or Guest.

**Handing over a fellowship.** There's no separate transfer command — it's the top of the same
promotion ladder. A fellowship has exactly one Owner, so when the Owner promotes a **Guide** to Owner
that member takes the fellowship over and the outgoing owner steps down to **Guide**. Promoting a
Guide is the only way to do this: Members and Guests have to be promoted to Guide first.

- **Listing:** `/fs list` opens a chest menu of the fellowships you're in, one per row: its icon
  opens that fellowship's roster; on the right, a green/red **PvP: ON/OFF** button and, for a member
  who isn't the owner, **Leave**. Disbanding is deliberately not here — it lives on the roster
  instead. The owner gets no Leave button; their ways out are handing the fellowship over or
  disbanding it, both on the roster. `/fs list all` *(op 2)* shows the same menu for every
  fellowship on the server.
- **Roster:** clicking a fellowship's icon in `/fs list` opens it: a **◀ Back** button (returning to
  whichever list you came from), the fellowship's icon, and one row per member — owner first, each
  labelled with their role and, when privileged, Promote/Demote/Kick buttons. Along the top it
  carries **Rename**, **Invite** (Guide and above), and **Disband** (Owner, or a faction's
  Administrator), which asks for confirmation first. Every button leaves you back on the roster once
  done, except Disband, which returns you to the list.
- **Renaming and icons:** on the roster, **Rename** opens a text prompt and the **fellowship's own
  icon** is a button — clicking it adopts whatever you're holding, and an empty hand resets it to
  the default. The item is only looked at, never taken. Both are limited to whoever created the
  group: a plain fellowship's Owner, or a faction's Administrator — a faction's **Leaders can't do
  either**. Renaming changes the display name only; the id is untouched. A new name is held to what
  a command argument can carry (letters, digits, `_ - . +`).
- **Sending invites:** the green **Invite** button on the roster, shown to Guides and above. It
  opens a one-line text prompt and invites whoever you type — a prompt rather than a list, since the
  case worth covering is inviting somebody who isn't online. Inviting somebody who already has an
  unanswered invite to the same fellowship **replaces** it rather than being refused.
- **Answering invites:** `/fs invites` opens a chest menu, one row per invite: the inviter's head,
  the fellowship's icon, then a green **Accept** button and a red **Decline** button.
- **Withdrawing invites:** `/fs uninvite` opens the other direction — every invite of yours still
  waiting on an answer, one per row, with a red **Withdraw** button. It lists an invite if you may
  invite to that fellowship at all (Guide and above), regardless of who sent it; a bypassing op sees
  every one on the server. Disbanding a fellowship also cancels all of its invites.
- **Offline players** can be invited by name, as long as the server has seen them before (a
  [restricted faction](#restricting-a-faction-to-a-middle-earth-faction) still checks their faction
  first, online or not). Invites are saved, so they're still waiting after a restart. On login, a
  player is told how many invites they have and can click a link to open `/fs invites`.
- **Removing a member:** the **Demote/Kick** button on their roster row, which removes any member,
  online or not, with no confirmation. The Owner can kick anyone but themself; a Guide can only kick
  a Member or Guest. The owner can't be kicked at all — disband the fellowship instead.
- **PvP:** the green/red **PvP: ON/OFF** button on each `/fs list` row toggles combat damage between
  members of that fellowship. Off by default; Owner, Guide, or Member can change it. Being in two
  fellowships together doesn't stack.

No command can be used to find out the names of other people's fellowships: the menus only ever
list what you may already see, and creating a fellowship never refuses a name for being taken —
see **Names aren't unique** below.

### Names aren't unique

Two groups can both call themselves *Knights*. Creating a fellowship never refuses a name for
being taken, since refusing would reveal a fellowship by that name already exists.

Each fellowship therefore has an **id** of its own: its name, lowercased, plus a short random suffix
(`knights#4f7qb2`). Ids are what grants, invites and the menus actually record, so renaming a
fellowship costs it nothing and duplicating a name is safe.

You never type an id. The one command that still takes a `<name>` to act on — the op-gated
`/fs faction` — opens a **chest menu of the candidates** when a name matches more than one.

### Factions

A **faction** is a fellowship created with `/fs faction <name>`, which is **op 4** only. The
**Create** button on `/fs list` still makes an ordinary fellowship for everyone, ops included.
Everything else — reinforcement sharing, claims, invites, PvP, icons, the menus — works
identically. Only the rank ladder differs:

| Rank | Only in a faction | Can do |
| --- | --- | --- |
| Administrator | yes | Everything an Owner can, plus promote members to Leader — and **only** the Administrator can disband, rename, or change the icon |
| Leader | renamed Owner | Everything an Owner can **except disband, rename and set the icon**; can't create other Leaders |
| Guide / Member / Guest | no | Exactly as in a normal fellowship |

The op who created the faction is its Administrator, and that can't be handed over. The
Administrator promotes a Guide to **Leader**, and unlike a normal fellowship's single Owner slot a
faction can have several Leaders. A Leader who is demoted or kicked goes back down the normal
ladder. In the menus a faction's icon is labelled *Faction* and the Administrator shows in dark red.

#### Restricting a faction to a Middle-earth faction

A trailing `<faction-id>` additionally locks the faction to players who have chosen a particular
in-game faction, e.g.:

```
/fs faction Gondor middle-earth:gondor
```

`<faction-id>` tab-completes from the ids players on this server have actually picked. Once set, the
**Invite** button refuses anyone who is in a different faction or hasn't chosen one at all, and the
check runs again when the invite is accepted.

**The restriction is enforced for as long as it stands, not just at the door.** The moment a player
changes their Middle-earth faction — the starlight phial's onboarding screen, `/faction join`,
`/faction clear`, or an admin doing it for them — they are dropped from every restricted faction they
no longer match, whatever rank they held, and any pending invite that has gone the same way is
withdrawn. They're told in chat which groups they lost and why.

The **Administrator is exempt**, since that rank can't be handed over.

**Rebinding.** Running `/fs faction <name> <faction-id>` against a faction that already exists points
it at the different id instead of creating anything, and `/fs faction <name>` with no id clears the
restriction and reopens it to anyone. A rebind is **retroactive**: every member the new id
disqualifies is removed on the spot (Administrator excepted) and the caller is told how many.

`<name>` must be a faction or a free name — if it's an ordinary **fellowship**, the command refuses
rather than converting it.

This binds to the Middle-earth mod itself, checked **once at server start**:

- **Installed** — the log line `Middle-earth found` confirms it, and the restriction is available.
- **Not installed** — the log says `faction membership gating disabled` and the whole feature is off
  for that run: `/fs faction <name> <faction-id>` is refused, and any faction that already carries a
  restriction stops enforcing it. Factions themselves still work.

Faction data is only ever read, never written. Reads go to the other mod's live state rather than
its save file, so they're always current.

## Claims & snitches

- The claimed area is a square: the claim block plus or minus the tier's size in X and Z, at any
  height. The claim block, the tiers, and their resource blocks are all set in the config.
- Breaking the claim block **or** its resource block destroys the claim (and its snitch and logs).
  Breaking only the jukebox on top just unlinks the snitch and leaves the claim in place.
- **Overlapping claims belong to the claim they overlap.** A new claim whose square touches an
  existing one is only created if that claim grants you **every** permission category — otherwise
  the block places as normal and simply never becomes a claim. Break it and take it back. When
  allowed, the new claim is **owned by the overlapped claim's owner** (the nearest one, if several
  overlap) and you're added as a grantee with every category on.
- **Full explosion immunity:** blocks inside a claim, and any reinforced block, are removed from
  every explosion.
- **Indirect placement:** a piston cannot carry a block across a claim's edge — **out of** one or
  **into** one — and cannot move a **reinforced** block anywhere, even its owner's own. Either way
  the piston simply refuses to extend; nothing is destroyed. A dispenser firing across a claim
  boundary has its action cancelled the same way. Machinery standing inside a claim keeps working
  normally within it: a piston is only stopped by an edge, not by being near one. Pistons have no
  owner to check against, which is why a reinforced block is immovable outright.
- **Naming:** the **name tag** in the `/clm manage` header prompts for a name for the claim (only
  the owner or bypass sees the button); confirming an empty field clears it. A named claim shows its
  name — instead of the generic "your territory" — in its `[Snitch]` entry/exit messages, at the top
  of its snitch log, as the title of its `/clm manage` menu, and on that menu's beacon.
- **Snitch:** put a **Jukebox on top of a claim** (either placement order works) to link it. Every
  linked claim scans its own area every **8 ticks** (configurable), and logs and announces when a
  non-member enters or leaves. The **Snitch Log** button in the `/clm manage` header — shown once a
  jukebox is linked — opens the recent entries as a book, newest first, six to a page.
- **Sharing:** a claim can be shared with any number of fellowships and individual players at once —
  see [Sharing access](#sharing-access) above.
- **Cleaning up orphaned claims:** if a claim's block is removed without breaking it normally
  (`/setblock`, WorldEdit, chunk regeneration), it would otherwise keep protecting its area forever.
  Records are checked whenever their chunk loads or unloads, and dropped if the blocks are gone —
  announced to online ops and written to the server log. Chunks that never unload (spawn,
  `/forceload`) are only checked by running `/clm validate`. **Removing a tier from `claimTiers` in
  the config deletes every claim of that tier** the next time it's checked. Rename or repoint a tier
  instead of deleting it if you still want those claims to work.

## Seeing what's protected (op)

`/clm view` toggles a wireframe around the reinforced blocks near you (showing owner, fellowships,
and HP), covering every chunk your client has loaded — the server's view distance — at once. Turning
it on prints how many things it found.

The wireframe respects walls: edges buried inside solid terrain are hidden. Every visible edge of a
block is drawn, whichever way you happen to be facing, so turning on the spot never redraws anything.
A claim's own block, resource block and snitch are the exception — they draw straight through
whatever has been built around them, so you can always find the claim you are standing in.

Claim boundaries are drawn for the nearest claims first, over a 32-block band above and below you;
so are reinforced blocks. That claim structure, and the marker ring over the claim's footprint,
ignore the band — they are landmarks. Terrain that hasn't been loaded is never generated just to
draw the overlay.

The overlay redraws only when something it is drawing moves: you cross a chunk boundary, you climb
or drop 8 blocks, or a block changes inside the window. Redraws are at least 4 ticks apart and send
only what's changed, so standing still in an unchanging world costs nothing at all.

Everything is sent to you alone as display entities, so nobody standing next to you can see your
reinforcements. Shared edges are combined, so a 10×10 reinforced wall draws as 22 lines instead of
1,200. Each line is four thin coloured panels — two crossing planes, each doubled so it is visible
from either side — and one viewer holds at most 1,024 panels at a time, so roughly 256 lines. Turn it
off with a second `/clm view`, or on disconnect.

## Commands

There are two roots: `/fs` (fellowships, alias `/fellowship`) and `/clm` (blocks and claims, alias
`/claim`).

### `/fs` — fellowships

| Command | Effect |
| --- | --- |
| `/fs faction <name> [<faction-id>]` | *(op 4)* create a [faction](#factions), optionally restricted to one Middle-earth faction — or rebind/clear the restriction on one that already exists |
| `/fs list` / `list all` | chest menu of your fellowships, a **Create** button, and per-row roster/PvP/leave buttons (`all` is op 2, every fellowship) — the way into a roster, and from there renaming, icons, invites, ranks, kicks and disbanding |
| `/fs invites` | chest menu to accept or decline the invites you've been sent |
| `/fs uninvite` | chest menu of the invites you've sent that are still unanswered, each with a Withdraw button (Guide and above) |
| `/fs bypass` | *(op 4)* the same toggle as `/clm bypass`; reaches fellowships you aren't in |

Gone, and where each went: `/fs create` → the **Create** button on `/fs list`; `/fs info` → click a
fellowship in `/fs list`; `/fs invite` → the **Invite** button on the roster; `/fs icon` → click the
roster's icon; `/fs pvp` → the **PvP** button on each `/fs list` row.

### `/clm` — blocks and claims

`assign`, `manage`, and `name` act on the block or claim block you're **looking at**.
`reinforce`, `bypass`, and `view` are per-player toggles that reset on disconnect; `validate` is
server-wide.

| Command | Effect |
| --- | --- |
| `/clm reinforce` | toggle your individual block reinforcement mode (off = materials do nothing) |
| `/clm assign` | chest menu of your fellowships, one row per rank scope not already on the looked-at block/claim; click one to add it, with no categories yet (owner or MODIFY_PERMISSIONS) |
| `/clm assign <player>` | add an individual player the same way (owner or MODIFY_PERMISSIONS) |
| `/clm manage` | chest menu to turn the seven permission categories on or off per grantee, or revoke them, plus **Name** (owner only) and **Snitch Log** in its header; one editor at a time, closes when you walk away |
| `/clm bypass` | *(op 4)* toggle protection bypass — opens every other player's claims and fellowships at once |
| `/clm view` | *(op 2)* toggle the protection overlay — reinforcement wireframes and claim boundaries |
| `/clm validate [all]` | *(op 2)* drop claim records whose blocks are gone — loaded chunks, or `all` to sweep the whole map |

## Config

`config/reinforcedclaims.json` (written with defaults on first run):

```json
{
  "snitchPingIntervalTicks": 8,
  "claimBlock": "minecraft:bone_block",
  "defaultFellowshipIcon": "minecraft:shield",
  "claimTiers": {
    "BASIC":    { "size": 8,  "block": "minecraft:iron_block",      "defaultHealth": 16 },
    "TOWN":     { "size": 16, "block": "minecraft:gold_block",      "defaultHealth": 16 },
    "CITY":     { "size": 32, "block": "minecraft:diamond_block",   "defaultHealth": 16 },
    "FORTRESS": { "size": 32, "block": "minecraft:bedrock", "defaultHealth": -1 }
  },
  "reinforcementMaterials": {
    "minecraft:stick": 32,
    "minecraft:iron_nugget": 64,
    "minecraft:netherite_ingot": -1
  },
  "multiBlocks": {},
  "multiBlockMaxParts": 64
}
```

`claimBlock` is the block that must be placed directly above a tier's resource block to create a
claim (falls back to `minecraft:bone_block` if blank or unrecognized). `defaultFellowshipIcon` is the
item fellowships are shown with in menus until an owner sets one from the roster (falls back to
`minecraft:shield` the same way). Each tier needs a `size`, a `block` (what creates it), and a
`defaultHealth` (the default HP for blocks inside it). **`-1` means infinite / unbreakable for
non-members** — that's what the netherite-block `FORTRESS` tier and the netherite-ingot material
use. You can add or remove tiers and materials freely; everything is read from the file at startup.

`multiBlocks` teaches the mod about [multi-block objects](#multi-block-objects) it doesn't already
recognise. It's **empty by default** — vanilla's and Middle-earth's are handled without it. Each
entry is a name of your choosing and the block ids that make one object up:

```json
"multiBlocks": {
  "EXAMPLE_GATE":    ["examplemod:gate_core", "examplemod:gate_part"],
  "EXAMPLE_MACHINE": ["examplemod:machine_block"]
}
```

Blocks in a group are gathered by walking face-to-face from the one you touched, so a group can be
any shape and any size, and a single repeated block is a valid group. Two of the same structure
built flush against each other will read as one object — that's the cost of not knowing the mod's
own geometry. `multiBlockMaxParts` (64) caps how far that walk goes, so naming a common block by
mistake can't sweep the map. A block listed in more than one group keeps the first; the rest are
logged and ignored.

## Layout

```
src/main/java/dev/reinforcedclaims/
  ReinforcedClaims.java          entrypoint (loads config, registers events + commands)
  config/Config.java           JSON config (ping interval, claim block, fellowship icon, tiers {size, block}, materials, multi-block groups)
  reinforcement/Reinforcement.java       per-block record: owner + fellowships + HP
  reinforcement/ReinforcementState.java  per-dimension reinforcement store
  fellowship/Fellowship.java   fellowship record (owner + roled members + icon + pvpOff + faction) + Codec
  fellowship/Role.java         Administrator/Owner/Guide/Member/Guest rank + permission/promotion rules
  fellowship/PlayerFactionData.java   read-only view of the Middle-earth mod's player faction picks
  fellowship/FactionSync.java  evicts members + invites a faction change has disqualified
  fellowship/FellowshipState.java     server-wide fellowship store
  fellowship/FellowshipInvite.java     pending-invite record (fellowship + inviter + when) + Codec
  fellowship/InviteState.java  server-wide store of unanswered invites, per invited player
  claim/ClaimState.java    per-dimension claim store (+ the Claim record, now with a name)
  claim/ClaimManager.java  the access authority: geometry, permissions, snitch logs
  claim/LogEntry.java      one snitch entry/exit line
  protection/ProtectionModes.java    op bypass + reinforce mode, per player (transient)
  protection/ProtectionManager.java  persistent-store accessors
  protection/AccessGrant.java        per-grantee category access (fellowship or player) + Codecs
  protection/AccessLocks.java        who is editing which block/claim's permissions (transient)
  protection/InteractionType.java    the seven permission categories
  protection/InteractionClassifier.java  sorts a right-clicked block into a category
  event/ProtectionEvents.java  break chipping, right-click lock, chunk-unload regen
  event/ClaimEvents.java     per-interval snitch scan + break teardown + chunk validation
  event/PvpEvents.java      cancels combat damage between fellowship members when PvP is off
  util/MultiBlock.java         the positions one multi-block object occupies (doors, statues, gates, config groups)
  util/Players.java            UUID -> name and name -> profile, online list or user cache
  util/Raycast.java            the block a player is looking at
  util/RelativeTime.java       "5m ago" formatting for snitch logs
  util/ProtectionView.java     the /clm view overlay (scene building + per-viewer diff)
  util/Displays.java            text displays as flat coloured panels: built, never added to the world, sent to one player
  util/Wireframe.java           blocks -> shortest set of outline segments (dedupe + merge collinear)
  util/BorderWireframe.java     claim boundary outlines for the overlay
  gui/Menus.java               the decorative stacks the chest menus are built from, and how they open
  gui/InviteScreen.java        chest menu to accept/decline the invites you've been sent
  gui/OutgoingInviteScreen.java     chest menu of invites you've sent, each with a Withdraw button
  gui/FellowshipInfoScreen.java     a fellowship's roster: rename/icon/invite/disband buttons and per-row promote/demote/kick
  gui/FellowshipListScreen.java     chest menu of fellowships, with roster/PvP/leave buttons per row
  gui/FellowshipDisbandConfirmScreen.java  confirm/cancel step before a Disband click on the roster takes effect
  gui/InvitePrompt.java         login notice that invites are waiting
  gui/FellowshipPickerScreen.java   pick a fellowship: /clm assign, and /fs faction name collisions
  gui/TextPromptScreen.java     one-line text entry on the anvil rename field (invite by name, rename a fellowship or claim)
  gui/ClaimManageScreen.java    /clm manage: per-grantee category toggles + rank scope + revoke, and the claim name / snitch log header
  gui/SnitchLogBook.java        a snitch's entry/exit log, opened as a written book
  gui/PagedMenu.java            shared paging behaviour for the chest menus
  command/ReinforcedClaimsCommand.java  the /fs and /clm trees
  mixin/BlockItemMixin.java     placement: anti-pillar + reinforce/overlap gates + claim create + auto-reinforce
  mixin/ExplosionImplMixin.java explosion immunity (claim area + reinforced blocks)
  mixin/PistonHandlerMixin.java cancels pushes across a claim edge, or of any reinforced block
  mixin/DispenserBlockMixin.java cancels dispensing across a claim boundary
  mixin/ServerWorldMixin.java   block changes -> schedules an overlay redraw for whoever is watching
  mixin/EntityIdAccessor.java        network id counter, for the overlay's fake entities
  mixin/NetworkHandlerAccessor.java  a player's connection, for the overlay
  mixin/ClientConnectionAccessor.java  packet sending, for the overlay
  compat/MiddleEarthFactions.java      live faction reads out of the Middle-earth mod's own state
  compat/MiddleEarthMultiBlocks.java   part layouts for its large doors, artisan tables and forges
  mixin/middleearth/PlayerDataServiceMixin.java     fires FactionSync when a faction is written
  mixin/middleearth/LargeDoorBlockMixin.java        moves a large door's reinforcement when it swings
  mixin/middleearth/StateSaverAndLoaderAccessor.java  UUID -> player data, so offline players resolve
```

## Building

```
./gradlew build
```

The jar lands in `build/libs/`. Requires JDK 21.

Middle-earth is a **compile-only** dependency, pulled from the Modrinth maven (version pinned in
`gradle.properties`). It is never bundled and never required at runtime. Its types are named only in
`compat/`, which nothing calls without checking the mod is loaded first, and in `mixin/middleearth/`,
whose mixin config is `"required": false` so it is skipped whole when the mod isn't installed.

## Notes

- Reinforcing a block by hand overrides the claim for that block's access. That's how you set
  per-block permissions inside a claim — but inside somebody else's claim, only with every category
  granted, and the record ends up owned by the claim's owner.
- A claim is a 2D square footprint at any height (a vertical column), not a bounded cube.
- Each claim and each snitch is independent — they don't connect or network together.
- Reinforcements and claims are both indexed by chunk, so chunk-unload regeneration, the overlay,
  and the snitch scan all cost what's nearby rather than the size of the whole dimension's map.
- Neither reinforcement flow triggers while reinforce mode is off (`/clm reinforce`). With it on,
  an empty off hand means right-click-to-reinforce, and an off-hand material means reinforce-on-place.
- The `place` / `calculatePush` / `dispense` / `destroyBlocks` / `updateListeners` mixin targets are
  the parts most likely to break on a future Minecraft update; check <https://linkie.shedaniel.dev>
  if they stop applying.
