package com.echovoid.cinematic.net;

import com.echovoid.cinematic.EchoCinematic;
import com.echovoid.cinematic.core.net.Chunker;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Четыре вида пакетов: часть документа и короткая команда — в каждую сторону. */
public final class Payloads {
    private Payloads() {}

    /** Часть сжатого документа для клиента: сцена, список файлов, сообщения. */
    public record DocToClient(String kind, int index, int total, byte[] data) implements CustomPacketPayload {
        public static final Type<DocToClient> TYPE = new Type<>(EchoCinematic.id("doc_s2c"));
        public static final StreamCodec<RegistryFriendlyByteBuf, DocToClient> CODEC = StreamCodec.of((b, p) -> {
            b.writeUtf(p.kind, 32);
            b.writeVarInt(p.index);
            b.writeVarInt(p.total);
            b.writeByteArray(p.data);
        }, b -> new DocToClient(b.readUtf(32), b.readVarInt(), b.readVarInt(), b.readByteArray(Chunker.CHUNK)));
        @Override public Type<DocToClient> type() { return TYPE; }
    }

    public record DocToServer(String kind, int index, int total, byte[] data) implements CustomPacketPayload {
        public static final Type<DocToServer> TYPE = new Type<>(EchoCinematic.id("doc_c2s"));
        public static final StreamCodec<RegistryFriendlyByteBuf, DocToServer> CODEC = StreamCodec.of((b, p) -> {
            b.writeUtf(p.kind, 32);
            b.writeVarInt(p.index);
            b.writeVarInt(p.total);
            b.writeByteArray(p.data);
        }, b -> new DocToServer(b.readUtf(32), b.readVarInt(), b.readVarInt(), b.readByteArray(Chunker.CHUNK)));
        @Override public Type<DocToServer> type() { return TYPE; }
    }

    /** Управление показом: sync, stop, open_editor, freecam. */
    public record ControlToClient(String action, int session, int tick, boolean paused) implements CustomPacketPayload {
        public static final Type<ControlToClient> TYPE = new Type<>(EchoCinematic.id("ctl_s2c"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ControlToClient> CODEC = StreamCodec.of((b, p) -> {
            b.writeUtf(p.action, 32);
            b.writeVarInt(p.session);
            b.writeVarInt(p.tick);
            b.writeBoolean(p.paused);
        }, b -> new ControlToClient(b.readUtf(32), b.readVarInt(), b.readVarInt(), b.readBoolean()));
        @Override public Type<ControlToClient> type() { return TYPE; }
    }

    public record ControlToServer(String action, String arg, int value) implements CustomPacketPayload {
        public static final Type<ControlToServer> TYPE = new Type<>(EchoCinematic.id("ctl_c2s"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ControlToServer> CODEC = StreamCodec.of((b, p) -> {
            b.writeUtf(p.action, 32);
            b.writeUtf(p.arg, 256);
            b.writeVarInt(p.value);
        }, b -> new ControlToServer(b.readUtf(32), b.readUtf(256), b.readVarInt()));
        @Override public Type<ControlToServer> type() { return TYPE; }
    }
}
