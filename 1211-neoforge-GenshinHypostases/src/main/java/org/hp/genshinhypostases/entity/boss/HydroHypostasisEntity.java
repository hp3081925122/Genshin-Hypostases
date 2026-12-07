package org.hp.genshinhypostases.entity.boss;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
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

// 无相之水（代号：赫 He）：严格还原原神 BWIKI「明暗双生水滴（玩家可拦截治疗球吃球回血！）+ 跃豚与巨浪合掌 + 爬行水滴复苏」全套机制。
// 技能包含：碧海跃豚扑击、潮汐水滴召唤（浅蓝治愈水滴 + 深蓝自爆水滴）、水龙卷暴雨阵、禁锢水泡与双浪合掌。
// 濒死复苏：外圈生成 3 只向中央爬行的复苏水滴，在它们触碰核心前用草/冰/火/雷或武器将其全数拦截消灭即可彻底击败！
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
                switchState(STATE_DOLPHIN_LEAP, 56, "dolphin_leap", false, false);
            }
            case STATE_TIDAL_BLESSING -> switchState(STATE_TIDAL_BLESSING, 52, "tidal_blessing", false, false);
            case STATE_WATER_TORNADO_RAIN -> switchState(STATE_WATER_TORNADO_RAIN, 92, "water_tornado_rain", false, false);
            default -> switchState(STATE_BUBBLE_TRAP_CLAP, 64, "bubble_trap_clap", false, false);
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

    // 碧海跃豚：化作水海豚跃起抛物线扑砸地面掀起水浪
    private void tickDolphinLeap(int st, @Nullable LivingEntity target) {
        if (st <= 11) {
            if (target != null) {
                faceEntitySmooth(target, 26.0F);
                this.leapDir = horizontalDirTo(target);
            }
            this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        } else if (st == 12) {
            this.playSound(SoundEvents.DOLPHIN_JUMP, 1.3F, 1.0F);
            this.setDeltaMovement(this.leapDir.x * 0.55D, 0.52D, this.leapDir.z * 0.55D);
        } else if (st > 12 && st < 34) {
            this.setDeltaMovement(this.leapDir.x * 0.42D, this.getDeltaMovement().y - 0.04D, this.leapDir.z * 0.42D);
        } else if (st == 35) {
            this.setDeltaMovement(0.0D, 0.0D, 0.0D);
            double gy = findGroundY(this.getX(), this.getY(), this.getZ());
            this.playSound(SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 1.3F, 0.9F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.HYDRO, new Vec3(this.getX(), gy + 0.7D, this.getZ()), 1.9F);
            HypostasisFxEntity.spawnExpandingWave(this.level(), this, HypostasisElement.HYDRO,
                    new Vec3(this.getX(), gy, this.getZ()), 9.0F, GenshinHypostasesConfig.LIGHT_SKILL_MULTIPLIER.get());
            dealAreaSkillDamage(this.position(), 4.2D, GenshinHypostasesConfig.HEAVY_SKILL_MULTIPLIER.get(), 0.46D);
        } else if (st >= 56) {
            enterCoreExposureWindow();
        }
    }

    // 潮汐水滴召唤：同时召唤 1 只浅天蓝「治愈水滴」与 1 只深海蓝「爆裂水滴」
    private void tickTidalBlessing(int st) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (st == 22) {
            this.playSound(SoundEvents.BUBBLE_COLUMN_UPWARDS_AMBIENT, 1.35F, 1.1F);
            for (int role = 0; role <= 1; role++) {
                double ang = role * Math.PI + this.random.nextDouble() * 0.5D;
                double dx = this.getX() + Math.cos(ang) * 4.6D;
                double dz = this.getZ() + Math.sin(ang) * 4.6D;
                double dy = findGroundY(dx, this.getY(), dz);
                HydroDropletEntity drop = new HydroDropletEntity(ModRegistry.HYDRO_DROPLET.get(), this.level());
                drop.moveTo(dx, dy, dz, 0.0F, 0.0F);
                drop.setup(this, role);
                this.level().addFreshEntity(drop);
                HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.HYDRO, new Vec3(dx, dy + 0.5D, dz), 1.0F);
            }
        } else if (st >= 52) {
            enterCoreExposureWindow();
        }
    }

    // 水龙卷暴雨阵：中心暴露核心，同时巡游水龙卷并连续降下四轮追踪激流暴雨
    private void tickWaterTornadoRain(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (st == 16) {
            this.entityData.set(CORE_EXPOSED, true);
            Vec3 drift = target != null ? horizontalDirTo(target).scale(0.10D) : getForwardFlat().scale(0.10D);
            double gy = findGroundY(this.getX(), this.getY(), this.getZ());
            HypostasisFxEntity.spawnMovingTornado(this.level(), this,
                    new Vec3(this.getX() + drift.x * 16.0D, gy, this.getZ() + drift.z * 16.0D), drift, 76);
        } else if (st == 20 || st == 36 || st == 52 || st == 68) {
            Vec3 pos = target != null ? target.position() : this.position().add(getForwardFlat().scale(3.5D));
            double gy = findGroundY(pos.x, pos.y, pos.z);
            HypostasisFxEntity.spawnDelayedStrike(this.level(), this, HypostasisElement.HYDRO,
                    new Vec3(pos.x, gy, pos.z), 2.2F, GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get());
        } else if (st == 78) {
            this.entityData.set(CORE_EXPOSED, false);
        } else if (st >= 92) {
            enterCoreExposureWindow(60);
        }
    }

    // 禁锢水泡与双浪合掌
    private void tickBubbleTrapClap(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (target != null && st < 34) {
            faceEntitySmooth(target, 24.0F);
        }
        if (st == 14) {
            this.playSound(SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, 1.25F, 1.1F);
            Vec3 anchor = target != null ? target.position() : this.position();
            for (int i = 0; i < 3; i++) {
                double ang = (Math.PI * 2.0D * i) / 3.0D + this.random.nextDouble() * 0.5D;
                double bx = anchor.x + Math.cos(ang) * 2.8D;
                double bz = anchor.z + Math.sin(ang) * 2.8D;
                double by = findGroundY(bx, anchor.y, bz);
                HypostasisFxEntity.spawnHydroTrapBubble(this.level(), this, new Vec3(bx, by, bz), 85);
            }
        } else if (st == 42) {
            Vec3 clapCenter = this.position().add(getForwardFlat().scale(2.5D));
            double gy = findGroundY(clapCenter.x, clapCenter.y, clapCenter.z);
            this.playSound(SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 1.4F, 0.8F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.HYDRO, clapCenter.add(0.0D, 1.2D, 0.0D), 2.1F);
            HypostasisFxEntity.spawnExpandingWave(this.level(), this, HypostasisElement.HYDRO,
                    new Vec3(clapCenter.x, gy, clapCenter.z), 10.5F, GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get());
            dealAreaSkillDamage(clapCenter, 4.6D, GenshinHypostasesConfig.HEAVY_SKILL_MULTIPLIER.get(), 0.50D);
        } else if (st >= 64) {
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

        int dur = GenshinHypostasesConfig.REVIVAL_DURATION_TICKS.get() + 40;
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
        HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.HYDRO, this.position().add(0.0D, 1.2D, 0.0D), 1.5F);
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
        this.setHealth(Math.max(15.0F, this.getMaxHealth() * (0.18F * mergedCount)));
        this.entityData.set(MECHANISM_BAR_RATIO, -1.0F);
        this.playSound(SoundEvents.BEACON_POWER_SELECT, 1.3F, 1.15F);
        enterGuardCruise(25);
    }

    @Override
    protected void tickRevivalPhase(int stateTick) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y * 0.5D, 0.0D);
        if (stateTick % 15 == 0) {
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
