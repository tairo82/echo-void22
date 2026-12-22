package com.echovoid.cinematic.server;

import com.echovoid.cinematic.net.Network;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.*;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.*;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.server.*;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.server.permission.events.PermissionGatherEvent;

/** Жизненный цикл и защита мира: зритель во время сцены не может ни получить урон, ни изменить блоки. */
public final class ServerEvents {
    private ServerEvents() {}

    public static void register(IEventBus bus) {
        bus.addListener(PermissionGatherEvent.Nodes.class, Permissions::gather);
        bus.addListener(RegisterCommandsEvent.class, e -> CinematicCommand.register(e.getDispatcher()));
        bus.addListener(ServerStartedEvent.class, e -> { StoryFlags.load(e.getServer()); SceneStore.INSTANCE.reload(); });
        bus.addListener(ServerStoppingEvent.class, e -> Director.stopAll());
        bus.addListener(ServerTickEvent.Post.class, e -> Director.tick());
        bus.addListener(PlayerEvent.PlayerLoggedInEvent.class, e -> { if (e.getEntity() instanceof ServerPlayer p) ViewerGuard.restore(p); });
        bus.addListener(PlayerEvent.PlayerLoggedOutEvent.class, e -> {
            if (!(e.getEntity() instanceof ServerPlayer p)) return;
            Director.disconnected(p);
            Network.forget(p.getUUID());
        });
        bus.addListener(LivingIncomingDamageEvent.class, e -> guard(e, e.getEntity()));
        bus.addListener(AttackEntityEvent.class, e -> guard(e, e.getEntity()));
        bus.addListener(PlayerInteractEvent.RightClickBlock.class, e -> guard(e, e.getEntity()));
        bus.addListener(PlayerInteractEvent.LeftClickBlock.class, e -> guard(e, e.getEntity()));
        bus.addListener(PlayerInteractEvent.RightClickItem.class, e -> guard(e, e.getEntity()));
        bus.addListener(PlayerInteractEvent.EntityInteract.class, e -> guard(e, e.getEntity()));
        bus.addListener(PlayerInteractEvent.EntityInteractSpecific.class, e -> guard(e, e.getEntity()));
        bus.addListener(BlockEvent.BreakEvent.class, e -> guard(e, e.getPlayer()));
        bus.addListener(BlockEvent.EntityPlaceEvent.class, e -> guard(e, e.getEntity()));
    }

    private static void guard(ICancellableEvent event, Entity who) {
        if (who instanceof ServerPlayer p && Director.of(p) != null) event.setCanceled(true);
    }
}
