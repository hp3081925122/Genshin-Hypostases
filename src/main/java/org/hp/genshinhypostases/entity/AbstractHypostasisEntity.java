package org.hp.genshinhypostases.entity;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.util.GeckoLibUtil;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.entity.projectile.throwableitemprojectile.AbstractThrownPotion;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.hp.genshinhypostases.GenshinHypostasesConfig;
import org.hp.genshinhypostases.HypostasisElement;
import org.hp.genshinhypostases.entity.sub.HypostasisFxEntity;
import org.hp.hpslib.data.PlayerPersistentDataUtil;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// 七大无相系列公共基类：统一实现一次性配置属性写入、多段压制连招链、远距元素闪现突袭、超质壳保护/核心暴露、百分比双阶段狂暴与复苏拦截。
public abstract class AbstractHypostasisEntity extends Monster implements GeoEntity {
    private static final Logger LOGGER = LoggerFactory.getLogger(AbstractHypostasisEntity.class);
    public static final int STATE_GUARD_MOVE = 0;
    public static final int STATE_IDLE = 1;
    public static final int STATE_CORE_EXPOSE = 2;
    public static final int STATE_REVIVAL = 99;

    protected static final EntityDataAccessor<Integer> STATE_ID =
            SynchedEntityData.defineId(AbstractHypostasisEntity.class, EntityDataSerializers.INT);
    protected static final EntityDataAccessor<Integer> STATE_TICK =
            SynchedEntityData.defineId(AbstractHypostasisEntity.class, EntityDataSerializers.INT);
    protected static final EntityDataAccessor<Boolean> CORE_EXPOSED =
            SynchedEntityData.defineId(AbstractHypostasisEntity.class, EntityDataSerializers.BOOLEAN);
    protected static final EntityDataAccessor<String> ACTIVE_ANIM_KEY =
            SynchedEntityData.defineId(AbstractHypostasisEntity.class, EntityDataSerializers.STRING);
    protected static final EntityDataAccessor<Boolean> ACTIVE_ANIM_LOOP =
            SynchedEntityData.defineId(AbstractHypostasisEntity.class, EntityDataSerializers.BOOLEAN);
    protected static final EntityDataAccessor<Float> MECHANISM_BAR_RATIO =
            SynchedEntityData.defineId(AbstractHypostasisEntity.class, EntityDataSerializers.FLOAT);

    private final AnimatableInstanceCache animCache = GeckoLibUtil.createInstanceCache(this);
    protected final ServerBossEvent bossEvent;

    protected int stateMaxTicks = 50;
    protected int nextSkillCooldown = 8;
    protected int skillCursor = 0;
    protected int comboSkillsLeft = 2;
    protected int blinkCooldown = 0;
    protected boolean announcedEnrage = false;
    protected boolean announcedOverdrive = false;
    protected boolean defeatedPermanently = false;
    @Nullable
    protected BlockPos arenaHomePos = null;

    private String clientLastAnimKey = "";
    private boolean clientLastLoop = true;
    private RawAnimation clientCachedAnim;

    protected AbstractHypostasisEntity(EntityType<? extends AbstractHypostasisEntity> type, Level level, HypostasisElement element) {
        super(type, level);
        this.xpReward = 140;
        this.bossEvent = new ServerBossEvent(
                this.getUUID(),
                this.getDisplayName(),
                element.barColor,
                BossEvent.BossBarOverlay.NOTCHED_10);
        this.clientCachedAnim = RawAnimation.begin().thenLoop("animation." + getModelName() + ".idle");
    }

