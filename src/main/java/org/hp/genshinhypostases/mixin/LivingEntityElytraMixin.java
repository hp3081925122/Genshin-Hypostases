package org.hp.genshinhypostases.mixin;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.hp.genshinhypostases.curio.HypostasisCurioHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

// 风饰品（飓风之种）效果：在 26.1.2 travelFallFlying 滑翔位移时将实际位移速度提升 50%（保持原版滑翔物理平衡并设安全上限）。
@Mixin(LivingEntity.class)
public abstract class LivingEntityElytraMixin {
    private static final double ELYTRA_SPEED_MULTIPLIER = 1.5D;
    private static final double MAX_BOOSTED_DISPLACEMENT = 4.2D;

    @ModifyArg(
            method = "travelFallFlying",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/LivingEntity;move(Lnet/minecraft/world/entity/MoverType;Lnet/minecraft/world/phys/Vec3;)V"
            ),
            index = 1
    )
    private Vec3 genshinHypostases$boostElytraSpeed(Vec3 movement) {
        if (HypostasisCurioHelper.hasHurricaneSeed((LivingEntity) (Object) this)) {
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
