package com.scryhat.treasure;

import net.fabricmc.api.ModInitializer;

public final class TreasureFabric implements ModInitializer {
    @Override
    public void onInitialize() {
        Treasure.initialize();
    }
}
