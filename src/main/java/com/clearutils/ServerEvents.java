package com.clearutils;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.util.*;

@Mod.EventBusSubscriber(modid = ClearUtils.ID)
public class ServerEvents {

    private static final String KEY = "clearutils_locked";
    private static final Map<UUID, UUID> TARGETS = new HashMap<>();

    // ================= espectador =================
    private static boolean isLocked(ServerPlayer p) { return p.getPersistentData().getBoolean(KEY); }

    private static void unlock(ServerPlayer p) {
        p.getPersistentData().remove(KEY);
        TARGETS.remove(p.getUUID());
        if (p.getCamera() != p) p.setCamera(p);
    }

    private static List<ServerPlayer> candidates(MinecraftServer s, ServerPlayer self) {
        return s.getPlayerList().getPlayers().stream()
                .filter(t -> t != self && t.isAlive() && !t.isSpectator())
                .sorted(Comparator.comparing((ServerPlayer t) -> t.getGameProfile().getName()))
                .toList();
    }

    private static void hint(ServerPlayer p, ServerPlayer target) {
        p.displayClientMessage(Component.literal("§7◀ A   §fViendo a §e" + target.getGameProfile().getName() + "   §7D ▶"), true);
    }

    public static void cycle(ServerPlayer p, int dir) {
        if (!isLocked(p) || !p.isSpectator()) return;
        List<ServerPlayer> list = candidates(p.server, p);
        if (list.isEmpty()) return;
        UUID cur = TARGETS.get(p.getUUID());
        int idx = -1;
        for (int i = 0; i < list.size(); i++)
            if (list.get(i).getUUID().equals(cur)) idx = i;
        int n = idx < 0 ? 0 : Math.floorMod(idx + dir, list.size());
        ServerPlayer t = list.get(n);
        TARGETS.put(p.getUUID(), t.getUUID());
        p.setCamera(t);
        hint(p, t);
    }

    private static void setSpectate(MinecraftServer server, boolean on) {
        ClearData d = ClearData.get(server);
        d.enabled = on;
        d.setDirty();
        Net.CH.send(PacketDistributor.ALL.noArg(), new Net.StateMsg(on));
        if (!on)
            for (ServerPlayer p : server.getPlayerList().getPlayers())
                if (isLocked(p)) unlock(p);
    }

