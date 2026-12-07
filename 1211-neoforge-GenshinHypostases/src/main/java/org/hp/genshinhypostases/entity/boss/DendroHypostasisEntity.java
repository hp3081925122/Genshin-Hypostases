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

// 无相之草（代号：扎因 Zayin）：严格还原原神 BWIKI「藤球弹跳遇火焚毁破招 + 荆棘蔓环收缩 + 愈疗草芯激活与雷激化净化」全套机制。
// 技能包含：荆棘长鞭三段式（直抽·扇扫·回旋）、藤木刺球三连跳（期间受火元素攻击将当场焚毁外壳强制暴露核心！）、森林荆棘收缩笼、剧毒孢子齐射。
// 濒亡净化：召唤 3 株枯萎的「愈疗草芯」，用骨粉/植物/灭诤草蔓激活草芯，再用雷光棱镜/三叉戟/红石使草芯进入雷活化态（3 倍净化速度），净化进度满 100% 即彻底通关！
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
        // 100% 还原 BWIKI：无相之草化为藤球弹跳期间，若受到火元素攻击，藤球外壳将被烈火瞬间烧毁并被迫中断招式暴露核心！
        if (getStateId() == STATE_THORN_BALL_BOUNCE && incomingElement == HypostasisElement.PYRO) {
            this.setDeltaMovement(0.0D, 0.0D, 0.0D);
            this.playSound(SoundEvents.FIRECHARGE_USE, 1.3F, 1.05F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.PYRO, this.position().add(0.0D, 1.2D, 0.0D), 2.0F);
            broadcastHintToPlayers(Component.translatable("message.genshin_hypostases.dendro_ball_burned")
                    .withStyle(HypostasisElement.PYRO.chatColor));
            enterCoreExposureWindow(115);
            return true;
        }

        // 濒亡净化阶段：对无相之草本体直接施加草元素也可推进净化进度（与原神一致）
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
        int[] pool = distSqr <= 36.0D
                ? new int[]{STATE_VINE_WHIP_COMBO, STATE_ARBOREAL_RING, STATE_THORN_BALL_BOUNCE, STATE_SPORE_VOLLEY}
                : new int[]{STATE_THORN_BALL_BOUNCE, STATE_SPORE_VOLLEY, STATE_VINE_WHIP_COMBO, STATE_ARBOREAL_RING};
        int pick = pool[this.skillCursor % pool.length];
        this.skillCursor++;

        switch (pick) {
            case STATE_VINE_WHIP_COMBO -> switchState(STATE_VINE_WHIP_COMBO, 76, "vine_whip_combo", false, false);
            case STATE_THORN_BALL_BOUNCE -> {
                this.bounceDir = horizontalDirTo(target);
                switchState(STATE_THORN_BALL_BOUNCE, 76, "thorn_ball_bounce", false, false);
            }
            case STATE_ARBOREAL_RING -> {
                this.entityData.set(CONTRACTING_RING_RADIUS, 8.6F);
                switchState(STATE_ARBOREAL_RING, 96, "arboreal_ring", false, false);
            }
            default -> switchState(STATE_SPORE_VOLLEY, 60, "spore_volley", false, false);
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

    // 荆棘长鞭三连：18刻直线抽击 -> 40刻扇形横扫 -> 64刻周身回旋斩
    private void tickVineWhipCombo(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (target != null && (st < 14 || (st > 22 && st < 36))) {
            faceEntitySmooth(target, 26.0F);
        }
        if (st == 18) {
            this.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.25F, 0.9F);
            Vec3 fwd = getForwardFlat();
            for (int step = 2; step <= 6; step += 2) {
                Vec3 pt = this.position().add(fwd.scale(step));
                HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.DENDRO, pt.add(0.0D, 0.8D, 0.0D), 1.0F);
                dealAreaSkillDamage(pt, 2.2D, GenshinHypostasesConfig.LIGHT_SKILL_MULTIPLIER.get(), 0.35D);
            }
        } else if (st == 40) {
            Vec3 front = this.position().add(getForwardFlat().scale(2.8D));
            this.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.3F, 0.78F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.DENDRO, front.add(0.0D, 0.9D, 0.0D), 1.65F);
            dealAreaSkillDamage(front, 4.2D, GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get(), 0.42D);
        } else if (st == 64) {
            this.playSound(SoundEvents.PLAYER_ATTACK_STRONG, 1.3F, 0.8F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.DENDRO, this.position().add(0.0D, 1.0D, 0.0D), 2.0F);
            dealAreaSkillDamage(this.position(), 4.7D, GenshinHypostasesConfig.HEAVY_SKILL_MULTIPLIER.get(), 0.48D);
        } else if (st >= 76) {
            enterCoreExposureWindow();
        }
    }

    // 藤木刺球三连跳：第 20、42、66 刻三次砸地，第三跳附带扩散藤蔓冲击波
    private void tickThornBallBounce(int st, @Nullable LivingEntity target) {
        if (st == 6 || st == 26 || st == 48) {
            if (target != null) {
                faceEntitySmooth(target, 40.0F);
                this.bounceDir = horizontalDirTo(target);
            }
            this.setDeltaMovement(this.bounceDir.x * 0.44D, 0.46D, this.bounceDir.z * 0.44D);
        } else if (st == 20 || st == 42 || st == 66) {
            this.setDeltaMovement(0.0D, 0.0D, 0.0D);
            boolean finalBounce = (st == 66);
            double gy = findGroundY(this.getX(), this.getY(), this.getZ());
            this.playSound(SoundEvents.WOOD_BREAK, 1.35F, finalBounce ? 0.75F : 0.95F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.DENDRO, new Vec3(this.getX(), gy + 0.6D, this.getZ()), finalBounce ? 2.1F : 1.4F);
            dealAreaSkillDamage(this.position(), finalBounce ? 4.8D : 3.5D,
                    finalBounce ? GenshinHypostasesConfig.HEAVY_SKILL_MULTIPLIER.get() : GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get(),
                    finalBounce ? 0.50D : 0.36D);
            if (finalBounce) {
                HypostasisFxEntity.spawnExpandingWave(this.level(), this, HypostasisElement.DENDRO,
                        new Vec3(this.getX(), gy, this.getZ()), 10.0F, GenshinHypostasesConfig.LIGHT_SKILL_MULTIPLIER.get());
            }
        } else if (st >= 76) {
            enterCoreExposureWindow();
        }
    }

    // 森林荆棘收缩笼：外圈藤蔓荆棘从 8.6 格逐步向中心收拢并在第 84 刻绞杀引爆，期间核心暴露
    private void tickArborealRing(int st) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (st == 14) {
            this.entityData.set(CORE_EXPOSED, true);
            this.playSound(SoundEvents.CHERRY_WOOD_PLACE, 1.3F, 0.8F);
        }
        if (st >= 14 && st <= 82) {
            float progress = (st - 14) / 68.0F;
            float r = Mth.lerp(progress, 8.6F, 2.2F);
            this.entityData.set(CONTRACTING_RING_RADIUS, r);
            if (st % 10 == 0) {
                AABB box = this.getBoundingBox().inflate(r + 1.2D, 3.0D, r + 1.2D);
                float ringDmg = computeSkillDamage(GenshinHypostasesConfig.LIGHT_SKILL_MULTIPLIER.get());
                for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, box, this::isValidCombatTarget)) {
                    double d = Math.hypot(v.getX() - this.getX(), v.getZ() - this.getZ());
                    if (Math.abs(d - r) <= 0.85D) {
                        if (v.hurt(this.damageSources().indirectMagic(this, this), ringDmg)) {
                            applyControlledKnockback(v, 0.30D, v.getX() - this.getX(), v.getZ() - this.getZ());
                        }
                    }
                }
            }
        } else if (st == 84) {
            this.entityData.set(CORE_EXPOSED, false);
            this.entityData.set(CONTRACTING_RING_RADIUS, -1.0F);
            this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 1.15F, 1.1F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.DENDRO, this.position().add(0.0D, 1.2D, 0.0D), 2.3F);
            dealAreaSkillDamage(this.position(), 3.8D, GenshinHypostasesConfig.ULTIMATE_SKILL_MULTIPLIER.get(), 0.52D);
        } else if (st >= 96) {
            this.entityData.set(CONTRACTING_RING_RADIUS, -1.0F);
            enterGuardCruise(26);
        }
    }

    // 剧毒草本孢子齐射
    private void tickSporeVolley(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (target != null) {
            faceEntitySmooth(target, 22.0F);
        }
        if ((st == 16 || st == 28 || st == 40) && target != null) {
            this.playSound(SoundEvents.SPORE_BLOSSOM_PLACE, 1.3F, 1.1F);
            Vec3 muzzle = this.position().add(0.0D, 2.0D, 0.0D);
            for (int i = -1; i <= 1; i += 2) {
                Vec3 offset = new Vec3((this.random.nextDouble() - 0.5D) * 1.2D, 0.1D, (this.random.nextDouble() - 0.5D) * 1.2D);
                Vec3 vel = target.getEyePosition().add(i * 0.6D, 0.0D, 0.0D).subtract(muzzle.add(offset)).normalize().scale(0.76D);
                HypostasisFxEntity.spawnProjectile(this.level(), this, HypostasisElement.DENDRO,
                        muzzle.add(offset), vel, target, GenshinHypostasesConfig.PROJECTILE_SKILL_MULTIPLIER.get());
            }
        } else if (st >= 60) {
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
            double px = this.getX() + Math.cos(ang) * 5.4D;
            double pz = this.getZ() + Math.sin(ang) * 5.4D;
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
        if (stateTick >= this.stateMaxTicks) {
            discardArenaPiths();
            if (this.purificationProgress >= 0.999F) {
                finishPermanentDefeat();
            } else {
                float healRatio = Math.max(0.18F, (1.0F - this.purificationProgress) * 0.48F);
                // 保留一半已推进的净化进度，与原神多轮净化体验一致
                this.purificationProgress *= 0.5F;
                this.setHealth(Math.max(15.0F, this.getMaxHealth() * healRatio));
                this.entityData.set(MECHANISM_BAR_RATIO, -1.0F);
                this.playSound(SoundEvents.BEACON_POWER_SELECT, 1.3F, 1.0F);
                enterGuardCruise(25);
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
