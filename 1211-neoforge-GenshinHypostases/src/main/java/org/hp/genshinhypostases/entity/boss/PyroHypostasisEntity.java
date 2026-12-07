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
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.hp.genshinhypostases.GenshinHypostasesConfig;
import org.hp.genshinhypostases.HypostasisElement;
import org.hp.genshinhypostases.ModRegistry;
import org.hp.genshinhypostases.entity.AbstractHypostasisEntity;
import org.hp.genshinhypostases.entity.sub.ElementalConstructEntity;
import org.hp.genshinhypostases.entity.sub.HypostasisFxEntity;
import org.jetbrains.annotations.Nullable;

// 无相之火（代号：阿因 Ayin）：高密度狂暴压制版 BWIKI「燃烧火盾无缝猛攻 vs 熄灭暴露 + 火种复燃」机制。
// 燃烧态下完全不暴露核心并以极短间隔连续猛攻（巨拳潜地熔岩火海+9连火蝶、二段熔岩蛮牛冲顶火墙、5轮15发爆裂火蟒吐息、高速火球抛洒余烬），迫使玩家尽快用水/冰破盾！
public final class PyroHypostasisEntity extends AbstractHypostasisEntity {
    public static final int STATE_FIST_DIVE_BUTTERFLY = 10;
    public static final int STATE_BULL_CHARGE = 11;
    public static final int STATE_FIRE_SERPENT = 12;
    public static final int STATE_MOLTEN_BALL_ROLL = 13;
    public static final int STATE_TINDER_REIGNITE = 14;

    private static final EntityDataAccessor<Boolean> IGNITED =
            SynchedEntityData.defineId(PyroHypostasisEntity.class, EntityDataSerializers.BOOLEAN);

    private float ignitedShield = 1.0F;
    private Vec3 chargeDir = Vec3.ZERO;
    private final Set<Integer> hitThisPass = new HashSet<>();
    private final Set<UUID> extinguishedTindersThisWave = new HashSet<>();
    private int targetTinderCount = 3;
    private boolean revivalTriggeredOnce = false;

    public PyroHypostasisEntity(EntityType<? extends PyroHypostasisEntity> type, Level level) {
        super(type, level, HypostasisElement.PYRO);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(IGNITED, true);
    }

    @Override
    public HypostasisElement getElement() {
        return HypostasisElement.PYRO;
    }

    @Override
    public String getModelName() {
        return "pyro_hypostasis";
    }

    @Override
    public Item getTrophyDropItem() {
        return ModRegistry.SMOLDERING_PEARL.get();
    }

    public boolean isIgnited() {
        return this.entityData.get(IGNITED);
    }

    private void setIgnitedShield(float val) {
        this.ignitedShield = Mth.clamp(val, 0.0F, 1.0F);
        boolean lit = this.ignitedShield > 0.005F;
        this.entityData.set(IGNITED, lit);
        if (!isInRevivalPhase()) {
            this.entityData.set(MECHANISM_BAR_RATIO, lit ? this.ignitedShield : -1.0F);
        }
    }

    @Override
    protected Component getCustomMechanismBossBarTitle() {
        if (isIgnited() && !isInRevivalPhase()) {
            return Component.translatable("bossbar.genshin_hypostases.pyro_shield", this.getDisplayName());
        }
        return super.getCustomMechanismBossBarTitle();
    }

    @Override
    public void tick() {
        if (!this.level().isClientSide && this.isAlive()) {
            if (isIgnited() && !isInRevivalPhase()) {
                this.entityData.set(MECHANISM_BAR_RATIO, this.ignitedShield);
                if (this.isInWaterRainOrBubble() && this.tickCount % 5 == 0) {
                    damagePyroShield(0.06F);
                }
            }
        }
        super.tick();
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (isIgnited() && !isInRevivalPhase()) {
            ItemStack s = player.getItemInHand(hand);
            if (s.is(Items.WATER_BUCKET) || s.is(Items.POTION) || s.is(Items.WET_SPONGE)
                    || s.is(Items.ICE) || s.is(Items.PACKED_ICE) || s.is(Items.BLUE_ICE)
                    || s.is(ModRegistry.DEW_OF_REPUDIATION.get())) {
                if (!this.level().isClientSide) {
                    damagePyroShield(0.35F);
                    player.getCooldowns().addCooldown(s.getItem(), 12);
                }
                return InteractionResult.sidedSuccess(this.level().isClientSide);
            }
        }
        return super.mobInteract(player, hand);
    }

