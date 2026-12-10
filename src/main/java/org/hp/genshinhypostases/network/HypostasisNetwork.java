package org.hp.genshinhypostases.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.hp.genshinhypostases.GenshinHypostases;
import org.hp.genshinhypostases.item.StaffOfHomaItem;

// 无相系列轻量网络通道（26.1.2 NeoForge）：同步护摩之杖重击穿刺过程中的跳跃取消后摇指令。
public final class HypostasisNetwork {
    private static final String PROTOCOL_VERSION = "1";

    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar(PROTOCOL_VERSION)
                .playToServer(
                        HomaJumpCancelPayload.TYPE,
                        HomaJumpCancelPayload.STREAM_CODEC,
                        HypostasisNetwork::handleHomaJumpCancel
                );
    }

    public static void sendHomaJumpCancel() {
        ClientPacketDistributor.sendToServer(HomaJumpCancelPayload.INSTANCE);
    }

    private static void handleHomaJumpCancel(HomaJumpCancelPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer serverPlayer) {
                StaffOfHomaItem.requestServerJumpCancel(serverPlayer);
            }
        });
    }

    public record HomaJumpCancelPayload() implements CustomPacketPayload {
        public static final HomaJumpCancelPayload INSTANCE = new HomaJumpCancelPayload();
        public static final Type<HomaJumpCancelPayload> TYPE = new Type<>(
                Identifier.fromNamespaceAndPath(GenshinHypostases.MOD_ID, "homa_jump_cancel"));
        public static final StreamCodec<ByteBuf, HomaJumpCancelPayload> STREAM_CODEC =
                StreamCodec.unit(INSTANCE);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    private HypostasisNetwork() {
    }
}
