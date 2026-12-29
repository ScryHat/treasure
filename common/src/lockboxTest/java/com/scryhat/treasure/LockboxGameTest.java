package com.scryhat.treasure;

import io.github.product17.lockbox.ChestLocks.PickAttempt.Result;
import io.github.product17.lockbox.Lockpick;
import io.github.product17.lockbox.PuzzleSession;
import io.github.product17.lockbox.PuzzleSessions;
import io.github.product17.lockbox.api.RewardLocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LOCKED;

public final class LockboxGameTest {
    private static final BlockPos LOCAL = new BlockPos(3, 2, 3);

    private static RewardChest.Claims place(GameTestHelper test, String tier, boolean locked, boolean shared) {
        return place(test, tier, locked, shared, "wayfarer", false);
    }

    private static RewardChest.Claims place(GameTestHelper test, String tier, boolean locked, boolean shared,
                                            String style, boolean fragile) {
        var level = test.getLevel();
        var pos = test.absolutePos(LOCAL);
        test.setBlock(LOCAL, Blocks.AIR);
        var block = BuiltInRegistries.BLOCK.getValue(RewardChest.id(style));
        test.setBlock(LOCAL, block.defaultBlockState().setValue(LOCKED, locked));
        var data = new CompoundTag();
        data.putString("pool", "treasure_tests:quality");
        data.putString("lock_tier", tier);
        data.putBoolean("shared", shared);
        if (fragile) data.putBoolean("break_on_failure", true);
        var chest = (RewardChest.Claims) level.getBlockEntity(pos);
        chest.loadCustomOnly(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), data));
        return chest;
    }

    private static RewardChest.Claims reload(ServerLevel level, RewardChest.Claims chest) {
        var pos = chest.getBlockPos();
        var saved = chest.saveWithFullMetadata(level.registryAccess());
        var copy = (RewardChest.Claims) BlockEntity.loadStatic(pos, level.getBlockState(pos), saved, level.registryAccess());
        level.removeBlockEntity(pos);
        level.setBlockEntity(copy);
        return copy;
    }

    private static RewardLocks.Target target(ServerPlayer player, RewardChest.Claims chest) {
        return (RewardLocks.Target) LockboxBridge.target(player, chest);
    }

    private static void hold(ServerPlayer player, String item) {
        player.setItemInHand(InteractionHand.MAIN_HAND,
                BuiltInRegistries.ITEM.getValue(Identifier.parse("lockbox:" + item)).getDefaultInstance());
    }

    private static void pick(GameTestHelper test, ServerPlayer player, RewardLocks.Target target, boolean miss) {
        hold(player, "lockpick");
        var attempt = RewardLocks.attempt(player, target).orElseThrow();
        if (miss) test.assertTrue(attempt.miss() == Result.ACTIVE, "unexpected failed attempt");
        var result = Result.ACTIVE;
        for (int i = 0; i < 7 && result == Result.ACTIVE; i++) result = attempt.hit();
        test.assertTrue(result == Result.SUCCESS && target.canOpen(player), "pick failed: " + result);
    }

    // A roll in this interval is Common unboosted, Rare with +30%, but not with +20%.
    private static int boundarySeed() {
        for (int seed = 0; seed < 10000; seed++) {
            var random = RandomSource.create(seed);
            random.nextIntBetweenInclusive(1, 1);
            double value = random.nextDouble();
            if (value >= 1 / 2.30 && value < 1 / 2.20) return seed;
        }
        throw new AssertionError("No boundary seed");
    }

    public static void run(GameTestHelper test, ServerPlayer a, ServerPlayer b) throws ReflectiveOperationException, IOException {
        var level = test.getLevel();
        var pos = test.absolutePos(LOCAL);
        var area = new AABB(pos).inflate(2);
        level.getEntitiesOfClass(RewardDrop.class, area).forEach(RewardDrop::discard);
        var origin = Vec3.atCenterOf(pos);
        a.setPos(origin.add(2, 0, 0));
        b.setPos(origin.add(-2, 0, 0));
        b.getAttribute(Attributes.LUCK).setBaseValue(0);
        test.assertTrue(Treasure.active(a).magicFind() == 0 && Treasure.active(b).magicFind() == 0, "zero MF");
        var chest = place(test, "master", true, false);
        var opponent = target(b, chest);
        var attempt = target(a, chest);
        test.assertTrue(attempt.tier() == RewardLocks.Tier.MASTER && attempt.basePercent() == 20
                && attempt.flawlessPercent() == 10, "incorrect GUI quote");
        pick(test, a, attempt, false);
        test.assertFalse(opponent.unlock(b, true), "second winner");
        a.getRandom().setSeed(boundarySeed());
        attempt.open(a);
        var drops = level.getEntitiesOfClass(RewardDrop.class, area);
        test.assertTrue(drops.size() == 1 && drops.getFirst().stack().is(Items.DIAMOND), "zero MF flawless reward");
        drops.getFirst().discard();
        chest = reload(level, chest);
        test.assertFalse(chest.available(a.getUUID()), "claim erased");
        level.setBlockAndUpdate(pos, chest.getBlockState().setValue(LOCKED, true));
        test.assertTrue(RewardChest.unlock(level, pos) && chest.bonus(level).base() == 30, "relock changed bonus");
        b.getRandom().setSeed(boundarySeed());
        test.useBlock(LOCAL, b);
        var later = level.getEntitiesOfClass(RewardDrop.class, area);
        test.assertTrue(later.size() == 1 && later.getFirst().stack().is(Items.DIAMOND), "later claimant lost bonus");
        later.getFirst().discard();
        chest = place(test, "journeyman", true, false);
        pick(test, a, target(a, chest), true);
        test.assertTrue(chest.bonus(level).base() == 10, "miss earned flawless");
        chest = place(test, "master", true, true);
        target(a, chest).jam(a, false, Long.MAX_VALUE);
        chest = reload(level, chest);
        test.assertTrue(target(a, chest).jammed(a) && !target(b, chest).jammed(b), "per-player jam");
        hold(a, "master_skeleton_key");
        test.useBlock(LOCAL, a);
        test.assertTrue(!chest.getBlockState().getValue(LOCKED) && chest.bonus(level).base() == 20
                && !chest.available(b.getUUID()), "key must grant only base and open shared chest");
        chest = place(test, "apprentice", true, false);
        var custom = target(a, chest);
        test.assertTrue(custom.basePercent() == 12 && custom.flawlessPercent() == 9, "custom GUI quote");
        pick(test, a, custom, false);
        test.assertTrue(chest.bonus(level).base() == 21, "custom flawless reward");
        chest = place(test, "expert", true, false);
        hold(a, "lockpick");
        a.getMainHandItem().enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                .getOrThrow(Lockpick.ONE_LAST_TURN), 1);
        var retry = RewardLocks.attempt(a, target(a, chest)).orElseThrow();
        test.assertTrue(retry.timeout() == Result.LAST_TURN, "retry not triggered");
        for (int i = 0; i < 6; i++) retry.hit();
        test.assertTrue(!retry.flawless() && !chest.getBlockState().getValue(LOCKED)
                && chest.bonus(level).base() == 15, "One Last Turn earned flawless");
        chest = place(test, "master", true, true);
        pick(test, a, target(a, chest), false);
        chest = reload(level, chest);
        level.getEntitiesOfClass(RewardDrop.class, area).forEach(RewardDrop::discard);
        b.getRandom().setSeed(boundarySeed());
        test.useBlock(LOCAL, b);
        var shared = level.getEntitiesOfClass(RewardDrop.class, area);
        test.assertTrue(shared.size() == 1 && shared.getFirst().stack().is(Items.DIAMOND)
                && !chest.available(a.getUUID()), "shared claim lost flawless bonus");
        chest = place(test, "master", true, false);
        level.setBlockAndUpdate(pos, chest.getBlockState().setValue(LOCKED, false));
        test.assertTrue(chest.bonus(level).base() == 0, "admin state bypass earned loot");
        chest = place(test, "master", false, false);
        level.setBlockAndUpdate(pos, chest.getBlockState().setValue(LOCKED, true));
        pick(test, b, target(b, chest), false);
        test.assertTrue(chest.bonus(level).base() == 0, "initially unlocked chest became eligible");
        if (breakOnFailure(test, a, b)) overrideSalvage(test, a);
        System.out.println("Lockbox reward integration passed at zero Magic Find");
    }

    private static void overrideSalvage(GameTestHelper test, ServerPlayer player) throws IOException {
        var level = test.getLevel();
        var server = level.getServer();
        var packs = server.getPackRepository();
        var original = List.copyOf(packs.getSelectedIds());
        var zip = Files.createTempFile(server.getWorldPath(LevelResource.DATAPACK_DIR), "salvage-test-", ".zip");
        try {
            try (var out = new ZipOutputStream(Files.newOutputStream(zip))) {
                out.putNextEntry(new ZipEntry("pack.mcmeta"));
                out.write("""
                        {"pack":{"description":"Salvage test","min_format":[107,0],"max_format":[107,1]}}
                        """.getBytes(StandardCharsets.UTF_8));
                out.putNextEntry(new ZipEntry("data/scryhat_treasure/loot_table/salvage/wooden.json"));
                out.write("""
                        {"type":"minecraft:block","pools":[{"rolls":1,
                          "entries":[{"type":"minecraft:item","name":"minecraft:emerald"}]}]}
                        """.getBytes(StandardCharsets.UTF_8));
            }
            packs.reload();
            var enabled = new ArrayList<>(original);
            enabled.add("file/" + zip.getFileName());
            server.reloadResources(enabled).join();
            var area = new AABB(test.absolutePos(LOCAL)).inflate(2);
            for (String style : List.of("wayfarer", "briarwood")) {
                var chest = place(test, "expert", true, false, style, true);
                hold(player, "lockpick");
                var attempt = RewardLocks.attempt(player, target(player, chest)).orElseThrow();
                test.assertTrue(attempt.miss() == Result.JAMMED, "override test did not jam");
                var drops = level.getEntitiesOfClass(ItemEntity.class, area);
                test.assertTrue(drops.size() == 1 && drops.getFirst().getItem().is(Items.EMERALD)
                        && drops.getFirst().getItem().getCount() == 1, style + " did not replace default salvage");
                drops.getFirst().discard();
            }
            System.out.println("Reloaded wooden salvage override passed for both variants");
        } finally {
            server.reloadResources(original).join();
            Files.deleteIfExists(zip);
            packs.reload();
        }
    }

    private static boolean breakOnFailure(GameTestHelper test, ServerPlayer a, ServerPlayer b) throws ReflectiveOperationException {
        var level = test.getLevel();
        var pos = test.absolutePos(LOCAL);
        var area = new AABB(pos).inflate(2);
        level.getEntitiesOfClass(RewardDrop.class, area).forEach(RewardDrop::discard);
        hold(a, "lockpick");
        var ordinary = place(test, "expert", true, false);
        var ordinaryPick = RewardLocks.attempt(a, target(a, ordinary)).orElseThrow();
        var ordinaryReady = new PuzzleSession(ordinaryPick, RandomSource.create(5), 0).state();
        test.assertTrue(ordinaryPick.miss() == Result.JAMMED
                && ordinary.jammed(a) && !ordinary.jammed(b) && !ordinary.isRemoved(), "default jam changed");

        var fragile = place(test, "journeyman", true, false, "wayfarer", true);
        hold(a, "lockpick");
        java.lang.reflect.Method warning;
        try {
            warning = RewardLocks.Target.class.getMethod("breakOnFailure");
        } catch (NoSuchMethodException legacy) {
            test.useBlock(LOCAL, a);
            var blocked = target(a, fragile);
            test.assertTrue(RewardLocks.attempt(a, blocked).isEmpty(), "legacy Lockbox started a destructive pick");
            blocked.jam(a, false, Long.MAX_VALUE);
            test.assertTrue(!fragile.isRemoved() && !fragile.jammed(a), "unwarned legacy jam applied");
            hold(a, "master_skeleton_key");
            test.useBlock(LOCAL, a);
            test.assertFalse(fragile.getBlockState().getValue(LOCKED), "legacy key blocked");
            System.out.println("Legacy Lockbox: ordinary locks and keys work; destructive picks blocked");
            return false;
        }
        var stale = target(a, fragile);
        var captured = ordinaryPick.getClass().getMethod("breakOnFailure");
        var warns = ordinaryReady.getClass().getMethod("warnsBeforeStart");
        test.assertFalse((boolean) captured.invoke(ordinaryPick) || (boolean) warns.invoke(ordinaryReady),
                "ordinary lock received a warning");
        test.assertTrue((boolean) warning.invoke(stale), "missing break-on-failure warning");
        fragile = reload(level, fragile);
        stale.jam(a, false, Long.MAX_VALUE);
        test.assertTrue(!stale.valid(a) && !fragile.isRemoved() && !fragile.jammed(a), "stale jam applied");
        test.assertTrue((boolean) warning.invoke(target(a, fragile)), "reloaded chest lost warning");
        test.useBlock(LOCAL, a);
        PuzzleSessions.cancel(a, false);
        test.assertTrue(!fragile.isRemoved() && !fragile.jammed(a), "cancel/disconnect destroyed chest");
        var attempt = RewardLocks.attempt(a, target(a, fragile)).orElseThrow();
        var ready = new PuzzleSession(attempt, RandomSource.create(5), 0).state();
        test.assertTrue((boolean) captured.invoke(attempt) && (boolean) warns.invoke(ready),
                "Lockbox did not warn before Start");
        System.out.println("Lockbox pre-Start warning verified for risky locks only");
        test.assertTrue(attempt.miss() == Result.ACTIVE && attempt.timeout() == Result.TIMEOUT
                && !fragile.isRemoved() && !fragile.jammed(a), "allowed miss or timeout destroyed chest");
        hold(a, "master_skeleton_key");
        test.useBlock(LOCAL, a);
        test.assertFalse(fragile.getBlockState().getValue(LOCKED), "key incorrectly required a warning");
        level.getEntitiesOfClass(RewardDrop.class, area).forEach(RewardDrop::discard);
        test.assertTrue(level.getEntitiesOfClass(ItemEntity.class, area).isEmpty(), "non-jam paid salvage");

        for (String style : RewardChest.STYLES) {
            var chest = reload(level, place(test, "master", true, style.equals("high_crown"), style, true));
            hold(a, "lockpick");
            hold(b, "lockpick");
            var competing = target(b, chest);
            var other = RewardLocks.attempt(b, competing).orElseThrow();
            boolean enchanted = style.equals("high_crown");
            if (enchanted) a.getMainHandItem().enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                    .getOrThrow(Lockpick.ONE_LAST_TURN), 1);
            var lock = target(a, chest);
            var picking = RewardLocks.attempt(a, lock).orElseThrow();
            if (enchanted) {
                test.assertTrue(picking.miss() == Result.LAST_TURN && !chest.isRemoved()
                        && level.getEntitiesOfClass(ItemEntity.class, area).isEmpty(), "retry paid early");
            }
            test.assertTrue(picking.miss() == Result.JAMMED && level.getBlockState(pos).isAir(), style + " survived jam");
            test.assertTrue(other.miss() == Result.INVALID && !competing.unlock(b, false), "competing attempt survived");
            lock.jam(a, false, Long.MAX_VALUE);
            competing.open(b);
            test.assertTrue(level.getEntitiesOfClass(RewardDrop.class, area).isEmpty(), "failed chest paid treasure");
            var salvage = level.getEntitiesOfClass(ItemEntity.class, area);
            var items = salvage.stream().map(ItemEntity::getItem).toList();
            var metal = switch (style) {
                case "ember_vault" -> Items.IRON_NUGGET;
                case "high_crown" -> Items.GOLD_NUGGET;
                default -> null;
            };
            test.assertTrue(items.size() == (metal == null ? 1 : 2) && items.stream().allMatch(s -> s.getCount() == 1)
                    && items.stream().anyMatch(s -> s.is(Items.OAK_PLANKS))
                    && (metal == null || items.stream().anyMatch(s -> s.is(metal))), style + " incorrect salvage " + items);
            salvage.forEach(ItemEntity::discard);
        }
        System.out.println("Break-on-failure integration passed for all four chest styles");
        return true;
    }
}
