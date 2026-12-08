package org.hp.genshinhypostases.entity.boss;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.hp.genshinhypostases.GenshinHypostasesConfig;
import org.hp.genshinhypostases.HypostasisElement;
import org.hp.genshinhypostases.ModRegistry;
import org.hp.genshinhypostases.entity.AbstractHypostasisEntity;
import org.hp.genshinhypostases.entity.sub.ElectroPrisonPillarEntity;
import org.hp.genshinhypostases.entity.sub.HypostasisFxEntity;
import org.hp.genshinhypostases.entity.sub.RevivalPrismEntity;
import org.jetbrains.annotations.Nullable;

// 无相之雷（代号：阿莱夫 Aleph）：完整还原原神 7 大标准招式、精确 % ATK 倍率与 1:1 动画对拍。
// 招式清单：雷晶投射（竖直菱形露核齐射）、拍掌（巨墙90度合掌）、猜拳三连/单拳突袭（石头/剪刀/布）、
// 钻头突进（50%雷+25%物持续接触）、雷潮波纹（旋转穹顶脉冲）、落雷囚笼（八方4.4GU可破雷柱）、
// 旋转激光阵（展开撞击→四向扫射内圈露核→合拢夹击）、复苏棱晶分裂（5%血触发，15秒，15%/35%/50%回血）。
public final class ElectroHypostasisEntity extends AbstractHypostasisEntity {
    public static final int STATE_RPS_COMBO = 10;
    public static final int STATE_DRILL_CHARGE = 11;
    public static final int STATE_LASER_ARRAY = 12;
    public static final int STATE_THUNDER_PRISON = 13;
    public static final int STATE_THUNDER_TIDE = 14;
    public static final int STATE_SHARD_BARRAGE = 15;
    public static final int STATE_CLAP = 16;
    public static final int STATE_RPS_PUNCH = 17;

    // 严格对照《无相系列全招式与动画设计参考》无相之雷原版 % ATK 倍率
    private static final double RATIO_SHARD = 0.25D;
    private static final double RATIO_CLAP = 1.00D;
    private static final double RATIO_RPS_ROCK = 0.75D;
    private static final double RATIO_RPS_SCISSORS = 0.75D;
    private static final double RATIO_RPS_PAPER = 1.00D;
    private static final double RATIO_DRILL_ELECTRO = 0.50D;
    private static final double RATIO_DRILL_PHYSICAL = 0.25D;
    private static final double RATIO_TREMORS = 0.75D;
    private static final double RATIO_PRISON_PILLAR = 1.00D;
    private static final double RATIO_PRISON_BOLT = 0.50D;
    private static final double RATIO_LASER_EXPAND = 1.00D;
    private static final double RATIO_LASER_BEAM = 0.40D;
    private static final double RATIO_LASER_CONVERGE = 1.00D;

    private static final EntityDataAccessor<Float> LASER_START_YAW =
            SynchedEntityData.defineId(ElectroHypostasisEntity.class, EntityDataSerializers.FLOAT);

    private Vec3 drillDirection = Vec3.ZERO;
    private Vec3 prisonCenter = Vec3.ZERO;
    private final Map<Integer, Integer> drillHitCooldowns = new HashMap<>();
    private final Set<UUID> countedDestroyedPrisms = new HashSet<>();
    private int destroyedPrismsTotal = 0;
    private int combatElapsedTicks = 0;

    public ElectroHypostasisEntity(EntityType<? extends ElectroHypostasisEntity> type, Level level) {
        super(type, level, HypostasisElement.ELECTRO);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(LASER_START_YAW, 0.0F);
    }

    @Override
    public HypostasisElement getElement() {
        return HypostasisElement.ELECTRO;
    }

    @Override
    public String getModelName() {
        return "electro_hypostasis";
    }

    @Override
    public Item getTrophyDropItem() {
        return ModRegistry.LIGHTNING_PRISM.get();
    }

    // 按 Wiki 原版倍率 × 无相之雷配置倍率基数换算为统一技能倍率，最终再乘以实体当前基础攻击力与阶段增幅。
    private double scaledRatio(double wikiRatio) {
        return wikiRatio * GenshinHypostasesConfig.ELECTRO_WIKI_DAMAGE_SCALE.get();
    }

    public boolean isFiringRotatingLasers() {
        return getStateId() == STATE_LASER_ARRAY && getStateTick() >= 14 && getStateTick() <= 106;
    }

    public float getCurrentLaserAngleDegrees(float partialTick) {
        float elapsed = Math.max(0.0F, (getStateTick() + partialTick) - 14.0F);
        float speed = isEnragedPhase() ? 3.25F : 2.70F;
        if (isEnragedPhase() && elapsed > 46.0F) {
            // 狂暴阶段激光扫过半程后猛然反转方向，提高走位博弈压力。
            float firstHalf = 46.0F * speed;
            return this.entityData.get(LASER_START_YAW) + firstHalf - (elapsed - 46.0F) * (speed * 1.12F);
        }
        return this.entityData.get(LASER_START_YAW) + elapsed * speed;
    }

