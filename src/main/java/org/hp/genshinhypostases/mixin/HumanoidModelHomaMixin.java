package org.hp.genshinhypostases.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.entity.player.Player;
import org.hp.genshinhypostases.client.HomaClientHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// 护摩之杖第三人称动作注入（26.1.2 NeoForge 客户端专用）：在原版人形模型姿态计算末尾覆写水平横扫与前冲穿刺姿态。
@Mixin(HumanoidModel.class)
public abstract class HumanoidModelHomaMixin<T extends HumanoidRenderState> {

    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at = @At("TAIL"))
    private void genshinHypostases$applyHomaThirdPersonAnim(T renderState, CallbackInfo ci) {
        if (renderState instanceof AvatarRenderState avatarState) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level != null && mc.level.getEntity(avatarState.id) instanceof Player player) {
                float partialTick = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
                HomaClientHandler.applyThirdPersonPose((HumanoidModel<?>) (Object) this, player, partialTick);
            }
        }
    }
}
