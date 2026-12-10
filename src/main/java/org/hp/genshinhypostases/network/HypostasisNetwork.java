package org.hp.genshinhypostases.network;

import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;
import org.hp.genshinhypostases.GenshinHypostases;
import org.hp.genshinhypostases.item.StaffOfHomaItem;

// 无相系列轻量网络通道（1.20.1 Forge）：同步护摩之杖重击穿刺过程中的跳跃取消后摇指令。
public final class HypostasisNetwork {
    private static final String PROTOCOL_VERSION = "1";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(GenshinHypostases.MOD_ID, "main"),
            () -> PROTOCOL_VERSION,
            PROTOCOL_VERSION::equals,
            PROTOCOL_VERSION::equals
    );
    private static boolean registered;

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        CHANNEL.registerMessage(
                0,
                HomaJumpCancelPacket.class,
                HomaJumpCancelPacket::encode,
                HomaJumpCancelPacket::decode,
                HomaJumpCancelPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER)
        );
    }

    public static void sendHomaJumpCancel() {
        CHANNEL.sendToServer(new HomaJumpCancelPacket());
    }

    public static final class HomaJumpCancelPacket {
        public static void encode(HomaJumpCancelPacket msg, FriendlyByteBuf buf) {
        }

        public static HomaJumpCancelPacket decode(FriendlyByteBuf buf) {
            return new HomaJumpCancelPacket();
        }

        public static void handle(HomaJumpCancelPacket msg, Supplier<NetworkEvent.Context> ctxSupplier) {
            NetworkEvent.Context ctx = ctxSupplier.get();
            ctx.enqueueWork(() -> {
                ServerPlayer sender = ctx.getSender();
                if (sender != null) {
                    StaffOfHomaItem.requestServerJumpCancel(sender);
                }
            });
            ctx.setPacketHandled(true);
        }
    }

    private HypostasisNetwork() {
    }
}