    @Override
    public void tick() {
        super.tick();
        if (!this.level().isClientSide) {
            if (this.getTarget() != null && !isInRevivalPhase()) {
                this.combatElapsedTicks++;
            } else if (this.getTarget() == null) {
                this.combatElapsedTicks = 0;
            }
        }
    }

    @Override
    protected void selectAndStartNextSkill(LivingEntity target, double distSqr) {
        int pick;
        boolean allowPrison = isEnragedPhase() || this.combatElapsedTicks >= 120;
        if (isEnragedPhase()) {
            // 方案 A 权重分配：优先展示猜拳三连、旋转激光阵、雷电钻头、雷潮跳跃方块波与落雷囚笼，拍掌/雷晶作低频兜底
            int[] pool = {
                    STATE_RPS_COMBO, STATE_LASER_ARRAY, STATE_DRILL_CHARGE, STATE_THUNDER_TIDE,
                    STATE_THUNDER_PRISON, STATE_RPS_COMBO, STATE_CLAP, STATE_SHARD_BARRAGE
            };
            pick = pool[this.skillCursor % pool.length];
        } else if (distSqr <= 42.0D) {
            int[] pool = allowPrison
                    ? new int[]{STATE_RPS_COMBO, STATE_THUNDER_TIDE, STATE_DRILL_CHARGE, STATE_LASER_ARRAY, STATE_THUNDER_PRISON, STATE_RPS_COMBO, STATE_CLAP}
                    : new int[]{STATE_RPS_COMBO, STATE_THUNDER_TIDE, STATE_DRILL_CHARGE, STATE_LASER_ARRAY, STATE_RPS_COMBO, STATE_CLAP};
            pick = pool[this.skillCursor % pool.length];
        } else {
            int[] pool = allowPrison
                    ? new int[]{STATE_DRILL_CHARGE, STATE_LASER_ARRAY, STATE_THUNDER_PRISON, STATE_RPS_COMBO, STATE_THUNDER_TIDE, STATE_SHARD_BARRAGE}
                    : new int[]{STATE_DRILL_CHARGE, STATE_LASER_ARRAY, STATE_RPS_COMBO, STATE_THUNDER_TIDE, STATE_SHARD_BARRAGE};
            pick = pool[this.skillCursor % pool.length];
        }
        this.skillCursor++;

        // 对照 Wiki：一阶段猜拳有时仅快速施放第一段拳击（无完整三连预警）。
        if (pick == STATE_RPS_COMBO && !isEnragedPhase() && this.random.nextFloat() < 0.25F) {
            pick = STATE_RPS_PUNCH;
        }

        switch (pick) {
            case STATE_RPS_COMBO -> {
                if (distSqr > 32.0D) {
                    performElementalBlinkTowards(target, 3.6D);
                }
                switchState(STATE_RPS_COMBO, 70, "rps_combo", false, false);
            }
            case STATE_RPS_PUNCH -> {
                if (distSqr > 28.0D) {
                    performElementalBlinkTowards(target, 3.4D);
                }
                switchState(STATE_RPS_PUNCH, 26, "rps_punch", false, false);
            }
            case STATE_CLAP -> {
                if (distSqr > 27.0D) {
                    performElementalBlinkTowards(target, 3.4D);
                }
                faceEntitySmooth(target, 180.0F);
                switchState(STATE_CLAP, 42, "clap", false, false);
            }
            case STATE_DRILL_CHARGE -> {
                this.drillDirection = horizontalDirTo(target);
                this.drillHitCooldowns.clear();
                switchState(STATE_DRILL_CHARGE, isEnragedPhase() ? 54 : 38, "drill_charge", false, false);
            }
            case STATE_LASER_ARRAY -> {
                this.entityData.set(LASER_START_YAW, this.getYRot());
                switchState(STATE_LASER_ARRAY, 120, "laser_array", false, false);
            }
            case STATE_THUNDER_PRISON -> {
                this.prisonCenter = target.position();
                switchState(STATE_THUNDER_PRISON, 102, "thunder_prison", false, false);
            }
            case STATE_THUNDER_TIDE -> switchState(STATE_THUNDER_TIDE, 72, "thunder_tide", false, false);
            default -> switchState(STATE_SHARD_BARRAGE, 64, "shard_barrage", false, false);
        }
    }

