package org.hp.genshinhypostases.entity.boss;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.hp.genshinhypostases.GenshinHypostasesConfig;
import org.hp.genshinhypostases.HypostasisElement;
import org.hp.genshinhypostases.ModRegistry;
import org.hp.genshinhypostases.entity.AbstractHypostasisEntity;
import org.hp.genshinhypostases.entity.sub.ElementalConstructEntity;
import org.hp.genshinhypostases.entity.sub.HypostasisFxEntity;
import org.jetbrains.annotations.Nullable;

// 无相之风（代号：贝特 Beth）：高密度压制版 BWIKI 全套技能、风场与高空风晶球机制。
// 技能包含：风蝶双连月牙风暴斩（宽幅新月剑气+9道高速风刃+双层爆裂风浪）、强力向心真空风暴（内吸风晶弹幕+全屏飓风大爆破）、四龙卷围猎阵（同步点射风刃）、风晶虹吸连环风暴。
public final class AnemoHypostasisEntity extends AbstractHypostasisEntity {
    public static final int STATE_BUTTERFLY_CLAP = 10;
    public static final int STATE_VACUUM_STORM = 11;
    public static final int STATE_TORNADO_SUMMON = 12;
    public static final int STATE_ORB_ABSORB_PULSE = 13;

    private int absorbedOrbPulses = 1;
    private int collectedRevivalOrbsTotal = 0;
    private final Set<UUID> countedRevivalOrbs = new HashSet<>();

    public AnemoHypostasisEntity(EntityType<? extends AnemoHypostasisEntity> type, Level level) {
        super(type, level, HypostasisElement.ANEMO);
    }

    @Override
    public HypostasisElement getElement() {
        return HypostasisElement.ANEMO;
    }

    @Override
    public String getModelName() {
        return "anemo_hypostasis";
    }

    @Override
    public Item getTrophyDropItem() {
        return ModRegistry.HURRICANE_SEED.get();
    }

    @Override
    protected void selectAndStartNextSkill(LivingEntity target, double distSqr) {
        List<ElementalConstructEntity> fieldOrbs = findActiveWindOrbs(26.0D);
        int pick;
        if (!fieldOrbs.isEmpty() && this.skillCursor % 2 == 1) {
            pick = STATE_ORB_ABSORB_PULSE;
        } else {
            int[] pool = {STATE_BUTTERFLY_CLAP, STATE_VACUUM_STORM, STATE_TORNADO_SUMMON, STATE_BUTTERFLY_CLAP};
            pick = pool[this.skillCursor % pool.length];
        }
        this.skillCursor++;

        switch (pick) {
            case STATE_BUTTERFLY_CLAP -> switchState(STATE_BUTTERFLY_CLAP, 48, "butterfly_clap", false, false);
            case STATE_VACUUM_STORM -> switchState(STATE_VACUUM_STORM, 78, "vacuum_storm", false, false);
            case STATE_TORNADO_SUMMON -> switchState(STATE_TORNADO_SUMMON, 62, "tornado_summon", false, false);
            default -> {
                this.absorbedOrbPulses = 2;
                switchState(STATE_ORB_ABSORB_PULSE, 68, "orb_absorb_pulse", false, false);
            }
        }
    }

    private List<ElementalConstructEntity> findActiveWindOrbs(double radius) {
        return this.level().getEntitiesOfClass(ElementalConstructEntity.class,
                this.getBoundingBox().inflate(radius),
                e -> e.isAlive() && e.getOwnerId() == this.getId()
                        && e.getConstructType() == ElementalConstructEntity.TYPE_ANEMO_WIND_ORB);
    }

    @Override
    protected void tickActiveSkill(int stateId, int st, @Nullable LivingEntity target) {
        switch (stateId) {
            case STATE_BUTTERFLY_CLAP -> tickButterflyClap(st, target);
            case STATE_VACUUM_STORM -> tickVacuumStorm(st, target);
            case STATE_TORNADO_SUMMON -> tickTornadoSummon(st, target);
            case STATE_ORB_ABSORB_PULSE -> tickOrbAbsorbPulse(st, target);
            default -> enterCoreExposureWindow();
        }
    }

