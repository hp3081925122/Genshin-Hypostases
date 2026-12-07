package org.hp.genshinhypostases.entity.boss;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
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

// 无相之岩（代号：基梅尔 Gimel）：高密度压制版 BWIKI 全套玄岩柱战术机制。
// 技能包含：双联装爆裂岩晶机枪（玄岩柱可作物理掩体）、折跃巨岩重锤+三叉连环地裂岩刺、多点预判地脉共振岩崩、高频全屏毁灭共振+追踪岩陨（击碎共振护盾晶石入罩免疫）。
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
        Vec3 old = this.position().add(0.0D, 1.1D, 0.0D);
        this.perchedPillarId = pillar.getId();
        this.setNoGravity(true);
        this.setDeltaMovement(Vec3.ZERO);
        this.moveTo(pillar.getX(), pillar.getY() + 2.78D, pillar.getZ(), this.getYRot(), 0.0F);
        HypostasisFxEntity.spawnBlinkTrail(this.level(), HypostasisElement.GEO, old, this.position().add(0.0D, 1.1D, 0.0D));
        this.playSound(SoundEvents.AMETHYST_BLOCK_RESONATE, 1.2F, 0.9F);
    }

    private void ensureCombatPillarsIfReady() {
        if (this.pillarRespawnCooldown > 0 || isInRevivalPhase()) {
            return;
        }
        List<BasaltPillarEntity> pillars = findArenaPillars(false);
        if (!pillars.isEmpty()) {
            return;
        }
        this.pillarRespawnCooldown = 360;
        BasaltPillarEntity first = null;
        for (int i = 0; i < 4; i++) {
            double ang = (Math.PI * 0.5D * i) + 0.4D;
            double px = this.getX() + Math.cos(ang) * 6.8D;
            double pz = this.getZ() + Math.sin(ang) * 6.8D;
            double py = findGroundY(px, this.getY(), pz);
            BasaltPillarEntity p = new BasaltPillarEntity(ModRegistry.GEO_BASALT_PILLAR.get(), this.level());
            p.moveTo(px, py, pz, 0.0F, 0.0F);
            p.bindOwner(this, false, 44.0F);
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

    // 玩家拆毁栖息玄岩柱主动破招：当场摔落并奖励长达 115 刻的核心暴露瘫痪！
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
            this.playSound(SoundEvents.ANVIL_LAND, 1.25F, 0.72F);
            broadcastHintToPlayers(Component.translatable("message.genshin_hypostases.geo_pillar_knockdown")
                    .withStyle(HypostasisElement.GEO.chatColor));
            enterCoreExposureWindow(115);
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
            int[] pool = {STATE_PILLAR_GATLING, STATE_LEYLINE_QUAKE, STATE_ROCK_HAMMER, STATE_HIGH_RESONANCE};
            pick = pool[this.skillCursor % pool.length];
        } else {
            int[] pool = {STATE_ROCK_HAMMER, STATE_PILLAR_GATLING, STATE_LEYLINE_QUAKE};
            pick = pool[this.skillCursor % pool.length];
        }
        this.skillCursor++;

        switch (pick) {
            case STATE_PILLAR_GATLING -> switchState(STATE_PILLAR_GATLING, 56, "pillar_gatling", false, false);
            case STATE_ROCK_HAMMER -> switchState(STATE_ROCK_HAMMER, 44, "rock_hammer", false, false);
            case STATE_LEYLINE_QUAKE -> {
                for (BasaltPillarEntity p : activePillars) {
                    p.setResonating(true);
                }
                switchState(STATE_LEYLINE_QUAKE, 58, "leyline_quake", false, false);
            }
            default -> {
                if (!activePillars.isEmpty() && resolvePerchedPillar() == null) {
                    perchOnPillar(activePillars.getFirst());
                }
                for (BasaltPillarEntity p : activePillars) {
                    p.setResonating(true);
                }
                switchState(STATE_HIGH_RESONANCE, 98, "high_resonance", false, false);
            }
        }
    }

    @Override
    protected void tickActiveSkill(int stateId, int st, @Nullable LivingEntity target) {
        switch (stateId) {
            case STATE_PILLAR_GATLING -> tickPillarGatling(st, target);
            case STATE_ROCK_HAMMER -> tickRockHammer(st, target);
            case STATE_LEYLINE_QUAKE -> tickLeylineQuake(st, target);
            case STATE_HIGH_RESONANCE -> tickHighResonance(st, target);
            default -> enterCoreExposureWindow();
        }
    }

    // 双联装爆裂岩晶机枪：每 3 刻双发高速重岩爆裂弹（落地溅射 AOE），迫使玩家善用玄岩柱掩体！
    private void tickPillarGatling(int st, @Nullable LivingEntity target) {
        if (target != null) {
            faceEntitySmooth(target, 32.0F);
        }
        if (st >= 10 && st <= 48 && st % 3 == 0 && target != null) {
            this.playSound(SoundEvents.STONE_BREAK, 1.0F, 1.35F);
            Vec3 side = getForwardFlat().cross(new Vec3(0.0D, 1.0D, 0.0D)).normalize();
            for (int s : new int[]{-1, 1}) {
                Vec3 muzzle = this.position().add(side.scale(s * 0.85D)).add(0.0D, 1.45D, 0.0D);
                Vec3 lead = target.getEyePosition().add(target.getDeltaMovement().scale(4.0D));
                Vec3 aim = lead.subtract(muzzle).normalize().scale(1.24D);
                HypostasisFxEntity.spawnProjectile(this.level(), this, HypostasisElement.GEO,
                        muzzle, aim, null, GenshinHypostasesConfig.PROJECTILE_SKILL_MULTIPLIER.get(), 1.22F);
            }
        } else if (st >= 56) {
            enterCoreExposureWindow();
        }
    }

    // 折跃巨岩重锤 + 三叉连环推进地裂岩刺
    private void tickRockHammer(int st, @Nullable LivingEntity target) {
        if (st == 5 && target != null) {
            Vec3 old = this.position().add(0.0D, 1.1D, 0.0D);
            clearPerch();
            Vec3 offset = horizontalDirTo(target).scale(-2.5D);
            double tx = target.getX() + offset.x;
            double tz = target.getZ() + offset.z;
            double ty = findGroundY(tx, target.getY(), tz);
            this.moveTo(tx, ty, tz, this.getYRot(), 0.0F);
            faceEntitySmooth(target, 180.0F);
            HypostasisFxEntity.spawnBlinkTrail(this.level(), HypostasisElement.GEO, old, this.position().add(0.0D, 1.1D, 0.0D));
        } else if (st >= 6 && st < 20 && target != null) {
            faceEntitySmooth(target, 18.0F);
        } else if (st == 22) {
            Vec3 slamPos = this.position().add(getForwardFlat().scale(2.4D));
            double gy = findGroundY(slamPos.x, slamPos.y, slamPos.z);
            this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 1.2F, 0.85F);
            this.playSound(SoundEvents.ANVIL_LAND, 1.1F, 0.78F);
            HypostasisFxEntity.spawnSlashArc(this.level(), HypostasisElement.GEO, this.position().add(0.0D, 1.5D, 0.0D), 4.0F, this.getYRot(), 78.0F, 130.0F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.GEO, new Vec3(slamPos.x, gy + 0.6D, slamPos.z), 2.3F);
            HypostasisFxEntity.spawnExpandingWave(this.level(), this, HypostasisElement.GEO,
                    new Vec3(slamPos.x, gy, slamPos.z), 11.0F, GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get());
            dealAreaSkillDamage(slamPos, 4.6D, GenshinHypostasesConfig.HEAVY_SKILL_MULTIPLIER.get(), 0.52D);

            // 向前方扇形三叉线激起连环地裂岩刺
            float baseYaw = this.getYRot();
            for (int lane = -1; lane <= 1; lane++) {
                float rad = (baseYaw + lane * 20.0F) * Mth.DEG_TO_RAD;
                Vec3 dir = new Vec3(-Mth.sin(rad), 0.0D, Mth.cos(rad));
                for (int step = 5; step <= 9; step += 4) {
                    Vec3 ep = this.position().add(dir.scale(step));
                    double egy = findGroundY(ep.x, gy, ep.z);
                    HypostasisFxEntity.spawnDelayedStrike(this.level(), this, HypostasisElement.GEO,
                            new Vec3(ep.x, egy, ep.z), 1.95F, GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get());
                }
            }
        } else if (st >= 44) {
            enterCoreExposureWindow();
        }
    }

    // 地脉共振：所有玄岩柱同步扩散震波，并在玩家脚下与预判路径连续触发双点岩崩！
    private void tickLeylineQuake(int st, @Nullable LivingEntity target) {
        if (st == 12 || st == 25 || st == 38 || (isEnragedPhase() && st == 48)) {
            this.playSound(SoundEvents.DEEPSLATE_BREAK, 1.35F, 0.75F);
            for (BasaltPillarEntity p : findArenaPillars(false)) {
                HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.GEO, p.position().add(0.0D, 0.5D, 0.0D), 1.6F);
                dealAreaSkillDamage(p.position(), 4.2D, GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get(), 0.38D);
            }
            if (target != null) {
                double gy = findGroundY(target.getX(), target.getY(), target.getZ());
                HypostasisFxEntity.spawnDelayedStrike(this.level(), this, HypostasisElement.GEO,
                        new Vec3(target.getX(), gy, target.getZ()), 2.3F, GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get());
                Vec3 lead = target.position().add(target.getDeltaMovement().scale(8.0D));
                double lgy = findGroundY(lead.x, target.getY(), lead.z);
                HypostasisFxEntity.spawnDelayedStrike(this.level(), this, HypostasisElement.GEO,
                        new Vec3(lead.x, lgy, lead.z), 2.0F, GenshinHypostasesConfig.LIGHT_SKILL_MULTIPLIER.get());
            }
        } else if (st >= 58) {
            for (BasaltPillarEntity p : findArenaPillars(false)) {
                p.setResonating(false);
            }
            enterCoreExposureWindow();
        }
    }

    // 高频地脉共振大招：生成护盾晶石 + 三连全屏高危共振脉冲 + 追踪落石压迫！
    private void tickHighResonance(int st, @Nullable LivingEntity target) {
        if (st == 8) {
            List<BasaltPillarEntity> pillars = findArenaPillars(false);
            Vec3 crystalPos;
            if (!pillars.isEmpty()) {
                BasaltPillarEntity host = pillars.get(this.random.nextInt(pillars.size()));
                crystalPos = host.position().add(1.8D, 1.0D, 0.0D);
            } else {
                crystalPos = this.position().add(3.5D, 1.0D, 0.0D);
            }
            ElementalConstructEntity.spawnGeoShieldCrystal(this.level(), this, crystalPos, 95);
            this.playSound(SoundEvents.BEACON_ACTIVATE, 1.4F, 0.8F);
            broadcastHintToPlayers(Component.translatable("message.genshin_hypostases.geo_high_resonance_warn")
                    .withStyle(HypostasisElement.GEO.chatColor));
        } else if (st == 26 && target != null) {
            double gy = findGroundY(target.getX(), target.getY(), target.getZ());
            HypostasisFxEntity.spawnDelayedStrike(this.level(), this, HypostasisElement.GEO,
                    new Vec3(target.getX(), gy, target.getZ()), 2.2F, GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get());
        } else if (st == 44 || st == 64 || st == 84) {
            this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 1.35F, 0.75F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.GEO, this.position().add(0.0D, 1.2D, 0.0D), 3.0F);
            double gy = findGroundY(this.getX(), this.getY(), this.getZ());
            HypostasisFxEntity.spawnExpandingWave(this.level(), this, HypostasisElement.GEO,
                    new Vec3(this.getX(), gy, this.getZ()), 17.5F, GenshinHypostasesConfig.LIGHT_SKILL_MULTIPLIER.get());
            float dmg = computeSkillDamage(GenshinHypostasesConfig.ULTIMATE_SKILL_MULTIPLIER.get());
            AABB arena = this.getBoundingBox().inflate(18.0D, 6.0D, 18.0D);
            for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, arena, this::isValidCombatTarget)) {
                if (HypostasisFxEntity.isProtectedByGeoShieldDome(this.level(), v)) {
                    this.level().playSound(null, v.getX(), v.getY(), v.getZ(),
                            SoundEvents.SHIELD_BLOCK, this.getSoundSource(), 1.1F, 1.25F);
                    continue;
                }
                inflictHypostasisDamage(v, this, dmg, 0.48D, this.getX() - v.getX(), this.getZ() - v.getZ());
            }
        } else if (st >= 98) {
            for (BasaltPillarEntity p : findArenaPillars(false)) {
                p.setResonating(false);
            }
            enterCoreExposureWindow();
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
            double px = this.getX() + Math.cos(ang) * 5.0D;
            double pz = this.getZ() + Math.sin(ang) * 5.0D;
            double py = findGroundY(px, gy, pz);
            BasaltPillarEntity rp = new BasaltPillarEntity(ModRegistry.GEO_BASALT_PILLAR.get(), this.level());
            rp.moveTo(px, py, pz, 0.0F, 0.0F);
            rp.bindOwner(this, true, 28.0F);
            this.level().addFreshEntity(rp);
        }
    }

    @Override
    protected void tickRevivalPhase(int stateTick) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y * 0.5D, 0.0D);
        if (stateTick % 38 == 0) {
            double gy = findGroundY(this.getX(), this.getY(), this.getZ());
            HypostasisFxEntity.spawnExpandingWave(this.level(), this, HypostasisElement.GEO,
                    new Vec3(this.getX(), gy, this.getZ()), 8.5F, GenshinHypostasesConfig.LIGHT_SKILL_MULTIPLIER.get() * 0.6D);
        }
        if (stateTick >= this.stateMaxTicks) {
            List<BasaltPillarEntity> surviving = findArenaPillars(true);
            int count = surviving.size();
            for (BasaltPillarEntity p : surviving) {
                p.discard();
            }
            if (count <= 0 || this.destroyedRevivalPillarsTotal >= 3) {
                finishPermanentDefeat();
            } else {
                this.setHealth(Math.max(20.0F, this.getMaxHealth() * (0.20F * count)));
                this.entityData.set(MECHANISM_BAR_RATIO, -1.0F);
                this.pillarRespawnCooldown = 25;
                this.playSound(SoundEvents.BEACON_POWER_SELECT, 1.3F, 1.0F);
                enterGuardCruise(8);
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
