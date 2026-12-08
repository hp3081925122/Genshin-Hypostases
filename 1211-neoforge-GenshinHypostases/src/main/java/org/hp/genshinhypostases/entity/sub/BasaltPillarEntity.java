package org.hp.genshinhypostases.entity.sub;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.PickaxeItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.hp.genshinhypostases.HypostasisElement;
import org.hp.genshinhypostases.entity.AbstractHypostasisEntity;
import org.hp.genshinhypostases.entity.boss.GeoHypostasisEntity;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

// 无相之岩 BWIKI 核心机制「玄岩柱 / 复苏岩柱」：
// 1. 无相之岩可栖息于柱顶（高 2.75 格），玩家用镐子、斧头、重锤、爆炸或岩元素可高效拆柱；
// 2. 拆毁无相之岩当前栖息的玄岩柱将使其跌落并陷入长时间瘫痪核心暴露；
// 3. 其他存活玄岩柱可作为物理掩体挡住无相之岩的晶石机枪弹幕。
public final class BasaltPillarEntity extends PathfinderMob implements GeoEntity {
    private static final RawAnimation ANIM_EMERGE = RawAnimation.begin()
            .thenPlay("animation.geo_basalt_pillar.emerge")
            .thenLoop("animation.geo_basalt_pillar.idle");
    private static final RawAnimation ANIM_RESONATING = RawAnimation.begin()
            .thenLoop("animation.geo_basalt_pillar.resonance");

    private static final EntityDataAccessor<Integer> OWNER_ID =
            SynchedEntityData.defineId(BasaltPillarEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> REVIVAL_PILLAR =
            SynchedEntityData.defineId(BasaltPillarEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> RESONATING =
            SynchedEntityData.defineId(BasaltPillarEntity.class, EntityDataSerializers.BOOLEAN);

    private final AnimatableInstanceCache animCache = GeckoLibUtil.createInstanceCache(this);
    @Nullable
    private LivingEntity lastBreaker = null;

    public BasaltPillarEntity(EntityType<? extends BasaltPillarEntity> type, Level level) {
        super(type, level);
        this.xpReward = 0;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 72.0D)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.0D);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(OWNER_ID, -1);
        builder.define(REVIVAL_PILLAR, false);
        builder.define(RESONATING, false);
    }

    public void bindOwner(GeoHypostasisEntity owner, boolean isRevivalPillar, float maxDur) {
        this.entityData.set(OWNER_ID, owner.getId());
        this.entityData.set(REVIVAL_PILLAR, isRevivalPillar);
        float hp = Math.max(1.0F, maxDur);
        AttributeInstance maxHpAttr = this.getAttribute(Attributes.MAX_HEALTH);
        if (maxHpAttr != null) {
            maxHpAttr.setBaseValue(hp);
        }
        this.setHealth(hp);
        // 使用真实实体血量反映耐久，不再用头顶名称拼接百分比
        if (isRevivalPillar) {
            this.setCustomName(Component.translatable("entity.genshin_hypostases.revival_basalt_pillar")
                    .withStyle(HypostasisElement.GEO.chatColor));
        } else {
            this.setCustomName(null);
        }
        this.setCustomNameVisible(false);
    }

    public boolean isRevivalPillar() {
        return this.entityData.get(REVIVAL_PILLAR);
    }

    public void setResonating(boolean resonating) {
        this.entityData.set(RESONATING, resonating);
    }

    @Nullable
    public GeoHypostasisEntity resolveOwner() {
        Entity e = this.level().getEntity(this.entityData.get(OWNER_ID));
        return e instanceof GeoHypostasisEntity g ? g : null;
    }

    @Override
    public void tick() {
        super.tick();
        this.setDeltaMovement(Vec3.ZERO);
        if (!this.level().isClientSide) {
            GeoHypostasisEntity owner = resolveOwner();
            if (owner == null || !owner.isAlive() || (isRevivalPillar() && !owner.isInRevivalPhase())) {
                this.discard();
            }
        }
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
            collapsePillar();
            return true;
        }

