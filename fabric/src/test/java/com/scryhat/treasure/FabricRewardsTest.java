package com.scryhat.treasure;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.impl.object.builder.FabricDefaultAttributeRegistryImpl;
import net.fabricmc.loader.api.FabricLoader;
import org.junit.jupiter.api.BeforeAll;

class FabricRewardsTest extends RewardsTest {
    @BeforeAll
    static void initializeMods() {
        FabricLoader.getInstance().invokeEntrypoints("main", ModInitializer.class, ModInitializer::onInitialize);
        // Loader JUnit does not run the game's post-entrypoint registry freeze.
        FabricDefaultAttributeRegistryImpl.invokeModify();
    }
}
