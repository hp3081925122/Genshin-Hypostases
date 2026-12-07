package org.hp.genshinhypostases.entity.boss;

import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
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
import org.hp.genshinhypostases.entity.sub.DendroPithEntity;
import org.hp.genshinhypostases.entity.sub.HypostasisFxEntity;
import org.jetbrains.annotations.Nullable;

// 无相之草（代号：扎因 Zayin）：高密度压制版 BWIKI「三段翠芒剑气荆棘鞭 + 高速三连跳溅刺毒藤球（遇火焚毁破招）+ 弹幕收缩荆棘笼 + 20连爆裂毒孢子 + 愈疗草芯净化」。
public final class DendroHypostasisEntity extends AbstractHypostasisEntity {
    public static final int STATE_VINE_WHIP_COMBO = 10;
    public static final int STATE_THORN_BALL_BOUNCE = 11;
    public static final int STATE_ARBOREAL_RING = 12;
    public static final int STATE_SPORE_VOLLEY = 13;

    private static final EntityDataAccessor<Float> CONTRACTING_RING_RADIUS =
            SynchedEntityData.defineId(DendroHypostasisEntity.class, EntityDataSerializers.FLOAT);

    private Vec3 bounceDir = Vec3.ZERO;
    private float purificationProgress = 0.0F;

    public DendroHypostasisEntity(EntityType<? extends DendroHypostasisEntity> type, Level level) {
        super(type, level, HypostasisElement.DENDRO);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(CONTRACTING_RING_RADIUS, -1.0F);
    }

    @Override
    public HypostasisElement getElement() {
        return HypostasisElement.DENDRO;
    }

    @Override
    public String getModelName() {
        return "dendro_hypostasis";
    }

    @Override
    public Item getTrophyDropItem() {
        return ModRegistry.QUELLED_CREEPER.get();
    }

    public float getContractingRingRadius() {
        return this.entityData.get(CONTRACTING_RING_RADIUS);
    }

    @Override
    protected Component getCustomMechanismBossBarTitle() {
        return Component.translatable("bossbar.genshin_hypostases.dendro_purify",
                this.getDisplayName(), Math.round(this.purificationProgress * 100.0F));
    }

