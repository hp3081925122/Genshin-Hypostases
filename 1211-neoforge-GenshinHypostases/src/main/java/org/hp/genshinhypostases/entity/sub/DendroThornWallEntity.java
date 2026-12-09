package org.hp.genshinhypostases.entity.sub;

import java.util.List;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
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
import org.hp.genshinhypostases.entity.boss.DendroHypostasisEntity;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

// 无相之草「荆棘之环」60° 单段弧形荆棘藤丛实体（6 段拼接成完整向内收缩圆环）：
// 每一段均可独立被火元素（火焰附魔、火矢、火共鸣弹、阴燃之珠、岩浆/着火等）点燃烧毁，烧光全部 6 段可提前打断中心大爆。
public final class DendroThornWallEntity extends Entity implements GeoEntity {
    public static final int SEGMENT_COUNT = 6;
    private static final int BURN_DURATION_TICKS = 8;

    private static final RawAnimation ANIM_EMERGE_IDLE =
            RawAnimation.begin()
                    .thenPlay("animation.dendro_thorn_wall.emerge")
                    .thenLoop("animation.dendro_thorn_wall.idle");
    private static final RawAnimation ANIM_BURN =
            RawAnimation.begin().thenPlayAndHold("animation.dendro_thorn_wall.burn");

    private static final EntityDataAccessor<Integer> OWNER_ID =
            SynchedEntityData.defineId(DendroThornWallEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> SEG_INDEX =
            SynchedEntityData.defineId(DendroThornWallEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> BASE_ANGLE_RAD =
            SynchedEntityData.defineId(DendroThornWallEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> RING_RADIUS =
            SynchedEntityData.defineId(DendroThornWallEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> BURNING =
            SynchedEntityData.defineId(DendroThornWallEntity.class, EntityDataSerializers.BOOLEAN);

    private final AnimatableInstanceCache animCache = GeckoLibUtil.createInstanceCache(this);
    private double contactDmgMultiplier = 0.10D;
    private int burnTicks = 0;

    public DendroThornWallEntity(EntityType<? extends DendroThornWallEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public static void spawnSegment(Level level, DendroHypostasisEntity owner, int segIndex,
                                    float angleRad, float startRadius, double contactMultiplier) {
        if (level.isClientSide) {
            return;
        }
        DendroThornWallEntity seg = new DendroThornWallEntity(ModRegistry.DENDRO_THORN_WALL.get(), level);
        double px = owner.getX() + Math.cos(angleRad) * startRadius;
        double pz = owner.getZ() + Math.sin(angleRad) * startRadius;
        double py = owner.resolveRingGroundY(px, pz);
        seg.setPos(px, py, pz);
        seg.entityData.set(OWNER_ID, owner.getId());
        seg.entityData.set(SEG_INDEX, segIndex);
        seg.entityData.set(BASE_ANGLE_RAD, angleRad);
        seg.entityData.set(RING_RADIUS, startRadius);
        seg.entityData.set(BURNING, false);
        seg.contactDmgMultiplier = contactMultiplier;
        level.addFreshEntity(seg);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(OWNER_ID, -1);
        builder.define(SEG_INDEX, 0);
        builder.define(BASE_ANGLE_RAD, 0.0F);
        builder.define(RING_RADIUS, 8.4F);
        builder.define(BURNING, false);
    }

    public int getOwnerId() {
        return this.entityData.get(OWNER_ID);
    }

    public int getSegmentIndex() {
        return this.entityData.get(SEG_INDEX);
    }

    public float getBaseAngleRad() {
        return this.entityData.get(BASE_ANGLE_RAD);
    }

    public float getRingRadius() {
        return this.entityData.get(RING_RADIUS);
    }

    public boolean isBurning() {
        return this.entityData.get(BURNING);
    }

    @Nullable
    private DendroHypostasisEntity resolveOwner() {
        Entity e = this.level().getEntity(this.entityData.get(OWNER_ID));
        return e instanceof DendroHypostasisEntity d ? d : null;
    }

    @Override
    public boolean isPickable() {
        return !this.isRemoved() && !isBurning();
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (!this.level().isClientSide && !this.isRemoved() && !isBurning()) {
            HypostasisElement el = AbstractHypostasisEntity.detectIncomingElement(this.level(), source);
            if (el == HypostasisElement.PYRO) {
                igniteAndBurn();
                return true;
            }
        }
        return false;
    }

    public void igniteAndBurn() {
        if (isBurning()) {
            return;
        }
        this.entityData.set(BURNING, true);
        this.burnTicks = 0;
        this.playSound(SoundEvents.FIRECHARGE_USE, 1.25F, 1.08F);
        HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.PYRO,
                this.position().add(0.0D, 0.95D, 0.0D), 1.65F);
        if (this.level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.FLAME, getX(), getY() + 0.85D, getZ(), 18, 1.1D, 0.55D, 1.1D, 0.05D);
            sl.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 1.0D, getZ(), 10, 0.9D, 0.5D, 0.9D, 0.03D);
        }
        DendroHypostasisEntity owner = resolveOwner();
        if (owner != null) {
            owner.onThornWallSegmentBurned(getSegmentIndex());
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide) {
            if (isBurning()) {
                for (int i = 0; i < 3; i++) {
                    double ox = (this.random.nextDouble() - 0.5D) * 2.4D;
                    double oz = (this.random.nextDouble() - 0.5D) * 2.4D;
                    this.level().addParticle(ParticleTypes.FLAME,
                            getX() + ox, getY() + 0.35D + this.random.nextDouble() * 1.1D, getZ() + oz,
                            0.0D, 0.07D, 0.0D);
                }
            }
            return;
        }

        if (isBurning()) {
            this.burnTicks++;
            if (this.burnTicks >= BURN_DURATION_TICKS) {
                this.discard();
            }
            return;
        }

        DendroHypostasisEntity owner = resolveOwner();
        if (owner == null || !owner.isAlive() || owner.getContractingRingRadius() <= 0.5F || this.tickCount > 90) {
            this.discard();
            return;
        }

        float r = owner.getContractingRingRadius();
        float ang = getBaseAngleRad();
        double nx = owner.getX() + Math.cos(ang) * r;
        double nz = owner.getZ() + Math.sin(ang) * r;
        double ny = owner.resolveRingGroundY(nx, nz);
        this.setPos(nx, ny, nz);
        this.entityData.set(RING_RADIUS, r);

        // 检测玩家火共鸣弹或自身着火：点燃当前这一段荆棘丛
        if (this.isOnFire()) {
            igniteAndBurn();
            return;
        }
        if (this.tickCount % 2 == 0) {
            double halfSpan = Math.max(1.8D, r * 0.52D);
            AABB boltBox = this.getBoundingBox().inflate(halfSpan, 1.8D, halfSpan);
            for (HypostasisFxEntity bolt : this.level().getEntitiesOfClass(HypostasisFxEntity.class, boltBox,
                    e -> e.isAlive()
                            && e.getKind() == HypostasisFxEntity.KIND_PLAYER_ELEMENT_BOLT
                            && e.getElement() == HypostasisElement.PYRO)) {
                double dx = bolt.getX() - owner.getX();
                double dz = bolt.getZ() - owner.getZ();
                double d = Math.hypot(dx, dz);
                double diff = Math.abs(Math.atan2(Math.sin(Math.atan2(dz, dx) - ang), Math.cos(Math.atan2(dz, dx) - ang)));
                if (Math.abs(d - r) <= 1.85D && diff <= 0.56D) {
                    bolt.discard();
                    igniteAndBurn();
                    return;
                }
            }
        }

        // 每 6 刻结算当前弧段（60° 扇区）的荆棘触碰草伤（被烧毁的弧段不再判定，形成真实逃生缺口）
        if (this.tickCount >= 6 && this.tickCount % 6 == 0) {
            double halfSpan = Math.max(2.0D, r * 0.58D);
            AABB hitBox = new AABB(getX() - halfSpan, getY() - 0.5D, getZ() - halfSpan,
                    getX() + halfSpan, getY() + 2.3D, getZ() + halfSpan);
            float wallDmg = owner.computeSkillDamage(this.contactDmgMultiplier);
            for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, hitBox, owner::isValidCombatTarget)) {
                double dx = v.getX() - owner.getX();
                double dz = v.getZ() - owner.getZ();
                double d = Math.hypot(dx, dz);
                double vAng = Math.atan2(dz, dx);
                double diff = Math.abs(Math.atan2(Math.sin(vAng - ang), Math.cos(vAng - ang)));
                if (Math.abs(d - r) <= 1.05D && diff <= 0.54D
                        && !HypostasisFxEntity.isProtectedByGeoShieldDome(this.level(), v)) {
                    owner.inflictElementalHypostasisDamage(v, this, wallDmg, 0.26D, dx, dz, HypostasisElement.DENDRO, false);
                }
            }
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag compound) {
        this.entityData.set(SEG_INDEX, compound.getInt("SegIndex"));
        this.entityData.set(BASE_ANGLE_RAD, compound.getFloat("BaseAngle"));
        if (compound.contains("RingRadius")) {
            this.entityData.set(RING_RADIUS, compound.getFloat("RingRadius"));
        }
        this.entityData.set(BURNING, compound.getBoolean("Burning"));
        if (compound.contains("ContactMul")) {
            this.contactDmgMultiplier = compound.getDouble("ContactMul");
        }
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag compound) {
        compound.putInt("SegIndex", getSegmentIndex());
        compound.putFloat("BaseAngle", getBaseAngleRad());
        compound.putFloat("RingRadius", getRingRadius());
        compound.putBoolean("Burning", isBurning());
        compound.putDouble("ContactMul", this.contactDmgMultiplier);
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "main", 2, state -> {
            if (isBurning()) {
                return state.setAndContinue(ANIM_BURN);
            }
            return state.setAndContinue(ANIM_EMERGE_IDLE);
        }));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.animCache;
    }
}
