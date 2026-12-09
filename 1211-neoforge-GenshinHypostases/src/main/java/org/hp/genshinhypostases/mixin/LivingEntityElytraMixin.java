package org.hp.genshinhypostases.mixin;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.hp.genshinhypostases.curio.HypostasisCurioHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

// 风饰品（飓风之种）效果：在鞘翅滑翔位移时将实际位移速度提升 50%（不篡改内部 deltaMovement，保持原版滑翔与烟花物理平衡并设安全上限）。
@Mixin(LivingEntity.class)
public abstract class LivingEntityElytraMixin {
    private static final double ELYTRA_SPEED_MULTIPLIER = 1.5D;
    private static final double MAX_BOOSTED_DISPLACEMENT = 4.2D;

    @Shadow
    public abstract boolean isFallFlying();

    @ModifyArg(
            method = "travel",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/LivingEntity;move(Lnet/minecraft/world/entity/MoverType;Lnet/minecraft/world/phys/Vec3;)V"
            ),
            index = 1
    )
    private Vec3 genshinHypostases$boostElytraSpeed(Vec3 movement) {
        if (this.isFallFlying() && HypostasisCurioHelper.hasHurricaneSeed((LivingEntity) (Object) this)) {
            Vec3 boosted = movement.scale(ELYTRA_SPEED_MULTIPLIER);
            double lenSqr = boosted.lengthSqr();
            if (lenSqr > MAX_BOOSTED_DISPLACEMENT * MAX_BOOSTED_DISPLACEMENT) {
                boosted = boosted.scale(MAX_BOOSTED_DISPLACEMENT / Math.sqrt(lenSqr));
            }
            return boosted;
        }
        return movement;
    }
}
