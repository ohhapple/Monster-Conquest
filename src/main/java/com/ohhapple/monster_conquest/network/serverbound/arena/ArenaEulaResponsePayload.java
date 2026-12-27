package com.ohhapple.monster_conquest.network.serverbound.arena;

import com.ohhapple.monster_conquest.Monster_conquest;
import com.ohhapple.monster_conquest.arena.external.ExternalArenaMainCoordinator;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;

import java.util.UUID;

/** 客户端 → 服务端：玩家对一次明确的竞技子服 EULA 请求作出选择。 */
public record ArenaEulaResponsePayload(UUID requestId, boolean accepted)
        implements CustomPacketPayload {

    public static final Type<ArenaEulaResponsePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(
                    Monster_conquest.MODID, "arena_eula_response"));

    public static final StreamCodec<RegistryFriendlyByteBuf,
            ArenaEulaResponsePayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeUUID(payload.requestId());
                buf.writeBoolean(payload.accepted());
            },
            buf -> new ArenaEulaResponsePayload(
                    buf.readUUID(), buf.readBoolean()));

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ArenaEulaResponsePayload payload,
                              IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                ExternalArenaMainCoordinator.handleEulaResponse(
                        player, payload.requestId(), payload.accepted());
            }
        });
    }
}
