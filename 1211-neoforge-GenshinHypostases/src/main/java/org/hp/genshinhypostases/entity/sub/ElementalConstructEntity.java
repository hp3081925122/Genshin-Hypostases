package org.hp.genshinhypostases.entity.sub;

import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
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
import org.hp.genshinhypostases.ModRegistry;
import org.hp.genshinhypostases.entity.AbstractHypostasisEntity;
import org.hp.genshinhypostases.entity.boss.AnemoHypostasisEntity;
import org.hp.genshinhypostases.entity.boss.PyroHypostasisEntity;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

// 双环元素晶核构造体（共用 elemental_orb.geo.json + 三套独立贴图）：
// 0 = 无相之风「风晶球」（借上升风场触碰收集）；
// 1 = 无相之火「炽焰火种」（用水瓶/水桶/雪球/冰熄灭）；
// 2 = 无相之岩「共振护盾晶石」（击碎即在原地展开 7 秒金色岩护盾穹顶罩躲避全屏共振爆破）。
public final class ElementalConstructEntity extends PathfinderMob implements GeoEntity {
    public static final int TYPE_ANEMO_WIND_ORB = 0;
    public static final int TYPE_PYRO_TINDER = 1;
    public static final int TYPE_GEO_SHIELD_CRYSTAL = 2;

    private static final RawAnimation ANIM_IDLE = RawAnimation.begin().thenLoop("animation.elemental_orb.idle");

    private static final EntityDataAccessor<Integer> CONSTRUCT_TYPE =
            SynchedEntityData.defineId(ElementalConstructEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> OWNER_ID =
            SynchedEntityData.defineId(ElementalConstructEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> INFUSED_ELEMENT_ORD =
            SynchedEntityData.defineId(ElementalConstructEntity.class, EntityDataSerializers.INT);

    private final AnimatableInstanceCache animCache = GeckoLibUtil.createInstanceCache(this);
    private int maxLife = 300;

    public ElementalConstructEntity(EntityType<? extends ElementalConstructEntity> type, Level level) {
        super(type, level);
        this.setNoGravity(true);
        this.xpReward = 0;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0D)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0D);
    }

    public static ElementalConstructEntity spawnAnemoWindOrb(Level level, AbstractHypostasisEntity owner, Vec3 pos, int lifeTicks) {
        return spawnAnemoWindOrb(level, owner, pos, lifeTicks, HypostasisElement.ANEMO);
    }

    public static ElementalConstructEntity spawnAnemoWindOrb(Level level, AbstractHypostasisEntity owner, Vec3 pos,
                                                             int lifeTicks, HypostasisElement infusedElement) {
        ElementalConstructEntity e = new ElementalConstructEntity(ModRegistry.ELEMENTAL_CONSTRUCT.get(), level);
        e.moveTo(pos.x, pos.y, pos.z, 0.0F, 0.0F);
        e.entityData.set(CONSTRUCT_TYPE, TYPE_ANEMO_WIND_ORB);
        e.entityData.set(OWNER_ID, owner.getId());
        e.entityData.set(INFUSED_ELEMENT_ORD, infusedElement.ordinal());
        e.maxLife = lifeTicks;
        e.applyExactMaxHealth(1.0F);
        if (infusedElement != HypostasisElement.ANEMO) {
            e.setCustomName(Component.translatable("entity.genshin_hypostases.anemo_wind_orb.infused",
                    Component.translatable("element.genshin_hypostases." + infusedElement.id))
                    .withStyle(infusedElement.chatColor));
            e.setCustomNameVisible(false);
        }
        level.addFreshEntity(e);
        return e;
    }

