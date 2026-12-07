package com.clearutils;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

@Mod.EventBusSubscriber(modid = ClearUtils.ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public class ClientEvents {

    public static volatile boolean enabled = false;   // espectador al morir
    private static boolean prevL, prevR;
    private static boolean vhsOn = false;
    private static final ResourceLocation VHS = new ResourceLocation(ClearUtils.ID, "shaders/post/vhs.json");

    // ---- llamados desde Net ----
    public static void applySync(Net.SyncMsg m) {
        StormState s = StormState.CLIENT;
        s.active = m.active(); s.dim = m.dim();
        s.cx = m.cx(); s.cz = m.cz(); s.r0 = m.r0(); s.r1 = m.r1();
        s.start = m.start(); s.dur = Math.max(1, m.dur());
    }

    public static void setVhs(boolean on) {
        vhsOn = on;
        Minecraft mc = Minecraft.getInstance();
        if (on) mc.gameRenderer.loadEffect(VHS);
        else mc.gameRenderer.shutdownEffect();
    }

    // ---- utilidades ----
    private static boolean inDimension(Minecraft mc) {
        StormState s = StormState.CLIENT;
        return s.active && mc.level != null && mc.level.dimension().location().toString().equals(s.dim);
    }

    private static boolean playerOutside(Minecraft mc) {
        if (mc.player == null || !inDimension(mc)) return false;
        StormState s = StormState.CLIENT;
        double dx = mc.player.getX() - s.cx, dz = mc.player.getZ() - s.cz;
        return Math.sqrt(dx * dx + dz * dz) > s.radius(mc.level.getGameTime());
    }

    // ---- respawn automatico ----
    @SubscribeEvent
    public static void onScreen(ScreenEvent.Opening e) {
        Minecraft mc = Minecraft.getInstance();
        if (enabled && e.getNewScreen() instanceof DeathScreen && mc.player != null) {
            mc.player.respawn();
            e.setCanceled(true);
        }
    }

    // ---- tick: teclas A/D, VHS, lluvia ----
    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();

        boolean active = enabled && mc.player != null && mc.player.isSpectator() && mc.screen == null;
        boolean l = active && mc.options.keyLeft.isDown();
        boolean r = active && mc.options.keyRight.isDown();
        if (l && !prevL) Net.CH.sendToServer(new Net.KeyMsg(-1));
        if (r && !prevR) Net.CH.sendToServer(new Net.KeyMsg(1));
        prevL = l;
        prevR = r;

        if (mc.level == null || mc.player == null) return;

        if (vhsOn && mc.gameRenderer.currentEffect() == null && mc.level.getGameTime() % 20 == 0)
            mc.gameRenderer.loadEffect(VHS);

        if (playerOutside(mc)) {
            var rnd = mc.level.random;
            for (int i = 0; i < 25; i++) {
                double x = mc.player.getX() + (rnd.nextDouble() - 0.5) * 20;
                double y = mc.player.getY() + 2 + rnd.nextDouble() * 8;
                double z = mc.player.getZ() + (rnd.nextDouble() - 0.5) * 20;
                mc.level.addParticle(ParticleTypes.RAIN, x, y, z, 0, -0.5, 0);
            }
        }
    }

    @SubscribeEvent
    public static void onFog(ViewportEvent.ComputeFogColor e) {
        if (playerOutside(Minecraft.getInstance())) {
            e.setRed(Mth.lerp(0.6f, e.getRed(), 0.30f));
            e.setGreen(Mth.lerp(0.6f, e.getGreen(), 0.10f));
            e.setBlue(Mth.lerp(0.6f, e.getBlue(), 0.45f));
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut e) {
        enabled = false;
        vhsOn = false;
        prevL = prevR = false;
        StormState.CLIENT.active = false;
    }

    // ---- borde circular ----
    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        if (!inDimension(mc)) return;

        StormState s = StormState.CLIENT;
        double now = mc.level.getGameTime() + e.getPartialTick();
        double r = s.radius(now);
        Vec3 cam = e.getCamera().getPosition();

        double camAng = Math.atan2(cam.z - s.cz, cam.x - s.cx);
        double span = Math.min(Math.PI, 160.0 / Math.max(r, 1.0));
        double step = 3.0 / Math.max(r, 1.0);

        float ya = -64f, yb = 128f;
        float pulse = 0.28f + 0.10f * (float) Math.sin(now * 0.1);
        Matrix4f m = e.getPoseStack().last().pose();

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.depthMask(false);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);

        BufferBuilder bb = Tesselator.getInstance().getBuilder();
        bb.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (double a = camAng - span; a < camAng + span; a += step) {
            float xa = (float) (s.cx + Math.cos(a) * r - cam.x);
            float za = (float) (s.cz + Math.sin(a) * r - cam.z);
            float xb = (float) (s.cx + Math.cos(a + step) * r - cam.x);
            float zb = (float) (s.cz + Math.sin(a + step) * r - cam.z);

            bb.vertex(m, xa, ya, za).color(0.60f, 0.10f, 1.0f, pulse * 0.4f).endVertex();
            bb.vertex(m, xb, ya, zb).color(0.60f, 0.10f, 1.0f, pulse * 0.4f).endVertex();
            bb.vertex(m, xb, yb, zb).color(0.75f, 0.30f, 1.0f, pulse).endVertex();
            bb.vertex(m, xa, yb, za).color(0.75f, 0.30f, 1.0f, pulse).endVertex();
        }
        BufferUploader.drawWithShader(bb.end());

        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
    }
}
