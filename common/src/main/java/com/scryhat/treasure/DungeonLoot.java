package com.scryhat.treasure;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class DungeonLoot {
    private DungeonLoot() {}

    enum Rarity {
        COMMON(ChatFormatting.WHITE), MAGIC(ChatFormatting.BLUE), RARE(ChatFormatting.YELLOW),
        UNIQUE(ChatFormatting.GOLD), EXCEPTIONAL(ChatFormatting.LIGHT_PURPLE);

        final ChatFormatting color;

        Rarity(ChatFormatting color) {
            this.color = color;
        }
    }

    record Settings(int range, int common, int magic, int rare, int unique, int exceptional, LockBonuses lockBonuses) {
        static final Settings DEFAULT = new Settings(32, 5, 10, 20, 30, 45, LockBonuses.DEFAULT);
        private static final Codec<Integer> SECONDS = Codec.intRange(0, 3600);
        static final Codec<Settings> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.intRange(1, 1024).optionalFieldOf("range", DEFAULT.range).forGetter(Settings::range),
                SECONDS.optionalFieldOf("common", DEFAULT.common).forGetter(Settings::common),
                SECONDS.optionalFieldOf("magic", DEFAULT.magic).forGetter(Settings::magic),
                SECONDS.optionalFieldOf("rare", DEFAULT.rare).forGetter(Settings::rare),
                SECONDS.optionalFieldOf("unique", DEFAULT.unique).forGetter(Settings::unique),
                SECONDS.optionalFieldOf("exceptional", DEFAULT.exceptional).forGetter(Settings::exceptional),
                LockBonuses.CODEC.optionalFieldOf("lock_bonuses", DEFAULT.lockBonuses).forGetter(Settings::lockBonuses)
        ).apply(i, Settings::new));

        int seconds(Rarity rarity) {
            return switch (rarity) {
                case COMMON -> common;
                case MAGIC -> magic;
                case RARE -> rare;
                case UNIQUE -> unique;
                case EXCEPTIONAL -> exceptional;
            };
        }
    }

    private record Parties(Method members, Method reserved) {
        static final Parties API = discover();

        private static Parties discover() {
            try {
                var type = Class.forName("com.scryhat.parties.Parties");
                return new Parties(type.getMethod("eligibleLootMembers", ServerPlayer.class),
                        type.getMethod("isLootReserved", ServerPlayer.class));
            } catch (ClassNotFoundException absent) {
                return null;
            } catch (NoSuchMethodException e) {
                throw new IllegalStateException("Incompatible Parties loot API", e);
            }
        }

        static Group group(ServerPlayer player, Vec3 origin, int range) {
            if (API == null) return Group.SOLO;
            try {
                var ids = (List<?>) API.members.invoke(null, player);
                var eligible = ids.stream().map(UUID.class::cast).distinct()
                        .map(id -> player.level().getServer().getPlayerList().getPlayer(id))
                        .filter(p -> p != null && p.level() == player.level() && p.isAlive() && !p.isSpectator()
                                && p.distanceToSqr(origin) <= range * range).toList();
                return new Group(eligible, !eligible.isEmpty() && (boolean) API.reserved.invoke(null, player));
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Could not resolve Parties loot policy", e);
            }
        }
    }

    private record Group(List<ServerPlayer> members, boolean reserved) {
        static final Group SOLO = new Group(List.of(), false);
    }

    static Treasure.Stats sharedStats(Treasure.Stats credited, List<Treasure.Stats> eligible) {
        return new Treasure.Stats(credited.luck(), eligible.stream().mapToDouble(Treasure.Stats::magicFind)
                .average().orElse(credited.magicFind()));
    }

    /** Server-thread opt-in for shared encounters. Never duplicates or intercepts vanilla drops. */
    public static int dropShared(ServerLevel level, Vec3 origin, ServerPlayer credited, Identifier pool) {
        return spawn(level, origin, credited, pool, false, 0);
    }

    static int spawn(ServerLevel level, Vec3 origin, ServerPlayer player, Identifier id, boolean personal, int chestBonus) {
        if (player.level() != level || !player.isAlive() || player.isSpectator()) {
            throw new IllegalArgumentException("Invalid reward recipient");
        }
        var catalog = Treasure.catalog(level.getServer());
        var pool = catalog.pools().get(id);
        if (pool == null) throw new IllegalArgumentException("Unknown treasure pool: " + id);
        var settings = catalog.drops();
        var group = personal ? Group.SOLO : Parties.group(player, origin, settings.range);
        var credited = Treasure.active(player);
        var stats = group.members.isEmpty() ? credited : sharedStats(credited,
                group.members.stream().map(member -> member == player ? credited : Treasure.active(member)).toList());
        var random = player.getRandom();
        var rewards = pool.rewards(catalog.pools(), stats, random, chestBonus);
        var spawned = new ArrayList<RewardDrop>();
        int next = group.reserved ? random.nextInt(group.members.size()) : 0;
        for (var reward : rewards) {
            int seconds = group.reserved ? settings.seconds(reward.rarity()) : 0;
            ServerPlayer owner = personal ? player : null;
            if (seconds > 0) owner = group.members.get(next++ % group.members.size());
            var drop = new RewardDrop(RewardDrop.type(), level);
            drop.initialize(origin, reward, owner, seconds);
            if (!level.addFreshEntity(drop)) {
                spawned.forEach(RewardDrop::discard);
                throw new IllegalStateException("Unable to spawn treasure rewards");
            }
            spawned.add(drop);
        }
        return spawned.size();
    }
}