    public static ElementalConstructEntity spawnPyroTinder(Level level, PyroHypostasisEntity owner, Vec3 pos, int lifeTicks) {
        ElementalConstructEntity e = new ElementalConstructEntity(ModRegistry.ELEMENTAL_CONSTRUCT.get(), level);
        e.moveTo(pos.x, pos.y, pos.z, 0.0F, 0.0F);
        e.entityData.set(CONSTRUCT_TYPE, TYPE_PYRO_TINDER);
        e.entityData.set(OWNER_ID, owner.getId());
        e.maxLife = lifeTicks;
        // 炽焰火种血量与无相之火最大生命值挂钩（默认约 13 血），水元素 1 次即刻秒灭
        float scaledHp = Math.max(10.0F, owner.getMaxHealth() * 0.025F);
        e.applyExactMaxHealth(scaledHp);
        e.setCustomName(Component.translatable("entity.genshin_hypostases.pyro_tinder").withStyle(HypostasisElement.PYRO.chatColor));
        e.setCustomNameVisible(false);
        level.addFreshEntity(e);
        return e;
    }

    public static ElementalConstructEntity spawnGeoShieldCrystal(Level level, AbstractHypostasisEntity owner, Vec3 pos, int lifeTicks) {
        ElementalConstructEntity e = new ElementalConstructEntity(ModRegistry.ELEMENTAL_CONSTRUCT.get(), level);
        e.moveTo(pos.x, pos.y, pos.z, 0.0F, 0.0F);
        e.entityData.set(CONSTRUCT_TYPE, TYPE_GEO_SHIELD_CRYSTAL);
        e.entityData.set(OWNER_ID, owner.getId());
        e.maxLife = lifeTicks;
        e.applyExactMaxHealth(1.0F);
        e.setCustomName(Component.translatable("entity.genshin_hypostases.geo_shield_crystal").withStyle(HypostasisElement.GEO.chatColor));
        e.setCustomNameVisible(false);
        level.addFreshEntity(e);
        return e;
    }

    private void applyExactMaxHealth(float maxHp) {
        AttributeInstance attr = this.getAttribute(Attributes.MAX_HEALTH);
        if (attr != null) {
            attr.setBaseValue(maxHp);
        }
        this.setHealth(maxHp);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(CONSTRUCT_TYPE, TYPE_ANEMO_WIND_ORB);
        builder.define(OWNER_ID, -1);
        builder.define(INFUSED_ELEMENT_ORD, HypostasisElement.ANEMO.ordinal());
    }

    public int getConstructType() {
        return this.entityData.get(CONSTRUCT_TYPE);
    }

    public int getOwnerId() {
        return this.entityData.get(OWNER_ID);
    }

    public HypostasisElement getInfusedElement() {
        return HypostasisElement.byOrdinal(this.entityData.get(INFUSED_ELEMENT_ORD));
    }

