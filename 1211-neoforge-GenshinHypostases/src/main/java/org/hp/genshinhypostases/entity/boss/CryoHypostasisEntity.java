package org.hp.genshinhypostases.entity.boss;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.hp.genshinhypostases.GenshinHypostasesConfig;
import org.hp.genshinhypostases.HypostasisElement;
import org.hp.genshinhypostases.ModRegistry;
import org.hp.genshinhypostases.entity.AbstractHypostasisEntity;
import org.hp.genshinhypostases.entity.sub.CryoFrostFruitEntity;
import org.hp.genshinhypostases.entity.sub.HypostasisFxEntity;
import org.jetbrains.annotations.Nullable;

// 无相之冰（代号：达勒特 Daleth）：严格还原原神 BWIKI 严寒冰雾、冰轮往返冲刺与「击打霜之实破除复苏冰盾」核心机制。
// 技能包含：寒冰战轮（两段折返高速碾压）、涌泉冰柱喷发、浮空追猎冰锥阵、极寒冰环剑雨。
// 濒死复苏：裹入坚固再生冰护盾并向外抛射「霜之实」，玩家站在霜之实后方挥击将其击飞砸回无相之冰（或配合火元素融化）即可轰碎护盾彻底击败！
public final class CryoHypostasisEntity extends AbstractHypostasisEntity {
    public static final int STATE_FROST_WHEEL = 10;
    public static final int STATE_ICICLE_FOUNTAIN = 11;
    public static final int STATE_TRACKING_NEEDLES = 12;
    public static final int STATE_FROST_RING_RAIN = 13;

    private Vec3 wheelDir = Vec3.ZERO;
    private final Set<Integer> wheelHitIds = new HashSet<>();
    private float cryoRevivalShield = 1.0F;
    private int revivalCyclesTriggered = 0;

    public CryoHypostasisEntity(EntityType<? extends CryoHypostasisEntity> type, Level level) {
        super(type, level, HypostasisElement.CRYO);
    }

    @Override
    public HypostasisElement getElement() {
        return HypostasisElement.CRYO;
    }

    @Override
    public String getModelName() {
        return "cryo_hypostasis";
    }

    @Override
    public Item getTrophyDropItem() {
        return ModRegistry.CRYSTALLINE_BLOOM.get();
    }

    @Override
    protected Component getCustomMechanismBossBarTitle() {
        return Component.translatable("bossbar.genshin_hypostases.cryo_shield", this.getDisplayName());
    }

    @Override
    public void tick() {
        super.tick();
        // 严寒气场：交战期间柔和叠加附近玩家的冰冻值，手持火源或靠近场地四周「遗迹之烛」篝火可实时消退严寒！
        if (!this.level().isClientSide && this.isAlive() && this.getTarget() != null && this.tickCount % 15 == 0) {
            AABB chillBox = this.getBoundingBox().inflate(15.0D, 5.0D, 15.0D);
            for (Player p : this.level().getEntitiesOfClass(Player.class, chillBox, this::isValidCombatTarget)) {
                if (isHoldingWarmItem(p) || p.isOnFire() || isNearWarmHeatSource(p)) {
                    p.setTicksFrozen(Math.max(0, p.getTicksFrozen() - 26));
                } else {
                    int cap = p.getTicksRequiredToFreeze() + 10;
                    p.setTicksFrozen(Math.min(cap, p.getTicksFrozen() + 6));
                }
            }
        }
    }

    private static boolean isHoldingWarmItem(Player p) {
        ItemStack main = p.getMainHandItem();
        ItemStack off = p.getOffhandItem();
        return isWarmStack(main) || isWarmStack(off);
    }

    private static boolean isWarmStack(ItemStack s) {
        return s.is(Items.TORCH) || s.is(Items.CAMPFIRE) || s.is(Items.LANTERN)
                || s.is(Items.FLINT_AND_STEEL) || s.is(Items.BLAZE_ROD) || s.is(Items.LAVA_BUCKET)
                || s.is(ModRegistry.SMOLDERING_PEARL.get());
    }

