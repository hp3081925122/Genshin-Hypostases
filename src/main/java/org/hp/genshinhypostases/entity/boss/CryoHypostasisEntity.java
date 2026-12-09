package org.hp.genshinhypostases.entity.boss;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.network.chat.Component;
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
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.hp.genshinhypostases.GenshinHypostasesConfig;
import org.hp.genshinhypostases.HypostasisElement;
import org.hp.genshinhypostases.ModRegistry;
import org.hp.genshinhypostases.entity.AbstractHypostasisEntity;
import org.hp.genshinhypostases.entity.sub.CryoFrostFruitEntity;
import org.hp.genshinhypostases.entity.sub.HypostasisFxEntity;
import org.jetbrains.annotations.Nullable;

// 无相之冰（代号：塔勒特 Daleth）：完整还原原神 6 大标准/复苏招式、严寒加速被动、3D 立体晶簇冰锥与凛冬之棱 88 GU 冰盾机制。
// 招式重心偏向冰系专属招牌招（方案 A 差异化调权）：冰轮华尔兹（1~3 段滚撞折返）、晶冰礼裙（3 圈递增 3D 冰锥 + 残余冰霜环）、
// 冰棱骤雨（外围 3D 冰锥护障内圈安全 + 追踪破土冰锥），辅以低权重兜底招式（追踪冰刺全程露核、近身拍掌）与复苏期近战冰锥齐射。
public final class CryoHypostasisEntity extends AbstractHypostasisEntity {
    public static final int STATE_FROST_WHEEL = 10;
    public static final int STATE_CRYSTALLINE_SKIRT = 11;
    public static final int STATE_PLUNGING_SHARDS = 12;
    public static final int STATE_ICESPIKE_SHOT = 13;
    public static final int STATE_CLAP = 14;

    // 严格对照《无相系列全招式与动画设计参考》无相之冰原版 % ATK 倍率与 88 GU / 40 GU 冰盾常数
    private static final double RATIO_PLUNGING_SHARD = 0.50D;
    private static final double RATIO_ICE_WHEEL = 0.50D;
    private static final double RATIO_ICESPIKE_SHOT = 0.50D;
    private static final double RATIO_SKIRT_RING = 1.00D;
    private static final double RATIO_SKIRT_FROST = 0.30D;
    private static final double RATIO_CLAP = 1.00D;
    private static final double RATIO_ICICLE_BARRAGE = 1.00D;
    private static final double RATIO_FROST_FRUIT_SPLASH = 0.25D;

    // 复苏冰护盾上限按无相之冰最大生命值缩放，每颗弹回霜之实固定削减 42% 冰盾
    private static final float REVIVAL_SHIELD_HP_RATIO = 0.110F;
    private static final float FROST_FRUIT_SHIELD_BREAK_RATIO = 0.42F;
    private static final double PLUNGING_SAFE_INNER_RADIUS = 4.2D;

    private Vec3 wheelDir = Vec3.ZERO;
    private int wheelDashesPlanned = 3;
    private final Set<Integer> wheelHitIds = new HashSet<>();

    private float cryoShieldRatio = 1.0F;
    private int revivalCyclesTriggered = 0;
    private int revivalHealTimer = 0;
    private float revivalTargetHealth = 0.0F;
    private int revivalFruitCooldown = 40;
    private int revivalAttackCooldown = 60;
    private int revivalBarrageAnimTicks = 0;
    private int shieldBreakStaggerTicks = 0;

    public CryoHypostasisEntity(EntityType<? extends CryoHypostasisEntity> type, Level level) {
        super(type, level, HypostasisElement.CRYO);
    }

    @Override
    public HypostasisElement getElement() {
        return HypostasisElement.CRYO;
    }

    @Override
    public String getModelName() {
        return "cryo_hypostasis";
    }

    @Override
    public Item getTrophyDropItem() {
        return ModRegistry.CRYSTALLINE_BLOOM.get();
    }

    // 按 Wiki 原版倍率 × 无相之冰配置倍率缩放系数换算为统一技能倍率，最终再乘以实体当前基础攻击力与阶段增幅。
    private double scaledRatio(double wikiRatio) {
        return wikiRatio * GenshinHypostasesConfig.CRYO_WIKI_DAMAGE_SCALE.get();
    }

