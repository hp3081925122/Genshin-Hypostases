package org.hp.genshinhypostases.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemCooldowns;
import org.hp.genshinhypostases.curio.HypostasisCurioHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

// 雷饰品（雷光棱镜）效果：仅在服务端 ServerItemCooldowns 中将全部原版/模组标准物品冷却减少 30%，
// 随后由原版 ServerItemCooldowns.onCooldownStarted 自动将折算后时长同步给客户端 HUD，避免双端重复折算。
@Mixin(ItemCooldowns.class)
public abstract class ItemCooldownsMixin {

    @ModifyVariable(method = "addCooldown", at = @At("HEAD"), argsOnly = true, ordinal = 0)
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
