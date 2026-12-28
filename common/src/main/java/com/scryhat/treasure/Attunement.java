package com.scryhat.treasure;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

final class Attunement {
    record Settings(int luckTicks, int luckStep, int findTicks, int findStep) {
        static final Settings DEFAULT = new Settings(60, 1, 60, 10);
        private static final Codec<Integer> POSITIVE = Codec.intRange(1, Integer.MAX_VALUE);
        static final Codec<Settings> CODEC = RecordCodecBuilder.create(i -> i.group(
                POSITIVE.optionalFieldOf("luck_ticks", DEFAULT.luckTicks).forGetter(Settings::luckTicks),
                POSITIVE.optionalFieldOf("luck_step", DEFAULT.luckStep).forGetter(Settings::luckStep),
                POSITIVE.optionalFieldOf("magic_find_ticks", DEFAULT.findTicks).forGetter(Settings::findTicks),
                POSITIVE.optionalFieldOf("magic_find_step", DEFAULT.findStep).forGetter(Settings::findStep)
        ).apply(i, Settings::new));
    }

    private static final class Meter {
        private double active;
        private int ticks;

        double clamp(double target) {
            if (active >= target) {
                active = target;
                ticks = 0;
            }
            return active;
        }

        void tick(double target, int interval, int step) {
            if (clamp(target) < target && ++ticks >= interval) {
                active = Math.min(target, active + step);
                ticks = 0;
            }
        }
    }

    private final Meter luck = new Meter();
    private final Meter find = new Meter();

    void tick(Treasure.Stats target, Settings settings) {
        luck.tick(target.luck(), settings.luckTicks, settings.luckStep);
        find.tick(target.magicFind(), settings.findTicks, settings.findStep);
    }

    Treasure.Stats active(Treasure.Stats target) {
        return new Treasure.Stats(luck.clamp(target.luck()), find.clamp(target.magicFind()));
    }
}
