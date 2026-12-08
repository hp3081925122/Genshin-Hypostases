package org.hp.genshinhypostases.entity.boss;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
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
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.hp.genshinhypostases.GenshinHypostasesConfig;
import org.hp.genshinhypostases.HypostasisElement;
import org.hp.genshinhypostases.ModRegistry;
import org.hp.genshinhypostases.entity.AbstractHypostasisEntity;
import org.hp.genshinhypostases.entity.sub.ElementalConstructEntity;
import org.hp.genshinhypostases.entity.sub.HypostasisFxEntity;
import org.jetbrains.annotations.Nullable;

// 无相之火（代号：艾因 Ayin）：
// 完整还原原神双视觉状态循环与全部 9 大招式：
// 1. 燃素态：自带 28 GU 火护盾（水元素 2 倍效率破盾），全程绝不暴露核心；血量低于 50% 时每次攻击结束回复 5% 最大生命；
//    包含「熔火三连（牛→蟹→潜地蝶爆）」「烈焰滚球」「熔火重拳」「火蛇吐珠」「核爆新星（250% 全场无视短暂无敌帧）」。
// 2. 熄灭态：按「火晶飞弹（施放期露核）→ 熔火之柱（内圈安全）→ 重燃火种（火箭形态）」循环，近身低权重穿插「拍掌」；
//    火种结算严格遵循「剩余火种数 × 27% + 20%」重燃怒气公式，满 100% 立即重燃回到 28 GU 燃素态。
// 3. 全系列唯一无 5% 血量濒死复苏阶段：在熄灭态清空生命即直接击杀。
public final class PyroHypostasisEntity extends AbstractHypostasisEntity {
    public static final int STATE_COMBO_THREE_HIT = 10;
    public static final int STATE_FIRE_BALL = 11;
    public static final int STATE_MOLTEN_FIST = 12;
    public static final int STATE_FIRE_SERPENT = 13;
    public static final int STATE_NUKE = 14;
    public static final int STATE_EXT_MISSILES = 15;
    public static final int STATE_MOLTEN_PILLARS = 16;
    public static final int STATE_CLAP = 17;
    public static final int STATE_TINDERS = 18;

    private static final float IGNITED_SHIELD_MAX_GU = 28.0F;
    private static final double MAX_ARENA_RADIUS = 15.5D;

    private static final EntityDataAccessor<Boolean> IGNITED =
            SynchedEntityData.defineId(PyroHypostasisEntity.class, EntityDataSerializers.BOOLEAN);

    private float ignitedShieldGu = IGNITED_SHIELD_MAX_GU;
    private float reigniteFury = 0.0F;
    private int ignitedSkillCount = 0;
    private int extinguishedCycleStep = 0;
    private int nukeCooldown = 260;
    private int clapCooldown = 0;
    private int fistCooldown = 0;
    private int lastIgnitedSkill = -1;
    private boolean tindersResolvedThisCast = false;

    private Vec3 chargeDir = Vec3.ZERO;
    private Vec3 crabJumpStart = Vec3.ZERO;
    private Vec3 crabJumpTarget = Vec3.ZERO;
    private final Set<Integer> hitThisPass = new HashSet<>();
    private final Set<UUID> extinguishedTindersThisWave = new HashSet<>();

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

    private double wikiMul(double wikiRatio) {
        return wikiRatio * GenshinHypostasesConfig.PYRO_WIKI_DAMAGE_SCALE.get();
    }

    private void setIgnitedShieldGu(float gu) {
        this.ignitedShieldGu = Mth.clamp(gu, 0.0F, IGNITED_SHIELD_MAX_GU);
        boolean lit = this.ignitedShieldGu > 0.01F;
        this.entityData.set(IGNITED, lit);
        syncMechanismBar();
    }

    private void syncMechanismBar() {
        if (isIgnited()) {
            this.entityData.set(MECHANISM_BAR_RATIO, Mth.clamp(this.ignitedShieldGu / IGNITED_SHIELD_MAX_GU, 0.0F, 1.0F));
        } else if (getStateId() == STATE_TINDERS) {
            this.entityData.set(MECHANISM_BAR_RATIO, Mth.clamp(this.reigniteFury, 0.0F, 1.0F));
        } else {
            this.entityData.set(MECHANISM_BAR_RATIO, -1.0F);
        }
    }

    @Override
    protected void updateServerBossBar() {
        syncMechanismBar();
        if (isIgnited()) {
            this.bossEvent.setProgress(Mth.clamp(this.ignitedShieldGu / IGNITED_SHIELD_MAX_GU, 0.0F, 1.0F));
            this.bossEvent.setName(Component.translatable("bossbar.genshin_hypostases.pyro_shield", this.getDisplayName()));
        } else if (getStateId() == STATE_TINDERS) {
            int pct = Math.round(Mth.clamp(this.reigniteFury, 0.0F, 1.0F) * 100.0F);
            this.bossEvent.setProgress(Mth.clamp(this.reigniteFury, 0.0F, 1.0F));
            this.bossEvent.setName(Component.translatable("bossbar.genshin_hypostases.pyro_fury", this.getDisplayName(), pct));
        } else {
            int pct = Math.round(Mth.clamp(this.reigniteFury, 0.0F, 1.0F) * 100.0F);
            this.bossEvent.setProgress(Mth.clamp(this.getHealth() / Math.max(1.0F, this.getMaxHealth()), 0.0F, 1.0F));
            this.bossEvent.setName(Component.translatable("bossbar.genshin_hypostases.pyro_extinguished_hp", this.getDisplayName(), pct));
        }
    }

