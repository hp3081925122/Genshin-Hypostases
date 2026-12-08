package org.hp.genshinhypostases.entity.sub;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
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
import org.hp.genshinhypostases.ModRegistry;
import org.hp.genshinhypostases.entity.AbstractHypostasisEntity;
import org.hp.genshinhypostases.entity.boss.HydroHypostasisEntity;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

// 无相之水核心机制「双生水滴与复苏水滴」：
// - ROLE_HEALER (0, 浅天蓝, 1 GU 水盾)：定期向 Boss 吐治愈水球（Boss 吃到回 10% HP，玩家中途拦截回自身 50% HP）；
// - ROLE_BLASTER (1, 深海蓝, 2 GU 水盾)：追踪玩家，被元素反应击破或贴身时自爆；若炸到 Boss 本体，会强制震出 Boss 核心进入暴露易伤！
// - ROLE_REVIVAL (2, 深海蓝, 2 GU 水盾)：复苏阶段从外圈滑行靠拢，可被击退/障碍阻挡，草元素与冰元素破盾最快，抵达回 ~16.7% HP。
public final class HydroDropletEntity extends PathfinderMob implements GeoEntity {
    public static final int ROLE_HEALER = 0;
    public static final int ROLE_BLASTER = 1;
    public static final int ROLE_REVIVAL = 2;

    private static final RawAnimation ANIM_IDLE = RawAnimation.begin().thenLoop("animation.hydro_droplet.idle");
    private static final RawAnimation ANIM_HOP = RawAnimation.begin().thenLoop("animation.hydro_droplet.hop");

