package com.scryhat.treasure;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LOCKED;

public final class RewardChest extends Block implements EntityBlock {
    static final List<String> STYLES = List.of("wayfarer", "briarwood", "ember_vault", "high_crown");
    static final Identifier ID = Identifier.fromNamespaceAndPath(Treasure.MOD_ID, "reward_chest");
    private static final IntegerProperty PHASE = IntegerProperty.create("phase", 0, 9);
    private static final VoxelShape NS = box(1, 0, 2, 15, 12, 14);
    private static final VoxelShape EW = box(2, 0, 1, 14, 12, 15);
    private static BlockEntityType<Claims> type;
    private final ResourceKey<LootTable> salvage;

    static Identifier id(String style) {
        return Identifier.fromNamespaceAndPath(Treasure.MOD_ID, style + "_chest");
    }

    RewardChest(Identifier id) {
        super(Properties.of().setId(ResourceKey.create(Registries.BLOCK, id)).strength(-1, 3600000)
                .noLootTable().noOcclusion().sound(SoundType.WOOD).pushReaction(PushReaction.BLOCK));
        String tier = switch (id.getPath()) {
            case "wayfarer_chest", "briarwood_chest" -> "wooden";
            case "ember_vault_chest" -> "reinforced";
            case "high_crown_chest" -> "royal";
            default -> throw new IllegalArgumentException("No salvage tier for " + id);
        };
        salvage = ResourceKey.create(Registries.LOOT_TABLE, Identifier.fromNamespaceAndPath(Treasure.MOD_ID, "salvage/" + tier));
        registerDefaultState(defaultBlockState().setValue(HORIZONTAL_FACING, Direction.SOUTH)
                .setValue(LOCKED, false).setValue(PHASE, 0));
    }

