package com.echovoid.cinematic.net;

import com.echovoid.cinematic.EchoCinematic;
import com.echovoid.cinematic.core.net.Chunker;
import com.echovoid.cinematic.net.Payloads.*;
import com.echovoid.cinematic.server.EditorService;
import java.io.IOException;
import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Регистрация пакетов и сборка документов из частей. Обработчики NeoForge по умолчанию вызывает в главном потоке. */
public final class Network {
    private static final Map<UUID, Map<String, Chunker.Assembler>> INCOMING = new HashMap<>();
    private static final Map<String, Chunker.Assembler> CLIENT_INCOMING = new HashMap<>();
    /** Заполняет клиентская часть; на выделенном сервере остаются пустыми, и клиентские классы не загружаются. */
    private static BiConsumer<String, String> clientDoc = (k, t) -> { };
    private static Consumer<ControlToClient> clientControl = p -> { };

    private Network() {}

    public static void bindClient(BiConsumer<String, String> doc, Consumer<ControlToClient> control) {
        clientDoc = doc;
        clientControl = control;
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar r = event.registrar("1");
        r.playToClient(DocToClient.TYPE, DocToClient.CODEC, (p, ctx) -> {
            try {
                String text = CLIENT_INCOMING.computeIfAbsent(p.kind(), k -> new Chunker.Assembler()).accept(p.index(), p.total(), p.data());
                if (text != null) clientDoc.accept(p.kind(), text);
            } catch (IOException e) {
                EchoCinematic.LOG.warn("Повреждённый документ {} от сервера: {}", p.kind(), e.getMessage());
            }
        });
        r.playToClient(ControlToClient.TYPE, ControlToClient.CODEC, (p, ctx) -> clientControl.accept(p));
        r.playToServer(DocToServer.TYPE, DocToServer.CODEC, (p, ctx) -> {
            // Права проверяются до накопления данных: посторонний не займёт память сервера.
            if (!(ctx.player() instanceof ServerPlayer sp) || !EditorService.mayUpload(sp, p.kind())) return;
            try {
                String text = INCOMING.computeIfAbsent(sp.getUUID(), k -> new HashMap<>()).computeIfAbsent(p.kind(), k -> new Chunker.Assembler())
                    .accept(p.index(), p.total(), p.data());
                if (text != null) EditorService.document(sp, p.kind(), text);
            } catch (IOException e) {
                EchoCinematic.LOG.warn("Повреждённый документ {} от {}: {}", p.kind(), sp.getScoreboardName(), e.getMessage());
            }
        });
        r.playToServer(ControlToServer.TYPE, ControlToServer.CODEC, (p, ctx) -> {
            if (ctx.player() instanceof ServerPlayer sp) EditorService.control(sp, p.action(), p.arg(), p.value());
        });
    }

    public static void forget(UUID player) { INCOMING.remove(player); }

    public static void sendDoc(ServerPlayer to, String kind, String text) {
        List<byte[]> parts = Chunker.split(text);
        for (int i = 0; i < parts.size(); i++) PacketDistributor.sendToPlayer(to, new DocToClient(kind, i, parts.size(), parts.get(i)));
    }

    public static void sendDocToServer(String kind, String text) {
        List<byte[]> parts = Chunker.split(text);
        for (int i = 0; i < parts.size(); i++) PacketDistributor.sendToServer(new DocToServer(kind, i, parts.size(), parts.get(i)));
    }

    public static void control(ServerPlayer to, String action, int session, int tick, boolean paused) {
        PacketDistributor.sendToPlayer(to, new ControlToClient(action, session, tick, paused));
    }

    public static void controlServer(String action, String arg, int value) { PacketDistributor.sendToServer(new ControlToServer(action, arg, value)); }
}
