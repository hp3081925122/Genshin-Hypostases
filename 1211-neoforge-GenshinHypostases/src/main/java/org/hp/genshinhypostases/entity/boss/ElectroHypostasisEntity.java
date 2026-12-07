package org.hp.genshinhypostases.entity.boss;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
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

// 无相之雷（代号：阿莱夫 Aleph）：高密度压制版 BWIKI 全套技能与复苏棱镜分裂机制。
// 技能包含：高速突进猜拳三连（裂地雷拳·双交叉X雷刃·镇压双雷潮）、二段折返螺旋钻冲、变速反转四向激光阵+外圈天雷、高密落雷划地为牢、交错雷潮弹幕、环形浮游雷棱齐射。
public final class ElectroHypostasisEntity extends AbstractHypostasisEntity {
    public static final int STATE_RPS_COMBO = 10;
    public static final int STATE_DRILL_CHARGE = 11;
    public static final int STATE_LASER_ARRAY = 12;
    public static final int STATE_THUNDER_PRISON = 13;
    public static final int STATE_THUNDER_TIDE = 14;
    public static final int STATE_SHARD_BARRAGE = 15;

    private static final EntityDataAccessor<Float> LASER_START_YAW =
            SynchedEntityData.defineId(ElectroHypostasisEntity.class, EntityDataSerializers.FLOAT);

    private Vec3 drillDirection = Vec3.ZERO;
    private Vec3 prisonCenter = Vec3.ZERO;
    private final Set<Integer> chargeHitIds = new HashSet<>();
    private final Set<UUID> countedDestroyedPrisms = new HashSet<>();
    private int destroyedPrismsTotal = 0;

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

    public boolean isFiringRotatingLasers() {
        return getStateId() == STATE_LASER_ARRAY && getStateTick() >= 14 && getStateTick() <= 106;
    }

    public float getCurrentLaserAngleDegrees(float partialTick) {
        float elapsed = Math.max(0.0F, (getStateTick() + partialTick) - 14.0F);
        float speed = isEnragedPhase() ? 3.35F : 2.70F;
        if (isEnragedPhase() && elapsed > 48.0F) {
            // 狂暴二阶段激光扫过半程后猛然反转旋转方向，封杀无脑单向绕圈！
            float firstHalf = 48.0F * speed;
            return this.entityData.get(LASER_START_YAW) + firstHalf - (elapsed - 48.0F) * (speed * 1.12F);
        }
        return this.entityData.get(LASER_START_YAW) + elapsed * speed;
    }

