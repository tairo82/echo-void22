package com.echovoid.cinematic;

import com.echovoid.cinematic.entity.CinematicNpc;
import com.echovoid.cinematic.net.Network;
import com.echovoid.cinematic.server.*;
import com.mojang.logging.LogUtils;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.slf4j.Logger;

/** Общая точка входа. Клиентская часть подключается отдельно в {@code client.ClientEntry}, поэтому сервер её не загружает. */
@Mod(EchoCinematic.ID)
public final class EchoCinematic {
    public static final String ID = "echocinematic";
    public static final Logger LOG = LogUtils.getLogger();

    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, ID);

    /** updateInterval(1): позиция NPC уходит зрителям каждый тик, иначе движение в кадре было бы рваным. */
    public static final DeferredHolder<EntityType<?>, EntityType<CinematicNpc>> NPC = ENTITIES.register("npc",
        () -> EntityType.Builder.of(CinematicNpc::new, MobCategory.MISC).sized(0.6F, 1.8F).eyeHeight(1.62F)
            .clientTrackingRange(12).updateInterval(1).build("echocinematic:npc"));

    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);
    /** Реквизит для сцен: оружие в руках NPC. */
    static { for (String prop : new String[] {"void_blade", "energy_blade", "void_blade_broken", "energy_blade_broken", "tuning_fork", "tuning_fork_on", "craft_panel", "echo_crystal"}) ITEMS.registerSimpleItem(prop, new net.minecraft.world.item.Item.Properties().stacksTo(1)); }

    public EchoCinematic(IEventBus modBus, ModContainer container) {
        ENTITIES.register(modBus);
        ITEMS.register(modBus);
        modBus.addListener(EntityAttributeCreationEvent.class, e -> e.put(NPC.get(), CinematicNpc.createAttributes().build()));
        modBus.addListener(Network::register);
        container.registerConfig(ModConfig.Type.COMMON, Config.COMMON);
        ServerEvents.register(NeoForge.EVENT_BUS);
    }

    public static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(ID, path); }
}