    // 检测玩家是否靠近雪山场地四周点燃的「遗迹之烛」火盆柱、篝火或火焰热源
    private static boolean isNearWarmHeatSource(Player p) {
        BlockPos origin = p.blockPosition();
        Level lvl = p.level();
        for (BlockPos check : BlockPos.betweenClosed(origin.offset(-4, -2, -4), origin.offset(4, 3, 4))) {
            BlockState st = lvl.getBlockState(check);
            if (st.getBlock() instanceof CampfireBlock && st.getValue(CampfireBlock.LIT)) {
                return true;
            }
            if (st.getBlock() instanceof BaseFireBlock || st.is(Blocks.LAVA) || st.is(Blocks.MAGMA_BLOCK)) {
                return true;
            }
        }
        return false;
    }

    @Override
    protected void selectAndStartNextSkill(LivingEntity target, double distSqr) {
        int[] pool = distSqr > 40.0D
                ? new int[]{STATE_FROST_WHEEL, STATE_TRACKING_NEEDLES, STATE_FROST_RING_RAIN, STATE_ICICLE_FOUNTAIN}
                : new int[]{STATE_FROST_WHEEL, STATE_ICICLE_FOUNTAIN, STATE_FROST_RING_RAIN, STATE_TRACKING_NEEDLES};
        int pick = pool[this.skillCursor % pool.length];
        this.skillCursor++;

        switch (pick) {
            case STATE_FROST_WHEEL -> {
                this.wheelDir = horizontalDirTo(target);
                this.wheelHitIds.clear();
                switchState(STATE_FROST_WHEEL, 72, "frost_wheel", false, false);
            }
            case STATE_ICICLE_FOUNTAIN -> switchState(STATE_ICICLE_FOUNTAIN, 64, "icicle_fountain", false, false);
            case STATE_TRACKING_NEEDLES -> switchState(STATE_TRACKING_NEEDLES, 68, "tracking_needles", false, false);
            default -> switchState(STATE_FROST_RING_RAIN, 80, "frost_ring_rain", false, false);
        }
    }

    @Override
    protected void tickActiveSkill(int stateId, int st, @Nullable LivingEntity target) {
        switch (stateId) {
            case STATE_FROST_WHEEL -> tickFrostWheel(st, target);
            case STATE_ICICLE_FOUNTAIN -> tickIcicleFountain(st, target);
            case STATE_TRACKING_NEEDLES -> tickTrackingNeedles(st, target);
            case STATE_FROST_RING_RAIN -> tickFrostRingRain(st, target);
            default -> enterCoreExposureWindow();
        }
    }

