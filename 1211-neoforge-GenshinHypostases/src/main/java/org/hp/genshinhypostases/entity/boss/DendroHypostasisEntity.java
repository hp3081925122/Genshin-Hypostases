package org.hp.genshinhypostases.entity.boss;

import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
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
import org.hp.genshinhypostases.entity.sub.DendroPithEntity;
import org.hp.genshinhypostases.entity.sub.DendroThornWallEntity;
import org.hp.genshinhypostases.entity.sub.DendroVineSpikeEntity;
import org.hp.genshinhypostases.entity.sub.HypostasisFxEntity;
import org.jetbrains.annotations.Nullable;

// 无相之草（代号：扎因 Zayin）：
// 完整还原原神全 5 大草元素招式与全系列唯一的「愈疗草芯净化」终结机制（无拍掌招式）：
// 1. 泥淖飞球：化作八瓣腐化孢子巨花连射 3 波浊草球（40% 草伤），落地残留腐蚀草渍区（5% / 0.5s）；
// 2. 蔓鞭三连：外壳逐节串联成可弯曲长鞭三段抽击，威力逐段递增（40% → 60% → 80%）；
// 3. 藤球下坠：聚成巨型荆棘刺球 3 连高跃猛砸（70% → 70% → 100%），火元素焚壳可当场打断并提前暴露核心；
// 4. 荆棘地刺：外壳沉入地面使核心全程暴露，在玩家附近破土 4 条可火烧的 3D 荆棘藤蔓（初刺 20% → 次级生刺 50%）；
// 5. 荆棘囚环：施放期核心暴露，18 株 3D 荆棘壁从外圈收拢（触碰 10%，可用火烧开缺口逃离），合拢中心触发 250% 大爆；
// 6. 濒亡净化：5% 血回中锁血进入 22 秒净化阶段，释放 3 枚枯焦愈疗草芯（常态 2.167%/s，雷活化 6.667%/s），
//    直击核心草伤每 0.4s 推进 0.183%，期间周期性投掷单个外壳方块（60% 草伤，砸中草芯打回枯焦态），
//    超时按 50% → 25% → 12.5% 递减复活且净化进度永久继承不丢失！
public final class DendroHypostasisEntity extends AbstractHypostasisEntity {
    public static final int STATE_MUCKY_ORBS = 10;
    public static final int STATE_WHIP_COMBO = 11;
    public static final int STATE_PLUNGING_ATTACK = 12;
    public static final int STATE_VINE_SPIKES = 13;
    public static final int STATE_RING_OF_THORNS = 14;

    private static final double MAX_ARENA_RADIUS = 15.0D;
    private static final int PURIFICATION_DURATION_TICKS = 440;
    private static final float RING_START_RADIUS = 8.4F;
    private static final float RING_END_RADIUS = 2.2F;

