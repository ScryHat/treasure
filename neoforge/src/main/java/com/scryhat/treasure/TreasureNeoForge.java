package com.scryhat.treasure;

import net.neoforged.fml.common.Mod;

@Mod(Treasure.MOD_ID)
public final class TreasureNeoForge {
    public TreasureNeoForge() {
        Treasure.initialize();
    }
}
