# Treasure rewards and integration

## Attunement

`/treasure` shows active and target values. The server tracks each player
instance independently, starting at zero. Every 60 ticks, Luck gains up to 1
and Magic Find gains up to 10 percentage points toward their targets. Equal
totals preserve progress. Decreases clamp on tick or read; reconnecting or
replacing the player instance starts fresh.

Use additive modifiers on `minecraft:luck` and `scryhat_treasure:magic_find`
(10 means +10%). Luck includes positive vanilla effects and equipment, but
ignores the Bad Luck modifier before applying multipliers and vanilla limits.
There is no second Luck attribute. Treasure never modifies vanilla Luck,
vanilla loot tables, gear generation or XP. Apply XP Gain immediately in the
providing mod.

Optional datapack file `data/scryhat_treasure/treasure_settings/attunement.json`
(positive integers; omitted fields use these defaults):

```json
{"luck_ticks":60,"luck_step":1,"magic_find_ticks":60,"magic_find_step":10}
```

## Rewards

No normal reward pools ship by default. Example `data/example/treasure/cache.json`:

```json
{
  "min_rolls": 1, "max_rolls": 3,
  "common": {"item":"minecraft:iron_ingot","weight":80},
  "magic":  {"item":"minecraft:gold_ingot","weight":10},
  "rare":   {"item":"minecraft:diamond","weight":8},
  "unique": {"item":"minecraft:emerald","weight":2}
}
```

Run `/reload`, then `/treasure roll example:cache` as a game master playing
as a player. Only explicit awards use these rules:

- Draw the inclusive base count once. Each active Luck adds 2% of that count;
  award whole extras plus one chance for the fractional remainder. An award
  over 4096 rolls fails before granting anything.
- Multiply eligible relative weights by `1 + active Magic Find / 100` without
  a cap, then draw against the new total. Rare and Unique are eligible by
  default. Set `magic_find` on any tier to override eligibility. Set top-level
  `luck` or `magic_find` to `false` to disable either bonus for a pool.
- Supply all four tiers, with nonnegative integer weights and a positive sum.
  Replace a tier's `item` with `"pool":"example:other"` for a single nested
  selection using unmodified weights, ignoring the child's roll count.
  Missing references or chains deeper than 32 fail the entire selected award.

## Dungeon rewards

Use the custom blocks `scryhat_treasure:wayfarer_chest` (wooden),
`scryhat_treasure:briarwood_chest` (wooden alternate),
`scryhat_treasure:ember_vault_chest` (reinforced) or
`scryhat_treasure:high_crown_chest` (royal). Appearance does not set loot.
These are unbreakable reward markers, not storage. A placed block without
a pool grants nothing. With the example pool above installed, try:

```mcfunction
setblock ~ ~ ~ scryhat_treasure:wayfarer_chest[facing=south]{pool:"example:cache"}
setblock ~2 ~ ~ scryhat_treasure:ember_vault_chest[locked=true]{pool:"example:cache",shared:1b}
```

For boss and special chests, omit `shared` (or set it to false). Each player
opens the chest for their own roll, using their own attuned Luck and Magic
Find. Everyone sees the drops; only that player can collect them. There is
no timer or transfer to the party. Each chest saves its claiming UUIDs,
including for valid zero-roll results. A failed roll does not consume a claim.
`shared:1b` makes it one roll **per chest**, not one per visitor.

The `locked` block state controls both the padlock and the server gate.
After authorizing an unlock, server code calls `RewardChest.unlock(level, pos)`;
this changes the state without clearing claims. Never replace the block to
unlock it: removal and replacement create a new chest.

### Optional Lockbox rewards

With a compatible Lockbox installed on both sides, set `lock_tier` on a
**locked** Treasure chest to enable its main-hand pick/key interaction:

```mcfunction
setblock ~ ~ ~ scryhat_treasure:high_crown_chest[locked=true]{pool:"example:cache",lock_tier:"master"}
```

Lockbox owns the puzzle, miss history, keys and GUI. Treasure supplies the
server's percentages when the attempt starts and stores the winning total
on the chest. Defaults:

| `lock_tier` | Base | Flawless extra | Flawless total |
| --- | ---: | ---: | ---: |
| `novice` | 0% | 5% | 5% |
| `apprentice` | 5% | 6% | 11% |
| `journeyman` | 10% | 7% | 17% |
| `expert` | 15% | 8% | 23% |
| `master` | 20% | 10% | 30% |

Add `lock_bonuses` to `data/scryhat_treasure/treasure_drops/settings.json`
to override individual tiers. Each override requires both nonnegative integer
percentages, for example `{"lock_bonuses":{"expert":{"base":15,"flawless":8}}}`.
The first successful unlock fixes the result across saves, reloads, relocks,
and all subsequent eligible personal or shared claims. An ordinary successful
pick, a matching key, One Last Turn, or the trusted `RewardChest.unlock` hook
gets base only. Only a successful no-miss pick without a retry adds flawless.
Direct administrative block-state bypasses, untiered and initially unlocked
chests give neither. Lockbox is not required for the trusted unlock hook.

#### Break on failure (optional)

Add `break_on_failure:1b` to a locked, tiered reward chest:

