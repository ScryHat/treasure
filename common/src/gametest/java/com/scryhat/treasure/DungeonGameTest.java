package com.scryhat.treasure;

import com.groupexp.group.Group;
import com.groupexp.group.MemberProfile;
import com.groupexp.server.GroupExpRuntime;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;
import java.util.function.Consumer;

public class DungeonGameTest {
    public static void claimsAndReservations(GameTestHelper test, Consumer<ServerPlayer> configureClient) {
        var level = test.getLevel();
        var a = test.makeMockServerPlayerInLevel();
        var b = test.makeMockServerPlayerInLevel();
        configureClient.accept(a);
        configureClient.accept(b);
        var local = new BlockPos(3, 2, 3);
        var pos = test.absolutePos(local);
        var origin = Vec3.atCenterOf(pos);
        a.setPos(origin.add(5, 0, 0));
        b.setPos(origin.add(-5, 0, 0));
        a.setNoGravity(true);
        b.setNoGravity(true);
        var repo = GroupExpRuntime.of(level.getServer()).groupRepository();
        String name = "Test" + UUID.randomUUID().toString().substring(0, 6);
        test.assertTrue(repo.createGroup(name, MemberProfile.of(a.getUUID(), "A", 1), 1).isSuccess(), "create");
        test.assertTrue(repo.joinGroup(name, MemberProfile.of(b.getUUID(), "B", 2), 2).isSuccess(), "join");
        var pool = Identifier.parse("treasure_tests:test");
        var block = BuiltInRegistries.BLOCK.getValue(RewardChest.id("wayfarer"));
        test.setBlock(local, block.defaultBlockState().setValue(BlockStateProperties.LOCKED, true));
        var data = new CompoundTag();
        data.putString("pool", pool.toString());
        var chest = level.getBlockEntity(pos);
        chest.loadCustomOnly(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), data));
        var area = new AABB(pos).inflate(12);
        test.useBlock(local, a);
        test.assertTrue(level.getEntitiesOfClass(RewardDrop.class, area).isEmpty(), "locked chest paid");
        test.assertTrue(RewardChest.unlock(level, pos), "unlock");
        test.useBlock(local, a);
        var first = level.getEntitiesOfClass(RewardDrop.class, area);
        test.assertTrue(first.size() == 2, "first personal roll");
        test.assertTrue(first.getFirst().getCustomName().getString().endsWith(a.getName().getString()), "personal label");
        var dropData = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
        first.getLast().saveWithoutId(dropData);
        var reloaded = new RewardDrop(RewardDrop.type(), level);
        reloaded.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), dropData.buildResult()));
        var saved = chest.saveWithFullMetadata(level.registryAccess());
        var restored = BlockEntity.loadStatic(pos, level.getBlockState(pos), saved, level.registryAccess());
        level.removeBlockEntity(pos);
        level.setBlockEntity(restored);
        level.setBlockAndUpdate(pos, level.getBlockState(pos).setValue(BlockStateProperties.LOCKED, true));
        test.assertTrue(RewardChest.unlock(level, pos), "reunlock");
        test.useBlock(local, a);
        test.assertTrue(level.getEntitiesOfClass(RewardDrop.class, area).size() == 2, "reloaded duplicate claim");
        b.getAttribute(Attributes.LUCK).setBaseValue(50);
        var open = origin.add(0, 0, 5);
        DungeonLoot.dropShared(level, open, a, pool);
        var free = level.getEntitiesOfClass(RewardDrop.class, new AABB(BlockPos.containing(open)).inflate(1));
        test.assertTrue(free.size() == 2, "open group roll");
        test.assertTrue(repo.setLootMode(a.getUUID(), Group.LootMode.RESERVED).isSuccess(), "reserve");
        var hopperPos = pos.offset(0, 0, -3);
        level.setBlockAndUpdate(hopperPos, Blocks.HOPPER.defaultBlockState());
        var hopper = (HopperBlockEntity) level.getBlockEntity(hopperPos);
        var above = Vec3.atBottomCenterOf(hopperPos.above());
        DungeonLoot.dropShared(level, above, a, pool);
        var reserved = level.getEntitiesOfClass(RewardDrop.class, new AABB(hopperPos).inflate(1.5));
        test.assertTrue(reserved.size() == 2, "reserved group roll");
        test.assertTrue(reserved.getFirst().getCustomName().getString().endsWith("2s"), "missing reservation timer");
        reserved.forEach(drop -> drop.setDeltaMovement(Vec3.ZERO));
        test.runAfterDelay(12, () -> {
            first.getFirst().playerTouch(b);
            test.assertFalse(first.getFirst().isRemoved(), "personal theft");
            first.getFirst().playerTouch(a);
            test.assertTrue(first.getFirst().isRemoved(), "owner denied");
            free.getFirst().playerTouch(b);
            test.assertTrue(free.getFirst().isRemoved(), "open denied");
            for (var drop : reserved) drop.playerTouch(b);
            test.assertTrue(reserved.stream().filter(d -> !d.isRemoved()).count() == 1, "round-robin reservation");
            test.assertTrue(hopper.isEmpty(), "hopper bypass");
            int before = level.getEntitiesOfClass(RewardDrop.class, area).size();
            test.useBlock(local, b);
            test.assertTrue(level.getEntitiesOfClass(RewardDrop.class, area).size() == before + 4, "recipient Luck");
        });
        test.runAfterDelay(44, () -> {
            for (var drop : reserved) drop.playerTouch(b);
            test.assertTrue(reserved.stream().allMatch(RewardDrop::isRemoved), "expiry denied");
            test.assertTrue(hopper.isEmpty(), "automation bypass");
            first.getLast().playerTouch(b);
            test.assertFalse(first.getLast().isRemoved(), "personal ownership expired");
            reloaded.playerTouch(b);
            test.assertFalse(reloaded.isRemoved(), "personal ownership lost on reload");
            reloaded.playerTouch(a);
            test.assertTrue(reloaded.isRemoved(), "owner could not collect reloaded reward");
            test.assertFalse(level.getBlockState(pos).getValue(BlockStateProperties.LOCKED), "chest relocked");
            repo.deleteGroup(name);
            if (BuiltInRegistries.ITEM.containsKey(Identifier.parse("lockbox:lockpick"))) {
                try {
                    Class.forName("com.scryhat.treasure.LockboxGameTest")
                            .getMethod("run", GameTestHelper.class, ServerPlayer.class, ServerPlayer.class)
                            .invoke(null, test, a, b);
                } catch (ReflectiveOperationException e) {
                    throw new AssertionError("Lockbox integration failed", e);
                }
            }
            test.succeed();
        });
    }
}
