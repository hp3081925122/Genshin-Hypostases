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
import net.minecraft.world.phys.Vec3;
import org.hp.genshinhypostases.GenshinHypostasesConfig;
import org.hp.genshinhypostases.HypostasisElement;
import org.hp.genshinhypostases.ModRegistry;
import org.hp.genshinhypostases.entity.AbstractHypostasisEntity;
import org.hp.genshinhypostases.entity.sub.HydroDropletEntity;
import org.hp.genshinhypostases.entity.sub.HypostasisFxEntity;
import org.jetbrains.annotations.Nullable;

// 无相之水（代号：赫 He）：高密度压制版 BWIKI「二连跃豚扑杀 + 明暗双生水滴（可抢治疗球）+ 三水龙卷高密暴雨 + 六泡封路交叉双浪合掌」。
public final class HydroHypostasisEntity extends AbstractHypostasisEntity {
    public static final int STATE_DOLPHIN_LEAP = 10;
    public static final int STATE_TIDAL_BLESSING = 11;
    public static final int STATE_WATER_TORNADO_RAIN = 12;
    public static final int STATE_BUBBLE_TRAP_CLAP = 13;

    private Vec3 leapDir = Vec3.ZERO;
    private int destroyedRevivalDropletsTotal = 0;
    private int mergedDropletsThisCycle = 0;
    private int spawnedDropletsThisCycle = 3;
    private final Set<UUID> countedDestroyedDroplets = new HashSet<>();

    public HydroHypostasisEntity(EntityType<? extends HydroHypostasisEntity> type, Level level) {
        super(type, level, HypostasisElement.HYDRO);
    }

    @Override
    public HypostasisElement getElement() {
        return HypostasisElement.HYDRO;
    }

    @Override
    public String getModelName() {
        return "hydro_hypostasis";
    }

    @Override
    public Item getTrophyDropItem() {
        return ModRegistry.DEW_OF_REPUDIATION.get();
    }

    private List<HydroDropletEntity> findArenaDroplets(boolean revivalOnly) {
        return this.level().getEntitiesOfClass(HydroDropletEntity.class,
                this.getBoundingBox().inflate(28.0D),
                d -> d.isAlive() && d.resolveOwner() == this && (d.getRole() == HydroDropletEntity.ROLE_REVIVAL) == revivalOnly);
    }

    @Override
    protected void selectAndStartNextSkill(LivingEntity target, double distSqr) {
        List<HydroDropletEntity> activeHelpers = findArenaDroplets(false);
        int pick;
        if (activeHelpers.isEmpty() && this.skillCursor % 3 == 0) {
            pick = STATE_TIDAL_BLESSING;
        } else {
            int[] pool = {STATE_DOLPHIN_LEAP, STATE_BUBBLE_TRAP_CLAP, STATE_WATER_TORNADO_RAIN, STATE_DOLPHIN_LEAP};
            pick = pool[this.skillCursor % pool.length];
        }
        this.skillCursor++;

        switch (pick) {
            case STATE_DOLPHIN_LEAP -> {
                this.leapDir = horizontalDirTo(target);
                switchState(STATE_DOLPHIN_LEAP, 64, "dolphin_leap", false, false);
            }
            case STATE_TIDAL_BLESSING -> switchState(STATE_TIDAL_BLESSING, 38, "tidal_blessing", false, false);
            case STATE_WATER_TORNADO_RAIN -> switchState(STATE_WATER_TORNADO_RAIN, 78, "water_tornado_rain", false, false);
            default -> switchState(STATE_BUBBLE_TRAP_CLAP, 52, "bubble_trap_clap", false, false);
        }
    }

    @Override
    protected void tickActiveSkill(int stateId, int st, @Nullable LivingEntity target) {
        switch (stateId) {
            case STATE_DOLPHIN_LEAP -> tickDolphinLeap(st, target);
            case STATE_TIDAL_BLESSING -> tickTidalBlessing(st);
            case STATE_WATER_TORNADO_RAIN -> tickWaterTornadoRain(st, target);
            case STATE_BUBBLE_TRAP_CLAP -> tickBubbleTrapClap(st, target);
            default -> enterCoreExposureWindow();
        }
    }

