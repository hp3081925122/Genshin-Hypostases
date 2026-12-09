package org.hp.genshinhypostases.entity.sub;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.hp.genshinhypostases.GenshinHypostasesConfig;
import org.hp.genshinhypostases.HypostasisElement;
import org.hp.genshinhypostases.entity.AbstractHypostasisEntity;
import org.hp.genshinhypostases.entity.boss.ElectroHypostasisEntity;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

// 无相之雷「落雷囚笼」八方创生雷柱子实体：
// 落地砸击造成 100% ATK 雷伤；携带等价 4.4 GU 雷元素护盾（映射为真实实体血量），玩家可用火/冰/草等元素反应击碎柱子破开逃生缺口。
public final class ElectroPrisonPillarEntity extends PathfinderMob implements GeoEntity {
    private static final float DEFAULT_SHIELD_HP = 25.0F;
    private static final RawAnimation ANIM_SEQ = RawAnimation.begin()
            .thenPlay("animation.electro_pillar.emerge")
            .thenLoop("animation.electro_pillar.idle");

    private static final EntityDataAccessor<Integer> OWNER_ID =
            SynchedEntityData.defineId(ElectroPrisonPillarEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> PILLAR_INDEX =
            SynchedEntityData.defineId(ElectroPrisonPillarEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> MAX_LIFE =
            SynchedEntityData.defineId(ElectroPrisonPillarEntity.class, EntityDataSerializers.INT);

    private final AnimatableInstanceCache animCache = GeckoLibUtil.createInstanceCache(this);
    private double impactSkillMultiplier = 1.0D;

    public ElectroPrisonPillarEntity(EntityType<? extends ElectroPrisonPillarEntity> type, Level level) {
        super(type, level);
        this.setNoGravity(true);
        this.noPhysics = true;
        this.xpReward = 0;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, DEFAULT_SHIELD_HP)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.0D);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(OWNER_ID, -1);
        this.entityData.define(PILLAR_INDEX, 0);
        this.entityData.define(MAX_LIFE, 100);
    }

    public void setup(int ownerId, int index, int lifeTicks) {
        setup(ownerId, index, lifeTicks, 1.0D);
    }

    public void setup(int ownerId, int index, int lifeTicks, double impactMultiplier) {
        this.entityData.set(OWNER_ID, ownerId);
        this.entityData.set(PILLAR_INDEX, index);
        this.entityData.set(MAX_LIFE, lifeTicks);
        // 雷柱血量与 Boss 最大生命值挂钩，兼顾原版与高数值环境
        Entity owner = this.level().getEntity(ownerId);
        float scaledHp = owner instanceof LivingEntity liv
                ? Math.max(16.0F, liv.getMaxHealth() * 0.050F)
                : DEFAULT_SHIELD_HP;
        AttributeInstance maxHpAttr = this.getAttribute(Attributes.MAX_HEALTH);
        if (maxHpAttr != null) {
            maxHpAttr.setBaseValue(scaledHp);
        }
        this.setHealth(scaledHp);
        this.impactSkillMultiplier = impactMultiplier;
    }

    public int getOwnerId() {
        return this.entityData.get(OWNER_ID);
    }

    public int getPillarIndex() {
        return this.entityData.get(PILLAR_INDEX);
    }

    public float getShieldRatio() {
        return Mth.clamp(this.getHealth() / Math.max(1.0F, this.getMaxHealth()), 0.0F, 1.0F);
    }

