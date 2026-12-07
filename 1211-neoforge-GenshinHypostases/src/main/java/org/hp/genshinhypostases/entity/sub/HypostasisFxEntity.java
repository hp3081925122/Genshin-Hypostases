package org.hp.genshinhypostases.entity.sub;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.hp.genshinhypostases.GenshinHypostasesConfig;
import org.hp.genshinhypostases.HypostasisElement;
import org.hp.genshinhypostases.ModRegistry;
import org.hp.genshinhypostases.entity.AbstractHypostasisEntity;
import org.jetbrains.annotations.Nullable;

// 七元素多用途世界特效、弹体与场地交互实体：
// 覆盖晶石/风刃/火球/孢子弹体、预警天雷/落石/冰锥/阵雨、同心扩散浪潮、上升风场、移动龙卷、岩护盾罩、可拦截治疗水球、禁锢水泡与玩家共鸣弹。
public final class HypostasisFxEntity extends Entity {
    public static final int KIND_BURST = 0;
    public static final int KIND_HOMING_SHARD = 1;
    public static final int KIND_DELAYED_STRIKE = 2;
    public static final int KIND_EXPANDING_WAVE = 3;
    public static final int KIND_UPWARD_WIND_FIELD = 4;
    public static final int KIND_MOVING_TORNADO = 5;
    public static final int KIND_GEO_SHIELD_DOME = 6;
    public static final int KIND_HYDRO_HEAL_ORB = 7;
    public static final int KIND_HYDRO_TRAP_BUBBLE = 8;
    public static final int KIND_PLAYER_ELEMENT_BOLT = 9;

    public static final int STRIKE_WARN_TICKS = 18;
    public static final int STRIKE_TOTAL_TICKS = 28;
    public static final int WAVE_TOTAL_TICKS = 30;

