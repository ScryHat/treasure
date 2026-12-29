package com.scryhat.treasure;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Locale;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LOCKED;

/** Link the optional Lockbox API only when a tiered reward chest is used. */
final class LockboxBridge implements InvocationHandler {
    private static final String API = "io.github.product17.lockbox.api.RewardLocks";
    private static final Method BEGIN = findBegin();
    private static final boolean SUPPORTS_WARNING = supportsWarning();

    private static Method findBegin() {
        try {
            return Class.forName(API).getMethod("begin", ServerPlayer.class, Class.forName(API + "$Target"));
        } catch (ClassNotFoundException absent) {
            return null;
        } catch (NoSuchMethodException incompatible) {
            throw new IllegalStateException("Incompatible Lockbox reward API", incompatible);
        }
    }

    private static boolean supportsWarning() {
        if (BEGIN == null) return false;
        try {
            return BEGIN.getParameterTypes()[1].getMethod("breakOnFailure").getReturnType() == boolean.class;
        } catch (NoSuchMethodException legacy) {
            return false;
        }
    }

    private static boolean isPick(ServerPlayer player) {
        try {
            return (boolean) BEGIN.getDeclaringClass().getMethod("isLockpick", ItemStack.class)
                    .invoke(null, player.getMainHandItem());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Lockbox could not identify a lockpick", e);
        }
    }

    static boolean begin(ServerPlayer player, RewardChest.Claims chest) {
        if (BEGIN == null) return false;
        if (chest.breakOnFailure() && !SUPPORTS_WARNING && isPick(player)) {
            player.sendOverlayMessage(Component.translatable("treasure.chest.warning_unavailable"));
            return true;
        }
        try {
            return (boolean) BEGIN.invoke(null, player, target(player, chest));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Lockbox could not start a reward attempt", e);
        }
    }

    static Object target(ServerPlayer player, RewardChest.Claims chest) {
        var type = BEGIN.getParameterTypes()[1];
        return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, new LockboxBridge(player, chest));
    }

    private final ServerPlayer owner;
    private final ServerLevel level;
    private final RewardChest.Claims chest;
    private final int generation;
    private final boolean breakOnFailure;
    private final String tier;
    private final LockBonuses.Bonus bonus;
    private boolean won;

    private LockboxBridge(ServerPlayer player, RewardChest.Claims chest) {
        this.owner = player;
        this.level = player.level();
        this.chest = chest;
        this.generation = chest.generation;
        this.breakOnFailure = chest.breakOnFailure();
        this.tier = chest.tier.toUpperCase(Locale.ROOT);
        this.bonus = chest.bonus(level);
    }

    private boolean matches(Object player, boolean locked) {
        return owner == player && !owner.hasDisconnected() && owner.isAlive() && !owner.isSpectator() && owner.level() == level
                && !chest.isRemoved() && level.hasChunkAt(chest.getBlockPos())
                && level.getBlockEntity(chest.getBlockPos()) == chest
                && chest.generation == generation + (locked ? 0 : 1)
                && chest.getBlockState().getValue(LOCKED) == locked;
    }

    @Override
    public Object invoke(Object proxy, Method method, Object[] args) throws ReflectiveOperationException {
        return switch (method.getName()) {
            case "pos" -> chest.getBlockPos();
            case "tier" -> method.getReturnType().getField(tier).get(null);
            case "basePercent" -> bonus.base();
            case "flawlessPercent" -> bonus.flawless();
            case "breakOnFailure" -> breakOnFailure;
            case "valid" -> !won && matches(args[0], true)
                    && (!breakOnFailure || SUPPORTS_WARNING || !isPick(owner));
            case "jammed" -> chest.jammed(owner);
            case "jam" -> {
                if (!won && matches(args[0], true) && (!breakOnFailure || SUPPORTS_WARNING)) {
                    chest.jam(owner, (boolean) args[1], (long) args[2]);
                }
                yield null;
            }
            case "unlock" -> {
                if (won || !matches(args[0], true)) yield false;
                won = chest.unlock(level, bonus.total((boolean) args[1]));
                yield won;
            }
            case "canOpen" -> won && matches(args[0], false) && chest.available(owner.getUUID());
            case "open" -> {
                if (won && matches(args[0], false)) RewardChest.claim(level, chest.getBlockPos(), owner);
                yield null;
            }
            case "equals" -> proxy == args[0];
            case "hashCode" -> System.identityHashCode(proxy);
            case "toString" -> "Treasure lock at " + chest.getBlockPos();
            default -> throw new UnsupportedOperationException(method.toString());
        };
    }
}