    @Override
    public boolean isSensitiveToWater() {
        return true;
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        return source.is(DamageTypeTags.IS_DROWNING) || super.isInvulnerableTo(source);
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (stack.is(Items.FLINT_AND_STEEL) || stack.is(Items.FIRE_CHARGE)
                || stack.is(Items.ICE) || stack.is(Items.PACKED_ICE) || stack.is(Items.BLUE_ICE)
                || stack.is(Items.SNOWBALL) || stack.is(Items.BONE_MEAL) || stack.is(Items.MOSS_BLOCK)) {
            if (!this.level().isClientSide) {
                if (stack.is(Items.FLINT_AND_STEEL)) {
                    stack.hurtAndBreak(1, player, p -> p.broadcastBreakEvent(hand));
                } else if (!player.getAbilities().instabuild) {
                    stack.shrink(1);
                }
                consumeShield(this.getMaxHealth() * 0.42F, true);
            }
            return InteractionResult.sidedSuccess(this.level().isClientSide);
        }
        return super.mobInteract(player, hand);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (this.isInvulnerableTo(source) || this.isRemoved()) {
            return false;
        }
        if (this.level().isClientSide) {
            return true;
        }
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            shatterPillar();
            return true;
        }
        HypostasisElement el = AbstractHypostasisEntity.detectIncomingElement(this.level(), source);
        if (el == HypostasisElement.ELECTRO) {
            return false;
        }
        float maxHp = Math.max(1.0F, this.getMaxHealth());
        float delta;
        boolean reaction;
        if (el == HypostasisElement.PYRO || el == HypostasisElement.CRYO || el == HypostasisElement.DENDRO) {
            delta = Math.max(amount, maxHp * 0.42F);
            reaction = true;
        } else if (el != null || source.is(DamageTypeTags.WITCH_RESISTANT_TO)) {
            delta = Math.max(amount, maxHp * 0.30F);
            reaction = true;
        } else {
            delta = amount * 0.25F;
            reaction = false;
        }
        consumeShield(delta, reaction);
        this.hurtTime = 8;
        return true;
    }

    private void consumeShield(float delta, boolean reaction) {
        float left = Math.max(0.0F, this.getHealth() - delta);
        this.setHealth(Math.max(0.01F, left));
        this.playSound(reaction ? SoundEvents.AMETHYST_CLUSTER_BREAK : SoundEvents.AMETHYST_BLOCK_HIT, 1.0F, 1.25F);
        if (this.level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, this.getX(), this.getY() + 1.1D, this.getZ(),
                    reaction ? 12 : 4, 0.35D, 0.65D, 0.35D, 0.08D);
        }
        if (left <= 0.01F) {
            shatterPillar();
        }
    }

    private void shatterPillar() {
        if (!this.isAlive()) {
            return;
        }
        this.playSound(SoundEvents.GLASS_BREAK, 1.1F, 0.85F);
        HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.ELECTRO, this.position().add(0.0D, 1.1D, 0.0D), 1.25F);
        this.discard();
    }

    @Override
    public void tick() {
        super.tick();
        this.setDeltaMovement(Vec3.ZERO);
        if (!this.level().isClientSide) {
            Entity owner = this.level().getEntity(getOwnerId());
            if (this.tickCount == 5) {
                this.playSound(SoundEvents.ANVIL_LAND, 0.65F, 0.78F);
                HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.ELECTRO, this.position().add(0.0D, 0.45D, 0.0D), 0.95F);
                if (owner instanceof ElectroHypostasisEntity electro && electro.isAlive()) {
                    double mult = this.impactSkillMultiplier * GenshinHypostasesConfig.ELECTRO_WIKI_DAMAGE_SCALE.get();
                    electro.dealAreaSkillDamage(this.position(), 2.15D, mult, 0.36D);
                }
            }
            if (this.tickCount >= this.entityData.get(MAX_LIFE) || !(owner instanceof AbstractHypostasisEntity b) || !b.isAlive()) {
                this.discard();
            }
        }
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public void readAdditionalSaveData(CompoundTag compound) {
        super.readAdditionalSaveData(compound);
        this.entityData.set(OWNER_ID, compound.getInt("OwnerId"));
        this.entityData.set(PILLAR_INDEX, compound.getInt("PillarIndex"));
        if (compound.contains("ShieldGauge")) {
            this.setHealth(Mth.clamp(compound.getFloat("ShieldGauge"), 0.01F, this.getMaxHealth()));
        }
    }

    @Override
    public void addAdditionalSaveData(CompoundTag compound) {
        super.addAdditionalSaveData(compound);
        compound.putInt("OwnerId", getOwnerId());
        compound.putInt("PillarIndex", getPillarIndex());
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "main", 0, s -> s.setAndContinue(ANIM_SEQ)));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.animCache;
    }
}
