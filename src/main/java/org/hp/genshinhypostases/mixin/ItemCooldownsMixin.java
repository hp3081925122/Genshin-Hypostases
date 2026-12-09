package org.hp.genshinhypostases.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemCooldowns;
import org.hp.genshinhypostases.curio.HypostasisCurioHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

// 雷饰品（雷光棱镜）效果：拦截 26.1.2 冷却组入口 addCooldown(Identifier, int)，仅在服务端 ServerItemCooldowns 中折算 30%，
// 覆盖所有原版物品、UseCooldown 组件物品与标准模组物品冷却，并由原版自动发包同步客户端 HUD。
@Mixin(ItemCooldowns.class)
public abstract class ItemCooldownsMixin {

    @ModifyVariable(
            method = "addCooldown(Lnet/minecraft/resources/Identifier;I)V",
            at = @At("HEAD"),
            argsOnly = true,
            ordinal = 0
    )
    private int genshinHypostases$reduceItemCooldown(int ticks) {
        if (ticks <= 1) {
            return ticks;
        }
        if ((Object) this instanceof ServerItemCooldownsAccessor accessor) {
            ServerPlayer player = accessor.genshinHypostases$getPlayer();
            if (HypostasisCurioHelper.hasLightningPrism(player)) {
                return Math.max(1, Math.round(ticks * 0.7F));
            }
        }
        return ticks;
    }
}
