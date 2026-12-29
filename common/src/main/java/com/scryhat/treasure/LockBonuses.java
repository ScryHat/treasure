package com.scryhat.treasure;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;

record LockBonuses(Bonus novice, Bonus apprentice, Bonus journeyman, Bonus expert, Bonus master) {
    static final Codec<String> TIER = Codec.STRING.validate(tier -> switch (tier) {
        case "novice", "apprentice", "journeyman", "expert", "master" -> DataResult.success(tier);
        default -> DataResult.error(() -> "Unknown lock tier: " + tier);
    });
    static final LockBonuses DEFAULT = new LockBonuses(new Bonus(0, 5), new Bonus(5, 6),
            new Bonus(10, 7), new Bonus(15, 8), new Bonus(20, 10));
    static final Codec<LockBonuses> CODEC = RecordCodecBuilder.create(i -> i.group(
            Bonus.CODEC.optionalFieldOf("novice", DEFAULT.novice).forGetter(LockBonuses::novice),
            Bonus.CODEC.optionalFieldOf("apprentice", DEFAULT.apprentice).forGetter(LockBonuses::apprentice),
            Bonus.CODEC.optionalFieldOf("journeyman", DEFAULT.journeyman).forGetter(LockBonuses::journeyman),
            Bonus.CODEC.optionalFieldOf("expert", DEFAULT.expert).forGetter(LockBonuses::expert),
            Bonus.CODEC.optionalFieldOf("master", DEFAULT.master).forGetter(LockBonuses::master)
    ).apply(i, LockBonuses::new));

    record Bonus(int base, int flawless) {
        private static final Codec<Integer> PERCENT = Codec.intRange(0, Integer.MAX_VALUE / 2);
        static final Codec<Bonus> CODEC = RecordCodecBuilder.create(i -> i.group(
                PERCENT.fieldOf("base").forGetter(Bonus::base),
                PERCENT.fieldOf("flawless").forGetter(Bonus::flawless)
        ).apply(i, Bonus::new));

        int total(boolean perfect) {
            return base + (perfect ? flawless : 0);
        }
    }

    Bonus forTier(String tier) {
        return switch (tier) {
            case "novice" -> novice;
            case "apprentice" -> apprentice;
            case "journeyman" -> journeyman;
            case "expert" -> expert;
            case "master" -> master;
            default -> throw new IllegalArgumentException("Unknown lock tier: " + tier);
        };
    }
}
