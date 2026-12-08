package org.hp.genshinhypostases.entity.sub;

import com.mojang.logging.LogUtils;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import org.joml.Vector3f;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.hp.genshinhypostases.GenshinHypostasesConfig;
import org.hp.genshinhypostases.HypostasisElement;
import org.hp.genshinhypostases.ModRegistry;
import org.hp.genshinhypostases.entity.AbstractHypostasisEntity;
import org.hp.genshinhypostases.entity.boss.AnemoHypostasisEntity;
import org.hp.genshinhypostases.entity.sub.DendroPithEntity;
import org.jetbrains.annotations.Nullable;

// 七元素多用途世界特效、弹体、挥砍弧光与场地危险领域实体：
// 覆盖流光追踪弹幕、紧凑预警天罚柱、高速冲击气浪环、上升风场、双螺旋龙卷、六角晶格护盾罩、治疗水球、禁锢水泡、3D新月剑气弧、元素折跃残影与地面持续危险领域。
public final class HypostasisFxEntity extends Entity {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final int KIND_BURST = 0;
    public static final int KIND_HOMING_SHARD = 1;
    public static final int KIND_DELAYED_STRIKE = 2;
    public static final int KIND_EXPANDING_WAVE = 3;
    public static final int KIND_UPWARD_WIND_FIELD = 4;
    public static final int KIND_MOVING_TORNADO = 5;
    public static final int KIND_GEO_SHIELD_DOME = 6;
    public static final int KIND_HYDRO_HEAL_ORB = 7;
    public static final int KIND_HYDRO_TRAP_BUBBLE = 8;
    public static final int KIND_PLAYER_ELEMENT_BOLT = 9;
    // 编号 10 原为横扫刀光（已移除，保留编号占位防止旧存档实体类型错位）
    public static final int KIND_SLASH_ARC_DEPRECATED = 10;
    public static final int KIND_BLINK_TRAIL = 11;
    public static final int KIND_HAZARD_ZONE = 12;
    public static final int KIND_CRYO_ICE_SPIKE = 13;
    public static final int KIND_ELECTRO_CUBE_WAVE = 14;
    public static final int KIND_FALLING_SHELL_METEOR = 15;
    public static final int KIND_WIND_BLADE_WALL = 16;
    public static final int KIND_GEO_STONE_STELE = 17;
    public static final int KIND_PYRO_BUTTERFLY = 18;
    public static final int KIND_HYDRO_DOLPHIN = 19;

    // 风/岩/草专属原版 Dust 粒子（替换夜间易变暗灰的 CLOUD、橙色涂蜡星点与粉色樱花瓣）
    public static final DustParticleOptions ANEMO_WIND_DUST =
            new DustParticleOptions(new Vector3f(0.42F, 0.96F, 0.86F), 1.05F);
    public static final DustParticleOptions GEO_GOLD_DUST =
            new DustParticleOptions(new Vector3f(0.94F, 0.72F, 0.24F), 1.15F);
    public static final DustParticleOptions DENDRO_SPORE_DUST =
            new DustParticleOptions(new Vector3f(0.45F, 0.88F, 0.22F), 1.10F);
    public static final int KIND_HYDRO_WAVE_WALL = 20;
    public static final int KIND_HYDRO_RAINSTORM = 21;
    public static final int KIND_DENDRO_VINE_SPIKE = 22;
    public static final int KIND_DENDRO_THROW_CUBE = 23;

    public static final int VINE_SPIKE_WARN_TICKS = 10;
    public static final int VINE_SPIKE_SECOND_TICKS = 34;
    public static final int VINE_SPIKE_TOTAL_TICKS = 48;

    public static final int STRIKE_WARN_TICKS = 14;
    public static final int STRIKE_TOTAL_TICKS = 25;
    public static final int CRYO_SPIKE_WARN_TICKS = 12;
    public static final int CRYO_SPIKE_TOTAL_TICKS = 28;
    public static final int METEOR_FALL_TICKS = 14;
    public static final int METEOR_TOTAL_TICKS = 24;
    public static final int STELE_WARN_TICKS = 12;
    public static final int STELE_TOTAL_TICKS = 34;
    public static final int CUBE_WAVE_TOTAL_TICKS = 26;
    public static final int WAVE_TOTAL_TICKS = 22;

