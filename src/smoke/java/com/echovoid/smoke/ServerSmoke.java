package com.echovoid.smoke;

import com.echovoid.cinematic.EchoCinematic;
import com.echovoid.cinematic.core.math.Vec3d;
import com.echovoid.cinematic.entity.*;
import com.echovoid.cinematic.server.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.gametest.*;

@GameTestHolder("echosmoke")
@PrefixGameTestTemplate(false)
public class ServerSmoke {
    @GameTest(template = "empty")
    public static void libraryLoads(GameTestHelper h) {
        h.assertTrue(SceneStore.INSTANCE.errors().isEmpty(), "errors: " + SceneStore.INSTANCE.errors());
        h.assertTrue(SceneStore.INSTANCE.sceneIds().size() >= 4, "scenes: " + SceneStore.INSTANCE.sceneIds());
        h.assertTrue(SceneStore.INSTANCE.npcIds().size() >= 3, "npcs");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void commandsRun(GameTestHelper h) {
        var server = h.getLevel().getServer();
        for (String c : new String[] {"cinematic", "cinematic reload", "cinematic npc", "cinematic actors battle", "cinematic flag a b", "cinematic flag", "cinematic flag a clear", "cinematic stop"})
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), c);
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void npcPatrolsAndSurvivesSaving(GameTestHelper h) {
        BlockPos a = h.absolutePos(new BlockPos(2, 2, 2)), b = h.absolutePos(new BlockPos(9, 2, 9));
        CinematicNpc npc = EditorService.spawnNpc(h.getLevel(), "wanderer", a.getBottomCenter(), 0);
        npc.profile().route.add(new Vec3d(b.getX() + 0.5, b.getY(), b.getZ() + 0.5));
        npc.profile().behavior = "patrol";
        CompoundTag tag = new CompoundTag();
        npc.addAdditionalSaveData(tag);
        CinematicNpc copy = new CinematicNpc(EchoCinematic.NPC.get(), h.getLevel());
        copy.readAdditionalSaveData(tag);
        h.assertTrue(copy.profile().toJsonString().equals(npc.profile().toJsonString()), "profile changed after save");
        h.succeedWhen(() -> h.assertTrue(npc.distanceToSqr(b.getBottomCenter()) < 4, "npc did not reach the point: " + npc.position()));
    }
}
