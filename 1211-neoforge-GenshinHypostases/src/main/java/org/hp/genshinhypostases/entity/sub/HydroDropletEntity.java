package org.hp.genshinhypostases.entity.sub;

import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.hp.genshinhypostases.GenshinHypostasesConfig;
import org.hp.genshinhypostases.HypostasisElement;
import org.hp.genshinhypostases.entity.AbstractHypostasisEntity;
import org.hp.genshinhypostases.entity.boss.HydroHypostasisEntity;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

// 无相之水 BWIKI 核心机制「明暗双生水滴 / 复苏水滴」：
// - ROLE_HEALER (0, 浅天蓝贴图)：定期向无相之水吐出治疗水球（玩家可上前撞球拦截给自己回 50% 血！）；
// - ROLE_BLASTER (1, 深海蓝贴图)：追踪逼近玩家并在贴身时自爆；
// - ROLE_REVIVAL (2, 深海蓝贴图)：濒死阶段从外圈缓慢爬向中心水核，抵达即触发回血复苏，可用元素反应或武器拦截击碎。
public final class HydroDropletEntity extends PathfinderMob implements GeoEntity {
    public static final int ROLE_HEALER = 0;
    public static final int ROLE_BLASTER = 1;
    public static final int ROLE_REVIVAL = 2;

    private static final RawAnimation ANIM_IDLE = RawAnimation.begin().thenLoop("animation.hydro_droplet.idle");

    private static final EntityDataAccessor<Integer> OWNER_ID =
            SynchedEntityData.defineId(HydroDropletEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> ROLE =
            SynchedEntityData.defineId(HydroDropletEntity.class, EntityDataSerializers.INT);

    private final AnimatableInstanceCache animCache = GeckoLibUtil.createInstanceCache(this);

    public HydroDropletEntity(EntityType<? extends HydroDropletEntity> type, Level level) {
        super(type, level);
        this.xpReward = 0;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 32.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.28D)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.65D);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(OWNER_ID, -1);
        builder.define(ROLE, ROLE_HEALER);
    }

    public void setup(HydroHypostasisEntity owner, int role) {
        this.entityData.set(OWNER_ID, owner.getId());
        this.entityData.set(ROLE, role);
        String key = role == ROLE_HEALER
                ? "entity.genshin_hypostases.hydro_droplet.healer"
                : (role == ROLE_REVIVAL ? "entity.genshin_hypostases.hydro_droplet.revival" : "entity.genshin_hypostases.hydro_droplet.blaster");
        this.setCustomName(Component.translatable(key).withStyle(HypostasisElement.HYDRO.chatColor));
        this.setCustomNameVisible(true);
    }

    public int getRole() {
        return this.entityData.get(ROLE);
    }

    public boolean isLightBlueTexture() {
        return getRole() == ROLE_HEALER;
    }

    @Nullable
    public HydroHypostasisEntity resolveOwner() {
        Entity e = this.level().getEntity(this.entityData.get(OWNER_ID));
        return e instanceof HydroHypostasisEntity h ? h : null;
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide) {
            return;
        }
        HydroHypostasisEntity owner = resolveOwner();
        if (owner == null || !owner.isAlive() || this.tickCount > 450) {
            this.discard();
            return;
        }

        int role = getRole();
        if (role == ROLE_HEALER) {
            if (owner.isInRevivalPhase()) {
                this.discard();
                return;
            }
            if (this.tickCount % 75 == 35) {
                this.playSound(SoundEvents.BUBBLE_COLUMN_UPWARDS_AMBIENT, 1.1F, 1.25F);
                HypostasisFxEntity.spawnHydroHealOrb(this.level(), owner, this.position().add(0.0D, 0.65D, 0.0D));
            }
        } else if (role == ROLE_BLASTER) {
            if (owner.isInRevivalPhase()) {
                this.discard();
                return;
            }
            LivingEntity t = owner.getTarget();
            if (t != null && t.isAlive()) {
                Vec3 dir = t.position().subtract(this.position());
                if (dir.lengthSqr() <= 2.6D * 2.6D) {
                    this.playSound(SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 1.3F, 1.0F);
                    HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.HYDRO, this.position().add(0.0D, 0.5D, 0.0D), 1.65F);
                    owner.dealAreaSkillDamage(this.position(), 3.4D, GenshinHypostasesConfig.HEAVY_SKILL_MULTIPLIER.get(), 0.45D);
                    this.discard();
                } else {
                    Vec3 step = new Vec3(dir.x, 0.0D, dir.z).normalize().scale(0.21D);
                    this.setDeltaMovement(step.x, this.getDeltaMovement().y, step.z);
                }
            }
        } else if (role == ROLE_REVIVAL) {
            if (!owner.isInRevivalPhase()) {
                this.discard();
                return;
            }
            // 复苏水滴缓慢向中央核心爬行汇聚，若被冰冻则停滞不前！
            if (this.getTicksFrozen() > 20) {
                this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
                return;
            }
            Vec3 toBoss = owner.position().subtract(this.position());
            if (toBoss.horizontalDistanceSqr() <= 1.65D * 1.65D) {
                owner.onRevivalDropletMerged();
                this.discard();
                return;
            }
            Vec3 crawl = new Vec3(toBoss.x, 0.0D, toBoss.z).normalize().scale(0.072D);
            this.setDeltaMovement(crawl.x, this.getDeltaMovement().y, crawl.z);
        }
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (source.is(DamageTypeTags.IS_DROWNING)) {
            return false;
        }
        HypostasisElement el = AbstractHypostasisEntity.detectIncomingElement(this.level(), source);
        if (el == HypostasisElement.HYDRO) {
            return false;
        }
        float actual = amount;
        // 冰（冻结停滞）、草（绽放）、火（蒸发）、雷（感电）对水滴有双倍克制效率！
        if (el == HypostasisElement.CRYO) {
            this.setTicksFrozen(140);
            actual = Math.max(12.0F, amount * 2.2F);
        } else if (el == HypostasisElement.DENDRO || el == HypostasisElement.PYRO || el == HypostasisElement.ELECTRO) {
            actual = Math.max(14.0F, amount * 2.5F);
        }
        boolean res = super.hurt(source, actual);
        if (!this.level().isClientSide && !this.isAlive() && getRole() == ROLE_REVIVAL) {
            HydroHypostasisEntity owner = resolveOwner();
            if (owner != null) {
                owner.onRevivalDropletDestroyed(this.getUUID());
            }
        }
        return res;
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