        // 镐子、斧头、重锤、爆炸、下落暴击或岩元素享受高额破岩倍率（还原 BWIKI 大剑/岩/爆炸拆柱机制）
        boolean heavyBreaker = source.is(DamageTypeTags.IS_EXPLOSION)
                || AbstractHypostasisEntity.detectIncomingElement(this.level(), source) == HypostasisElement.GEO;
        if (!heavyBreaker && source.getEntity() instanceof LivingEntity attacker) {
            ItemStack held = attacker.getMainHandItem();
            if (held.getItem() instanceof PickaxeItem || held.getItem() instanceof AxeItem || held.is(Items.MACE)
                    || attacker.fallDistance > 0.25F) {
                heavyBreaker = true;
            }
        }

        float durCost = heavyBreaker ? Math.max(12.5F, amount * 2.2F) : Math.max(1.0F, amount * 0.28F);
        if (source.getEntity() instanceof LivingEntity attacker) {
            this.lastBreaker = attacker;
        }
        if (!heavyBreaker && source.getEntity() instanceof ServerPlayer sp) {
            sp.displayClientMessage(Component.translatable("message.genshin_hypostases.geo_pillar_hint")
                    .withStyle(HypostasisElement.GEO.chatColor), true);
        }

        float rem = Math.max(0.0F, this.getHealth() - durCost);
        this.setHealth(Math.max(0.01F, rem));
        this.playSound(heavyBreaker ? SoundEvents.DEEPSLATE_BREAK : SoundEvents.STONE_HIT, 1.15F, heavyBreaker ? 0.85F : 1.2F);
        this.hurtTime = 8;

        if (rem <= 0.01F) {
            collapsePillar();
        }
        return true;
    }

    // 还原 Wiki：无相之岩的岩弹齐射命中玄岩柱时会对其造成轻微钝击削韧，引导柱体挡弹也可消耗耐久。
    public void applyPelletChipDamage(float chip) {
        if (this.level().isClientSide || !this.isAlive() || chip <= 0.0F) {
            return;
        }
        float rem = Math.max(0.0F, this.getHealth() - chip);
        this.setHealth(Math.max(0.01F, rem));
        this.hurtTime = 4;
        if (rem <= 0.01F) {
            collapsePillar();
        }
    }

    private void collapsePillar() {
        if (!this.isAlive()) {
            return;
        }
        this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 0.9F, 0.9F);
        HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.GEO, this.position().add(0.0D, 1.3D, 0.0D), 1.6F);
        if (this.lastBreaker != null && this.lastBreaker.isAlive()) {
            // 拆毁岩柱后产出岩晶护盾反馈（短时伤害吸收），对应原版拆柱产岩球与结晶增益
            this.lastBreaker.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 160, 0, true, false));
        }
        GeoHypostasisEntity owner = resolveOwner();
        if (owner != null) {
            owner.onBasaltPillarCollapsed(this);
        }
        this.discard();
    }

    @Override
    public boolean canBeCollidedWith() {
        return true;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag compound) {
        super.addAdditionalSaveData(compound);
        compound.putBoolean("RevivalPillar", isRevivalPillar());
        compound.putBoolean("Resonating", this.entityData.get(RESONATING));
    }

    @Override
    public void readAdditionalSaveData(CompoundTag compound) {
        super.readAdditionalSaveData(compound);
        if (compound.contains("RevivalPillar")) {
            this.entityData.set(REVIVAL_PILLAR, compound.getBoolean("RevivalPillar"));
        }
        if (compound.contains("Resonating")) {
            this.entityData.set(RESONATING, compound.getBoolean("Resonating"));
        }
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "main", 2, state ->
                state.setAndContinue(this.entityData.get(RESONATING) ? ANIM_RESONATING : ANIM_EMERGE)));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.animCache;
    }
}
