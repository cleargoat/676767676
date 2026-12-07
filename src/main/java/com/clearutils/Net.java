package com.clearutils;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.function.Supplier;

public class Net {
    private static final String V = "1";
    public static final SimpleChannel CH = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(ClearUtils.ID, "main"), () -> V, V::equals, V::equals);

    public static void register() {
        int i = 0;
        CH.registerMessage(i++, StateMsg.class, StateMsg::enc, StateMsg::dec, StateMsg::handle);
        CH.registerMessage(i++, KeyMsg.class, KeyMsg::enc, KeyMsg::dec, KeyMsg::handle);
        CH.registerMessage(i++, SyncMsg.class, SyncMsg::enc, SyncMsg::dec, SyncMsg::handle);
        CH.registerMessage(i++, VhsMsg.class, VhsMsg::enc, VhsMsg::dec, VhsMsg::handle);
    }

    /** Servidor -> cliente: espectador al morir activado o no. */
    public record StateMsg(boolean enabled) {
        public static void enc(StateMsg m, FriendlyByteBuf b) { b.writeBoolean(m.enabled); }
        public static StateMsg dec(FriendlyByteBuf b) { return new StateMsg(b.readBoolean()); }
        public static void handle(StateMsg m, Supplier<NetworkEvent.Context> c) {
            c.get().enqueueWork(() ->
                    DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientEvents.enabled = m.enabled));
            c.get().setPacketHandled(true);
        }
    }

    /** Cliente -> servidor: -1 = A (anterior), 1 = D (siguiente). */
    public record KeyMsg(int dir) {
        public static void enc(KeyMsg m, FriendlyByteBuf b) { b.writeVarInt(m.dir); }
        public static KeyMsg dec(FriendlyByteBuf b) { return new KeyMsg(b.readVarInt()); }
        public static void handle(KeyMsg m, Supplier<NetworkEvent.Context> c) {
            c.get().enqueueWork(() -> {
                ServerPlayer p = c.get().getSender();
                if (p != null) ServerEvents.cycle(p, m.dir() < 0 ? -1 : 1);
            });
            c.get().setPacketHandled(true);
        }
    }

    /** Servidor -> cliente: estado de la tormenta. */
    public record SyncMsg(boolean active, String dim, double cx, double cz, double r0, double r1, long start, long dur) {
        public static void enc(SyncMsg m, FriendlyByteBuf b) {
            b.writeBoolean(m.active); b.writeUtf(m.dim);
            b.writeDouble(m.cx); b.writeDouble(m.cz); b.writeDouble(m.r0); b.writeDouble(m.r1);
            b.writeLong(m.start); b.writeLong(m.dur);
        }
        public static SyncMsg dec(FriendlyByteBuf b) {
            return new SyncMsg(b.readBoolean(), b.readUtf(), b.readDouble(), b.readDouble(),
                    b.readDouble(), b.readDouble(), b.readLong(), b.readLong());
        }
        public static void handle(SyncMsg m, Supplier<NetworkEvent.Context> c) {
            c.get().enqueueWork(() ->
                    DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientEvents.applySync(m)));
            c.get().setPacketHandled(true);
        }
    }

    /** Servidor -> cliente: VHS on/off. */
    public record VhsMsg(boolean on) {
        public static void enc(VhsMsg m, FriendlyByteBuf b) { b.writeBoolean(m.on); }
        public static VhsMsg dec(FriendlyByteBuf b) { return new VhsMsg(b.readBoolean()); }
        public static void handle(VhsMsg m, Supplier<NetworkEvent.Context> c) {
            c.get().enqueueWork(() ->
                    DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientEvents.setVhs(m.on)));
            c.get().setPacketHandled(true);
        }
    }
}
