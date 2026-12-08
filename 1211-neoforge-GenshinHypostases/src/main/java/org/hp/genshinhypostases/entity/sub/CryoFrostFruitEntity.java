package org.hp.genshinhypostases.entity.sub;

import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.hp.genshinhypostases.HypostasisElement;
import org.hp.genshinhypostases.entity.boss.CryoHypostasisEntity;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

// 无相之冰 BWIKI 标志性复苏机制「霜之实」：
// 玩家站在霜之实后方挥击它，即可将其像棒球/恶魂火球一样高速击飞砸回无相之冰，一击轰碎大量复苏冰护盾！
public final class CryoFrostFruitEntity extends PathfinderMob implements GeoEntity {
    private static final RawAnimation ANIM_IDLE = RawAnimation.begin().thenLoop("animation.cryo_frost_fruit.idle");
    private static final RawAnimation ANIM_LAUNCH = RawAnimation.begin().thenLoop("animation.cryo_frost_fruit.launch");

    private static final EntityDataAccessor<Integer> OWNER_ID =
            SynchedEntityData.defineId(CryoFrostFruitEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> LAUNCHED_BACK =
            SynchedEntityData.defineId(CryoFrostFruitEntity.class, EntityDataSerializers.BOOLEAN);

    private final AnimatableInstanceCache animCache = GeckoLibUtil.createInstanceCache(this);
    private Vec3 launchVel = Vec3.ZERO;
    private boolean splashTriggered = false;

    public CryoFrostFruitEntity(EntityType<? extends CryoFrostFruitEntity> type, Level level) {
        super(type, level);
        this.xpReward = 0;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 30.0D)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0D);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(OWNER_ID, -1);
        builder.define(LAUNCHED_BACK, false);
    }

    public void bindOwner(CryoHypostasisEntity owner) {
        this.entityData.set(OWNER_ID, owner.getId());
    }

    @Nullable
    public CryoHypostasisEntity resolveOwner() {
        Entity e = this.level().getEntity(this.entityData.get(OWNER_ID));
        return e instanceof CryoHypostasisEntity c ? c : null;
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide) {
            return;
        }
        CryoHypostasisEntity owner = resolveOwner();
        if (owner == null || !owner.isAlive() || !owner.isInRevivalPhase() || this.tickCount > 240) {
            this.discard();
            return;
        }

        if (this.entityData.get(LAUNCHED_BACK)) {
            this.setNoGravity(true);
            this.setPos(getX() + this.launchVel.x, getY() + this.launchVel.y, getZ() + this.launchVel.z);
            List<CryoHypostasisEntity> hitBoss = this.level().getEntitiesOfClass(CryoHypostasisEntity.class,
                    this.getBoundingBox().inflate(1.35D), b -> b == owner);
            if (!hitBoss.isEmpty()) {
                this.playSound(SoundEvents.GLASS_BREAK, 1.5F, 0.75F);
                this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 0.9F, 1.25F);
                HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.CRYO, owner.position().add(0.0D, 1.3D, 0.0D), 2.0F);
                owner.onStruckByReturnedFrostFruit();
                this.discard();
            }
        } else if (!this.splashTriggered && (this.onGround() || this.tickCount >= 12)) {
            // 还原 Wiki：霜之实抛掷落地时造成 25% ATK 寒冰溅射伤害
            this.splashTriggered = true;
            this.playSound(SoundEvents.SNOW_BREAK, 1.1F, 0.95F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.CRYO, this.position().add(0.0D, 0.35D, 0.0D), 1.15F);
            owner.dealFrostFruitLandingSplash(this.position());
        }
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (this.level().isClientSide || this.entityData.get(LAUNCHED_BACK)) {
            return false;
        }
        Entity attacker = source.getEntity();
        if (attacker instanceof LivingEntity liv) {
            Vec3 look = liv.getLookAngle();
            Vec3 flatDir = new Vec3(look.x, 0.0D, look.z);
            if (flatDir.lengthSqr() < 1.0E-4D) {
                flatDir = this.position().subtract(liv.position());
            }
            flatDir = flatDir.normalize();

            // 若玩家朝向与无相之冰方向夹角在 55° 以内，辅助微导对准无相之冰中心，保证击球手感顺滑爽快！
            CryoHypostasisEntity owner = resolveOwner();
            if (owner != null) {
                Vec3 toBoss = owner.position().add(0.0D, 1.2D, 0.0D).subtract(this.position()).normalize();
                if (flatDir.dot(new Vec3(toBoss.x, 0.0D, toBoss.z).normalize()) >= 0.45D) {
                    this.launchVel = toBoss.scale(1.15D);
                } else {
                    this.launchVel = new Vec3(flatDir.x, 0.08D, flatDir.z).scale(1.15D);
                }
            } else {
                this.launchVel = flatDir.scale(1.15D);
            }

            this.entityData.set(LAUNCHED_BACK, true);
            this.playSound(SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1.3F, 1.15F);
            this.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.2F, 1.4F);
            return true;
        }
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    public boolean isLaunchedBack() {
        return this.entityData.get(LAUNCHED_BACK);
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "main", 2,
                s -> s.setAndContinue(this.isLaunchedBack() ? ANIM_LAUNCH : ANIM_IDLE)));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.animCache;
    }
}