    private static final EntityDataAccessor<Integer> KIND =
            SynchedEntityData.defineId(HypostasisFxEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> ELEMENT_ORD =
            SynchedEntityData.defineId(HypostasisFxEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> OWNER_ID =
            SynchedEntityData.defineId(HypostasisFxEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> TARGET_ID =
            SynchedEntityData.defineId(HypostasisFxEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> PARAM =
            SynchedEntityData.defineId(HypostasisFxEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> AUX_A =
            SynchedEntityData.defineId(HypostasisFxEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> AUX_B =
            SynchedEntityData.defineId(HypostasisFxEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> AUX_C =
            SynchedEntityData.defineId(HypostasisFxEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> MAX_LIFE =
            SynchedEntityData.defineId(HypostasisFxEntity.class, EntityDataSerializers.INT);

    private final Set<Integer> hitTargets = new HashSet<>();
    private double dmgMultiplier = 1.0D;

    public HypostasisFxEntity(EntityType<? extends HypostasisFxEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(KIND, KIND_BURST);
        builder.define(ELEMENT_ORD, HypostasisElement.ELECTRO.ordinal());
        builder.define(OWNER_ID, -1);
        builder.define(TARGET_ID, -1);
        builder.define(PARAM, 1.0F);
        builder.define(AUX_A, 0.0F);
        builder.define(AUX_B, 0.0F);
        builder.define(AUX_C, 0.0F);
        builder.define(MAX_LIFE, 20);
    }

    public int getKind() {
        return this.entityData.get(KIND);
    }

    public HypostasisElement getElement() {
        return HypostasisElement.byOrdinal(this.entityData.get(ELEMENT_ORD));
    }

    public float getParam() {
        return this.entityData.get(PARAM);
    }

    public float getAuxA() {
        return this.entityData.get(AUX_A);
    }

    public float getAuxB() {
        return this.entityData.get(AUX_B);
    }

    public float getAuxC() {
        return this.entityData.get(AUX_C);
    }

    public int getMaxLife() {
        return this.entityData.get(MAX_LIFE);
    }

    public float getAge(float partialTick) {
        return this.tickCount + partialTick;
    }

    @Nullable
    public HypostasisElement getPlayerBoltElement() {
        return getKind() == KIND_PLAYER_ELEMENT_BOLT ? getElement() : null;
    }

    public static ParticleOptions particleFor(HypostasisElement el) {
        return switch (el) {
            case ELECTRO -> ParticleTypes.ELECTRIC_SPARK;
            case ANEMO -> ANEMO_WIND_DUST;
            case GEO -> GEO_GOLD_DUST;
            case CRYO -> ParticleTypes.SNOWFLAKE;
            case PYRO -> ParticleTypes.FLAME;
            case HYDRO -> ParticleTypes.SPLASH;
            case DENDRO -> DENDRO_SPORE_DUST;
        };
    }

    // ==================== 静态快捷生成工厂 ====================

    public static void spawnBurst(Level level, HypostasisElement el, Vec3 pos, float scale) {
        if (level.isClientSide) {
            return;
        }
        HypostasisFxEntity fx = new HypostasisFxEntity(ModRegistry.HYPOSTASIS_FX.get(), level);
        fx.setPos(pos.x, pos.y, pos.z);
        fx.entityData.set(KIND, KIND_BURST);
        fx.entityData.set(ELEMENT_ORD, el.ordinal());
        fx.entityData.set(PARAM, scale);
        fx.entityData.set(MAX_LIFE, 16);
        level.addFreshEntity(fx);
        if (level instanceof ServerLevel sl) {
            int cnt = Math.min(32, Math.round(10 * scale));
            sl.sendParticles(particleFor(el), pos.x, pos.y, pos.z, cnt, 0.35D * scale, 0.35D * scale, 0.35D * scale, 0.14D);
        }
    }

    // 生成元素折跃闪现流光残影与锯齿闪电轨
    public static void spawnBlinkTrail(Level level, HypostasisElement el, Vec3 from, Vec3 to) {
        if (level.isClientSide) {
            return;
        }
        HypostasisFxEntity fx = new HypostasisFxEntity(ModRegistry.HYPOSTASIS_FX.get(), level);
        fx.setPos(from.x, from.y, from.z);
        fx.entityData.set(KIND, KIND_BLINK_TRAIL);
        fx.entityData.set(ELEMENT_ORD, el.ordinal());
        fx.entityData.set(AUX_A, (float) to.x);
        fx.entityData.set(AUX_B, (float) to.y);
        fx.entityData.set(AUX_C, (float) to.z);
        fx.entityData.set(MAX_LIFE, 14);
        level.addFreshEntity(fx);
        if (level instanceof ServerLevel sl) {
            sl.sendParticles(particleFor(el), from.x, from.y, from.z, 18, 0.5D, 0.6D, 0.5D, 0.12D);
            sl.sendParticles(particleFor(el), to.x, to.y, to.z, 18, 0.5D, 0.6D, 0.5D, 0.12D);
        }
    }

    // 生成地面持续元素危险领域（火海/霜冻阵/毒藤阵/雷磁阵）
    public static void spawnHazardZone(Level level, AbstractHypostasisEntity owner, HypostasisElement el,
                                       Vec3 groundPos, float radius, int durationTicks, double tickMultiplier) {
        if (level.isClientSide) {
            return;
        }
        HypostasisFxEntity fx = new HypostasisFxEntity(ModRegistry.HYPOSTASIS_FX.get(), level);
        fx.setPos(groundPos.x, groundPos.y, groundPos.z);
        fx.entityData.set(KIND, KIND_HAZARD_ZONE);
        fx.entityData.set(ELEMENT_ORD, el.ordinal());
        fx.entityData.set(OWNER_ID, owner.getId());
        fx.entityData.set(PARAM, radius);
        fx.entityData.set(MAX_LIFE, durationTicks);
        fx.dmgMultiplier = tickMultiplier;
        level.addFreshEntity(fx);
    }

    public static void spawnProjectile(Level level, AbstractHypostasisEntity owner, HypostasisElement el,
                                       Vec3 start, Vec3 velocity, @Nullable LivingEntity homingTarget, double multiplier) {
        spawnProjectile(level, owner, el, start, velocity, homingTarget, multiplier, 1.0F);
    }

    public static void spawnProjectile(Level level, AbstractHypostasisEntity owner, HypostasisElement el,
                                       Vec3 start, Vec3 velocity, @Nullable LivingEntity homingTarget,
                                       double multiplier, float scaleAndSplash) {
        if (level.isClientSide) {
            return;
        }
        HypostasisFxEntity fx = new HypostasisFxEntity(ModRegistry.HYPOSTASIS_FX.get(), level);
        fx.setPos(start.x, start.y, start.z);
        fx.setDeltaMovement(velocity);
        fx.entityData.set(KIND, KIND_HOMING_SHARD);
        fx.entityData.set(ELEMENT_ORD, el.ordinal());
        fx.entityData.set(OWNER_ID, owner.getId());
        fx.entityData.set(TARGET_ID, homingTarget != null ? homingTarget.getId() : -1);
        fx.entityData.set(PARAM, scaleAndSplash);
        fx.entityData.set(MAX_LIFE, 60);
        fx.dmgMultiplier = multiplier;
        level.addFreshEntity(fx);
    }

    // 无相之雷专属：向外翻滚跃动的一圈 3D 雷壳小方块波浪（替代平面扩散环）
    public static void spawnElectroCubeWave(Level level, AbstractHypostasisEntity owner, Vec3 centerGround,
                                            float maxRadius, int cubeCount, double multiplier) {
        if (level.isClientSide) {
            return;
        }
        HypostasisFxEntity fx = new HypostasisFxEntity(ModRegistry.HYPOSTASIS_FX.get(), level);
        fx.setPos(centerGround.x, centerGround.y, centerGround.z);
        fx.entityData.set(KIND, KIND_ELECTRO_CUBE_WAVE);
        fx.entityData.set(ELEMENT_ORD, HypostasisElement.ELECTRO.ordinal());
        fx.entityData.set(OWNER_ID, owner.getId());
        fx.entityData.set(PARAM, maxRadius);
        fx.entityData.set(AUX_A, (float) Math.max(6, cubeCount));
        fx.entityData.set(AUX_B, level.random.nextFloat() * Mth.TWO_PI);
        fx.entityData.set(MAX_LIFE, CUBE_WAVE_TOTAL_TICKS + 4);
        fx.dmgMultiplier = multiplier;
        level.addFreshEntity(fx);
    }

    // 无相之风「风陨坠落」、无相之岩「陨石岩雨」与无相之火「熔火之柱」专属：高空旋转坠落的 3D 巨型外壳方块/熔岩柱
    public static void spawnFallingShellMeteor(Level level, AbstractHypostasisEntity owner, HypostasisElement el,
                                               Vec3 groundPos, float radius, float cubeSize,
                                               double multiplier, boolean spawnUpdraftOnImpact) {
        spawnFallingShellMeteorInternal(level, owner, el, groundPos, radius, cubeSize, multiplier,
                spawnUpdraftOnImpact ? 1.0F : 0.0F);
    }

    // 无相之火「熔火之柱」专属：高空砸落并在落点留下持续燃火地面领域
    public static void spawnFallingPyroPillar(Level level, AbstractHypostasisEntity owner, Vec3 groundPos,
                                              float radius, float cubeSize, double multiplier) {
        spawnFallingShellMeteorInternal(level, owner, HypostasisElement.PYRO, groundPos, radius, cubeSize,
                multiplier, -1.0F);
    }

    private static void spawnFallingShellMeteorInternal(Level level, AbstractHypostasisEntity owner, HypostasisElement el,
                                                        Vec3 groundPos, float radius, float cubeSize,
                                                        double multiplier, float impactEffectMode) {
        if (level.isClientSide) {
            return;
        }
        HypostasisFxEntity fx = new HypostasisFxEntity(ModRegistry.HYPOSTASIS_FX.get(), level);
        fx.setPos(groundPos.x, groundPos.y, groundPos.z);
        fx.entityData.set(KIND, KIND_FALLING_SHELL_METEOR);
        fx.entityData.set(ELEMENT_ORD, el.ordinal());
        fx.entityData.set(OWNER_ID, owner.getId());
        fx.entityData.set(PARAM, radius);
        fx.entityData.set(AUX_A, cubeSize);
        fx.entityData.set(AUX_B, level.random.nextFloat() * Mth.TWO_PI);
        fx.entityData.set(AUX_C, impactEffectMode);
        fx.entityData.set(MAX_LIFE, METEOR_TOTAL_TICKS);
        fx.dmgMultiplier = multiplier;
        level.addFreshEntity(fx);
    }

    // 无相之火「熔火三连」第三段专属：破土炸散并翩跹环绕飞舞的 3D 振翅炽焰火蝶（触碰造成 33% ATK 火伤）
    public static void spawnPyroButterfly(Level level, AbstractHypostasisEntity owner, Vec3 startPos,
                                          Vec3 horizontalVel, int lifeTicks, double multiplier) {
        if (level.isClientSide) {
            return;
        }
        Vec3 flat = new Vec3(horizontalVel.x, 0.0D, horizontalVel.z);
        float yawDeg = flat.lengthSqr() > 1.0E-5D
                ? (float) (Mth.atan2(flat.z, flat.x) * (180.0D / Math.PI)) - 90.0F
                : level.random.nextFloat() * 360.0F;
        HypostasisFxEntity fx = new HypostasisFxEntity(ModRegistry.HYPOSTASIS_FX.get(), level);
        fx.setPos(startPos.x, startPos.y, startPos.z);
        fx.setDeltaMovement(flat);
        fx.entityData.set(KIND, KIND_PYRO_BUTTERFLY);
        fx.entityData.set(ELEMENT_ORD, HypostasisElement.PYRO.ordinal());
        fx.entityData.set(OWNER_ID, owner.getId());
        fx.entityData.set(PARAM, 0.72F);
        fx.entityData.set(AUX_A, yawDeg);
        fx.entityData.set(AUX_B, level.random.nextFloat() * Mth.TWO_PI);
        fx.entityData.set(AUX_C, (float) startPos.y);
        fx.entityData.set(MAX_LIFE, lifeTicks);
        fx.dmgMultiplier = multiplier;
        level.addFreshEntity(fx);
    }

    // 无相之风「风蝶俯冲」二段专属：支持三维仰角追击空中目标的立式 3D 像素疾风气浪墙
    public static void spawnWindBladeWall(Level level, AbstractHypostasisEntity owner, Vec3 startPos, Vec3 aimDir,
                                          double speed, float width, float height, int lifeTicks, double multiplier) {
        if (level.isClientSide) {
            return;
        }
        double horizLen = Math.hypot(aimDir.x, aimDir.z);
        Vec3 flat = horizLen < 1.0E-4D
                ? new Vec3(0.0D, 0.0D, 1.0D)
                : new Vec3(aimDir.x / horizLen, 0.0D, aimDir.z / horizLen);
        double clampedY = Mth.clamp(aimDir.y, -0.42D, 0.74D);
        Vec3 dir = new Vec3(flat.x, clampedY, flat.z).normalize();
        float yawDeg = (float) (Mth.atan2(flat.z, flat.x) * (180.0D / Math.PI)) - 90.0F;
        HypostasisFxEntity fx = new HypostasisFxEntity(ModRegistry.HYPOSTASIS_FX.get(), level);
        fx.setPos(startPos.x, startPos.y, startPos.z);
        Vec3 vel = dir.scale(speed);
        fx.setDeltaMovement(vel);
        fx.entityData.set(KIND, KIND_WIND_BLADE_WALL);
        fx.entityData.set(ELEMENT_ORD, HypostasisElement.ANEMO.ordinal());
        fx.entityData.set(OWNER_ID, owner.getId());
        fx.entityData.set(PARAM, width * 0.5F);
        fx.entityData.set(AUX_A, yawDeg);
        fx.entityData.set(AUX_B, width);
        fx.entityData.set(AUX_C, height);
        fx.entityData.set(MAX_LIFE, lifeTicks);
        fx.dmgMultiplier = multiplier;
        LOGGER.debug("Spawned Anemo wind blade wall at ({}, {}, {}) vel=({}, {}, {}) size={}x{}",
                startPos.x, startPos.y, startPos.z, vel.x, vel.y, vel.z, width, height);
        level.addFreshEntity(fx);
    }

    // 无相之岩「岩印镇压」与「重锤三叉岩波」专属：从地底破土顶出的 3D 立体金纹石碑岩柱
    public static void spawnGeoStoneStele(Level level, AbstractHypostasisEntity owner, Vec3 groundPos,
                                          float radius, float heightScale, double multiplier) {
        if (level.isClientSide) {
            return;
        }
        HypostasisFxEntity fx = new HypostasisFxEntity(ModRegistry.HYPOSTASIS_FX.get(), level);
        fx.setPos(groundPos.x, groundPos.y, groundPos.z);
        fx.entityData.set(KIND, KIND_GEO_STONE_STELE);
        fx.entityData.set(ELEMENT_ORD, HypostasisElement.GEO.ordinal());
        fx.entityData.set(OWNER_ID, owner.getId());
        fx.entityData.set(PARAM, radius);
        fx.entityData.set(AUX_A, heightScale);
        fx.entityData.set(AUX_B, level.random.nextFloat() * Mth.TWO_PI);
        fx.entityData.set(MAX_LIFE, STELE_TOTAL_TICKS);
        fx.dmgMultiplier = multiplier;
        level.addFreshEntity(fx);
    }

    // 生成无相之冰专属 3D 立体晶簇冰锥破土特效（12 刻地面冰霜预警 → 第 12 刻爆刺破土造成寒冰穿刺伤害并持续伫立至第 28 刻崩碎）
    public static void spawnCryoIceSpike(Level level, AbstractHypostasisEntity owner, Vec3 groundPos,
                                         float radius, float heightScale, double multiplier) {
        if (level.isClientSide) {
            return;
        }
        HypostasisFxEntity fx = new HypostasisFxEntity(ModRegistry.HYPOSTASIS_FX.get(), level);
        fx.setPos(groundPos.x, groundPos.y, groundPos.z);
        fx.entityData.set(KIND, KIND_CRYO_ICE_SPIKE);
        fx.entityData.set(ELEMENT_ORD, HypostasisElement.CRYO.ordinal());
        fx.entityData.set(OWNER_ID, owner.getId());
        fx.entityData.set(PARAM, radius);
        fx.entityData.set(AUX_A, heightScale);
        fx.entityData.set(AUX_B, level.random.nextFloat() * Mth.TWO_PI);
        fx.entityData.set(MAX_LIFE, CRYO_SPIKE_TOTAL_TICKS);
        fx.dmgMultiplier = multiplier;
        level.addFreshEntity(fx);
    }

    public static void spawnDelayedStrike(Level level, AbstractHypostasisEntity owner, HypostasisElement el,
                                          Vec3 groundPos, float radius, double multiplier) {
        if (level.isClientSide) {
            return;
        }
        HypostasisFxEntity fx = new HypostasisFxEntity(ModRegistry.HYPOSTASIS_FX.get(), level);
        fx.setPos(groundPos.x, groundPos.y, groundPos.z);
        fx.entityData.set(KIND, KIND_DELAYED_STRIKE);
        fx.entityData.set(ELEMENT_ORD, el.ordinal());
        fx.entityData.set(OWNER_ID, owner.getId());
        fx.entityData.set(PARAM, radius);
        fx.entityData.set(MAX_LIFE, STRIKE_TOTAL_TICKS);
        fx.dmgMultiplier = multiplier;
        level.addFreshEntity(fx);
    }

    public static void spawnExpandingWave(Level level, AbstractHypostasisEntity owner, HypostasisElement el,
                                          Vec3 centerGround, float maxRadius, double multiplier) {
        spawnExpandingWave(level, owner, el, centerGround, maxRadius, multiplier, false);
    }

    public static void spawnExpandingWave(Level level, AbstractHypostasisEntity owner, HypostasisElement el,
                                          Vec3 centerGround, float maxRadius, double multiplier, boolean unjumpable) {
        if (level.isClientSide) {
            return;
        }
        HypostasisFxEntity fx = new HypostasisFxEntity(ModRegistry.HYPOSTASIS_FX.get(), level);
        fx.setPos(centerGround.x, centerGround.y, centerGround.z);
        fx.entityData.set(KIND, KIND_EXPANDING_WAVE);
        fx.entityData.set(ELEMENT_ORD, el.ordinal());
        fx.entityData.set(OWNER_ID, owner.getId());
        fx.entityData.set(PARAM, maxRadius);
        fx.entityData.set(AUX_B, unjumpable ? 1.0F : 0.0F);
        fx.entityData.set(MAX_LIFE, WAVE_TOTAL_TICKS + 4);
        fx.dmgMultiplier = multiplier;
        level.addFreshEntity(fx);
    }

    public static void spawnUpwardWindField(Level level, Vec3 groundPos, int durationTicks) {
        if (level.isClientSide) {
            return;
        }
        HypostasisFxEntity fx = new HypostasisFxEntity(ModRegistry.HYPOSTASIS_FX.get(), level);
        fx.setPos(groundPos.x, groundPos.y, groundPos.z);
        fx.entityData.set(KIND, KIND_UPWARD_WIND_FIELD);
        fx.entityData.set(ELEMENT_ORD, HypostasisElement.ANEMO.ordinal());
        fx.entityData.set(PARAM, 2.3F);
        fx.entityData.set(MAX_LIFE, durationTicks);
        level.addFreshEntity(fx);
    }

    public static void spawnMovingTornado(Level level, AbstractHypostasisEntity owner, Vec3 startGround, Vec3 driftVel, int lifeTicks) {
        spawnMovingTornado(level, owner, owner.getElement(), startGround, driftVel, lifeTicks,
                GenshinHypostasesConfig.LIGHT_SKILL_MULTIPLIER.get());
    }

    public static void spawnMovingTornado(Level level, AbstractHypostasisEntity owner, HypostasisElement element,
                                          Vec3 startGround, Vec3 driftVel, int lifeTicks, double multiplier) {
        if (level.isClientSide) {
            return;
        }
        HypostasisFxEntity fx = new HypostasisFxEntity(ModRegistry.HYPOSTASIS_FX.get(), level);
        fx.setPos(startGround.x, startGround.y, startGround.z);
        fx.setDeltaMovement(driftVel);
        fx.entityData.set(KIND, KIND_MOVING_TORNADO);
        fx.entityData.set(ELEMENT_ORD, element.ordinal());
        fx.entityData.set(OWNER_ID, owner.getId());
        fx.entityData.set(PARAM, 2.05F);
        fx.entityData.set(MAX_LIFE, lifeTicks);
        fx.dmgMultiplier = multiplier;
        level.addFreshEntity(fx);
    }

    public static void spawnGeoShieldDome(Level level, Vec3 groundPos, int durationTicks) {
        if (level.isClientSide) {
            return;
        }
        HypostasisFxEntity fx = new HypostasisFxEntity(ModRegistry.HYPOSTASIS_FX.get(), level);
        fx.setPos(groundPos.x, groundPos.y, groundPos.z);
        fx.entityData.set(KIND, KIND_GEO_SHIELD_DOME);
        fx.entityData.set(ELEMENT_ORD, HypostasisElement.GEO.ordinal());
        fx.entityData.set(PARAM, 2.95F);
        fx.entityData.set(MAX_LIFE, durationTicks);
        level.addFreshEntity(fx);
    }

    public static void spawnHydroHealOrb(Level level, AbstractHypostasisEntity bossTarget, Vec3 startPos) {
        if (level.isClientSide) {
            return;
        }
        HypostasisFxEntity fx = new HypostasisFxEntity(ModRegistry.HYPOSTASIS_FX.get(), level);
        fx.setPos(startPos.x, startPos.y, startPos.z);
        fx.entityData.set(KIND, KIND_HYDRO_HEAL_ORB);
        fx.entityData.set(ELEMENT_ORD, HypostasisElement.HYDRO.ordinal());
        fx.entityData.set(OWNER_ID, bossTarget.getId());
        fx.entityData.set(PARAM, 0.55F);
        fx.entityData.set(MAX_LIFE, 130);
        level.addFreshEntity(fx);
    }

    // 无相之水「海豚跃击」与「海豚表演」专属：沿抛物弧线破土跃出又扎入地面的 3D 立体水豚
    public static void spawnHydroDolphin(Level level, AbstractHypostasisEntity owner, Vec3 startPos, Vec3 endPos,
                                         float arcHeight, int flightTicks, float scale,
                                         double leapMultiplier, double landingSplashMultiplier) {
        if (level.isClientSide) {
            return;
        }
        int ticks = Math.max(10, flightTicks);
        double vx = (endPos.x - startPos.x) / ticks;
        double vz = (endPos.z - startPos.z) / ticks;
        double g = (8.0D * arcHeight) / (ticks * ticks);
        double vy0 = (endPos.y - startPos.y) / ticks + (4.0D * arcHeight) / ticks;
        float splashRatio = leapMultiplier > 1.0E-4D ? (float) (landingSplashMultiplier / leapMultiplier) : 0.0F;

        HypostasisFxEntity fx = new HypostasisFxEntity(ModRegistry.HYPOSTASIS_FX.get(), level);
        fx.setPos(startPos.x, startPos.y, startPos.z);
        fx.setDeltaMovement(vx, vy0, vz);
        fx.entityData.set(KIND, KIND_HYDRO_DOLPHIN);
        fx.entityData.set(ELEMENT_ORD, HypostasisElement.HYDRO.ordinal());
        fx.entityData.set(OWNER_ID, owner.getId());
        fx.entityData.set(PARAM, scale);
        fx.entityData.set(AUX_A, (float) g);
        fx.entityData.set(AUX_B, splashRatio);
        fx.entityData.set(AUX_C, level.random.nextFloat() * Mth.TWO_PI);
        fx.entityData.set(MAX_LIFE, ticks);
        fx.dmgMultiplier = leapMultiplier;
        level.addFreshEntity(fx);
    }

    // 无相之水「翻涌巨浪」专属：从场地边缘向中央推进的 3D 卷曲浪墙
    public static void spawnHydroWaveWall(Level level, AbstractHypostasisEntity owner, Vec3 startGround, Vec3 flatDir,
                                          double speed, float width, float height, int lifeTicks, double multiplier) {
        if (level.isClientSide) {
            return;
        }
        Vec3 dir = new Vec3(flatDir.x, 0.0D, flatDir.z);
        dir = dir.lengthSqr() < 1.0E-4D ? new Vec3(0.0D, 0.0D, 1.0D) : dir.normalize();
        float yawDeg = (float) (Mth.atan2(dir.z, dir.x) * (180.0D / Math.PI)) - 90.0F;
        HypostasisFxEntity fx = new HypostasisFxEntity(ModRegistry.HYPOSTASIS_FX.get(), level);
        fx.setPos(startGround.x, startGround.y, startGround.z);
        fx.setDeltaMovement(dir.scale(speed));
        fx.entityData.set(KIND, KIND_HYDRO_WAVE_WALL);
        fx.entityData.set(ELEMENT_ORD, HypostasisElement.HYDRO.ordinal());
        fx.entityData.set(OWNER_ID, owner.getId());
        fx.entityData.set(PARAM, width * 0.5F);
        fx.entityData.set(AUX_A, yawDeg);
        fx.entityData.set(AUX_B, width);
        fx.entityData.set(AUX_C, height);
        fx.entityData.set(MAX_LIFE, lifeTicks);
        fx.dmgMultiplier = multiplier;
        level.addFreshEntity(fx);
    }

    // 无相之水「暴雨漩涡」专属：高空雷云水环 + 倾盆斜落 3D 雨幕持续伤害区
    public static void spawnHydroRainstorm(Level level, AbstractHypostasisEntity owner, Vec3 groundPos,
                                           Vec3 driftVel, float radius, int durationTicks, double dotMultiplier) {
        if (level.isClientSide) {
            return;
        }
        HypostasisFxEntity fx = new HypostasisFxEntity(ModRegistry.HYPOSTASIS_FX.get(), level);
        fx.setPos(groundPos.x, groundPos.y, groundPos.z);
        fx.setDeltaMovement(driftVel.x, 0.0D, driftVel.z);
        fx.entityData.set(KIND, KIND_HYDRO_RAINSTORM);
        fx.entityData.set(ELEMENT_ORD, HypostasisElement.HYDRO.ordinal());
        fx.entityData.set(OWNER_ID, owner.getId());
        fx.entityData.set(PARAM, radius);
        fx.entityData.set(AUX_A, level.random.nextFloat() * Mth.TWO_PI);
        fx.entityData.set(MAX_LIFE, durationTicks);
        fx.dmgMultiplier = dotMultiplier;
        level.addFreshEntity(fx);
    }

    // 无相之草「荆棘地刺」专属：破土藤蔓（第 10 刻初次破土 20% → 第 34 刻次级生刺 50%；期间可被火元素提前烧毁！）
    public static void spawnDendroVineSpike(Level level, AbstractHypostasisEntity owner, Vec3 groundPos,
                                            float radius, double secondaryMultiplier) {
        if (level.isClientSide) {
            return;
        }
        HypostasisFxEntity fx = new HypostasisFxEntity(ModRegistry.HYPOSTASIS_FX.get(), level);
        fx.setPos(groundPos.x, groundPos.y, groundPos.z);
        fx.entityData.set(KIND, KIND_DENDRO_VINE_SPIKE);
        fx.entityData.set(ELEMENT_ORD, HypostasisElement.DENDRO.ordinal());
        fx.entityData.set(OWNER_ID, owner.getId());
        fx.entityData.set(PARAM, radius);
        fx.entityData.set(AUX_A, 1.15F);
        fx.entityData.set(AUX_B, level.random.nextFloat() * Mth.TWO_PI);
        fx.entityData.set(MAX_LIFE, VINE_SPIKE_TOTAL_TICKS);
        fx.dmgMultiplier = secondaryMultiplier;
        level.addFreshEntity(fx);
    }

    // 无相之草净化阶段专属：投掷单个外壳立方体（60% 草伤；砸中愈疗草芯会强制将其打回枯焦态！）
    public static void spawnDendroThrowCube(Level level, AbstractHypostasisEntity owner, Vec3 startPos,
                                            Vec3 vel, double multiplier) {
        if (level.isClientSide) {
            return;
        }
        HypostasisFxEntity fx = new HypostasisFxEntity(ModRegistry.HYPOSTASIS_FX.get(), level);
        fx.setPos(startPos.x, startPos.y, startPos.z);
        fx.setDeltaMovement(vel);
        fx.entityData.set(KIND, KIND_DENDRO_THROW_CUBE);
        fx.entityData.set(ELEMENT_ORD, HypostasisElement.DENDRO.ordinal());
        fx.entityData.set(OWNER_ID, owner.getId());
        fx.entityData.set(PARAM, 0.56F);
        fx.entityData.set(AUX_A, level.random.nextFloat() * Mth.TWO_PI);
        fx.entityData.set(MAX_LIFE, 65);
        fx.dmgMultiplier = multiplier;
        level.addFreshEntity(fx);
    }

    public static void spawnHydroTrapBubble(Level level, AbstractHypostasisEntity owner, Vec3 groundPos, int lifeTicks) {
        spawnHydroTrapBubble(level, owner, groundPos, lifeTicks, GenshinHypostasesConfig.LIGHT_SKILL_MULTIPLIER.get());
    }

    public static void spawnHydroTrapBubble(Level level, AbstractHypostasisEntity owner, Vec3 groundPos,
                                            int lifeTicks, double multiplier) {
        if (level.isClientSide) {
            return;
        }
        HypostasisFxEntity fx = new HypostasisFxEntity(ModRegistry.HYPOSTASIS_FX.get(), level);
        fx.setPos(groundPos.x, groundPos.y, groundPos.z);
        fx.entityData.set(KIND, KIND_HYDRO_TRAP_BUBBLE);
        fx.entityData.set(ELEMENT_ORD, HypostasisElement.HYDRO.ordinal());
        fx.entityData.set(OWNER_ID, owner.getId());
        fx.entityData.set(PARAM, 1.25F);
        fx.entityData.set(MAX_LIFE, lifeTicks);
        fx.dmgMultiplier = multiplier;
        level.addFreshEntity(fx);
    }

    public static void spawnPlayerElementalBolt(Level level, Player shooter, HypostasisElement el, Vec3 start, Vec3 vel) {
        if (level.isClientSide) {
            return;
        }
        HypostasisFxEntity fx = new HypostasisFxEntity(ModRegistry.HYPOSTASIS_FX.get(), level);
        fx.setPos(start.x, start.y, start.z);
        fx.setDeltaMovement(vel);
        fx.entityData.set(KIND, KIND_PLAYER_ELEMENT_BOLT);
        fx.entityData.set(ELEMENT_ORD, el.ordinal());
        fx.entityData.set(OWNER_ID, shooter.getId());
        fx.entityData.set(MAX_LIFE, 40);
        level.addFreshEntity(fx);
    }

    public static boolean isProtectedByGeoShieldDome(Level level, Entity entity) {
        AABB search = entity.getBoundingBox().inflate(4.0D);
        for (HypostasisFxEntity fx : level.getEntitiesOfClass(HypostasisFxEntity.class, search,
                e -> e.isAlive() && e.getKind() == KIND_GEO_SHIELD_DOME)) {
            if (entity.position().distanceToSqr(fx.position()) <= (fx.getParam() + 0.40D) * (fx.getParam() + 0.40D)) {
                return true;
            }
        }
        return false;
    }

    @Nullable
    private AbstractHypostasisEntity resolveBossOwner() {
        int id = this.entityData.get(OWNER_ID);
        if (id < 0) {
            return null;
        }
        Entity e = this.level().getEntity(id);
        return e instanceof AbstractHypostasisEntity boss ? boss : null;
    }

    @Override
    public void tick() {
        super.tick();
        switch (getKind()) {
            case KIND_HOMING_SHARD -> tickHomingShard();
            case KIND_DELAYED_STRIKE -> tickDelayedStrike();
            case KIND_EXPANDING_WAVE -> tickExpandingWave();
            case KIND_UPWARD_WIND_FIELD -> tickUpwardWindField();
            case KIND_MOVING_TORNADO -> tickMovingTornado();
            case KIND_HYDRO_HEAL_ORB -> tickHydroHealOrb();
            case KIND_HYDRO_TRAP_BUBBLE -> tickHydroTrapBubble();
            case KIND_PLAYER_ELEMENT_BOLT -> tickPlayerElementBolt();
            case KIND_HAZARD_ZONE -> tickHazardZone();
            case KIND_CRYO_ICE_SPIKE -> tickCryoIceSpike();
            case KIND_ELECTRO_CUBE_WAVE -> tickElectroCubeWave();
            case KIND_FALLING_SHELL_METEOR -> tickFallingShellMeteor();
            case KIND_WIND_BLADE_WALL -> tickWindBladeWall();
            case KIND_GEO_STONE_STELE -> tickGeoStoneStele();
            case KIND_PYRO_BUTTERFLY -> tickPyroButterfly();
            case KIND_HYDRO_DOLPHIN -> tickHydroDolphin();
            case KIND_HYDRO_WAVE_WALL -> tickHydroWaveWall();
            case KIND_HYDRO_RAINSTORM -> tickHydroRainstorm();
            case KIND_DENDRO_VINE_SPIKE -> tickDendroVineSpike();
            case KIND_DENDRO_THROW_CUBE -> tickDendroThrowCube();
            default -> {
            }
        }
        if (!this.level().isClientSide && this.tickCount >= getMaxLife()) {
            if (getKind() == KIND_MOVING_TORNADO) {
                AbstractHypostasisEntity owner = resolveBossOwner();
                if (owner instanceof AnemoHypostasisEntity && owner.isAlive() && !owner.isInRevivalPhase()) {
                    ElementalConstructEntity.spawnAnemoWindOrb(this.level(), owner,
                            this.position().add(0.0D, 3.8D, 0.0D), 280, getElement());
                    spawnUpwardWindField(this.level(), this.position(), 240);
                }
            }
            this.discard();
        }
    }

    private void tickHomingShard() {
        Vec3 cur = this.position();
        Vec3 vel = this.getDeltaMovement();
        if (!this.level().isClientSide) {
            int tid = this.entityData.get(TARGET_ID);
            if (tid >= 0 && this.tickCount < 28) {
                Entity te = this.level().getEntity(tid);
                if (te instanceof LivingEntity target && target.isAlive()) {
                    Vec3 aim = target.getEyePosition().subtract(cur).normalize().scale(vel.length());
                    vel = vel.scale(0.87D).add(aim.scale(0.13D));
                    this.setDeltaMovement(vel);
                }
            }
            if (this.level() instanceof ServerLevel sl && this.tickCount % 2 == 0) {
                sl.sendParticles(particleFor(getElement()), cur.x, cur.y, cur.z, 2, 0.08D, 0.08D, 0.08D, 0.01D);
            }

            Vec3 next = cur.add(vel);
            List<BasaltPillarEntity> blockingPillars = this.level().getEntitiesOfClass(BasaltPillarEntity.class,
                    this.getBoundingBox().expandTowards(vel).inflate(0.28D), Entity::isAlive);
            if (!blockingPillars.isEmpty()) {
                this.playSound(SoundEvents.STONE_HIT, 0.85F, 1.1F);
                if (getElement() == HypostasisElement.GEO) {
                    blockingPillars.getFirst().applyPelletChipDamage(0.04F);
                }
                spawnBurst(this.level(), getElement(), cur, 0.65F);
                this.discard();
                return;
            }

            AbstractHypostasisEntity owner = resolveBossOwner();
            HitResult hit = this.level().clip(new ClipContext(cur, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
            if (hit.getType() != HitResult.Type.MISS) {
                Vec3 hp = hit.getLocation();
                this.playSound(SoundEvents.AMETHYST_CLUSTER_BREAK, 0.85F, 1.25F);
                float splashScale = Math.max(0.7F, getParam());
                spawnBurst(this.level(), getElement(), hp, 0.65F * splashScale);
                if (owner != null && splashScale >= 1.15F) {
                    owner.dealAreaSkillDamage(hp, 1.9D * splashScale, this.dmgMultiplier * 0.85D, 0.25D);
                }
                if (owner != null && getElement() == HypostasisElement.DENDRO && splashScale >= 1.10F) {
                    // 无相之草「泥淖飞球」落地残留持续腐蚀草渍（5% ATK / 0.5s）
                    spawnHazardZone(this.level(), owner, HypostasisElement.DENDRO, hp, 2.35F, 75,
                            0.05D * GenshinHypostasesConfig.DENDRO_WIKI_DAMAGE_SCALE.get());
                }
                this.discard();
                return;
            }

            if (owner != null) {
                List<LivingEntity> victims = this.level().getEntitiesOfClass(LivingEntity.class,
                        this.getBoundingBox().expandTowards(vel).inflate(0.45D), owner::isValidCombatTarget);
                if (!victims.isEmpty()) {
                    LivingEntity v = victims.getFirst();
                    float dmg = owner.computeSkillDamage(this.dmgMultiplier);
                    owner.inflictHypostasisDamage(v, this, dmg, 0.26D, -vel.x, -vel.z);
                    if (getParam() >= 1.15F) {
                        owner.dealAreaSkillDamage(v.position(), 1.8D * getParam(), this.dmgMultiplier * 0.55D, 0.22D);
                    }
                    if (getElement() == HypostasisElement.DENDRO && getParam() >= 1.10F) {
                        spawnHazardZone(this.level(), owner, HypostasisElement.DENDRO, v.position(), 2.35F, 75,
                                0.05D * GenshinHypostasesConfig.DENDRO_WIKI_DAMAGE_SCALE.get());
                    }
                    spawnBurst(this.level(), getElement(), v.position().add(0.0D, v.getBbHeight() * 0.5D, 0.0D), 0.85F * Math.max(1.0F, getParam()));
                    this.discard();
                    return;
                }
            }
        }
        this.setPos(cur.x + vel.x, cur.y + vel.y, cur.z + vel.z);
    }

    private void tickElectroCubeWave() {
        if (this.level().isClientSide || this.tickCount > CUBE_WAVE_TOTAL_TICKS) {
            return;
        }
        AbstractHypostasisEntity owner = resolveBossOwner();
        if (owner == null) {
            return;
        }
        float p = Mth.clamp(this.tickCount / (float) CUBE_WAVE_TOTAL_TICKS, 0.0F, 1.0F);
        double curR = Mth.lerp(p, 1.4D, getParam());
        double band = 1.10D;
        AABB search = new AABB(getX() - curR - band, getY() - 0.8D, getZ() - curR - band,
                getX() + curR + band, getY() + 1.85D, getZ() + curR + band);
        float dmg = owner.computeSkillDamage(this.dmgMultiplier);
        for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, search, owner::isValidCombatTarget)) {
            if (this.hitTargets.contains(v.getId()) || isProtectedByGeoShieldDome(this.level(), v)) {
                continue;
            }
            double dx = v.getX() - getX();
            double dz = v.getZ() - getZ();
            double dist = Math.sqrt(dx * dx + dz * dz);
            if (dist >= curR - band && dist <= curR + band && v.getY() <= getY() + 1.65D) {
                this.hitTargets.add(v.getId());
                owner.inflictElementalHypostasisDamage(v, this, dmg, 0.36D, -dx, -dz, HypostasisElement.ELECTRO, false);
            }
        }
    }

    private void tickFallingShellMeteor() {
        if (this.level().isClientSide) {
            return;
        }
        if (this.tickCount == METEOR_FALL_TICKS) {
            AbstractHypostasisEntity owner = resolveBossOwner();
            HypostasisElement el = getElement();
            double r = getParam();
            if (el == HypostasisElement.ANEMO) {
                this.playSound(SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), 1.4F, 0.82F);
                this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 0.9F, 1.15F);
            } else if (el == HypostasisElement.PYRO) {
                this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 1.25F, 0.92F);
                this.playSound(SoundEvents.FIRECHARGE_USE, 1.30F, 0.86F);
            } else {
                this.playSound(SoundEvents.ANVIL_LAND, 1.25F, 0.72F);
                this.playSound(SoundEvents.DEEPSLATE_BREAK, 1.35F, 0.78F);
            }
            if (this.level() instanceof ServerLevel sl) {
                sl.sendParticles(particleFor(el), getX(), getY() + 0.6D, getZ(), 32, r * 0.55D, 0.85D, r * 0.55D, 0.16D);
                sl.sendParticles(ParticleTypes.EXPLOSION, getX(), getY() + 0.5D, getZ(), 2, 0.4D, 0.3D, 0.4D, 0.02D);
            }
            if (owner != null) {
                float dmg = owner.computeSkillDamage(this.dmgMultiplier);
                AABB box = new AABB(getX() - r, getY() - 1.0D, getZ() - r, getX() + r, getY() + 3.8D, getZ() + r);
                for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, box, owner::isValidCombatTarget)) {
                    double dx = v.getX() - getX();
                    double dz = v.getZ() - getZ();
                    if (dx * dx + dz * dz <= r * r && !isProtectedByGeoShieldDome(this.level(), v)) {
                        owner.inflictElementalHypostasisDamage(v, this, dmg, 0.42D, -dx, -dz, el, false);
                    }
                }
            }
            if (getAuxC() > 0.5F) {
                spawnUpwardWindField(this.level(), this.position(), 200);
            } else if (getAuxC() < -0.5F && owner != null) {
                // 熔火之柱落点残留灼烧火海领域
                spawnHazardZone(this.level(), owner, HypostasisElement.PYRO, this.position(),
                        Math.max(2.6F, (float) r * 0.88F), 85, this.dmgMultiplier * 0.25D);
            }
        }
    }

    // 炽焰火蝶翩跹飘飞与触碰燃爆判定
    private void tickPyroButterfly() {
        Vec3 cur = this.position();
        Vec3 vel = this.getDeltaMovement();
        float phase = getAuxB();
        float baseY = getAuxC();
        // 振翅水平轻度螺旋偏航与上下起伏飘舞
        double turnRad = Math.sin(this.tickCount * 0.16D + phase) * 0.055D;
        double ct = Math.cos(turnRad);
        double st = Math.sin(turnRad);
        double vx = (vel.x * ct - vel.z * st) * 0.985D;
        double vz = (vel.x * st + vel.z * ct) * 0.985D;
        this.setDeltaMovement(vx, 0.0D, vz);
        double nextY = baseY + 0.90D + Math.sin(this.tickCount * 0.32D + phase) * 0.48D;
        if (!this.level().isClientSide) {
            if (vx * vx + vz * vz > 1.0E-5D) {
                float yaw = (float) (Mth.atan2(vz, vx) * (180.0D / Math.PI)) - 90.0F;
                this.entityData.set(AUX_A, yaw);
            }
            if (this.level() instanceof ServerLevel sl && this.tickCount % 3 == 0) {
                sl.sendParticles(ParticleTypes.FLAME, cur.x, cur.y, cur.z, 2, 0.16D, 0.12D, 0.16D, 0.015D);
            }
            AbstractHypostasisEntity owner = resolveBossOwner();
            if (owner != null && this.tickCount >= 4) {
                List<LivingEntity> victims = this.level().getEntitiesOfClass(LivingEntity.class,
                        this.getBoundingBox().inflate(0.92D), owner::isValidCombatTarget);
                if (!victims.isEmpty()) {
                    LivingEntity v = victims.getFirst();
                    float dmg = owner.computeSkillDamage(this.dmgMultiplier);
                    owner.inflictElementalHypostasisDamage(v, this, dmg, 0.22D, -vx, -vz, HypostasisElement.PYRO, false);
                    this.playSound(SoundEvents.FIRECHARGE_USE, 0.85F, 1.35F);
                    spawnBurst(this.level(), HypostasisElement.PYRO, cur, 0.72F);
                    this.discard();
                    return;
                }
            }
        }
        this.setPos(cur.x + vx, nextY, cur.z + vz);
    }

    private void tickWindBladeWall() {
        Vec3 cur = this.position();
        Vec3 vel = this.getDeltaMovement();
        if (!this.level().isClientSide) {
            AbstractHypostasisEntity owner = resolveBossOwner();
            float h = Math.max(2.5F, getAuxC());
            if (this.level() instanceof ServerLevel sl && this.tickCount % 2 == 0) {
                sl.sendParticles(ANEMO_WIND_DUST, cur.x, cur.y + h * 0.45D, cur.z, 8, 1.3D, h * 0.30D, 1.3D, 0.06D);
            }
            if (owner != null) {
                float halfW = Math.max(1.5F, getParam());
                Vec3 horizVel = new Vec3(vel.x, 0.0D, vel.z);
                Vec3 dir = horizVel.lengthSqr() > 1.0E-4D ? horizVel.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
                Vec3 right = new Vec3(-dir.z, 0.0D, dir.x);
                double minY = Math.min(cur.y, cur.y + vel.y) - 0.8D;
                double maxY = Math.max(cur.y, cur.y + vel.y) + h + 0.6D;
                AABB search = new AABB(cur.x - halfW - 1.4D, minY, cur.z - halfW - 1.4D,
                        cur.x + halfW + 1.4D, maxY, cur.z + halfW + 1.4D);
                float dmg = owner.computeSkillDamage(this.dmgMultiplier);
                for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, search, owner::isValidCombatTarget)) {
                    if (this.hitTargets.contains(v.getId())) {
                        continue;
                    }
                    Vec3 rel = v.position().subtract(cur);
                    double fwd = Math.abs(rel.x * dir.x + rel.z * dir.z);
                    double lat = Math.abs(rel.x * right.x + rel.z * right.z);
                    AABB vb = v.getBoundingBox();
                    if (fwd <= 1.45D && lat <= halfW + 0.55D && vb.maxY >= minY && vb.minY <= maxY) {
                        this.hitTargets.add(v.getId());
                        LOGGER.debug("Anemo wind blade wall hit {} at y={} (wallY={}..{})",
                                v.getScoreboardName(), v.getY(), minY, maxY);
                        owner.inflictElementalHypostasisDamage(v, this, dmg, 0.44D, -dir.x, -dir.z, HypostasisElement.ANEMO, false);
                    }
                }
            }
        }
        this.setPos(cur.x + vel.x, cur.y + vel.y, cur.z + vel.z);
    }
    private void tickGeoStoneStele() {
        if (this.level().isClientSide) {
            return;
        }
        if (this.tickCount == STELE_WARN_TICKS) {
            AbstractHypostasisEntity owner = resolveBossOwner();
            double r = getParam();
            this.playSound(SoundEvents.DEEPSLATE_BREAK, 1.3F, 0.72F);
            this.playSound(SoundEvents.ANVIL_LAND, 0.95F, 0.85F);
            if (this.level() instanceof ServerLevel sl) {
                sl.sendParticles(GEO_GOLD_DUST, getX(), getY() + 1.2D, getZ(), 24, r * 0.45D, 1.3D, r * 0.45D, 0.14D);
                sl.sendParticles(ParticleTypes.CLOUD, getX(), getY() + 0.4D, getZ(), 10, r * 0.5D, 0.35D, r * 0.5D, 0.06D);
            }
            if (owner != null) {
                float dmg = owner.computeSkillDamage(this.dmgMultiplier);
                AABB box = new AABB(getX() - r, getY() - 0.8D, getZ() - r, getX() + r, getY() + 4.2D, getZ() + r);
                for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, box, owner::isValidCombatTarget)) {
                    double dx = v.getX() - getX();
                    double dz = v.getZ() - getZ();
                    if (dx * dx + dz * dz <= r * r && !isProtectedByGeoShieldDome(this.level(), v)) {
                        if (owner.inflictElementalHypostasisDamage(v, this, dmg, 0.36D, -dx, -dz, HypostasisElement.GEO, false)) {
                            v.setDeltaMovement(v.getDeltaMovement().x, Math.max(v.getDeltaMovement().y, 0.38D), v.getDeltaMovement().z);
                            v.hurtMarked = true;
                        }
                    }
                }
            }
        }
    }

    private void tickCryoIceSpike() {
        if (this.level().isClientSide) {
            return;
        }
        if (this.tickCount == CRYO_SPIKE_WARN_TICKS) {
            AbstractHypostasisEntity owner = resolveBossOwner();
            double r = getParam();
            this.playSound(SoundEvents.GLASS_BREAK, 1.05F, 1.15F);
            this.playSound(SoundEvents.AMETHYST_CLUSTER_BREAK, 0.9F, 1.35F);
            if (this.level() instanceof ServerLevel sl) {
                sl.sendParticles(ParticleTypes.SNOWFLAKE, getX(), getY() + 1.1D, getZ(), 22, r * 0.45D, 1.2D, r * 0.45D, 0.12D);
            }
            if (owner != null) {
                float dmg = owner.computeSkillDamage(this.dmgMultiplier);
                AABB box = new AABB(getX() - r, getY() - 0.8D, getZ() - r, getX() + r, getY() + 3.6D, getZ() + r);
                for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, box, owner::isValidCombatTarget)) {
                    double dx = v.getX() - getX();
                    double dz = v.getZ() - getZ();
                    if (dx * dx + dz * dz <= r * r && !isProtectedByGeoShieldDome(this.level(), v)) {
                        owner.inflictElementalHypostasisDamage(v, this, dmg, 0.28D, -dx, -dz, HypostasisElement.CRYO, false);
                    }
                }
            }
        }
    }

    private void tickDelayedStrike() {
        if (!this.level().isClientSide && this.tickCount == STRIKE_WARN_TICKS) {
            AbstractHypostasisEntity owner = resolveBossOwner();
            double r = getParam();
            this.playSound(getElement() == HypostasisElement.HYDRO ? SoundEvents.PLAYER_SPLASH_HIGH_SPEED
                    : (getElement() == HypostasisElement.CRYO ? SoundEvents.GLASS_BREAK : SoundEvents.LIGHTNING_BOLT_IMPACT), 0.95F, 1.25F);
            if (this.level() instanceof ServerLevel sl) {
                sl.sendParticles(particleFor(getElement()), getX(), getY() + 0.5D, getZ(), 26, r * 0.45D, 1.4D, r * 0.45D, 0.16D);
            }
            if (owner != null) {
                float dmg = owner.computeSkillDamage(this.dmgMultiplier);
                AABB box = new AABB(getX() - r, getY() - 1.0D, getZ() - r, getX() + r, getY() + 4.0D, getZ() + r);
                for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, box, owner::isValidCombatTarget)) {
                    double dx = v.getX() - getX();
                    double dz = v.getZ() - getZ();
                    if (dx * dx + dz * dz <= r * r && !isProtectedByGeoShieldDome(this.level(), v)) {
                        owner.inflictHypostasisDamage(v, this, dmg, 0.32D, -dx, -dz);
                    }
                }
            }
        }
    }

    private void tickExpandingWave() {
        if (this.level().isClientSide || this.tickCount > WAVE_TOTAL_TICKS) {
            return;
        }
        AbstractHypostasisEntity owner = resolveBossOwner();
        if (owner == null) {
            return;
        }
        float p = Mth.clamp(this.tickCount / (float) WAVE_TOTAL_TICKS, 0.0F, 1.0F);
        double curR = Mth.lerp(p, 1.2D, getParam());
        boolean unjumpable = getAuxB() > 0.5F;
        // 常规贴地震荡波压低至 0.72 格高、0.75 格半宽，原版普通跳跃可留出约 7 刻稳定跳躲窗口；全屏机制波保持高判定
        double band = unjumpable ? 0.95D : 0.75D;
        double maxHitHeight = unjumpable ? 2.60D : 0.72D;
        AABB search = new AABB(getX() - curR - band, getY() - 0.9D, getZ() - curR - band,
                getX() + curR + band, getY() + maxHitHeight + 0.15D, getZ() + curR + band);
        float dmg = owner.computeSkillDamage(this.dmgMultiplier);
        for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, search, owner::isValidCombatTarget)) {
            if (this.hitTargets.contains(v.getId()) || isProtectedByGeoShieldDome(this.level(), v)) {
                continue;
            }
            double dx = v.getX() - getX();
            double dz = v.getZ() - getZ();
            double dist = Math.sqrt(dx * dx + dz * dz);
            if (dist >= curR - band && dist <= curR + band && v.getY() <= getY() + maxHitHeight) {
                this.hitTargets.add(v.getId());
                LOGGER.debug("Expanding wave ({}, unjumpable={}) hit {} at dy={}",
                        getElement().id, unjumpable, v.getScoreboardName(), v.getY() - getY());
                owner.inflictElementalHypostasisDamage(v, this, dmg, 0.38D, -dx, -dz, getElement(), false);
            }
        }
    }

    private void tickUpwardWindField() {
        double r = getParam();
        AABB col = new AABB(getX() - r, getY() - 0.5D, getZ() - r, getX() + r, getY() + 7.5D, getZ() + r);
        for (Player player : this.level().getEntitiesOfClass(Player.class, col, Entity::isAlive)) {
            if (player.isSpectator()) {
                continue;
            }
            Vec3 dv = player.getDeltaMovement();
            if (player.getY() < getY() + 5.8D) {
                player.setDeltaMovement(dv.x, Math.max(dv.y, 0.44D), dv.z);
                player.hurtMarked = true;
            }
            if (!this.level().isClientSide) {
                player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 50, 0, true, false));
            }
        }
    }

    private void tickMovingTornado() {
        Vec3 vel = this.getDeltaMovement();
        if (!this.level().isClientSide) {
            AbstractHypostasisEntity owner = resolveBossOwner();
            if (owner instanceof AnemoHypostasisEntity) {
                // 无相之风龙卷呈游走盘旋轨迹，并检测火/水/雷/冰元素转化染色
                if (this.tickCount % 14 == 0) {
                    double turn = (this.random.nextDouble() - 0.5D) * 0.85D;
                    double c = Math.cos(turn);
                    double s = Math.sin(turn);
                    vel = new Vec3(vel.x * c - vel.z * s, 0.0D, vel.x * s + vel.z * c);
                    double spd = Mth.clamp(vel.length(), 0.14D, 0.22D);
                    if (vel.lengthSqr() > 1.0E-5D) {
                        vel = vel.normalize().scale(spd);
                    }
                    Vec3 toBoss = new Vec3(owner.getX() - getX(), 0.0D, owner.getZ() - getZ());
                    if (toBoss.lengthSqr() > 17.5D * 17.5D) {
                        vel = toBoss.normalize().scale(0.18D);
                    }
                    this.setDeltaMovement(vel);
                }
                if (getElement() == HypostasisElement.ANEMO && this.tickCount % 4 == 0) {
                    tryAbsorbTornadoElement();
                }
            } else if (owner != null && owner.getTarget() != null && owner.getTarget().isAlive()) {
                Vec3 toT = new Vec3(owner.getTarget().getX() - getX(), 0.0D, owner.getTarget().getZ() - getZ());
                if (toT.lengthSqr() > 0.25D) {
                    double spd = Math.max(0.17D, vel.length());
                    vel = vel.scale(0.90D).add(toT.normalize().scale(spd * 0.10D));
                    this.setDeltaMovement(vel);
                }
            }
            if (this.level() instanceof ServerLevel sl && this.tickCount % 3 == 0) {
                sl.sendParticles(particleFor(getElement()), getX(), getY() + 1.8D, getZ(), 5, 0.8D, 1.5D, 0.8D, 0.08D);
            }
            if (this.tickCount % 7 == 0 && owner != null) {
                double r = getParam();
                AABB box = new AABB(getX() - r, getY() - 0.5D, getZ() - r, getX() + r, getY() + 4.8D, getZ() + r);
                float dmg = owner.computeSkillDamage(this.dmgMultiplier);
                for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, box, owner::isValidCombatTarget)) {
                    if (owner.inflictElementalHypostasisDamage(v, this, dmg, 0.20D,
                            getX() - v.getX(), getZ() - v.getZ(), getElement(), false)) {
                        v.setDeltaMovement(v.getDeltaMovement().x, 0.40D, v.getDeltaMovement().z);
                        v.hurtMarked = true;
                    }
                }
            }
        }
        this.setPos(getX() + vel.x, getY(), getZ() + vel.z);
    }

    // 还原无相之风龙卷元素转化优先级（火 > 水 > 雷 > 冰）：接触玩家共鸣弹、场地火/水/雷/冰方块或附着目标后染色。
    private void tryAbsorbTornadoElement() {
        HypostasisElement absorbed = null;
        AABB boltBox = this.getBoundingBox().inflate(2.5D, 3.0D, 2.5D);
        for (HypostasisFxEntity fx : this.level().getEntitiesOfClass(HypostasisFxEntity.class, boltBox,
                e -> e.isAlive() && e.getKind() == KIND_PLAYER_ELEMENT_BOLT)) {
            HypostasisElement el = fx.getElement();
            if (el == HypostasisElement.PYRO || el == HypostasisElement.HYDRO
                    || el == HypostasisElement.ELECTRO || el == HypostasisElement.CRYO) {
                absorbed = pickHigherAbsorptionPriority(absorbed, el);
            }
        }
        if (absorbed == null) {
            BlockPos center = this.blockPosition();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        BlockState st = this.level().getBlockState(center.offset(dx, dy, dz));
                        if (st.is(Blocks.FIRE) || st.is(Blocks.SOUL_FIRE) || st.is(Blocks.LAVA)
                                || st.is(Blocks.CAMPFIRE) || st.is(Blocks.SOUL_CAMPFIRE) || st.is(Blocks.MAGMA_BLOCK)) {
                            absorbed = pickHigherAbsorptionPriority(absorbed, HypostasisElement.PYRO);
                        } else if (st.is(Blocks.WATER)) {
                            absorbed = pickHigherAbsorptionPriority(absorbed, HypostasisElement.HYDRO);
                        } else if (st.is(Blocks.LIGHTNING_ROD)) {
                            absorbed = pickHigherAbsorptionPriority(absorbed, HypostasisElement.ELECTRO);
                        } else if (st.is(Blocks.ICE) || st.is(Blocks.PACKED_ICE) || st.is(Blocks.BLUE_ICE)
                                || st.is(Blocks.POWDER_SNOW) || st.is(Blocks.SNOW_BLOCK)) {
                            absorbed = pickHigherAbsorptionPriority(absorbed, HypostasisElement.CRYO);
                        }
                    }
                }
            }
        }
        if (absorbed == null) {
            AABB entBox = this.getBoundingBox().inflate(2.2D, 3.0D, 2.2D);
            for (LivingEntity le : this.level().getEntitiesOfClass(LivingEntity.class, entBox, LivingEntity::isAlive)) {
                if (le.isOnFire()) {
                    absorbed = pickHigherAbsorptionPriority(absorbed, HypostasisElement.PYRO);
                } else if (le.isInWaterOrRain()) {
                    absorbed = pickHigherAbsorptionPriority(absorbed, HypostasisElement.HYDRO);
                } else if (le.getTicksFrozen() > 20) {
                    absorbed = pickHigherAbsorptionPriority(absorbed, HypostasisElement.CRYO);
                }
            }
        }
        if (absorbed != null) {
            this.entityData.set(ELEMENT_ORD, absorbed.ordinal());
            this.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.1F, 1.35F);
            spawnBurst(this.level(), absorbed, this.position().add(0.0D, 1.8D, 0.0D), 1.35F);
        }
    }

    private static HypostasisElement pickHigherAbsorptionPriority(@Nullable HypostasisElement cur, HypostasisElement candidate) {
        if (cur == null) {
            return candidate;
        }
        return absorptionRank(candidate) < absorptionRank(cur) ? candidate : cur;
    }

    private static int absorptionRank(HypostasisElement el) {
        return switch (el) {
            case PYRO -> 0;
            case HYDRO -> 1;
            case ELECTRO -> 2;
            case CRYO -> 3;
            default -> 9;
        };
    }

    private void tickHazardZone() {
        if (this.level().isClientSide) {
            return;
        }
        double r = getParam();
        if (this.level() instanceof ServerLevel sl && this.tickCount % 4 == 0) {
            sl.sendParticles(particleFor(getElement()), getX(), getY() + 0.2D, getZ(), 6, r * 0.5D, 0.15D, r * 0.5D, 0.04D);
        }
        if (this.tickCount % 10 == 0) {
            AbstractHypostasisEntity owner = resolveBossOwner();
            if (owner != null) {
                float dmg = owner.computeSkillDamage(this.dmgMultiplier);
                AABB box = new AABB(getX() - r, getY() - 0.8D, getZ() - r, getX() + r, getY() + 1.8D, getZ() + r);
                for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, box, owner::isValidCombatTarget)) {
                    double dx = v.getX() - getX();
                    double dz = v.getZ() - getZ();
                    if (dx * dx + dz * dz <= r * r) {
                        owner.inflictHypostasisDamage(v, this, dmg, 0.10D, -dx, -dz);
                    }
                }
            }
        }
    }

    private void tickHydroHealOrb() {
        if (this.level().isClientSide) {
            return;
        }
        AbstractHypostasisEntity boss = resolveBossOwner();
        if (boss == null || !boss.isAlive()) {
            this.discard();
            return;
        }
        List<Player> players = this.level().getEntitiesOfClass(Player.class, this.getBoundingBox().inflate(0.75D),
                p -> p.isAlive() && !p.isSpectator());
        if (!players.isEmpty()) {
            Player interceptor = players.getFirst();
            // 严格按原神设定：玩家中途拦截治愈水球可回复自身 50% 最大生命值
            interceptor.heal(interceptor.getMaxHealth() * 0.50F);
            this.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.1F, 1.25F);
            spawnBurst(this.level(), HypostasisElement.HYDRO, this.position(), 0.85F);
            this.discard();
            return;
        }
        Vec3 targetPos = boss.position().add(0.0D, 1.35D, 0.0D);
        Vec3 step = targetPos.subtract(this.position());
        if (step.lengthSqr() <= 1.2D) {
            // 严格按原神设定：Boss 吸收治愈水球回复 10% 最大生命值
            boss.heal(boss.getMaxHealth() * 0.10F);
            this.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.2F, 1.1F);
            spawnBurst(this.level(), HypostasisElement.HYDRO, targetPos, 1.3F);
            this.discard();
            return;
        }
        Vec3 move = step.normalize().scale(0.24D);
        this.setPos(getX() + move.x, getY() + move.y, getZ() + move.z);
    }

    // 3D 跃水海豚抛物飞行与落地水花溅射
    private void tickHydroDolphin() {
        Vec3 cur = this.position();
        Vec3 vel = this.getDeltaMovement();
        double g = getAuxA();
        if (!this.level().isClientSide) {
            if (this.tickCount == 1) {
                this.playSound(SoundEvents.DOLPHIN_JUMP, 1.25F, 1.08F);
                spawnBurst(this.level(), HypostasisElement.HYDRO, cur.add(0.0D, 0.3D, 0.0D), 0.85F);
            }
            if (this.level() instanceof ServerLevel sl && this.tickCount % 2 == 0) {
                sl.sendParticles(ParticleTypes.SPLASH, cur.x, cur.y, cur.z, 6, 0.35D, 0.25D, 0.35D, 0.08D);
            }
            AbstractHypostasisEntity owner = resolveBossOwner();
            if (owner != null) {
                double hitR = 1.25D * Math.max(0.75F, getParam());
                float dmg = owner.computeSkillDamage(this.dmgMultiplier);
                for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class,
                        this.getBoundingBox().inflate(hitR), owner::isValidCombatTarget)) {
                    if (this.hitTargets.add(v.getId()) && !isProtectedByGeoShieldDome(this.level(), v)) {
                        owner.inflictElementalHypostasisDamage(v, this, dmg, 0.38D, -vel.x, -vel.z, HypostasisElement.HYDRO, false);
                    }
                }
                if (this.tickCount >= getMaxLife() - 1) {
                    this.playSound(SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 1.15F, 1.05F);
                    spawnBurst(this.level(), HypostasisElement.HYDRO, cur.add(0.0D, 0.35D, 0.0D), 1.35F * getParam());
                    float splashRatio = getAuxB();
                    if (splashRatio > 0.01F) {
                        owner.dealAreaSkillDamage(cur, 2.8D * getParam(), this.dmgMultiplier * splashRatio, 0.28D);
                    }
                }
            }
        }
        this.setPos(cur.x + vel.x, cur.y + vel.y, cur.z + vel.z);
        this.setDeltaMovement(vel.x, vel.y - g, vel.z);
    }

    // 3D 翻涌巨浪水墙向心推进碰撞判定
    private void tickHydroWaveWall() {
        Vec3 cur = this.position();
        Vec3 vel = this.getDeltaMovement();
        if (!this.level().isClientSide) {
            AbstractHypostasisEntity owner = resolveBossOwner();
            if (this.level() instanceof ServerLevel sl && this.tickCount % 2 == 0) {
                sl.sendParticles(ParticleTypes.SPLASH, cur.x, cur.y + 0.9D, cur.z, 10, 1.5D, 0.7D, 1.5D, 0.08D);
            }
            if (owner != null) {
                float halfW = Math.max(1.8F, getParam());
                float h = Math.max(2.0F, getAuxC());
                Vec3 dir = vel.lengthSqr() > 1.0E-4D ? vel.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
                Vec3 right = new Vec3(-dir.z, 0.0D, dir.x);
                AABB search = new AABB(cur.x - halfW - 1.0D, cur.y - 0.8D, cur.z - halfW - 1.0D,
                        cur.x + halfW + 1.0D, cur.y + h + 0.5D, cur.z + halfW + 1.0D);
                float dmg = owner.computeSkillDamage(this.dmgMultiplier);
                for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, search, owner::isValidCombatTarget)) {
                    if (this.hitTargets.contains(v.getId()) || isProtectedByGeoShieldDome(this.level(), v)) {
                        continue;
                    }
                    Vec3 rel = v.position().subtract(cur);
                    double fwd = Math.abs(rel.x * dir.x + rel.z * dir.z);
                    double lat = Math.abs(rel.x * right.x + rel.z * right.z);
                    if (fwd <= 1.15D && lat <= halfW + 0.4D && v.getY() >= cur.y - 0.9D && v.getY() <= cur.y + h) {
                        this.hitTargets.add(v.getId());
                        owner.inflictElementalHypostasisDamage(v, this, dmg, 0.38D, -dir.x, -dir.z, HypostasisElement.HYDRO, false);
                    }
                }
            }
        }
        this.setPos(cur.x + vel.x, cur.y, cur.z + vel.z);
    }
    // 3D 暴雨漩涡降雨区缓漂与持续水伤 DoT
    private void tickHydroRainstorm() {
        Vec3 cur = this.position();
        Vec3 vel = this.getDeltaMovement();
        if (!this.level().isClientSide) {
            double r = getParam();
            if (this.level() instanceof ServerLevel sl && this.tickCount % 2 == 0) {
                sl.sendParticles(ParticleTypes.FALLING_WATER, cur.x, cur.y + 5.4D, cur.z, 12, r * 0.65D, 0.4D, r * 0.65D, 0.02D);
                sl.sendParticles(ParticleTypes.SPLASH, cur.x, cur.y + 0.25D, cur.z, 8, r * 0.65D, 0.15D, r * 0.65D, 0.05D);
            }
            if (this.tickCount >= 8 && this.tickCount % 12 == 0) {
                AbstractHypostasisEntity owner = resolveBossOwner();
                if (owner != null) {
                    float dmg = owner.computeSkillDamage(this.dmgMultiplier);
                    AABB box = new AABB(cur.x - r, cur.y - 0.8D, cur.z - r, cur.x + r, cur.y + 5.8D, cur.z + r);
                    for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, box, owner::isValidCombatTarget)) {
                        double dx = v.getX() - cur.x;
                        double dz = v.getZ() - cur.z;
                        if (dx * dx + dz * dz <= r * r && !isProtectedByGeoShieldDome(this.level(), v)) {
                            owner.inflictElementalHypostasisDamage(v, this, dmg, 0.10D, -dx, -dz, HypostasisElement.HYDRO, false);
                        }
                    }
                }
            }
        }
        this.setPos(cur.x + vel.x, cur.y, cur.z + vel.z);
    }

    // 允许玩家用火元素直接攻击或共鸣弹烧毁「荆棘地刺」
    @Override
    public boolean isPickable() {
        return getKind() == KIND_DENDRO_VINE_SPIKE;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (!this.level().isClientSide && getKind() == KIND_DENDRO_VINE_SPIKE) {
            HypostasisElement el = AbstractHypostasisEntity.detectIncomingElement(this.level(), source);
            if (el == HypostasisElement.PYRO) {
                this.playSound(SoundEvents.FIRECHARGE_USE, 1.15F, 1.18F);
                spawnBurst(this.level(), HypostasisElement.PYRO, this.position().add(0.0D, 1.3D, 0.0D), 1.55F);
                this.discard();
                return true;
            }
        }
        return super.hurt(source, amount);
    }

    // 无相之草「荆棘地刺」：第 10 刻初次破土 20% 草伤，期间遇火烧毁，第 34 刻爆生次级尖刺 50% 草伤
    private void tickDendroVineSpike() {
        if (this.level().isClientSide) {
            return;
        }
        // 检测附近火元素共鸣弹或着火方块，遇火立刻焚毁消除后续次级爆刺！
        if (this.tickCount >= 4 && this.tickCount < VINE_SPIKE_SECOND_TICKS) {
            List<HypostasisFxEntity> pyroBolts = this.level().getEntitiesOfClass(HypostasisFxEntity.class,
                    this.getBoundingBox().inflate(2.2D, 3.4D, 2.2D),
                    e -> e.isAlive() && e.getKind() == KIND_PLAYER_ELEMENT_BOLT && e.getElement() == HypostasisElement.PYRO);
            if (!pyroBolts.isEmpty() || this.isOnFire()) {
                this.playSound(SoundEvents.FIRECHARGE_USE, 1.15F, 1.15F);
                spawnBurst(this.level(), HypostasisElement.PYRO, this.position().add(0.0D, 1.3D, 0.0D), 1.55F);
                this.discard();
                return;
            }
        }

        AbstractHypostasisEntity owner = resolveBossOwner();
        double r = getParam();
        if (this.tickCount == VINE_SPIKE_WARN_TICKS) {
            this.playSound(SoundEvents.CHERRY_WOOD_PLACE, 1.25F, 0.85F);
            if (this.level() instanceof ServerLevel sl) {
                sl.sendParticles(DENDRO_SPORE_DUST, getX(), getY() + 1.2D, getZ(), 18, 0.55D, 1.2D, 0.55D, 0.08D);
            }
            if (owner != null) {
                float dmg = owner.computeSkillDamage(this.dmgMultiplier * 0.40D);
                AABB box = new AABB(getX() - r, getY() - 0.6D, getZ() - r, getX() + r, getY() + 3.6D, getZ() + r);
                for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, box, owner::isValidCombatTarget)) {
                    double dx = v.getX() - getX();
                    double dz = v.getZ() - getZ();
                    if (dx * dx + dz * dz <= r * r && !isProtectedByGeoShieldDome(this.level(), v)) {
                        owner.inflictElementalHypostasisDamage(v, this, dmg, 0.24D, -dx, -dz, HypostasisElement.DENDRO, false);
                    }
                }
            }
        } else if (this.tickCount == VINE_SPIKE_SECOND_TICKS) {
            // 次级生刺爆发（50% ATK 草伤，范围略广于藤干）
            this.playSound(SoundEvents.WOOD_BREAK, 1.35F, 0.92F);
            spawnBurst(this.level(), HypostasisElement.DENDRO, this.position().add(0.0D, 1.5D, 0.0D), 1.65F);
            if (owner != null) {
                double burstR = r + 0.85D;
                float dmg = owner.computeSkillDamage(this.dmgMultiplier);
                AABB box = new AABB(getX() - burstR, getY() - 0.6D, getZ() - burstR, getX() + burstR, getY() + 3.8D, getZ() + burstR);
                for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, box, owner::isValidCombatTarget)) {
                    double dx = v.getX() - getX();
                    double dz = v.getZ() - getZ();
                    if (dx * dx + dz * dz <= burstR * burstR && !isProtectedByGeoShieldDome(this.level(), v)) {
                        owner.inflictElementalHypostasisDamage(v, this, dmg, 0.36D, -dx, -dz, HypostasisElement.DENDRO, false);
                    }
                }
            }
        }
    }

    // 无相之草净化阶段投掷的单个外壳立方体（60% 草伤；砸中愈疗草芯强制打回枯焦态！）
    private void tickDendroThrowCube() {
        Vec3 cur = this.position();
        Vec3 vel = this.getDeltaMovement();
        if (!this.level().isClientSide) {
            if (this.level() instanceof ServerLevel sl && this.tickCount % 2 == 0) {
                sl.sendParticles(DENDRO_SPORE_DUST, cur.x, cur.y, cur.z, 3, 0.25D, 0.25D, 0.25D, 0.03D);
            }
            // 优先检测是否砸中愈疗草芯：砸中即强制将其打回枯焦态！
            List<DendroPithEntity> hitPiths = this.level().getEntitiesOfClass(DendroPithEntity.class,
                    this.getBoundingBox().expandTowards(vel).inflate(1.25D), Entity::isAlive);
            if (!hitPiths.isEmpty()) {
                for (DendroPithEntity pith : hitPiths) {
                    pith.scorchByBossCube();
                }
                this.playSound(SoundEvents.WOOD_BREAK, 1.3F, 0.78F);
                spawnBurst(this.level(), HypostasisElement.DENDRO, cur, 1.5F);
                this.discard();
                return;
            }
            AbstractHypostasisEntity owner = resolveBossOwner();
            if (owner != null) {
                List<LivingEntity> victims = this.level().getEntitiesOfClass(LivingEntity.class,
                        this.getBoundingBox().expandTowards(vel).inflate(0.75D), owner::isValidCombatTarget);
                if (!victims.isEmpty()) {
                    LivingEntity v = victims.getFirst();
                    float dmg = owner.computeSkillDamage(this.dmgMultiplier);
                    owner.inflictElementalHypostasisDamage(v, this, dmg, 0.42D, -vel.x, -vel.z, HypostasisElement.DENDRO, false);
                    this.playSound(SoundEvents.WOOD_BREAK, 1.25F, 0.85F);
                    spawnBurst(this.level(), HypostasisElement.DENDRO, cur, 1.45F);
                    this.discard();
                    return;
                }
            }
            Vec3 next = cur.add(vel);
            HitResult hit = this.level().clip(new ClipContext(cur, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
            if (hit.getType() != HitResult.Type.MISS) {
                Vec3 hp = hit.getLocation();
                for (DendroPithEntity pith : this.level().getEntitiesOfClass(DendroPithEntity.class,
                        new AABB(hp.x - 1.9D, hp.y - 1.5D, hp.z - 1.9D, hp.x + 1.9D, hp.y + 2.5D, hp.z + 1.9D), Entity::isAlive)) {
                    pith.scorchByBossCube();
                }
                this.playSound(SoundEvents.WOOD_BREAK, 1.25F, 0.80F);
                spawnBurst(this.level(), HypostasisElement.DENDRO, hp.add(0.0D, 0.35D, 0.0D), 1.5F);
                this.discard();
                return;
            }
        }
        this.setPos(cur.x + vel.x, cur.y + vel.y, cur.z + vel.z);
        this.setDeltaMovement(vel.x, vel.y - 0.028D, vel.z);
    }

    private void tickHydroTrapBubble() {
        if (this.level().isClientSide || this.tickCount < 8) {
            return;
        }
        AbstractHypostasisEntity owner = resolveBossOwner();
        if (owner == null) {
            return;
        }
        List<LivingEntity> trapped = this.level().getEntitiesOfClass(LivingEntity.class,
                this.getBoundingBox().inflate(0.95D, 1.3D, 0.95D), owner::isValidCombatTarget);
        if (!trapped.isEmpty()) {
            LivingEntity v = trapped.getFirst();
            v.addEffect(new MobEffectInstance(MobEffects.LEVITATION, 28, 1));
            v.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 50, 2));
            owner.inflictHypostasisDamage(v, this, owner.computeSkillDamage(this.dmgMultiplier), 0.15D, 0.0D, 0.0D);
            this.playSound(SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, 1.25F, 0.85F);
            spawnBurst(this.level(), HypostasisElement.HYDRO, v.position().add(0.0D, 0.8D, 0.0D), 1.15F);
            this.discard();
        }
    }

    private void tickPlayerElementBolt() {
        Vec3 cur = this.position();
        Vec3 vel = this.getDeltaMovement();
        if (!this.level().isClientSide) {
            Entity shooter = this.level().getEntity(this.entityData.get(OWNER_ID));
            List<Entity> targets = this.level().getEntities(this, this.getBoundingBox().expandTowards(vel).inflate(0.45D),
                    e -> e.isAlive() && e != shooter && e.isPickable());
            if (!targets.isEmpty()) {
                Entity hit = targets.getFirst();
                DamageSource src = shooter instanceof Player p
                        ? this.damageSources().indirectMagic(this, p)
                        : this.damageSources().magic();
                hit.hurt(src, 10.0F);
                spawnBurst(this.level(), getElement(), hit.position().add(0.0D, hit.getBbHeight() * 0.5D, 0.0D), 0.95F);
                this.discard();
                return;
            }
        }
        this.setPos(cur.x + vel.x, cur.y + vel.y, cur.z + vel.z);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag compound) {
        this.entityData.set(KIND, compound.getInt("Kind"));
        this.entityData.set(ELEMENT_ORD, compound.getInt("Element"));
        this.entityData.set(PARAM, compound.getFloat("Param"));
        if (compound.contains("AuxA")) {
            this.entityData.set(AUX_A, compound.getFloat("AuxA"));
        }
        if (compound.contains("AuxB")) {
            this.entityData.set(AUX_B, compound.getFloat("AuxB"));
        }
        if (compound.contains("AuxC")) {
            this.entityData.set(AUX_C, compound.getFloat("AuxC"));
        }
        if (compound.contains("MaxLife")) {
            this.entityData.set(MAX_LIFE, Math.max(1, compound.getInt("MaxLife")));
        }
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag compound) {
        compound.putInt("Kind", getKind());
        compound.putInt("Element", this.entityData.get(ELEMENT_ORD));
        compound.putFloat("Param", getParam());
        compound.putFloat("AuxA", getAuxA());
        compound.putFloat("AuxB", getAuxB());
        compound.putFloat("AuxC", getAuxC());
        compound.putInt("MaxLife", getMaxLife());
    }
}
