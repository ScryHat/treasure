package com.scryhat.treasure;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.serialization.JsonOps;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.IdentifierArgument;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.item.Item;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

public final class Treasure {
    public static final String MOD_ID = "scryhat_treasure";
    public static final Identifier MAGIC_FIND = Identifier.fromNamespaceAndPath(MOD_ID, "magic_find");
    private static final Identifier UNLUCK = Identifier.withDefaultNamespace("effect.unluck");
    private static final Identifier SETTINGS = Identifier.fromNamespaceAndPath(MOD_ID, "attunement");
    private static final Map<ServerPlayer, Attunement> PLAYERS = new WeakHashMap<>();
    private static final Map<ResourceManager, Catalog> CATALOGS = new WeakHashMap<>();
    private static final CopyOnWriteArrayList<Function<ServerPlayer, Stats>> READERS = new CopyOnWriteArrayList<>();

    private Treasure() {}

    public record Stats(double luck, double magicFind) {
        public Stats {
            if (!Double.isFinite(luck) || !Double.isFinite(magicFind) || luck < 0 || magicFind < 0) {
                throw new IllegalArgumentException("Expected finite, nonnegative treasure bonuses");
            }
        }
    }

    static Attribute createAttribute() {
        return new RangedAttribute("attribute.name.scryhat_treasure.magic_find", 0, 0, Double.MAX_VALUE)
                .setSyncable(true);
    }

    /** Register once at startup, only for bonuses not represented by attributes. */
    public static void registerBonusReader(Function<ServerPlayer, Stats> reader) {
        READERS.addIfAbsent(Objects.requireNonNull(reader));
    }

    static double positiveLuck(AttributeInstance luck) {
        if (!luck.hasModifier(UNLUCK)) return Math.max(0, luck.getValue());
        // Exclude Bad Luck before vanilla applies multipliers and range limits, without touching the player.
        var copy = new AttributeInstance(luck.getAttribute(), ignored -> {});
        copy.replaceFrom(luck);
        copy.removeModifier(UNLUCK);
        return Math.max(0, copy.getValue());
    }

    public static Stats target(ServerPlayer player) {
        double luck = positiveLuck(player.getAttribute(Attributes.LUCK));
        double find = player.getAttributeValue(BuiltInRegistries.ATTRIBUTE.get(MAGIC_FIND).orElseThrow());
        for (var reader : READERS) {
            var extra = reader.apply(player);
            luck += extra.luck();
            find += extra.magicFind();
        }
        return new Stats(luck, find);
    }

    record Catalog(Attunement.Settings settings, DungeonLoot.Settings drops, Map<Identifier, TreasurePool> pools) {
        static Catalog load(ResourceManager resources) {
            var settings = new HashMap<Identifier, Attunement.Settings>();
            var pools = new HashMap<Identifier, TreasurePool>();
            var drops = new HashMap<Identifier, DungeonLoot.Settings>();
            SimpleJsonResourceReloadListener.scanDirectory(resources, FileToIdConverter.json("treasure_drops"),
                    JsonOps.INSTANCE, DungeonLoot.Settings.CODEC, drops);
            SimpleJsonResourceReloadListener.scanDirectory(resources, FileToIdConverter.json("treasure_settings"),
                    JsonOps.INSTANCE, Attunement.Settings.CODEC, settings);
            SimpleJsonResourceReloadListener.scanDirectory(resources, FileToIdConverter.json("treasure"),
                    JsonOps.INSTANCE, TreasurePool.CODEC, pools);
            return new Catalog(settings.getOrDefault(SETTINGS, Attunement.Settings.DEFAULT),
                    drops.getOrDefault(Identifier.fromNamespaceAndPath(MOD_ID, "settings"), DungeonLoot.Settings.DEFAULT), pools);
        }
    }

    static Catalog catalog(MinecraftServer server) {
        return CATALOGS.computeIfAbsent(server.getResourceManager(), Catalog::load);
    }

    private static Attunement state(ServerPlayer player) {
        return PLAYERS.computeIfAbsent(player, ignored -> new Attunement());
    }

    public static Stats active(ServerPlayer player) {
        return state(player).active(target(player));
    }

    static void tick(MinecraftServer server) {
        var settings = catalog(server).settings;
        for (var player : server.getPlayerList().getPlayers()) {
            state(player).tick(target(player), settings);
        }
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, String literal) {
        dispatcher.register(Commands.literal(literal)
                .executes(ctx -> {
                    var player = ctx.getSource().getPlayerOrException();
                    var target = target(player);
                    var active = state(player).active(target);
                    ctx.getSource().sendSuccess(() -> Component.literal("Active / target: Luck "
                            + active.luck() + " / " + target.luck() + ", Magic Find "
                            + active.magicFind() + "% / " + target.magicFind() + "%"), false);
                    return 1;
                })
                .then(Commands.literal("roll").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .then(Commands.argument("pool", IdentifierArgument.id()).executes(ctx ->
                                award(ctx.getSource(), ctx.getSource().getPlayerOrException(),
                                        IdentifierArgument.getId(ctx, "pool"))))));
    }

    public static int award(CommandSourceStack source, ServerPlayer player, Identifier id) {
        var pools = catalog(source.getServer()).pools;
        var pool = pools.get(id);
        if (pool == null) {
            source.sendFailure(Component.literal("Unknown treasure pool: " + id));
            return 0;
        }
        List<Item> items;
        try {
            items = pool.roll(pools, active(player), player.getRandom());
        } catch (IllegalArgumentException error) {
            source.sendFailure(Component.literal(id + ": " + error.getMessage()));
            return 0;
        }
        for (var item : items) player.getInventory().placeItemBackInInventory(item.getDefaultInstance());
        source.sendSuccess(() -> Component.literal(id + ": " + items.size() + " awarded"), false);
        return items.size();
    }
}
