package com.scryhat.treasure;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityTypes;
import java.util.HashSet;
import net.minecraft.world.level.block.Block;

public final class TreasureFabric implements ModInitializer {
    @Override
    public void onInitialize() {
        var blocks = new HashSet<Block>();
        for (var style : RewardChest.STYLES) {
            var id = RewardChest.id(style);
            var block = Registry.register(BuiltInRegistries.BLOCK, id, new RewardChest(id));
            blocks.add(block);
            Registry.register(BuiltInRegistries.ITEM, id, block.item(id));
        }
        Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, RewardChest.ID, RewardChest.createType(blocks));
        Registry.register(BuiltInRegistries.ENTITY_TYPE, RewardDrop.ID, RewardDrop.createType());
        var find = Registry.registerForHolder(BuiltInRegistries.ATTRIBUTE, Treasure.MAGIC_FIND, Treasure.createAttribute());
        FabricDefaultAttributeRegistry.MODIFY.register(context ->
                context.modify(EntityTypes.PLAYER, (type, builder) -> builder.add(find)));
        ServerTickEvents.END_SERVER_TICK.register(Treasure::tick);
        CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) ->
                Treasure.register(dispatcher, "treasure"));
    }
}