    @Override
    public void tick() {
        if (!this.level().isClientSide && this.isAlive()) {
            if (this.nukeCooldown > 0) {
                this.nukeCooldown--;
            }
            if (this.clapCooldown > 0) {
                this.clapCooldown--;
            }
            if (this.fistCooldown > 0) {
                this.fistCooldown--;
            }
            if (isIgnited()) {
                if (this.isInWaterRainOrBubble() && this.tickCount % 5 == 0) {
                    damagePyroShieldGu(1.25F);
                }
            }
        }
        super.tick();
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (isIgnited()) {
            ItemStack s = player.getItemInHand(hand);
            if (s.is(Items.WATER_BUCKET) || s.is(Items.POTION) || s.is(Items.WET_SPONGE)
                    || s.is(ModRegistry.DEW_OF_REPUDIATION.get())) {
                if (!this.level().isClientSide) {
                    damagePyroShieldGu(6.4F);
                    player.getCooldowns().addCooldown(s.getItem(), 12);
                }
                return InteractionResult.sidedSuccess(this.level().isClientSide);
            }
            if (s.is(Items.ICE) || s.is(Items.PACKED_ICE) || s.is(Items.BLUE_ICE) || s.is(Items.POWDER_SNOW_BUCKET)) {
                if (!this.level().isClientSide) {
                    damagePyroShieldGu(2.8F);
                    player.getCooldowns().addCooldown(s.getItem(), 12);
                }
                return InteractionResult.sidedSuccess(this.level().isClientSide);
            }
        }
        return super.mobInteract(player, hand);
    }

    @Override
    protected boolean handleSpecialElementalHit(DamageSource source, float amount, @Nullable HypostasisElement incomingElement) {
        if (isIgnited()) {
            // 严格保持 28 GU 燃素护盾克制比例（水 2 倍 > 雷 1 倍 > 冰风岩 0.5 倍），非元素攻击仅极微弱削盾并提示
            float guLoss;
            if (incomingElement == HypostasisElement.HYDRO) {
                guLoss = 5.6F;
            } else if (incomingElement == HypostasisElement.ELECTRO) {
                guLoss = 2.8F;
            } else if (incomingElement == HypostasisElement.CRYO
                    || incomingElement == HypostasisElement.ANEMO
                    || incomingElement == HypostasisElement.GEO) {
                guLoss = 1.4F;
            } else {
                guLoss = 0.55F;
                if (source.getEntity() instanceof ServerPlayer sp) {
                    sp.displayClientMessage(Component.translatable("message.genshin_hypostases.pyro_shield_hint")
                            .withStyle(HypostasisElement.HYDRO.chatColor), true);
                }
            }
            damagePyroShieldGu(guLoss);
            return true;
        }
        return false;
    }