    @Override
    protected void tickActiveSkill(int stateId, int st, @Nullable LivingEntity target) {
        switch (stateId) {
            case STATE_RPS_COMBO -> tickRpsCombo(st, target);
            case STATE_RPS_PUNCH -> tickRpsPunch(st, target);
            case STATE_CLAP -> tickClap(st, target);
            case STATE_DRILL_CHARGE -> tickDrillCharge(st, target);
            case STATE_LASER_ARRAY -> tickLaserArray(st, target);
            case STATE_THUNDER_PRISON -> tickThunderPrison(st, target);
            case STATE_THUNDER_TIDE -> tickThunderTide(st, target);
            case STATE_SHARD_BARRAGE -> tickShardBarrage(st, target);
            default -> enterCoreExposureWindow();
        }
    }

    // 拍掌（Clap，42 刻 = 2.1s）：贴近展开 4x2 高耸巨墙，第 18 刻两翼 90 度极速对折拍击前方（100% ATK 雷伤）。
    private void tickClap(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (st < 13 && target != null) {
            faceEntitySmooth(target, 32.0F);
        }
        if (st == 11) {
            this.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.1F, 0.82F);
            if (this.level() instanceof ServerLevel sl) {
                Vec3 fwd = getForwardFlat();
                Vec3 warn = this.position().add(fwd.scale(2.4D)).add(0.0D, 1.1D, 0.0D);
                sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, warn.x, warn.y, warn.z, 18, 1.4D, 0.8D, 1.4D, 0.06D);
            }
        } else if (st == 18) {
            Vec3 fwd = getForwardFlat();
            Vec3 right = new Vec3(-fwd.z, 0.0D, fwd.x);
            Vec3 hitCenter = this.position().add(fwd.scale(2.4D));
            this.playSound(SoundEvents.ANVIL_LAND, 1.25F, 0.75F);
            this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 0.85F, 1.35F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.ELECTRO, hitCenter.add(0.0D, 1.15D, 0.0D), 2.0F);
            HypostasisFxEntity.spawnSlashArc(this.level(), HypostasisElement.ELECTRO,
                    this.position().add(0.0D, 1.25D, 0.0D), 4.0F, this.getYRot(), 90.0F, 95.0F);

            float dmg = computeSkillDamage(scaledRatio(RATIO_CLAP));
            AABB box = this.getBoundingBox().inflate(5.2D, 2.2D, 5.2D);
            for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, box, this::isValidCombatTarget)) {
                Vec3 rel = v.position().subtract(this.position());
                double along = rel.x * fwd.x + rel.z * fwd.z;
                double side = Math.abs(rel.x * right.x + rel.z * right.z);
                if (along >= 0.3D && along <= 4.5D && side <= 2.25D && Math.abs(rel.y) <= 2.6D) {
                    inflictHypostasisDamage(v, this, dmg, 0.44D, -fwd.x, -fwd.z);
                }
            }
        } else if (st >= 42) {
            enterCoreExposureWindow();
        }
    }

    // 单拳突袭（26 刻 = 1.3s）：无完整三连预警的快手石头重拳（75% ATK 雷伤）。
    private void tickRpsPunch(int st, @Nullable LivingEntity target) {
        if (target != null && st < 9) {
            faceEntitySmooth(target, 38.0F);
            Vec3 step = horizontalDirTo(target).scale(0.40D);
            this.setDeltaMovement(step.x, this.getDeltaMovement().y, step.z);
        } else {
            this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        }
        if (st == 11) {
            executeRpsRockImpact();
        } else if (st >= 26) {
            enterCoreExposureWindow();
        }
    }

    // 猜拳三连（70 刻 = 3.5s，精确对拍动画）：第 12 刻石头重拳(75%) -> 第 33 刻双刃剪刀(75%) -> 第 56 刻布掌拍地(100%)。
    private void tickRpsCombo(int st, @Nullable LivingEntity target) {
        if (target != null && (st < 10 || (st > 18 && st < 30) || (st > 40 && st < 52))) {
            faceEntitySmooth(target, 34.0F);
            Vec3 step = horizontalDirTo(target).scale(0.36D);
            this.setDeltaMovement(step.x, this.getDeltaMovement().y, step.z);
        } else {
            this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        }

        if (st == 12) {
            executeRpsRockImpact();
        } else if (st == 33) {
            Vec3 hitPos = this.position().add(getForwardFlat().scale(2.8D));
            this.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.35F, 0.72F);
            Vec3 arcOrigin = this.position().add(0.0D, 1.25D, 0.0D);
            HypostasisFxEntity.spawnSlashArc(this.level(), HypostasisElement.ELECTRO, arcOrigin, 4.5F, this.getYRot(), 32.0F, 145.0F);
            HypostasisFxEntity.spawnSlashArc(this.level(), HypostasisElement.ELECTRO, arcOrigin, 4.5F, this.getYRot(), -32.0F, 145.0F);
            dealAreaSkillDamage(hitPos, 4.4D, scaledRatio(RATIO_RPS_SCISSORS), 0.40D);
            for (int i = -1; i <= 1; i++) {
                float rad = (this.getYRot() + i * 16.0F) * Mth.DEG_TO_RAD;
                Vec3 dir = new Vec3(-Mth.sin(rad), 0.0D, Mth.cos(rad)).scale(1.10D);
                HypostasisFxEntity.spawnProjectile(this.level(), this, HypostasisElement.ELECTRO,
                        arcOrigin, dir, null, scaledRatio(RATIO_SHARD));
            }
        } else if (st == 56) {
            Vec3 hitPos = this.position().add(getForwardFlat().scale(2.6D));
            double gy = findGroundY(hitPos.x, hitPos.y, hitPos.z);
            this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 1.15F, 1.12F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.ELECTRO, hitPos.add(0.0D, 0.6D, 0.0D), 2.3F);
            HypostasisFxEntity.spawnExpandingWave(this.level(), this, HypostasisElement.ELECTRO,
                    new Vec3(hitPos.x, gy, hitPos.z), 9.5F, scaledRatio(RATIO_RPS_ROCK));
            dealAreaSkillDamage(hitPos, 4.9D, scaledRatio(RATIO_RPS_PAPER), 0.48D);
            if (isEnragedPhase() && target != null) {
                double tgy = findGroundY(target.getX(), target.getY(), target.getZ());
                HypostasisFxEntity.spawnDelayedStrike(this.level(), this, HypostasisElement.ELECTRO,
                        new Vec3(target.getX(), tgy, target.getZ()), 2.2F, scaledRatio(RATIO_PRISON_BOLT));
            }
        } else if (st >= 70) {
            enterCoreExposureWindow();
        }
    }

    private void executeRpsRockImpact() {
        Vec3 fwd = getForwardFlat();
        Vec3 hitPos = this.position().add(fwd.scale(2.4D));
        this.playSound(SoundEvents.ANVIL_LAND, 1.0F, 0.92F);
        HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.ELECTRO, hitPos.add(0.0D, 0.9D, 0.0D), 1.65F);
        HypostasisFxEntity.spawnSlashArc(this.level(), HypostasisElement.ELECTRO,
                this.position().add(0.0D, 1.1D, 0.0D), 3.5F, this.getYRot(), 0.0F, 115.0F);
        dealAreaSkillDamage(hitPos, 3.9D, scaledRatio(RATIO_RPS_ROCK), 0.38D);
        for (int d = 4; d <= 8; d += 2) {
            Vec3 sp = this.position().add(fwd.scale(d));
            double gy = findGroundY(sp.x, sp.y, sp.z);
            HypostasisFxEntity.spawnDelayedStrike(this.level(), this, HypostasisElement.ELECTRO,
                    new Vec3(sp.x, gy, sp.z), 1.8F, scaledRatio(RATIO_PRISON_BOLT));
        }
    }

    // 钻头突进（普通 38 刻 / 狂暴 54 刻）：持续接触造成 50% ATK 雷伤 + 25% ATK 物理伤，校验场地边界防冲出脱战区。
    private void tickDrillCharge(int st, @Nullable LivingEntity target) {
        if (st <= 8) {
            if (target != null) {
                faceEntitySmooth(target, 36.0F);
                this.drillDirection = horizontalDirTo(target);
            }
            this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
            if (st == 8) {
                this.playSound(SoundEvents.TRIDENT_RIPTIDE_3.value(), 1.25F, 1.0F);
            }
        } else if (st <= 31 || (isEnragedPhase() && st >= 35 && st <= 47)) {
            if (st == 35) {
                this.drillHitCooldowns.clear();
                if (target != null) {
                    faceEntitySmooth(target, 120.0F);
                    this.drillDirection = horizontalDirTo(target);
                } else {
                    this.drillDirection = this.drillDirection.scale(-1.0D);
                }
                this.playSound(SoundEvents.TRIDENT_RIPTIDE_3.value(), 1.25F, 1.15F);
            }
            // 防冲出场地脱战边界（借鉴米哈游官方内测教训）
            if (this.arenaHomePos != null) {
                Vec3 fromHome = new Vec3(this.getX() - (this.arenaHomePos.getX() + 0.5D), 0.0D,
                        this.getZ() - (this.arenaHomePos.getZ() + 0.5D));
                if (fromHome.lengthSqr() > 19.0D * 19.0D && fromHome.dot(this.drillDirection) > 0.0D) {
                    this.drillDirection = fromHome.normalize().scale(-1.0D);
                    float yaw = (float) (Mth.atan2(this.drillDirection.z, this.drillDirection.x) * Mth.RAD_TO_DEG) - 90.0F;
                    this.setYRot(yaw);
                    this.yBodyRot = yaw;
                }
            }
            Vec3 vel = this.drillDirection.scale(0.94D);
            this.setDeltaMovement(vel.x, this.getDeltaMovement().y * 0.5D, vel.z);
            if (st % 4 == 0) {
                double gy = findGroundY(this.getX(), this.getY(), this.getZ());
                HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.ELECTRO,
                        new Vec3(this.getX(), gy + 0.8D, this.getZ()), 0.9F);
                if (isEnragedPhase() && st % 8 == 0) {
                    HypostasisFxEntity.spawnDelayedStrike(this.level(), this, HypostasisElement.ELECTRO,
                            new Vec3(this.getX(), gy, this.getZ()), 1.85F, scaledRatio(RATIO_PRISON_BOLT));
                }
            }
            float elemDmg = computeSkillDamage(scaledRatio(RATIO_DRILL_ELECTRO));
            float physDmg = computeSkillDamage(scaledRatio(RATIO_DRILL_PHYSICAL));
            for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(1.35D), this::isValidCombatTarget)) {
                int lastTick = this.drillHitCooldowns.getOrDefault(v.getId(), -99);
                if (st - lastTick >= 6) {
                    this.drillHitCooldowns.put(v.getId(), st);
                    inflictSplitElementalAndPhysicalDamage(v, this, elemDmg, physDmg, 0.36D, -this.drillDirection.x, -this.drillDirection.z);
                }
            }
        } else {
            this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
            if (st >= this.stateMaxTicks) {
                enterCoreExposureWindow();
            }
        }
    }

    // 旋转激光阵（120 刻 = 6.0s）：第 14 刻圆环展开撞击(100%)+露核启动四向激光(40%) -> 第 111 刻极速合拢夹击(100%)。
    private void tickLaserArray(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (st == 14) {
            this.entityData.set(CORE_EXPOSED, true);
            this.playSound(SoundEvents.BEACON_ACTIVATE, 1.35F, 1.2F);
            // 壳体猛然外推展开为四门炮台环带时对环带（2.1~4.8 格）造成 100% ATK 展开撞击，内圈安全。
            float expandDmg = computeSkillDamage(scaledRatio(RATIO_LASER_EXPAND));
            AABB expandBox = this.getBoundingBox().inflate(5.2D, 2.5D, 5.2D);
            for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, expandBox, this::isValidCombatTarget)) {
                double d = Math.hypot(v.getX() - this.getX(), v.getZ() - this.getZ());
                if (d >= 2.05D && d <= 4.85D) {
                    inflictHypostasisDamage(v, this, expandDmg, 0.42D, this.getX() - v.getX(), this.getZ() - v.getZ());
                }
            }
        } else if (st > 14 && st <= 106) {
            if (isEnragedPhase() && st == 60) {
                this.playSound(SoundEvents.TRIDENT_THUNDER.value(), 0.9F, 1.4F);
            }
            if (st % 16 == 0 && target != null && this.distanceToSqr(target) > 9.0D) {
                double gy = findGroundY(target.getX(), target.getY(), target.getZ());
                HypostasisFxEntity.spawnDelayedStrike(this.level(), this, HypostasisElement.ELECTRO,
                        new Vec3(target.getX(), gy, target.getZ()), 1.9F, scaledRatio(RATIO_PRISON_BOLT));
            }
            if (st % 4 == 0) {
                float baseDeg = getCurrentLaserAngleDegrees(0.0F);
                Vec3 origin = this.position().add(0.0D, 1.15D, 0.0D);
                float beamDmg = computeSkillDamage(scaledRatio(RATIO_LASER_BEAM));
                AABB arena = this.getBoundingBox().inflate(16.5D, 3.0D, 16.5D);
                for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, arena, this::isValidCombatTarget)) {
                    Vec3 toV = v.position().add(0.0D, v.getBbHeight() * 0.45D, 0.0D).subtract(origin);
                    double flatDist = Math.hypot(toV.x, toV.z);
                    if (flatDist < 2.35D || flatDist > 16.0D || Math.abs(toV.y) > 2.3D) {
                        continue;
                    }
                    boolean hitBeam = false;
                    for (int arm = 0; arm < 4; arm++) {
                        float rad = (baseDeg + arm * 90.0F) * Mth.DEG_TO_RAD;
                        Vec3 dir = new Vec3(-Mth.sin(rad), 0.0D, Mth.cos(rad));
                        double proj = toV.x * dir.x + toV.z * dir.z;
                        if (proj > 2.25D && proj <= 16.0D) {
                            double perp = Math.abs(toV.x * dir.z - toV.z * dir.x);
                            if (perp <= 0.95D) {
                                HitResult clip = this.level().clip(new ClipContext(origin, origin.add(dir.scale(proj)),
                                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
                                if (clip.getType() == HitResult.Type.MISS) {
                                    hitBeam = true;
                                    break;
                                }
                            }
                        }
                    }
                    if (hitBeam) {
                        inflictHypostasisDamage(v, this, beamDmg, 0.30D, origin.x - v.getX(), origin.z - v.getZ());
                    }
                }
            }
        } else if (st == 107) {
            this.playSound(SoundEvents.BEACON_DEACTIVATE, 1.15F, 1.25F);
        } else if (st == 111) {
            // 精准对拍 5.55s 外壳极速合拢瞬间，关闭暴露并对内圈触发 100% ATK 夹击爆发！
            this.entityData.set(CORE_EXPOSED, false);
            this.playSound(SoundEvents.ANVIL_LAND, 1.15F, 0.85F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.ELECTRO, this.position().add(0.0D, 1.2D, 0.0D), 2.2F);
            dealAreaSkillDamage(this.position(), 3.4D, scaledRatio(RATIO_LASER_CONVERGE), 0.48D);
        } else if (st >= 120) {
            enterCoreExposureWindow(48);
        }
    }

    // 落雷囚笼（102 刻 = 5.1s）：第 5 刻八方雷柱砸落(100% ATK，4.4 GU 盾可被元素反应击碎破开缺口) + 核心暴露 + 笼内天雷(50% ATK)。
    private void tickThunderPrison(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (st == 5) {
            this.prisonCenter = target != null ? target.position() : this.position();
            for (int i = 0; i < 8; i++) {
                double ang = (Math.PI * 2.0D * i) / 8.0D;
                double px = this.prisonCenter.x + Math.cos(ang) * 7.8D;
                double pz = this.prisonCenter.z + Math.sin(ang) * 7.8D;
                double py = findGroundY(px, this.prisonCenter.y, pz);
                ElectroPrisonPillarEntity pillar = new ElectroPrisonPillarEntity(ModRegistry.ELECTRO_PILLAR.get(), this.level());
                pillar.moveTo(px, py, pz, (float) (ang * Mth.RAD_TO_DEG), 0.0F);
                pillar.setup(this.getId(), i, 92, RATIO_PRISON_PILLAR);
                this.level().addFreshEntity(pillar);
            }
            double cgy = findGroundY(this.prisonCenter.x, this.prisonCenter.y, this.prisonCenter.z);
            HypostasisFxEntity.spawnHazardZone(this.level(), this, HypostasisElement.ELECTRO,
                    new Vec3(this.prisonCenter.x, cgy, this.prisonCenter.z), 7.6F, 88, scaledRatio(0.20D));
            this.playSound(SoundEvents.LIGHTNING_BOLT_THUNDER, 1.0F, 1.25F);
        } else if (st == 11) {
            this.entityData.set(CORE_EXPOSED, true);
        } else if (st > 11 && st <= 92) {
            if (st % 8 == 0) {
                AABB ringBox = new AABB(this.prisonCenter.x - 9.5D, this.prisonCenter.y - 2.0D, this.prisonCenter.z - 9.5D,
                        this.prisonCenter.x + 9.5D, this.prisonCenter.y + 4.0D, this.prisonCenter.z + 9.5D);
                // 仅在玩家试图穿越的八边形边对应两侧雷柱均存活时电网才拦截电回；打碎雷柱即可从缺口逃出！
                boolean[] aliveSlots = new boolean[8];
                for (ElectroPrisonPillarEntity p : this.level().getEntitiesOfClass(ElectroPrisonPillarEntity.class, ringBox,
                        e -> e.isAlive() && e.getOwnerId() == this.getId())) {
                    int idx = p.getPillarIndex();
                    if (idx >= 0 && idx < 8) {
                        aliveSlots[idx] = true;
                    }
                }
                float wallDmg = computeSkillDamage(scaledRatio(RATIO_PRISON_BOLT));
                for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, ringBox, this::isValidCombatTarget)) {
                    double dx = v.getX() - this.prisonCenter.x;
                    double dz = v.getZ() - this.prisonCenter.z;
                    double d = Math.hypot(dx, dz);
                    if (d >= 7.0D && d <= 8.6D) {
                        double ang = Math.atan2(dz, dx);
                        if (ang < 0.0D) {
                            ang += Math.PI * 2.0D;
                        }
                        int seg = Mth.floor(ang / (Math.PI * 2.0D / 8.0D)) & 7;
                        if (aliveSlots[seg] && aliveSlots[(seg + 1) & 7]) {
                            inflictHypostasisDamage(v, this, wallDmg, 0.42D, dx, dz);
                        }
                    }
                }
            }
            int strikeInterval = isEnragedPhase() ? 7 : 9;
            if (st % strikeInterval == 0) {
                Vec3 anchor = target != null ? target.position() : this.prisonCenter;
                Vec3 velLead = target != null ? target.getDeltaMovement().scale(5.5D) : Vec3.ZERO;
                double sx1 = anchor.x + velLead.x;
                double sz1 = anchor.z + velLead.z;
                HypostasisFxEntity.spawnDelayedStrike(this.level(), this, HypostasisElement.ELECTRO,
                        new Vec3(sx1, findGroundY(sx1, anchor.y, sz1), sz1), 2.05F, scaledRatio(RATIO_PRISON_BOLT));
                double ang2 = this.random.nextDouble() * Math.PI * 2.0D;
                double r2 = 1.8D + this.random.nextDouble() * 4.5D;
                double sx2 = this.prisonCenter.x + Math.cos(ang2) * r2;
                double sz2 = this.prisonCenter.z + Math.sin(ang2) * r2;
                HypostasisFxEntity.spawnDelayedStrike(this.level(), this, HypostasisElement.ELECTRO,
                        new Vec3(sx2, findGroundY(sx2, anchor.y, sz2), sz2), 1.85F, scaledRatio(RATIO_PRISON_BOLT));
            }
        } else if (st == 93) {
            this.entityData.set(CORE_EXPOSED, false);
        } else if (st >= 102) {
            enterGuardCruise(10);
        }
    }

    // 雷潮波纹（Tremors，72 刻 = 3.6s）：贴地旋转穹顶阵精准对拍 4~5 轮向外翻滚跃动的 3D 雷壳小方块波浪（75% ATK 雷伤）。
    private void tickThunderTide(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (st == 10 || st == 21 || st == 32 || st == 43 || (isEnragedPhase() && st == 54)) {
            double gy = findGroundY(this.getX(), this.getY(), this.getZ());
            this.playSound(SoundEvents.AMETHYST_BLOCK_RESONATE, 1.3F, 0.95F);
            HypostasisFxEntity.spawnElectroCubeWave(this.level(), this,
                    new Vec3(this.getX(), gy, this.getZ()), 15.0F, 12, scaledRatio(RATIO_TREMORS));
            if (target != null) {
                Vec3 muzzle = this.position().add(0.0D, 1.6D, 0.0D);
                Vec3 vel = target.getEyePosition().subtract(muzzle).normalize().scale(1.00D);
                HypostasisFxEntity.spawnProjectile(this.level(), this, HypostasisElement.ELECTRO,
                        muzzle, vel, target, scaledRatio(RATIO_SHARD));
            }
        }
        if (st >= 72) {
            enterCoreExposureWindow();
        }
    }

    // 雷晶投射（Electro Crystal Projection，64 刻 = 3.2s）：
    // 腾空展开竖直菱形阵且施放期间核心暴露，第 14/24/34/44 刻对称两两发射共 4 轮追踪雷晶弹（25% ATK 雷伤）。
    private void tickShardBarrage(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (target != null) {
            faceEntitySmooth(target, 28.0F);
        }
        if (st == 10) {
            this.entityData.set(CORE_EXPOSED, true);
        }
        int waveIdx = switch (st) {
            case 14 -> 0;
            case 24 -> 1;
            case 34 -> 2;
            case 44 -> 3;
            default -> -1;
        };
        if (waveIdx >= 0 && target != null) {
            this.playSound(SoundEvents.AMETHYST_CLUSTER_PLACE, 1.05F, 1.40F);
            Vec3 fwd = getForwardFlat();
            Vec3 right = new Vec3(-fwd.z, 0.0D, fwd.x);
            double[] latOff = {0.55D, 1.35D, 1.35D, 0.55D};
            double[] heightOff = {3.55D, 2.75D, 1.95D, 1.25D};
            for (int side = -1; side <= 1; side += 2) {
                Vec3 muzzle = this.position()
                        .add(right.scale(side * latOff[waveIdx]))
                        .add(0.0D, heightOff[waveIdx], 0.0D)
                        .add(fwd.scale(0.65D));
                Vec3 vel = target.getEyePosition().subtract(muzzle).normalize().scale(1.12D);
                HypostasisFxEntity.spawnProjectile(this.level(), this, HypostasisElement.ELECTRO,
                        muzzle, vel, target, scaledRatio(RATIO_SHARD));
            }
            if (isEnragedPhase()) {
                Vec3 centerMuzzle = this.position().add(0.0D, 2.4D, 0.0D).add(fwd.scale(0.8D));
                Vec3 vel = target.getEyePosition().subtract(centerMuzzle).normalize().scale(1.18D);
                HypostasisFxEntity.spawnProjectile(this.level(), this, HypostasisElement.ELECTRO,
                        centerMuzzle, vel, target, scaledRatio(RATIO_SHARD));
            }
        }
        if (st == 54) {
            this.entityData.set(CORE_EXPOSED, false);
        } else if (st >= 64) {
            enterCoreExposureWindow();
        }
    }

    // ==================== 濒死复苏棱镜机制（5% 触发，15 秒限时，15%/35%/50% 精准回血） ====================

    @Override
    protected boolean canTriggerRevivalPhase() {
        return this.destroyedPrismsTotal < 3;
    }

    @Override
    protected void startRevivalPhase() {
        // 对照 Wiki：复苏开始时瞬移回场地中央（若绑定了祭坛中心）
        if (this.arenaHomePos != null) {
            double hx = this.arenaHomePos.getX() + 0.5D;
            double hz = this.arenaHomePos.getZ() + 0.5D;
            double hy = findGroundY(hx, this.arenaHomePos.getY(), hz);
            HypostasisFxEntity.spawnBlinkTrail(this.level(), HypostasisElement.ELECTRO,
                    this.position().add(0.0D, 1.2D, 0.0D), new Vec3(hx, hy + 1.2D, hz));
            this.moveTo(hx, hy, hz, this.getYRot(), 0.0F);
        }

        int remaining = Math.max(1, 3 - this.destroyedPrismsTotal);
        int dur = GenshinHypostasesConfig.REVIVAL_DURATION_TICKS.get();
        switchState(STATE_REVIVAL, dur, "revival_dormant", true, false);
        this.entityData.set(MECHANISM_BAR_RATIO, remaining / 3.0F);
        this.playSound(SoundEvents.BEACON_ACTIVATE, 1.4F, 0.85F);
        broadcastHintToPlayers(Component.translatable("message.genshin_hypostases.electro_revival_start")
                .withStyle(HypostasisElement.ELECTRO.chatColor));

        for (int i = 0; i < remaining; i++) {
            double ang = (Math.PI * 2.0D * i) / remaining;
            double px = this.getX() + Math.cos(ang) * 5.8D;
            double pz = this.getZ() + Math.sin(ang) * 5.8D;
            double py = findGroundY(px, this.getY(), pz) + 0.8D;
            RevivalPrismEntity prism = new RevivalPrismEntity(ModRegistry.REVIVAL_PRISM.get(), this.level());
            prism.moveTo(px, py, pz, 0.0F, 0.0F);
            prism.bindOwner(this, dur);
            this.level().addFreshEntity(prism);
        }
    }

    public void onPrismDestroyed(UUID prismUuid) {
        if (!this.countedDestroyedPrisms.add(prismUuid)) {
            return;
        }
        this.destroyedPrismsTotal = Math.min(3, this.destroyedPrismsTotal + 1);
        int left = 3 - this.destroyedPrismsTotal;
        this.entityData.set(MECHANISM_BAR_RATIO, left / 3.0F);
        if (left <= 0) {
            finishPermanentDefeat();
        }
    }

    @Override
    protected void tickRevivalPhase(int stateTick) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y * 0.5D, 0.0D);
        if (stateTick % 45 == 0) {
            double gy = findGroundY(this.getX(), this.getY(), this.getZ());
            HypostasisFxEntity.spawnExpandingWave(this.level(), this, HypostasisElement.ELECTRO,
                    new Vec3(this.getX(), gy, this.getZ()), 8.5F, scaledRatio(RATIO_SHARD));
        }
        if (stateTick >= this.stateMaxTicks) {
            List<RevivalPrismEntity> surviving = this.level().getEntitiesOfClass(RevivalPrismEntity.class,
                    this.getBoundingBox().inflate(24.0D), p -> p.isAlive() && p.getOwnerId() == this.getId());
            int count = surviving.size();
            for (RevivalPrismEntity p : surviving) {
                p.discard();
            }
            if (count <= 0 || this.destroyedPrismsTotal >= 3) {
                finishPermanentDefeat();
            } else {
                // 严格按原神 Wiki 复苏比例：吸收 1 / 2 / 3 枚复苏棱晶分别回复 15% / 35% / 50% 最大生命值。
                float healRatio = switch (count) {
                    case 1 -> 0.15F;
                    case 2 -> 0.35F;
                    default -> 0.50F;
                };
                this.setHealth(Math.min(this.getMaxHealth(), Math.max(this.getHealth(), this.getMaxHealth() * healRatio)));
                this.entityData.set(MECHANISM_BAR_RATIO, -1.0F);
                this.playSound(SoundEvents.BEACON_POWER_SELECT, 1.3F, 1.1F);
                HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.ELECTRO, this.position().add(0.0D, 1.25D, 0.0D), 2.4F);
                enterGuardCruise(10);
            }
        }
    }

    @Override
    public void addAdditionalSaveData(CompoundTag compound) {
        super.addAdditionalSaveData(compound);
        compound.putInt("DestroyedPrismsTotal", this.destroyedPrismsTotal);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag compound) {
        super.readAdditionalSaveData(compound);
        this.destroyedPrismsTotal = compound.getInt("DestroyedPrismsTotal");
    }
}
