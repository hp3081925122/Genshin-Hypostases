package org.hp.genshinhypostases.command;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.Set;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import org.hp.genshinhypostases.GenshinHypostases;
import org.hp.genshinhypostases.HypostasisElement;
import org.hp.genshinhypostases.worldgen.HypostasisArenaBuilder;

// 注册 /hypostasis_arena <electro|anemo|geo|cryo|pyro|hydro|dendro> 指令，支持管理员在当前坐标一键建造任一官方无相场地并唤醒首领。
@EventBusSubscriber(modid = GenshinHypostases.MOD_ID)
public final class HypostasisArenaCommand {

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("hypostasis_arena")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS));

        for (HypostasisElement el : HypostasisElement.values()) {
            root.then(Commands.literal(el.id).executes(ctx -> {
                CommandSourceStack src = ctx.getSource();
                ServerLevel level = src.getLevel();
                BlockPos center = BlockPos.containing(src.getPosition()).below();
                HypostasisArenaBuilder.buildInstantOnServer(level, center, el, true);
                if (src.getEntity() instanceof ServerPlayer sp) {
                    sp.teleportTo(level, center.getX() + 0.5D, center.getY() + 1.05D, center.getZ() + 12.5D,
                            Set.of(), 180.0F, 0.0F, true);
                }
                src.sendSuccess(() -> Component.translatable("message.genshin_hypostases.arena_built",
                        Component.translatable("arena.genshin_hypostases." + el.id)).withStyle(el.chatColor), true);
                return 1;
            }));
        }
        event.getDispatcher().register(root);
    }

    private HypostasisArenaCommand() {
    }
}