    BlockItem item(Identifier id) {
        return new BlockItem(this, new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id))
                .useBlockDescriptionPrefix());
    }

    static BlockEntityType<Claims> createType(Set<Block> blocks) {
        return type = new BlockEntityType<>(Claims::new, blocks);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new Claims(pos, state);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(HORIZONTAL_FACING, LOCKED, PHASE);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(HORIZONTAL_FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(HORIZONTAL_FACING, rotation.rotate(state.getValue(HORIZONTAL_FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(HORIZONTAL_FACING)));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(HORIZONTAL_FACING).getAxis() == Direction.Axis.Z ? NS : EW;
    }

    /** Called by trusted server mechanics after checking their own unlock requirements. */
    public static boolean unlock(ServerLevel level, BlockPos pos) {
        if (!(level.getBlockEntity(pos) instanceof Claims chest) || !chest.getBlockState().getValue(LOCKED)) return false;
        return chest.unlock(level, chest.bonus(level).base());
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level instanceof ServerLevel server) || !(player instanceof ServerPlayer recipient)
                || player.isSpectator() || !player.isAlive()) return InteractionResult.SUCCESS;
        if (state.getValue(LOCKED)) {
            if (server.getBlockEntity(pos) instanceof Claims chest && chest.tier != null && chest.pool != null
                    && LockboxBridge.begin(recipient, chest)) return InteractionResult.SUCCESS;
            player.sendOverlayMessage(Component.translatable("treasure.chest.locked"));
            return InteractionResult.SUCCESS;
        }
        return claim(server, pos, recipient);
    }

    static InteractionResult claim(ServerLevel server, BlockPos pos, ServerPlayer player) {
        var state = server.getBlockState(pos);
        if (!(state.getBlock() instanceof RewardChest block) || state.getValue(LOCKED)
                || player.level() != server || player.isSpectator() || !player.isAlive()) return InteractionResult.FAIL;
        if (!(server.getBlockEntity(pos) instanceof Claims chest) || chest.pool == null) {
            player.sendOverlayMessage(Component.translatable("treasure.chest.unconfigured"));
            return InteractionResult.SUCCESS;
        }
        if (!chest.available(player.getUUID())) {
            player.sendOverlayMessage(Component.translatable("treasure.chest.claimed"));
            return InteractionResult.SUCCESS;
        }
        try {
            DungeonLoot.spawn(server, Vec3.atBottomCenterOf(pos).add(0, 0.86, 0), player, chest.pool, !chest.shared,
                    Math.max(0, chest.lootBonus));
        } catch (IllegalArgumentException | IllegalStateException e) {
            player.sendOverlayMessage(Component.literal(e.getMessage()));
            return InteractionResult.SUCCESS;
        }
        chest.claimed.add(player.getUUID());
        chest.setChanged();
        if (state.getValue(PHASE) == 0) {
            server.setBlockAndUpdate(pos, state.setValue(PHASE, 1));
            server.scheduleTick(pos, block, 2);
            server.playSound(null, pos, SoundEvents.CHEST_OPEN, SoundSource.BLOCKS);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        int phase = state.getValue(PHASE);
        if (phase == 0) return;
        int next = (phase + 1) % 10;
        level.setBlockAndUpdate(pos, state.setValue(PHASE, next));
        if (next != 0) level.scheduleTick(pos, this, next == 5 ? 24 : 2);
        if (next == 6) level.playSound(null, pos, SoundEvents.CHEST_CLOSE, SoundSource.BLOCKS);
    }

    static final class Claims extends BlockEntity {
        private static final Codec<Map<UUID, Long>> JAMS = Codec.unboundedMap(UUIDUtil.STRING_CODEC, Codec.LONG);
        private final Set<UUID> claimed = new HashSet<>();
        private final Map<UUID, Long> jams = new HashMap<>();
        private long sharedJam;
        private Identifier pool;
        private boolean shared;
        private boolean breakOnFailure;
        String tier;
        int generation;
        // Only an originally locked, tiered and unclaimed chest can have an unresolved bonus.
        private int lootBonus;

        Claims(BlockPos pos, BlockState state) {
            super(type, pos, state);
        }

        boolean available(UUID player) {
            return shared ? claimed.isEmpty() : !claimed.contains(player);
        }

        LockBonuses.Bonus bonus(ServerLevel level) {
            if (lootBonus >= 0) return new LockBonuses.Bonus(lootBonus, 0);
            return Treasure.catalog(level.getServer()).drops().lockBonuses().forTier(tier);
        }

        boolean unlock(ServerLevel level, int percent) {
            var state = getBlockState();
            if (!state.getValue(LOCKED) || level.getBlockEntity(worldPosition) != this) return false;
            boolean first = lootBonus < 0;
            if (!level.setBlockAndUpdate(worldPosition, state.setValue(LOCKED, false).setValue(PHASE, 0))) return false;
            if (first) lootBonus = percent;
            setChanged();
            return true;
        }

        @Override
        public void setBlockState(BlockState state) {
            if (getBlockState().getValue(LOCKED) != state.getValue(LOCKED)) {
                generation++;
                if (lootBonus < 0) lootBonus = 0;
                sharedJam = 0;
                jams.clear();
                setChanged();
            }
            super.setBlockState(state);
        }

        boolean jammed(ServerPlayer player) {
            long now = player.level().getGameTime();
            return now < sharedJam || now < jams.getOrDefault(player.getUUID(), 0L);
        }

        boolean breakOnFailure() {
            return breakOnFailure;
        }

        void jam(ServerPlayer player, boolean global, long until) {
            if (breakOnFailure) {
                var server = player.level();
                var state = getBlockState();
                // Remove first: competing attempts must never grant a second salvage payout.
                if (server.getBlockEntity(worldPosition) != this || !state.getValue(LOCKED)
                        || !(state.getBlock() instanceof RewardChest chest)
                        || !server.destroyBlock(worldPosition, false, player)) return;
                var params = new LootParams.Builder(server)
                        .withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(worldPosition))
                        .withParameter(LootContextParams.BLOCK_STATE, state)
                        .withParameter(LootContextParams.BLOCK_ENTITY, this)
                        .withParameter(LootContextParams.THIS_ENTITY, player)
                        .withParameter(LootContextParams.TOOL, player.getMainHandItem())
                        .create(LootContextParamSets.BLOCK);
                server.getServer().reloadableRegistries().getLootTable(chest.salvage)
                        .getRandomItems(params, stack -> Block.popResource(server, worldPosition, stack));
                return;
            }
            jams.values().removeIf(expiry -> expiry <= player.level().getGameTime());
            if (global) sharedJam = Math.max(sharedJam, until);
            else jams.merge(player.getUUID(), until, Math::max);
            setChanged();
        }

        @Override
        protected void saveAdditional(ValueOutput out) {
            super.saveAdditional(out);
            out.storeNullable("pool", Identifier.CODEC, pool);
            out.putBoolean("shared", shared);
            if (breakOnFailure) out.putBoolean("break_on_failure", true);
            out.store("claimed", UUIDUtil.CODEC_SET, claimed);
            if (tier != null) out.putString("lock_tier", tier);
            if (lootBonus >= 0) out.putInt("loot_bonus", lootBonus);
            if (sharedJam > 0) out.putLong("shared_jam_until", sharedJam);
            if (!jams.isEmpty()) out.store("jam_until", JAMS, jams);
        }

        @Override
        protected void loadAdditional(ValueInput in) {
            super.loadAdditional(in);
            pool = in.read("pool", Identifier.CODEC).orElse(null);
            shared = in.getBooleanOr("shared", false);
            breakOnFailure = in.getBooleanOr("break_on_failure", false);
            claimed.clear();
            claimed.addAll(in.read("claimed", UUIDUtil.CODEC_SET).orElse(Set.of()));
            generation++;
            tier = in.read("lock_tier", LockBonuses.TIER).orElse(null);
            boolean pending = tier != null && getBlockState().getValue(LOCKED) && claimed.isEmpty();
            lootBonus = in.getInt("loot_bonus").map(value -> Math.max(0, value)).orElse(pending ? -1 : 0);
            sharedJam = in.getLongOr("shared_jam_until", 0);
            jams.clear();
            jams.putAll(in.read("jam_until", JAMS).orElse(Map.of()));
        }
    }
}