    private void damagePyroShieldGu(float guLoss) {
        if (!isIgnited()) {
            return;
        }
        float next = Math.max(0.0F, this.ignitedShieldGu - guLoss);
        this.playSound(SoundEvents.FIRE_EXTINGUISH, 1.15F, 1.12F);
        this.hurtTime = 7;
        setIgnitedShieldGu(next);
        if (next <= 0.01F) {
            // 扑灭 28 GU 燃素护盾：立即打断当前燃素招式，清零怒气并转入熄灭态长窗口露核！
            this.reigniteFury = 0.0F;
            this.extinguishedCycleStep = 0;
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.HYDRO, this.position().add(0.0D, 1.3D, 0.0D), 2.4F);
            broadcastHintToPlayers(Component.translatable("message.genshin_hypostases.pyro_extinguished")
                    .withStyle(HypostasisElement.HYDRO.chatColor));
            enterCoreExposureWindow(100);
        }
    }

    // 燃素态结束每招后：永不暴露核心；若当前生命百分比 < 50%，立即回复 5% 最大生命值！
    private void finishSkillAccordingToIgnition(int exposedTicksIfExtinguished) {
        if (isIgnited()) {
            if (this.getMaxHealth() > 0.0F && (this.getHealth() / this.getMaxHealth()) < 0.50F) {
                float healAmt = this.getMaxHealth() * 0.05F;
                this.heal(healAmt);
                this.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.0F, 0.90F);
                HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.PYRO, this.position().add(0.0D, 1.35D, 0.0D), 1.35F);
                if (this.level() instanceof ServerLevel sl) {
                    sl.sendParticles(ParticleTypes.HEART, this.getX(), this.getY() + 2.2D, this.getZ(),
                            4, 0.6D, 0.4D, 0.6D, 0.04D);
                }
            }
            enterGuardCruise(isEnragedPhase() ? 7 : 10);
        } else {
            enterCoreExposureWindow(exposedTicksIfExtinguished);
        }
    }

    @Override
    protected void selectAndStartNextSkill(LivingEntity target, double distSqr) {
        if (!isIgnited()) {
            selectExtinguishedSkill(target, distSqr);
            return;
        }
        selectIgnitedSkill(target, distSqr);
    }

    // 燃素态 AI：5 大高辨识度兽形/灾变招式（优先展示熔火三连、烈焰滚球、熔火重拳、火蛇吐珠与核爆新星）
    private void selectIgnitedSkill(LivingEntity target, double distSqr) {
        this.ignitedSkillCount++;
        double dist = Math.sqrt(distSqr);

        // 核爆新星：满足冷却且已打出至少 2 招后有机会触发（半血以下频率提升）
        if (this.nukeCooldown <= 0 && this.ignitedSkillCount >= 3
                && this.lastIgnitedSkill != STATE_NUKE
                && this.random.nextFloat() < (isEnragedPhase() ? 0.42F : 0.28F)) {
            this.nukeCooldown = isEnragedPhase() ? 240 : 320;
            this.lastIgnitedSkill = STATE_NUKE;
            switchState(STATE_NUKE, 76, "nuke", false, false);
            return;
        }

        // 近身优先触发「熔火重拳」
        if (dist <= 7.5D && this.fistCooldown <= 0 && this.lastIgnitedSkill != STATE_MOLTEN_FIST
                && this.random.nextFloat() < 0.48F) {
            this.fistCooldown = 110;
            this.lastIgnitedSkill = STATE_MOLTEN_FIST;
            switchState(STATE_MOLTEN_FIST, 54, "molten_fist", false, false);
            return;
        }

        int[] pool = {STATE_COMBO_THREE_HIT, STATE_FIRE_BALL, STATE_FIRE_SERPENT, STATE_MOLTEN_FIST};
        int pick = pool[this.skillCursor % pool.length];
        this.skillCursor++;
        if (pick == this.lastIgnitedSkill) {
            pick = pool[this.skillCursor % pool.length];
            this.skillCursor++;
        }
        this.lastIgnitedSkill = pick;

        switch (pick) {
            case STATE_COMBO_THREE_HIT -> {
                if (dist > 11.0D) {
                    performElementalBlinkTowards(target, 6.2D);
                }
                this.chargeDir = horizontalDirTo(target);
                this.hitThisPass.clear();
                switchState(STATE_COMBO_THREE_HIT, 104, "combo_three_hit", false, false);
            }
            case STATE_FIRE_BALL -> {
                this.hitThisPass.clear();
                switchState(STATE_FIRE_BALL, 68, "fire_ball", false, false);
            }
            case STATE_MOLTEN_FIST -> {
                if (dist > 8.5D) {
                    performElementalBlinkTowards(target, 4.2D);
                }
                this.fistCooldown = 100;
                switchState(STATE_MOLTEN_FIST, 54, "molten_fist", false, false);
            }
            default -> switchState(STATE_FIRE_SERPENT, 64, "fire_serpent", false, false);
        }
    }

    // 熄灭态 AI：严格按「火晶飞弹 → 熔火之柱 → 重燃火种」循环，近身低权重穿插「拍掌」
    private void selectExtinguishedSkill(LivingEntity target, double distSqr) {
        double dist = Math.sqrt(distSqr);
        if (dist <= 5.8D && this.clapCooldown <= 0 && this.extinguishedCycleStep % 3 != 2
                && this.random.nextFloat() < 0.24F) {
            this.clapCooldown = 140;
            switchState(STATE_CLAP, 42, "clap", false, false);
            return;
        }

        int phase = this.extinguishedCycleStep % 3;
        this.extinguishedCycleStep++;
        switch (phase) {
            case 0 -> switchState(STATE_EXT_MISSILES, 56, "ext_missiles", false, true);
            case 1 -> switchState(STATE_MOLTEN_PILLARS, 68, "molten_pillars", false, false);
            default -> {
                this.extinguishedTindersThisWave.clear();
                this.tindersResolvedThisCast = false;
                switchState(STATE_TINDERS, 88, "tinders", false, false);
            }
        }
    }

    @Override
    protected void tickActiveSkill(int stateId, int st, @Nullable LivingEntity target) {
        switch (stateId) {
            case STATE_COMBO_THREE_HIT -> tickComboThreeHit(st, target);
            case STATE_FIRE_BALL -> tickFireBall(st, target);
            case STATE_MOLTEN_FIST -> tickMoltenFist(st, target);
            case STATE_FIRE_SERPENT -> tickFireSerpent(st, target);
            case STATE_NUKE -> tickNuke(st);
            case STATE_EXT_MISSILES -> tickExtMissiles(st, target);
            case STATE_MOLTEN_PILLARS -> tickMoltenPillars(st, target);
            case STATE_CLAP -> tickClap(st, target);
            case STATE_TINDERS -> tickTinders(st);
            default -> finishSkillAccordingToIgnition(72);
        }
    }

    // ==================== 燃素态招式 1：熔火三连（蛮牛冲顶 → 火蟹跃扑 → 潜地破土蝶爆） ====================
    private void tickComboThreeHit(int st, @Nullable LivingEntity target) {
        if (st <= 9) {
            this.setDeltaMovement(0.0D, this.getDeltaMovement().y * 0.5D, 0.0D);
            if (target != null) {
                faceEntitySmooth(target, 32.0F);
                this.chargeDir = horizontalDirTo(target);
            }
            if (st == 6) {
                this.playSound(SoundEvents.RAVAGER_ROAR, 0.85F, 1.35F);
            }
        } else if (st >= 10 && st <= 27) {
            // ① 熔火蛮牛突顶冲锋（100% ATK 火伤）
            Vec3 next = clampToArena(this.position().add(this.chargeDir.scale(0.86D)));
            Vec3 step = next.subtract(this.position());
            this.setDeltaMovement(step.x, this.getDeltaMovement().y * 0.5D, step.z);
            if (st % 5 == 0) {
                double gy = findGroundY(this.getX(), this.getY(), this.getZ());
                HypostasisFxEntity.spawnHazardZone(this.level(), this, HypostasisElement.PYRO,
                        new Vec3(this.getX(), gy, this.getZ()), 1.9F, 48, wikiMul(0.22D));
            }
            float oxDmg = computeSkillDamage(wikiMul(1.00D));
            for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(1.35D), this::isValidCombatTarget)) {
                if (this.hitThisPass.add(v.getId())) {
                    inflictElementalHypostasisDamage(v, this, oxDmg, 0.42D, -this.chargeDir.x, -this.chargeDir.z, HypostasisElement.PYRO, false);
                }
            }
        } else if (st == 28) {
            // 蛮牛挑顶收尾（100% ATK 火伤）
            this.setDeltaMovement(0.0D, this.getDeltaMovement().y * 0.4D, 0.0D);
            this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 1.15F, 1.0F);
            Vec3 gorePos = this.position().add(getForwardFlat().scale(2.2D));
            HypostasisFxEntity.spawnSlashArc(this.level(), HypostasisElement.PYRO, gorePos.add(0.0D, 1.2D, 0.0D),
                    3.8F, this.getYRot(), -68.0F, 145.0F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.PYRO, gorePos.add(0.0D, 1.0D, 0.0D), 1.85F);
            dealAreaSkillDamage(gorePos, 4.0D, wikiMul(1.00D), 0.44D);
        } else if (st >= 32 && st <= 52) {
            // ② 巨型火蟹跃扑起跳与抛物追踪砸落
            if (st == 32) {
                this.crabJumpStart = this.position();
                Vec3 aim = target != null ? target.position() : this.position().add(getForwardFlat().scale(5.0D));
                this.crabJumpTarget = clampToArena(aim);
                this.playSound(SoundEvents.BLAZE_SHOOT, 1.25F, 0.88F);
            }
            if (target != null && st < 42) {
                faceEntitySmooth(target, 28.0F);
                this.crabJumpTarget = clampToArena(this.crabJumpTarget.lerp(target.position(), 0.22D));
            }
            if (st >= 36) {
                float p = Mth.clamp((st - 36) / 16.0F, 0.0F, 1.0F);
                double nx = Mth.lerp(p, this.crabJumpStart.x, this.crabJumpTarget.x);
                double nz = Mth.lerp(p, this.crabJumpStart.z, this.crabJumpTarget.z);
                double gy = findGroundY(nx, this.getY(), nz);
                this.setDeltaMovement(nx - this.getX(), (gy - this.getY()) * 0.35D, nz - this.getZ());
            } else {
                this.setDeltaMovement(0.0D, this.getDeltaMovement().y * 0.5D, 0.0D);
            }
        } else if (st == 53) {
            // 火蟹重砸落地（100% ATK 火伤）
            this.setDeltaMovement(0.0D, 0.0D, 0.0D);
            double gy = findGroundY(this.getX(), this.getY(), this.getZ());
            this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 1.3F, 0.85F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.PYRO, this.position().add(0.0D, 1.0D, 0.0D), 2.25F);
            HypostasisFxEntity.spawnSlashArc(this.level(), HypostasisElement.PYRO, this.position().add(0.0D, 1.1D, 0.0D),
                    4.6F, this.getYRot(), 0.0F, 175.0F);
            HypostasisFxEntity.spawnExpandingWave(this.level(), this, HypostasisElement.PYRO,
                    new Vec3(this.getX(), gy, this.getZ()), 6.5F, wikiMul(0.65D));
            dealAreaSkillDamage(this.position(), 4.8D, wikiMul(1.00D), 0.46D);
        } else if (st == 72) {
            // ③ 潜地钻入焦岩
            this.setDeltaMovement(0.0D, 0.0D, 0.0D);
            this.playSound(SoundEvents.GRAVEL_BREAK, 1.3F, 0.65F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.PYRO, this.position().add(0.0D, 0.5D, 0.0D), 1.4F);
        } else if (st == 76 && target != null) {
            // 地下潜行折跃至玩家附近（带场地边界钳制）
            Vec3 old = this.position().add(0.0D, 0.8D, 0.0D);
            Vec3 dest = clampToArena(target.position());
            double gy = findGroundY(dest.x, target.getY(), dest.z);
            this.moveTo(dest.x, gy, dest.z, this.getYRot(), 0.0F);
            faceEntitySmooth(target, 180.0F);
            HypostasisFxEntity.spawnBlinkTrail(this.level(), HypostasisElement.PYRO, old, this.position().add(0.0D, 0.8D, 0.0D));
        } else if (st == 83) {
            // 破土爆炸（100% ATK 火伤）并炸散 8 只翩跹振翅 3D 炽焰火蝶（33% ATK 火伤 / 触碰）
            double gy = findGroundY(this.getX(), this.getY(), this.getZ());
            this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 1.35F, 0.95F);
            this.playSound(SoundEvents.BLAZE_SHOOT, 1.35F, 1.18F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.PYRO, this.position().add(0.0D, 1.25D, 0.0D), 2.45F);
            HypostasisFxEntity.spawnHazardZone(this.level(), this, HypostasisElement.PYRO,
                    new Vec3(this.getX(), gy, this.getZ()), 3.6F, 80, wikiMul(0.25D));
            dealAreaSkillDamage(this.position(), 4.6D, wikiMul(1.00D), 0.45D);

            int butterflies = isEnragedPhase() ? 10 : 8;
            for (int i = 0; i < butterflies; i++) {
                double ang = (Math.PI * 2.0D * i) / butterflies + this.random.nextDouble() * 0.25D;
                double spd = 0.24D + (i % 2) * 0.09D;
                Vec3 start = new Vec3(this.getX() + Math.cos(ang) * 1.4D, gy + 0.6D, this.getZ() + Math.sin(ang) * 1.4D);
                Vec3 vel = new Vec3(Math.cos(ang) * spd, 0.0D, Math.sin(ang) * spd);
                HypostasisFxEntity.spawnPyroButterfly(this.level(), this, start, vel, 72, wikiMul(0.33D));
            }
        } else if (st >= 104) {
            finishSkillAccordingToIgnition(72);
        } else {
            this.setDeltaMovement(0.0D, this.getDeltaMovement().y * 0.5D, 0.0D);
        }
    }

    // ==================== 燃素态招式 2：烈焰滚球（静止成型 80% + 弧线翻滚碾压 50%） ====================
    private void tickFireBall(int st, @Nullable LivingEntity target) {
        if (st >= 4 && st <= 15) {
            this.setDeltaMovement(0.0D, this.getDeltaMovement().y * 0.5D, 0.0D);
            if (target != null) {
                faceEntitySmooth(target, 28.0F);
            }
            if (st == 8) {
                this.playSound(SoundEvents.FIRECHARGE_USE, 1.35F, 0.85F);
            }
            // 原地膨胀成型炽热接触伤害（80% ATK 火伤）
            float formDmg = computeSkillDamage(wikiMul(0.80D));
            for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(1.55D), this::isValidCombatTarget)) {
                if (this.hitThisPass.add(v.getId())) {
                    Vec3 away = this.position().subtract(v.position());
                    inflictElementalHypostasisDamage(v, this, formDmg, 0.42D, away.x, away.z, HypostasisElement.PYRO, false);
                }
            }
        } else if (st >= 16 && st <= 58) {
            if (st == 16) {
                this.hitThisPass.clear();
                this.playSound(SoundEvents.BLAZE_SHOOT, 1.35F, 0.90F);
            }
            // 弧线转弯追踪翻滚（限制转向角速度呈现真实圆弧轨迹）
            if (target != null) {
                faceEntitySmooth(target, 15.0F);
            }
            Vec3 fwd = getForwardFlat();
            Vec3 next = clampToArena(this.position().add(fwd.scale(0.72D)));
            Vec3 step = next.subtract(this.position());
            this.setDeltaMovement(step.x, this.getDeltaMovement().y * 0.5D, step.z);

            if (st % 9 == 0) {
                this.hitThisPass.clear();
                HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.PYRO, this.position().add(0.0D, 0.65D, 0.0D), 1.05F);
            }
            float rollDmg = computeSkillDamage(wikiMul(0.50D));
            for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(1.45D), this::isValidCombatTarget)) {
                if (this.hitThisPass.add(v.getId())) {
                    inflictElementalHypostasisDamage(v, this, rollDmg, 0.42D, -fwd.x, -fwd.z, HypostasisElement.PYRO, false);
                }
            }
        } else {
            this.setDeltaMovement(0.0D, this.getDeltaMovement().y * 0.5D, 0.0D);
            if (st >= 68) {
                finishSkillAccordingToIgnition(72);
            }
        }
    }

    // ==================== 燃素态招式 3：熔火重拳（下砸主体 100% + 三圈烈焰扩散波 100%） ====================
    private void tickMoltenFist(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y * 0.5D, 0.0D);
        if (target != null && st < 18) {
            faceEntitySmooth(target, 26.0F);
        }
        if (st == 6) {
            this.playSound(SoundEvents.FIRECHARGE_USE, 1.25F, 0.78F);
        } else if (st == 24) {
            double gy = findGroundY(this.getX(), this.getY(), this.getZ());
            Vec3 impact = new Vec3(this.getX(), gy, this.getZ());
            this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 1.4F, 0.78F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.PYRO, impact.add(0.0D, 1.0D, 0.0D), 2.5F);
            dealAreaSkillDamage(impact, 4.8D, wikiMul(1.00D), 0.48D);
            HypostasisFxEntity.spawnExpandingWave(this.level(), this, HypostasisElement.PYRO, impact, 7.8F, wikiMul(1.00D));
        } else if (st == 30 || st == 36) {
            double gy = findGroundY(this.getX(), this.getY(), this.getZ());
            float maxR = (st == 30) ? 10.8F : 13.8F;
            this.playSound(SoundEvents.BLAZE_SHOOT, 1.25F, 0.85F);
            HypostasisFxEntity.spawnExpandingWave(this.level(), this, HypostasisElement.PYRO,
                    new Vec3(this.getX(), gy, this.getZ()), maxR, wikiMul(1.00D));
        } else if (st >= 54) {
            finishSkillAccordingToIgnition(72);
        }
    }

    // ==================== 燃素态招式 4：火蛇吐珠（3 波立体熔岩火球，100% ATK / 颗） ====================
    private void tickFireSerpent(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y * 0.5D, 0.0D);
        if (target != null) {
            faceEntitySmooth(target, 28.0F);
        }
        if ((st == 18 || st == 32 || st == 46) && target != null) {
            this.playSound(SoundEvents.BLAZE_SHOOT, 1.35F, 0.98F);
            Vec3 muzzle = this.position().add(getForwardFlat().scale(0.95D)).add(0.0D, 2.45D, 0.0D);
            Vec3 baseAim = target.getEyePosition().subtract(muzzle).normalize();
            Vec3 side = getForwardFlat().cross(new Vec3(0.0D, 1.0D, 0.0D)).normalize();
            for (int i = -1; i <= 1; i++) {
                Vec3 vel = baseAim.add(side.scale(i * 0.16D)).normalize().scale(1.04D);
                HypostasisFxEntity.spawnProjectile(this.level(), this, HypostasisElement.PYRO,
                        muzzle, vel, i == 0 ? target : null, wikiMul(1.00D), 1.22F);
            }
        } else if (st >= 64) {
            finishSkillAccordingToIgnition(72);
        }
    }

    // ==================== 燃素态招式 5：核爆新星（250% ATK 全场毁灭大爆，无视短暂无敌帧） ====================
    private void tickNuke(int st) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y * 0.5D, 0.0D);
        if (st == 4) {
            this.playSound(SoundEvents.WITHER_SPAWN, 0.85F, 1.25F);
            broadcastHintToPlayers(Component.translatable("message.genshin_hypostases.pyro_nuke_warn")
                    .withStyle(HypostasisElement.PYRO.chatColor));
        } else if (st < 52 && st % 8 == 0) {
            this.playSound(SoundEvents.FIRECHARGE_USE, 1.15F, 0.72F + st * 0.014F);
        } else if (st == 52) {
            double gy = findGroundY(this.getX(), this.getY(), this.getZ());
            Vec3 groundCenter = new Vec3(this.getX(), gy, this.getZ());
            this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 1.8F, 0.65F);
            this.playSound(SoundEvents.TRIDENT_THUNDER.value(), 1.25F, 0.75F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.PYRO, this.position().add(0.0D, 1.6D, 0.0D), 3.6F);
            HypostasisFxEntity.spawnExpandingWave(this.level(), this, HypostasisElement.PYRO, groundCenter, 16.0F, wikiMul(0.80D));

            // 严格还原原神：全场地 16 格 250% ATK 毁灭性火伤且穿透短暂无敌帧（bypassShortInvul = true）
            double r = 16.0D;
            float nukeDmg = computeSkillDamage(wikiMul(2.50D));
            AABB box = new AABB(this.getX() - r, this.getY() - 3.0D, this.getZ() - r,
                    this.getX() + r, this.getY() + 7.0D, this.getZ() + r);
            for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, box, this::isValidCombatTarget)) {
                double dx = v.getX() - this.getX();
                double dz = v.getZ() - this.getZ();
                if (dx * dx + dz * dz <= r * r && !HypostasisFxEntity.isProtectedByGeoShieldDome(this.level(), v)) {
                    inflictElementalHypostasisDamage(v, this, nukeDmg, 0.50D, -dx, -dz, HypostasisElement.PYRO, true);
                }
            }
        } else if (st >= 76) {
            finishSkillAccordingToIgnition(72);
        }
    }

    // ==================== 熄灭态招式 1：火晶飞弹（施放期间核心暴露！50% ATK / 发） ====================
    private void tickExtMissiles(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y * 0.5D, 0.0D);
        if (target != null) {
            faceEntitySmooth(target, 28.0F);
        }
        // 施放期间核心持续暴露，第 48 刻合壳准备收招
        if (st == 48) {
            this.entityData.set(CORE_EXPOSED, false);
        }
        if ((st == 14 || st == 22 || st == 30 || st == 38) && target != null) {
            this.playSound(SoundEvents.BLAZE_SHOOT, 1.15F, 1.18F);
            Vec3 side = getForwardFlat().cross(new Vec3(0.0D, 1.0D, 0.0D)).normalize();
            double heightOffset = (st == 14) ? 2.8D : (st == 22 ? 2.5D : (st == 30 ? 2.1D : 1.7D));
            double spread = (st == 14) ? 0.65D : (st == 22 ? 1.15D : 1.45D);
            for (int s : new int[]{-1, 1}) {
                Vec3 muzzle = this.position().add(side.scale(s * spread)).add(0.0D, heightOffset, 0.0D);
                Vec3 aim = target.getEyePosition().subtract(muzzle).normalize().scale(1.06D);
                HypostasisFxEntity.spawnProjectile(this.level(), this, HypostasisElement.PYRO,
                        muzzle, aim, target, wikiMul(0.50D), 0.92F);
            }
        } else if (st >= 56) {
            finishSkillAccordingToIgnition(60);
        }
    }

    // ==================== 熄灭态招式 2：熔火之柱（不锁定内圈 5.2 格！外围天降 3D 熔岩柱 100% ATK） ====================
    private void tickMoltenPillars(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y * 0.5D, 0.0D);
        if (target != null) {
            faceEntitySmooth(target, 16.0F);
        }
        if (st == 14 || st == 28 || st == 42) {
            this.playSound(SoundEvents.FIRECHARGE_USE, 1.3F, 0.85F);
            int pillars = 3;
            for (int i = 0; i < pillars; i++) {
                Vec3 dropSpot;
                if (i == 0 && target != null && this.distanceToSqr(target) >= 5.2D * 5.2D) {
                    // 仅当玩家位于安全内圈以外时才点名玩家附近
                    dropSpot = clampToArena(target.position().add(
                            (this.random.nextDouble() - 0.5D) * 2.2D, 0.0D, (this.random.nextDouble() - 0.5D) * 2.2D));
                } else {
                    double ang = (Math.PI * 2.0D * i) / pillars + this.random.nextDouble() * 1.4D + st * 0.13D;
                    double rad = 5.6D + this.random.nextDouble() * 7.2D;
                    dropSpot = clampToArena(this.position().add(Math.cos(ang) * rad, 0.0D, Math.sin(ang) * rad));
                }
                // 严格保证任何火柱都不会落在距离核心 5.2 格以内的近身安全区！
                Vec3 rel = new Vec3(dropSpot.x - this.getX(), 0.0D, dropSpot.z - this.getZ());
                double d = rel.length();
                if (d < 5.2D) {
                    Vec3 dir = d > 1.0E-4D ? rel.normalize() : new Vec3(Math.cos(i * 2.1D), 0.0D, Math.sin(i * 2.1D));
                    dropSpot = clampToArena(this.position().add(dir.scale(5.6D)));
                }
                double gy = findGroundY(dropSpot.x, this.getY(), dropSpot.z);
                HypostasisFxEntity.spawnFallingPyroPillar(this.level(), this,
                        new Vec3(dropSpot.x, gy, dropSpot.z), 2.75F, 1.55F, wikiMul(1.00D));
            }
        } else if (st >= 68) {
            finishSkillAccordingToIgnition(78);
        }
    }

    // ==================== 熄灭态招式 3：焦岩拍掌（低权重近身兜底，100% ATK 火伤） ====================
    private void tickClap(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y * 0.5D, 0.0D);
        if (target != null && st < 15) {
            faceEntitySmooth(target, 32.0F);
        }
        if (st == 18) {
            Vec3 hit = this.position().add(getForwardFlat().scale(2.4D));
            this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 1.15F, 0.96F);
            HypostasisFxEntity.spawnSlashArc(this.level(), HypostasisElement.PYRO,
                    this.position().add(0.0D, 1.35D, 0.0D), 4.2F, this.getYRot(), 14.0F, 150.0F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.PYRO, hit.add(0.0D, 0.9D, 0.0D), 1.9F);
            dealAreaSkillDamage(hit, 4.1D, wikiMul(1.00D), 0.44D);
        } else if (st >= 42) {
            finishSkillAccordingToIgnition(70);
        }
    }

    // ==================== 熄灭态招式 4：重燃火种（竖立火箭变形，怒气公式：剩余火种 × 27% + 20%） ====================
    private void tickTinders(int st) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y * 0.5D, 0.0D);
        if (st == 12) {
            spawnTinderRing(3, 72);
            this.playSound(SoundEvents.FIRECHARGE_USE, 1.35F, 0.90F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.PYRO, this.position().add(0.0D, 1.4D, 0.0D), 1.85F);
            broadcastHintToPlayers(Component.translatable("message.genshin_hypostases.pyro_reignite_warn")
                    .withStyle(HypostasisElement.PYRO.chatColor));
        } else if (st == 78 && !this.tindersResolvedThisCast) {
            resolveTinderFury(false);
        } else if (st >= 88) {
            if (!this.tindersResolvedThisCast) {
                resolveTinderFury(false);
            }
            if (getStateId() == STATE_TINDERS) {
                finishSkillAccordingToIgnition(78);
            }
        }
    }

    private void resolveTinderFury(boolean disruptedEarly) {
        this.tindersResolvedThisCast = true;
        List<ElementalConstructEntity> surviving = findActiveTinders();
        int count = surviving.size();
        for (ElementalConstructEntity t : surviving) {
            t.discard();
        }

        // 原神精确重燃怒气公式：剩余火种数 × 27% + 20%（即便全灭仍保底增加 20%）
        float furyGain = count * 0.27F + 0.20F;
        this.reigniteFury = Mth.clamp(this.reigniteFury + furyGain, 0.0F, 1.0F);
        syncMechanismBar();

        if (count > 0) {
            this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 1.20F, 0.98F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.PYRO, this.position().add(0.0D, 1.3D, 0.0D), 2.3F);
            double gy = findGroundY(this.getX(), this.getY(), this.getZ());
            HypostasisFxEntity.spawnExpandingWave(this.level(), this, HypostasisElement.PYRO,
                    new Vec3(this.getX(), gy, this.getZ()), 10.5F, wikiMul(0.75D));
        }

        if (this.reigniteFury >= 0.999F) {
            // 怒气满 100%：立即重燃回到 28 GU 燃素态！
            this.reigniteFury = 0.0F;
            this.ignitedSkillCount = 0;
            setIgnitedShieldGu(IGNITED_SHIELD_MAX_GU);
            this.playSound(SoundEvents.WITHER_SPAWN, 0.90F, 1.15F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.PYRO, this.position().add(0.0D, 1.4D, 0.0D), 3.0F);
            broadcastHintToPlayers(Component.translatable("message.genshin_hypostases.pyro_reignited")
                    .withStyle(HypostasisElement.PYRO.chatColor));
            enterGuardCruise(10);
        } else if (disruptedEarly) {
            broadcastHintToPlayers(Component.translatable("message.genshin_hypostases.pyro_reignite_broken")
                    .withStyle(HypostasisElement.HYDRO.chatColor));
            enterCoreExposureWindow(95);
        }
    }

    private void spawnTinderRing(int count, int lifeTicks) {
        for (int i = 0; i < count; i++) {
            double ang = (Math.PI * 2.0D * i) / count + 0.35D;
            Vec3 pos = clampToArena(new Vec3(this.getX() + Math.cos(ang) * 6.0D, this.getY(), this.getZ() + Math.sin(ang) * 6.0D));
            double ty = findGroundY(pos.x, this.getY(), pos.z) + 0.85D;
            ElementalConstructEntity.spawnPyroTinder(this.level(), this, new Vec3(pos.x, ty, pos.z), lifeTicks);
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
        if (getStateId() == STATE_TINDERS && !this.tindersResolvedThisCast
                && this.extinguishedTindersThisWave.size() >= 3) {
            resolveTinderFury(true);
        }
    }

    private Vec3 clampToArena(Vec3 pos) {
        if (this.arenaHomePos == null) {
            return pos;
        }
        double cx = this.arenaHomePos.getX() + 0.5D;
        double cz = this.arenaHomePos.getZ() + 0.5D;
        double dx = pos.x - cx;
        double dz = pos.z - cz;
        double distSq = dx * dx + dz * dz;
        if (distSq > MAX_ARENA_RADIUS * MAX_ARENA_RADIUS) {
            double inv = MAX_ARENA_RADIUS / Math.sqrt(distSq);
            return new Vec3(cx + dx * inv, pos.y, cz + dz * inv);
        }
        return pos;
    }

    // ==================== 全系列唯一无 5% 血量濒死复苏阶段 ====================

    @Override
    protected boolean canTriggerRevivalPhase() {
        return false;
    }

    @Override
    protected void startRevivalPhase() {
    }

    @Override
    protected void tickRevivalPhase(int stateTick) {
    }

    @Override
    public void addAdditionalSaveData(CompoundTag compound) {
        super.addAdditionalSaveData(compound);
        compound.putFloat("IgnitedShieldGu", this.ignitedShieldGu);
        compound.putFloat("ReigniteFury", this.reigniteFury);
        compound.putInt("ExtinguishedCycleStep", this.extinguishedCycleStep);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag compound) {
        super.readAdditionalSaveData(compound);
        if (compound.contains("IgnitedShieldGu")) {
            setIgnitedShieldGu(compound.getFloat("IgnitedShieldGu"));
        } else if (compound.contains("IgnitedShield")) {
            setIgnitedShieldGu(compound.getFloat("IgnitedShield") * IGNITED_SHIELD_MAX_GU);
        }
        if (compound.contains("ReigniteFury")) {
            this.reigniteFury = Mth.clamp(compound.getFloat("ReigniteFury"), 0.0F, 1.0F);
        }
        this.extinguishedCycleStep = compound.getInt("ExtinguishedCycleStep");
        syncMechanismBar();
    }
}
