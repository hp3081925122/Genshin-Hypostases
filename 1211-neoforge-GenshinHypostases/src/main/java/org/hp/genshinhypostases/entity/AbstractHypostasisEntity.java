package org.hp.genshinhypostases.entity;

import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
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
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.PickaxeItem;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.hp.genshinhypostases.GenshinHypostasesConfig;
import org.hp.genshinhypostases.HypostasisElement;
import org.hp.genshinhypostases.entity.sub.HypostasisFxEntity;
import org.hp.genshinhypostases.item.ElementalResonatorItem;
import org.hp.genshinhypostases.item.HypostasisTrophyItem;
import org.hp.hpslib.data.PlayerPersistentDataUtil;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

// 七大无相系列公共基类：统一实现一次性配置属性写入、超质壳保护/核心暴露、同元素免疫、百分比半血狂暴与复苏拦截。
public abstract class AbstractHypostasisEntity extends Monster implements GeoEntity {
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

    protected int stateMaxTicks = 60;
    protected int nextSkillCooldown = 30;
    protected int skillCursor = 0;
    protected boolean defeatedPermanently = false;
    @Nullable
    protected BlockPos arenaHomePos = null;

    private String clientLastAnimKey = "";
    private boolean clientLastLoop = true;
    private RawAnimation clientCachedAnim;

    protected AbstractHypostasisEntity(EntityType<? extends AbstractHypostasisEntity> type, Level level, HypostasisElement element) {
        super(type, level);
        this.xpReward = 85;
        this.bossEvent = new ServerBossEvent(
                this.getDisplayName(),
                element.barColor,
                BossEvent.BossBarOverlay.NOTCHED_10);
        this.clientCachedAnim = RawAnimation.begin().thenLoop("animation." + getModelName() + ".idle");
    }