    // 寒冰战轮：化为高速旋转锯齿冰轮突进，第 36 刻急停折返进行二段追击
    private void tickFrostWheel(int st, @Nullable LivingEntity target) {
        if (st <= 11) {
            if (target != null) {
                faceEntitySmooth(target, 28.0F);
                this.wheelDir = horizontalDirTo(target);
            }
            this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
            if (st == 11) {
                this.playSound(SoundEvents.GLASS_BREAK, 1.1F, 1.3F);
            }
        } else if (st <= 34 || (st >= 43 && st <= 63)) {
            if (st == 43) {
                this.wheelHitIds.clear();
                if (target != null) {
                    faceEntitySmooth(target, 90.0F);
                    this.wheelDir = horizontalDirTo(target);
                } else {
                    this.wheelDir = this.wheelDir.scale(-1.0D);
                }
                this.playSound(SoundEvents.TRIDENT_RIPTIDE_2.value(), 1.1F, 1.15F);
            }
            Vec3 vel = this.wheelDir.scale(0.68D);
            this.setDeltaMovement(vel.x, this.getDeltaMovement().y * 0.5D, vel.z);
            if (st % 4 == 0) {
                HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.CRYO, this.position().add(0.0D, 0.5D, 0.0D), 0.75F);
            }
            float dmg = computeSkillDamage(GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get());
            for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(1.25D), this::isValidCombatTarget)) {
                if (this.wheelHitIds.add(v.getId())) {
                    if (v.hurt(this.damageSources().mobAttack(this), dmg)) {
                        applyControlledKnockback(v, 0.44D, -this.wheelDir.x, -this.wheelDir.z);
                        v.setTicksFrozen(Math.min(v.getTicksRequiredToFreeze() + 40, v.getTicksFrozen() + 60));
                    }
                }
            }
        } else {
            this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
            if (st >= 72) {
                enterCoreExposureWindow();
            }
        }
    }

    // 涌泉冰柱：连续三次在目标脚下喷发寒冰地刺
    private void tickIcicleFountain(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (st == 14 || st == 28 || st == 42) {
            this.playSound(SoundEvents.AMETHYST_CLUSTER_BREAK, 1.2F, 1.0F);
            Vec3 pos = target != null ? target.position() : this.position().add(getForwardFlat().scale(4.0D));
            double gy = findGroundY(pos.x, pos.y, pos.z);
            HypostasisFxEntity.spawnDelayedStrike(this.level(), this, HypostasisElement.CRYO,
                    new Vec3(pos.x, gy, pos.z), 2.2F, GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get());
            if (st == 14) {
                dealAreaSkillDamage(this.position(), 3.2D, GenshinHypostasesConfig.LIGHT_SKILL_MULTIPLIER.get(), 0.35D);
            }
        } else if (st >= 64) {
            enterCoreExposureWindow();
        }
    }

    // 追猎冰锥阵：展开冰晶星阵发射三轮扇形微追踪冰棱
    private void tickTrackingNeedles(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (target != null) {
            faceEntitySmooth(target, 24.0F);
        }
        if ((st == 16 || st == 30 || st == 44) && target != null) {
            this.playSound(SoundEvents.GLASS_PLACE, 1.15F, 1.45F);
            float baseYaw = this.getYRot();
            Vec3 muzzle = this.position().add(0.0D, 1.85D, 0.0D);
            for (int i = -1; i <= 1; i++) {
                float rad = (baseYaw + i * 16.0F) * Mth.DEG_TO_RAD;
                Vec3 dir = new Vec3(-Mth.sin(rad), -0.05D, Mth.cos(rad)).normalize().scale(0.80D);
                HypostasisFxEntity.spawnProjectile(this.level(), this, HypostasisElement.CRYO,
                        muzzle, dir, target, GenshinHypostasesConfig.PROJECTILE_SKILL_MULTIPLIER.get());
            }
        } else if (st >= 68) {
            enterCoreExposureWindow();
        }
    }

    // 极寒冰环剑雨：降下四波环形冰锥雨并在收招时爆发扩散霜环
    private void tickFrostRingRain(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (st == 16 || st == 26 || st == 36 || st == 46) {
            for (int k = 0; k < 2; k++) {
                double ang = this.random.nextDouble() * Math.PI * 2.0D;
                double r = 2.5D + this.random.nextDouble() * 6.5D;
                double sx = this.getX() + Math.cos(ang) * r;
                double sz = this.getZ() + Math.sin(ang) * r;
                if (k == 0 && target != null) {
                    sx = target.getX() + (this.random.nextDouble() - 0.5D) * 1.8D;
                    sz = target.getZ() + (this.random.nextDouble() - 0.5D) * 1.8D;
                }
                double sy = findGroundY(sx, this.getY(), sz);
                HypostasisFxEntity.spawnDelayedStrike(this.level(), this, HypostasisElement.CRYO,
                        new Vec3(sx, sy, sz), 1.85F, GenshinHypostasesConfig.PROJECTILE_SKILL_MULTIPLIER.get());
            }
        } else if (st == 56) {
            double gy = findGroundY(this.getX(), this.getY(), this.getZ());
            this.playSound(SoundEvents.GLASS_BREAK, 1.35F, 0.85F);
            HypostasisFxEntity.spawnExpandingWave(this.level(), this, HypostasisElement.CRYO,
                    new Vec3(this.getX(), gy, this.getZ()), 12.5F, GenshinHypostasesConfig.HEAVY_SKILL_MULTIPLIER.get());
        } else if (st >= 80) {
            enterCoreExposureWindow();
        }
    }

    // ==================== 濒死再生冰盾与「击打霜之实」破盾机制 ====================

    @Override
    protected boolean handleSpecialElementalHit(DamageSource source, float amount, @Nullable HypostasisElement incomingElement) {
        if (isInRevivalPhase()) {
            if (incomingElement == HypostasisElement.PYRO) {
                damageRevivalIceShield(0.15F);
                return true;
            }
            if (incomingElement == HypostasisElement.ELECTRO || incomingElement == HypostasisElement.GEO) {
                damageRevivalIceShield(0.06F);
                return true;
            }
        }
        return false;
    }

    @Override
    protected boolean canTriggerRevivalPhase() {
        return this.revivalCyclesTriggered < 3;
    }

    @Override
    protected void startRevivalPhase() {
        this.revivalCyclesTriggered++;
        this.cryoRevivalShield = Math.max(0.36F, 1.0F - (this.revivalCyclesTriggered - 1) * 0.25F);
        int dur = GenshinHypostasesConfig.REVIVAL_DURATION_TICKS.get();
        switchState(STATE_REVIVAL, dur, "revival_dormant", true, false);
        this.entityData.set(MECHANISM_BAR_RATIO, this.cryoRevivalShield);
        this.playSound(SoundEvents.BEACON_ACTIVATE, 1.35F, 1.15F);
        broadcastHintToPlayers(Component.translatable("message.genshin_hypostases.cryo_revival_start")
                .withStyle(HypostasisElement.CRYO.chatColor));
    }

    public void onStruckByReturnedFrostFruit() {
        if (!isInRevivalPhase()) {
            return;
        }
        damageRevivalIceShield(0.36F);
    }

    private void damageRevivalIceShield(float delta) {
        this.cryoRevivalShield = Math.max(0.0F, this.cryoRevivalShield - delta);
        this.entityData.set(MECHANISM_BAR_RATIO, this.cryoRevivalShield);
        this.hurtTime = 8;
        if (this.cryoRevivalShield <= 0.005F) {
            discardArenaFrostFruits();
            finishPermanentDefeat();
        }
    }

    private void launchFrostFruitWave() {
        this.playSound(SoundEvents.SNOW_PLACE, 1.3F, 0.9F);
        for (int i = 0; i < 3; i++) {
            double ang = (Math.PI * 2.0D * i) / 3.0D + this.random.nextDouble() * 0.45D;
            double fx = this.getX() + Math.cos(ang) * 6.0D;
            double fz = this.getZ() + Math.sin(ang) * 6.0D;
            double fy = findGroundY(fx, this.getY(), fz) + 0.35D;
            CryoFrostFruitEntity fruit = new CryoFrostFruitEntity(ModRegistry.CRYO_FROST_FRUIT.get(), this.level());
            fruit.moveTo(fx, fy, fz, 0.0F, 0.0F);
            fruit.bindOwner(this);
            this.level().addFreshEntity(fruit);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.CRYO, new Vec3(fx, fy + 0.4D, fz), 0.9F);
        }
    }

    private void discardArenaFrostFruits() {
        List<CryoFrostFruitEntity> fruits = this.level().getEntitiesOfClass(CryoFrostFruitEntity.class,
                this.getBoundingBox().inflate(28.0D), f -> f.isAlive() && f.resolveOwner() == this);
        for (CryoFrostFruitEntity f : fruits) {
            f.discard();
        }
    }

    @Override
    protected void tickRevivalPhase(int stateTick) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y * 0.5D, 0.0D);
        if (stateTick == 12 || stateTick == 120 || stateTick == 225) {
            launchFrostFruitWave();
        }
        if (stateTick >= this.stateMaxTicks) {
            discardArenaFrostFruits();
            if (this.cryoRevivalShield <= 0.005F) {
                finishPermanentDefeat();
            } else {
                this.setHealth(Math.max(15.0F, this.getMaxHealth() * Math.max(0.18F, this.cryoRevivalShield * 0.45F)));
                this.entityData.set(MECHANISM_BAR_RATIO, -1.0F);
                this.playSound(SoundEvents.BEACON_POWER_SELECT, 1.3F, 1.15F);
                enterGuardCruise(25);
            }
        }
    }

    @Override
    public void addAdditionalSaveData(CompoundTag compound) {
        super.addAdditionalSaveData(compound);
        compound.putInt("RevivalCyclesTriggered", this.revivalCyclesTriggered);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag compound) {
        super.readAdditionalSaveData(compound);
        this.revivalCyclesTriggered = compound.getInt("RevivalCyclesTriggered");
    }
}
