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

// 无相之冰（代号：达勒特 Daleth）：高密度压制版 BWIKI 严寒冰雾、三段高速冰轮折返、25连浮游追猎冰棱与「击回霜之实破冰盾」机制。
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
        // 强化严寒压迫气场：未靠近雪山「遗迹之烛」火盆或未持火源时快速积累严寒并在满冻时持续造成冻伤！
        if (!this.level().isClientSide && this.isAlive() && this.getTarget() != null && this.tickCount % 10 == 0) {
            AABB chillBox = this.getBoundingBox().inflate(16.0D, 5.0D, 16.0D);
            for (Player p : this.level().getEntitiesOfClass(Player.class, chillBox, this::isValidCombatTarget)) {
                if (isHoldingWarmItem(p) || p.isOnFire() || isNearWarmHeatSource(p)) {
                    p.setTicksFrozen(Math.max(0, p.getTicksFrozen() - 32));
                } else {
                    int req = p.getTicksRequiredToFreeze();
                    int nextFrozen = Math.min(req + 30, p.getTicksFrozen() + (isEnragedPhase() ? 14 : 10));
                    p.setTicksFrozen(nextFrozen);
                    if (nextFrozen >= req && this.tickCount % 20 == 0) {
                        p.hurt(this.damageSources().freeze(), isEnragedPhase() ? 3.5F : 2.0F);
                    }
                }
            }
        }
    }

    private static boolean isHoldingWarmItem(Player p) {
        return isWarmStack(p.getMainHandItem()) || isWarmStack(p.getOffhandItem());
    }

    private static boolean isWarmStack(ItemStack s) {
        return s.is(Items.TORCH) || s.is(Items.CAMPFIRE) || s.is(Items.LANTERN)
                || s.is(Items.FLINT_AND_STEEL) || s.is(Items.BLAZE_ROD) || s.is(Items.LAVA_BUCKET)
                || s.is(ModRegistry.SMOLDERING_PEARL.get());
    }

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
                : new int[]{STATE_FROST_WHEEL, STATE_ICICLE_FOUNTAIN, STATE_TRACKING_NEEDLES, STATE_FROST_RING_RAIN};
        int pick = pool[this.skillCursor % pool.length];
        this.skillCursor++;

        switch (pick) {
            case STATE_FROST_WHEEL -> {
                this.wheelDir = horizontalDirTo(target);
                this.wheelHitIds.clear();
                switchState(STATE_FROST_WHEEL, 64, "frost_wheel", false, false);
            }
            case STATE_ICICLE_FOUNTAIN -> switchState(STATE_ICICLE_FOUNTAIN, 52, "icicle_fountain", false, false);
            case STATE_TRACKING_NEEDLES -> switchState(STATE_TRACKING_NEEDLES, 54, "tracking_needles", false, false);
            default -> switchState(STATE_FROST_RING_RAIN, 66, "frost_ring_rain", false, false);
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

    // 寒冰战轮三段高速折返急袭：高速锯齿冰轮连续三次急停折返，每次转向甩出竖直冰刃月牙弧与侧翼冰刺！
    private void tickFrostWheel(int st, @Nullable LivingEntity target) {
        if (st <= 8) {
            if (target != null) {
                faceEntitySmooth(target, 36.0F);
                this.wheelDir = horizontalDirTo(target);
            }
            this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
            if (st == 8) {
                this.playSound(SoundEvents.GLASS_BREAK, 1.2F, 1.3F);
            }
        } else if ((st >= 9 && st <= 24) || (st >= 27 && st <= 42) || (st >= 45 && st <= 58)) {
            if (st == 9 || st == 27 || st == 45) {
                this.wheelHitIds.clear();
                if (st > 9) {
                    if (target != null) {
                        faceEntitySmooth(target, 140.0F);
                        this.wheelDir = horizontalDirTo(target);
                    } else {
                        this.wheelDir = this.wheelDir.scale(-1.0D);
                    }
                    this.playSound(SoundEvents.TRIDENT_RIPTIDE_2.value(), 1.2F, 1.2F);
                }
                HypostasisFxEntity.spawnSlashArc(this.level(), HypostasisElement.CRYO, this.position().add(0.0D, 1.2D, 0.0D),
                        3.3F, this.getYRot(), 86.0F, 180.0F);
                if (isEnragedPhase()) {
                    Vec3 side = this.wheelDir.cross(new Vec3(0.0D, 1.0D, 0.0D)).normalize();
                    for (int s : new int[]{-1, 1}) {
                        HypostasisFxEntity.spawnProjectile(this.level(), this, HypostasisElement.CRYO,
                                this.position().add(0.0D, 1.1D, 0.0D),
                                this.wheelDir.scale(0.55D).add(side.scale(s * 0.65D)),
                                null, GenshinHypostasesConfig.PROJECTILE_SKILL_MULTIPLIER.get());
                    }
                }
            }
            Vec3 vel = this.wheelDir.scale(0.94D);
            this.setDeltaMovement(vel.x, this.getDeltaMovement().y * 0.5D, vel.z);
            if (st % 4 == 0) {
                HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.CRYO, this.position().add(0.0D, 0.6D, 0.0D), 0.85F);
            }
            float dmg = computeSkillDamage(GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get());
            for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(1.35D), this::isValidCombatTarget)) {
                if (this.wheelHitIds.add(v.getId())) {
                    inflictHypostasisDamage(v, this, dmg, 0.46D, -this.wheelDir.x, -this.wheelDir.z);
                }
            }
        } else {
            this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
            if (st >= 64) {
                enterCoreExposureWindow();
            }
        }
    }

    // 涌泉连环冰柱 + 极寒霜冻裂隙领域
    private void tickIcicleFountain(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (st == 10 || st == 20 || st == 30 || st == 40) {
            this.playSound(SoundEvents.AMETHYST_CLUSTER_BREAK, 1.25F, 1.05F);
            Vec3 base = target != null ? target.position() : this.position().add(getForwardFlat().scale(4.0D));
            Vec3 lead = target != null ? target.getDeltaMovement().scale(6.0D) : Vec3.ZERO;
            Vec3 pos = base.add(lead);
            double gy = findGroundY(pos.x, pos.y, pos.z);
            HypostasisFxEntity.spawnDelayedStrike(this.level(), this, HypostasisElement.CRYO,
                    new Vec3(pos.x, gy, pos.z), 2.35F, GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get());
            if (st == 10 || st == 30) {
                HypostasisFxEntity.spawnHazardZone(this.level(), this, HypostasisElement.CRYO,
                        new Vec3(pos.x, gy, pos.z), 3.1F, 85, 0.45D);
            }
            if (st == 10) {
                dealAreaSkillDamage(this.position(), 3.6D, GenshinHypostasesConfig.LIGHT_SKILL_MULTIPLIER.get(), 0.36D);
            }
        } else if (st >= 52) {
            enterCoreExposureWindow();
        }
    }

    // 浮游冰轮追猎阵：5 轮 × 5 枚（共 25 枚）弧形高速追踪冰棱齐射！
    private void tickTrackingNeedles(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (target != null) {
            faceEntitySmooth(target, 30.0F);
        }
        if ((st == 10 || st == 17 || st == 24 || st == 31 || st == 38) && target != null) {
            this.playSound(SoundEvents.GLASS_PLACE, 1.2F, 1.45F);
            float baseYaw = this.getYRot();
            Vec3 side = getForwardFlat().cross(new Vec3(0.0D, 1.0D, 0.0D)).normalize();
            for (int i = -2; i <= 2; i++) {
                double arcY = 2.2D - Math.abs(i) * 0.25D;
                Vec3 muzzle = this.position().add(side.scale(i * 0.75D)).add(0.0D, arcY, 0.0D);
                float rad = (baseYaw + i * 11.0F) * Mth.DEG_TO_RAD;
                Vec3 dir = new Vec3(-Mth.sin(rad), -0.06D, Mth.cos(rad)).normalize().scale(1.08D);
                HypostasisFxEntity.spawnProjectile(this.level(), this, HypostasisElement.CRYO,
                        muzzle, dir, target, GenshinHypostasesConfig.PROJECTILE_SKILL_MULTIPLIER.get());
            }
        } else if (st >= 54) {
            enterCoreExposureWindow();
        }
    }

    // 极寒冰环密集剑雨 + 双层冰暴冲击浪
    private void tickFrostRingRain(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (st >= 10 && st <= 40 && st % 6 == 0) {
            int drops = isEnragedPhase() ? 5 : 4;
            for (int k = 0; k < drops; k++) {
                double sx;
                double sz;
                if (k == 0 && target != null) {
                    sx = target.getX() + (this.random.nextDouble() - 0.5D) * 1.4D;
                    sz = target.getZ() + (this.random.nextDouble() - 0.5D) * 1.4D;
                } else {
                    double ang = this.random.nextDouble() * Math.PI * 2.0D;
                    double r = 2.2D + this.random.nextDouble() * 8.5D;
                    sx = this.getX() + Math.cos(ang) * r;
                    sz = this.getZ() + Math.sin(ang) * r;
                }
                double sy = findGroundY(sx, this.getY(), sz);
                HypostasisFxEntity.spawnDelayedStrike(this.level(), this, HypostasisElement.CRYO,
                        new Vec3(sx, sy, sz), 2.0F, GenshinHypostasesConfig.MEDIUM_SKILL_MULTIPLIER.get());
            }
        } else if (st == 48) {
            double gy = findGroundY(this.getX(), this.getY(), this.getZ());
            this.playSound(SoundEvents.GLASS_BREAK, 1.4F, 0.85F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.CRYO, this.position().add(0.0D, 1.2D, 0.0D), 2.3F);
            HypostasisFxEntity.spawnExpandingWave(this.level(), this, HypostasisElement.CRYO,
                    new Vec3(this.getX(), gy, this.getZ()), 14.5F, GenshinHypostasesConfig.HEAVY_SKILL_MULTIPLIER.get());
        } else if (st >= 66) {
            enterCoreExposureWindow();
        }
    }

    // ==================== 濒死再生冰盾与「击打霜之实」破盾机制 ====================

    @Override
    protected boolean handleSpecialElementalHit(DamageSource source, float amount, @Nullable HypostasisElement incomingElement) {
        if (isInRevivalPhase()) {
            if (incomingElement == HypostasisElement.PYRO) {
                damageRevivalIceShield(0.14F);
                return true;
            }
            if (incomingElement == HypostasisElement.ELECTRO || incomingElement == HypostasisElement.GEO) {
                damageRevivalIceShield(0.05F);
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
            double fx = this.getX() + Math.cos(ang) * 6.2D;
            double fz = this.getZ() + Math.sin(ang) * 6.2D;
            double fy = findGroundY(fx, this.getY(), fz) + 0.35D;
            CryoFrostFruitEntity fruit = new CryoFrostFruitEntity(ModRegistry.CRYO_FROST_FRUIT.get(), this.level());
            fruit.moveTo(fx, fy, fz, 0.0F, 0.0F);
            fruit.bindOwner(this);
            this.level().addFreshEntity(fruit);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.CRYO, new Vec3(fx, fy + 0.4D, fz), 0.95F);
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
        if (stateTick == 10 || stateTick == 90 || stateTick == 170) {
            launchFrostFruitWave();
        }
        if (stateTick >= this.stateMaxTicks) {
            discardArenaFrostFruits();
            if (this.cryoRevivalShield <= 0.005F) {
                finishPermanentDefeat();
            } else {
                this.setHealth(Math.max(20.0F, this.getMaxHealth() * Math.max(0.22F, this.cryoRevivalShield * 0.50F)));
                this.entityData.set(MECHANISM_BAR_RATIO, -1.0F);
                this.playSound(SoundEvents.BEACON_POWER_SELECT, 1.3F, 1.15F);
                enterGuardCruise(8);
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
