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

// 无相之风（代号：贝特 Beth）：严格还原原神 BWIKI 全套技能、风场与高空风晶球机制。
// 技能包含：风蝶合翼斩、高天真空风暴（持续牵引吸附+巨型风压爆发）、呼啸龙卷阵（消散遗留风场与高空风晶球）、风晶虹吸脉冲。
// 濒死复苏：生成上升气流风场与 4 枚高空风晶球，玩家借风场腾空吃掉全部风晶球即可彻底击破。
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
        List<ElementalConstructEntity> fieldOrbs = findActiveWindOrbs(24.0D);
        int pick;
        if (!fieldOrbs.isEmpty() && this.skillCursor % 2 == 1) {
            pick = STATE_ORB_ABSORB_PULSE;
        } else {
            int[] pool = {STATE_BUTTERFLY_CLAP, STATE_VACUUM_STORM, STATE_TORNADO_SUMMON, STATE_BUTTERFLY_CLAP};
            pick = pool[this.skillCursor % pool.length];
        }
        this.skillCursor++;

        switch (pick) {
            case STATE_BUTTERFLY_CLAP -> switchState(STATE_BUTTERFLY_CLAP, 60, "butterfly_clap", false, false);
            case STATE_VACUUM_STORM -> switchState(STATE_VACUUM_STORM, 90, "vacuum_storm", false, false);
            case STATE_TORNADO_SUMMON -> switchState(STATE_TORNADO_SUMMON, 76, "tornado_summon", false, false);
            default -> {
                this.absorbedOrbPulses = 1;
                switchState(STATE_ORB_ABSORB_PULSE, 80, "orb_absorb_pulse", false, false);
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
            case STATE_VACUUM_STORM -> tickVacuumStorm(st);
            case STATE_TORNADO_SUMMON -> tickTornadoSummon(st, target);
            case STATE_ORB_ABSORB_PULSE -> tickOrbAbsorbPulse(st);
            default -> enterCoreExposureWindow();
        }
    }

    // 风蝶合翼：第 20 刻扇形五道风刃齐射，第 42 刻双翼重拍掀起环形冲击风浪
    private void tickButterflyClap(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (target != null && st < 36) {
            faceEntitySmooth(target, 22.0F);
        }
        if (st == 20) {
            this.playSound(SoundEvents.BREEZE_SHOOT, 1.25F, 1.05F);
            float baseYaw = this.getYRot();
            Vec3 muzzle = this.position().add(0.0D, 1.45D, 0.0D);
            for (int i = -2; i <= 2; i++) {
                float rad = (baseYaw + i * 14.0F) * Mth.DEG_TO_RAD;
                Vec3 dir = new Vec3(-Mth.sin(rad), 0.02D, Mth.cos(rad)).normalize().scale(0.85D);
                HypostasisFxEntity.spawnProjectile(this.level(), this, HypostasisElement.ANEMO,
                        muzzle, dir, null, GenshinHypostasesConfig.PROJECTILE_SKILL_MULTIPLIER.get());
            }
            dealAreaSkillDamage(this.position().add(getForwardFlat().scale(2.4D)), 3.5D,
                    GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get(), 0.42D);
        } else if (st == 42) {
            double gy = findGroundY(this.getX(), this.getY(), this.getZ());
            this.playSound(SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), 1.2F, 0.9F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.ANEMO, this.position().add(0.0D, 1.3D, 0.0D), 1.85F);
            HypostasisFxEntity.spawnExpandingWave(this.level(), this, HypostasisElement.ANEMO,
                    new Vec3(this.getX(), gy, this.getZ()), 11.5F, GenshinHypostasesConfig.HEAVY_SKILL_MULTIPLIER.get());
        } else if (st >= 60) {
            enterCoreExposureWindow();
        }
    }

    // 真空风暴：第 12..66 刻强风向心牵引，第 70 刻释放高倍率风压大爆破
    private void tickVacuumStorm(int st) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (st == 12) {
            this.playSound(SoundEvents.BREEZE_INHALE, 1.35F, 0.85F);
        }
        if (st >= 12 && st <= 66) {
            AABB pullBox = this.getBoundingBox().inflate(14.0D, 4.0D, 14.0D);
            for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, pullBox, this::isValidCombatTarget)) {
                Vec3 toCenter = this.position().subtract(v.position());
                double dist = Math.hypot(toCenter.x, toCenter.z);
                if (dist > 1.3D && dist <= 14.0D) {
                    Vec3 pull = new Vec3(toCenter.x, 0.0D, toCenter.z).normalize().scale(0.095D);
                    v.setDeltaMovement(v.getDeltaMovement().add(pull));
                    v.hurtMarked = true;
                }
            }
        } else if (st == 70) {
            this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 1.15F, 1.25F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.ANEMO, this.position().add(0.0D, 1.35D, 0.0D), 2.4F);
            dealAreaSkillDamage(this.position(), 6.2D, GenshinHypostasesConfig.ULTIMATE_SKILL_MULTIPLIER.get(), 0.56D);
            double gy = findGroundY(this.getX(), this.getY(), this.getZ());
            HypostasisFxEntity.spawnUpwardWindField(this.level(), new Vec3(this.getX(), gy, this.getZ()), 240);
            ElementalConstructEntity.spawnAnemoWindOrb(this.level(), this, new Vec3(this.getX(), gy + 4.0D, this.getZ()), 260);
        } else if (st >= 90) {
            enterCoreExposureWindow();
        }
    }

    // 呼啸龙卷阵：连续召唤三道巡游龙卷风，龙卷消散时自动在半空遗留风晶球与上升风场
    private void tickTornadoSummon(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (st == 16 || st == 28 || st == 40) {
            int idx = (st - 16) / 12;
            double ang = (Math.PI * 2.0D * idx) / 3.0D + this.random.nextDouble() * 0.4D;
            double sx = this.getX() + Math.cos(ang) * 3.0D;
            double sz = this.getZ() + Math.sin(ang) * 3.0D;
            double sy = findGroundY(sx, this.getY(), sz);
            Vec3 drift = target != null
                    ? new Vec3(target.getX() - sx, 0.0D, target.getZ() - sz).normalize().scale(0.11D)
                    : new Vec3(Math.cos(ang + 0.8D), 0.0D, Math.sin(ang + 0.8D)).scale(0.11D);
            this.playSound(SoundEvents.BREEZE_IDLE_AIR, 1.2F, 0.9F);
            HypostasisFxEntity.spawnMovingTornado(this.level(), this, new Vec3(sx, sy, sz), drift, 105);
        } else if (st >= 76) {
            enterCoreExposureWindow();
        }
    }

    // 风晶虹吸脉冲：吸收场上残留的风晶球转化为多段全屏扩散风浪
    private void tickOrbAbsorbPulse(int st) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (st == 18) {
            List<ElementalConstructEntity> orbs = findActiveWindOrbs(26.0D);
            int taken = 0;
            for (ElementalConstructEntity orb : orbs) {
                HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.ANEMO, orb.position(), 1.0F);
                orb.discard();
                taken++;
                if (taken >= 3) {
                    break;
                }
            }
            this.absorbedOrbPulses = Math.max(1, taken);
            this.playSound(SoundEvents.BEACON_POWER_SELECT, 1.2F, 1.35F);
        } else if ((st == 34 && this.absorbedOrbPulses >= 1)
                || (st == 48 && this.absorbedOrbPulses >= 2)
                || (st == 62 && this.absorbedOrbPulses >= 3)) {
            double gy = findGroundY(this.getX(), this.getY(), this.getZ());
            this.playSound(SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), 1.2F, 1.05F);
            HypostasisFxEntity.spawnExpandingWave(this.level(), this, HypostasisElement.ANEMO,
                    new Vec3(this.getX(), gy, this.getZ()), 14.5F, GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get());
        } else if (st >= 80) {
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
            double ox = this.getX() + Math.cos(ang) * 6.0D;
            double oz = this.getZ() + Math.sin(ang) * 6.0D;
            double gy = findGroundY(ox, this.getY(), oz);
            HypostasisFxEntity.spawnUpwardWindField(this.level(), new Vec3(ox, gy, oz), dur);
            ElementalConstructEntity.spawnAnemoWindOrb(this.level(), this, new Vec3(ox, gy + 4.1D, oz), dur + 15);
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
                this.setHealth(Math.max(12.0F, this.getMaxHealth() * (0.125F * surviving)));
                this.entityData.set(MECHANISM_BAR_RATIO, -1.0F);
                this.playSound(SoundEvents.BEACON_POWER_SELECT, 1.3F, 1.2F);
                enterGuardCruise(24);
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