    @Override
    protected boolean handleSpecialElementalHit(DamageSource source, float amount, @Nullable HypostasisElement incomingElement) {
        if (isIgnited() && !isInRevivalPhase()) {
            float loss;
            if (incomingElement == HypostasisElement.HYDRO) {
                loss = 0.35F;
            } else if (incomingElement == HypostasisElement.CRYO || incomingElement == HypostasisElement.ELECTRO) {
                loss = 0.18F;
            } else if (incomingElement == HypostasisElement.ANEMO || incomingElement == HypostasisElement.GEO) {
                loss = 0.10F;
            } else {
                loss = 0.035F;
                if (source.getEntity() instanceof ServerPlayer sp) {
                    sp.displayClientMessage(Component.translatable("message.genshin_hypostases.pyro_shield_hint")
                            .withStyle(HypostasisElement.HYDRO.chatColor), true);
                }
            }
            damagePyroShield(loss);
            return true;
        }
        return false;
    }

    private void damagePyroShield(float loss) {
        if (!isIgnited()) {
            return;
        }
        float next = Math.max(0.0F, this.ignitedShield - loss);
        this.playSound(SoundEvents.FIRE_EXTINGUISH, 1.15F, 1.15F);
        this.hurtTime = 8;
        setIgnitedShield(next);
        if (next <= 0.005F) {
            // 玩家用水浇灭外焰主动破招：当场打断猛攻并奖励 105 刻长窗口核心暴露！
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.HYDRO, this.position().add(0.0D, 1.25D, 0.0D), 2.3F);
            broadcastHintToPlayers(Component.translatable("message.genshin_hypostases.pyro_extinguished")
                    .withStyle(HypostasisElement.PYRO.chatColor));
            enterCoreExposureWindow(105);
        }
    }

    private void finishSkillAccordingToIgnition() {
        if (isIgnited()) {
            // 燃烧火盾态绝不暴露核心，仅停顿 7 刻立即衔接下一轮狂暴猛攻！
            enterGuardCruise(7);
        } else {
            enterCoreExposureWindow();
        }
    }

    @Override
    protected void selectAndStartNextSkill(LivingEntity target, double distSqr) {
        if (!isIgnited()) {
            if (this.skillCursor % 2 == 0) {
                this.skillCursor++;
                this.extinguishedTindersThisWave.clear();
                this.targetTinderCount = 3;
                switchState(STATE_TINDER_REIGNITE, 88, "tinder_reignite", false, true);
                return;
            }
            this.skillCursor++;
            switchState(STATE_FIRE_SERPENT, 58, "fire_serpent", false, false);
            return;
        }

        int[] pool = {STATE_FIST_DIVE_BUTTERFLY, STATE_BULL_CHARGE, STATE_MOLTEN_BALL_ROLL, STATE_FIRE_SERPENT};
        int pick = pool[this.skillCursor % pool.length];
        this.skillCursor++;

        switch (pick) {
            case STATE_FIST_DIVE_BUTTERFLY -> {
                if (distSqr > 40.0D) {
                    performElementalBlinkTowards(target, 3.8D);
                }
                switchState(STATE_FIST_DIVE_BUTTERFLY, 66, "fist_dive_butterfly", false, false);
            }
            case STATE_BULL_CHARGE -> {
                this.chargeDir = horizontalDirTo(target);
                this.hitThisPass.clear();
                switchState(STATE_BULL_CHARGE, isEnragedPhase() ? 56 : 42, "bull_charge", false, false);
            }
            case STATE_MOLTEN_BALL_ROLL -> {
                this.hitThisPass.clear();
                switchState(STATE_MOLTEN_BALL_ROLL, 62, "molten_ball_roll", false, false);
            }
            default -> switchState(STATE_FIRE_SERPENT, 58, "fire_serpent", false, false);
        }
    }

    @Override
    protected void tickActiveSkill(int stateId, int st, @Nullable LivingEntity target) {
        switch (stateId) {
            case STATE_FIST_DIVE_BUTTERFLY -> tickFistDiveButterfly(st, target);
            case STATE_BULL_CHARGE -> tickBullCharge(st, target);
            case STATE_FIRE_SERPENT -> tickFireSerpent(st, target);
            case STATE_MOLTEN_BALL_ROLL -> tickMoltenBallRoll(st, target);
            case STATE_TINDER_REIGNITE -> tickTinderReignite(st);
            default -> finishSkillAccordingToIgnition();
        }
    }

    // 高速三形态连段：14刻烈焰重拳+三叉火柱 -> 28刻折跃潜地 -> 34刻钻出爆破+持续熔岩火海 -> 50刻火蝶9道爆裂炎刃
    private void tickFistDiveButterfly(int st, @Nullable LivingEntity target) {
        if (target != null && (st < 12 || (st > 20 && st < 32) || (st > 40 && st < 48))) {
            faceEntitySmooth(target, 34.0F);
        }
        if (st == 14) {
            Vec3 hit = this.position().add(getForwardFlat().scale(2.4D));
            this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 1.05F, 1.1F);
            HypostasisFxEntity.spawnSlashArc(this.level(), HypostasisElement.PYRO, this.position().add(0.0D, 1.35D, 0.0D),
                    4.0F, this.getYRot(), 68.0F, 140.0F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.PYRO, hit.add(0.0D, 0.7D, 0.0D), 1.85F);
            dealAreaSkillDamage(hit, 4.2D, GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get(), 0.44D);
            for (int lane = -1; lane <= 1; lane++) {
                float rad = (this.getYRot() + lane * 20.0F) * Mth.DEG_TO_RAD;
                Vec3 p = this.position().add(-Mth.sin(rad) * 5.2D, 0.0D, Mth.cos(rad) * 5.2D);
                HypostasisFxEntity.spawnDelayedStrike(this.level(), this, HypostasisElement.PYRO,
                        new Vec3(p.x, findGroundY(p.x, this.getY(), p.z), p.z), 1.9F, GenshinHypostasesConfig.LIGHT_SKILL_MULTIPLIER.get());
            }
        } else if (st == 28 && target != null) {
            Vec3 old = this.position().add(0.0D, 0.9D, 0.0D);
            double gy = findGroundY(target.getX(), target.getY(), target.getZ());
            this.moveTo(target.getX(), gy, target.getZ(), this.getYRot(), 0.0F);
            HypostasisFxEntity.spawnBlinkTrail(this.level(), HypostasisElement.PYRO, old, this.position().add(0.0D, 0.9D, 0.0D));
        } else if (st == 34) {
            double gy = findGroundY(this.getX(), this.getY(), this.getZ());
            this.playSound(SoundEvents.BLAZE_SHOOT, 1.35F, 0.85F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.PYRO, this.position().add(0.0D, 1.0D, 0.0D), 2.25F);
            HypostasisFxEntity.spawnHazardZone(this.level(), this, HypostasisElement.PYRO,
                    new Vec3(this.getX(), gy, this.getZ()), 3.8F, 100, 0.50D);
            dealAreaSkillDamage(this.position(), 4.5D, GenshinHypostasesConfig.HEAVY_SKILL_MULTIPLIER.get(), 0.48D);
        } else if (st == 50) {
            this.playSound(SoundEvents.BLAZE_SHOOT, 1.35F, 1.2F);
            float baseYaw = this.getYRot();
            Vec3 muzzle = this.position().add(0.0D, 1.5D, 0.0D);
            HypostasisFxEntity.spawnSlashArc(this.level(), HypostasisElement.PYRO, muzzle, 4.6F, baseYaw, 0.0F, 165.0F);
            int half = isEnragedPhase() ? 4 : 3;
            for (int i = -half; i <= half; i++) {
                float rad = (baseYaw + i * 11.5F) * Mth.DEG_TO_RAD;
                Vec3 vel = new Vec3(-Mth.sin(rad), 0.0D, Mth.cos(rad)).normalize().scale(1.14D);
                HypostasisFxEntity.spawnProjectile(this.level(), this, HypostasisElement.PYRO,
                        muzzle, vel, null, GenshinHypostasesConfig.PROJECTILE_SKILL_MULTIPLIER.get(), 1.18F);
            }
        } else if (st >= 66) {
            finishSkillAccordingToIgnition();
        }
    }

    // 熔岩蛮牛极速冲锋 + 沿途火焰裂隙 + 狂暴二连挑顶
    private void tickBullCharge(int st, @Nullable LivingEntity target) {
        if (st <= 9) {
            if (target != null) {
                faceEntitySmooth(target, 36.0F);
                this.chargeDir = horizontalDirTo(target);
            }
            this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        } else if ((st >= 10 && st <= 27) || (isEnragedPhase() && st >= 32 && st <= 46)) {
            if (st == 32) {
                this.hitThisPass.clear();
                if (target != null) {
                    faceEntitySmooth(target, 140.0F);
                    this.chargeDir = horizontalDirTo(target);
                } else {
                    this.chargeDir = this.chargeDir.scale(-1.0D);
                }
                this.playSound(SoundEvents.BLAZE_SHOOT, 1.25F, 1.0F);
            }
            Vec3 v = this.chargeDir.scale(0.95D);
            this.setDeltaMovement(v.x, this.getDeltaMovement().y * 0.5D, v.z);
            if (st % 5 == 0) {
                double gy = findGroundY(this.getX(), this.getY(), this.getZ());
                HypostasisFxEntity.spawnHazardZone(this.level(), this, HypostasisElement.PYRO,
                        new Vec3(this.getX(), gy, this.getZ()), 2.1F, 55, 0.40D);
            }
            float dmg = computeSkillDamage(GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get());
            for (LivingEntity vic : this.level().getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(1.35D), this::isValidCombatTarget)) {
                if (this.hitThisPass.add(vic.getId())) {
                    inflictHypostasisDamage(vic, this, dmg, 0.48D, -this.chargeDir.x, -this.chargeDir.z);
                }
            }
        } else if (st == 28 || (isEnragedPhase() && st == 47)) {
            this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
            this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 1.15F, 0.95F);
            Vec3 gorePos = this.position().add(getForwardFlat().scale(2.0D));
            HypostasisFxEntity.spawnSlashArc(this.level(), HypostasisElement.PYRO, gorePos.add(0.0D, 1.1D, 0.0D),
                    3.6F, this.getYRot(), -65.0F, 140.0F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.PYRO, gorePos.add(0.0D, 1.0D, 0.0D), 1.85F);
            dealAreaSkillDamage(gorePos, 3.9D, GenshinHypostasesConfig.HEAVY_SKILL_MULTIPLIER.get(), 0.52D);
        } else if (st >= this.stateMaxTicks) {
            finishSkillAccordingToIgnition();
        }
    }

    // 烈焰巨蟒高密吐息：5 波 × 3 发高爆溅射追踪火球！
    private void tickFireSerpent(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (target != null) {
            faceEntitySmooth(target, 30.0F);
        }
        if ((st == 10 || st == 18 || st == 26 || st == 34 || st == 42) && target != null) {
            this.playSound(SoundEvents.BLAZE_SHOOT, 1.3F, 1.05F);
            Vec3 muzzle = this.position().add(0.0D, 2.3D, 0.0D);
            Vec3 baseAim = target.getEyePosition().subtract(muzzle).normalize();
            Vec3 side = getForwardFlat().cross(new Vec3(0.0D, 1.0D, 0.0D)).normalize();
            for (int i = -1; i <= 1; i++) {
                Vec3 vel = baseAim.add(side.scale(i * 0.16D)).normalize().scale(1.06D);
                HypostasisFxEntity.spawnProjectile(this.level(), this, HypostasisElement.PYRO,
                        muzzle, vel, i == 0 ? target : null,
                        GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get(), 1.28F);
            }
        } else if (st >= 58) {
            finishSkillAccordingToIgnition();
        }
    }

    // 炽热火球高速追猎翻滚 + 抛洒熔岩溅射弹
    private void tickMoltenBallRoll(int st, @Nullable LivingEntity target) {
        if (st >= 10 && st <= 52) {
            if (target != null) {
                faceEntitySmooth(target, 20.0F);
            }
            Vec3 v = getForwardFlat().scale(0.68D);
            this.setDeltaMovement(v.x, this.getDeltaMovement().y * 0.6D, v.z);
            if (st % 8 == 0) {
                this.hitThisPass.clear();
                HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.PYRO, this.position().add(0.0D, 0.6D, 0.0D), 1.05F);
                Vec3 side = getForwardFlat().cross(new Vec3(0.0D, 1.0D, 0.0D)).normalize();
                for (int s : new int[]{-1, 1}) {
                    HypostasisFxEntity.spawnProjectile(this.level(), this, HypostasisElement.PYRO,
                            this.position().add(0.0D, 1.2D, 0.0D),
                            side.scale(s * 0.65D).add(0.0D, 0.12D, 0.0D),
                            null, GenshinHypostasesConfig.PROJECTILE_SKILL_MULTIPLIER.get(), 1.15F);
                }
            }
            float dmg = computeSkillDamage(GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get());
            for (LivingEntity vic : this.level().getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(1.35D), this::isValidCombatTarget)) {
                if (this.hitThisPass.add(vic.getId())) {
                    inflictHypostasisDamage(vic, this, dmg, 0.45D, -v.x, -v.z);
                }
            }
        } else {
            this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
            if (st >= 62) {
                finishSkillAccordingToIgnition();
            }
        }
    }

    private void tickTinderReignite(int st) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (st == 8) {
            spawnTinderRing(3, 76);
            this.playSound(SoundEvents.FIRECHARGE_USE, 1.3F, 0.9F);
            broadcastHintToPlayers(Component.translatable("message.genshin_hypostases.pyro_reignite_warn")
                    .withStyle(HypostasisElement.PYRO.chatColor));
        } else if (st == 78) {
            List<ElementalConstructEntity> surviving = findActiveTinders();
            int count = surviving.size();
            for (ElementalConstructEntity t : surviving) {
                t.discard();
            }
            if (count > 0) {
                setIgnitedShield(Math.min(1.0F, 0.34F * count));
                this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 1.2F, 1.0F);
                HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.PYRO, this.position().add(0.0D, 1.3D, 0.0D), 2.5F);
                double gy = findGroundY(this.getX(), this.getY(), this.getZ());
                HypostasisFxEntity.spawnExpandingWave(this.level(), this, HypostasisElement.PYRO,
                        new Vec3(this.getX(), gy, this.getZ()), 12.0F, GenshinHypostasesConfig.HEAVY_SKILL_MULTIPLIER.get());
                dealAreaSkillDamage(this.position(), 5.4D, GenshinHypostasesConfig.HEAVY_SKILL_MULTIPLIER.get(), 0.48D);
            }
        } else if (st >= 88) {
            finishSkillAccordingToIgnition();
        }
    }

    private void spawnTinderRing(int count, int lifeTicks) {
        for (int i = 0; i < count; i++) {
            double ang = (Math.PI * 2.0D * i) / count + 0.4D;
            double tx = this.getX() + Math.cos(ang) * 5.2D;
            double tz = this.getZ() + Math.sin(ang) * 5.2D;
            double ty = findGroundY(tx, this.getY(), tz) + 0.85D;
            ElementalConstructEntity.spawnPyroTinder(this.level(), this, new Vec3(tx, ty, tz), lifeTicks);
        }
    }

    private List<ElementalConstructEntity> findActiveTinders() {
        return this.level().getEntitiesOfClass(ElementalConstructEntity.class,
                this.getBoundingBox().inflate(24.0D),
                e -> e.isAlive() && e.getOwnerId() == this.getId()
                        && e.getConstructType() == ElementalConstructEntity.TYPE_PYRO_TINDER);
    }

    public void onTinderExtinguished(UUID tinderUuid) {
        if (!this.extinguishedTindersThisWave.add(tinderUuid)) {
            return;
        }
        int done = this.extinguishedTindersThisWave.size();
        if (isInRevivalPhase()) {
            int left = Math.max(0, this.targetTinderCount - done);
            this.entityData.set(MECHANISM_BAR_RATIO, left / (float) this.targetTinderCount);
            if (left <= 0) {
                finishPermanentDefeat();
            }
        } else if (getStateId() == STATE_TINDER_REIGNITE && done >= this.targetTinderCount) {
            broadcastHintToPlayers(Component.translatable("message.genshin_hypostases.pyro_reignite_broken")
                    .withStyle(HypostasisElement.HYDRO.chatColor));
            enterCoreExposureWindow(105);
        }
    }

    // ==================== 濒死余烬火种复苏机制 ====================

    @Override
    protected boolean canTriggerRevivalPhase() {
        return !this.revivalTriggeredOnce;
    }

    @Override
    protected void startRevivalPhase() {
        this.revivalTriggeredOnce = true;
        this.extinguishedTindersThisWave.clear();
        this.targetTinderCount = 3;
        setIgnitedShield(0.0F);
        int dur = GenshinHypostasesConfig.REVIVAL_DURATION_TICKS.get();
        switchState(STATE_REVIVAL, dur, "revival_dormant", true, false);
        this.entityData.set(MECHANISM_BAR_RATIO, 1.0F);
        this.playSound(SoundEvents.FIRECHARGE_USE, 1.4F, 0.8F);
        broadcastHintToPlayers(Component.translatable("message.genshin_hypostases.pyro_revival_start")
                .withStyle(HypostasisElement.PYRO.chatColor));
        spawnTinderRing(3, dur + 15);
    }

    @Override
    protected void tickRevivalPhase(int stateTick) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y * 0.5D, 0.0D);
        if (stateTick >= this.stateMaxTicks) {
            List<ElementalConstructEntity> left = findActiveTinders();
            int count = left.size();
            for (ElementalConstructEntity t : left) {
                t.discard();
            }
            if (count <= 0) {
                finishPermanentDefeat();
            } else {
                this.setHealth(Math.max(20.0F, this.getMaxHealth() * (0.20F * count)));
                setIgnitedShield(Math.min(1.0F, 0.34F * count));
                this.playSound(SoundEvents.BEACON_POWER_SELECT, 1.3F, 1.05F);
                enterGuardCruise(8);
            }
        }
    }

    @Override
    public void addAdditionalSaveData(CompoundTag compound) {
        super.addAdditionalSaveData(compound);
        compound.putFloat("IgnitedShield", this.ignitedShield);
        compound.putBoolean("RevivalTriggeredOnce", this.revivalTriggeredOnce);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag compound) {
        super.readAdditionalSaveData(compound);
        if (compound.contains("IgnitedShield")) {
            setIgnitedShield(compound.getFloat("IgnitedShield"));
        }
        this.revivalTriggeredOnce = compound.getBoolean("RevivalTriggeredOnce");
    }
}