    @Override
    protected Component getCustomMechanismBossBarTitle() {
        return Component.translatable("bossbar.genshin_hypostases.cryo_shield", this.getDisplayName());
    }

    @Override
    public void tick() {
        super.tick();
        if (!(this.level() instanceof ServerLevel serverLevel) || !this.isAlive()) {
            return;
        }
        if (this.shieldBreakStaggerTicks > 0) {
            this.shieldBreakStaggerTicks--;
            float execThreshold = Math.max(1.0F,
                    this.getMaxHealth() * GenshinHypostasesConfig.REVIVAL_TRIGGER_HEALTH_RATIO.get().floatValue());
            if (!this.defeatedPermanently && this.getHealth() <= execThreshold) {
                finishPermanentDefeat();
                return;
            }
        }

        // 被动：严寒加速（未靠近篝火/火源/热源或未持有炽暖物品时，以高倍率积累严寒冻伤）
        if (this.getTarget() != null && this.tickCount % 10 == 0) {
            AABB chillBox = this.getBoundingBox().inflate(16.0D, 5.0D, 16.0D);
            for (Player p : this.level().getEntitiesOfClass(Player.class, chillBox, this::isValidCombatTarget)) {
                if (isHoldingWarmItem(p) || p.isOnFire() || isNearWarmHeatSource(p)) {
                    p.setTicksFrozen(Math.max(0, p.getTicksFrozen() - 34));
                } else {
                    int req = p.getTicksRequiredToFreeze();
                    int step = isEnragedPhase() ? 16 : 12;
                    int nextFrozen = Math.min(req + 35, p.getTicksFrozen() + step);
                    p.setTicksFrozen(nextFrozen);
                    if (nextFrozen >= req && this.tickCount % 20 == 0) {
                        p.hurtServer(serverLevel, this.damageSources().freeze(), isEnragedPhase() ? 3.5F : 2.0F);
                    }
                }
            }
        }
    }

    private static boolean isHoldingWarmItem(Player p) {
        return isWarmStack(p.getMainHandItem()) || isWarmStack(p.getOffhandItem());
    }

    private static boolean isWarmStack(ItemStack s) {
        return s.is(Items.TORCH) || s.is(Items.CAMPFIRE) || s.is(Items.LANTERN)
                || s.is(Items.FLINT_AND_STEEL) || s.is(Items.BLAZE_ROD) || s.is(Items.LAVA_BUCKET)
                || s.is(ModRegistry.SMOLDERING_PEARL.get());
    }

    private static boolean isNearWarmHeatSource(Player p) {
        BlockPos origin = p.blockPosition();
        Level lvl = p.level();
        for (BlockPos check : BlockPos.betweenClosed(origin.offset(-4, -2, -4), origin.offset(4, 3, 4))) {
            BlockState st = lvl.getBlockState(check);
            if (st.getBlock() instanceof CampfireBlock && st.getValue(CampfireBlock.LIT)) {
                return true;
            }
            if (st.getBlock() instanceof BaseFireBlock || st.is(Blocks.LAVA) || st.is(Blocks.MAGMA_BLOCK)) {
                return true;
            }
        }
        return false;
    }

    private void teleportToArenaCenter() {
        if (this.arenaHomePos == null) {
            return;
        }
        double cx = this.arenaHomePos.getX() + 0.5D;
        double cz = this.arenaHomePos.getZ() + 0.5D;
        double cy = findGroundY(cx, this.arenaHomePos.getY(), cz);
        if (this.distanceToSqr(cx, cy, cz) > 4.0D) {
            Vec3 oldPos = this.position().add(0.0D, 1.2D, 0.0D);
            HypostasisFxEntity.spawnBlinkTrail(this.level(), HypostasisElement.CRYO, oldPos, new Vec3(cx, cy + 1.2D, cz));
            this.snapTo(cx, cy, cz, this.getYRot(), 0.0F);
            this.playSound(SoundEvents.ENDERMAN_TELEPORT, 1.15F, 1.3F);
        }
    }

