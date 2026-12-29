package com.scryhat.treasure;

import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.serialization.JsonOps;
import net.minecraft.SharedConstants;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelDispatcher;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.resources.model.cuboid.CuboidModel;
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

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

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

    private static InputStreamReader asset(String path) {
        var stream = RewardsTest.class.getResourceAsStream("/assets/scryhat_treasure/" + path + ".json");
        assertNotNull(stream, path);
        return new InputStreamReader(stream, StandardCharsets.UTF_8);
    }

    @Test
    void beamsBuildInTheClientLineFormatWithoutGroundGeometry() {
        var lines = RenderTypes.linesTranslucent();
        for (var tier : List.of(DungeonLoot.Rarity.RARE, DungeonLoot.Rarity.UNIQUE, DungeonLoot.Rarity.EXCEPTIONAL)) {
            try (var buffer = new ByteBufferBuilder(16384)) {
                var builder = new BufferBuilder(buffer, lines.primitiveTopology(), lines.format());
                RewardRenderer.beam(new PoseStack().last(), builder, tier, 0.5f);
                try (var mesh = builder.buildOrThrow()) {
                    var bytes = mesh.vertexBuffer().order(java.nio.ByteOrder.nativeOrder());
                    boolean curved = false;
                    for (int i = 0; i < mesh.drawState().vertexCount(); i++) {
                        int start = i * lines.format().getVertexSize();
                        assertTrue(bytes.getFloat(start + 4) > 0);
                        curved |= bytes.getFloat(start) != 0 || bytes.getFloat(start + 8) != 0;
                    }
                    assertEquals(tier != DungeonLoot.Rarity.RARE, curved);
                }
            }
        }
    }

    @Test
    void modelsAndMultipartStatesLoadForAllChestStyles() throws IOException {
        for (var style : RewardChest.STYLES) {
            var id = RewardChest.id(style);
            var block = BuiltInRegistries.BLOCK.getValue(id);
            assertInstanceOf(RewardChest.class, block);
            assertSame(block.asItem(), BuiltInRegistries.ITEM.getValue(id));
            var definition = block.getStateDefinition();
            try (var reader = asset("blockstates/" + id.getPath())) {
                var dispatcher = BlockStateModelDispatcher.CODEC.parse(JsonOps.INSTANCE,
                        JsonParser.parseReader(reader)).getOrThrow();
                assertEquals(definition.getPossibleStates().size(), dispatcher.instantiate(definition, () -> style).size());
            }
            for (int i = 0; i <= 5; i++) {
                try (var reader = asset("models/block/" + id.getPath() + (i == 0 ? "" : "_" + i))) {
                    assertNotNull(CuboidModel.fromStream(reader).geometry());
                }
            }
        }
        try (var reader = asset("models/block/padlock")) {
            assertNotNull(CuboidModel.fromStream(reader).geometry());
        }
    }

    @Test
    void averageOnlyMagicFindAndHonorExceptionalTimer() {
        var a = new Treasure.Stats(2, 30);
        var b = new Treasure.Stats(8, 0);
        assertEquals(new Treasure.Stats(2, 15), DungeonLoot.sharedStats(a, List.of(a, b)));
        assertEquals(a, DungeonLoot.sharedStats(a, List.of()));
        var settings = DungeonLoot.Settings.CODEC.parse(JsonOps.INSTANCE,
                JsonParser.parseString("{\"rare\":0,\"exceptional\":73}")).getOrThrow();
        assertEquals(0, settings.seconds(DungeonLoot.Rarity.RARE));
        var pool = parse(POOL.replace("\"weight\":", "\"exceptional\":true,\"weight\":"));
        for (var reward : pool.rewards(Map.of(), a, RandomSource.create(1))) {
            assertEquals(73, settings.seconds(reward.rarity()));
        }
    }

    @Test
    void exactReservationBoundaryAndPermanentPersonalClaims() {
        var a = UUID.randomUUID();
        var b = UUID.randomUUID();
        var timed = new RewardDrop.Claim(a, "A", 120);
        assertTrue(timed.allows(a, 99));
        assertFalse(timed.allows(b, 119));
        assertTrue(timed.label(99).endsWith("A 2s"));
        assertEquals("", timed.label(120));
        assertTrue(timed.allows(b, 120));
        var personal = new RewardDrop.Claim(b, "B", 0);
        assertFalse(personal.allows(a, 100000));
        assertTrue(personal.label(100000).endsWith("B"));
        assertTrue(new RewardDrop.Claim(null, "", 0).allows(a, 0));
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
    void lockBonusScalesOnlyEligibleWeightsIncludingAtZeroFind() {
        var pool = parse(POOL);
        var disabled = parse(POOL.replace("\"min_rolls\"", "\"magic_find\":false,\"min_rolls\""));
        var master = LockBonuses.DEFAULT.master();
        for (double find : List.of(0.0, 100.0)) {
            var stats = new Treasure.Stats(0, find);
            var random = RandomSource.create(19);
            var reference = RandomSource.create(19);
            double factor = (1 + find / 100) * 1.30;
            for (int i = 0; i < 500; i++) {
                var rewards = pool.rewards(Map.of(), stats, random, master.total(true));
                assertEquals(2, rewards.size());
                reference.nextIntBetweenInclusive(2, 2);
                for (var reward : rewards) {
                    double roll = reference.nextDouble() * (90 + 10 * factor);
                    var expected = roll < 80 ? pool.common() : roll < 90 ? pool.magic()
                            : roll < 90 + 8 * factor ? pool.rare() : pool.unique();
                    assertEquals(expected.item().orElseThrow(), reward.item());
                }
            }
            assertEquals(disabled.rewards(Map.of(), stats, RandomSource.create(8)),
                    disabled.rewards(Map.of(), stats, RandomSource.create(8), master.total(true)));
        }
    }

    @Test
    void lockConfigurationOverridesOneTierWithoutChangingOthers() {
        var settings = DungeonLoot.Settings.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"lock_bonuses":{"expert":{"base":42,"flawless":11}}}
                """)).getOrThrow().lockBonuses();
        assertEquals(53, settings.expert().total(true));
        assertEquals(42, settings.expert().total(false));
        assertEquals(5, settings.novice().total(true));
        assertEquals(30, settings.master().total(true));
        assertTrue(LockBonuses.CODEC.parse(JsonOps.INSTANCE,
                JsonParser.parseString("{\"expert\":{\"base\":-1,\"flawless\":9}}")).error().isPresent());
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
