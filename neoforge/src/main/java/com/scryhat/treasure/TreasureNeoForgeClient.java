package com.scryhat.treasure;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

final class TreasureNeoForgeClient {
    static void register(IEventBus bus) {
        bus.addListener((EntityRenderersEvent.RegisterRenderers event) ->
                event.registerEntityRenderer(RewardDrop.type(), RewardRenderer::new));
    }
}
