package com.scryhat.treasure;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.*;
import static org.junit.jupiter.api.Assertions.*;

abstract class RewardsTest {
    private static final String POOL = """
            {"min_rolls":2,"max_rolls":2,
             "common":{"item":"minecraft:stone","weight":80},
             "magic":{"item":"minecraft:gold_ingot","weight":10},
             "rare":{"item":"minecraft:diamond","weight":8},
             "unique":{"item":"minecraft:emerald","weight":2}}
            """;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static TreasurePool parse(String json) {
        return TreasurePool.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).getOrThrow();
    }

    @Test
    void loaderAddsMagicFindToPlayersAlongsideVanillaLuck() {
        var player = DefaultAttributes.getSupplier(EntityTypes.PLAYER);
        var find = BuiltInRegistries.ATTRIBUTE.get(Treasure.MAGIC_FIND).orElseThrow();
        assertEquals(0, player.getValue(find));
        assertTrue(player.hasAttribute(Attributes.LUCK));
        assertTrue(BuiltInRegistries.ATTRIBUTE.get(Identifier.parse("scryhat_treasure:luck")).isEmpty());
    }

    @Test
    void excludesOnlyBadLuckBeforeMultiplicationWithoutMutatingVanilla() {
        var luck = new AttributeInstance(Attributes.LUCK, ignored -> {});
        luck.addTransientModifier(new AttributeModifier(Identifier.parse("test:gear"), 3, ADD_VALUE));
        luck.addTransientModifier(new AttributeModifier(Identifier.parse("minecraft:effect.luck"), 1, ADD_VALUE));
        luck.addTransientModifier(new AttributeModifier(Identifier.parse("minecraft:effect.unluck"), -6, ADD_VALUE));
        luck.addTransientModifier(new AttributeModifier(Identifier.parse("test:boost"), 0.5, ADD_MULTIPLIED_TOTAL));
        assertEquals(6, Treasure.positiveLuck(luck));
        assertEquals(-3, luck.getValue());
    }

    @Test
    void fractionalLuckUsesOneDrawOnlyForRemainder() {
        var random = RandomSource.create(5);
        var reference = RandomSource.create(5);
        assertEquals(6, TreasurePool.quantity(3, 50, random));
        for (int i = 0; i < 100; i++) {
            assertEquals(reference.nextDouble() < 0.25 ? 4 : 3, TreasurePool.quantity(2, 31.25, random));
        }
        assertThrows(IllegalArgumentException.class, () -> TreasurePool.quantity(4096, 50, random));
    }

    @Test
    void relativeWeightsGrowWithoutConsumingOtherTiers() {
        var pool = parse(POOL);
        assertEquals(80, pool.common().adjusted(10000));
        assertEquals(10, pool.magic().adjusted(10000));
        assertEquals(808, pool.rare().adjusted(10000));
        assertEquals(202, pool.unique().adjusted(10000));
        var random = RandomSource.create(11);
        var reference = RandomSource.create(11);
        for (int i = 0; i < 1000; i++) {
            double roll = reference.nextDouble() * 1100;
            var expected = roll < 80 ? pool.common() : roll < 90 ? pool.magic()
                    : roll < 898 ? pool.rare() : pool.unique();
            assertEquals(expected, pool.draw(10000, random));
        }
        var exception = parse(POOL.replace("\"weight\":2}", "\"weight\":2,\"magic_find\":false}"));
        assertEquals(2, exception.unique().adjusted(10000));
    }

    @Test
    void nestedDrawsAndAuthoredExceptionsDoNotReapplyBonuses() {
        var child = parse(POOL);
        var id = Identifier.parse("test:child");
        var root = parse(POOL.replaceAll("\"item\":\"minecraft:[a-z_]+\"", "\"pool\":\"test:child\""));
        var fixed = parse(POOL.replace("\"min_rolls\"", "\"luck\":false,\"magic_find\":false,\"min_rolls\""));
        var high = new Treasure.Stats(50, 1000000);
        var zero = new Treasure.Stats(0, 0);
        for (int seed = 0; seed < 100; seed++) {
            assertEquals(child.roll(Map.of(), zero, RandomSource.create(seed)),
                    fixed.roll(Map.of(), high, RandomSource.create(seed)));
            var items = root.roll(Map.of(id, child), high, RandomSource.create(seed));
            assertEquals(4, items.size());
            assertEquals(root.roll(Map.of(id, child), new Treasure.Stats(50, 0), RandomSource.create(seed)), items);
        }
        assertThrows(IllegalArgumentException.class, () -> root.roll(Map.of(id, root), high, RandomSource.create(1)));
        assertThrows(IllegalStateException.class, () -> parse(POOL.replace("minecraft:stone", "minecraft:air")));
    }
}