    @Override
    protected void selectAndStartNextSkill(LivingEntity target, double distSqr) {
        int pick;
        if (isEnragedPhase()) {
            int[] pool = {STATE_RPS_COMBO, STATE_DRILL_CHARGE, STATE_LASER_ARRAY, STATE_THUNDER_PRISON, STATE_SHARD_BARRAGE, STATE_THUNDER_TIDE};
            pick = pool[this.skillCursor % pool.length];
        } else if (distSqr <= 42.0D) {
            int[] pool = {STATE_RPS_COMBO, STATE_THUNDER_TIDE, STATE_DRILL_CHARGE, STATE_LASER_ARRAY};
            pick = pool[this.skillCursor % pool.length];
        } else {
            int[] pool = {STATE_DRILL_CHARGE, STATE_SHARD_BARRAGE, STATE_THUNDER_PRISON, STATE_RPS_COMBO};
            pick = pool[this.skillCursor % pool.length];
        }
        this.skillCursor++;

        switch (pick) {
            case STATE_RPS_COMBO -> {
                if (distSqr > 36.0D) {
                    performElementalBlinkTowards(target, 3.8D);
                }
                switchState(STATE_RPS_COMBO, 56, "rps_combo", false, false);
            }
            case STATE_DRILL_CHARGE -> {
                this.drillDirection = horizontalDirTo(target);
                this.chargeHitIds.clear();
                switchState(STATE_DRILL_CHARGE, isEnragedPhase() ? 54 : 36, "drill_charge", false, false);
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
            default -> switchState(STATE_SHARD_BARRAGE, 54, "shard_barrage", false, false);
        }
    }

    @Override
    protected void tickActiveSkill(int stateId, int st, @Nullable LivingEntity target) {
        switch (stateId) {
            case STATE_RPS_COMBO -> tickRpsCombo(st, target);
            case STATE_DRILL_CHARGE -> tickDrillCharge(st, target);
            case STATE_LASER_ARRAY -> tickLaserArray(st, target);
            case STATE_THUNDER_PRISON -> tickThunderPrison(st, target);
            case STATE_THUNDER_TIDE -> tickThunderTide(st, target);
            case STATE_SHARD_BARRAGE -> tickShardBarrage(st, target);
            default -> enterCoreExposureWindow();
        }
    }

    // 高速突进猜拳三连：第 11 刻石头奔雷拳 -> 第 28 刻剪刀 X 型双交叉月牙斩+雷刃 -> 第 46 刻布掌镇压双雷潮+四方天雷
    private void tickRpsCombo(int st, @Nullable LivingEntity target) {
        if (target != null && (st < 9 || (st > 15 && st < 25) || (st > 33 && st < 43))) {
            faceEntitySmooth(target, 34.0F);
            Vec3 step = horizontalDirTo(target).scale(0.38D);
            this.setDeltaMovement(step.x, this.getDeltaMovement().y, step.z);
        } else {
            this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        }

        if (st == 11) {
            Vec3 fwd = getForwardFlat();
            Vec3 hitPos = this.position().add(fwd.scale(2.3D));
            this.playSound(SoundEvents.ANVIL_LAND, 0.95F, 0.95F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.ELECTRO, hitPos.add(0.0D, 0.9D, 0.0D), 1.55F);
            HypostasisFxEntity.spawnSlashArc(this.level(), HypostasisElement.ELECTRO, this.position().add(0.0D, 1.1D, 0.0D), 3.4F, this.getYRot(), 0.0F, 115.0F);
            dealAreaSkillDamage(hitPos, 3.8D, GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get(), 0.38D);
            // 石头重拳震出前方连环奔雷地刺
            for (int d = 4; d <= 8; d += 2) {
                Vec3 sp = this.position().add(fwd.scale(d));
                double gy = findGroundY(sp.x, sp.y, sp.z);
                HypostasisFxEntity.spawnDelayedStrike(this.level(), this, HypostasisElement.ELECTRO,
                        new Vec3(sp.x, gy, sp.z), 1.8F, GenshinHypostasesConfig.LIGHT_SKILL_MULTIPLIER.get());
            }
        } else if (st == 28) {
            Vec3 hitPos = this.position().add(getForwardFlat().scale(2.7D));
            this.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.35F, 0.72F);
            Vec3 arcOrigin = this.position().add(0.0D, 1.25D, 0.0D);
            // 剪刀 X 型双交叉雷电月牙刀光！
            HypostasisFxEntity.spawnSlashArc(this.level(), HypostasisElement.ELECTRO, arcOrigin, 4.4F, this.getYRot(), 32.0F, 145.0F);
            HypostasisFxEntity.spawnSlashArc(this.level(), HypostasisElement.ELECTRO, arcOrigin, 4.4F, this.getYRot(), -32.0F, 145.0F);
            dealAreaSkillDamage(hitPos, 4.4D, GenshinHypostasesConfig.HEAVY_SKILL_MULTIPLIER.get(), 0.42D);
            for (int i = -1; i <= 1; i++) {
                float rad = (this.getYRot() + i * 16.0F) * Mth.DEG_TO_RAD;
                Vec3 dir = new Vec3(-Mth.sin(rad), 0.0D, Mth.cos(rad)).scale(1.12D);
                HypostasisFxEntity.spawnProjectile(this.level(), this, HypostasisElement.ELECTRO,
                        arcOrigin, dir, null, GenshinHypostasesConfig.PROJECTILE_SKILL_MULTIPLIER.get());
            }
        } else if (st == 46) {
            Vec3 hitPos = this.position().add(getForwardFlat().scale(2.5D));
            double gy = findGroundY(hitPos.x, hitPos.y, hitPos.z);
            this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 1.1F, 1.15F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.ELECTRO, hitPos.add(0.0D, 0.6D, 0.0D), 2.25F);
            HypostasisFxEntity.spawnExpandingWave(this.level(), this, HypostasisElement.ELECTRO,
                    new Vec3(hitPos.x, gy, hitPos.z), 9.5F, GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get());
            dealAreaSkillDamage(hitPos, 4.8D, GenshinHypostasesConfig.HEAVY_SKILL_MULTIPLIER.get(), 0.50D);
            if (isEnragedPhase() && target != null) {
                double tgy = findGroundY(target.getX(), target.getY(), target.getZ());
                HypostasisFxEntity.spawnDelayedStrike(this.level(), this, HypostasisElement.ELECTRO,
                        new Vec3(target.getX(), tgy, target.getZ()), 2.2F, GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get());
            }
        } else if (st >= 56) {
            enterCoreExposureWindow();
        }
    }

    // 钻头螺旋极速冲锋：沿途留下雷暴裂隙，狂暴二阶段自动急停二段折返追杀！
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
        } else if (st <= 28 || (isEnragedPhase() && st >= 33 && st <= 48)) {
            if (st == 33) {
                this.chargeHitIds.clear();
                if (target != null) {
                    faceEntitySmooth(target, 120.0F);
                    this.drillDirection = horizontalDirTo(target);
                } else {
                    this.drillDirection = this.drillDirection.scale(-1.0D);
                }
                this.playSound(SoundEvents.TRIDENT_RIPTIDE_3.value(), 1.25F, 1.15F);
            }
            Vec3 vel = this.drillDirection.scale(0.96D);
            this.setDeltaMovement(vel.x, this.getDeltaMovement().y * 0.5D, vel.z);
            if (st % 4 == 0) {
                double gy = findGroundY(this.getX(), this.getY(), this.getZ());
                HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.ELECTRO, new Vec3(this.getX(), gy + 0.8D, this.getZ()), 0.9F);
                if (isEnragedPhase() && st % 8 == 0) {
                    HypostasisFxEntity.spawnDelayedStrike(this.level(), this, HypostasisElement.ELECTRO,
                            new Vec3(this.getX(), gy, this.getZ()), 1.85F, GenshinHypostasesConfig.LIGHT_SKILL_MULTIPLIER.get());
                }
            }
            float dmg = computeSkillDamage(GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get());
            for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(1.35D), this::isValidCombatTarget)) {
                if (this.chargeHitIds.add(v.getId())) {
                    inflictHypostasisDamage(v, this, dmg, 0.46D, -this.drillDirection.x, -this.drillDirection.z);
                }
            }
        } else {
            this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
            if (st >= this.stateMaxTicks) {
                enterCoreExposureWindow();
            }
        }
    }

    // 四向旋转激光阵：内圈 2.55 格暴露核心可博弈贪刀，外圈同步落雷封路，收招猛然合拢夹击内圈！
    private void tickLaserArray(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (st == 14) {
            this.entityData.set(CORE_EXPOSED, true);
            this.playSound(SoundEvents.BEACON_ACTIVATE, 1.35F, 1.2F);
        } else if (st > 14 && st <= 106) {
            if (isEnragedPhase() && st == 62) {
                this.playSound(SoundEvents.TRIDENT_THUNDER.value(), 0.9F, 1.4F);
            }
            if (st % 16 == 0 && target != null && this.distanceToSqr(target) > 9.0D) {
                double gy = findGroundY(target.getX(), target.getY(), target.getZ());
                HypostasisFxEntity.spawnDelayedStrike(this.level(), this, HypostasisElement.ELECTRO,
                        new Vec3(target.getX(), gy, target.getZ()), 1.9F, GenshinHypostasesConfig.LIGHT_SKILL_MULTIPLIER.get());
            }
            if (st % 4 == 0) {
                float baseDeg = getCurrentLaserAngleDegrees(0.0F);
                Vec3 origin = this.position().add(0.0D, 1.15D, 0.0D);
                float dmg = computeSkillDamage(GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get());
                AABB arena = this.getBoundingBox().inflate(16.5D, 3.0D, 16.5D);
                for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, arena, this::isValidCombatTarget)) {
                    Vec3 toV = v.position().add(0.0D, v.getBbHeight() * 0.45D, 0.0D).subtract(origin);
                    double flatDist = Math.hypot(toV.x, toV.z);
                    if (flatDist < 2.50D || flatDist > 16.0D || Math.abs(toV.y) > 2.3D) {
                        continue;
                    }
                    boolean hitBeam = false;
                    for (int arm = 0; arm < 4; arm++) {
                        float rad = (baseDeg + arm * 90.0F) * Mth.DEG_TO_RAD;
                        Vec3 dir = new Vec3(-Mth.sin(rad), 0.0D, Mth.cos(rad));
                        double proj = toV.x * dir.x + toV.z * dir.z;
                        if (proj > 2.35D && proj <= 16.0D) {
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
                        inflictHypostasisDamage(v, this, dmg, 0.32D, origin.x - v.getX(), origin.z - v.getZ());
                    }
                }
            }
        } else if (st == 107) {
            this.entityData.set(CORE_EXPOSED, false);
            this.playSound(SoundEvents.BEACON_DEACTIVATE, 1.15F, 1.25F);
        } else if (st == 111) {
            this.playSound(SoundEvents.ANVIL_LAND, 1.1F, 0.85F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.ELECTRO, this.position().add(0.0D, 1.2D, 0.0D), 2.1F);
            dealAreaSkillDamage(this.position(), 3.2D, GenshinHypostasesConfig.HEAVY_SKILL_MULTIPLIER.get(), 0.50D);
        } else if (st >= 120) {
            enterCoreExposureWindow(48);
        }
    }

    // 划地为牢：八方雷柱光幕封锁 + 高频双点预判天雷轰炸！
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
                pillar.setup(this.getId(), i, 92);
                this.level().addFreshEntity(pillar);
            }
            double cgy = findGroundY(this.prisonCenter.x, this.prisonCenter.y, this.prisonCenter.z);
            HypostasisFxEntity.spawnHazardZone(this.level(), this, HypostasisElement.ELECTRO,
                    new Vec3(this.prisonCenter.x, cgy, this.prisonCenter.z), 7.6F, 90, 0.35D);
            this.playSound(SoundEvents.LIGHTNING_BOLT_THUNDER, 1.0F, 1.25F);
        } else if (st == 12) {
            this.entityData.set(CORE_EXPOSED, true);
        } else if (st > 12 && st <= 92) {
            if (st % 8 == 0) {
                AABB ringBox = new AABB(this.prisonCenter.x - 9.0D, this.prisonCenter.y - 2.0D, this.prisonCenter.z - 9.0D,
                        this.prisonCenter.x + 9.0D, this.prisonCenter.y + 4.0D, this.prisonCenter.z + 9.0D);
                float wallDmg = computeSkillDamage(GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get());
                for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, ringBox, this::isValidCombatTarget)) {
                    double d = Math.hypot(v.getX() - this.prisonCenter.x, v.getZ() - this.prisonCenter.z);
                    if (d >= 7.0D && d <= 8.6D) {
                        // 强行把妄图冲出雷牢的敌人电回牢笼中心！
                        inflictHypostasisDamage(v, this, wallDmg, 0.45D, v.getX() - this.prisonCenter.x, v.getZ() - this.prisonCenter.z);
                    }
                }
            }
            int strikeInterval = isEnragedPhase() ? 6 : 8;
            if (st % strikeInterval == 0) {
                Vec3 anchor = target != null ? target.position() : this.prisonCenter;
                Vec3 velLead = target != null ? target.getDeltaMovement().scale(6.0D) : Vec3.ZERO;
                double sx1 = anchor.x + velLead.x;
                double sz1 = anchor.z + velLead.z;
                HypostasisFxEntity.spawnDelayedStrike(this.level(), this, HypostasisElement.ELECTRO,
                        new Vec3(sx1, findGroundY(sx1, anchor.y, sz1), sz1), 2.1F, GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get());
                double ang2 = this.random.nextDouble() * Math.PI * 2.0D;
                double r2 = 1.8D + this.random.nextDouble() * 4.5D;
                double sx2 = this.prisonCenter.x + Math.cos(ang2) * r2;
                double sz2 = this.prisonCenter.z + Math.sin(ang2) * r2;
                HypostasisFxEntity.spawnDelayedStrike(this.level(), this, HypostasisElement.ELECTRO,
                        new Vec3(sx2, findGroundY(sx2, anchor.y, sz2), sz2), 1.9F, GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get());
            }
        } else if (st == 94) {
            this.entityData.set(CORE_EXPOSED, false);
        } else if (st >= 102) {
            enterGuardCruise(10);
        }
    }

    // 雷潮脉冲：高频连发 4~5 道扩散雷潮并伴随浮游雷弹点射
    private void tickThunderTide(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (st == 10) {
            this.entityData.set(CORE_EXPOSED, true);
        }
        if (st == 10 || st == 21 || st == 32 || st == 43 || (isEnragedPhase() && st == 54)) {
            double gy = findGroundY(this.getX(), this.getY(), this.getZ());
            this.playSound(SoundEvents.AMETHYST_BLOCK_RESONATE, 1.3F, 0.95F);
            HypostasisFxEntity.spawnExpandingWave(this.level(), this, HypostasisElement.ELECTRO,
                    new Vec3(this.getX(), gy, this.getZ()), 15.0F, GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get());
            if (target != null) {
                Vec3 muzzle = this.position().add(0.0D, 2.2D, 0.0D);
                Vec3 vel = target.getEyePosition().subtract(muzzle).normalize().scale(1.02D);
                HypostasisFxEntity.spawnProjectile(this.level(), this, HypostasisElement.ELECTRO,
                        muzzle, vel, target, GenshinHypostasesConfig.PROJECTILE_SKILL_MULTIPLIER.get());
            }
        }
        if (st == 64) {
            this.entityData.set(CORE_EXPOSED, false);
        } else if (st >= 72) {
            enterCoreExposureWindow();
        }
    }

    // 环形浮游雷棱齐射：每 4 刻同时齐射 3 枚弧线高速追踪雷晶（彻底告别单颗慢弹！）
    private void tickShardBarrage(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (target != null) {
            faceEntitySmooth(target, 28.0F);
        }
        if (st >= 8 && st <= 44 && st % 4 == 0 && target != null) {
            this.playSound(SoundEvents.AMETHYST_CLUSTER_PLACE, 1.0F, 1.45F);
            int volley = isEnragedPhase() ? 3 : 2;
            for (int i = 0; i < volley; i++) {
                double ringAng = (st * 0.35D) + (Math.PI * 2.0D * i) / volley;
                Vec3 muzzle = this.position().add(Math.cos(ringAng) * 1.65D, 2.0D + (i % 2) * 0.45D, Math.sin(ringAng) * 1.65D);
                Vec3 spread = new Vec3((this.random.nextDouble() - 0.5D) * 0.14D, (this.random.nextDouble() - 0.5D) * 0.08D, (this.random.nextDouble() - 0.5D) * 0.14D);
                Vec3 vel = target.getEyePosition().subtract(muzzle).normalize().add(spread).normalize().scale(1.10D);
                HypostasisFxEntity.spawnProjectile(this.level(), this, HypostasisElement.ELECTRO,
                        muzzle, vel, target, GenshinHypostasesConfig.PROJECTILE_SKILL_MULTIPLIER.get());
            }
        }
        if (st >= 54) {
            enterCoreExposureWindow();
        }
    }

    // ==================== 濒死复苏棱镜机制 ====================

    @Override
    protected boolean canTriggerRevivalPhase() {
        return this.destroyedPrismsTotal < 3;
    }

    @Override
    protected void startRevivalPhase() {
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
        // 复苏期间棱镜释放自卫电脉冲击环干扰站桩
        if (stateTick % 35 == 0) {
            double gy = findGroundY(this.getX(), this.getY(), this.getZ());
            HypostasisFxEntity.spawnExpandingWave(this.level(), this, HypostasisElement.ELECTRO,
                    new Vec3(this.getX(), gy, this.getZ()), 9.0F, GenshinHypostasesConfig.LIGHT_SKILL_MULTIPLIER.get() * 0.65D);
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
                float healRatio = 0.20F * count;
                this.setHealth(Math.max(20.0F, this.getMaxHealth() * healRatio));
                this.entityData.set(MECHANISM_BAR_RATIO, -1.0F);
                this.playSound(SoundEvents.BEACON_POWER_SELECT, 1.3F, 1.1F);
                enterGuardCruise(8);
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