    // 二连碧海跃豚扑杀：第 8..26 刻第一跃砸地爆开水花飞弹，第 33..52 刻急转锁定第二跃掀起澎湃海啸波！
    private void tickDolphinLeap(int st, @Nullable LivingEntity target) {
        if (st <= 7 || (st >= 29 && st <= 32)) {
            if (target != null) {
                faceEntitySmooth(target, 65.0F);
                this.leapDir = horizontalDirTo(target);
            }
            this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        } else if (st == 8 || st == 33) {
            this.playSound(SoundEvents.DOLPHIN_JUMP, 1.35F, st == 8 ? 1.0F : 1.15F);
            this.setDeltaMovement(this.leapDir.x * 0.72D, 0.56D, this.leapDir.z * 0.72D);
        } else if ((st > 8 && st < 26) || (st > 33 && st < 52)) {
            this.setDeltaMovement(this.leapDir.x * 0.56D, this.getDeltaMovement().y - 0.048D, this.leapDir.z * 0.56D);
        } else if (st == 26 || st == 52) {
            this.setDeltaMovement(0.0D, 0.0D, 0.0D);
            double gy = findGroundY(this.getX(), this.getY(), this.getZ());
            this.playSound(SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 1.4F, 0.9F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.HYDRO, new Vec3(this.getX(), gy + 0.7D, this.getZ()), 2.15F);
            HypostasisFxEntity.spawnExpandingWave(this.level(), this, HypostasisElement.HYDRO,
                    new Vec3(this.getX(), gy, this.getZ()), st == 52 ? 12.0F : 9.0F, GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get());
            dealAreaSkillDamage(this.position(), 4.6D, GenshinHypostasesConfig.HEAVY_SKILL_MULTIPLIER.get(), 0.48D);
            for (int k = 0; k < 6; k++) {
                double ang = (Math.PI * 2.0D * k) / 6.0D + st;
                Vec3 vel = new Vec3(Math.cos(ang) * 0.85D, 0.06D, Math.sin(ang) * 0.85D);
                HypostasisFxEntity.spawnProjectile(this.level(), this, HypostasisElement.HYDRO,
                        this.position().add(0.0D, 1.1D, 0.0D), vel, null, GenshinHypostasesConfig.PROJECTILE_SKILL_MULTIPLIER.get());
            }
        } else if (st >= 64) {
            enterCoreExposureWindow();
        }
    }