    @Override
    protected void selectAndStartNextSkill(LivingEntity target, double distSqr) {
        // 方案 A 权重分配：将舞台重心集中在无相之冰 3 大招牌招式（冰轮华尔兹、晶冰礼裙、冰棱骤雨），拍掌与追踪冰刺作低权重兜底
        int pick;
        if (distSqr <= 42.0D) {
            int[] closePool = {
                    STATE_CRYSTALLINE_SKIRT, STATE_FROST_WHEEL, STATE_PLUNGING_SHARDS,
                    STATE_CRYSTALLINE_SKIRT, STATE_CLAP, STATE_FROST_WHEEL
            };
            pick = closePool[this.skillCursor % closePool.length];
        } else if (distSqr <= 150.0D) {
            int[] midPool = {
                    STATE_FROST_WHEEL, STATE_PLUNGING_SHARDS, STATE_CRYSTALLINE_SKIRT,
                    STATE_ICESPIKE_SHOT, STATE_FROST_WHEEL, STATE_PLUNGING_SHARDS
            };
            pick = midPool[this.skillCursor % midPool.length];
        } else {
            int[] farPool = {
                    STATE_FROST_WHEEL, STATE_CRYSTALLINE_SKIRT, STATE_PLUNGING_SHARDS, STATE_ICESPIKE_SHOT
            };
            pick = farPool[this.skillCursor % farPool.length];
        }
        this.skillCursor++;

        switch (pick) {
            case STATE_FROST_WHEEL -> {
                this.wheelDir = horizontalDirTo(target);
                this.wheelHitIds.clear();
                this.wheelDashesPlanned = isEnragedPhase() ? 3 : (1 + this.random.nextInt(3));
                faceEntitySmooth(target, 180.0F);
                switchState(STATE_FROST_WHEEL, 72, "ice_wheel_waltz", false, false);
            }
            case STATE_CRYSTALLINE_SKIRT -> {
                faceEntitySmooth(target, 180.0F);
                switchState(STATE_CRYSTALLINE_SKIRT, 70, "crystalline_skirt", false, false);
            }
            case STATE_PLUNGING_SHARDS -> {
                faceEntitySmooth(target, 180.0F);
                switchState(STATE_PLUNGING_SHARDS, 68, "plunging_shards", false, false);
            }
            case STATE_ICESPIKE_SHOT -> {
                faceEntitySmooth(target, 180.0F);
                switchState(STATE_ICESPIKE_SHOT, 56, "icespike_shot", false, false);
            }
            default -> {
                faceEntitySmooth(target, 180.0F);
                switchState(STATE_CLAP, 42, "clap", false, false);
            }
        }
    }

    @Override
    protected void tickActiveSkill(int stateId, int st, @Nullable LivingEntity target) {
        switch (stateId) {
            case STATE_FROST_WHEEL -> tickFrostWheel(st, target);
            case STATE_CRYSTALLINE_SKIRT -> tickCrystallineSkirt(st, target);
            case STATE_PLUNGING_SHARDS -> tickPlungingShards(st, target);
            case STATE_ICESPIKE_SHOT -> tickIcespikeShot(st, target);
            case STATE_CLAP -> tickClap(st, target);
            default -> enterCoreExposureWindow();
        }
    }

