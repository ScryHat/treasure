package com.scryhat.treasure;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityTypes;

public final class TreasureFabric implements ModInitializer {
    @Override
    public void onInitialize() {
        var find = Registry.registerForHolder(BuiltInRegistries.ATTRIBUTE, Treasure.MAGIC_FIND, Treasure.createAttribute());
        FabricDefaultAttributeRegistry.MODIFY.register(context ->
                context.modify(EntityTypes.PLAYER, (type, builder) -> builder.add(find)));
        ServerTickEvents.END_SERVER_TICK.register(Treasure::tick);
        CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) ->
                Treasure.register(dispatcher, "treasure"));
    }
}
