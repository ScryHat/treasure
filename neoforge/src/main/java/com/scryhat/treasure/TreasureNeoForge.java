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

@Mod(Treasure.MOD_ID)
public final class TreasureNeoForge {
    public TreasureNeoForge(IEventBus bus) {
        var attributes = DeferredRegister.create(BuiltInRegistries.ATTRIBUTE, Treasure.MOD_ID);
        var find = attributes.register(Treasure.MAGIC_FIND.getPath(), Treasure::createAttribute);
        attributes.register(bus);
        bus.addListener((EntityAttributeModificationEvent event) -> event.add(EntityTypes.PLAYER, find));
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post event) -> Treasure.tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent event) ->
                Treasure.register(event.getDispatcher(), "treasure"));
    }
}
