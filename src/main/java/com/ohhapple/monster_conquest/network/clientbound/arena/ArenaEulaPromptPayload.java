package com.ohhapple.monster_conquest.network.clientbound.arena;

import com.ohhapple.monster_conquest.Monster_conquest;
import com.ohhapple.monster_conquest.network.ClientboundPayloadRouter;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;

import java.util.UUID;

/** 单人主服第一次启动竞技子服前，请求本机玩家明确处理 Minecraft EULA。 */
public record ArenaEulaPromptPayload(UUID requestId, int roomId)
        implements CustomPacketPayload {

    public static final Type<ArenaEulaPromptPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(
                    Monster_conquest.MODID, "arena_eula_prompt"));

    public static final StreamCodec<RegistryFriendlyByteBuf,
            ArenaEulaPromptPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeUUID(payload.requestId());
                buf.writeVarInt(payload.roomId());
            },
            buf -> new ArenaEulaPromptPayload(
                    buf.readUUID(), buf.readVarInt()));

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ArenaEulaPromptPayload payload,
                              IPayloadContext context) {
        ClientboundPayloadRouter.dispatch(payload, context);
    }
}