    public static AttributeSupplier.Builder createBaseHypostasisAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 320.0D)
                .add(Attributes.ATTACK_DAMAGE, 12.0D)
                .add(Attributes.ARMOR, 10.0D)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.30D)
                .add(Attributes.FOLLOW_RANGE, 48.0D)
                .add(Attributes.STEP_HEIGHT, 1.35D);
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
        this.goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 0.72D));
        this.goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 16.0F));

        this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
        this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
    }

    @Nullable
    @Override
    public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, MobSpawnType spawnType, @Nullable SpawnGroupData spawnGroupData) {
        SpawnGroupData data = super.finalizeSpawn(level, difficulty, spawnType, spawnGroupData);
        applyConfigAttributesOnce();
        return data;
    }

    @Override
    public void onAddedToLevel() {
        super.onAddedToLevel();
        if (!this.level().isClientSide && GenshinHypostasesConfig.SPEC.isLoaded()) {
            applyConfigAttributesOnce();
        }
    }

    // 严格遵守一次性属性初始化规范：通过实体持久化 NBT 标记保证每个实体终生只应用一次配置文件属性。
    private void applyConfigAttributesOnce() {
        if (this.level().isClientSide || !GenshinHypostasesConfig.SPEC.isLoaded()) {
            return;
        }
        String flagKey = "genshin_hypostases_attr_applied_" + getElement().id;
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

    // 百分比血量判定半血转阶段，绝不使用固定血量数值。
    public boolean isEnragedPhase() {
        float max = this.getMaxHealth();
        return max > 0.0F && (this.getHealth() / max) <= GenshinHypostasesConfig.ENRAGE_HEALTH_RATIO.get().floatValue();
    }

    // 技能伤害统一与当前基础攻击力挂钩再乘以对应技能倍率。
    public float computeSkillDamage(double multiplier) {
        return (float) Math.max(1.0D, this.getAttributeValue(Attributes.ATTACK_DAMAGE) * multiplier);
    }

    // 受控温和击退，调用原版 knockback 以确保目标的击退抗性生效。
    public void applyControlledKnockback(LivingEntity target, double strength, double rx, double rz) {
        double clamped = Mth.clamp(strength, 0.05D, 0.58D);
        double dx = rx;
        double dz = rz;
        if (Math.abs(dx) < 1.0E-4D && Math.abs(dz) < 1.0E-4D) {
            dx = this.getX() - target.getX();
            dz = this.getZ() - target.getZ();
        }
        target.knockback(clamped, dx, dz);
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

    public void enterCoreExposureWindow() {
        enterCoreExposureWindow(GenshinHypostasesConfig.CORE_EXPOSE_TICKS.get());
    }

    public void enterCoreExposureWindow(int ticks) {
        int actual = isEnragedPhase() ? Math.max(40, (int) (ticks * 0.82F)) : ticks;
        this.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.15F, 1.15F);
        switchState(STATE_CORE_EXPOSE, actual, "core_expose", true, true);
    }

    public void enterGuardCruise(int cooldownTicks) {
        switchState(STATE_GUARD_MOVE, 40, "guard_loop", true, false);
        this.nextSkillCooldown = isEnragedPhase() ? Math.max(12, (int) (cooldownTicks * 0.75F)) : cooldownTicks;
    }

    @Override
    public void tick() {
        super.tick();
        if (!this.level().isClientSide) {
            int st = getStateTick() + 1;
            this.entityData.set(STATE_TICK, st);
            if (this.nextSkillCooldown > 0) {
                this.nextSkillCooldown--;
            }

            int sid = getStateId();
            if (sid == STATE_REVIVAL) {
                tickRevivalPhase(st);
            } else if (sid == STATE_CORE_EXPOSE) {
                this.setDeltaMovement(0.0D, this.getDeltaMovement().y * 0.6D, 0.0D);
                if (st >= this.stateMaxTicks) {
                    enterGuardCruise(26);
                }
            } else if (sid == STATE_GUARD_MOVE || sid == STATE_IDLE) {
                if (this.getTarget() == null && sid == STATE_GUARD_MOVE && st > 40) {
                    switchState(STATE_IDLE, 80, "idle", true, false);
                }
                if (this.getTarget() == null && this.arenaHomePos != null && this.tickCount % 20 == 0) {
                    double dHome = this.distanceToSqr(this.arenaHomePos.getX() + 0.5D, this.arenaHomePos.getY(), this.arenaHomePos.getZ() + 0.5D);
                    if (dHome > 16.0D * 16.0D) {
                        this.getNavigation().moveTo(this.arenaHomePos.getX() + 0.5D, this.arenaHomePos.getY(), this.arenaHomePos.getZ() + 0.5D, 1.1D);
                    }
                }
            } else {
                tickActiveSkill(sid, st, this.getTarget());
            }
            updateServerBossBar();
        }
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
        if (source.getDirectEntity() instanceof HypostasisFxEntity fx && fx.getPlayerBoltElement() == getElement()) {
            return true;
        }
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
        if (source.getDirectEntity() instanceof HypostasisFxEntity fx && fx.getPlayerBoltElement() != null) {
            return fx.getPlayerBoltElement();
        }
        if (source.getDirectEntity() instanceof Snowball || source.is(DamageTypeTags.IS_FREEZING)) {
            return HypostasisElement.CRYO;
        }
        if (source.getDirectEntity() instanceof ThrownPotion) {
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
            if (held.getItem() instanceof HypostasisTrophyItem trophy) {
                return trophy.getElement();
            }
            if (held.getItem() instanceof ElementalResonatorItem) {
                return ElementalResonatorItem.getSelectedElement(held);
            }
            if (held.is(Items.WATER_BUCKET) || held.is(Items.WET_SPONGE) || held.is(Items.POTION)) {
                return HypostasisElement.HYDRO;
            }
            if (held.is(Items.ICE) || held.is(Items.PACKED_ICE) || held.is(Items.BLUE_ICE) || held.is(Items.POWDER_SNOW_BUCKET)) {
                return HypostasisElement.CRYO;
            }
            if (held.is(Items.FLINT_AND_STEEL) || held.is(Items.FIRE_CHARGE) || held.is(Items.BLAZE_ROD) || held.is(Items.LAVA_BUCKET)) {
                return HypostasisElement.PYRO;
            }
            if (held.is(Items.BONE_MEAL) || held.is(Items.WHEAT_SEEDS) || held.is(Items.OAK_SAPLING)
                    || held.is(Items.MOSS_BLOCK) || held.is(Items.VINE)) {
                return HypostasisElement.DENDRO;
            }
            if (held.is(Items.REDSTONE) || held.is(Items.REDSTONE_BLOCK) || held.is(Items.LIGHTNING_ROD) || held.is(Items.TRIDENT)) {
                return HypostasisElement.ELECTRO;
            }
            if (held.getItem() instanceof PickaxeItem || held.getItem() instanceof AxeItem || held.is(Items.MACE)) {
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

    // 子类可覆写以拦截特殊机制受击（例如无相之火燃烧火盾受水削盾、无相之草刺球受火燃烧中断、无相之冰复苏护盾受火削减）
    protected boolean handleSpecialElementalHit(DamageSource source, float amount, @Nullable HypostasisElement incomingElement) {
        return false;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (this.isInvulnerableTo(source)) {
            return false;
        }
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return super.hurt(source, amount);
        }
        if (this.level().isClientSide) {
            return false;
        }

        // 同元素完全免疫
        if (isSameElementImmuneDamage(source)) {
            if (source.getEntity() instanceof ServerPlayer sp) {
                sp.displayClientMessage(Component.translatable("message.genshin_hypostases.element_immune")
                        .withStyle(getElement().chatColor), true);
            }
            return false;
        }

        HypostasisElement incoming = detectIncomingElement(this.level(), source);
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
            if (effective <= 0.01F) {
                this.playSound(SoundEvents.AMETHYST_BLOCK_HIT, 1.0F, 0.78F);
                if (this.level() instanceof ServerLevel sl) {
                    sl.sendParticles(ParticleTypes.CRIT, this.getX(), this.getY() + 1.3D, this.getZ(),
                            6, 0.6D, 0.6D, 0.6D, 0.06D);
                }
                if (source.getEntity() instanceof ServerPlayer sp) {
                    sp.displayClientMessage(Component.translatable("message.genshin_hypostases.shell_guarded")
                            .withStyle(getElement().chatColor), true);
                }
                return false;
            }
        }

        if (GenshinHypostasesConfig.ENABLE_REVIVAL_MECHANISM.get()
                && !this.defeatedPermanently
                && canTriggerRevivalPhase()
                && (this.getHealth() - effective) <= 0.5F) {
            this.setHealth(1.0F);
            startRevivalPhase();
            return true;
        }

        return super.hurt(source, effective);
    }

    public void finishPermanentDefeat() {
        if (this.defeatedPermanently) {
            return;
        }
        this.defeatedPermanently = true;
        this.entityData.set(MECHANISM_BAR_RATIO, -1.0F);
        this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 1.3F, 0.9F);
        this.playSound(SoundEvents.AMETHYST_CLUSTER_BREAK, 1.5F, 0.8F);
        HypostasisFxEntity.spawnBurst(this.level(), getElement(), this.position().add(0.0D, 1.25D, 0.0D), 2.5F);
        this.hurt(this.damageSources().genericKill(), Float.MAX_VALUE);
    }

    @Override
    protected void dropCustomDeathLoot(ServerLevel level, DamageSource damageSource, boolean recentlyHit) {
        super.dropCustomDeathLoot(level, damageSource, recentlyHit);
        Item trophy = getTrophyDropItem();
        if (trophy != null) {
            ItemEntity drop = this.spawnAtLocation(new ItemStack(trophy, 2 + this.random.nextInt(2)));
            if (drop != null) {
                drop.setGlowingTag(true);
            }
        }
    }

    @Override
    public boolean causeFallDamage(float fallDistance, float multiplier, DamageSource source) {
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
    public void addAdditionalSaveData(CompoundTag compound) {
        super.addAdditionalSaveData(compound);
        compound.putBoolean("DefeatedPermanently", this.defeatedPermanently);
        if (this.arenaHomePos != null) {
            compound.putLong("ArenaHomePos", this.arenaHomePos.asLong());
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag compound) {
        super.readAdditionalSaveData(compound);
        this.defeatedPermanently = compound.getBoolean("DefeatedPermanently");
        if (compound.contains("ArenaHomePos")) {
            this.arenaHomePos = BlockPos.of(compound.getLong("ArenaHomePos"));
        }
    }

    // ==================== 通用几何与区域伤害辅助方法 ====================

    public void dealAreaSkillDamage(Vec3 center, double radius, double multiplier, double knockbackStrength) {
        float dmg = computeSkillDamage(multiplier);
        AABB box = new AABB(center.x - radius, center.y - 1.6D, center.z - radius,
                center.x + radius, center.y + 3.2D, center.z + radius);
        for (LivingEntity victim : this.level().getEntitiesOfClass(LivingEntity.class, box, this::isValidCombatTarget)) {
            double dx = victim.getX() - center.x;
            double dz = victim.getZ() - center.z;
            if (dx * dx + dz * dz <= radius * radius) {
                if (victim.hurt(this.damageSources().mobAttack(this), dmg)) {
                    applyControlledKnockback(victim, knockbackStrength, -dx, -dz);
                }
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
        float next = Mth.rotLerp(maxTurn / 90.0F, this.getYRot(), desired);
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

    protected void broadcastHintToPlayers(Component msg) {
        for (ServerPlayer sp : this.bossEvent.getPlayers()) {
            sp.displayClientMessage(msg, true);
        }
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "main", 3, state -> {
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

    // 防空指针安全战斗 AI Goal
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
                this.boss.enterGuardCruise(20);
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
                this.boss.getLookControl().setLookAt(target, 20.0F, 20.0F);
                return;
            }

            if (sid == STATE_IDLE) {
                this.boss.enterGuardCruise(15);
            }

            double distSqr = this.boss.distanceToSqr(target);
            this.boss.faceEntitySmooth(target, 14.0F);

            if (this.boss.shouldApproachTargetInCruise() && distSqr > 22.0D) {
                this.boss.getNavigation().moveTo(target, this.boss.isEnragedPhase() ? 1.25D : 1.05D);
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