    private static final EntityDataAccessor<Float> CONTRACTING_RING_RADIUS =
            SynchedEntityData.defineId(DendroHypostasisEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> RING_BASE_ANGLE =
            SynchedEntityData.defineId(DendroHypostasisEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> RING_BURNED_MASK =
            SynchedEntityData.defineId(DendroHypostasisEntity.class, EntityDataSerializers.INT);

    private Vec3 bounceDir = Vec3.ZERO;
    private float purificationProgress = 0.0F;
    private int revivalFailureCount = 0;
    private int directCoreDendroCooldown = 0;
    private int ringCooldown = 120;
    private int lastSkillId = -1;
    private int aliveThornWallSegments = 0;

    public DendroHypostasisEntity(EntityType<? extends DendroHypostasisEntity> type, Level level) {
        super(type, level, HypostasisElement.DENDRO);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(CONTRACTING_RING_RADIUS, -1.0F);
        builder.define(RING_BASE_ANGLE, 0.0F);
        builder.define(RING_BURNED_MASK, 0);
    }

    @Override
    public HypostasisElement getElement() {
        return HypostasisElement.DENDRO;
    }

    @Override
    public String getModelName() {
        return "dendro_hypostasis";
    }

    @Override
    public Item getTrophyDropItem() {
        return ModRegistry.QUELLED_CREEPER.get();
    }

    private double wikiMul(double wikiRatio) {
        return wikiRatio * GenshinHypostasesConfig.DENDRO_WIKI_DAMAGE_SCALE.get();
    }

    public float getContractingRingRadius() {
        return this.entityData.get(CONTRACTING_RING_RADIUS);
    }

    public int getBurnedSegmentsMask() {
        return this.entityData.get(RING_BURNED_MASK);
    }

    public double resolveRingGroundY(double x, double z) {
        return findGroundY(x, this.getY(), z);
    }

    // 供客户端贴地光环渲染共享：按 6 段 60° 扇区位掩码判断该方位角对应藤丛段是否已被火烧毁
    public boolean isAngleInBurnedGap(double angleRad) {
        int mask = this.entityData.get(RING_BURNED_MASK);
        if (mask == 0) {
            return false;
        }
        float baseAngle = this.entityData.get(RING_BASE_ANGLE);
        double rel = angleRad - baseAngle;
        rel = ((rel % Mth.TWO_PI) + Mth.TWO_PI) % Mth.TWO_PI;
        int idx = (int) Math.floor((rel + (Math.PI / 6.0D)) / (Math.PI / 3.0D)) % DendroThornWallEntity.SEGMENT_COUNT;
        return (mask & (1 << idx)) != 0;
    }

    @Override
    protected Component getCustomMechanismBossBarTitle() {
        return Component.translatable("bossbar.genshin_hypostases.dendro_purify",
                this.getDisplayName(), Math.round(this.purificationProgress * 100.0F));
    }

    @Override
    public void tick() {
        if (!this.level().isClientSide && this.isAlive()) {
            if (this.directCoreDendroCooldown > 0) {
                this.directCoreDendroCooldown--;
            }
            if (this.ringCooldown > 0) {
                this.ringCooldown--;
            }
        }
        super.tick();
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (isInRevivalPhase()) {
            ItemStack s = player.getItemInHand(hand);
            if (s.is(Items.BONE_MEAL) || s.is(Items.WHEAT_SEEDS) || s.is(Items.OAK_SAPLING)
                    || s.is(Items.MOSS_BLOCK) || s.is(Items.VINE) || s.is(ModRegistry.QUELLED_CREEPER.get())) {
                if (!this.level().isClientSide && this.directCoreDendroCooldown <= 0) {
                    this.directCoreDendroCooldown = 8;
                    addPurificationProgress(0.00183F);
                    this.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 0.9F, 1.4F);
                }
                return InteractionResult.sidedSuccess(this.level().isClientSide);
            }
        }
        return super.mobInteract(player, hand);
    }

    @Override
    protected boolean handleSpecialElementalHit(DamageSource source, float amount, @Nullable HypostasisElement incomingElement) {
        // 1. 藤球下坠期间遇火元素：当场焚毁外层藤壳、打断攻击并奖励 110 刻长窗口核心暴露！
        if (getStateId() == STATE_PLUNGING_ATTACK && incomingElement == HypostasisElement.PYRO) {
            this.setDeltaMovement(0.0D, 0.0D, 0.0D);
            this.playSound(SoundEvents.FIRECHARGE_USE, 1.35F, 1.05F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.PYRO, this.position().add(0.0D, 1.2D, 0.0D), 2.3F);
            enterCoreExposureWindow(110);
            return true;
        }

        // 2. 荆棘之环期间用火攻击 Boss 本体：顺势点燃攻击者所在方向上最近的未焚毁荆棘段，方便贴身作战时烧出缺口
        if (getStateId() == STATE_RING_OF_THORNS && incomingElement == HypostasisElement.PYRO
                && source.getEntity() != null) {
            double ang = Math.atan2(source.getEntity().getZ() - this.getZ(), source.getEntity().getX() - this.getX());
            DendroThornWallEntity best = null;
            double bestDiff = Double.MAX_VALUE;
            for (DendroThornWallEntity seg : this.level().getEntitiesOfClass(DendroThornWallEntity.class,
                    this.getBoundingBox().inflate(RING_START_RADIUS + 3.0D),
                    e -> e.isAlive() && !e.isBurning() && e.getOwnerId() == this.getId())) {
                double diff = Math.abs(Math.atan2(Math.sin(seg.getBaseAngleRad() - ang), Math.cos(seg.getBaseAngleRad() - ang)));
                if (diff < bestDiff) {
                    bestDiff = diff;
                    best = seg;
                }
            }
            if (best != null) {
                best.igniteAndBurn();
            }
        }

        // 3. 净化阶段草元素直击无相之草核心：每 0.4 秒最多额外推进 0.183% 净化进度
        if (isInRevivalPhase() && incomingElement == HypostasisElement.DENDRO) {
            if (this.directCoreDendroCooldown <= 0) {
                this.directCoreDendroCooldown = 8;
                addPurificationProgress(0.00183F);
                this.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.0F, 1.4F);
            }
            return true;
        }
        return false;
    }

