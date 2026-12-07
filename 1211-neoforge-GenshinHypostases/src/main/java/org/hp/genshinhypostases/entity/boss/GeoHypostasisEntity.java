package org.hp.genshinhypostases.entity.boss;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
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
import org.hp.genshinhypostases.entity.sub.BasaltPillarEntity;
import org.hp.genshinhypostases.entity.sub.ElementalConstructEntity;
import org.hp.genshinhypostases.entity.sub.HypostasisFxEntity;
import org.jetbrains.annotations.Nullable;

// 无相之岩（代号：基梅尔 Gimel）：严格还原原神 BWIKI「玄岩柱栖息 + 拆柱跌落瘫痪 + 掩体挡枪 + 护盾晶石避高频共振」全套机制。
// 技能包含：柱顶晶石机枪（其他玄岩柱可作掩体阻挡）、巨岩重锤震地、地脉共振冲击、高频全屏共振脉冲（击碎共振护盾晶石进入金色护盾穹顶罩即可免疫！）。
// 濒死复苏：召唤复苏岩柱，使用镐子、斧头、重锤、爆炸或岩元素击碎全部复苏岩柱即可彻底击败。
public final class GeoHypostasisEntity extends AbstractHypostasisEntity {
    public static final int STATE_PILLAR_GATLING = 10;
    public static final int STATE_ROCK_HAMMER = 11;
    public static final int STATE_LEYLINE_QUAKE = 12;
    public static final int STATE_HIGH_RESONANCE = 13;

    private int perchedPillarId = -1;
    private int pillarRespawnCooldown = 0;
    private int destroyedRevivalPillarsTotal = 0;
    private final Set<UUID> countedRevivalPillars = new HashSet<>();

    public GeoHypostasisEntity(EntityType<? extends GeoHypostasisEntity> type, Level level) {
        super(type, level, HypostasisElement.GEO);
    }

    @Override
    public HypostasisElement getElement() {
        return HypostasisElement.GEO;
    }

    @Override
    public String getModelName() {
        return "geo_hypostasis";
    }

    @Override
    public Item getTrophyDropItem() {
        return ModRegistry.BASALT_PILLAR.get();
    }

    @Override
    protected boolean shouldApproachTargetInCruise() {
        return resolvePerchedPillar() == null;
    }

    @Nullable
    private BasaltPillarEntity resolvePerchedPillar() {
        if (this.perchedPillarId < 0) {
            return null;
        }
        Entity e = this.level().getEntity(this.perchedPillarId);
        return (e instanceof BasaltPillarEntity p && p.isAlive() && !p.isRevivalPillar()) ? p : null;
    }

    private List<BasaltPillarEntity> findArenaPillars(boolean revivalOnly) {
        return this.level().getEntitiesOfClass(BasaltPillarEntity.class,
                this.getBoundingBox().inflate(28.0D),
                p -> p.isAlive() && p.resolveOwner() == this && p.isRevivalPillar() == revivalOnly);
    }

    private void clearPerch() {
        this.perchedPillarId = -1;
        this.setNoGravity(false);
    }

