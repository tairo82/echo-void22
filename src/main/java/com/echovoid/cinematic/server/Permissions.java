package com.echovoid.cinematic.server;

import com.echovoid.cinematic.*;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.server.permission.PermissionAPI;
import net.neoforged.neoforge.server.permission.events.PermissionGatherEvent;
import net.neoforged.neoforge.server.permission.nodes.*;

/** Узлы прав. Без плагина прав (например, LuckPerms) действует уровень оператора из конфига. */
public final class Permissions {
    public static final PermissionNode<Boolean> PLAY = node("play");
    public static final PermissionNode<Boolean> EDIT = node("edit");
    public static final PermissionNode<Boolean> NPC = node("npc");
    public static final PermissionNode<Boolean> RECORD = node("record");

    private Permissions() {}

    private static PermissionNode<Boolean> node(String name) {
        return new PermissionNode<>(EchoCinematic.ID, name, PermissionTypes.BOOLEAN,
            (player, uuid, context) -> player != null && player.hasPermissions(Config.PERMISSION_LEVEL.get()));
    }

    public static void gather(PermissionGatherEvent.Nodes e) { e.addNodes(PLAY, EDIT, NPC, RECORD); }
    public static boolean has(ServerPlayer p, PermissionNode<Boolean> node) { return PermissionAPI.getPermission(p, node); }

    public static boolean has(CommandSourceStack s, PermissionNode<Boolean> node) {
        return s.getEntity() instanceof ServerPlayer p ? has(p, node) : s.hasPermission(Config.PERMISSION_LEVEL.get());
    }
}
