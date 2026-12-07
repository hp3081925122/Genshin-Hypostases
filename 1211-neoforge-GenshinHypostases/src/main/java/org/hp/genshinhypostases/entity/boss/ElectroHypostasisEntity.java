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

// 无相之雷（代号：阿莱夫 Aleph）：严格还原原神 BWIKI 全套技能与复苏棱镜分裂机制。
// 技能包含：猜拳三连（石头·剪刀·布）、钻头螺旋突进、四向旋转激光阵（内圈暴露核心+收束合拢夹击）、划地为牢（八方雷柱光墙+落雷）、雷潮同心脉冲浪、追踪雷晶弹幕。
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
        return getStateId() == STATE_LASER_ARRAY && getStateTick() >= 16 && getStateTick() <= 112;
    }

    public float getCurrentLaserAngleDegrees(float partialTick) {
        float elapsed = Math.max(0.0F, (getStateTick() + partialTick) - 16.0F);
        return this.entityData.get(LASER_START_YAW) + elapsed * 2.15F;
    }

    @Override
    protected void selectAndStartNextSkill(LivingEntity target, double distSqr) {
        int pick;
        if (isEnragedPhase()) {
            int[] pool = {STATE_RPS_COMBO, STATE_LASER_ARRAY, STATE_THUNDER_PRISON, STATE_THUNDER_TIDE, STATE_DRILL_CHARGE, STATE_SHARD_BARRAGE};
            pick = pool[this.skillCursor % pool.length];
        } else if (distSqr <= 36.0D) {
            int[] pool = {STATE_RPS_COMBO, STATE_THUNDER_TIDE, STATE_LASER_ARRAY, STATE_DRILL_CHARGE};
            pick = pool[this.skillCursor % pool.length];
        } else {
            int[] pool = {STATE_DRILL_CHARGE, STATE_SHARD_BARRAGE, STATE_THUNDER_PRISON, STATE_LASER_ARRAY};
            pick = pool[this.skillCursor % pool.length];
        }
        this.skillCursor++;

        switch (pick) {
            case STATE_RPS_COMBO -> switchState(STATE_RPS_COMBO, 70, "rps_combo", false, false);
            case STATE_DRILL_CHARGE -> {
                this.drillDirection = horizontalDirTo(target);
                this.chargeHitIds.clear();
                switchState(STATE_DRILL_CHARGE, 44, "drill_charge", false, false);
            }
            case STATE_LASER_ARRAY -> {
                this.entityData.set(LASER_START_YAW, this.getYRot());
                switchState(STATE_LASER_ARRAY, 130, "laser_array", false, false);
            }
            case STATE_THUNDER_PRISON -> {
                this.prisonCenter = target.position();
                switchState(STATE_THUNDER_PRISON, 110, "thunder_prison", false, false);
            }
            case STATE_THUNDER_TIDE -> switchState(STATE_THUNDER_TIDE, 84, "thunder_tide", false, false);
            default -> switchState(STATE_SHARD_BARRAGE, 72, "shard_barrage", false, false);
        }
    }

    @Override
    protected void tickActiveSkill(int stateId, int st, @Nullable LivingEntity target) {
        switch (stateId) {
            case STATE_RPS_COMBO -> tickRpsCombo(st, target);
            case STATE_DRILL_CHARGE -> tickDrillCharge(st, target);
            case STATE_LASER_ARRAY -> tickLaserArray(st);
            case STATE_THUNDER_PRISON -> tickThunderPrison(st, target);
            case STATE_THUNDER_TIDE -> tickThunderTide(st);
            case STATE_SHARD_BARRAGE -> tickShardBarrage(st, target);
            default -> enterCoreExposureWindow();
        }
    }

    // 猜拳三连：第 14 刻石头重拳 -> 第 36 刻剪刀交叉斩 -> 第 60 刻布掌镇压
    private void tickRpsCombo(int st, @Nullable LivingEntity target) {
        if (target != null && (st < 10 || (st > 20 && st < 30) || (st > 42 && st < 54))) {
            faceEntitySmooth(target, 22.0F);
            Vec3 step = horizontalDirTo(target).scale(0.20D);
            this.setDeltaMovement(step.x, this.getDeltaMovement().y, step.z);
        } else {
            this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        }

        if (st == 14) {
            Vec3 hitPos = this.position().add(getForwardFlat().scale(2.1D));
            this.playSound(SoundEvents.ANVIL_LAND, 0.85F, 0.9F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.ELECTRO, hitPos.add(0.0D, 0.9D, 0.0D), 1.35F);
            dealAreaSkillDamage(hitPos, 3.3D, GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get(), 0.36D);
        } else if (st == 36) {
            Vec3 hitPos = this.position().add(getForwardFlat().scale(2.5D));
            this.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.2F, 0.75F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.ELECTRO, hitPos.add(0.0D, 1.1D, 0.0D), 1.55F);
            dealAreaSkillDamage(hitPos, 3.8D, GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get(), 0.40D);
        } else if (st == 60) {
            Vec3 hitPos = this.position().add(getForwardFlat().scale(2.4D));
            this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 0.95F, 1.15F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.ELECTRO, hitPos.add(0.0D, 0.5D, 0.0D), 1.9F);
            HypostasisFxEntity.spawnExpandingWave(this.level(), this, HypostasisElement.ELECTRO,
                    new Vec3(hitPos.x, findGroundY(hitPos.x, hitPos.y, hitPos.z), hitPos.z),
                    6.5F, GenshinHypostasesConfig.LIGHT_SKILL_MULTIPLIER.get());
            dealAreaSkillDamage(hitPos, 4.4D, GenshinHypostasesConfig.HEAVY_SKILL_MULTIPLIER.get(), 0.48D);
        } else if (st >= 70) {
            enterCoreExposureWindow();
        }
    }

    // 钻头螺旋冲锋：蓄力锁定方向后高速直线突进
    private void tickDrillCharge(int st, @Nullable LivingEntity target) {
        if (st <= 12) {
            if (target != null) {
                faceEntitySmooth(target, 25.0F);
                this.drillDirection = horizontalDirTo(target);
            }
            this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
            if (st == 12) {
                this.playSound(SoundEvents.TRIDENT_RIPTIDE_3.value(), 1.15F, 0.95F);
            }
        } else if (st <= 34) {
            Vec3 vel = this.drillDirection.scale(0.72D);
            this.setDeltaMovement(vel.x, this.getDeltaMovement().y * 0.5D, vel.z);
            float dmg = computeSkillDamage(GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get());
            for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(1.15D), this::isValidCombatTarget)) {
                if (this.chargeHitIds.add(v.getId())) {
                    if (v.hurt(this.damageSources().mobAttack(this), dmg)) {
                        applyControlledKnockback(v, 0.45D, -this.drillDirection.x, -this.drillDirection.z);
                    }
                }
            }
        } else {
            this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
            if (st >= 44) {
                enterCoreExposureWindow();
            }
        }
    }

    // 四向旋转激光阵：内圈 2.55 格安全区且暴露核心供近战贪刀，第 117 刻外壳合拢夹击内圈贪刀者！
    private void tickLaserArray(int st) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (st == 16) {
            this.entityData.set(CORE_EXPOSED, true);
            this.playSound(SoundEvents.BEACON_ACTIVATE, 1.3F, 1.2F);
        } else if (st >= 16 && st <= 112) {
            if (st % 6 == 0) {
                float baseDeg = getCurrentLaserAngleDegrees(0.0F);
                Vec3 origin = this.position().add(0.0D, 1.15D, 0.0D);
                float dmg = computeSkillDamage(GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get());
                AABB arena = this.getBoundingBox().inflate(16.5D, 3.0D, 16.5D);
                for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, arena, this::isValidCombatTarget)) {
                    Vec3 toV = v.position().add(0.0D, v.getBbHeight() * 0.45D, 0.0D).subtract(origin);
                    double flatDist = Math.hypot(toV.x, toV.z);
                    if (flatDist < 2.55D || flatDist > 16.0D || Math.abs(toV.y) > 2.2D) {
                        continue;
                    }
                    boolean hitBeam = false;
                    for (int arm = 0; arm < 4; arm++) {
                        float rad = (baseDeg + arm * 90.0F) * Mth.DEG_TO_RAD;
                        Vec3 dir = new Vec3(-Mth.sin(rad), 0.0D, Mth.cos(rad));
                        double proj = toV.x * dir.x + toV.z * dir.z;
                        if (proj > 2.4D && proj <= 16.0D) {
                            double perp = Math.abs(toV.x * dir.z - toV.z * dir.x);
                            if (perp <= 0.88D) {
                                HitResult clip = this.level().clip(new ClipContext(origin, origin.add(dir.scale(proj)),
                                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
                                if (clip.getType() == HitResult.Type.MISS) {
                                    hitBeam = true;
                                    break;
                                }
                            }
                        }
                    }
                    if (hitBeam && v.hurt(this.damageSources().indirectMagic(this, this), dmg)) {
                        applyControlledKnockback(v, 0.30D, origin.x - v.getX(), origin.z - v.getZ());
                    }
                }
            }
        } else if (st == 113) {
            this.entityData.set(CORE_EXPOSED, false);
            this.playSound(SoundEvents.BEACON_DEACTIVATE, 1.1F, 1.2F);
        } else if (st == 117) {
            // 外壳猛然收束合拢夹击内圈未撤离的玩家！
            this.playSound(SoundEvents.ANVIL_LAND, 1.0F, 0.85F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.ELECTRO, this.position().add(0.0D, 1.2D, 0.0D), 1.8F);
            dealAreaSkillDamage(this.position(), 2.85D, GenshinHypostasesConfig.HEAVY_SKILL_MULTIPLIER.get(), 0.48D);
        } else if (st >= 130) {
            enterCoreExposureWindow(65);
        }
    }

    // 划地为牢：八方雷柱围成八边形光幕雷牢并持续降下预警落雷，期间中心核心暴露
    private void tickThunderPrison(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (st == 6) {
            if (target != null) {
                this.prisonCenter = target.position();
            } else {
                this.prisonCenter = this.position();
            }
            for (int i = 0; i < 8; i++) {
                double ang = (Math.PI * 2.0D * i) / 8.0D;
                double px = this.prisonCenter.x + Math.cos(ang) * 7.8D;
                double pz = this.prisonCenter.z + Math.sin(ang) * 7.8D;
                double py = findGroundY(px, this.prisonCenter.y, pz);
                ElectroPrisonPillarEntity pillar = new ElectroPrisonPillarEntity(ModRegistry.ELECTRO_PILLAR.get(), this.level());
                pillar.moveTo(px, py, pz, (float) (ang * Mth.RAD_TO_DEG), 0.0F);
                pillar.setup(this.getId(), i, 98);
                this.level().addFreshEntity(pillar);
            }
            this.playSound(SoundEvents.LIGHTNING_BOLT_THUNDER, 0.9F, 1.25F);
        } else if (st == 14) {
            this.entityData.set(CORE_EXPOSED, true);
        } else if (st > 14 && st <= 98) {
            // 触碰八边形雷幕边界电击伤害
            if (st % 10 == 0) {
                AABB ringBox = new AABB(this.prisonCenter.x - 9.0D, this.prisonCenter.y - 2.0D, this.prisonCenter.z - 9.0D,
                        this.prisonCenter.x + 9.0D, this.prisonCenter.y + 4.0D, this.prisonCenter.z + 9.0D);
                float wallDmg = computeSkillDamage(GenshinHypostasesConfig.LIGHT_SKILL_MULTIPLIER.get());
                for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, ringBox, this::isValidCombatTarget)) {
                    double d = Math.hypot(v.getX() - this.prisonCenter.x, v.getZ() - this.prisonCenter.z);
                    if (d >= 7.1D && d <= 8.4D) {
                        if (v.hurt(this.damageSources().indirectMagic(this, this), wallDmg)) {
                            applyControlledKnockback(v, 0.35D, v.getX() - this.prisonCenter.x, v.getZ() - this.prisonCenter.z);
                        }
                    }
                }
            }
            // 雷牢内部周期性降下预警天雷
            if (st % 14 == 0) {
                Vec3 strikePos = target != null ? target.position() : this.prisonCenter;
                double sx = strikePos.x + (this.random.nextDouble() - 0.5D) * 2.2D;
                double sz = strikePos.z + (this.random.nextDouble() - 0.5D) * 2.2D;
                double sy = findGroundY(sx, strikePos.y, sz);
                HypostasisFxEntity.spawnDelayedStrike(this.level(), this, HypostasisElement.ELECTRO,
                        new Vec3(sx, sy, sz), 2.1F, GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get());
            }
        } else if (st == 100) {
            this.entityData.set(CORE_EXPOSED, false);
        } else if (st >= 110) {
            enterGuardCruise(28);
        }
    }

    // 雷潮脉冲：外壳环绕起伏，向四周连续发射可跳跃躲避的环形雷电地面浪潮，期间中心暴露核心
    private void tickThunderTide(int st) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (st == 12) {
            this.entityData.set(CORE_EXPOSED, true);
        }
        if (st == 14 || st == 28 || st == 42 || st == 56 || (isEnragedPhase() && st == 70)) {
            double gy = findGroundY(this.getX(), this.getY(), this.getZ());
            this.playSound(SoundEvents.AMETHYST_BLOCK_RESONATE, 1.2F, 0.95F);
            HypostasisFxEntity.spawnExpandingWave(this.level(), this, HypostasisElement.ELECTRO,
                    new Vec3(this.getX(), gy, this.getZ()), 14.0F, GenshinHypostasesConfig.LIGHT_SKILL_MULTIPLIER.get());
        }
        if (st == 74) {
            this.entityData.set(CORE_EXPOSED, false);
        } else if (st >= 84) {
            enterCoreExposureWindow(55);
        }
    }

    // 浮空雷晶连射弹幕
    private void tickShardBarrage(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (target != null) {
            faceEntitySmooth(target, 20.0F);
        }
        if (st >= 12 && st <= 54 && st % 6 == 0 && target != null) {
            Vec3 muzzle = this.position().add(0.0D, 2.0D, 0.0D)
                    .add((this.random.nextDouble() - 0.5D) * 1.4D, (this.random.nextDouble() - 0.5D) * 0.6D, (this.random.nextDouble() - 0.5D) * 1.4D);
            Vec3 vel = target.getEyePosition().subtract(muzzle).normalize().scale(0.82D);
            this.playSound(SoundEvents.AMETHYST_CLUSTER_PLACE, 0.9F, 1.45F);
            HypostasisFxEntity.spawnProjectile(this.level(), this, HypostasisElement.ELECTRO,
                    muzzle, vel, target, GenshinHypostasesConfig.PROJECTILE_SKILL_MULTIPLIER.get());
        }
        if (st >= 72) {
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
            double px = this.getX() + Math.cos(ang) * 5.2D;
            double pz = this.getZ() + Math.sin(ang) * 5.2D;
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
                float healRatio = 0.167F * count;
                this.setHealth(Math.max(10.0F, this.getMaxHealth() * healRatio));
                this.entityData.set(MECHANISM_BAR_RATIO, -1.0F);
                this.playSound(SoundEvents.BEACON_POWER_SELECT, 1.3F, 1.1F);
                enterGuardCruise(25);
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