    private void perchOnPillar(BasaltPillarEntity pillar) {
        this.perchedPillarId = pillar.getId();
        this.setNoGravity(true);
        this.setDeltaMovement(Vec3.ZERO);
        this.moveTo(pillar.getX(), pillar.getY() + 2.78D, pillar.getZ(), this.getYRot(), 0.0F);
        HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.GEO, this.position().add(0.0D, 1.1D, 0.0D), 1.3F);
        this.playSound(SoundEvents.AMETHYST_BLOCK_RESONATE, 1.15F, 0.9F);
    }

    private void ensureCombatPillarsIfReady() {
        if (this.pillarRespawnCooldown > 0 || isInRevivalPhase()) {
            return;
        }
        List<BasaltPillarEntity> pillars = findArenaPillars(false);
        if (!pillars.isEmpty()) {
            return;
        }
        this.pillarRespawnCooldown = 500;
        BasaltPillarEntity first = null;
        for (int i = 0; i < 4; i++) {
            double ang = (Math.PI * 0.5D * i) + 0.4D;
            double px = this.getX() + Math.cos(ang) * 6.8D;
            double pz = this.getZ() + Math.sin(ang) * 6.8D;
            double py = findGroundY(px, this.getY(), pz);
            BasaltPillarEntity p = new BasaltPillarEntity(ModRegistry.GEO_BASALT_PILLAR.get(), this.level());
            p.moveTo(px, py, pz, 0.0F, 0.0F);
            p.bindOwner(this, false, 36.0F);
            this.level().addFreshEntity(p);
            if (first == null) {
                first = p;
            }
        }
        if (first != null) {
            perchOnPillar(first);
        }
    }

    @Override
    public void tick() {
        if (!this.level().isClientSide) {
            if (this.pillarRespawnCooldown > 0) {
                this.pillarRespawnCooldown--;
            }
            if (!isInRevivalPhase()) {
                BasaltPillarEntity perched = resolvePerchedPillar();
                if (perched != null && getStateId() != STATE_ROCK_HAMMER) {
                    this.setNoGravity(true);
                    this.setDeltaMovement(Vec3.ZERO);
                    this.setPos(perched.getX(), perched.getY() + 2.78D, perched.getZ());
                } else if (this.perchedPillarId >= 0 && perched == null) {
                    clearPerch();
                }
            }
        }
        super.tick();
    }

    // 玄岩柱坍塌回调：若拆毁的正是无相之岩当前栖息的那根岩柱，Boss 当场坠地并进入长达 135 刻的瘫痪核心暴露！
    public void onBasaltPillarCollapsed(BasaltPillarEntity pillar) {
        if (pillar.isRevivalPillar()) {
            if (isInRevivalPhase() && this.countedRevivalPillars.add(pillar.getUUID())) {
                this.destroyedRevivalPillarsTotal = Math.min(3, this.destroyedRevivalPillarsTotal + 1);
                int left = 3 - this.destroyedRevivalPillarsTotal;
                this.entityData.set(MECHANISM_BAR_RATIO, left / 3.0F);
                if (left <= 0) {
                    finishPermanentDefeat();
                }
            }
            return;
        }

        if (pillar.getId() == this.perchedPillarId && !isInRevivalPhase()) {
            for (BasaltPillarEntity other : findArenaPillars(false)) {
                other.setResonating(false);
            }
            clearPerch();
            double gy = findGroundY(pillar.getX(), pillar.getY(), pillar.getZ());
            this.setPos(pillar.getX(), gy, pillar.getZ());
            this.playSound(SoundEvents.ANVIL_LAND, 1.15F, 0.72F);
            broadcastHintToPlayers(Component.translatable("message.genshin_hypostases.geo_pillar_knockdown")
                    .withStyle(HypostasisElement.GEO.chatColor));
            enterCoreExposureWindow(135);
        }
    }

    @Override
    protected void selectAndStartNextSkill(LivingEntity target, double distSqr) {
        ensureCombatPillarsIfReady();
        List<BasaltPillarEntity> activePillars = findArenaPillars(false);
        if (!activePillars.isEmpty() && resolvePerchedPillar() == null && this.random.nextFloat() < 0.75F) {
            perchOnPillar(activePillars.get(this.random.nextInt(activePillars.size())));
        }

        int pick;
        if (!activePillars.isEmpty()) {
            int[] pool = {STATE_PILLAR_GATLING, STATE_LEYLINE_QUAKE, STATE_HIGH_RESONANCE, STATE_ROCK_HAMMER};
            pick = pool[this.skillCursor % pool.length];
        } else {
            int[] pool = {STATE_ROCK_HAMMER, STATE_PILLAR_GATLING, STATE_LEYLINE_QUAKE};
            pick = pool[this.skillCursor % pool.length];
        }
        this.skillCursor++;

        switch (pick) {
            case STATE_PILLAR_GATLING -> switchState(STATE_PILLAR_GATLING, 72, "pillar_gatling", false, false);
            case STATE_ROCK_HAMMER -> switchState(STATE_ROCK_HAMMER, 56, "rock_hammer", false, false);
            case STATE_LEYLINE_QUAKE -> {
                for (BasaltPillarEntity p : activePillars) {
                    p.setResonating(true);
                }
                switchState(STATE_LEYLINE_QUAKE, 72, "leyline_quake", false, false);
            }
            default -> {
                if (!activePillars.isEmpty() && resolvePerchedPillar() == null) {
                    perchOnPillar(activePillars.getFirst());
                }
                for (BasaltPillarEntity p : activePillars) {
                    p.setResonating(true);
                }
                switchState(STATE_HIGH_RESONANCE, 110, "high_resonance", false, false);
            }
        }
    }

    @Override
    protected void tickActiveSkill(int stateId, int st, @Nullable LivingEntity target) {
        switch (stateId) {
            case STATE_PILLAR_GATLING -> tickPillarGatling(st, target);
            case STATE_ROCK_HAMMER -> tickRockHammer(st, target);
            case STATE_LEYLINE_QUAKE -> tickLeylineQuake(st, target);
            case STATE_HIGH_RESONANCE -> tickHighResonance(st);
            default -> enterCoreExposureWindow();
        }
    }

    // 柱顶晶石机枪：高速连射岩晶弹，其他存活玄岩柱可作为掩体挡住弹道
    private void tickPillarGatling(int st, @Nullable LivingEntity target) {
        if (target != null) {
            faceEntitySmooth(target, 25.0F);
        }
        if (st >= 14 && st <= 58 && st % 4 == 0 && target != null) {
            Vec3 muzzle = this.position().add(0.0D, 1.35D, 0.0D);
            Vec3 aim = target.getEyePosition().subtract(muzzle).normalize().scale(0.92D);
            this.playSound(SoundEvents.STONE_BREAK, 0.9F, 1.35F);
            HypostasisFxEntity.spawnProjectile(this.level(), this, HypostasisElement.GEO,
                    muzzle, aim, null, GenshinHypostasesConfig.PROJECTILE_SKILL_MULTIPLIER.get());
        } else if (st >= 72) {
            enterCoreExposureWindow(resolvePerchedPillar() != null ? 65 : GenshinHypostasesConfig.CORE_EXPOSE_TICKS.get());
        }
    }

    // 巨岩重锤：瞬移至目标身前地面蓄力化作巨锤猛砸，掀起裂地冲击波
    private void tickRockHammer(int st, @Nullable LivingEntity target) {
        if (st == 6 && target != null) {
            clearPerch();
            Vec3 offset = horizontalDirTo(target).scale(-2.6D);
            double tx = target.getX() + offset.x;
            double tz = target.getZ() + offset.z;
            double ty = findGroundY(tx, target.getY(), tz);
            this.moveTo(tx, ty, tz, this.getYRot(), 0.0F);
            faceEntitySmooth(target, 90.0F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.GEO, this.position().add(0.0D, 1.2D, 0.0D), 1.3F);
        } else if (st == 32) {
            Vec3 slamPos = this.position().add(getForwardFlat().scale(2.3D));
            double gy = findGroundY(slamPos.x, slamPos.y, slamPos.z);
            this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 1.1F, 0.85F);
            this.playSound(SoundEvents.ANVIL_LAND, 0.95F, 0.78F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.GEO, new Vec3(slamPos.x, gy + 0.6D, slamPos.z), 2.0F);
            HypostasisFxEntity.spawnExpandingWave(this.level(), this, HypostasisElement.GEO,
                    new Vec3(slamPos.x, gy, slamPos.z), 9.5F, GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get());
            dealAreaSkillDamage(slamPos, 4.3D, GenshinHypostasesConfig.HEAVY_SKILL_MULTIPLIER.get(), 0.50D);
        } else if (st >= 56) {
            enterCoreExposureWindow();
        }
    }

    // 地脉共振：所有玄岩柱同步脉动释放环形地震波，并在目标脚下触发预警岩崩
    private void tickLeylineQuake(int st, @Nullable LivingEntity target) {
        if (st == 18 || st == 34 || st == 50) {
            this.playSound(SoundEvents.DEEPSLATE_BREAK, 1.25F, 0.75F);
            for (BasaltPillarEntity p : findArenaPillars(false)) {
                HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.GEO, p.position().add(0.0D, 0.5D, 0.0D), 1.45F);
                dealAreaSkillDamage(p.position(), 3.8D, GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get(), 0.36D);
            }
            if (target != null) {
                double gy = findGroundY(target.getX(), target.getY(), target.getZ());
                HypostasisFxEntity.spawnDelayedStrike(this.level(), this, HypostasisElement.GEO,
                        new Vec3(target.getX(), gy, target.getZ()), 2.2F, GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get());
            }
        } else if (st >= 72) {
            for (BasaltPillarEntity p : findArenaPillars(false)) {
                p.setResonating(false);
            }
            enterCoreExposureWindow();
        }
    }

    // 高频地脉共振大招：在岩柱旁生成「共振护盾晶石」，随后爆发三次全场地脉冲，躲入金色岩护盾罩内即可免疫！
    private void tickHighResonance(int st) {
        if (st == 10) {
            List<BasaltPillarEntity> pillars = findArenaPillars(false);
            Vec3 crystalPos;
            if (!pillars.isEmpty()) {
                BasaltPillarEntity host = pillars.get(this.random.nextInt(pillars.size()));
                crystalPos = host.position().add(1.8D, 1.0D, 0.0D);
            } else {
                crystalPos = this.position().add(3.5D, 1.0D, 0.0D);
            }
            ElementalConstructEntity.spawnGeoShieldCrystal(this.level(), this, crystalPos, 105);
            this.playSound(SoundEvents.BEACON_ACTIVATE, 1.35F, 0.8F);
            broadcastHintToPlayers(Component.translatable("message.genshin_hypostases.geo_high_resonance_warn")
                    .withStyle(HypostasisElement.GEO.chatColor));
        } else if (st == 52 || st == 72 || st == 92) {
            this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 1.25F, 0.78F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.GEO, this.position().add(0.0D, 1.2D, 0.0D), 2.5F);
            float dmg = computeSkillDamage(GenshinHypostasesConfig.ULTIMATE_SKILL_MULTIPLIER.get());
            AABB arena = this.getBoundingBox().inflate(18.0D, 6.0D, 18.0D);
            for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, arena, this::isValidCombatTarget)) {
                if (HypostasisFxEntity.isProtectedByGeoShieldDome(this.level(), v)) {
                    this.level().playSound(null, v.getX(), v.getY(), v.getZ(),
                            SoundEvents.SHIELD_BLOCK, this.getSoundSource(), 1.0F, 1.25F);
                    continue;
                }
                if (v.hurt(this.damageSources().indirectMagic(this, this), dmg)) {
                    applyControlledKnockback(v, 0.45D, this.getX() - v.getX(), this.getZ() - v.getZ());
                }
            }
        } else if (st >= 110) {
            for (BasaltPillarEntity p : findArenaPillars(false)) {
                p.setResonating(false);
            }
            enterCoreExposureWindow(90);
        }
    }

    // ==================== 濒死复苏三岩柱机制 ====================

    @Override
    protected boolean canTriggerRevivalPhase() {
        return this.destroyedRevivalPillarsTotal < 3;
    }

    @Override
    protected void startRevivalPhase() {
        for (BasaltPillarEntity p : findArenaPillars(false)) {
            p.discard();
        }
        clearPerch();
        double gy = findGroundY(this.getX(), this.getY(), this.getZ());
        this.setPos(this.getX(), gy, this.getZ());

        int remaining = Math.max(1, 3 - this.destroyedRevivalPillarsTotal);
        int dur = GenshinHypostasesConfig.REVIVAL_DURATION_TICKS.get();
        switchState(STATE_REVIVAL, dur, "revival_dormant", true, false);
        this.entityData.set(MECHANISM_BAR_RATIO, remaining / 3.0F);
        this.playSound(SoundEvents.BEACON_ACTIVATE, 1.35F, 0.78F);
        broadcastHintToPlayers(Component.translatable("message.genshin_hypostases.geo_revival_start")
                .withStyle(HypostasisElement.GEO.chatColor));

        for (int i = 0; i < remaining; i++) {
            double ang = (Math.PI * 2.0D * i) / remaining;
            double px = this.getX() + Math.cos(ang) * 4.5D;
            double pz = this.getZ() + Math.sin(ang) * 4.5D;
            double py = findGroundY(px, gy, pz);
            BasaltPillarEntity rp = new BasaltPillarEntity(ModRegistry.GEO_BASALT_PILLAR.get(), this.level());
            rp.moveTo(px, py, pz, 0.0F, 0.0F);
            rp.bindOwner(this, true, 24.0F);
            this.level().addFreshEntity(rp);
        }
    }

    @Override
    protected void tickRevivalPhase(int stateTick) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y * 0.5D, 0.0D);
        if (stateTick >= this.stateMaxTicks) {
            List<BasaltPillarEntity> surviving = findArenaPillars(true);
            int count = surviving.size();
            for (BasaltPillarEntity p : surviving) {
                p.discard();
            }
            if (count <= 0 || this.destroyedRevivalPillarsTotal >= 3) {
                finishPermanentDefeat();
            } else {
                this.setHealth(Math.max(15.0F, this.getMaxHealth() * (0.167F * count)));
                this.entityData.set(MECHANISM_BAR_RATIO, -1.0F);
                this.pillarRespawnCooldown = 40;
                this.playSound(SoundEvents.BEACON_POWER_SELECT, 1.3F, 1.0F);
                enterGuardCruise(25);
            }
        }
    }

    @Override
    public void addAdditionalSaveData(CompoundTag compound) {
        super.addAdditionalSaveData(compound);
        compound.putInt("DestroyedRevivalPillarsTotal", this.destroyedRevivalPillarsTotal);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag compound) {
        super.readAdditionalSaveData(compound);
        this.destroyedRevivalPillarsTotal = compound.getInt("DestroyedRevivalPillarsTotal");
    }
}
