# ScryHat Treasure

Opt-in rewards for Minecraft 26.2. Install the matching mod on both sides.
Fabric requires Loader 0.20.1+ and Fabric API 0.156.0+ for 26.2; NeoForge
requires 26.2.0.95 or later in 26.2. No other ScryHat mods are required.

With JDK 25 installed, run `./gradlew :fabric:build :neoforge:build`
(`gradlew.bat :fabric:build :neoforge:build` on Windows). Use the JAR for
your loader from `fabric/build/libs/` or `neoforge/build/libs/`, not both.

Both builds run the shared JUnit suite with loader-specific initialization.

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

No pools ship by default. Example `data/example/treasure/cache.json`:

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

## Server integration

Call `com.scryhat.treasure.Treasure.target(player)` or `active(player)` on
the server thread for `Treasure.Stats(double luck, double magicFind)`.
`Treasure.award(source, player, id)` grants a pool and returns the item count;
the caller controls permission. `Treasure.register(dispatcher, literal)`
adds an alias. Only for bonuses **not already supplied by attributes**, call
`Treasure.registerBonusReader(Function<ServerPlayer, Treasure.Stats>)` once
at startup. Readers must be side-effect free and return finite nonnegative
totals. Never register an equipment total a second time.