    @Override
    protected boolean handleSpecialElementalHit(DamageSource source, float amount, @Nullable HypostasisElement incomingElement) {
        // 玩家在藤球弹跳期间用火元素主动破招：烈焰瞬间焚毁外壳并奖励长达 110 刻的瘫痪核心暴露！
        if (getStateId() == STATE_THORN_BALL_BOUNCE && incomingElement == HypostasisElement.PYRO) {
            this.setDeltaMovement(0.0D, 0.0D, 0.0D);
            this.playSound(SoundEvents.FIRECHARGE_USE, 1.35F, 1.05F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.PYRO, this.position().add(0.0D, 1.2D, 0.0D), 2.3F);
            broadcastHintToPlayers(Component.translatable("message.genshin_hypostases.dendro_ball_burned")
                    .withStyle(HypostasisElement.PYRO.chatColor));
            enterCoreExposureWindow(110);
            return true;
        }

        if (isInRevivalPhase() && incomingElement == HypostasisElement.DENDRO) {
            addPurificationProgress(0.085F);
            this.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.1F, 1.35F);
            return true;
        }
        return false;
    }

    @Override
    protected void selectAndStartNextSkill(LivingEntity target, double distSqr) {
        this.entityData.set(CONTRACTING_RING_RADIUS, -1.0F);
        int[] pool = distSqr <= 40.0D
                ? new int[]{STATE_VINE_WHIP_COMBO, STATE_ARBOREAL_RING, STATE_THORN_BALL_BOUNCE, STATE_SPORE_VOLLEY}
                : new int[]{STATE_THORN_BALL_BOUNCE, STATE_SPORE_VOLLEY, STATE_VINE_WHIP_COMBO, STATE_ARBOREAL_RING};
        int pick = pool[this.skillCursor % pool.length];
        this.skillCursor++;

        switch (pick) {
            case STATE_VINE_WHIP_COMBO -> {
                if (distSqr > 36.0D) {
                    performElementalBlinkTowards(target, 4.2D);
                }
                switchState(STATE_VINE_WHIP_COMBO, 58, "vine_whip_combo", false, false);
            }
            case STATE_THORN_BALL_BOUNCE -> {
                this.bounceDir = horizontalDirTo(target);
                switchState(STATE_THORN_BALL_BOUNCE, 64, "thorn_ball_bounce", false, false);
            }
            case STATE_ARBOREAL_RING -> {
                this.entityData.set(CONTRACTING_RING_RADIUS, 9.2F);
                switchState(STATE_ARBOREAL_RING, 84, "arboreal_ring", false, false);
            }
            default -> switchState(STATE_SPORE_VOLLEY, 50, "spore_volley", false, false);
        }
    }

    @Override
    protected void tickActiveSkill(int stateId, int st, @Nullable LivingEntity target) {
        switch (stateId) {
            case STATE_VINE_WHIP_COMBO -> tickVineWhipCombo(st, target);
            case STATE_THORN_BALL_BOUNCE -> tickThornBallBounce(st, target);
            case STATE_ARBOREAL_RING -> tickArborealRing(st);
            case STATE_SPORE_VOLLEY -> tickSporeVolley(st, target);
            default -> enterCoreExposureWindow();
        }
    }

    // 疾速荆棘长鞭三段剑气：12刻纵深9格裂地藤刺+竖劈绿弧 -> 28刻5.2格超宽新月横扫 -> 45刻360度双螺旋风暴斩+八方毒叶镖！
    private void tickVineWhipCombo(int st, @Nullable LivingEntity target) {
        if (target != null && (st < 10 || (st > 16 && st < 26) || (st > 33 && st < 42))) {
            faceEntitySmooth(target, 34.0F);
            Vec3 step = horizontalDirTo(target).scale(0.32D);
            this.setDeltaMovement(step.x, this.getDeltaMovement().y, step.z);
        } else {
            this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        }

        if (st == 12) {
            this.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.3F, 0.9F);
            HypostasisFxEntity.spawnSlashArc(this.level(), HypostasisElement.DENDRO, this.position().add(0.0D, 1.3D, 0.0D),
                    4.2F, this.getYRot(), 76.0F, 145.0F);
            Vec3 fwd = getForwardFlat();
            for (int step = 2; step <= 8; step += 2) {
                Vec3 pt = this.position().add(fwd.scale(step));
                HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.DENDRO, pt.add(0.0D, 0.8D, 0.0D), 1.1F);
                dealAreaSkillDamage(pt, 2.5D, GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get(), 0.36D);
            }
        } else if (st == 28) {
            Vec3 front = this.position().add(getForwardFlat().scale(3.0D));
            this.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.35F, 0.78F);
            HypostasisFxEntity.spawnSlashArc(this.level(), HypostasisElement.DENDRO, this.position().add(0.0D, 1.2D, 0.0D),
                    5.2F, this.getYRot(), 6.0F, 175.0F);
            dealAreaSkillDamage(front, 4.8D, GenshinHypostasesConfig.HEAVY_SKILL_MULTIPLIER.get(), 0.44D);
        } else if (st == 45) {
            this.playSound(SoundEvents.PLAYER_ATTACK_STRONG, 1.35F, 0.8F);
            Vec3 c = this.position().add(0.0D, 1.15D, 0.0D);
            HypostasisFxEntity.spawnSlashArc(this.level(), HypostasisElement.DENDRO, c, 4.9F, this.getYRot(), 14.0F, 340.0F);
            HypostasisFxEntity.spawnSlashArc(this.level(), HypostasisElement.DENDRO, c, 4.5F, this.getYRot() + 180.0F, -14.0F, 340.0F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.DENDRO, c, 2.2F);
            dealAreaSkillDamage(this.position(), 5.1D, GenshinHypostasesConfig.HEAVY_SKILL_MULTIPLIER.get(), 0.50D);
            for (int k = 0; k < 8; k++) {
                double ang = (Math.PI * 2.0D * k) / 8.0D;
                HypostasisFxEntity.spawnProjectile(this.level(), this, HypostasisElement.DENDRO,
                        c, new Vec3(Math.cos(ang) * 0.98D, 0.0D, Math.sin(ang) * 0.98D),
                        null, GenshinHypostasesConfig.PROJECTILE_SKILL_MULTIPLIER.get());
            }
        } else if (st >= 58) {
            enterCoreExposureWindow();
        }
    }

    // 藤木刺球高速三连跳轰炸：每次落地溅射环形木刺并留下剧毒藤域（火元素可当场焚毁破招！）
    private void tickThornBallBounce(int st, @Nullable LivingEntity target) {
        if (st == 4 || st == 22 || st == 40) {
            if (target != null) {
                faceEntitySmooth(target, 65.0F);
                this.bounceDir = horizontalDirTo(target);
            }
            this.setDeltaMovement(this.bounceDir.x * 0.64D, 0.50D, this.bounceDir.z * 0.64D);
        } else if (st == 17 || st == 35 || st == 54) {
            this.setDeltaMovement(0.0D, 0.0D, 0.0D);
            boolean finalBounce = (st == 54);
            double gy = findGroundY(this.getX(), this.getY(), this.getZ());
            this.playSound(SoundEvents.WOOD_BREAK, 1.4F, finalBounce ? 0.75F : 0.95F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.DENDRO, new Vec3(this.getX(), gy + 0.6D, this.getZ()), finalBounce ? 2.4F : 1.6F);
            dealAreaSkillDamage(this.position(), finalBounce ? 5.2D : 3.9D,
                    finalBounce ? GenshinHypostasesConfig.HEAVY_SKILL_MULTIPLIER.get() : GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get(),
                    finalBounce ? 0.52D : 0.38D);
            HypostasisFxEntity.spawnHazardZone(this.level(), this, HypostasisElement.DENDRO,
                    new Vec3(this.getX(), gy, this.getZ()), 3.0F, 75, 0.42D);
            for (int k = 0; k < 6; k++) {
                double ang = (Math.PI * 2.0D * k) / 6.0D + st * 0.2D;
                HypostasisFxEntity.spawnProjectile(this.level(), this, HypostasisElement.DENDRO,
                        this.position().add(0.0D, 0.9D, 0.0D),
                        new Vec3(Math.cos(ang) * 0.92D, 0.04D, Math.sin(ang) * 0.92D),
                        null, GenshinHypostasesConfig.PROJECTILE_SKILL_MULTIPLIER.get());
            }
            if (finalBounce) {
                HypostasisFxEntity.spawnExpandingWave(this.level(), this, HypostasisElement.DENDRO,
                        new Vec3(this.getX(), gy, this.getZ()), 12.0F, GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get());
            }
        } else if (st >= 64) {
            enterCoreExposureWindow();
        }
    }

    // 森林荆棘收缩笼：外圈收拢绞杀 + 中心旋转孢子环形弹幕干扰输出！
    private void tickArborealRing(int st) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (st == 10) {
            this.entityData.set(CORE_EXPOSED, true);
            this.playSound(SoundEvents.CHERRY_WOOD_PLACE, 1.35F, 0.8F);
        }
        if (st >= 10 && st <= 72) {
            float progress = (st - 10) / 62.0F;
            float r = Mth.lerp(progress, 9.2F, 2.2F);
            this.entityData.set(CONTRACTING_RING_RADIUS, r);
            if (st % 8 == 0) {
                AABB box = this.getBoundingBox().inflate(r + 1.2D, 3.0D, r + 1.2D);
                float ringDmg = computeSkillDamage(GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get());
                for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, box, this::isValidCombatTarget)) {
                    double d = Math.hypot(v.getX() - this.getX(), v.getZ() - this.getZ());
                    if (Math.abs(d - r) <= 0.95D) {
                        inflictHypostasisDamage(v, this, ringDmg, 0.35D, v.getX() - this.getX(), v.getZ() - this.getZ());
                    }
                }
            }
            if (st % 16 == 0) {
                for (int k = 0; k < 4; k++) {
                    double ang = (st * 0.15D) + (Math.PI * 0.5D * k);
                    HypostasisFxEntity.spawnProjectile(this.level(), this, HypostasisElement.DENDRO,
                            this.position().add(0.0D, 1.5D, 0.0D),
                            new Vec3(Math.cos(ang) * 0.78D, 0.0D, Math.sin(ang) * 0.78D),
                            null, GenshinHypostasesConfig.PROJECTILE_SKILL_MULTIPLIER.get());
                }
            }
        } else if (st == 74) {
            this.entityData.set(CORE_EXPOSED, false);
            this.entityData.set(CONTRACTING_RING_RADIUS, -1.0F);
            this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 1.25F, 1.1F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.DENDRO, this.position().add(0.0D, 1.2D, 0.0D), 2.6F);
            dealAreaSkillDamage(this.position(), 4.3D, GenshinHypostasesConfig.ULTIMATE_SKILL_MULTIPLIER.get(), 0.54D);
        } else if (st >= 84) {
            this.entityData.set(CONTRACTING_RING_RADIUS, -1.0F);
            enterGuardCruise(8);
        }
    }

    // 4 轮 × 5 枚高爆溅射剧毒孢子簇齐射
    private void tickSporeVolley(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (target != null) {
            faceEntitySmooth(target, 28.0F);
        }
        if ((st == 10 || st == 18 || st == 26 || st == 34) && target != null) {
            this.playSound(SoundEvents.SPORE_BLOSSOM_PLACE, 1.35F, 1.1F);
            Vec3 muzzle = this.position().add(0.0D, 2.1D, 0.0D);
            int count = isEnragedPhase() ? 5 : 4;
            for (int i = 0; i < count; i++) {
                double ang = (Math.PI * 2.0D * i) / count + st * 0.2D;
                Vec3 offset = new Vec3(Math.cos(ang) * 1.1D, 0.15D, Math.sin(ang) * 1.1D);
                Vec3 vel = target.getEyePosition().add((i - count / 2.0D) * 0.55D, 0.0D, 0.0D)
                        .subtract(muzzle.add(offset)).normalize().scale(1.02D);
                HypostasisFxEntity.spawnProjectile(this.level(), this, HypostasisElement.DENDRO,
                        muzzle.add(offset), vel, target, GenshinHypostasesConfig.PROJECTILE_SKILL_MULTIPLIER.get(), 1.18F);
            }
        } else if (st >= 50) {
            enterCoreExposureWindow();
        }
    }

    // ==================== 濒亡愈疗草芯净化机制 ====================

    @Override
    protected boolean canTriggerRevivalPhase() {
        return this.purificationProgress < 0.999F;
    }

    @Override
    protected void startRevivalPhase() {
        this.entityData.set(CONTRACTING_RING_RADIUS, -1.0F);
        int dur = GenshinHypostasesConfig.REVIVAL_DURATION_TICKS.get() + 40;
        switchState(STATE_REVIVAL, dur, "revival_dormant", true, false);
        this.entityData.set(MECHANISM_BAR_RATIO, this.purificationProgress);
        this.playSound(SoundEvents.BEACON_ACTIVATE, 1.35F, 1.05F);
        broadcastHintToPlayers(Component.translatable("message.genshin_hypostases.dendro_revival_start")
                .withStyle(HypostasisElement.DENDRO.chatColor));

        for (int i = 0; i < 3; i++) {
            double ang = (Math.PI * 2.0D * i) / 3.0D + 0.5D;
            double px = this.getX() + Math.cos(ang) * 5.8D;
            double pz = this.getZ() + Math.sin(ang) * 5.8D;
            double py = findGroundY(px, this.getY(), pz);
            DendroPithEntity pith = new DendroPithEntity(ModRegistry.DENDRO_PITH.get(), this.level());
            pith.moveTo(px, py, pz, 0.0F, 0.0F);
            pith.bindOwner(this);
            this.level().addFreshEntity(pith);
        }
    }

    public void addPurificationProgress(float gain) {
        if (!isInRevivalPhase()) {
            return;
        }
        this.purificationProgress = Mth.clamp(this.purificationProgress + gain, 0.0F, 1.0F);
        this.entityData.set(MECHANISM_BAR_RATIO, this.purificationProgress);
        if (this.purificationProgress >= 0.999F) {
            discardArenaPiths();
            finishPermanentDefeat();
        }
    }

    private void discardArenaPiths() {
        List<DendroPithEntity> piths = this.level().getEntitiesOfClass(DendroPithEntity.class,
                this.getBoundingBox().inflate(28.0D), p -> p.isAlive() && p.resolveOwner() == this);
        for (DendroPithEntity p : piths) {
            p.discard();
        }
    }

    @Override
    protected void tickRevivalPhase(int stateTick) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y * 0.5D, 0.0D);
        // 净化阶段污浊核心周期性向外扩散浊草波干扰玩家，激励尽快用雷激化速通！
        if (stateTick % 40 == 0) {
            double gy = findGroundY(this.getX(), this.getY(), this.getZ());
            HypostasisFxEntity.spawnExpandingWave(this.level(), this, HypostasisElement.DENDRO,
                    new Vec3(this.getX(), gy, this.getZ()), 9.5F, GenshinHypostasesConfig.LIGHT_SKILL_MULTIPLIER.get() * 0.6D);
        }
        if (stateTick >= this.stateMaxTicks) {
            discardArenaPiths();
            if (this.purificationProgress >= 0.999F) {
                finishPermanentDefeat();
            } else {
                float healRatio = Math.max(0.22F, (1.0F - this.purificationProgress) * 0.52F);
                this.purificationProgress *= 0.5F;
                this.setHealth(Math.max(20.0F, this.getMaxHealth() * healRatio));
                this.entityData.set(MECHANISM_BAR_RATIO, -1.0F);
                this.playSound(SoundEvents.BEACON_POWER_SELECT, 1.3F, 1.0F);
                enterGuardCruise(8);
            }
        }
    }

    @Override
    public void addAdditionalSaveData(CompoundTag compound) {
        super.addAdditionalSaveData(compound);
        compound.putFloat("PurificationProgress", this.purificationProgress);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag compound) {
        super.readAdditionalSaveData(compound);
        this.purificationProgress = compound.getFloat("PurificationProgress");
    }
}
