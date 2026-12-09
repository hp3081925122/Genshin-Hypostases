package org.hp.genshinhypostases.entity.sub;

import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.hp.genshinhypostases.HypostasisElement;
import org.hp.genshinhypostases.ModRegistry;
import org.hp.genshinhypostases.entity.AbstractHypostasisEntity;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

// 无相之草「荆棘地刺」独立 GeckoLib 实体：
// 完整呈现两阶段破土与爆刺骨骼动画（第 10 刻初次破土 20% ATK 草伤 -> 期间遇火焚毁 -> 第 34 刻爆生次级荆棘冠 50% ATK 草伤 -> 第 48 刻缩回消散）。
public final class DendroVineSpikeEntity extends Entity implements GeoEntity {
    public static final int WARN_TICKS = 10;
    public static final int SECOND_TICKS = 34;
    public static final int TOTAL_TICKS = 48;

    private static final RawAnimation ANIM_LIFECYCLE =
            RawAnimation.begin().thenPlayAndHold("animation.dendro_vine_spike.lifecycle");

    private static final EntityDataAccessor<Integer> OWNER_ID =
            SynchedEntityData.defineId(DendroVineSpikeEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> RADIUS =
            SynchedEntityData.defineId(DendroVineSpikeEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> VISUAL_SCALE =
            SynchedEntityData.defineId(DendroVineSpikeEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> VISUAL_YAW_DEG =
            SynchedEntityData.defineId(DendroVineSpikeEntity.class, EntityDataSerializers.FLOAT);

    private final AnimatableInstanceCache animCache = GeckoLibUtil.createInstanceCache(this);
    private double dmgMultiplier = 0.50D;

    public DendroVineSpikeEntity(EntityType<? extends DendroVineSpikeEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public static void spawn(Level level, AbstractHypostasisEntity owner, Vec3 groundPos,
                             float radius, double multiplier) {
        if (level.isClientSide) {
            return;
        }
        DendroVineSpikeEntity spike = new DendroVineSpikeEntity(ModRegistry.DENDRO_VINE_SPIKE.get(), level);
        spike.setPos(groundPos.x, groundPos.y, groundPos.z);
        spike.entityData.set(OWNER_ID, owner.getId());
        spike.entityData.set(RADIUS, radius);
        spike.entityData.set(VISUAL_SCALE, 0.96F + level.random.nextFloat() * 0.22F);
        spike.entityData.set(VISUAL_YAW_DEG, level.random.nextFloat() * 360.0F);
        spike.dmgMultiplier = multiplier;
        level.addFreshEntity(spike);
    }

    @Override
    protected void defineSynchedData() {
        this.entityData.define(OWNER_ID, -1);
        this.entityData.define(RADIUS, 2.15F);
        this.entityData.define(VISUAL_SCALE, 1.06F);
        this.entityData.define(VISUAL_YAW_DEG, 0.0F);
    }

    public float getSpikeRadius() {
        return this.entityData.get(RADIUS);
    }

    public float getVisualScale() {
        return this.entityData.get(VISUAL_SCALE);
    }

    public float getVisualYawDeg() {
        return this.entityData.get(VISUAL_YAW_DEG);
    }

    public float getAge(float partialTick) {
        return this.tickCount + partialTick;
    }

    @Nullable
    private AbstractHypostasisEntity resolveOwner() {
        Entity e = this.level().getEntity(this.entityData.get(OWNER_ID));
        return e instanceof AbstractHypostasisEntity boss ? boss : null;
    }

    @Override
    public boolean isPickable() {
        return !this.isRemoved();
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (!this.level().isClientSide && !this.isRemoved()) {
            HypostasisElement el = AbstractHypostasisEntity.detectIncomingElement(this.level(), source);
            if (el == HypostasisElement.PYRO) {
                burnAndDiscard();
                return true;
            }
        }
        return false;
    }

    private void burnAndDiscard() {
        this.playSound(SoundEvents.FIRECHARGE_USE, 1.15F, 1.16F);
        HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.PYRO, this.position().add(0.0D, 1.3D, 0.0D), 1.55F);
        this.discard();
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide) {
            return;
        }
        if (this.tickCount >= TOTAL_TICKS) {
            this.discard();
            return;
        }

        // 检测附近玩家火元素共鸣弹或自身着火，在二段爆刺前遇火立刻焚毁消除后续次级爆刺
        if (this.tickCount >= 4 && this.tickCount < SECOND_TICKS) {
            List<HypostasisFxEntity> pyroBolts = this.level().getEntitiesOfClass(HypostasisFxEntity.class,
                    this.getBoundingBox().inflate(2.2D, 3.4D, 2.2D),
                    e -> e.isAlive()
                            && e.getKind() == HypostasisFxEntity.KIND_PLAYER_ELEMENT_BOLT
                            && e.getElement() == HypostasisElement.PYRO);
            if (!pyroBolts.isEmpty() || this.isOnFire()) {
                burnAndDiscard();
                return;
            }
        }

        AbstractHypostasisEntity owner = resolveOwner();
        double r = getSpikeRadius();
        if (this.tickCount == WARN_TICKS) {
            this.playSound(SoundEvents.CHERRY_WOOD_PLACE, 1.25F, 0.85F);
            if (this.level() instanceof ServerLevel sl) {
                sl.sendParticles(HypostasisFxEntity.DENDRO_SPORE_DUST,
                        getX(), getY() + 1.2D, getZ(), 18, 0.55D, 1.2D, 0.55D, 0.08D);
            }
            if (owner != null) {
                float dmg = owner.computeSkillDamage(this.dmgMultiplier * 0.40D);
                AABB box = new AABB(getX() - r, getY() - 0.6D, getZ() - r, getX() + r, getY() + 3.6D, getZ() + r);
                for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, box, owner::isValidCombatTarget)) {
                    double dx = v.getX() - getX();
                    double dz = v.getZ() - getZ();
                    if (dx * dx + dz * dz <= r * r && !HypostasisFxEntity.isProtectedByGeoShieldDome(this.level(), v)) {
                        owner.inflictElementalHypostasisDamage(v, this, dmg, 0.24D, -dx, -dz, HypostasisElement.DENDRO, false);
                    }
                }
            }
        } else if (this.tickCount == SECOND_TICKS) {
            this.playSound(SoundEvents.WOOD_BREAK, 1.35F, 0.92F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.DENDRO, this.position().add(0.0D, 1.5D, 0.0D), 1.65F);
            if (owner != null) {
                double burstR = r + 0.85D;
                float dmg = owner.computeSkillDamage(this.dmgMultiplier);
                AABB box = new AABB(getX() - burstR, getY() - 0.6D, getZ() - burstR,
                        getX() + burstR, getY() + 3.8D, getZ() + burstR);
                for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, box, owner::isValidCombatTarget)) {
                    double dx = v.getX() - getX();
                    double dz = v.getZ() - getZ();
                    if (dx * dx + dz * dz <= burstR * burstR && !HypostasisFxEntity.isProtectedByGeoShieldDome(this.level(), v)) {
                        owner.inflictElementalHypostasisDamage(v, this, dmg, 0.36D, -dx, -dz, HypostasisElement.DENDRO, false);
                    }
                }
            }
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag compound) {
        if (compound.contains("Radius")) {
            this.entityData.set(RADIUS, compound.getFloat("Radius"));
        }
        if (compound.contains("VisualScale")) {
            this.entityData.set(VISUAL_SCALE, compound.getFloat("VisualScale"));
        }
        if (compound.contains("VisualYawDeg")) {
            this.entityData.set(VISUAL_YAW_DEG, compound.getFloat("VisualYawDeg"));
        }
        if (compound.contains("DmgMultiplier")) {
            this.dmgMultiplier = compound.getDouble("DmgMultiplier");
        }
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag compound) {
        compound.putFloat("Radius", getSpikeRadius());
        compound.putFloat("VisualScale", getVisualScale());
        compound.putFloat("VisualYawDeg", getVisualYawDeg());
        compound.putDouble("DmgMultiplier", this.dmgMultiplier);
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "main", 0, state -> state.setAndContinue(ANIM_LIFECYCLE)));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.animCache;
    }
}