    // 单段荆棘藤丛被火元素烧毁时的回调：记录已焚扇区，若全部 6 段皆被烧毁则直接打断终段大爆并进入奖励露核窗口（还原「拒绝的刺」）
    public void onThornWallSegmentBurned(int segIndex) {
        if (segIndex < 0 || segIndex >= DendroThornWallEntity.SEGMENT_COUNT) {
            return;
        }
        int mask = this.entityData.get(RING_BURNED_MASK);
        int bit = 1 << segIndex;
        if ((mask & bit) != 0) {
            return;
        }
        this.entityData.set(RING_BURNED_MASK, mask | bit);
        this.aliveThornWallSegments = Math.max(0, this.aliveThornWallSegments - 1);
        if (this.aliveThornWallSegments <= 0 && getStateId() == STATE_RING_OF_THORNS && getStateTick() < 75) {
            this.entityData.set(CONTRACTING_RING_RADIUS, -1.0F);
            this.entityData.set(RING_BURNED_MASK, 0);
            this.playSound(SoundEvents.WOOD_BREAK, 1.45F, 0.85F);
            this.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.35F, 1.25F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.PYRO,
                    this.position().add(0.0D, 1.3D, 0.0D), 2.15F);
            enterCoreExposureWindow(76);
        }
    }

    @Override
    protected void selectAndStartNextSkill(LivingEntity target, double distSqr) {
        this.entityData.set(CONTRACTING_RING_RADIUS, -1.0F);
        this.entityData.set(RING_BURNED_MASK, 0);
        this.aliveThornWallSegments = 0;

        // 荆棘之环按冷却穿插施放
        if (this.ringCooldown <= 0 && this.lastSkillId != STATE_RING_OF_THORNS && this.random.nextFloat() < 0.34F) {
            this.ringCooldown = 240;
            this.lastSkillId = STATE_RING_OF_THORNS;
            this.entityData.set(CONTRACTING_RING_RADIUS, RING_START_RADIUS);
            switchState(STATE_RING_OF_THORNS, 88, "ring_of_thorns", false, true);
            return;
        }

        int[] pool = distSqr <= 42.0D
                ? new int[]{STATE_WHIP_COMBO, STATE_VINE_SPIKES, STATE_PLUNGING_ATTACK, STATE_MUCKY_ORBS}
                : new int[]{STATE_PLUNGING_ATTACK, STATE_MUCKY_ORBS, STATE_VINE_SPIKES, STATE_WHIP_COMBO};
        int pick = pool[this.skillCursor % pool.length];
        this.skillCursor++;
        if (pick == this.lastSkillId) {
            pick = pool[this.skillCursor % pool.length];
            this.skillCursor++;
        }
        this.lastSkillId = pick;

        switch (pick) {
            case STATE_WHIP_COMBO -> {
                if (distSqr > 48.0D) {
                    performElementalBlinkTowards(target, 4.5D);
                }
                switchState(STATE_WHIP_COMBO, 66, "whip_combo", false, false);
            }
            case STATE_PLUNGING_ATTACK -> {
                this.bounceDir = horizontalDirTo(target);
                switchState(STATE_PLUNGING_ATTACK, 76, "plunging_attack", false, false);
            }
            case STATE_VINE_SPIKES -> switchState(STATE_VINE_SPIKES, 68, "vine_spikes", false, true);
            default -> switchState(STATE_MUCKY_ORBS, 64, "mucky_orbs", false, false);
        }
    }

    @Override
    protected void tickActiveSkill(int stateId, int st, @Nullable LivingEntity target) {
        switch (stateId) {
            case STATE_MUCKY_ORBS -> tickMuckyOrbs(st, target);
            case STATE_WHIP_COMBO -> tickWhipCombo(st, target);
            case STATE_PLUNGING_ATTACK -> tickPlungingAttack(st, target);
            case STATE_VINE_SPIKES -> tickVineSpikes(st, target);
            case STATE_RING_OF_THORNS -> tickRingOfThorns(st);
            default -> enterCoreExposureWindow();
        }
    }

    // ==================== 招式 1：泥淖飞球（3 波 40% 草伤 + 落地残留 5%/0.5s 腐蚀草渍） ====================
    private void tickMuckyOrbs(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y * 0.5D, 0.0D);
        if (target != null) {
            faceEntitySmooth(target, 28.0F);
        }
        if ((st == 16 || st == 30 || st == 44) && target != null) {
            this.playSound(SoundEvents.SPORE_BLOSSOM_PLACE, 1.35F, 1.05F);
            Vec3 muzzle = this.position().add(0.0D, 2.35D, 0.0D);
            Vec3 side = getForwardFlat().cross(new Vec3(0.0D, 1.0D, 0.0D)).normalize();
            int count = isEnragedPhase() ? 4 : 3;
            for (int i = 0; i < count; i++) {
                double spread = (i - (count - 1) * 0.5D) * 0.85D;
                Vec3 start = muzzle.add(side.scale(spread * 0.55D));
                Vec3 aim = target.getEyePosition().add(side.scale(spread)).subtract(start).normalize().scale(0.98D);
                // scaleAndSplash >= 1.12F 会自动在落点生成 5% ATK / 0.5s 的腐蚀草渍残留区
                HypostasisFxEntity.spawnProjectile(this.level(), this, HypostasisElement.DENDRO,
                        start, aim, i == count / 2 ? target : null, wikiMul(0.40D), 1.15F);
            }
        } else if (st >= 64) {
            enterCoreExposureWindow();
        }
    }

    // ==================== 招式 2：蔓鞭三连（逐段递增：40% → 60% → 80% 草伤） ====================
    private void tickWhipCombo(int st, @Nullable LivingEntity target) {
        if (target != null && (st < 13 || (st > 18 && st < 27) || (st > 33 && st < 43))) {
            faceEntitySmooth(target, 32.0F);
            Vec3 step = clampToArena(this.position().add(horizontalDirTo(target).scale(0.28D))).subtract(this.position());
            this.setDeltaMovement(step.x, this.getDeltaMovement().y * 0.5D, step.z);
        } else {
            this.setDeltaMovement(0.0D, this.getDeltaMovement().y * 0.5D, 0.0D);
        }

        if (st == 15) {
            // 第一鞭：纵向裂地直抽（40% 草伤）
            this.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.3F, 1.0F);
            Vec3 fwd = getForwardFlat();
            for (int d = 2; d <= 8; d += 2) {
                Vec3 pt = this.position().add(fwd.scale(d));
                HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.DENDRO, pt.add(0.0D, 0.75D, 0.0D), 1.05F);
                dealAreaSkillDamage(pt, 2.35D, wikiMul(0.40D), 0.34D);
            }
        } else if (st == 29) {
            // 第二鞭：超宽水平横扫（60% 草伤）
            Vec3 front = this.position().add(getForwardFlat().scale(3.1D));
            this.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.4F, 0.84F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.DENDRO, front.add(0.0D, 1.05D, 0.0D), 1.55F);
            dealAreaSkillDamage(front, 4.9D, wikiMul(0.60D), 0.42D);
        } else if (st == 45) {
            // 第三鞭：360 度大回旋蔓鞭重抽（80% 草伤）
            this.playSound(SoundEvents.PLAYER_ATTACK_STRONG, 1.45F, 0.78F);
            Vec3 c = this.position().add(0.0D, 1.2D, 0.0D);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.DENDRO, c, 2.25F);
            dealAreaSkillDamage(this.position(), 5.5D, wikiMul(0.80D), 0.48D);
        } else if (st >= 66) {
            enterCoreExposureWindow();
        }
    }

    // ==================== 招式 3：藤球下坠（3 连跃砸 70% → 70% → 100%，遇火立刻打断露核！） ====================
    private void tickPlungingAttack(int st, @Nullable LivingEntity target) {
        if (st == 8 || st == 26 || st == 44) {
            if (target != null) {
                faceEntitySmooth(target, 70.0F);
                this.bounceDir = horizontalDirTo(target);
            }
            this.playSound(SoundEvents.CHERRY_WOOD_PLACE, 1.2F, 1.05F);
        }
        if ((st >= 9 && st <= 23) || (st >= 27 && st <= 41) || (st >= 45 && st <= 61)) {
            Vec3 next = clampToArena(this.position().add(this.bounceDir.scale(0.46D)));
            Vec3 step = next.subtract(this.position());
            this.setDeltaMovement(step.x, this.getDeltaMovement().y * 0.5D, step.z);
        } else if (st == 24 || st == 42 || st == 62) {
            this.setDeltaMovement(0.0D, 0.0D, 0.0D);
            boolean third = (st == 62);
            double gy = findGroundY(this.getX(), this.getY(), this.getZ());
            this.playSound(SoundEvents.WOOD_BREAK, 1.45F, third ? 0.72F : 0.92F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.DENDRO,
                    new Vec3(this.getX(), gy + 0.7D, this.getZ()), third ? 2.5F : 1.75F);
            dealAreaSkillDamage(this.position(), third ? 5.2D : 4.2D,
                    wikiMul(third ? 1.00D : 0.70D), third ? 0.50D : 0.38D);
            if (third) {
                HypostasisFxEntity.spawnExpandingWave(this.level(), this, HypostasisElement.DENDRO,
                        new Vec3(this.getX(), gy, this.getZ()), 11.0F, wikiMul(0.70D));
            }
        } else {
            this.setDeltaMovement(0.0D, this.getDeltaMovement().y * 0.5D, 0.0D);
            if (st >= 76) {
                enterCoreExposureWindow();
            }
        }
    }

    // ==================== 招式 4：荆棘地刺（施放期间核心暴露！4 条可火烧 3D 藤蔓：20% → 50%） ====================
    private void tickVineSpikes(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y * 0.5D, 0.0D);
        if (st == 14) {
            this.playSound(SoundEvents.CHERRY_WOOD_PLACE, 1.4F, 0.80F);
            Vec3 anchor = target != null ? target.position() : this.position().add(getForwardFlat().scale(5.0D));
            for (int i = 0; i < 4; i++) {
                double ang = (Math.PI * 0.5D * i) + this.random.nextDouble() * 0.45D;
                double rad = (i == 0) ? 1.4D : (2.6D + this.random.nextDouble() * 2.0D);
                Vec3 pt = clampToArena(new Vec3(anchor.x + Math.cos(ang) * rad, anchor.y, anchor.z + Math.sin(ang) * rad));
                double gy = findGroundY(pt.x, anchor.y, pt.z);
                // 次级生刺 50% ATK（初次破土自动按 0.40 倍即 20% ATK 结算）
                DendroVineSpikeEntity.spawn(this.level(), this, new Vec3(pt.x, gy, pt.z), 2.15F, wikiMul(0.50D));
            }
        } else if (st == 58) {
            this.entityData.set(CORE_EXPOSED, false);
        } else if (st >= 68) {
            enterCoreExposureWindow(56);
        }
    }

    // ==================== 招式 5：荆棘之环（施放期核心暴露！6 段独立可火烧弧形荆棘丛向内收拢 + 中心合拢 250% 大爆） ====================
    private void tickRingOfThorns(int st) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y * 0.5D, 0.0D);
        if (st == 10) {
            this.playSound(SoundEvents.CHERRY_WOOD_PLACE, 1.4F, 0.76F);
            float baseAng = this.random.nextFloat() * Mth.TWO_PI;
            this.entityData.set(RING_BASE_ANGLE, baseAng);
            this.entityData.set(RING_BURNED_MASK, 0);
            this.entityData.set(CONTRACTING_RING_RADIUS, RING_START_RADIUS);
            this.aliveThornWallSegments = DendroThornWallEntity.SEGMENT_COUNT;
            double contactMul = wikiMul(0.10D);
            for (int k = 0; k < DendroThornWallEntity.SEGMENT_COUNT; k++) {
                float segAng = baseAng + (float) ((Math.PI * 2.0D * k) / DendroThornWallEntity.SEGMENT_COUNT);
                DendroThornWallEntity.spawnSegment(this.level(), this, k, segAng, RING_START_RADIUS, contactMul);
            }
        }
        if (st >= 10 && st <= 74) {
            float progress = (st - 10) / 64.0F;
            float r = Mth.lerp(progress, RING_START_RADIUS, RING_END_RADIUS);
            this.entityData.set(CONTRACTING_RING_RADIUS, r);
        } else if (st == 76) {
            // 仍有未烧毁荆棘段合拢到核心本体时，触发 250% ATK 超大威力草爆
            boolean hasRemaining = this.aliveThornWallSegments > 0;
            this.entityData.set(CORE_EXPOSED, false);
            this.entityData.set(CONTRACTING_RING_RADIUS, -1.0F);
            this.entityData.set(RING_BURNED_MASK, 0);
            this.aliveThornWallSegments = 0;
            if (hasRemaining) {
                this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 1.55F, 0.88F);
                HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.DENDRO, this.position().add(0.0D, 1.35D, 0.0D), 3.1F);
                double gy = findGroundY(this.getX(), this.getY(), this.getZ());
                HypostasisFxEntity.spawnExpandingWave(this.level(), this, HypostasisElement.DENDRO,
                        new Vec3(this.getX(), gy, this.getZ()), 6.5F, wikiMul(0.80D));
                dealAreaSkillDamage(this.position(), 4.8D, wikiMul(2.50D), 0.52D);
            }
        } else if (st >= 88) {
            this.entityData.set(CONTRACTING_RING_RADIUS, -1.0F);
            this.entityData.set(RING_BURNED_MASK, 0);
            this.aliveThornWallSegments = 0;
            enterCoreExposureWindow(52);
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

    // ==================== 濒亡净化阶段（22 秒限时、投掷方壳干扰草芯、50%→25%→12.5% 递减复活、进度永久继承） ====================

    @Override
    protected boolean canTriggerRevivalPhase() {
        return this.purificationProgress < 0.999F;
    }

    @Override
    protected void startRevivalPhase() {
        this.entityData.set(CONTRACTING_RING_RADIUS, -1.0F);
        this.entityData.set(RING_BURNED_MASK, 0);
        this.aliveThornWallSegments = 0;

        if (this.arenaHomePos != null) {
            Vec3 old = this.position().add(0.0D, 1.0D, 0.0D);
            double cx = this.arenaHomePos.getX() + 0.5D;
            double cz = this.arenaHomePos.getZ() + 0.5D;
            double cy = findGroundY(cx, this.arenaHomePos.getY(), cz);
            this.moveTo(cx, cy, cz, this.getYRot(), 0.0F);
            HypostasisFxEntity.spawnBlinkTrail(this.level(), HypostasisElement.DENDRO, old, this.position().add(0.0D, 1.0D, 0.0D));
        }

        // 原神精确限时约 22 秒（440 刻）
        switchState(STATE_REVIVAL, PURIFICATION_DURATION_TICKS, "revival_dormant", true, false);
        this.entityData.set(MECHANISM_BAR_RATIO, this.purificationProgress);
        this.playSound(SoundEvents.BEACON_ACTIVATE, 1.35F, 1.05F);

        for (int i = 0; i < 3; i++) {
            double ang = (Math.PI * 2.0D * i) / 3.0D + 0.52D;
            Vec3 pos = clampToArena(new Vec3(this.getX() + Math.cos(ang) * 6.8D, this.getY(), this.getZ() + Math.sin(ang) * 6.8D));
            double py = findGroundY(pos.x, this.getY(), pos.z);
            DendroPithEntity pith = new DendroPithEntity(ModRegistry.DENDRO_PITH.get(), this.level());
            pith.moveTo(pos.x, py, pos.z, 0.0F, 0.0F);
            pith.bindOwner(this);
            this.level().addFreshEntity(pith);
        }
    }

    public void addPurificationProgress(float gain) {
        if (!isInRevivalPhase()) {
            return;
        }
        this.purificationProgress = Mth.clamp(this.purificationProgress + gain, 0.0F, 1.0F);
        this.entityData.set(MECHANISM_BAR_RATIO, this.purificationProgress);
        if (this.purificationProgress >= 0.999F) {
            discardArenaPiths();
            finishPermanentDefeat();
        }
    }

    private void discardArenaPiths() {
        List<DendroPithEntity> piths = this.level().getEntitiesOfClass(DendroPithEntity.class,
                this.getBoundingBox().inflate(28.0D), p -> p.isAlive() && p.resolveOwner() == this);
        for (DendroPithEntity p : piths) {
            p.discard();
        }
    }

    @Override
    protected void tickRevivalPhase(int stateTick) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y * 0.5D, 0.0D);

        // 还原原神干扰攻击：净化期间每 64 刻向玩家投掷单个外壳立方体（60% 草伤，砸中愈疗草芯会打回枯焦态！）
        LivingEntity target = this.getTarget();
        if (target == null) {
            target = this.level().getNearestPlayer(this, 24.0D);
        }
        if (stateTick >= 40 && stateTick % 64 == 0 && target != null && target.isAlive()) {
            faceEntitySmooth(target, 180.0F);
            Vec3 muzzle = this.position().add(0.0D, 2.4D, 0.0D);
            Vec3 toT = target.position().add(0.0D, 0.6D, 0.0D).subtract(muzzle);
            double horiz = Math.max(2.0D, Math.hypot(toT.x, toT.z));
            double travelTicks = Mth.clamp(horiz / 0.58D, 10.0D, 28.0D);
            double vx = toT.x / travelTicks;
            double vz = toT.z / travelTicks;
            double vy = toT.y / travelTicks + 0.5D * 0.028D * travelTicks;
            this.playSound(SoundEvents.WOOD_PLACE, 1.35F, 0.78F);
            HypostasisFxEntity.spawnDendroThrowCube(this.level(), this, muzzle, new Vec3(vx, vy, vz), wikiMul(0.60D));
        }

        if (stateTick >= this.stateMaxTicks) {
            discardArenaPiths();
            if (this.purificationProgress >= 0.999F) {
                finishPermanentDefeat();
            } else {
                // 原神精确规则：净化进度永久继承不丢失！复活回血严格按 50% → 25% → 12.5% 递减！
                this.revivalFailureCount++;
                float healRatio = switch (this.revivalFailureCount) {
                    case 1 -> 0.50F;
                    case 2 -> 0.25F;
                    default -> 0.125F;
                };
                this.setHealth(Math.max(this.getMaxHealth() * 0.05F, this.getMaxHealth() * healRatio));
                this.entityData.set(MECHANISM_BAR_RATIO, -1.0F);
                this.playSound(SoundEvents.BEACON_POWER_SELECT, 1.3F, 1.0F);
                enterGuardCruise(10);
            }
        }
    }

    @Override
    public void addAdditionalSaveData(CompoundTag compound) {
        super.addAdditionalSaveData(compound);
        compound.putFloat("PurificationProgress", this.purificationProgress);
        compound.putInt("RevivalFailureCount", this.revivalFailureCount);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag compound) {
        super.readAdditionalSaveData(compound);
        this.purificationProgress = Mth.clamp(compound.getFloat("PurificationProgress"), 0.0F, 1.0F);
        this.revivalFailureCount = compound.getInt("RevivalFailureCount");
    }
}
