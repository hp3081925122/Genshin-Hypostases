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

// 无相之火（代号：阿因 Ayin）：严格还原原神 BWIKI「燃烧火盾态 vs 熄灭暴露态 + 炽焰火种复燃」双态核心机制。
// 1. 燃烧态（出场默认携带烈焰护盾）：招式结束后核心不暴露，需用水瓶、水桶、雪球、冰块、排异之露、雨水或水/冰/雷共鸣浇灭外焰护盾！
// 2. 熄灭态：火盾清零瞬间陷入长时间瘫痪暴露核心；随后尝试召唤 3 枚「炽焰火种」复燃，提前扑灭全部火种可再次打断复燃并延长输出窗口！
// 技能包含：巨拳·潜地·火蝶三形态连招、熔岩蛮牛冲顶、烈焰巨蟒三连吐息、炽热火球翻滚碾压、火种复燃仪式。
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
                // 接触水源或淋雨会持续浇灭无相之火外焰护盾
                if (this.isInWaterRainOrBubble() && this.tickCount % 5 == 0) {
                    damagePyroShield(0.06F);
                }
            }
        }
        super.tick();
    }

    // 支持生存玩家直接手持水桶、水瓶、湿海绵、冰块或排异之露对准无相之火右键泼水削盾！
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
                loss = 0.04F;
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
        this.playSound(SoundEvents.FIRE_EXTINGUISH, 1.1F, 1.15F);
        this.hurtTime = 8;
        setIgnitedShield(next);
        if (next <= 0.005F) {
            // 外焰彻底熄灭！当场中断当前招式并进入 115 刻长窗口瘫痪暴露核心！
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.HYDRO, this.position().add(0.0D, 1.25D, 0.0D), 2.1F);
            broadcastHintToPlayers(Component.translatable("message.genshin_hypostases.pyro_extinguished")
                    .withStyle(HypostasisElement.PYRO.chatColor));
            enterCoreExposureWindow(115);
        }
    }

    private void finishSkillAccordingToIgnition() {
        if (isIgnited()) {
            // BWIKI 核心设定：燃烧态下无相之火核心被烈焰包裹，招式结束后绝不暴露核心！
            enterGuardCruise(22);
        } else {
            enterCoreExposureWindow();
        }
    }

    @Override
    protected void selectAndStartNextSkill(LivingEntity target, double distSqr) {
        if (!isIgnited()) {
            // 熄灭态下交替施展烈焰吐息与「火种复燃仪式」
            if (this.skillCursor % 2 == 0) {
                this.skillCursor++;
                this.extinguishedTindersThisWave.clear();
                this.targetTinderCount = 3;
                switchState(STATE_TINDER_REIGNITE, 96, "tinder_reignite", false, true);
                return;
            }
            this.skillCursor++;
            switchState(STATE_FIRE_SERPENT, 72, "fire_serpent", false, false);
            return;
        }

        int[] pool = {STATE_FIST_DIVE_BUTTERFLY, STATE_BULL_CHARGE, STATE_MOLTEN_BALL_ROLL, STATE_FIRE_SERPENT};
        int pick = pool[this.skillCursor % pool.length];
        this.skillCursor++;

        switch (pick) {
            case STATE_FIST_DIVE_BUTTERFLY -> switchState(STATE_FIST_DIVE_BUTTERFLY, 84, "fist_dive_butterfly", false, false);
            case STATE_BULL_CHARGE -> {
                this.chargeDir = horizontalDirTo(target);
                this.hitThisPass.clear();
                switchState(STATE_BULL_CHARGE, 52, "bull_charge", false, false);
            }
            case STATE_MOLTEN_BALL_ROLL -> {
                this.hitThisPass.clear();
                switchState(STATE_MOLTEN_BALL_ROLL, 72, "molten_ball_roll", false, false);
            }
            default -> switchState(STATE_FIRE_SERPENT, 72, "fire_serpent", false, false);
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

    // 巨拳重砸（19刻） -> 潜地钻出爆破（44刻） -> 烈焰火蝶扇形刃（65刻）
    private void tickFistDiveButterfly(int st, @Nullable LivingEntity target) {
        if (target != null && (st < 15 || (st > 25 && st < 38) || (st > 50 && st < 60))) {
            faceEntitySmooth(target, 26.0F);
        }
        if (st == 19) {
            Vec3 hit = this.position().add(getForwardFlat().scale(2.2D));
            this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 0.95F, 1.1F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.PYRO, hit.add(0.0D, 0.7D, 0.0D), 1.65F);
            dealAreaSkillDamage(hit, 3.8D, GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get(), 0.42D);
        } else if (st == 36 && target != null) {
            double gy = findGroundY(target.getX(), target.getY(), target.getZ());
            this.moveTo(target.getX(), gy, target.getZ(), this.getYRot(), 0.0F);
        } else if (st == 44) {
            this.playSound(SoundEvents.BLAZE_SHOOT, 1.3F, 0.85F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.PYRO, this.position().add(0.0D, 1.0D, 0.0D), 1.9F);
            dealAreaSkillDamage(this.position(), 4.1D, GenshinHypostasesConfig.HEAVY_SKILL_MULTIPLIER.get(), 0.48D);
        } else if (st == 65) {
            this.playSound(SoundEvents.BLAZE_SHOOT, 1.25F, 1.2F);
            float baseYaw = this.getYRot();
            Vec3 muzzle = this.position().add(0.0D, 1.5D, 0.0D);
            for (int i = -2; i <= 2; i++) {
                float rad = (baseYaw + i * 13.0F) * Mth.DEG_TO_RAD;
                Vec3 vel = new Vec3(-Mth.sin(rad), 0.0D, Mth.cos(rad)).normalize().scale(0.86D);
                HypostasisFxEntity.spawnProjectile(this.level(), this, HypostasisElement.PYRO,
                        muzzle, vel, null, GenshinHypostasesConfig.PROJECTILE_SKILL_MULTIPLIER.get());
            }
        } else if (st >= 84) {
            finishSkillAccordingToIgnition();
        }
    }

    // 熔岩蛮牛冲锋与挑顶
    private void tickBullCharge(int st, @Nullable LivingEntity target) {
        if (st <= 13) {
            if (target != null) {
                faceEntitySmooth(target, 28.0F);
                this.chargeDir = horizontalDirTo(target);
            }
            this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        } else if (st <= 37) {
            Vec3 v = this.chargeDir.scale(0.70D);
            this.setDeltaMovement(v.x, this.getDeltaMovement().y * 0.5D, v.z);
            float dmg = computeSkillDamage(GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get());
            for (LivingEntity vic : this.level().getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(1.25D), this::isValidCombatTarget)) {
                if (this.hitThisPass.add(vic.getId())) {
                    if (vic.hurt(this.damageSources().mobAttack(this), dmg)) {
                        vic.igniteForSeconds(4.0F);
                        applyControlledKnockback(vic, 0.48D, -this.chargeDir.x, -this.chargeDir.z);
                    }
                }
            }
        } else if (st == 38) {
            this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
            this.playSound(SoundEvents.BLAZE_SHOOT, 1.2F, 0.9F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.PYRO, this.position().add(getForwardFlat().scale(1.8D)).add(0.0D, 1.0D, 0.0D), 1.6F);
            dealAreaSkillDamage(this.position().add(getForwardFlat().scale(1.8D)), 3.5D,
                    GenshinHypostasesConfig.HEAVY_SKILL_MULTIPLIER.get(), 0.50D);
        } else if (st >= 52) {
            finishSkillAccordingToIgnition();
        }
    }

    // 烈焰巨蟒三连火球吐息
    private void tickFireSerpent(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (target != null) {
            faceEntitySmooth(target, 24.0F);
        }
        if ((st == 18 || st == 34 || st == 50) && target != null) {
            this.playSound(SoundEvents.BLAZE_SHOOT, 1.2F, 1.05F);
            Vec3 muzzle = this.position().add(0.0D, 2.3D, 0.0D);
            Vec3 vel = target.getEyePosition().subtract(muzzle).normalize().scale(0.84D);
            HypostasisFxEntity.spawnProjectile(this.level(), this, HypostasisElement.PYRO,
                    muzzle, vel, target, GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get());
        } else if (st >= 72) {
            finishSkillAccordingToIgnition();
        }
    }

    // 炽热火球持续追踪翻滚碾压
    private void tickMoltenBallRoll(int st, @Nullable LivingEntity target) {
        if (st >= 14 && st <= 58) {
            if (target != null) {
                faceEntitySmooth(target, 12.0F);
            }
            Vec3 v = getForwardFlat().scale(0.46D);
            this.setDeltaMovement(v.x, this.getDeltaMovement().y * 0.6D, v.z);
            if (st % 10 == 0) {
                this.hitThisPass.clear();
                HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.PYRO, this.position().add(0.0D, 0.6D, 0.0D), 0.95F);
            }
            float dmg = computeSkillDamage(GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get());
            for (LivingEntity vic : this.level().getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(1.2D), this::isValidCombatTarget)) {
                if (this.hitThisPass.add(vic.getId())) {
                    if (vic.hurt(this.damageSources().mobAttack(this), dmg)) {
                        vic.igniteForSeconds(3.0F);
                        applyControlledKnockback(vic, 0.42D, -v.x, -v.z);
                    }
                }
            }
        } else {
            this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
            if (st >= 72) {
                finishSkillAccordingToIgnition();
            }
        }
    }

    // 熄灭态下的「火种复燃仪式」：核心暴露并召唤 3 枚炽焰火种，全数扑灭即打断复燃！
    private void tickTinderReignite(int st) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (st == 10) {
            spawnTinderRing(3, 82);
            this.playSound(SoundEvents.FIRECHARGE_USE, 1.3F, 0.9F);
            broadcastHintToPlayers(Component.translatable("message.genshin_hypostases.pyro_reignite_warn")
                    .withStyle(HypostasisElement.PYRO.chatColor));
        } else if (st == 86) {
            List<ElementalConstructEntity> surviving = findActiveTinders();
            int count = surviving.size();
            for (ElementalConstructEntity t : surviving) {
                t.discard();
            }
            if (count > 0) {
                setIgnitedShield(Math.min(1.0F, 0.34F * count));
                this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 1.1F, 1.0F);
                HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.PYRO, this.position().add(0.0D, 1.3D, 0.0D), 2.2F);
                dealAreaSkillDamage(this.position(), 5.0D, GenshinHypostasesConfig.HEAVY_SKILL_MULTIPLIER.get(), 0.45D);
            }
        } else if (st >= 96) {
            finishSkillAccordingToIgnition();
        }
    }

    private void spawnTinderRing(int count, int lifeTicks) {
        for (int i = 0; i < count; i++) {
            double ang = (Math.PI * 2.0D * i) / count + 0.4D;
            double tx = this.getX() + Math.cos(ang) * 4.8D;
            double tz = this.getZ() + Math.sin(ang) * 4.8D;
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
            // 全部火种被提前浇灭，复燃失败，奖励额外 105 刻核心暴露输出时间！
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
                this.setHealth(Math.max(15.0F, this.getMaxHealth() * (0.16F * count)));
                setIgnitedShield(Math.min(1.0F, 0.34F * count));
                this.playSound(SoundEvents.BEACON_POWER_SELECT, 1.3F, 1.05F);
                enterGuardCruise(24);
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