    // 极速潮汐水滴召唤：召唤治愈与自爆水滴并同时炸开护体水浪（狂暴态额外多召 1 只自爆水滴）
    private void tickTidalBlessing(int st) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (st == 16) {
            this.playSound(SoundEvents.BUBBLE_COLUMN_UPWARDS_AMBIENT, 1.4F, 1.1F);
            int total = isEnragedPhase() ? 3 : 2;
            for (int i = 0; i < total; i++) {
                int role = (i == 0) ? HydroDropletEntity.ROLE_HEALER : HydroDropletEntity.ROLE_BLASTER;
                double ang = (Math.PI * 2.0D * i) / total + this.random.nextDouble() * 0.4D;
                double dx = this.getX() + Math.cos(ang) * 4.8D;
                double dz = this.getZ() + Math.sin(ang) * 4.8D;
                double dy = findGroundY(dx, this.getY(), dz);
                HydroDropletEntity drop = new HydroDropletEntity(ModRegistry.HYDRO_DROPLET.get(), this.level());
                drop.moveTo(dx, dy, dz, 0.0F, 0.0F);
                drop.setup(this, role);
                this.level().addFreshEntity(drop);
                HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.HYDRO, new Vec3(dx, dy + 0.5D, dz), 1.1F);
            }
            double gy = findGroundY(this.getX(), this.getY(), this.getZ());
            HypostasisFxEntity.spawnExpandingWave(this.level(), this, HypostasisElement.HYDRO,
                    new Vec3(this.getX(), gy, this.getZ()), 10.5F, GenshinHypostasesConfig.LIGHT_SKILL_MULTIPLIER.get());
        } else if (st >= 38) {
            enterCoreExposureWindow();
        }
    }

    // 三水龙卷高密暴雨阵：中心暴露核心，3 道巡游水龙卷封路 + 每 8 刻双点激流轰炸！
    private void tickWaterTornadoRain(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (st == 10) {
            this.entityData.set(CORE_EXPOSED, true);
            double gy = findGroundY(this.getX(), this.getY(), this.getZ());
            for (int i = 0; i < 3; i++) {
                double ang = (Math.PI * 2.0D * i) / 3.0D;
                Vec3 drift = new Vec3(Math.cos(ang + 0.9D), 0.0D, Math.sin(ang + 0.9D)).scale(0.18D);
                HypostasisFxEntity.spawnMovingTornado(this.level(), this,
                        new Vec3(this.getX() + Math.cos(ang) * 3.5D, gy, this.getZ() + Math.sin(ang) * 3.5D), drift, 70);
            }
        } else if (st >= 14 && st <= 64 && st % 8 == 0) {
            Vec3 pos = target != null ? target.position() : this.position().add(getForwardFlat().scale(3.5D));
            Vec3 lead = target != null ? target.getDeltaMovement().scale(6.5D) : Vec3.ZERO;
            Vec3 p1 = pos.add(lead);
            HypostasisFxEntity.spawnDelayedStrike(this.level(), this, HypostasisElement.HYDRO,
                    new Vec3(p1.x, findGroundY(p1.x, pos.y, p1.z), p1.z), 2.3F, GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get());
            double rAng = this.random.nextDouble() * Math.PI * 2.0D;
            double rad = 2.5D + this.random.nextDouble() * 5.5D;
            double sx = this.getX() + Math.cos(rAng) * rad;
            double sz = this.getZ() + Math.sin(rAng) * rad;
            HypostasisFxEntity.spawnDelayedStrike(this.level(), this, HypostasisElement.HYDRO,
                    new Vec3(sx, findGroundY(sx, this.getY(), sz), sz), 1.95F, GenshinHypostasesConfig.LIGHT_SKILL_MULTIPLIER.get());
        } else if (st == 68) {
            this.entityData.set(CORE_EXPOSED, false);
        } else if (st >= 78) {
            enterCoreExposureWindow();
        }
    }

    // 六泡封路与双浪交叉合掌斩
    private void tickBubbleTrapClap(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (target != null && st < 28) {
            faceEntitySmooth(target, 32.0F);
        }
        if (st == 10) {
            this.playSound(SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, 1.3F, 1.1F);
            Vec3 anchor = target != null ? target.position() : this.position();
            for (int i = 0; i < 6; i++) {
                double ang = (Math.PI * 2.0D * i) / 6.0D + this.random.nextDouble() * 0.35D;
                double bx = anchor.x + Math.cos(ang) * 3.1D;
                double bz = anchor.z + Math.sin(ang) * 3.1D;
                double by = findGroundY(bx, anchor.y, bz);
                HypostasisFxEntity.spawnHydroTrapBubble(this.level(), this, new Vec3(bx, by, bz), 95);
            }
        } else if (st == 32) {
            Vec3 clapCenter = this.position().add(getForwardFlat().scale(2.7D));
            double gy = findGroundY(clapCenter.x, clapCenter.y, clapCenter.z);
            this.playSound(SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 1.45F, 0.8F);
            HypostasisFxEntity.spawnSlashArc(this.level(), HypostasisElement.HYDRO, clapCenter.add(0.0D, 1.25D, 0.0D),
                    4.6F, this.getYRot(), 26.0F, 160.0F);
            HypostasisFxEntity.spawnSlashArc(this.level(), HypostasisElement.HYDRO, clapCenter.add(0.0D, 1.25D, 0.0D),
                    4.6F, this.getYRot(), -26.0F, 160.0F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.HYDRO, clapCenter.add(0.0D, 1.2D, 0.0D), 2.4F);
            HypostasisFxEntity.spawnExpandingWave(this.level(), this, HypostasisElement.HYDRO,
                    new Vec3(clapCenter.x, gy, clapCenter.z), 13.0F, GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get());
            dealAreaSkillDamage(clapCenter, 5.0D, GenshinHypostasesConfig.HEAVY_SKILL_MULTIPLIER.get(), 0.52D);
        } else if (st >= 52) {
            enterCoreExposureWindow();
        }
    }

    // ==================== 濒死爬行水滴拦截机制 ====================

    @Override
    protected boolean canTriggerRevivalPhase() {
        return this.destroyedRevivalDropletsTotal < 3;
    }

    @Override
    protected void startRevivalPhase() {
        for (HydroDropletEntity helper : findArenaDroplets(false)) {
            helper.discard();
        }
        int remaining = Math.max(1, 3 - this.destroyedRevivalDropletsTotal);
        this.spawnedDropletsThisCycle = remaining;
        this.mergedDropletsThisCycle = 0;

        int dur = GenshinHypostasesConfig.REVIVAL_DURATION_TICKS.get() + 30;
        switchState(STATE_REVIVAL, dur, "revival_dormant", true, false);
        this.entityData.set(MECHANISM_BAR_RATIO, remaining / 3.0F);
        this.playSound(SoundEvents.BEACON_ACTIVATE, 1.35F, 1.15F);
        broadcastHintToPlayers(Component.translatable("message.genshin_hypostases.hydro_revival_start")
                .withStyle(HypostasisElement.HYDRO.chatColor));

        for (int i = 0; i < remaining; i++) {
            double ang = (Math.PI * 2.0D * i) / remaining + 0.3D;
            double dx = this.getX() + Math.cos(ang) * 8.6D;
            double dz = this.getZ() + Math.sin(ang) * 8.6D;
            double dy = findGroundY(dx, this.getY(), dz);
            HydroDropletEntity drop = new HydroDropletEntity(ModRegistry.HYDRO_DROPLET.get(), this.level());
            drop.moveTo(dx, dy, dz, 0.0F, 0.0F);
            drop.setup(this, HydroDropletEntity.ROLE_REVIVAL);
            this.level().addFreshEntity(drop);
        }
    }

    public void onRevivalDropletDestroyed(UUID dropletUuid) {
        if (!isInRevivalPhase() || !this.countedDestroyedDroplets.add(dropletUuid)) {
            return;
        }
        this.destroyedRevivalDropletsTotal = Math.min(3, this.destroyedRevivalDropletsTotal + 1);
        int left = 3 - this.destroyedRevivalDropletsTotal;
        this.entityData.set(MECHANISM_BAR_RATIO, left / 3.0F);
        checkRevivalResolution();
    }

    public void onRevivalDropletMerged() {
        if (!isInRevivalPhase()) {
            return;
        }
        this.mergedDropletsThisCycle++;
        this.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.3F, 1.0F);
        HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.HYDRO, this.position().add(0.0D, 1.2D, 0.0D), 1.6F);
        checkRevivalResolution();
    }

    private void checkRevivalResolution() {
        List<HydroDropletEntity> activeRevival = findArenaDroplets(true);
        if (activeRevival.isEmpty()) {
            if (this.mergedDropletsThisCycle > 0) {
                completeHydroRevival(this.mergedDropletsThisCycle);
            } else {
                finishPermanentDefeat();
            }
        }
    }

    private void completeHydroRevival(int mergedCount) {
        this.setHealth(Math.max(20.0F, this.getMaxHealth() * (0.20F * mergedCount)));
        this.entityData.set(MECHANISM_BAR_RATIO, -1.0F);
        this.playSound(SoundEvents.BEACON_POWER_SELECT, 1.3F, 1.15F);
        enterGuardCruise(8);
    }

    @Override
    protected void tickRevivalPhase(int stateTick) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y * 0.5D, 0.0D);
        if (stateTick % 12 == 0) {
            checkRevivalResolution();
        }
        if (stateTick >= this.stateMaxTicks) {
            List<HydroDropletEntity> remaining = findArenaDroplets(true);
            int surviving = remaining.size() + this.mergedDropletsThisCycle;
            for (HydroDropletEntity d : remaining) {
                d.discard();
            }
            if (surviving <= 0 || this.destroyedRevivalDropletsTotal >= 3) {
                finishPermanentDefeat();
            } else {
                completeHydroRevival(Math.min(this.spawnedDropletsThisCycle, surviving));
            }
        }
    }

    @Override
    public void addAdditionalSaveData(CompoundTag compound) {
        super.addAdditionalSaveData(compound);
        compound.putInt("DestroyedRevivalDropletsTotal", this.destroyedRevivalDropletsTotal);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag compound) {
        super.readAdditionalSaveData(compound);
        this.destroyedRevivalDropletsTotal = compound.getInt("DestroyedRevivalDropletsTotal");
    }
}
