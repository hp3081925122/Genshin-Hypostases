package org.hp.genshinhypostases.entity.sub;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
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
import org.hp.genshinhypostases.HypostasisElement;
import org.hp.genshinhypostases.entity.AbstractHypostasisEntity;
import org.hp.genshinhypostases.entity.boss.ElectroHypostasisEntity;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

// 无相之雷濒死分裂的「复苏棱镜」子实体：使用火、冰、雪球、风/草/岩共鸣或爆炸高效破除能量。
public final class RevivalPrismEntity extends PathfinderMob implements GeoEntity {
    private static final RawAnimation ANIM_IDLE = RawAnimation.begin().thenLoop("animation.revival_prism.idle");

    private static final EntityDataAccessor<Integer> OWNER_ID =
            SynchedEntityData.defineId(RevivalPrismEntity.class, EntityDataSerializers.INT);

    private final AnimatableInstanceCache animCache = GeckoLibUtil.createInstanceCache(this);
    private int maxLifeTicks = 340;

    public RevivalPrismEntity(EntityType<? extends RevivalPrismEntity> type, Level level) {
        super(type, level);
        this.setNoGravity(true);
        this.xpReward = 0;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 18.0D)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.0D);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(OWNER_ID, -1);
    }

    public void bindOwner(ElectroHypostasisEntity owner, int durationTicks) {
        this.entityData.set(OWNER_ID, owner.getId());
        // 棱镜血量与 Boss 最大生命值挂钩，适配原版与高数值环境
        float scaledHp = Math.max(12.0F, owner.getMaxHealth() * 0.036F);
        AttributeInstance maxHpAttr = this.getAttribute(Attributes.MAX_HEALTH);
        if (maxHpAttr != null) {
            maxHpAttr.setBaseValue(scaledHp);
        }
        this.setHealth(scaledHp);
        this.maxLifeTicks = durationTicks + 20;
    }

    public int getOwnerId() {
        return this.entityData.get(OWNER_ID);
    }

    @Nullable
    public ElectroHypostasisEntity resolveOwner() {
        Entity e = this.level().getEntity(getOwnerId());
        return e instanceof ElectroHypostasisEntity b ? b : null;
    }

    public float getEnergyRatio() {
        return Mth.clamp(this.getHealth() / Math.max(1.0F, this.getMaxHealth()), 0.0F, 1.0F);
    }

    @Override
    public void tick() {
        super.tick();
        this.setDeltaMovement(Vec3.ZERO);
        if (!this.level().isClientSide) {
            ElectroHypostasisEntity owner = resolveOwner();
            if (owner == null || !owner.isAlive() || !owner.isInRevivalPhase() || this.tickCount > this.maxLifeTicks) {
                this.discard();
                return;
            }
            if (this.getRemainingFireTicks() > 0 && this.tickCount % 15 == 0) {
                consumeEnergy(this.getMaxHealth() * 0.20F, true);
            }
        }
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
                || stack.is(Items.SNOWBALL) || stack.is(Items.BONE_MEAL) || stack.is(Items.MOSS_BLOCK)
                || stack.is(Items.VINE) || stack.is(Items.OAK_SAPLING)) {
            if (!this.level().isClientSide) {
                if (stack.is(Items.FLINT_AND_STEEL)) {
                    stack.hurtAndBreak(1, player, LivingEntity.getSlotForHand(hand));
                    this.igniteForSeconds(4.0F);
                } else if (!player.getAbilities().instabuild) {
                    stack.shrink(1);
                }
                consumeEnergy(this.getMaxHealth() * 0.45F, true);
            }
            return InteractionResult.sidedSuccess(this.level().isClientSide);
        }
        return super.mobInteract(player, hand);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (this.isInvulnerableTo(source)) {
            return false;
        }
        if (this.level().isClientSide) {
            return true;
        }
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            shatter();
            return true;
        }
        HypostasisElement el = AbstractHypostasisEntity.detectIncomingElement(this.level(), source);
        if (el == HypostasisElement.ELECTRO) {
            return false;
        }
        // 克制元素按正常伤害与百分比最大血量取高值，非元素攻击固定 75% 减伤（受 25% 伤害）
        boolean reaction = (el != null) || source.is(DamageTypeTags.WITCH_RESISTANT_TO);
        float maxHp = Math.max(1.0F, this.getMaxHealth());
        float delta;
        if (el == HypostasisElement.PYRO || el == HypostasisElement.CRYO || el == HypostasisElement.DENDRO) {
            delta = Math.max(amount, maxHp * 0.45F);
        } else if (reaction) {
            delta = Math.max(amount, maxHp * 0.34F);
        } else {
            delta = amount * 0.25F;
        }
        consumeEnergy(delta, reaction);
        this.hurtTime = 10;
        return true;
    }

    private void consumeEnergy(float delta, boolean reaction) {
        float left = Math.max(0.0F, this.getHealth() - delta);
        this.setHealth(Math.max(0.01F, left));
        this.playSound(reaction ? SoundEvents.AMETHYST_CLUSTER_BREAK : SoundEvents.AMETHYST_BLOCK_CHIME, 1.1F, 1.3F);
        if (left <= 0.01F) {
            shatter();
        }
    }

    private void shatter() {
        if (!this.isAlive()) {
            return;
        }
        HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.ELECTRO, this.position().add(0.0D, 0.9D, 0.0D), 1.4F);
        ElectroHypostasisEntity owner = resolveOwner();
        if (owner != null) {
            owner.onPrismDestroyed(this.getUUID());
        }
        this.discard();
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag compound) {
        super.addAdditionalSaveData(compound);
        compound.putInt("MaxLifeTicks", this.maxLifeTicks);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag compound) {
        super.readAdditionalSaveData(compound);
        if (compound.contains("MaxLifeTicks")) {
            this.maxLifeTicks = compound.getInt("MaxLifeTicks");
        }
        // 兼容旧存档中的能量字段，映射到真实实体血量
        if (compound.contains("Energy")) {
            this.setHealth(Mth.clamp(compound.getFloat("Energy"), 0.01F, this.getMaxHealth()));
        }
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "main", 0, s -> s.setAndContinue(ANIM_IDLE)));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.animCache;
    }
}
