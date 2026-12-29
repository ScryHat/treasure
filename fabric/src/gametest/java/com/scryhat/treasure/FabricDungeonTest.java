package com.scryhat.treasure;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

public class FabricDungeonTest {
    @GameTest(maxTicks = 130)
    public void claimsAndReservations(GameTestHelper test) {
        DungeonGameTest.claimsAndReservations(test, player -> {});
    }
}