    public static AttributeSupplier.Builder createBaseHypostasisAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 500.0D)
                .add(Attributes.ATTACK_DAMAGE, 11.5D)
                .add(Attributes.ARMOR, 14.0D)
                .add(Attributes.ARMOR_TOUGHNESS, 8.0D)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.36D)
                .add(Attributes.FOLLOW_RANGE, 52.0D)
                .add(Attributes.STEP_HEIGHT, 1.5D);
    }

    public abstract HypostasisElement getElement();

    public abstract String getModelName();

    public abstract Item getTrophyDropItem();

    protected abstract void tickActiveSkill(int stateId, int stateTick, @Nullable LivingEntity target);

    protected abstract void selectAndStartNextSkill(LivingEntity target, double distSqr);

    protected abstract boolean canTriggerRevivalPhase();

    protected abstract void startRevivalPhase();

    protected abstract void tickRevivalPhase(int stateTick);

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(STATE_ID, STATE_IDLE);
        builder.define(STATE_TICK, 0);
        builder.define(CORE_EXPOSED, false);
        builder.define(ACTIVE_ANIM_KEY, "idle");
        builder.define(ACTIVE_ANIM_LOOP, true);
        builder.define(MECHANISM_BAR_RATIO, -1.0F);
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));
        this.goalSelector.addGoal(1, new BaseHypostasisCombatGoal(this));
        this.goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 0.78D));
        this.goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 20.0F));

        this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
        this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
    }

    @Nullable
    @Override
    public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason spawnType, @Nullable SpawnGroupData spawnGroupData) {
        SpawnGroupData data = super.finalizeSpawn(level, difficulty, spawnType, spawnGroupData);
        applyConfigAttributesOnce();
        this.comboSkillsLeft = computeTargetComboLength();
        return data;
    }

    @Override
    public void onAddedToLevel() {
        super.onAddedToLevel();
        if (!this.level().isClientSide() && GenshinHypostasesConfig.SPEC.isLoaded()) {
            applyConfigAttributesOnce();
        }
    }

    // 严格遵守一次性属性初始化规范：通过实体持久化 NBT 标记保证每个实体终生只应用一次配置文件属性，绝不冲掉指令/KubeJS 修改。
    private void applyConfigAttributesOnce() {
        if (this.level().isClientSide() || !GenshinHypostasesConfig.SPEC.isLoaded()) {
            return;
        }
        String flagKey = "genshin_hypostases_attr_v2_" + getElement().id;
        if (!PlayerPersistentDataUtil.markAppliedOnce(this, flagKey)) {
            return;
        }
        GenshinHypostasesConfig.BossAttrSpec spec = GenshinHypostasesConfig.BOSS_ATTRIBUTES.get(getElement());
        if (spec != null) {
            setAttrBase(Attributes.MAX_HEALTH, spec.maxHealth().get());
            setAttrBase(Attributes.ATTACK_DAMAGE, spec.attackDamage().get());
            setAttrBase(Attributes.ARMOR, spec.armor().get());
        }
        setAttrBase(Attributes.FOLLOW_RANGE, GenshinHypostasesConfig.FOLLOW_RANGE.get());
        this.setHealth(this.getMaxHealth());
    }

    private void setAttrBase(Holder<Attribute> attr, double val) {
        AttributeInstance inst = this.getAttribute(attr);
        if (inst != null) {
            inst.setBaseValue(val);
        }
    }

    // 百分比血量判定 55% 狂暴二阶段与 25% 深渊超载终段，绝不使用固定血量数值。
    public boolean isEnragedPhase() {
        float max = this.getMaxHealth();
        return max > 0.0F && (this.getHealth() / max) <= GenshinHypostasesConfig.ENRAGE_HEALTH_RATIO.get().floatValue();
    }

    public boolean isOverdrivePhase() {
        float max = this.getMaxHealth();
        return max > 0.0F && (this.getHealth() / max) <= GenshinHypostasesConfig.OVERDRIVE_HEALTH_RATIO.get().floatValue();
    }

    public int computeTargetComboLength() {
        int base = GenshinHypostasesConfig.COMBO_SKILLS_BEFORE_EXPOSE.get();
        if (isOverdrivePhase()) {
            return base + 2;
        }
        if (isEnragedPhase()) {
            return base + 1;
        }
        return base;
    }

    // 技能伤害统一与当前基础攻击力挂钩再乘以对应技能倍率与当前百分比血量阶段增幅。
    public float computeSkillDamage(double multiplier) {
        double phaseFactor = isOverdrivePhase()
                ? GenshinHypostasesConfig.OVERDRIVE_DAMAGE_BONUS.get()
                : (isEnragedPhase() ? GenshinHypostasesConfig.ENRAGED_DAMAGE_BONUS.get() : 1.0D);
        return (float) Math.max(1.0D, this.getAttributeValue(Attributes.ATTACK_DAMAGE) * multiplier * phaseFactor);
    }

    // 受控温和击退，调用原版 26.2 knockback 以确保目标的击退抗性生效。
    public void applyControlledKnockback(LivingEntity target, double strength, double rx, double rz) {
        applyControlledKnockback(target, strength, rx, rz, this.damageSources().mobAttack(this), 0.0F);
    }

    public void applyControlledKnockback(LivingEntity target, double strength, double rx, double rz,
                                         DamageSource source, float damage) {
        double clamped = Mth.clamp(strength, 0.05D, 0.56D);
        double dx = rx;
        double dz = rz;
        if (Math.abs(dx) < 1.0E-4D && Math.abs(dz) < 1.0E-4D) {
            dx = this.getX() - target.getX();
            dz = this.getZ() - target.getZ();
        }
        target.knockback(clamped, dx, dz, source, damage);
    }

    // 混合结算物理重击与元素魔法穿透伤害（总和严格等于基础攻击力*倍率），并附加元素压制异常状态。
    public boolean inflictHypostasisDamage(LivingEntity victim, @Nullable Entity directSource, float totalDamage,
                                           double knockbackStrength, double rx, double rz) {
        return inflictElementalHypostasisDamage(victim, directSource, totalDamage, knockbackStrength, rx, rz, getElement(), false);
    }

    // 支持指定附着元素类型（如无相之风龙卷/脉冲染色后的火水冰雷伤害）以及穿透短暂无敌帧的终结爆发判定。
    public boolean inflictElementalHypostasisDamage(LivingEntity victim, @Nullable Entity directSource, float totalDamage,
                                                    double knockbackStrength, double rx, double rz,
                                                    HypostasisElement afflictionElement, boolean bypassShortInvul) {
        if (!(this.level() instanceof ServerLevel serverLevel)) {
            return false;
        }
        if (!bypassShortInvul && victim.damageCooldownTime > 10) {
            LOGGER.debug("Hypostasis damage skipped during invulnerable frames: elem={}, target={}, invul={}",
                    afflictionElement.id, victim.getScoreboardName(), victim.damageCooldownTime);
            return false;
        }
        if (bypassShortInvul) {
            victim.damageCooldownTime = 0;
        }
        float pierceRatio = GenshinHypostasesConfig.ELEMENTAL_PIERCE_RATIO.get().floatValue();
        float physPart = totalDamage * (1.0F - pierceRatio);
        float elemPart = totalDamage * pierceRatio;

        DamageSource physSrc = directSource != null && directSource != this
                ? this.damageSources().mobProjectile(directSource, this)
                : this.damageSources().mobAttack(this);
        boolean hitPhys = physPart > 0.05F && victim.hurtServer(serverLevel, physSrc, physPart);

        boolean hitElem = false;
        if (elemPart > 0.05F && victim.isAlive() && (physPart <= 0.05F || hitPhys)) {
            int prevInvul = victim.damageCooldownTime;
            victim.damageCooldownTime = 0;
            DamageSource magicSrc = this.damageSources().indirectMagic(directSource != null ? directSource : this, this);
            hitElem = victim.hurtServer(serverLevel, magicSrc, elemPart);
            victim.damageCooldownTime = Math.max(prevInvul, 20);
        }

        if (hitPhys || hitElem) {
            LOGGER.debug("Hypostasis damage dealt: elem={}, target={}, total={}, phys={}, magic={}",
                    afflictionElement.id, victim.getScoreboardName(), totalDamage, physPart, elemPart);
            applyControlledKnockback(victim, knockbackStrength, rx, rz, physSrc, totalDamage);
            applyElementalAfflictionFor(victim, afflictionElement);
            return true;
        }
        return false;
    }

    // 显式按指定物理与元素伤害值分别结算（用于无相之雷钻头突进 50% 雷伤 + 25% 物理伤等混合招式）。
    public boolean inflictSplitElementalAndPhysicalDamage(LivingEntity victim, @Nullable Entity directSource,
                                                          float elemDamage, float physDamage,
                                                          double knockbackStrength, double rx, double rz) {
        if (!(this.level() instanceof ServerLevel serverLevel)) {
            return false;
        }
        if (victim.damageCooldownTime > 10) {
            LOGGER.debug("Hypostasis split damage skipped during invulnerable frames: elem={}, target={}, invul={}",
                    getElement().id, victim.getScoreboardName(), victim.damageCooldownTime);
            return false;
        }
        float pierceRatio = GenshinHypostasesConfig.ELEMENTAL_PIERCE_RATIO.get().floatValue();
        float totalPhys = physDamage + elemDamage * (1.0F - pierceRatio);
        float magicPart = elemDamage * pierceRatio;

        DamageSource physSrc = directSource != null && directSource != this
                ? this.damageSources().mobProjectile(directSource, this)
                : this.damageSources().mobAttack(this);
        boolean hitPhys = totalPhys > 0.05F && victim.hurtServer(serverLevel, physSrc, totalPhys);

        boolean hitElem = false;
        if (magicPart > 0.05F && victim.isAlive() && (totalPhys <= 0.05F || hitPhys)) {
            int prevInvul = victim.damageCooldownTime;
            victim.damageCooldownTime = 0;
            DamageSource magicSrc = this.damageSources().indirectMagic(directSource != null ? directSource : this, this);
            hitElem = victim.hurtServer(serverLevel, magicSrc, magicPart);
            victim.damageCooldownTime = Math.max(prevInvul, 20);
        }

        if (hitPhys || hitElem) {
            LOGGER.debug("Hypostasis split damage dealt: elem={}, target={}, phys={}, magic={}",
                    getElement().id, victim.getScoreboardName(), totalPhys, magicPart);
            applyControlledKnockback(victim, knockbackStrength, rx, rz, physSrc, totalPhys + magicPart);
            applyElementalAffliction(victim);
            return true;
        }
        return false;
    }

    protected void applyElementalAffliction(LivingEntity victim) {
        applyElementalAfflictionFor(victim, getElement());
    }

    protected void applyElementalAfflictionFor(LivingEntity victim, HypostasisElement element) {
        switch (element) {
            case ELECTRO -> victim.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 25, 0, true, true));
            case ANEMO -> {
                Vec3 dv = victim.getDeltaMovement();
                victim.setDeltaMovement(dv.x, Math.min(0.32D, dv.y + 0.12D), dv.z);
                victim.needsSync = true;
            }
            case GEO -> victim.addEffect(new MobEffectInstance(MobEffects.MINING_FATIGUE, 50, 0, true, true));
            case CRYO -> victim.setTicksFrozen(Math.min(victim.getTicksRequiredToFreeze() + 45, victim.getTicksFrozen() + 65));
            case PYRO -> victim.igniteForSeconds(4.0F);
            case HYDRO -> victim.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 40, 1, true, true));
            case DENDRO -> victim.addEffect(new MobEffectInstance(MobEffects.POISON, 70, 1, true, true));
        }
    }

    public boolean isValidCombatTarget(@Nullable LivingEntity entity) {
        if (entity == null || !entity.isAlive() || entity == this) {
            return false;
        }
        if (entity instanceof AbstractHypostasisEntity) {
            return false;
        }
        if (entity.getType().getDescriptionId().contains("genshin_hypostases")) {
            return false;
        }
        if (entity instanceof Player player && (player.isCreative() || player.isSpectator())) {
            return false;
        }
        return true;
    }

    public int getStateId() {
        return this.entityData.get(STATE_ID);
    }

    public int getStateTick() {
        return this.entityData.get(STATE_TICK);
    }

    public boolean isCoreExposed() {
        return this.entityData.get(CORE_EXPOSED);
    }

    public boolean isInRevivalPhase() {
        return getStateId() == STATE_REVIVAL;
    }

    public void switchState(int stateId, int durationTicks, String shortAnimName, boolean loop, boolean coreExposed) {
        this.entityData.set(STATE_ID, stateId);
        this.entityData.set(STATE_TICK, 0);
        this.entityData.set(ACTIVE_ANIM_KEY, shortAnimName);
        this.entityData.set(ACTIVE_ANIM_LOOP, loop);
        this.entityData.set(CORE_EXPOSED, coreExposed);
        this.stateMaxTicks = Math.max(1, durationTicks);
        if (stateId != STATE_GUARD_MOVE && stateId != STATE_IDLE) {
            this.getNavigation().stop();
        }
    }

    // 常规技能收招出口：若当前连招链尚未打完则极速衔接下一招（必要时折跃闪现贴近玩家），连招全部打完才暴露核心！
    public void enterCoreExposureWindow() {
        if (this.comboSkillsLeft > 1) {
            this.comboSkillsLeft--;
            int gap = GenshinHypostasesConfig.COMBO_CHAIN_GAP_TICKS.get();
            if (isOverdrivePhase()) {
                gap = Math.max(2, gap - 4);
            } else if (isEnragedPhase()) {
                gap = Math.max(3, gap - 2);
            }
            switchState(STATE_GUARD_MOVE, 24, "guard_loop", true, false);
            this.nextSkillCooldown = gap;
            return;
        }
        this.comboSkillsLeft = computeTargetComboLength();
        enterForcedCoreExposure(GenshinHypostasesConfig.CORE_EXPOSE_TICKS.get());
    }

    // 指定时长的核心暴露（用于连招终结，或玩家拆岩柱/浇灭火盾/火烧藤球主动破招奖励长暴露窗口！）
    public void enterCoreExposureWindow(int ticks) {
        this.comboSkillsLeft = computeTargetComboLength();
        enterForcedCoreExposure(ticks);
    }

    private void enterForcedCoreExposure(int ticks) {
        float scale = isOverdrivePhase() ? 0.72F : (isEnragedPhase() ? 0.82F : 1.0F);
        int actual = ticks >= 95 ? ticks : Math.max(28, (int) (ticks * scale));
        this.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.15F, 1.15F);
        switchState(STATE_CORE_EXPOSE, actual, "core_expose", true, true);
    }

    public void enterGuardCruise(int cooldownTicks) {
        switchState(STATE_GUARD_MOVE, 30, "guard_loop", true, false);
        float scale = isOverdrivePhase() ? 0.45F : (isEnragedPhase() ? 0.65F : 1.0F);
        this.nextSkillCooldown = Math.max(3, (int) (cooldownTicks * scale));
    }

    // 元素折跃闪现：当目标拉开距离风筝时，无相直接化作一道元素流光瞬移突袭至目标侧前方！
    public void performElementalBlinkTowards(LivingEntity target, double idealDist) {
        if (this.level().isClientSide() || this.blinkCooldown > 0 || !shouldApproachTargetInCruise()) {
            return;
        }
        Vec3 oldPos = this.position().add(0.0D, 1.15D, 0.0D);
        double angle = Math.atan2(this.getZ() - target.getZ(), this.getX() - target.getX())
                + (this.random.nextDouble() - 0.5D) * 1.1D;
        double tx = target.getX() + Math.cos(angle) * idealDist;
        double tz = target.getZ() + Math.sin(angle) * idealDist;
        double ty = findGroundY(tx, target.getY(), tz);

        HypostasisFxEntity.spawnBlinkTrail(this.level(), getElement(), oldPos, new Vec3(tx, ty + 1.15D, tz));
        this.snapTo(tx, ty, tz, this.getYRot(), 0.0F);
        faceEntitySmooth(target, 180.0F);
        this.playSound(SoundEvents.ENDERMAN_TELEPORT, 1.15F, 1.25F);
        this.blinkCooldown = isEnragedPhase() ? 45 : 75;
    }

    @Override
    public void tick() {
        super.tick();
        if (!this.level().isClientSide()) {
            if (this.blinkCooldown > 0) {
                this.blinkCooldown--;
            }
            int st = getStateTick() + 1;
            this.entityData.set(STATE_TICK, st);
            if (this.nextSkillCooldown > 0) {
                this.nextSkillCooldown--;
            }

            checkPhaseTransitionBursts();
            emitServerCombatParticles();

            int sid = getStateId();
            if (sid == STATE_REVIVAL) {
                tickRevivalPhase(st);
            } else if (sid == STATE_CORE_EXPOSE) {
                this.setDeltaMovement(0.0D, this.getDeltaMovement().y * 0.6D, 0.0D);
                if (st >= this.stateMaxTicks) {
                    enterGuardCruise(GenshinHypostasesConfig.POST_EXPOSE_CRUISE_TICKS.get());
                }
            } else if (sid == STATE_GUARD_MOVE || sid == STATE_IDLE) {
                if (this.getTarget() == null && sid == STATE_GUARD_MOVE && st > 40) {
                    switchState(STATE_IDLE, 80, "idle", true, false);
                }
                if (this.getTarget() == null && this.arenaHomePos != null && this.tickCount % 20 == 0) {
                    double dHome = this.distanceToSqr(this.arenaHomePos.getX() + 0.5D, this.arenaHomePos.getY(), this.arenaHomePos.getZ() + 0.5D);
                    if (dHome > 16.0D * 16.0D) {
                        this.getNavigation().moveTo(this.arenaHomePos.getX() + 0.5D, this.arenaHomePos.getY(), this.arenaHomePos.getZ() + 0.5D, 1.2D);
                    }
                }
            } else {
                tickActiveSkill(sid, st, this.getTarget());
            }
            updateServerBossBar();
        }
    }

    // 半血转狂暴与 25% 转深渊超载时触发震屏元素爆破与气场升级
    private void checkPhaseTransitionBursts() {
        if (this.getTarget() == null || isInRevivalPhase()) {
            return;
        }
        if (!this.announcedEnrage && isEnragedPhase()) {
            this.announcedEnrage = true;
            this.playSound(SoundEvents.WITHER_SPAWN, 0.75F, 1.35F);
            HypostasisFxEntity.spawnBurst(this.level(), getElement(), this.position().add(0.0D, 1.25D, 0.0D), 2.3F);
            double gy = findGroundY(this.getX(), this.getY(), this.getZ());
            HypostasisFxEntity.spawnExpandingWave(this.level(), this, getElement(),
                    new Vec3(this.getX(), gy, this.getZ()), 11.0F, GenshinHypostasesConfig.LIGHT_SKILL_MULTIPLIER.get());
        }
        if (!this.announcedOverdrive && isOverdrivePhase()) {
            this.announcedOverdrive = true;
            this.playSound(SoundEvents.TRIDENT_THUNDER.value(), 0.95F, 1.25F);
            HypostasisFxEntity.spawnBurst(this.level(), getElement(), this.position().add(0.0D, 1.25D, 0.0D), 2.8F);
        }
    }

    // 服务端向客户端同步细腻的原版元素火花/冰晶/风旋/烈焰/砂尘/孢子粒子，与 3D 几何特效虚实结合
    private void emitServerCombatParticles() {
        if (!(this.level() instanceof ServerLevel sl) || this.getTarget() == null) {
            return;
        }
        int interval = isOverdrivePhase() ? 3 : (isEnragedPhase() ? 4 : 6);
        if (this.tickCount % interval != 0) {
            return;
        }
        ParticleOptions primary = HypostasisFxEntity.particleFor(getElement());
        int count = isOverdrivePhase() ? 5 : (isEnragedPhase() ? 4 : 2);
        sl.sendParticles(primary, this.getX(), this.getY() + 1.25D, this.getZ(),
                count, 0.85D, 0.75D, 0.85D, 0.05D);
    }

    protected void updateServerBossBar() {
        float mechRatio = this.entityData.get(MECHANISM_BAR_RATIO);
        if (mechRatio >= 0.0F) {
            this.bossEvent.setProgress(Mth.clamp(mechRatio, 0.0F, 1.0F));
            this.bossEvent.setName(getCustomMechanismBossBarTitle());
        } else {
            this.bossEvent.setProgress(Mth.clamp(this.getHealth() / Math.max(1.0F, this.getMaxHealth()), 0.0F, 1.0F));
            this.bossEvent.setName(this.getDisplayName());
        }
    }

    protected Component getCustomMechanismBossBarTitle() {
        return Component.translatable("bossbar.genshin_hypostases.revival", this.getDisplayName());
    }

    // 判断某伤害来源是否与当前无相属于同一元素（还原原神 BWIKI 无相天然免疫自身同元素伤害）
    protected boolean isSameElementImmuneDamage(DamageSource source) {
        return switch (getElement()) {
            case PYRO -> source.is(DamageTypeTags.IS_FIRE);
            case CRYO -> source.is(DamageTypeTags.IS_FREEZING) || source.getDirectEntity() instanceof Snowball;
            case ELECTRO -> source.is(DamageTypeTags.IS_LIGHTNING);
            case HYDRO -> source.is(DamageTypeTags.IS_DROWNING);
            default -> false;
        };
    }

    // 供各无相与子实体统一查询：某次伤害/手持物品在 Minecraft 原版生存映射下代表什么元素属性
    @Nullable
    public static HypostasisElement detectIncomingElement(Level level, DamageSource source) {
        if (source.getDirectEntity() instanceof Snowball || source.is(DamageTypeTags.IS_FREEZING)) {
            return HypostasisElement.CRYO;
        }
        if (source.getDirectEntity() instanceof AbstractThrownPotion) {
            return HypostasisElement.HYDRO;
        }
        if (source.getDirectEntity() instanceof ThrownTrident || source.is(DamageTypeTags.IS_LIGHTNING)) {
            return HypostasisElement.ELECTRO;
        }
        if (source.is(DamageTypeTags.IS_FIRE) || (source.getDirectEntity() != null && source.getDirectEntity().isOnFire())) {
            return HypostasisElement.PYRO;
        }
        if (source.is(DamageTypeTags.IS_EXPLOSION)) {
            return HypostasisElement.GEO;
        }
        if (source.getEntity() instanceof LivingEntity attacker) {
            ItemStack held = attacker.getMainHandItem();
            if (held.is(Items.WATER_BUCKET) || held.is(Items.WET_SPONGE) || held.is(Items.POTION)) {
                return HypostasisElement.HYDRO;
            }
            if (held.is(Items.ICE) || held.is(Items.PACKED_ICE) || held.is(Items.BLUE_ICE)
                    || held.is(Items.POWDER_SNOW_BUCKET) || held.is(Items.SNOWBALL)) {
                return HypostasisElement.CRYO;
            }
            if (held.is(Items.FLINT_AND_STEEL) || held.is(Items.FIRE_CHARGE) || held.is(Items.BLAZE_ROD) || held.is(Items.LAVA_BUCKET)) {
                return HypostasisElement.PYRO;
            }
            if (held.is(Items.BONE_MEAL) || held.is(Items.WHEAT_SEEDS) || held.is(Items.OAK_SAPLING)
                    || held.is(Items.MOSS_BLOCK) || held.is(Items.VINE)) {
                return HypostasisElement.DENDRO;
            }
            if (held.is(Items.REDSTONE) || held.is(Items.REDSTONE_BLOCK)
                    || Items.LIGHTNING_ROD.asList().contains(held.getItem()) || held.is(Items.TRIDENT)) {
                return HypostasisElement.ELECTRO;
            }
            if (held.is(ItemTags.PICKAXES) || held.is(ItemTags.AXES) || held.is(Items.MACE)) {
                return HypostasisElement.GEO;
            }
            var lookup = level.registryAccess().lookup(Registries.ENCHANTMENT);
            if (lookup.isPresent()) {
                var reg = lookup.get();
                boolean fire = reg.get(Enchantments.FIRE_ASPECT).map(h -> held.getEnchantmentLevel(h) > 0).orElse(false)
                        || reg.get(Enchantments.FLAME).map(h -> held.getEnchantmentLevel(h) > 0).orElse(false);
                if (fire) {
                    return HypostasisElement.PYRO;
                }
            }
        }
        return null;
    }

    protected boolean handleSpecialElementalHit(DamageSource source, float amount, @Nullable HypostasisElement incomingElement) {
        return false;
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        if (this.isInvulnerableTo(level, source)) {
            return false;
        }
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return super.hurtServer(level, source, amount);
        }

        if (isSameElementImmuneDamage(source)) {
            if (source.getEntity() instanceof ServerPlayer sp) {
                sendThrottledCombatHint(sp, "message.genshin_hypostases.element_immune", getElement().chatColor);
            }
            return false;
        }

        HypostasisElement incoming = detectIncomingElement(level, source);
        if (handleSpecialElementalHit(source, amount, incoming)) {
            return true;
        }

        if (isInRevivalPhase()) {
            this.playSound(SoundEvents.AMETHYST_BLOCK_HIT, 0.9F, 0.7F);
            return false;
        }

        float effective = amount;
        if (!isCoreExposed()) {
            float red = GenshinHypostasesConfig.SHELL_DAMAGE_REDUCTION.get().floatValue();
            effective = amount * (1.0F - red);
            this.playSound(SoundEvents.AMETHYST_BLOCK_HIT, 0.9F, 0.78F);
            if (effective <= 0.01F) {
                level.sendParticles(ParticleTypes.CRIT, this.getX(), this.getY() + 1.3D, this.getZ(),
                        6, 0.6D, 0.6D, 0.6D, 0.06D);
                return false;
            }
        }

        float revivalTriggerHp = Math.max(1.0F,
                this.getMaxHealth() * GenshinHypostasesConfig.REVIVAL_TRIGGER_HEALTH_RATIO.get().floatValue());
        if (GenshinHypostasesConfig.ENABLE_REVIVAL_MECHANISM.get()
                && !this.defeatedPermanently
                && canTriggerRevivalPhase()
                && (this.getHealth() - effective) <= revivalTriggerHp) {
            this.setHealth(revivalTriggerHp);
            startRevivalPhase();
            return true;
        }

        return super.hurtServer(level, source, effective);
    }

    public void finishPermanentDefeat() {
        if (this.defeatedPermanently) {
            return;
        }
        this.defeatedPermanently = true;
        this.entityData.set(MECHANISM_BAR_RATIO, -1.0F);
        this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 1.3F, 0.9F);
        this.playSound(SoundEvents.AMETHYST_CLUSTER_BREAK, 1.5F, 0.8F);
        HypostasisFxEntity.spawnBurst(this.level(), getElement(), this.position().add(0.0D, 1.25D, 0.0D), 3.0F);
        if (this.level() instanceof ServerLevel sl) {
            this.hurtServer(sl, this.damageSources().genericKill(), Float.MAX_VALUE);
        }
    }

    @Override
    protected void dropCustomDeathLoot(ServerLevel level, DamageSource damageSource, boolean recentlyHit) {
        super.dropCustomDeathLoot(level, damageSource, recentlyHit);
        Item trophy = getTrophyDropItem();
        if (trophy != null) {
            ItemEntity drop = this.spawnAtLocation(level, new ItemStack(trophy, 1));
            if (drop != null) {
                drop.setGlowingTag(true);
            }
        }
    }

    @Override
    public boolean causeFallDamage(double fallDistance, float multiplier, DamageSource source) {
        return false;
    }

    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) {
        return false;
    }

    @Override
    public void startSeenByPlayer(ServerPlayer player) {
        super.startSeenByPlayer(player);
        this.bossEvent.addPlayer(player);
    }

    @Override
    public void stopSeenByPlayer(ServerPlayer player) {
        super.stopSeenByPlayer(player);
        this.bossEvent.removePlayer(player);
    }

    public void setArenaHomePos(@Nullable BlockPos pos) {
        this.arenaHomePos = pos;
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        output.putBoolean("DefeatedPermanently", this.defeatedPermanently);
        output.putBoolean("AnnouncedEnrage", this.announcedEnrage);
        output.putBoolean("AnnouncedOverdrive", this.announcedOverdrive);
        if (this.arenaHomePos != null) {
            output.putLong("ArenaHomePos", this.arenaHomePos.asLong());
        }
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        this.defeatedPermanently = input.getBooleanOr("DefeatedPermanently", false);
        this.announcedEnrage = input.getBooleanOr("AnnouncedEnrage", false);
        this.announcedOverdrive = input.getBooleanOr("AnnouncedOverdrive", false);
        input.getLong("ArenaHomePos").ifPresent(packed -> this.arenaHomePos = BlockPos.of(packed));
    }

    // ==================== 通用几何与区域伤害辅助方法 ====================

    public void dealAreaSkillDamage(Vec3 center, double radius, double multiplier, double knockbackStrength) {
        float dmg = computeSkillDamage(multiplier);
        AABB box = new AABB(center.x - radius, center.y - 1.8D, center.z - radius,
                center.x + radius, center.y + 3.5D, center.z + radius);
        for (LivingEntity victim : this.level().getEntitiesOfClass(LivingEntity.class, box, this::isValidCombatTarget)) {
            double dx = victim.getX() - center.x;
            double dz = victim.getZ() - center.z;
            if (dx * dx + dz * dz <= radius * radius) {
                inflictHypostasisDamage(victim, this, dmg, knockbackStrength, -dx, -dz);
            }
        }
    }

    public Vec3 getForwardFlat() {
        float rad = this.getYRot() * Mth.DEG_TO_RAD;
        return new Vec3(-Mth.sin(rad), 0.0D, Mth.cos(rad));
    }

    public Vec3 horizontalDirTo(Entity target) {
        Vec3 d = new Vec3(target.getX() - this.getX(), 0.0D, target.getZ() - this.getZ());
        return d.lengthSqr() < 1.0E-5D ? getForwardFlat() : d.normalize();
    }

    public void faceEntitySmooth(Entity target, float maxTurn) {
        double dx = target.getX() - this.getX();
        double dz = target.getZ() - this.getZ();
        float desired = (float) (Mth.atan2(dz, dx) * (180.0D / Math.PI)) - 90.0F;
        float next = Mth.rotLerp(Mth.clamp(maxTurn / 90.0F, 0.05F, 1.0F), this.getYRot(), desired);
        this.setYRot(next);
        this.yBodyRot = next;
        this.yHeadRot = next;
    }

    public double findGroundY(double x, double refY, double z) {
        BlockPos base = BlockPos.containing(x, refY + 2.5D, z);
        for (int dy = 0; dy <= 10; dy++) {
            BlockPos check = base.below(dy);
            if (!this.level().getBlockState(check).getCollisionShape(this.level(), check).isEmpty()) {
                return check.getY() + 1.0D;
            }
        }
        int hm = this.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z));
        return Math.abs(hm - refY) <= 14.0D ? hm : refY;
    }

    private record CombatHintStamp(String key, long tick) {
    }

    private static final int COMBAT_HINT_COOLDOWN_TICKS = 60;
    private static final Map<UUID, CombatHintStamp> LAST_COMBAT_HINT = new HashMap<>();

    // 统一发送带冷却节流的极简战斗提示：同一玩家 3 秒内不重复刷屏同类提示，切换提示类型立即生效。
    public static void sendThrottledCombatHint(ServerPlayer player, String translationKey, ChatFormatting color) {
        long now = player.level().getGameTime();
        CombatHintStamp prev = LAST_COMBAT_HINT.get(player.getUUID());
        if (prev != null && prev.key().equals(translationKey) && (now - prev.tick()) < COMBAT_HINT_COOLDOWN_TICKS) {
            return;
        }
        if (LAST_COMBAT_HINT.size() > 64) {
            LAST_COMBAT_HINT.entrySet().removeIf(e -> (now - e.getValue().tick()) > 600L);
        }
        LAST_COMBAT_HINT.put(player.getUUID(), new CombatHintStamp(translationKey, now));
        player.sendOverlayMessage(Component.translatable(translationKey).withStyle(color));
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>("main", 2, state -> {
            String key = this.entityData.get(ACTIVE_ANIM_KEY);
            boolean loop = this.entityData.get(ACTIVE_ANIM_LOOP);
            if (!key.equals(this.clientLastAnimKey) || loop != this.clientLastLoop) {
                this.clientLastAnimKey = key;
                this.clientLastLoop = loop;
                String full = "animation." + getModelName() + "." + key;
                this.clientCachedAnim = loop
                        ? RawAnimation.begin().thenLoop(full)
                        : RawAnimation.begin().thenPlayAndHold(full);
            }
            return state.setAndContinue(this.clientCachedAnim);
        }));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.animCache;
    }

    // 防空指针高侵略性战斗 AI Goal
    private static final class BaseHypostasisCombatGoal extends Goal {
        private final AbstractHypostasisEntity boss;

        BaseHypostasisCombatGoal(AbstractHypostasisEntity boss) {
            this.boss = boss;
            this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            LivingEntity t = this.boss.getTarget();
            return t != null && t.isAlive() && !this.boss.isInRevivalPhase();
        }

        @Override
        public boolean canContinueToUse() {
            LivingEntity t = this.boss.getTarget();
            return t != null && t.isAlive() && !this.boss.isInRevivalPhase();
        }

        @Override
        public void start() {
            if (this.boss.getStateId() == STATE_IDLE) {
                this.boss.comboSkillsLeft = this.boss.computeTargetComboLength();
                this.boss.enterGuardCruise(5);
            }
        }

        @Override
        public void stop() {
            this.boss.getNavigation().stop();
        }

        @Override
        public void tick() {
            // 严格取局部变量判空与存活，防止奇数 tick 未重检 canContinueToUse 导致空指针！
            LivingEntity target = this.boss.getTarget();
            if (target == null || !target.isAlive() || this.boss.isInRevivalPhase()) {
                return;
            }

            int sid = this.boss.getStateId();
            if (sid != STATE_GUARD_MOVE && sid != STATE_IDLE) {
                this.boss.getLookControl().setLookAt(target, 26.0F, 26.0F);
                return;
            }

            if (sid == STATE_IDLE) {
                this.boss.comboSkillsLeft = this.boss.computeTargetComboLength();
                this.boss.enterGuardCruise(4);
            }

            double distSqr = this.boss.distanceToSqr(target);
            this.boss.faceEntitySmooth(target, 24.0F);

            // 目标拉远超过 9.5 格时直接元素折跃闪现突袭贴脸！
            if (distSqr > 90.0D && this.boss.blinkCooldown <= 0 && this.boss.shouldApproachTargetInCruise()) {
                this.boss.performElementalBlinkTowards(target, 4.8D);
                distSqr = this.boss.distanceToSqr(target);
            }

            if (this.boss.shouldApproachTargetInCruise() && distSqr > 16.0D) {
                double spd = this.boss.isOverdrivePhase() ? 1.55D : (this.boss.isEnragedPhase() ? 1.38D : 1.18D);
                this.boss.getNavigation().moveTo(target, spd);
            } else {
                this.boss.getNavigation().stop();
            }

            if (this.boss.nextSkillCooldown <= 0) {
                this.boss.selectAndStartNextSkill(target, distSqr);
            }
        }
    }

    protected boolean shouldApproachTargetInCruise() {
        return true;
    }
}