    @Override
    public void tick() {
        super.tick();
        this.setDeltaMovement(Vec3.ZERO);
        if (this.level().isClientSide) {
            return;
        }
        Entity owner = this.level().getEntity(getOwnerId());
        if (this.tickCount > this.maxLife || owner == null || !owner.isAlive()) {
            this.discard();
            return;
        }

        // 风晶球：玩家腾空靠近触碰即刻收集，反馈对应元素微粒爆发与短时疾风加速增益
        if (getConstructType() == TYPE_ANEMO_WIND_ORB) {
            List<Player> touching = this.level().getEntitiesOfClass(Player.class, this.getBoundingBox().inflate(0.95D),
                    p -> p.isAlive() && !p.isSpectator());
            if (!touching.isEmpty()) {
                Player collector = touching.getFirst();
                collector.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 100, 0, true, false));
                this.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.2F, 1.5F);
                HypostasisFxEntity.spawnBurst(this.level(), getInfusedElement(), this.position(), 0.95F);
                if (owner instanceof AnemoHypostasisEntity anemo) {
                    anemo.onWindOrbCollectedByPlayer(this.getUUID());
                }
                this.discard();
            }
        } else if (getConstructType() == TYPE_PYRO_TINDER && this.isInWaterRainOrBubble() && this.tickCount % 5 == 0) {
            float rem = Math.max(0.0F, this.getHealth() - this.getMaxHealth() * 0.35F);
            this.setHealth(Math.max(0.01F, rem));
            if (rem <= 0.01F) {
                extinguishTinder();
            }
        }
    }

    @Override
    public boolean isSensitiveToWater() {
        return getConstructType() == TYPE_PYRO_TINDER;
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        return (getConstructType() == TYPE_PYRO_TINDER && source.is(DamageTypeTags.IS_DROWNING))
                || super.isInvulnerableTo(source);
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (getConstructType() == TYPE_PYRO_TINDER) {
            ItemStack s = player.getItemInHand(hand);
            if (s.is(Items.WATER_BUCKET) || s.is(Items.POTION) || s.is(Items.WET_SPONGE)
                    || s.is(Items.SNOWBALL) || s.is(Items.ICE) || s.is(Items.PACKED_ICE) || s.is(Items.BLUE_ICE)
                    || s.is(ModRegistry.DEW_OF_REPUDIATION.get())) {
                if (!this.level().isClientSide) {
                    extinguishTinder();
                }
                return InteractionResult.sidedSuccess(this.level().isClientSide);
            }
        }
        return super.mobInteract(player, hand);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (this.level().isClientSide) {
            return true;
        }
        int cType = getConstructType();
        if (cType == TYPE_ANEMO_WIND_ORB) {
            // 远程弓箭或共鸣弹射击风晶球也可将其击散收集
            Entity owner = this.level().getEntity(getOwnerId());
            if (source.getEntity() instanceof Player collector) {
                collector.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 100, 0, true, false));
            }
            if (owner instanceof AnemoHypostasisEntity anemo) {
                anemo.onWindOrbCollectedByPlayer(this.getUUID());
            }
            HypostasisFxEntity.spawnBurst(this.level(), getInfusedElement(), this.position(), 0.95F);
            this.discard();
            return true;
        }

        if (cType == TYPE_GEO_SHIELD_CRYSTAL) {
            // 击碎共振护盾晶石，立即在地面展开持续 7 秒的金色岩元素护盾穹顶罩！
            this.playSound(SoundEvents.BEACON_ACTIVATE, 1.2F, 1.35F);
            HypostasisFxEntity.spawnGeoShieldDome(this.level(), this.position().subtract(0.0D, 0.4D, 0.0D), 140);
            this.discard();
            return true;
        }

        if (cType == TYPE_PYRO_TINDER) {
            if (this.isInvulnerableTo(source)) {
                return false;
            }
            HypostasisElement el = AbstractHypostasisEntity.detectIncomingElement(this.level(), source);
            if (el == HypostasisElement.PYRO) {
                return false;
            }
            // 水元素一击秒灭；其余克制元素取正常伤害与百分比最大血量高值；非克制固定 75% 减伤（受 25% 伤害）
            float maxHp = Math.max(1.0F, this.getMaxHealth());
            float hpCost;
            if (el == HypostasisElement.HYDRO) {
                extinguishTinder();
                return true;
            } else if (el == HypostasisElement.ELECTRO) {
                hpCost = Math.max(amount, maxHp * 0.55F);
            } else if (el == HypostasisElement.CRYO || el == HypostasisElement.ANEMO || el == HypostasisElement.GEO) {
                hpCost = Math.max(amount, maxHp * 0.36F);
            } else {
                hpCost = amount * 0.25F;
            }
            float rem = Math.max(0.0F, this.getHealth() - hpCost);
            this.setHealth(Math.max(0.01F, rem));
            this.hurtTime = 8;
            if (this.isAlive() && rem <= 0.01F) {
                extinguishTinder();
            }
            return true;
        }
        return false;
    }

    private void extinguishTinder() {
        if (!this.isAlive()) {
            return;
        }
        this.playSound(SoundEvents.FIRE_EXTINGUISH, 1.2F, 1.1F);
        HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.HYDRO, this.position(), 1.1F);
        Entity owner = this.level().getEntity(getOwnerId());
        if (owner instanceof PyroHypostasisEntity pyro) {
            pyro.onTinderExtinguished(this.getUUID());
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
        compound.putInt("ConstructType", getConstructType());
        compound.putInt("InfusedElement", this.entityData.get(INFUSED_ELEMENT_ORD));
    }

    @Override
    public void readAdditionalSaveData(CompoundTag compound) {
        super.readAdditionalSaveData(compound);
        this.entityData.set(CONSTRUCT_TYPE, compound.getInt("ConstructType"));
        if (compound.contains("InfusedElement")) {
            this.entityData.set(INFUSED_ELEMENT_ORD, compound.getInt("InfusedElement"));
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
