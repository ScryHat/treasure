package com.scryhat.treasure;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

record TreasurePool(int min, int max, boolean luck, boolean magicFind,
                    Tier common, Tier magic, Tier rare, Tier unique) {
    private static final int LIMIT = 4096;

    record Tier(Optional<Item> item, Optional<Identifier> pool, int weight, boolean eligible, boolean exceptional) {
        static Codec<Tier> codec(boolean eligible) {
            return RecordCodecBuilder.<Tier>create(i -> i.group(
                    BuiltInRegistries.ITEM.byNameCodec().optionalFieldOf("item").forGetter(Tier::item),
                    Identifier.CODEC.optionalFieldOf("pool").forGetter(Tier::pool),
                    Codec.intRange(0, Integer.MAX_VALUE).fieldOf("weight").forGetter(Tier::weight),
                    Codec.BOOL.optionalFieldOf("magic_find", eligible).forGetter(Tier::eligible),
                    Codec.BOOL.optionalFieldOf("exceptional", false).forGetter(Tier::exceptional)
            ).apply(i, Tier::new)).validate(t -> t.item.isPresent() == t.pool.isPresent() || t.item.orElse(null) == Items.AIR
                    ? DataResult.error(() -> "Specify one non-air item or nested pool") : DataResult.success(t));
        }

        double adjusted(double find) {
            return eligible ? weight * (1 + find / 100) : weight;
        }
    }

    static final Codec<TreasurePool> CODEC = RecordCodecBuilder.<TreasurePool>create(i -> i.group(
            Codec.intRange(0, LIMIT).fieldOf("min_rolls").forGetter(TreasurePool::min),
            Codec.intRange(0, LIMIT).fieldOf("max_rolls").forGetter(TreasurePool::max),
            Codec.BOOL.optionalFieldOf("luck", true).forGetter(TreasurePool::luck),
            Codec.BOOL.optionalFieldOf("magic_find", true).forGetter(TreasurePool::magicFind),
            Tier.codec(false).fieldOf("common").forGetter(TreasurePool::common),
            Tier.codec(false).fieldOf("magic").forGetter(TreasurePool::magic),
            Tier.codec(true).fieldOf("rare").forGetter(TreasurePool::rare),
            Tier.codec(true).fieldOf("unique").forGetter(TreasurePool::unique)
    ).apply(i, TreasurePool::new)).validate(p -> p.min <= p.max && p.total(0) > 0
            ? DataResult.success(p) : DataResult.error(() -> "Invalid roll range or empty treasure pool"));

    static int quantity(int base, double luck, RandomSource random) {
        double bonus = base * luck / 50;
        if (bonus >= LIMIT + 1 - base) throw new IllegalArgumentException("Award exceeds 4096 rolls");
        int whole = (int) bonus;
        int count = base + whole + (bonus > whole && random.nextDouble() < bonus - whole ? 1 : 0);
        if (count > LIMIT) throw new IllegalArgumentException("Award exceeds 4096 rolls");
        return count;
    }

    private double total(double find) {
        return common.adjusted(find) + magic.adjusted(find) + rare.adjusted(find) + unique.adjusted(find);
    }

    Tier draw(double find, RandomSource random) {
        double roll = random.nextDouble() * total(find);
        if (roll < common.adjusted(find)) return common;
        if (roll < common.adjusted(find) + magic.adjusted(find)) return magic;
        if (roll < common.adjusted(find) + magic.adjusted(find) + rare.adjusted(find)) return rare;
        return unique;
    }

    List<Item> roll(Map<Identifier, TreasurePool> pools, Treasure.Stats stats, RandomSource random) {
        return rewards(pools, stats, random).stream().map(Reward::item).toList();
    }

    record Reward(Item item, DungeonLoot.Rarity rarity) {}

    private DungeonLoot.Rarity rarity(Tier tier) {
        if (tier.exceptional) return DungeonLoot.Rarity.EXCEPTIONAL;
        if (tier == unique) return DungeonLoot.Rarity.UNIQUE;
        if (tier == rare) return DungeonLoot.Rarity.RARE;
        if (tier == magic) return DungeonLoot.Rarity.MAGIC;
        return DungeonLoot.Rarity.COMMON;
    }

    List<Reward> rewards(Map<Identifier, TreasurePool> pools, Treasure.Stats stats, RandomSource random) {
        return rewards(pools, stats, random, 0);
    }

    List<Reward> rewards(Map<Identifier, TreasurePool> pools, Treasure.Stats stats, RandomSource random, int chestBonus) {
        int count = quantity(random.nextIntBetweenInclusive(min, max), luck ? stats.luck() : 0, random);
        // Multiply the whole eligible weight, including its baseline when the player has no Magic Find.
        double quality = magicFind ? stats.magicFind() + chestBonus * (1 + stats.magicFind() / 100) : 0;
        var items = new ArrayList<Reward>(count);
        for (int i = 0; i < count; i++) {
            var tier = draw(quality, random);
            var rarity = rarity(tier);
            // A reference substitutes a single item, never another top-level award.
            for (int depth = 0; tier.pool.isPresent(); depth++) {
                var id = tier.pool.get();
                var nested = pools.get(id);
                if (nested == null || depth >= 32) throw new IllegalArgumentException("Missing or too deeply nested pool: " + id);
                tier = nested.draw(0, random);
                if (rarity != DungeonLoot.Rarity.EXCEPTIONAL) rarity = nested.rarity(tier);
            }
            items.add(new Reward(tier.item.orElseThrow(), rarity));
        }
        return items;
    }
}
