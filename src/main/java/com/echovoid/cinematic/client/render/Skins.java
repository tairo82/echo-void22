package com.echovoid.cinematic.client.render;

import com.echovoid.cinematic.EchoCinematic;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.SkullBlockEntity;

/** Скин NPC: текстура из ресурс-пака или внешность по нику (сам игрок в сцене не участвует). */
public final class Skins {
    private static final Map<String, ResourceLocation> BY_NAME = new ConcurrentHashMap<>();
    private static final Set<String> REQUESTED = ConcurrentHashMap.newKeySet();
    private static final Map<String, ResourceLocation> TEXTURES = new HashMap<>();

    private Skins() {}

    public static ResourceLocation resolve(String skin) {
        if (skin.isBlank()) return DefaultPlayerSkin.getDefaultTexture();
        if (!skin.startsWith("player:")) {
            return TEXTURES.computeIfAbsent(skin, s -> {
                ResourceLocation id = ResourceLocation.tryParse(s);
                if (id != null && Minecraft.getInstance().getResourceManager().getResource(id).isPresent()) return id;
                EchoCinematic.LOG.warn("Нет текстуры скина {}", s);
                return DefaultPlayerSkin.getDefaultTexture();
            });
        }
        String name = skin.substring(7).trim();
        ResourceLocation ready = BY_NAME.get(name);
        if (ready != null) return ready;
        if (!name.isEmpty() && REQUESTED.add(name)) {
            SkullBlockEntity.fetchGameProfile(name).thenAccept(profile -> profile.ifPresent(p ->
                Minecraft.getInstance().getSkinManager().getOrLoad(p).thenAccept(s -> BY_NAME.put(name, s.texture()))));
        }
        return DefaultPlayerSkin.getDefaultTexture();
    }
}