    private static final EntityDataAccessor<Integer> KIND =
            SynchedEntityData.defineId(HypostasisFxEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> ELEMENT_ORD =
            SynchedEntityData.defineId(HypostasisFxEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> OWNER_ID =
            SynchedEntityData.defineId(HypostasisFxEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> TARGET_ID =
            SynchedEntityData.defineId(HypostasisFxEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> PARAM =
            SynchedEntityData.defineId(HypostasisFxEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> MAX_LIFE =
            SynchedEntityData.defineId(HypostasisFxEntity.class, EntityDataSerializers.INT);

    private final Set<Integer> hitTargets = new HashSet<>();
    private double dmgMultiplier = 1.0D;

    public HypostasisFxEntity(EntityType<? extends HypostasisFxEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(KIND, KIND_BURST);
        builder.define(ELEMENT_ORD, HypostasisElement.ELECTRO.ordinal());
        builder.define(OWNER_ID, -1);
        builder.define(TARGET_ID, -1);
        builder.define(PARAM, 1.0F);
        builder.define(MAX_LIFE, 20);
    }

    public int getKind() {
        return this.entityData.get(KIND);
    }

    public HypostasisElement getElement() {
        return HypostasisElement.byOrdinal(this.entityData.get(ELEMENT_ORD));
    }

    public float getParam() {
        return this.entityData.get(PARAM);
    }

    public int getMaxLife() {
        return this.entityData.get(MAX_LIFE);
    }

    public float getAge(float partialTick) {
        return this.tickCount + partialTick;
    }

    @Nullable
    public HypostasisElement getPlayerBoltElement() {
        return getKind() == KIND_PLAYER_ELEMENT_BOLT ? getElement() : null;
    }

    // ==================== 静态快捷生成工厂 ====================

    public static void spawnBurst(Level level, HypostasisElement el, Vec3 pos, float scale) {
        if (level.isClientSide) {
            return;
        }
        HypostasisFxEntity fx = new HypostasisFxEntity(ModRegistry.HYPOSTASIS_FX.get(), level);
        fx.setPos(pos.x, pos.y, pos.z);
        fx.entityData.set(KIND, KIND_BURST);
        fx.entityData.set(ELEMENT_ORD, el.ordinal());
        fx.entityData.set(PARAM, scale);
        fx.entityData.set(MAX_LIFE, 16);
        level.addFreshEntity(fx);
    }

    public static void spawnProjectile(Level level, AbstractHypostasisEntity owner, HypostasisElement el,
                                       Vec3 start, Vec3 velocity, @Nullable LivingEntity homingTarget, double multiplier) {
        if (level.isClientSide) {
            return;
        }
        HypostasisFxEntity fx = new HypostasisFxEntity(ModRegistry.HYPOSTASIS_FX.get(), level);
        fx.setPos(start.x, start.y, start.z);
        fx.setDeltaMovement(velocity);
        fx.entityData.set(KIND, KIND_HOMING_SHARD);
        fx.entityData.set(ELEMENT_ORD, el.ordinal());
        fx.entityData.set(OWNER_ID, owner.getId());
        fx.entityData.set(TARGET_ID, homingTarget != null ? homingTarget.getId() : -1);
        fx.entityData.set(MAX_LIFE, 55);
        fx.dmgMultiplier = multiplier;
        level.addFreshEntity(fx);
    }

    public static void spawnDelayedStrike(Level level, AbstractHypostasisEntity owner, HypostasisElement el,
                                          Vec3 groundPos, float radius, double multiplier) {
        if (level.isClientSide) {
            return;
        }
        HypostasisFxEntity fx = new HypostasisFxEntity(ModRegistry.HYPOSTASIS_FX.get(), level);
        fx.setPos(groundPos.x, groundPos.y, groundPos.z);
        fx.entityData.set(KIND, KIND_DELAYED_STRIKE);
        fx.entityData.set(ELEMENT_ORD, el.ordinal());
        fx.entityData.set(OWNER_ID, owner.getId());
        fx.entityData.set(PARAM, radius);
        fx.entityData.set(MAX_LIFE, STRIKE_TOTAL_TICKS);
        fx.dmgMultiplier = multiplier;
        level.addFreshEntity(fx);
    }

    public static void spawnExpandingWave(Level level, AbstractHypostasisEntity owner, HypostasisElement el,
                                          Vec3 centerGround, float maxRadius, double multiplier) {
        if (level.isClientSide) {
            return;
        }
        HypostasisFxEntity fx = new HypostasisFxEntity(ModRegistry.HYPOSTASIS_FX.get(), level);
        fx.setPos(centerGround.x, centerGround.y, centerGround.z);
        fx.entityData.set(KIND, KIND_EXPANDING_WAVE);
        fx.entityData.set(ELEMENT_ORD, el.ordinal());
        fx.entityData.set(OWNER_ID, owner.getId());
        fx.entityData.set(PARAM, maxRadius);
        fx.entityData.set(MAX_LIFE, WAVE_TOTAL_TICKS + 4);
        fx.dmgMultiplier = multiplier;
        level.addFreshEntity(fx);
    }

    public static void spawnUpwardWindField(Level level, Vec3 groundPos, int durationTicks) {
        if (level.isClientSide) {
            return;
        }
        HypostasisFxEntity fx = new HypostasisFxEntity(ModRegistry.HYPOSTASIS_FX.get(), level);
        fx.setPos(groundPos.x, groundPos.y, groundPos.z);
        fx.entityData.set(KIND, KIND_UPWARD_WIND_FIELD);
        fx.entityData.set(ELEMENT_ORD, HypostasisElement.ANEMO.ordinal());
        fx.entityData.set(PARAM, 2.2F);
        fx.entityData.set(MAX_LIFE, durationTicks);
        level.addFreshEntity(fx);
    }

    public static void spawnMovingTornado(Level level, AbstractHypostasisEntity owner, Vec3 startGround, Vec3 driftVel, int lifeTicks) {
        if (level.isClientSide) {
            return;
        }
        HypostasisFxEntity fx = new HypostasisFxEntity(ModRegistry.HYPOSTASIS_FX.get(), level);
        fx.setPos(startGround.x, startGround.y, startGround.z);
        fx.setDeltaMovement(driftVel);
        fx.entityData.set(KIND, KIND_MOVING_TORNADO);
        fx.entityData.set(ELEMENT_ORD, owner.getElement().ordinal());
        fx.entityData.set(OWNER_ID, owner.getId());
        fx.entityData.set(PARAM, 1.85F);
        fx.entityData.set(MAX_LIFE, lifeTicks);
        fx.dmgMultiplier = GenshinHypostasesConfig.LIGHT_SKILL_MULTIPLIER.get();
        level.addFreshEntity(fx);
    }

    public static void spawnGeoShieldDome(Level level, Vec3 groundPos, int durationTicks) {
        if (level.isClientSide) {
            return;
        }
        HypostasisFxEntity fx = new HypostasisFxEntity(ModRegistry.HYPOSTASIS_FX.get(), level);
        fx.setPos(groundPos.x, groundPos.y, groundPos.z);
        fx.entityData.set(KIND, KIND_GEO_SHIELD_DOME);
        fx.entityData.set(ELEMENT_ORD, HypostasisElement.GEO.ordinal());
        fx.entityData.set(PARAM, 2.85F);
        fx.entityData.set(MAX_LIFE, durationTicks);
        level.addFreshEntity(fx);
    }

    public static void spawnHydroHealOrb(Level level, AbstractHypostasisEntity bossTarget, Vec3 startPos) {
        if (level.isClientSide) {
            return;
        }
        HypostasisFxEntity fx = new HypostasisFxEntity(ModRegistry.HYPOSTASIS_FX.get(), level);
        fx.setPos(startPos.x, startPos.y, startPos.z);
        fx.entityData.set(KIND, KIND_HYDRO_HEAL_ORB);
        fx.entityData.set(ELEMENT_ORD, HypostasisElement.HYDRO.ordinal());
        fx.entityData.set(OWNER_ID, bossTarget.getId());
        fx.entityData.set(PARAM, 0.55F);
        fx.entityData.set(MAX_LIFE, 140);
        level.addFreshEntity(fx);
    }

    public static void spawnHydroTrapBubble(Level level, AbstractHypostasisEntity owner, Vec3 groundPos, int lifeTicks) {
        if (level.isClientSide) {
            return;
        }
        HypostasisFxEntity fx = new HypostasisFxEntity(ModRegistry.HYPOSTASIS_FX.get(), level);
        fx.setPos(groundPos.x, groundPos.y, groundPos.z);
        fx.entityData.set(KIND, KIND_HYDRO_TRAP_BUBBLE);
        fx.entityData.set(ELEMENT_ORD, HypostasisElement.HYDRO.ordinal());
        fx.entityData.set(OWNER_ID, owner.getId());
        fx.entityData.set(PARAM, 1.15F);
        fx.entityData.set(MAX_LIFE, lifeTicks);
        fx.dmgMultiplier = GenshinHypostasesConfig.LIGHT_SKILL_MULTIPLIER.get();
        level.addFreshEntity(fx);
    }

    public static void spawnPlayerElementalBolt(Level level, Player shooter, HypostasisElement el, Vec3 start, Vec3 vel) {
        if (level.isClientSide) {
            return;
        }
        HypostasisFxEntity fx = new HypostasisFxEntity(ModRegistry.HYPOSTASIS_FX.get(), level);
        fx.setPos(start.x, start.y, start.z);
        fx.setDeltaMovement(vel);
        fx.entityData.set(KIND, KIND_PLAYER_ELEMENT_BOLT);
        fx.entityData.set(ELEMENT_ORD, el.ordinal());
        fx.entityData.set(OWNER_ID, shooter.getId());
        fx.entityData.set(MAX_LIFE, 40);
        level.addFreshEntity(fx);
    }

    // 检查某个实体当前是否正处于无相之岩的「金色共振岩护盾穹顶罩」保护圈内！
    public static boolean isProtectedByGeoShieldDome(Level level, Entity entity) {
        AABB search = entity.getBoundingBox().inflate(4.0D);
        for (HypostasisFxEntity fx : level.getEntitiesOfClass(HypostasisFxEntity.class, search,
                e -> e.isAlive() && e.getKind() == KIND_GEO_SHIELD_DOME)) {
            if (entity.position().distanceToSqr(fx.position()) <= (fx.getParam() + 0.35D) * (fx.getParam() + 0.35D)) {
                return true;
            }
        }
        return false;
    }

    @Nullable
    private AbstractHypostasisEntity resolveBossOwner() {
        int id = this.entityData.get(OWNER_ID);
        if (id < 0) {
            return null;
        }
        Entity e = this.level().getEntity(id);
        return e instanceof AbstractHypostasisEntity boss ? boss : null;
    }

    @Override
    public void tick() {
        super.tick();
        switch (getKind()) {
            case KIND_HOMING_SHARD -> tickHomingShard();
            case KIND_DELAYED_STRIKE -> tickDelayedStrike();
            case KIND_EXPANDING_WAVE -> tickExpandingWave();
            case KIND_UPWARD_WIND_FIELD -> tickUpwardWindField();
            case KIND_MOVING_TORNADO -> tickMovingTornado();
            case KIND_HYDRO_HEAL_ORB -> tickHydroHealOrb();
            case KIND_HYDRO_TRAP_BUBBLE -> tickHydroTrapBubble();
            case KIND_PLAYER_ELEMENT_BOLT -> tickPlayerElementBolt();
            default -> {
            }
        }
        if (!this.level().isClientSide && this.tickCount >= getMaxLife()) {
            // 无相之风的移动龙卷消散时，在半空留下一枚风晶球（100% 还原 BWIKI！）
            if (getKind() == KIND_MOVING_TORNADO && getElement() == HypostasisElement.ANEMO) {
                AbstractHypostasisEntity owner = resolveBossOwner();
                if (owner != null && owner.isAlive() && !owner.isInRevivalPhase()) {
                    ElementalConstructEntity.spawnAnemoWindOrb(this.level(), owner, this.position().add(0.0D, 3.8D, 0.0D), 280);
                    spawnUpwardWindField(this.level(), this.position(), 260);
                }
            }
            this.discard();
        }
    }

    private void tickHomingShard() {
        Vec3 cur = this.position();
        Vec3 vel = this.getDeltaMovement();
        if (!this.level().isClientSide) {
            int tid = this.entityData.get(TARGET_ID);
            if (tid >= 0 && this.tickCount < 22) {
                Entity te = this.level().getEntity(tid);
                if (te instanceof LivingEntity target && target.isAlive()) {
                    Vec3 aim = target.getEyePosition().subtract(cur).normalize().scale(vel.length());
                    vel = vel.scale(0.91D).add(aim.scale(0.09D));
                    this.setDeltaMovement(vel);
                }
            }
            Vec3 next = cur.add(vel);
            // 玄岩柱可作为掩体物理阻挡无相之岩发射的晶石机枪弹幕！
            List<BasaltPillarEntity> blockingPillars = this.level().getEntitiesOfClass(BasaltPillarEntity.class,
                    this.getBoundingBox().expandTowards(vel).inflate(0.25D), Entity::isAlive);
            if (!blockingPillars.isEmpty()) {
                this.playSound(SoundEvents.STONE_HIT, 0.8F, 1.1F);
                spawnBurst(this.level(), getElement(), cur, 0.55F);
                this.discard();
                return;
            }
            HitResult hit = this.level().clip(new ClipContext(cur, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
            if (hit.getType() != HitResult.Type.MISS) {
                this.playSound(SoundEvents.AMETHYST_CLUSTER_BREAK, 0.75F, 1.3F);
                spawnBurst(this.level(), getElement(), hit.getLocation(), 0.65F);
                this.discard();
                return;
            }
            AbstractHypostasisEntity owner = resolveBossOwner();
            if (owner != null) {
                List<LivingEntity> victims = this.level().getEntitiesOfClass(LivingEntity.class,
                        this.getBoundingBox().expandTowards(vel).inflate(0.35D), owner::isValidCombatTarget);
                if (!victims.isEmpty()) {
                    LivingEntity v = victims.getFirst();
                    float dmg = owner.computeSkillDamage(this.dmgMultiplier);
                    if (v.hurt(this.damageSources().mobProjectile(this, owner), dmg)) {
                        owner.applyControlledKnockback(v, 0.24D, -vel.x, -vel.z);
                        if (getElement() == HypostasisElement.DENDRO) {
                            v.addEffect(new MobEffectInstance(MobEffects.POISON, 60, 0));
                        } else if (getElement() == HypostasisElement.CRYO) {
                            v.setTicksFrozen(Math.min(v.getTicksRequiredToFreeze() + 40, v.getTicksFrozen() + 55));
                        } else if (getElement() == HypostasisElement.PYRO) {
                            v.igniteForSeconds(3.0F);
                        }
                    }
                    spawnBurst(this.level(), getElement(), v.position().add(0.0D, v.getBbHeight() * 0.5D, 0.0D), 0.75F);
                    this.discard();
                    return;
                }
            }
        }
        this.setPos(cur.x + vel.x, cur.y + vel.y, cur.z + vel.z);
    }

    private void tickDelayedStrike() {
        if (!this.level().isClientSide && this.tickCount == STRIKE_WARN_TICKS) {
            AbstractHypostasisEntity owner = resolveBossOwner();
            double r = getParam();
            this.playSound(getElement() == HypostasisElement.HYDRO ? SoundEvents.PLAYER_SPLASH_HIGH_SPEED
                    : (getElement() == HypostasisElement.CRYO ? SoundEvents.GLASS_BREAK : SoundEvents.LIGHTNING_BOLT_IMPACT), 0.8F, 1.3F);
            if (owner != null) {
                float dmg = owner.computeSkillDamage(this.dmgMultiplier);
                AABB box = new AABB(getX() - r, getY() - 0.8D, getZ() - r, getX() + r, getY() + 3.4D, getZ() + r);
                for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, box, owner::isValidCombatTarget)) {
                    double dx = v.getX() - getX();
                    double dz = v.getZ() - getZ();
                    if (dx * dx + dz * dz <= r * r && !isProtectedByGeoShieldDome(this.level(), v)) {
                        if (v.hurt(this.damageSources().indirectMagic(this, owner), dmg)) {
                            owner.applyControlledKnockback(v, 0.28D, -dx, -dz);
                        }
                    }
                }
            }
        }
    }

    private void tickExpandingWave() {
        if (this.level().isClientSide || this.tickCount > WAVE_TOTAL_TICKS) {
            return;
        }
        AbstractHypostasisEntity owner = resolveBossOwner();
        if (owner == null) {
            return;
        }
        float p = Mth.clamp(this.tickCount / (float) WAVE_TOTAL_TICKS, 0.0F, 1.0F);
        double curR = Mth.lerp(p, 1.2D, getParam());
        double band = 0.80D;
        AABB search = new AABB(getX() - curR - band, getY() - 0.8D, getZ() - curR - band,
                getX() + curR + band, getY() + 1.15D, getZ() + curR + band);
        float dmg = owner.computeSkillDamage(this.dmgMultiplier);
        for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, search, owner::isValidCombatTarget)) {
            if (this.hitTargets.contains(v.getId()) || isProtectedByGeoShieldDome(this.level(), v)) {
                continue;
            }
            double dx = v.getX() - getX();
            double dz = v.getZ() - getZ();
            double dist = Math.sqrt(dx * dx + dz * dz);
            if (dist >= curR - band && dist <= curR + band && v.getY() <= getY() + 1.12D) {
                this.hitTargets.add(v.getId());
                if (v.hurt(this.damageSources().indirectMagic(this, owner), dmg)) {
                    owner.applyControlledKnockback(v, 0.36D, -dx, -dz);
                }
            }
        }
    }

    // 无相之风上升气流风场：走进风场的玩家会被柔和托举升空并附带缓降效果，轻松吃掉高空风晶球！
    private void tickUpwardWindField() {
        double r = getParam();
        AABB col = new AABB(getX() - r, getY() - 0.5D, getZ() - r, getX() + r, getY() + 7.5D, getZ() + r);
        for (Player player : this.level().getEntitiesOfClass(Player.class, col, Entity::isAlive)) {
            if (player.isSpectator()) {
                continue;
            }
            Vec3 dv = player.getDeltaMovement();
            if (player.getY() < getY() + 5.8D) {
                player.setDeltaMovement(dv.x, Math.max(dv.y, 0.42D), dv.z);
                player.hurtMarked = true;
            }
            if (!this.level().isClientSide) {
                player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 50, 0, true, false));
            }
        }
    }

    private void tickMovingTornado() {
        Vec3 vel = this.getDeltaMovement();
        this.setPos(getX() + vel.x, getY(), getZ() + vel.z);
        if (!this.level().isClientSide && this.tickCount % 8 == 0) {
            AbstractHypostasisEntity owner = resolveBossOwner();
            if (owner != null) {
                double r = getParam();
                AABB box = new AABB(getX() - r, getY() - 0.5D, getZ() - r, getX() + r, getY() + 4.5D, getZ() + r);
                float dmg = owner.computeSkillDamage(this.dmgMultiplier);
                for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, box, owner::isValidCombatTarget)) {
                    if (v.hurt(this.damageSources().indirectMagic(this, owner), dmg)) {
                        v.setDeltaMovement(v.getDeltaMovement().x, 0.38D, v.getDeltaMovement().z);
                        v.hurtMarked = true;
                    }
                }
            }
        }
    }

    // 无相之水「治愈水滴」吐出的治疗球：飞向无相之水为其回血 10%，若玩家主动撞击拦截则为玩家回血 50%！
    private void tickHydroHealOrb() {
        if (this.level().isClientSide) {
            return;
        }
        AbstractHypostasisEntity boss = resolveBossOwner();
        if (boss == null || !boss.isAlive()) {
            this.discard();
            return;
        }
        // 优先检测玩家拦截抢球！
        List<Player> players = this.level().getEntitiesOfClass(Player.class, this.getBoundingBox().inflate(0.75D),
                p -> p.isAlive() && !p.isSpectator());
        if (!players.isEmpty()) {
            Player interceptor = players.getFirst();
            interceptor.heal(interceptor.getMaxHealth() * 0.50F);
            this.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.1F, 1.25F);
            spawnBurst(this.level(), HypostasisElement.HYDRO, this.position(), 0.85F);
            this.discard();
            return;
        }
        Vec3 targetPos = boss.position().add(0.0D, 1.35D, 0.0D);
        Vec3 step = targetPos.subtract(this.position());
        if (step.lengthSqr() <= 1.2D) {
            boss.heal(boss.getMaxHealth() * 0.10F);
            this.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.2F, 1.1F);
            spawnBurst(this.level(), HypostasisElement.HYDRO, targetPos, 1.2F);
            this.discard();
            return;
        }
        Vec3 move = step.normalize().scale(0.18D);
        this.setPos(getX() + move.x, getY() + move.y, getZ() + move.z);
    }

    // 无相之水禁锢水泡：踩入后被水泡短暂浮空包裹并破裂受创
    private void tickHydroTrapBubble() {
        if (this.level().isClientSide || this.tickCount < 10) {
            return;
        }
        AbstractHypostasisEntity owner = resolveBossOwner();
        if (owner == null) {
            return;
        }
        List<LivingEntity> trapped = this.level().getEntitiesOfClass(LivingEntity.class,
                this.getBoundingBox().inflate(0.85D, 1.2D, 0.85D), owner::isValidCombatTarget);
        if (!trapped.isEmpty()) {
            LivingEntity v = trapped.getFirst();
            v.addEffect(new MobEffectInstance(MobEffects.LEVITATION, 24, 1));
            v.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 2));
            v.hurt(this.damageSources().indirectMagic(this, owner), owner.computeSkillDamage(this.dmgMultiplier));
            this.playSound(SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, 1.2F, 0.85F);
            spawnBurst(this.level(), HypostasisElement.HYDRO, v.position().add(0.0D, 0.8D, 0.0D), 1.05F);
            this.discard();
        }
    }

    private void tickPlayerElementBolt() {
        Vec3 cur = this.position();
        Vec3 vel = this.getDeltaMovement();
        if (!this.level().isClientSide) {
            Entity shooter = this.level().getEntity(this.entityData.get(OWNER_ID));
            List<Entity> targets = this.level().getEntities(this, this.getBoundingBox().expandTowards(vel).inflate(0.45D),
                    e -> e.isAlive() && e != shooter && e.isPickable());
            if (!targets.isEmpty()) {
                Entity hit = targets.getFirst();
                DamageSource src = shooter instanceof Player p
                        ? this.damageSources().indirectMagic(this, p)
                        : this.damageSources().magic();
                hit.hurt(src, 8.0F);
                spawnBurst(this.level(), getElement(), hit.position().add(0.0D, hit.getBbHeight() * 0.5D, 0.0D), 0.9F);
                this.discard();
                return;
            }
        }
        this.setPos(cur.x + vel.x, cur.y + vel.y, cur.z + vel.z);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag compound) {
        this.entityData.set(KIND, compound.getInt("Kind"));
        this.entityData.set(ELEMENT_ORD, compound.getInt("Element"));
        this.entityData.set(PARAM, compound.getFloat("Param"));
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag compound) {
        compound.putInt("Kind", getKind());
        compound.putInt("Element", this.entityData.get(ELEMENT_ORD));
        compound.putFloat("Param", getParam());
    }
}
