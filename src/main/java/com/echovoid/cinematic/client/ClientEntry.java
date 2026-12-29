package com.echovoid.cinematic.client;

import com.echovoid.cinematic.*;
import com.echovoid.cinematic.client.fx.*;
import com.echovoid.cinematic.client.gui.*;
import com.echovoid.cinematic.client.render.*;
import com.echovoid.cinematic.net.Network;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.level.material.FogType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

/** Клиентская точка входа: на выделенном сервере этот класс не загружается. */
@Mod(value = EchoCinematic.ID, dist = Dist.CLIENT)
public final class ClientEntry {
    public static final KeyMapping OPEN = key("director", GLFW.GLFW_KEY_F7);
    public static final KeyMapping SKIP = key("skip", GLFW.GLFW_KEY_BACKSPACE);
    public static final KeyMapping POINT = key("point", GLFW.GLFW_KEY_K);

    private static KeyMapping key(String name, int code) {
        return new KeyMapping("key.echocinematic." + name, InputConstants.Type.KEYSYM, code, "key.categories.echocinematic");
    }

    public ClientEntry(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT, Config.CLIENT);
        Network.bindClient(ClientData::document, ClientData::control);

        modBus.addListener(RegisterKeyMappingsEvent.class, e -> { e.register(OPEN); e.register(SKIP); e.register(POINT); });
        modBus.addListener(EntityRenderersEvent.RegisterRenderers.class, e -> e.registerEntityRenderer(EchoCinematic.NPC.get(), NpcRenderer::new));
        modBus.addListener(RegisterClientReloadListenersEvent.class, e -> e.registerReloadListener((ResourceManagerReloadListener) rm -> {
            Animations.reload(rm);
            PostFx.invalidate();
        }));

        IEventBus bus = NeoForge.EVENT_BUS;
        bus.addListener(ClientTickEvent.Post.class, e -> tick());
        bus.addListener(ClientPlayerNetworkEvent.LoggingOut.class, e -> { FreeCam.stop(); ClientSession.stop(true); });
        bus.addListener(RenderFrameEvent.Pre.class, e -> {
            float partial = e.getPartialTick().getGameTimeDeltaPartialTick(true);
            if (ClientSession.current != null) ClientSession.current.frame(partial);
            FreeCam.frame();
        });
        bus.addListener(RenderFrameEvent.Post.class, e -> { if (ClientSession.current != null) ClientSession.current.frameRendered(); });

        // Камера. Позицию задаёт сущность CameraRig: событие углов срабатывает раньше, чем движок ставит позицию.
        bus.addListener(ViewportEvent.ComputeCameraAngles.class, e -> {
            if (!CameraRig.active()) return;
            e.setYaw(CameraRig.yaw);
            e.setPitch(CameraRig.pitch);
            e.setRoll(CameraRig.roll);
        });
        bus.addListener(ViewportEvent.ComputeFov.class, e -> { if (CameraRig.active() && e.usedConfiguredFov()) e.setFOV(CameraRig.fov); });
        bus.addListener(RenderHandEvent.class, e -> { if (CameraRig.active()) e.setCanceled(true); });
        // Реальные игроки никогда не попадают в кадр: в сцене играют только NPC.
        bus.addListener(RenderPlayerEvent.Pre.class, e -> { if (ClientSession.current != null) e.setCanceled(true); });

        bus.addListener(ViewportEvent.RenderFog.class, e -> {
            ClientSession s = ClientSession.current;
            // Купол неба не трогаем: иначе он зальётся ровным цветом и искажение неба станет незаметным.
            if (s == null || s.fx.fog <= 0 || e.getType() != FogType.NONE || e.getMode() == FogRenderer.FogMode.FOG_SKY) return;
            float k = (float) s.fx.fog;
            e.setNearPlaneDistance(e.getNearPlaneDistance() + ((float) s.fx.fogNear - e.getNearPlaneDistance()) * k);
            e.setFarPlaneDistance(e.getFarPlaneDistance() + ((float) s.fx.fogFar - e.getFarPlaneDistance()) * k);
            e.setCanceled(true); // отмена означает «применить изменённые значения»
        });
        bus.addListener(ViewportEvent.ComputeFogColor.class, e -> {
            ClientSession s = ClientSession.current;
            if (s == null || s.fx.fog <= 0) return;
            float k = (float) s.fx.fog;
            int c = s.fx.fogColor;
            e.setRed(e.getRed() + ((c >> 16 & 255) / 255F - e.getRed()) * k);
            e.setGreen(e.getGreen() + ((c >> 8 & 255) / 255F - e.getGreen()) * k);
            e.setBlue(e.getBlue() + ((c & 255) / 255F - e.getBlue()) * k);
        });

        bus.addListener(RenderLevelStageEvent.class, e -> {
            ClientSession s = ClientSession.current;
            if (s == null) return;
            if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
                WorldFx.render(s, e.getModelViewMatrix(), e.getCamera());
                PropFx.render(s, e.getModelViewMatrix(), e.getCamera(), true);
            } else if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES) PropFx.render(s, e.getModelViewMatrix(), e.getCamera(), false);
            else if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) PostFx.render(s);
        });
        bus.addListener(RenderGuiEvent.Pre.class, e -> {
            ClientSession s = ClientSession.current;
            if (s != null) {
                if (s.scene.hideHud) e.setCanceled(true);
                Overlay.render(s, e.getGuiGraphics());
            } else if (FreeCam.active()) {
                e.setCanceled(true);
                Overlay.freeCam(e.getGuiGraphics());
            }
        });

        // Блокировка управления зрителя.
        bus.addListener(MovementInputUpdateEvent.class, e -> {
            if (!locked()) return;
            var in = e.getInput();
            in.leftImpulse = in.forwardImpulse = 0;
            in.up = in.down = in.left = in.right = in.jumping = in.shiftKeyDown = false;
        });
        bus.addListener(InputEvent.InteractionKeyMappingTriggered.class, e -> {
            if (!locked()) return;
            e.setSwingHand(false);
            e.setCanceled(true);
        });
        bus.addListener(ScreenEvent.Opening.class, e -> {
            if (FreeCam.active() && e.getNewScreen() instanceof PauseScreen) { // Esc завершает облёт и возвращает в редактор
                e.setCanceled(true);
                Minecraft.getInstance().execute(FreeCam::exit);
                return;
            }
            if (locked() && e.getNewScreen() instanceof AbstractContainerScreen<?>) e.setCanceled(true);
        });
        bus.addListener(SelectMusicEvent.class, e -> { if (ClientSession.current != null) e.overrideMusic(null); });
    }

    private static boolean locked() { return FreeCam.active() || ClientSession.current != null && ClientSession.current.scene.lockPlayers; }

    private static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (ClientSession.current != null && !mc.isPaused()) ClientSession.current.tick();
        while (OPEN.consumeClick()) if (mc.screen == null && !FreeCam.active()) { ClientData.openOnUpdate = true; Network.controlServer("browser", "", 0); }
        while (SKIP.consumeClick()) {
            ClientSession s = ClientSession.current;
            if (s != null && !s.preview && s.scene.skippable) Network.controlServer("skip", "", 0);
        }
        while (POINT.consumeClick()) FreeCam.capture();
    }
}
