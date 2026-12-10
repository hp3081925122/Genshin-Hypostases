package org.hp.genshinhypostases.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.hp.genshinhypostases.client.HomaClientHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// 护摩之杖第三人称动作注入（1.21.1 NeoForge 客户端专用）：在原版人形模型姿态计算末尾覆写水平横扫与前冲穿刺姿态。
@Mixin(HumanoidModel.class)
public abstract class HumanoidModelHomaMixin<T extends LivingEntity> {

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void genshinHypostases$applyHomaThirdPersonAnim(T entity, float limbSwing, float limbSwingAmount,
                                                            float ageInTicks, float netHeadYaw, float headPitch,
                                                            CallbackInfo ci) {
        if (entity instanceof Player player) {
            float partialTick = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
            HomaClientHandler.applyThirdPersonPose((HumanoidModel<?>) (Object) this, player, partialTick);
        }
    }
}