    // 风蝶双连风暴斩：第 14 刻挥出巨幅青翠新月风弧+7~9道高速风刃，第 32 刻双翼合拍爆发巨型疾风气浪与追踪风压！
    private void tickButterflyClap(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (target != null && st < 30) {
            faceEntitySmooth(target, 32.0F);
        }
        if (st == 14) {
            this.playSound(SoundEvents.BREEZE_SHOOT, 1.35F, 1.05F);
            float baseYaw = this.getYRot();
            Vec3 muzzle = this.position().add(0.0D, 1.45D, 0.0D);
            HypostasisFxEntity.spawnSlashArc(this.level(), HypostasisElement.ANEMO, muzzle, 4.8F, baseYaw, 10.0F, 160.0F);
            int halfCount = isEnragedPhase() ? 4 : 3;
            for (int i = -halfCount; i <= halfCount; i++) {
                float rad = (baseYaw + i * 11.5F) * Mth.DEG_TO_RAD;
                Vec3 dir = new Vec3(-Mth.sin(rad), 0.01D, Mth.cos(rad)).normalize().scale(1.16D);
                HypostasisFxEntity.spawnProjectile(this.level(), this, HypostasisElement.ANEMO,
                        muzzle, dir, null, GenshinHypostasesConfig.PROJECTILE_SKILL_MULTIPLIER.get(), 1.15F);
            }
            dealAreaSkillDamage(this.position().add(getForwardFlat().scale(2.6D)), 4.2D,
                    GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get(), 0.44D);
        } else if (st == 32) {
            double gy = findGroundY(this.getX(), this.getY(), this.getZ());
            this.playSound(SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), 1.3F, 0.9F);
            Vec3 center = this.position().add(0.0D, 1.3D, 0.0D);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.ANEMO, center, 2.15F);
            HypostasisFxEntity.spawnSlashArc(this.level(), HypostasisElement.ANEMO, center, 4.5F, this.getYRot(), -12.0F, 170.0F);
            HypostasisFxEntity.spawnExpandingWave(this.level(), this, HypostasisElement.ANEMO,
                    new Vec3(this.getX(), gy, this.getZ()), 13.5F, GenshinHypostasesConfig.HEAVY_SKILL_MULTIPLIER.get());
            if (target != null) {
                double tgy = findGroundY(target.getX(), target.getY(), target.getZ());
                HypostasisFxEntity.spawnDelayedStrike(this.level(), this, HypostasisElement.ANEMO,
                        new Vec3(target.getX(), tgy, target.getZ()), 2.3F, GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get());
            }
        } else if (st >= 48) {
            enterCoreExposureWindow();
        }
    }

    // 高天真空风暴：强风向心牵引 + 外圈向内切割风晶弹 + 第 60 刻巨型飓风大爆破与全屏冲击波！
    private void tickVacuumStorm(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (st == 8) {
            this.playSound(SoundEvents.BREEZE_INHALE, 1.4F, 0.85F);
        }
        if (st >= 8 && st <= 56) {
            AABB pullBox = this.getBoundingBox().inflate(15.5D, 5.0D, 15.5D);
            double pullPower = isEnragedPhase() ? 0.185D : 0.150D;
            for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, pullBox, this::isValidCombatTarget)) {
                Vec3 toCenter = this.position().subtract(v.position());
                double dist = Math.hypot(toCenter.x, toCenter.z);
                if (dist > 1.2D && dist <= 15.5D) {
                    Vec3 pull = new Vec3(toCenter.x, 0.0D, toCenter.z).normalize().scale(pullPower);
                    v.setDeltaMovement(v.getDeltaMovement().add(pull));
                    v.hurtMarked = true;
                }
            }
            if (st % 10 == 0) {
                for (int k = 0; k < 3; k++) {
                    double ang = (st * 0.25D) + (Math.PI * 2.0D * k) / 3.0D;
                    Vec3 start = this.position().add(Math.cos(ang) * 10.5D, 1.2D, Math.sin(ang) * 10.5D);
                    Vec3 inward = this.position().add(0.0D, 1.1D, 0.0D).subtract(start).normalize().scale(0.88D);
                    HypostasisFxEntity.spawnProjectile(this.level(), this, HypostasisElement.ANEMO,
                            start, inward, null, GenshinHypostasesConfig.PROJECTILE_SKILL_MULTIPLIER.get());
                }
            }
        } else if (st == 60) {
            double gy = findGroundY(this.getX(), this.getY(), this.getZ());
            this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 1.3F, 1.2F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.ANEMO, this.position().add(0.0D, 1.35D, 0.0D), 3.0F);
            dealAreaSkillDamage(this.position(), 7.4D, GenshinHypostasesConfig.ULTIMATE_SKILL_MULTIPLIER.get(), 0.56D);
            HypostasisFxEntity.spawnExpandingWave(this.level(), this, HypostasisElement.ANEMO,
                    new Vec3(this.getX(), gy, this.getZ()), 16.0F, GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get());
            HypostasisFxEntity.spawnUpwardWindField(this.level(), new Vec3(this.getX(), gy, this.getZ()), 220);
            ElementalConstructEntity.spawnAnemoWindOrb(this.level(), this, new Vec3(this.getX(), gy + 4.0D, this.getZ()), 240);
        } else if (st >= 78) {
            enterCoreExposureWindow();
        }
    }

    // 呼啸四龙卷围猎阵：极速召唤 4~5 道高速追踪龙卷风，同时本体连射追踪风晶！
    private void tickTornadoSummon(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (st == 10 || st == 18 || st == 26 || st == 34 || (isEnragedPhase() && st == 42)) {
            int idx = (st - 10) / 8;
            double ang = (Math.PI * 2.0D * idx) / (isEnragedPhase() ? 5.0D : 4.0D) + this.random.nextDouble() * 0.3D;
            double sx = this.getX() + Math.cos(ang) * 3.5D;
            double sz = this.getZ() + Math.sin(ang) * 3.5D;
            double sy = findGroundY(sx, this.getY(), sz);
            Vec3 drift = target != null
                    ? new Vec3(target.getX() - sx, 0.0D, target.getZ() - sz).normalize().scale(0.19D)
                    : new Vec3(Math.cos(ang + 0.8D), 0.0D, Math.sin(ang + 0.8D)).scale(0.19D);
            this.playSound(SoundEvents.BREEZE_IDLE_AIR, 1.25F, 0.95F);
            HypostasisFxEntity.spawnMovingTornado(this.level(), this, new Vec3(sx, sy, sz), drift, 105);
            if (target != null) {
                Vec3 muzzle = this.position().add(0.0D, 1.8D, 0.0D);
                Vec3 vel = target.getEyePosition().subtract(muzzle).normalize().scale(1.08D);
                HypostasisFxEntity.spawnProjectile(this.level(), this, HypostasisElement.ANEMO,
                        muzzle, vel, target, GenshinHypostasesConfig.PROJECTILE_SKILL_MULTIPLIER.get());
            }
        } else if (st >= 62) {
            enterCoreExposureWindow();
        }
    }

    // 风晶虹吸脉冲：吸收风晶球连续爆发高速全屏风浪与追踪风爆柱
    private void tickOrbAbsorbPulse(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (st == 12) {
            List<ElementalConstructEntity> orbs = findActiveWindOrbs(28.0D);
            int taken = 0;
            for (ElementalConstructEntity orb : orbs) {
                HypostasisFxEntity.spawnBlinkTrail(this.level(), HypostasisElement.ANEMO, orb.position(), this.position().add(0.0D, 1.4D, 0.0D));
                orb.discard();
                taken++;
                if (taken >= 3) {
                    break;
                }
            }
            this.absorbedOrbPulses = Math.max(2, taken);
            this.playSound(SoundEvents.BEACON_POWER_SELECT, 1.3F, 1.35F);
        } else if ((st == 24 && this.absorbedOrbPulses >= 1)
                || (st == 38 && this.absorbedOrbPulses >= 2)
                || (st == 52 && this.absorbedOrbPulses >= 3)) {
            double gy = findGroundY(this.getX(), this.getY(), this.getZ());
            this.playSound(SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), 1.3F, 1.05F);
            HypostasisFxEntity.spawnExpandingWave(this.level(), this, HypostasisElement.ANEMO,
                    new Vec3(this.getX(), gy, this.getZ()), 16.0F, GenshinHypostasesConfig.HEAVY_SKILL_MULTIPLIER.get());
            if (target != null) {
                double tgy = findGroundY(target.getX(), target.getY(), target.getZ());
                HypostasisFxEntity.spawnDelayedStrike(this.level(), this, HypostasisElement.ANEMO,
                        new Vec3(target.getX(), tgy, target.getZ()), 2.4F, GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get());
            }
        } else if (st >= 68) {
            enterCoreExposureWindow();
        }
    }

    // ==================== 濒死高空风晶球与风场复苏机制 ====================

    @Override
    protected boolean canTriggerRevivalPhase() {
        return this.collectedRevivalOrbsTotal < 4;
    }

    @Override
    protected void startRevivalPhase() {
        int remaining = Math.max(1, 4 - this.collectedRevivalOrbsTotal);
        int dur = GenshinHypostasesConfig.REVIVAL_DURATION_TICKS.get();
        switchState(STATE_REVIVAL, dur, "revival_dormant", true, false);
        this.entityData.set(MECHANISM_BAR_RATIO, remaining / 4.0F);
        this.playSound(SoundEvents.BREEZE_INHALE, 1.4F, 1.1F);
        broadcastHintToPlayers(Component.translatable("message.genshin_hypostases.anemo_revival_start")
                .withStyle(HypostasisElement.ANEMO.chatColor));

        double centerGy = findGroundY(this.getX(), this.getY(), this.getZ());
        HypostasisFxEntity.spawnUpwardWindField(this.level(), new Vec3(this.getX(), centerGy, this.getZ()), dur);

        for (int i = 0; i < remaining; i++) {
            double ang = (Math.PI * 2.0D * i) / remaining + 0.35D;
            double ox = this.getX() + Math.cos(ang) * 6.5D;
            double oz = this.getZ() + Math.sin(ang) * 6.5D;
            double gy = findGroundY(ox, this.getY(), oz);
            HypostasisFxEntity.spawnUpwardWindField(this.level(), new Vec3(ox, gy, oz), dur);
            ElementalConstructEntity.spawnAnemoWindOrb(this.level(), this, new Vec3(ox, gy + 4.3D, oz), dur + 15);
        }
    }

    public void onWindOrbCollectedByPlayer(UUID orbUuid) {
        if (!isInRevivalPhase() || !this.countedRevivalOrbs.add(orbUuid)) {
            return;
        }
        this.collectedRevivalOrbsTotal = Math.min(4, this.collectedRevivalOrbsTotal + 1);
        int left = 4 - this.collectedRevivalOrbsTotal;
        this.entityData.set(MECHANISM_BAR_RATIO, left / 4.0F);
        if (left <= 0) {
            finishPermanentDefeat();
        }
    }

    @Override
    protected void tickRevivalPhase(int stateTick) {
        this.setDeltaMovement(0.0D, 0.0D, 0.0D);
        if (stateTick >= this.stateMaxTicks) {
            List<ElementalConstructEntity> leftOrbs = findActiveWindOrbs(30.0D);
            int surviving = leftOrbs.size();
            for (ElementalConstructEntity orb : leftOrbs) {
                orb.discard();
            }
            if (surviving <= 0 || this.collectedRevivalOrbsTotal >= 4) {
                finishPermanentDefeat();
            } else {
                this.setHealth(Math.max(20.0F, this.getMaxHealth() * (0.16F * surviving)));
                this.entityData.set(MECHANISM_BAR_RATIO, -1.0F);
                this.playSound(SoundEvents.BEACON_POWER_SELECT, 1.3F, 1.2F);
                enterGuardCruise(8);
            }
        }
    }

    @Override
    public void addAdditionalSaveData(CompoundTag compound) {
        super.addAdditionalSaveData(compound);
        compound.putInt("CollectedRevivalOrbsTotal", this.collectedRevivalOrbsTotal);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag compound) {
        super.readAdditionalSaveData(compound);
        this.collectedRevivalOrbsTotal = compound.getInt("CollectedRevivalOrbsTotal");
    }
}
