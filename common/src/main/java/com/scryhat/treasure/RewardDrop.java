package com.scryhat.treasure;

import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

// Deliberately not an ItemEntity or container: no hopper, mob pickup or stack merge path.
final class RewardDrop extends Entity {
    static final Identifier ID = Identifier.fromNamespaceAndPath(Treasure.MOD_ID, "reward_drop");
    private static EntityType<RewardDrop> type;
    private static final EntityDataAccessor<ItemStack> STACK =
            SynchedEntityData.defineId(RewardDrop.class, EntityDataSerializers.ITEM_STACK);
    private static final EntityDataAccessor<Integer> RARITY =
            SynchedEntityData.defineId(RewardDrop.class, EntityDataSerializers.INT);

    record Claim(UUID owner, String name, long until) {
        boolean restricted(long now) {
            return owner != null && (until == 0 || now < until);
        }

        boolean allows(UUID player, long now) {
            return !restricted(now) || owner.equals(player);
        }

        String label(long now) {
            if (!restricted(now)) return "";
            return " | " + name + (until == 0 ? "" : " " + ((until - now + 19) / 20) + "s");
        }
    }

    private Claim claim;
    private long spawned;
    private long lastSecond = Long.MIN_VALUE;

    static EntityType<RewardDrop> createType() {
        return type = EntityType.Builder.<RewardDrop>of(RewardDrop::new, MobCategory.MISC)
                .sized(0.3f, 0.3f).clientTrackingRange(6).updateInterval(2).noSummon().noLootTable()
                .build(ResourceKey.create(Registries.ENTITY_TYPE, ID));
    }

    static EntityType<RewardDrop> type() {
        return type;
    }

    RewardDrop(EntityType<? extends RewardDrop> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder data) {
        data.define(STACK, ItemStack.EMPTY);
        data.define(RARITY, 0);
    }

    ItemStack stack() {
        return entityData.get(STACK);
    }

    DungeonLoot.Rarity rarity() {
        return DungeonLoot.Rarity.values()[entityData.get(RARITY)];
    }

    void initialize(Vec3 origin, TreasurePool.Reward reward, ServerPlayer owner, int seconds) {
        spawned = level().getGameTime();
        claim = new Claim(owner == null ? null : owner.getUUID(), owner == null ? "" : owner.getName().getString(),
                seconds == 0 ? 0 : spawned + seconds * 20L);
        entityData.set(STACK, reward.item().getDefaultInstance());
        entityData.set(RARITY, reward.rarity().ordinal());
        setPos(origin);
        setDeltaMovement((random.nextDouble() - 0.5) * 0.32, 0.22, (random.nextDouble() - 0.5) * 0.32);
        updateLabel(spawned);
    }

    private void updateLabel(long now) {
        long second = claim.until == 0 ? 0 : Math.max(0, (claim.until - now + 19) / 20);
        if (lastSecond == second) return;
        lastSecond = second;
        setCustomName(stack().getHoverName().copy().withStyle(rarity().color).append(claim.label(now)));
        setCustomNameVisible(true);
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        if (claim == null || stack().isEmpty() || (!claim.restricted(now) && now - Math.max(spawned, claim.until) >= 6000)) {
            discard();
            return;
        }
        updateLabel(now);
        if (!onGround() || getDeltaMovement().lengthSqr() > 0.00001 || tickCount % 10 == 0) {
            var motion = getDeltaMovement().add(0, -0.04, 0);
            move(MoverType.SELF, motion);
            setDeltaMovement(onGround() ? motion.multiply(0.6, 0, 0.6) : motion.scale(0.98));
        }
    }

    @Override
    public void playerTouch(Player player) {
        if (!(player instanceof ServerPlayer recipient) || recipient.isSpectator() || !recipient.isAlive()
                || isRemoved() || claim == null || level().getGameTime() - spawned < 10
                || !claim.allows(recipient.getUUID(), level().getGameTime())) return;
        var remaining = stack().copy();
        if (!recipient.addItem(remaining)) return;
        if (remaining.isEmpty()) discard();
        else entityData.set(STACK, remaining);
        level().playSound(null, blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.2f, 1.3f);
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput out) {
        out.store("item", ItemStack.CODEC, stack());
        out.putString("rarity", rarity().name());
        out.putLong("spawned", spawned);
        out.putBoolean("owned", claim.owner != null);
        out.storeNullable("owner", UUIDUtil.CODEC, claim.owner);
        out.putString("owner_name", claim.name);
        out.putLong("until", claim.until);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
        entityData.set(STACK, in.read("item", ItemStack.CODEC).orElseThrow());
        entityData.set(RARITY, DungeonLoot.Rarity.valueOf(in.getString("rarity").orElseThrow()).ordinal());
        spawned = in.getLong("spawned").orElseThrow();
        UUID owner = in.getBooleanOr("owned", true) ? in.read("owner", UUIDUtil.CODEC).orElseThrow() : null;
        claim = new Claim(owner, in.getStringOr("owner_name", ""), in.getLong("until").orElseThrow());
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        return false;
    }
}