```mcfunction
setblock ~ ~ ~ scryhat_treasure:ember_vault_chest[locked=true]{pool:"example:cache",lock_tier:"expert",break_on_failure:1b}
```

Using a lockpick opens Lockbox directly. A skull next to Start warns that
the chest breaks on failure. Risky picks require a Lockbox server with
`RewardLocks.Target.breakOnFailure()` and a client supporting
`lockbox:puzzle_risky_v1` (Lockbox 0.3.1). Matching keys still open normally, and ordinary
locks are unchanged. **A final jam destroys the chest for everyone**, even
for personal rewards or a player-specific jam.
A permitted miss, timeout, cancellation, disconnect, or the first failure
rescued by One Last Turn does not destroy it. Lockbox decides when an
attempt finally jams, including its Chance and retry rules.

After the chest is destroyed, the server rolls **one native Minecraft loot
table** instead of the normal reward pool. Salvage respects the world's
block-drop rule and does not use Treasure bonuses or party allocation.

| Chest | Loot table ID | Default salvage |
| --- | --- | --- |
| Wayfarer, Briarwood | `scryhat_treasure:salvage/wooden` | 1 oak plank |
| Ember Vault | `scryhat_treasure:salvage/reinforced` | 1 oak plank and 1 iron nugget |
| High Crown | `scryhat_treasure:salvage/royal` | 1 oak plank and 1 gold nugget |

To replace a tier's drops, put a `minecraft:block` loot table at
`data/scryhat_treasure/loot_table/salvage/<tier>.json` in a higher-priority
datapack (`wooden`, `reinforced` or `royal`) and run `/reload`. The context
contains the chest's original block state and block entity, its center, the
player, and the held tool. An empty table yields no salvage. Omit
`break_on_failure` to keep normal jam behavior. Vanilla chests are unaffected.

`+15% loot` means **eligible relative weights**, not 15% more items or a
guaranteed chance. The multiplier is `(1 + active Magic Find / 100) ×
(1 + chest bonus / 100)`, applied once after any party averaging. At zero
Magic Find a flawless Master pick multiplies those weights by 1.30. Authored
`magic_find` exclusions still apply. Neither attributes, quantity, nested
selections, ordinary chests nor non-chest drops acquire this bonus.

### Shared drops

For a shared reward, call `DungeonLoot.dropShared(level, origin, credited, poolId)` once on
the server thread. The player must be alive, in that level and not spectating.
This spawns one shared set, unlike `/treasure roll` which grants directly.
There is no automatic mob death hook or personal mob loot.

With an optional compatible Parties installation, both modes use the credited
player's Luck and the **mean active Magic Find** of online, living,
non-spectator party members within range in the same level. Without Parties,
a group, or eligible members, the credited player's stats apply and drops
are open. Open allows anyone to collect. Reserved starts at a random eligible
member and assigns timed drops in join order, wrapping around. Ownership is
fixed at spawn; leaving a group does not change it. After the deadline anyone
may collect. Personal rewards never use this policy.

Provisional server datapack defaults in
`data/scryhat_treasure/treasure_drops/settings.json`:

```json
{"range":32,"common":5,"magic":10,"rare":20,"unique":30,"exceptional":45}
```

`range` is in blocks (1–1024). The other values are seconds at 20 server
ticks per second (0–3600); zero skips reservation. Reload affects new drops.
Rarity follows the final item tier. Mark a tier `"exceptional":true` to
override the display and timer, including through nested draws. Rare has a
Fine Ray, Unique and exceptional have a Twin Helix. Labels show the item,
owner when restricted, and seconds only for timed reservations.

Reward entities never merge or enter hoppers. They become collectible after
10 ticks, and persist across saves. Open drops despawn after 6000 game ticks
of public access. Personal drops stay restricted until collected. Vanilla
items, chests, and loot tables are not modified.

### Developer checks

`./gradlew build` runs standalone loader tests, including the Minecraft
model and blockstate parsers. To run the two-player integration test with
compatible Parties development JARs, pass absolute paths:

```sh
./gradlew -PfabricPartiesJar=/path/to/parties-fabric.jar :fabric:runGameTest
./gradlew -PneoForgePartiesJar=/path/to/parties-neoforge.jar :neoforge:runGameTestServer
```

To include the real Lockbox pick, key, jam and retry checks, also pass
`-PfabricLockboxJar=/path/to/lockbox-fabric.jar` or
`-PneoForgeLockboxJar=/path/to/lockbox-neoforge.jar` for the corresponding
Minecraft 26.2 build implementing `RewardLocks`. Warning-capable builds also
exercise the pre-Start warning, salvage defaults and a live loot table
override. Legacy builds instead verify that risky picks are blocked.

These source sets and their example pools are test-only.

## Server integration

Call `com.scryhat.treasure.Treasure.target(player)` or `active(player)` on
the server thread for `Treasure.Stats(double luck, double magicFind)`.
`Treasure.award(source, player, id)` grants a pool and returns the item count;
the caller controls permission. `Treasure.register(dispatcher, literal)`
adds an alias. Only for bonuses **not already supplied by attributes**, call
`Treasure.registerBonusReader(Function<ServerPlayer, Treasure.Stats>)` once
at startup. Readers must be side-effect free and return finite nonnegative
totals. Never register an equipment total a second time.
