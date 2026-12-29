package com.scryhat.treasure;

import net.neoforged.fml.common.Mod;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityTypes;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.fml.loading.FMLEnvironment;
import java.util.HashSet;
import net.minecraft.world.level.block.Block;

@Mod(Treasure.MOD_ID)
public final class TreasureNeoForge {
    public TreasureNeoForge(IEventBus bus) {
        var blocks = DeferredRegister.create(BuiltInRegistries.BLOCK, Treasure.MOD_ID);
        var items = DeferredRegister.create(BuiltInRegistries.ITEM, Treasure.MOD_ID);
        var chests = new HashSet<Block>();
        for (var style : RewardChest.STYLES) {
            var id = RewardChest.id(style);
            var block = blocks.register(id.getPath(), () -> {
                var chest = new RewardChest(id);
                chests.add(chest);
                return chest;
            });
            items.register(id.getPath(), () -> block.get().item(id));
        }
        blocks.register(bus);
        items.register(bus);
        var types = DeferredRegister.create(BuiltInRegistries.BLOCK_ENTITY_TYPE, Treasure.MOD_ID);
        types.register(RewardChest.ID.getPath(), () -> RewardChest.createType(chests));
        types.register(bus);
        var entities = DeferredRegister.create(BuiltInRegistries.ENTITY_TYPE, Treasure.MOD_ID);
        entities.register(RewardDrop.ID.getPath(), RewardDrop::createType);
        entities.register(bus);
        if (FMLEnvironment.getDist().isClient()) TreasureNeoForgeClient.register(bus);
        var attributes = DeferredRegister.create(BuiltInRegistries.ATTRIBUTE, Treasure.MOD_ID);
        var find = attributes.register(Treasure.MAGIC_FIND.getPath(), Treasure::createAttribute);
        attributes.register(bus);
        bus.addListener((EntityAttributeModificationEvent event) -> event.add(EntityTypes.PLAYER, find));
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post event) -> Treasure.tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent event) ->
                Treasure.register(event.getDispatcher(), "treasure"));
    }
}