    // 1. 冰轮华尔兹（Ice Ring Waltz，72刻 = 3.6s）：
    //    变形为 3 格高竖立高速旋转巨型八角冰轮，连续直线滚撞折返 1~3 次（每次 50% ATK），严格约束在场地边界内防止脱战。
    private void tickFrostWheel(int st, @Nullable LivingEntity target) {
        if (st <= 8) {
            if (target != null) {
                faceEntitySmooth(target, 36.0F);
                this.wheelDir = horizontalDirTo(target);
            }
            this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
            if (st == 8) {
                this.playSound(SoundEvents.GLASS_BREAK, 1.25F, 1.25F);
            }
            return;
        }

        int dashIdx = -1;
        if (st >= 9 && st <= 26) {
            dashIdx = 1;
        } else if (st >= 29 && st <= 46 && this.wheelDashesPlanned >= 2) {
            dashIdx = 2;
        } else if (st >= 49 && st <= 64 && this.wheelDashesPlanned >= 3) {
            dashIdx = 3;
        }

        if (dashIdx > 0) {
            if (st == 9 || st == 29 || st == 49) {
                this.wheelHitIds.clear();
                if (st > 9) {
                    if (target != null) {
                        faceEntitySmooth(target, 180.0F);
                        this.wheelDir = horizontalDirTo(target);
                    } else {
                        this.wheelDir = this.wheelDir.scale(-1.0D);
                    }
                    this.playSound(SoundEvents.TRIDENT_RIPTIDE_2.value(), 1.2F, 1.25F);
                }
            }

            // 场地半径安全回弹，防止冰轮高速翻滚冲出雪山场地引发脱战
            if (this.arenaHomePos != null) {
                Vec3 fromHome = new Vec3(this.getX() - (this.arenaHomePos.getX() + 0.5D), 0.0D,
                        this.getZ() - (this.arenaHomePos.getZ() + 0.5D));
                if (fromHome.lengthSqr() > 15.5D * 15.5D && fromHome.dot(this.wheelDir) > 0.0D) {
                    this.wheelDir = fromHome.normalize().scale(-1.0D);
                    float yaw = (float) (Mth.atan2(this.wheelDir.z, this.wheelDir.x) * (180.0D / Math.PI)) - 90.0F;
                    this.setYRot(yaw);
                    this.yBodyRot = yaw;
                }
            }

            Vec3 vel = this.wheelDir.scale(0.95D);
            this.setDeltaMovement(vel.x, this.getDeltaMovement().y * 0.5D, vel.z);
            if (st % 5 == 0) {
                double gy = findGroundY(this.getX(), this.getY(), this.getZ());
                HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.CRYO,
                        new Vec3(this.getX(), gy + 0.45D, this.getZ()), 0.85F);
            }
            float dmg = computeSkillDamage(scaledRatio(RATIO_ICE_WHEEL));
            for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class,
                    this.getBoundingBox().inflate(1.45D), this::isValidCombatTarget)) {
                if (this.wheelHitIds.add(v.getId())) {
                    inflictHypostasisDamage(v, this, dmg, 0.44D, -this.wheelDir.x, -this.wheelDir.z);
                }
            }
        } else {
            this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
            if ((this.wheelDashesPlanned == 1 && st >= 34)
                    || (this.wheelDashesPlanned == 2 && st >= 54)
                    || st >= 72) {
                enterCoreExposureWindow();
            }
        }
    }

    // 2. 晶冰礼裙（Crystalline Skirt，70刻 = 3.5s）：
    //    外壳绽放为高速旋转的巨型伞裙冰锥礼服，第 18 / 34 / 50 刻由内向外射出 3 圈半径递增的 3D 立体晶簇冰锥（每环 100% ATK），
    //    第三圈落地留下一圈短暂冰霜灼寒领域（30% ATK DoT）。
    private void tickCrystallineSkirt(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (st == 18 || st == 34 || st == 50) {
            int ringIdx = (st - 18) / 16;
            double radius = 4.2D + ringIdx * 3.6D;
            int spikes = 6 + ringIdx * 3;
            float spikeHeight = 0.92F + ringIdx * 0.14F;
            this.playSound(SoundEvents.GLASS_BREAK, 1.3F, 1.15F - ringIdx * 0.12F);
            double baseRot = ringIdx * 0.35D;
            for (int k = 0; k < spikes; k++) {
                double ang = baseRot + (Math.PI * 2.0D * k) / spikes;
                double sx = this.getX() + Math.cos(ang) * radius;
                double sz = this.getZ() + Math.sin(ang) * radius;
                double sy = findGroundY(sx, this.getY(), sz);
                HypostasisFxEntity.spawnCryoIceSpike(this.level(), this, new Vec3(sx, sy, sz),
                        2.15F, spikeHeight, scaledRatio(RATIO_SKIRT_RING));
                if (ringIdx == 2 && k % 3 == 0) {
                    HypostasisFxEntity.spawnHazardZone(this.level(), this, HypostasisElement.CRYO,
                            new Vec3(sx, sy, sz), 2.5F, 70, scaledRatio(RATIO_SKIRT_FROST));
                }
            }
        } else if (st >= 70) {
            enterCoreExposureWindow();
        }
    }

    // 3. 冰棱骤雨（Plunging Ice Shards，68刻 = 3.4s）：
    //    四周展开旋转 3D 冰锥护障，第 14 / 24 / 34 / 44 / 54 刻在目标位置降下破土 3D 晶簇冰锥（50% ATK / 次）；
    //    严格还原 Wiki：玩家步入内圈安全区（距本体 <= 4.2 格）不会被追踪冰锥点名！
    private void tickPlungingShards(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (st == 8) {
            this.playSound(SoundEvents.AMETHYST_BLOCK_RESONATE, 1.25F, 1.35F);
        }
        if (st == 14 || st == 24 || st == 34 || st == 44 || st == 54) {
            this.playSound(SoundEvents.GLASS_PLACE, 1.15F, 1.35F);
            Vec3 strikePos = null;
            if (target != null) {
                double horizDist = Math.hypot(target.getX() - this.getX(), target.getZ() - this.getZ());
                if (horizDist > PLUNGING_SAFE_INNER_RADIUS) {
                    Vec3 lead = target.position().add(target.getDeltaMovement().scale(3.5D));
                    double gy = findGroundY(lead.x, target.getY(), lead.z);
                    strikePos = new Vec3(lead.x, gy, lead.z);
                }
            }
            if (strikePos == null) {
                // 目标处于内圈安全区时，追踪冰锥仅落在外圈护障之外
                double ang = this.random.nextDouble() * Math.PI * 2.0D;
                double r = PLUNGING_SAFE_INNER_RADIUS + 2.4D + this.random.nextDouble() * 4.5D;
                double sx = this.getX() + Math.cos(ang) * r;
                double sz = this.getZ() + Math.sin(ang) * r;
                strikePos = new Vec3(sx, findGroundY(sx, this.getY(), sz), sz);
            }
            HypostasisFxEntity.spawnCryoIceSpike(this.level(), this, strikePos,
                    2.15F, 1.05F, scaledRatio(RATIO_PLUNGING_SHARD));
            if (isEnragedPhase()) {
                double ang2 = this.random.nextDouble() * Math.PI * 2.0D;
                double r2 = PLUNGING_SAFE_INNER_RADIUS + 2.0D + this.random.nextDouble() * 6.0D;
                double sx2 = this.getX() + Math.cos(ang2) * r2;
                double sz2 = this.getZ() + Math.sin(ang2) * r2;
                HypostasisFxEntity.spawnCryoIceSpike(this.level(), this,
                        new Vec3(sx2, findGroundY(sx2, this.getY(), sz2), sz2),
                        1.95F, 0.92F, scaledRatio(RATIO_PLUNGING_SHARD));
            }
        } else if (st >= 68) {
            enterCoreExposureWindow();
        }
    }

    // 4. 追踪冰刺（Icespike Shot，56刻 = 2.8s）：
    //    升空展开 8 羽晶冠并【施放期间全程暴露核心】（第 8~46 刻），第 14 / 24 / 34 / 44 刻发射弧线追踪 3D 冰矛（50% ATK）；
    //    闪至无相之冰正下方可利用弧线转弯盲区轻松规避。
    private void tickIcespikeShot(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (target != null && st < 46) {
            faceEntitySmooth(target, 26.0F);
        }
        if (st == 8) {
            this.entityData.set(CORE_EXPOSED, true);
        }
        if ((st == 14 || st == 24 || st == 34 || st == 44) && target != null) {
            fireCurvedIcespikePair(target);
        } else if (st == 46) {
            this.entityData.set(CORE_EXPOSED, false);
        } else if (st >= 56) {
            this.entityData.set(CORE_EXPOSED, false);
            enterCoreExposureWindow();
        }
    }

    private void fireCurvedIcespikePair(LivingEntity target) {
        this.playSound(SoundEvents.GLASS_PLACE, 1.2F, 1.48F);
        float baseYaw = this.getYRot();
        Vec3 side = getForwardFlat().cross(new Vec3(0.0D, 1.0D, 0.0D)).normalize();
        double mult = scaledRatio(RATIO_ICESPIKE_SHOT);
        for (int s : new int[]{-1, 1}) {
            Vec3 muzzle = this.position().add(side.scale(s * 1.45D)).add(0.0D, 2.35D, 0.0D);
            float rad = (baseYaw + s * 22.0F) * Mth.DEG_TO_RAD;
            Vec3 initialDir = new Vec3(-Mth.sin(rad), 0.16D, Mth.cos(rad)).normalize().scale(1.06D);
            // 目标贴近正下方时关闭追踪引导，还原「闪至正下方可规避弧线冰刺」机制
            boolean underBoss = Math.hypot(target.getX() - this.getX(), target.getZ() - this.getZ()) < 2.6D;
            HypostasisFxEntity.spawnProjectile(this.level(), this, HypostasisElement.CRYO,
                    muzzle, initialDir, underBoss ? null : target, mult, 1.05F);
        }
    }

    // 5. 拍掌（Clap，42刻 = 2.1s，低权重近身兜底）：
    //    展开霜晶冰墙，第 18 刻 90 度合掌猛拍（100% ATK）。
    private void tickClap(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (target != null && st < 16) {
            faceEntitySmooth(target, 28.0F);
        }
        if (st == 10) {
            this.playSound(SoundEvents.GLASS_PLACE, 1.2F, 0.9F);
        } else if (st == 18) {
            Vec3 hitCenter = this.position().add(getForwardFlat().scale(2.5D));
            this.playSound(SoundEvents.GLASS_BREAK, 1.45F, 0.82F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.CRYO, hitCenter.add(0.0D, 1.35D, 0.0D), 2.3F);
            dealAreaSkillDamage(hitCenter, 4.5D, scaledRatio(RATIO_CLAP), 0.46D);
        } else if (st >= 42) {
            enterCoreExposureWindow();
        }
    }

    // ==================== 濒死复苏阶段：凛冬之棱（Sternfrost Prism，88 GU 冰盾 + 霜之实） ====================

    private float getMaxRevivalShield() {
        return Math.max(36.0F, this.getMaxHealth() * REVIVAL_SHIELD_HP_RATIO);
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (isInRevivalPhase()) {
            ItemStack s = player.getItemInHand(hand);
            if (s.is(Items.FLINT_AND_STEEL) || s.is(Items.FIRE_CHARGE) || s.is(Items.LAVA_BUCKET)
                    || s.is(ModRegistry.SMOLDERING_PEARL.get())) {
                if (!this.level().isClientSide()) {
                    if (s.is(Items.FLINT_AND_STEEL)) {
                        s.hurtAndBreak(1, player, hand);
                    } else if (!player.getAbilities().instabuild && s.is(Items.FIRE_CHARGE)) {
                        s.shrink(1);
                    }
                    damageRevivalIceShieldRatio(0.18F);
                    player.getCooldowns().addCooldown(s, 12);
                }
                return InteractionResult.SUCCESS;
            }
        }
        return super.mobInteract(player, hand);
    }

    @Override
    protected boolean handleSpecialElementalHit(DamageSource source, float amount, @Nullable HypostasisElement incomingElement) {
        if (isInRevivalPhase()) {
            // 复苏冰护盾破盾前不穿伤本体；火/雷/岩按正常伤害与百分比破盾取高值，非克制攻击按 25% 伤害削盾
            float maxShield = getMaxRevivalShield();
            float shieldDmg;
            if (incomingElement == HypostasisElement.PYRO) {
                shieldDmg = Math.max(amount, maxShield * 0.18F);
            } else if (incomingElement == HypostasisElement.ELECTRO || incomingElement == HypostasisElement.GEO) {
                shieldDmg = Math.max(amount, maxShield * 0.11F);
            } else {
                shieldDmg = amount * 0.25F;
            }
            damageRevivalIceShieldRatio(shieldDmg / maxShield);
            return true;
        }
        return false;
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        boolean result = super.hurtServer(level, source, amount);
        if (result && this.shieldBreakStaggerTicks > 0 && !this.defeatedPermanently) {
            float execThreshold = Math.max(1.0F,
                    this.getMaxHealth() * GenshinHypostasesConfig.REVIVAL_TRIGGER_HEALTH_RATIO.get().floatValue());
            if (this.getHealth() <= execThreshold) {
                finishPermanentDefeat();
            }
        }
        return result;
    }

    @Override
    protected boolean canTriggerRevivalPhase() {
        return this.shieldBreakStaggerTicks <= 0;
    }

    @Override
    protected void startRevivalPhase() {
        this.revivalCyclesTriggered++;
        teleportToArenaCenter();
        this.cryoShieldRatio = 1.0F;
        this.revivalHealTimer = 0;
        this.revivalFruitCooldown = 40;
        this.revivalAttackCooldown = 95;
        this.revivalBarrageAnimTicks = 0;

        // 严格还原 Wiki 递减回血上限：第 1 次 50% / 第 2 次 25% / 第 3 次及以后 10%
        float maxCapRatio = switch (this.revivalCyclesTriggered) {
            case 1 -> 0.50F;
            case 2 -> 0.25F;
            default -> 0.10F;
        };
        this.revivalTargetHealth = Math.max(this.getHealth() + 1.0F, this.getMaxHealth() * maxCapRatio);

        // 复苏阶段持续至护盾被击碎或递减回血回满上限为止
        switchState(STATE_REVIVAL, 1200, "revival_dormant", true, false);
        this.entityData.set(MECHANISM_BAR_RATIO, 1.0F);
        this.playSound(SoundEvents.BEACON_ACTIVATE, 1.35F, 1.15F);
    }

    public void dealFrostFruitLandingSplash(Vec3 pos) {
        dealAreaSkillDamage(pos, 2.4D, scaledRatio(RATIO_FROST_FRUIT_SPLASH), 0.24D);
    }

    public void onStruckByReturnedFrostFruit() {
        if (!isInRevivalPhase()) {
            return;
        }
        // 每颗击回的霜之实削减 42% 复苏冰护盾（3 颗必破盾）
        damageRevivalIceShieldRatio(FROST_FRUIT_SHIELD_BREAK_RATIO);
    }

    private void damageRevivalIceShieldRatio(float ratioDelta) {
        if (ratioDelta <= 0.0F) {
            return;
        }
        this.cryoShieldRatio = Math.max(0.0F, this.cryoShieldRatio - ratioDelta);
        this.entityData.set(MECHANISM_BAR_RATIO, Mth.clamp(this.cryoShieldRatio, 0.0F, 1.0F));
        this.playSound(SoundEvents.GLASS_HIT, 1.0F, 1.15F);
        this.hurtTime = 8;
        if (this.cryoShieldRatio <= 0.001F) {
            shatterRevivalShieldAndStagger();
        }
    }

    // 还原 Wiki：护盾被击破后瘫痪 15 秒并完全暴露核心；瘫痪期血量压至 5% 以下即刻斩杀！
    private void shatterRevivalShieldAndStagger() {
        discardArenaFrostFruits();
        this.revivalBarrageAnimTicks = 0;
        this.shieldBreakStaggerTicks = 300;
        this.entityData.set(MECHANISM_BAR_RATIO, -1.0F);
        this.playSound(SoundEvents.GLASS_BREAK, 1.6F, 0.65F);
        this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 1.1F, 1.25F);
        HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.CRYO, this.position().add(0.0D, 1.3D, 0.0D), 3.0F);
        enterCoreExposureWindow(300);
    }

    private void launchFrostFruitWave() {
        this.playSound(SoundEvents.SNOW_PLACE, 1.3F, 0.9F);
        for (int i = 0; i < 3; i++) {
            double ang = (Math.PI * 2.0D * i) / 3.0D + this.random.nextDouble() * 0.45D;
            double dist = 5.8D + this.random.nextDouble() * 2.0D;
            double fx = this.getX() + Math.cos(ang) * dist;
            double fz = this.getZ() + Math.sin(ang) * dist;
            double fy = findGroundY(fx, this.getY(), fz) + 1.15D;
            CryoFrostFruitEntity fruit = new CryoFrostFruitEntity(ModRegistry.CRYO_FROST_FRUIT.get(), this.level());
            fruit.snapTo(fx, fy, fz, 0.0F, 0.0F);
            fruit.bindOwner(this);
            this.level().addFreshEntity(fruit);
            HypostasisFxEntity.spawnBlinkTrail(this.level(), HypostasisElement.CRYO,
                    this.position().add(0.0D, 1.4D, 0.0D), new Vec3(fx, fy, fz));
        }
    }

    private void discardArenaFrostFruits() {
        List<CryoFrostFruitEntity> fruits = this.level().getEntitiesOfClass(CryoFrostFruitEntity.class,
                this.getBoundingBox().inflate(30.0D), f -> f.isAlive() && f.resolveOwner() == this);
        for (CryoFrostFruitEntity f : fruits) {
            f.discard();
        }
    }

    @Override
    protected void tickRevivalPhase(int stateTick) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y * 0.5D, 0.0D);
        LivingEntity target = this.getTarget();

        // 1. 复苏期近战「冰锥齐射」动画与第 12 刻 360° 立体晶簇冰锥反击（100% ATK）
        if (this.revivalBarrageAnimTicks > 0) {
            this.revivalBarrageAnimTicks--;
            if (this.revivalBarrageAnimTicks == 24) {
                this.playSound(SoundEvents.GLASS_BREAK, 1.4F, 0.95F);
                double gy = findGroundY(this.getX(), this.getY(), this.getZ());
                for (int k = 0; k < 8; k++) {
                    double ang = (Math.PI * 2.0D * k) / 8.0D;
                    double sx = this.getX() + Math.cos(ang) * 4.4D;
                    double sz = this.getZ() + Math.sin(ang) * 4.4D;
                    HypostasisFxEntity.spawnCryoIceSpike(this.level(), this,
                            new Vec3(sx, findGroundY(sx, gy, sz), sz), 2.15F, 1.0F, scaledRatio(RATIO_ICICLE_BARRAGE));
                }
            } else if (this.revivalBarrageAnimTicks == 0) {
                this.entityData.set(ACTIVE_ANIM_KEY, "revival_dormant");
                this.entityData.set(ACTIVE_ANIM_LOOP, true);
            }
        }

        // 2. 周期抛掷霜之实（初始 2 秒，之后每 5 秒抛掷一波，场上不超过 4 枚）
        if (this.revivalFruitCooldown > 0) {
            this.revivalFruitCooldown--;
        } else {
            List<CryoFrostFruitEntity> existing = this.level().getEntitiesOfClass(CryoFrostFruitEntity.class,
                    this.getBoundingBox().inflate(30.0D), f -> f.isAlive() && f.resolveOwner() == this);
            if (existing.size() <= 2) {
                launchFrostFruitWave();
            }
            this.revivalFruitCooldown = 100;
        }

        // 3. 复苏期距离分层反击（近身 0~8m：冰锥齐射；远程 8~30m：追踪冰刺）
        if (this.revivalAttackCooldown > 0) {
            this.revivalAttackCooldown--;
        } else if (target != null && this.revivalBarrageAnimTicks <= 0) {
            double distSqr = this.distanceToSqr(target);
            faceEntitySmooth(target, 180.0F);
            if (distSqr <= 64.0D) {
                this.entityData.set(ACTIVE_ANIM_KEY, "icicle_barrage");
                this.entityData.set(ACTIVE_ANIM_LOOP, false);
                this.revivalBarrageAnimTicks = 36;
                this.revivalAttackCooldown = 95;
            } else if (distSqr <= 900.0D) {
                fireCurvedIcespikePair(target);
                this.revivalAttackCooldown = 80;
            }
        }

        // 4. 严格对照 Wiki 递减回血：每 3 秒（60 刻）回复 5% / 2.5% / 1% 最大生命，回满上限后补射一轮冰刺结束复苏
        this.revivalHealTimer++;
        if (this.revivalHealTimer >= 60) {
            this.revivalHealTimer = 0;
            float stepRatio = switch (this.revivalCyclesTriggered) {
                case 1 -> 0.05F;
                case 2 -> 0.025F;
                default -> 0.01F;
            };
            float nextHp = Math.min(this.revivalTargetHealth, this.getHealth() + this.getMaxHealth() * stepRatio);
            this.setHealth(nextHp);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.CRYO, this.position().add(0.0D, 1.35D, 0.0D), 1.35F);

            if (nextHp >= this.revivalTargetHealth - 0.5F || stateTick >= this.stateMaxTicks) {
                if (target != null) {
                    fireCurvedIcespikePair(target);
                }
                discardArenaFrostFruits();
                this.entityData.set(MECHANISM_BAR_RATIO, -1.0F);
                this.playSound(SoundEvents.BEACON_POWER_SELECT, 1.3F, 1.15F);
                enterGuardCruise(10);
            }
        }
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        output.putInt("RevivalCyclesTriggered", this.revivalCyclesTriggered);
        output.putInt("ShieldBreakStaggerTicks", this.shieldBreakStaggerTicks);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        this.revivalCyclesTriggered = input.getIntOr("RevivalCyclesTriggered", 0);
        this.shieldBreakStaggerTicks = input.getIntOr("ShieldBreakStaggerTicks", 0);
    }
}
