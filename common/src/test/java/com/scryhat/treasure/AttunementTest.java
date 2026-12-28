package com.scryhat.treasure;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AttunementTest {
    @Test
    void playersHaveIndependentMetersAndEquivalentSwapsPreserveProgress() {
        var a = new Attunement();
        var b = new Attunement();
        var target = new Treasure.Stats(2.5, 35);
        for (int i = 0; i < 59; i++) a.tick(target, Attunement.Settings.DEFAULT);
        assertEquals(new Treasure.Stats(0, 0), a.active(target));
        a.tick(new Treasure.Stats(2.5, 35), Attunement.Settings.DEFAULT);
        assertEquals(new Treasure.Stats(1, 10), a.active(target));
        assertEquals(new Treasure.Stats(0, 0), b.active(target));
        for (int i = 0; i < 180; i++) a.tick(target, Attunement.Settings.DEFAULT);
        assertEquals(target, a.active(target));
        var lower = new Treasure.Stats(0.5, 4);
        assertEquals(lower, a.active(lower));
        assertEquals(lower, a.active(target));
    }
}
