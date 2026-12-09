package org.hp.genshinhypostases.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ServerItemCooldowns;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

// 读取服务端物品冷却器所属玩家引用，供雷饰品精准折算服务端冷却时长并同步客户端 HUD。
@Mixin(ServerItemCooldowns.class)
public interface ServerItemCooldownsAccessor {
    @Accessor("player")
    ServerPlayer genshinHypostases$getPlayer();
}