    // ================= comandos =================
    @SubscribeEvent
    public static void onCommands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("clearutils")
                .requires(s -> s.hasPermission(2)) // solo OP
                .then(Commands.literal("activar").executes(c -> {
                    setSpectate(c.getSource().getServer(), true);
                    c.getSource().sendSuccess(() -> Component.literal("§aEspectador al morir activado (A/D)."), true);
                    return 1;
                }))
                .then(Commands.literal("desactivar").executes(c -> {
                    setSpectate(c.getSource().getServer(), false);
                    c.getSource().sendSuccess(() -> Component.literal("§cEspectador al morir desactivado."), true);
                    return 1;
                }))
                .then(Commands.literal("estado").executes(c -> {
                    boolean on = ClearData.get(c.getSource().getServer()).enabled;
                    boolean st = StormState.SERVER.active;
                    c.getSource().sendSuccess(() -> Component.literal("Espectador al morir: " + (on ? "§aactivado" : "§cdesactivado")
                            + "§r | Tormenta: " + (st ? "§aactiva" : "§7inactiva")), false);
                    return 1;
                }))
                .then(Commands.literal("tormenta")
                        .then(Commands.literal("iniciar")
                                .then(Commands.argument("radioInicial", DoubleArgumentType.doubleArg(1))
                                        .then(Commands.argument("radioFinal", DoubleArgumentType.doubleArg(0))
                                                .then(Commands.argument("segundos", IntegerArgumentType.integer(1))
                                                        .executes(c -> start(c, c.getSource().getPosition().x, c.getSource().getPosition().z))
                                                        .then(Commands.argument("x", DoubleArgumentType.doubleArg())
                                                                .then(Commands.argument("z", DoubleArgumentType.doubleArg())
                                                                        .executes(c -> start(c,
                                                                                DoubleArgumentType.getDouble(c, "x"),
                                                                                DoubleArgumentType.getDouble(c, "z")))))))))
                        .then(Commands.literal("parar").executes(ServerEvents::stop)))
                .then(Commands.literal("vhs")
                        .then(Commands.literal("on")
                                .executes(c -> vhs(c, true, List.of(c.getSource().getPlayerOrException())))
                                .then(Commands.argument("objetivo", EntityArgument.players())
                                        .executes(c -> vhs(c, true, EntityArgument.getPlayers(c, "objetivo")))))
                        .then(Commands.literal("off")
                                .executes(c -> vhs(c, false, List.of(c.getSource().getPlayerOrException())))
                                .then(Commands.argument("objetivo", EntityArgument.players())
                                        .executes(c -> vhs(c, false, EntityArgument.getPlayers(c, "objetivo")))))));
    }

    // ================= tormenta =================
    private static int start(CommandContext<CommandSourceStack> c, double x, double z) {
        double r0 = DoubleArgumentType.getDouble(c, "radioInicial");
        double r1 = DoubleArgumentType.getDouble(c, "radioFinal");
        int secs = IntegerArgumentType.getInteger(c, "segundos");
        ServerLevel lvl = c.getSource().getLevel();

        StormState s = StormState.SERVER;
        s.active = true;
        s.dim = lvl.dimension().location().toString();
        s.cx = x; s.cz = z; s.r0 = r0; s.r1 = r1;
        s.start = lvl.getGameTime();
        s.dur = secs * 20L;
        Net.CH.send(PacketDistributor.ALL.noArg(), stormMsg(s));
        c.getSource().sendSuccess(() -> Component.literal("Tormenta iniciada: radio " + r0 + " -> " + r1 + " en " + secs + "s"), true);
        return 1;
    }

    private static int stop(CommandContext<CommandSourceStack> c) {
        StormState.SERVER.active = false;
        Net.CH.send(PacketDistributor.ALL.noArg(), stormMsg(StormState.SERVER));
        c.getSource().sendSuccess(() -> Component.literal("Tormenta detenida"), true);
        return 1;
    }

    private static int vhs(CommandContext<CommandSourceStack> c, boolean on, Collection<ServerPlayer> targets) throws CommandSyntaxException {
        for (ServerPlayer p : targets)
            Net.CH.send(PacketDistributor.PLAYER.with(() -> p), new Net.VhsMsg(on));
        c.getSource().sendSuccess(() -> Component.literal("VHS " + (on ? "activado" : "desactivado") + " para " + targets.size() + " jugador(es)"), true);
        return targets.size();
    }

    private static Net.SyncMsg stormMsg(StormState s) {
        return new Net.SyncMsg(s.active, s.dim, s.cx, s.cz, s.r0, s.r1, s.start, s.dur);
    }

    // ================= eventos =================
    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        boolean on = ClearData.get(p.server).enabled;
        Net.CH.send(PacketDistributor.PLAYER.with(() -> p), new Net.StateMsg(on));
        if (StormState.SERVER.active)
            Net.CH.send(PacketDistributor.PLAYER.with(() -> p), stormMsg(StormState.SERVER));
        if (!on && isLocked(p)) unlock(p);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent e) {
        TARGETS.remove(e.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent e) {
        StormState.SERVER.active = false;
        TARGETS.clear();
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || e.isEndConquered()) return;
        if (!ClearData.get(p.server).enabled) return;
        p.getPersistentData().putBoolean(KEY, true);
        p.setGameMode(GameType.SPECTATOR);
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;

        tickSpectators(server);
        tickStorm(server);
    }

    private static void tickSpectators(MinecraftServer server) {
        boolean on = ClearData.get(server).enabled;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (!isLocked(p)) continue;

            if (!on || !p.isSpectator()) { unlock(p); continue; }

            ServerPlayer target = null;
            UUID id = TARGETS.get(p.getUUID());
            if (id != null) {
                ServerPlayer t = server.getPlayerList().getPlayer(id);
                if (t != null && t != p && t.isAlive() && !t.isSpectator()) target = t;
            }
            if (target == null) {
                List<ServerPlayer> list = candidates(server, p);
                if (!list.isEmpty()) {
                    target = list.get(0);
                    TARGETS.put(p.getUUID(), target.getUUID());
                    hint(p, target);
                }
            }
            if (target == null) {
                if (p.getCamera() != p) p.setCamera(p);
                continue;
            }
            if (p.getCamera() != target) p.setCamera(target);
            if (p.tickCount % 20 == 0) hint(p, target);
        }
    }

    private static void tickStorm(MinecraftServer server) {
        StormState s = StormState.SERVER;
        if (!s.active) return;
        ServerLevel lvl = server.getLevel(ResourceKey.create(Registries.DIMENSION, new ResourceLocation(s.dim)));
        if (lvl == null || lvl.getGameTime() % 20 != 0) return;

        double r = s.radius(lvl.getGameTime());
        for (ServerPlayer p : lvl.players()) {
            if (p.isCreative() || p.isSpectator()) continue;
            double dx = p.getX() - s.cx, dz = p.getZ() - s.cz;
            if (Math.sqrt(dx * dx + dz * dz) > r)
                p.hurt(lvl.damageSources().outOfBorder(), 1.0F);
        }
    }
}