    private static final EntityDataAccessor<Integer> OWNER_ID =
            SynchedEntityData.defineId(HydroDropletEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> ROLE =
            SynchedEntityData.defineId(HydroDropletEntity.class, EntityDataSerializers.INT);

    private final AnimatableInstanceCache animCache = GeckoLibUtil.createInstanceCache(this);
    private boolean exploded = false;

    public HydroDropletEntity(EntityType<? extends HydroDropletEntity> type, Level level) {
        super(type, level);
        this.xpReward = 0;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 18.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.26D)
                // 较低击退抗性：允许玩家用重击或技能击退复苏水滴延缓其靠近核心
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.15D);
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
        // 水滴血量按无相之水最大生命值缩放，治愈水滴略低于爆裂/复苏水滴
        double maxHp = (role == ROLE_HEALER)
                ? Math.max(8.0D, owner.getMaxHealth() * 0.020D)
                : Math.max(12.0D, owner.getMaxHealth() * 0.032D);
        AttributeInstance maxHpAttr = this.getAttribute(Attributes.MAX_HEALTH);
        if (maxHpAttr != null) {
            maxHpAttr.setBaseValue(maxHp);
        }
        this.setHealth((float) maxHp);
        String key = role == ROLE_HEALER
                ? "entity.genshin_hypostases.hydro_droplet.healer"
                : (role == ROLE_REVIVAL ? "entity.genshin_hypostases.hydro_droplet.revival" : "entity.genshin_hypostases.hydro_droplet.blaster");
        this.setCustomName(Component.translatable(key).withStyle(HypostasisElement.HYDRO.chatColor));
        this.setCustomNameVisible(false);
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
        if (owner == null || !owner.isAlive() || this.tickCount > 460) {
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
            if (this.getTicksFrozen() > 20) {
                this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
                return;
            }
            LivingEntity t = owner.getTarget();
            if (t != null && t.isAlive()) {
                Vec3 dir = t.position().subtract(this.position());
                if (dir.lengthSqr() <= 2.65D * 2.65D) {
                    detonateBlaster(owner);
                } else {
                    Vec3 step = new Vec3(dir.x, 0.0D, dir.z).normalize().scale(0.20D);
                    this.setDeltaMovement(step.x, this.getDeltaMovement().y, step.z);
                }
            }
        } else if (role == ROLE_REVIVAL) {
            if (!owner.isInRevivalPhase()) {
                this.discard();
                return;
            }
            // 复苏水滴被冰冻时完全停滞，也遵循物理碰撞与击退位移
            if (this.getTicksFrozen() > 20) {
                this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
                return;
            }
            Vec3 toBoss = owner.position().subtract(this.position());
            if (toBoss.horizontalDistanceSqr() <= 1.75D * 1.75D) {
                owner.onRevivalDropletMerged();
                this.discard();
                return;
            }
            if (this.hurtTime <= 2) {
                Vec3 crawl = new Vec3(toBoss.x, 0.0D, toBoss.z).normalize().scale(0.068D);
                this.setDeltaMovement(crawl.x, this.getDeltaMovement().y, crawl.z);
            }
        }
    }

    private void detonateBlaster(HydroHypostasisEntity owner) {
        if (this.exploded) {
            return;
        }
        this.exploded = true;
        this.playSound(SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 1.35F, 0.92F);
        this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 0.95F, 1.18F);
        HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.HYDRO, this.position().add(0.0D, 0.6D, 0.0D), 1.85F);
        // 100% 水滴 ATK 范围水伤（约等于 Boss 攻击力 × 0.45 × 缩放）
        double mul = 0.45D * GenshinHypostasesConfig.HYDRO_WIKI_DAMAGE_SCALE.get();
        owner.dealAreaSkillDamage(this.position(), 3.6D, mul, 0.42D);
        // 原神专属互动：若深蓝爆裂水滴在无相之水本体旁炸裂，会强制震出 Boss 核心进入暴露易伤！
        if (this.distanceToSqr(owner) <= 4.35D * 4.35D) {
            owner.onBlasterDropletHitBoss();
        }
        this.discard();
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        ItemStack s = player.getItemInHand(hand);
        boolean isDendro = s.is(Items.BONE_MEAL) || s.is(Items.MOSS_BLOCK) || s.is(Items.VINE)
                || s.is(Items.OAK_SAPLING) || s.is(ModRegistry.QUELLED_CREEPER.get());
        boolean isCryo = s.is(Items.ICE) || s.is(Items.PACKED_ICE) || s.is(Items.BLUE_ICE)
                || s.is(Items.SNOWBALL) || s.is(ModRegistry.CRYSTALLINE_BLOOM.get());
        boolean isPyro = s.is(Items.FLINT_AND_STEEL) || s.is(Items.FIRE_CHARGE)
                || s.is(ModRegistry.SMOLDERING_PEARL.get());
        if (isDendro || isCryo || isPyro) {
            if (!this.level().isClientSide) {
                if (s.is(Items.FLINT_AND_STEEL)) {
                    s.hurtAndBreak(1, player, LivingEntity.getSlotForHand(hand));
                } else if (!player.getAbilities().instabuild
                        && (s.is(Items.BONE_MEAL) || s.is(Items.SNOWBALL) || s.is(Items.FIRE_CHARGE))) {
                    s.shrink(1);
                }
                float maxHp = Math.max(1.0F, this.getMaxHealth());
                float dmg;
                if (isDendro) {
                    dmg = maxHp * 2.0F;
                } else if (isCryo) {
                    this.setTicksFrozen(140);
                    dmg = maxHp * 0.65F;
                } else {
                    dmg = maxHp * 0.52F;
                }
                applyResolvedDamage(player.damageSources().playerAttack(player), dmg);
                player.getCooldowns().addCooldown(s.getItem(), 8);
            }
            return InteractionResult.sidedSuccess(this.level().isClientSide);
        }
        return super.mobInteract(player, hand);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (this.isInvulnerableTo(source) || source.is(DamageTypeTags.IS_DROWNING)) {
            return false;
        }
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return super.hurt(source, amount);
        }
        HypostasisElement el = AbstractHypostasisEntity.detectIncomingElement(this.level(), source);
        if (el == HypostasisElement.HYDRO) {
            return false;
        }
        if (this.level().isClientSide) {
            return true;
        }

        // 克制元素取正常伤害与百分比最大血量高值；非对应攻击固定 75% 减伤（受 25% 伤害）并保留击退效果
        float maxHp = Math.max(1.0F, this.getMaxHealth());
        float dmg;
        if (el == HypostasisElement.DENDRO) {
            dmg = Math.max(amount, maxHp);
        } else if (el == HypostasisElement.CRYO) {
            this.setTicksFrozen(140);
            dmg = Math.max(amount, maxHp * 0.65F);
        } else if (el == HypostasisElement.PYRO || el == HypostasisElement.ELECTRO) {
            dmg = Math.max(amount, maxHp * 0.52F);
        } else if (el == HypostasisElement.ANEMO || el == HypostasisElement.GEO) {
            dmg = Math.max(amount, maxHp * 0.36F);
        } else {
            dmg = amount * 0.25F;
        }
        return applyResolvedDamage(source, dmg);
    }

    private boolean applyResolvedDamage(DamageSource source, float dmg) {
        if (dmg <= 0.0F) {
            return false;
        }
        boolean broken = (this.getHealth() - dmg) <= 0.01F;
        boolean res = super.hurt(source, broken ? this.getMaxHealth() * 2.0F : dmg);
        if (res && (broken || !this.isAlive())) {
            HydroHypostasisEntity owner = resolveOwner();
            if (getRole() == ROLE_BLASTER && owner != null) {
                detonateBlaster(owner);
            } else {
                HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.HYDRO, this.position().add(0.0D, 0.5D, 0.0D), 1.15F);
                if (getRole() == ROLE_REVIVAL && owner != null) {
                    owner.onRevivalDropletDestroyed(this.getUUID());
                }
                this.discard();
            }
        }
        return res;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag compound) {
        super.addAdditionalSaveData(compound);
        compound.putInt("Role", getRole());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag compound) {
        super.readAdditionalSaveData(compound);
        if (compound.contains("Role")) {
            this.entityData.set(ROLE, compound.getInt("Role"));
        }
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "main", 3,
                s -> s.setAndContinue(s.isMoving() ? ANIM_HOP : ANIM_IDLE)));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.animCache;
    }
}
