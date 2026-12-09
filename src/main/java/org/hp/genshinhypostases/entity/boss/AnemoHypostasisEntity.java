package org.hp.genshinhypostases.entity.boss;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.hp.genshinhypostases.GenshinHypostasesConfig;
import org.hp.genshinhypostases.HypostasisElement;
import org.hp.genshinhypostases.ModRegistry;
import org.hp.genshinhypostases.entity.AbstractHypostasisEntity;
import org.hp.genshinhypostases.entity.sub.ElementalConstructEntity;
import org.hp.genshinhypostases.entity.sub.HypostasisFxEntity;
import org.jetbrains.annotations.Nullable;

// 无相之风（代号：贝特 Beth）：完整还原原神 7 大标准招式、精确 % ATK 倍率、元素转化与 1:1 动画对拍。
// 招式清单：风蝶俯冲（上升风爆击飞→巨型风刃追击）、真空坍缩（牵引露核持续伤→不可闪避内爆）、拍掌（巨型风壳墙90度合掌）、
// 风陨坠落（全程露核连降3块风陨并留上升风场，收招不露核）、风弹连射（菱形阵吸入连射3发风爆弹）、
// 狂风龙卷（回中螺旋升空召中心龙卷+8道可元素转化游走龙卷）、元素脉冲爆发（穹顶吸收最多3枚元素球释放对应属性全屏冲击波）、
// 复苏阶段「风之重塑」（5%血回中清旧球、召4枚高空风球+风场、限时15秒，每留1球回15%血；吃光4球仍残血复活一次后失去复苏能力）。
public final class AnemoHypostasisEntity extends AbstractHypostasisEntity {
    public static final int STATE_CRYSTALFLY = 10;
    public static final int STATE_VACUUM_STORM = 11;
    public static final int STATE_TORNADO_SUMMON = 12;
    public static final int STATE_ORB_ABSORB_PULSE = 13;
    public static final int STATE_METEORS = 14;
    public static final int STATE_MISSILES = 15;
    public static final int STATE_CLAP = 16;

    // 严格对照《无相系列全招式与动画设计参考》无相之风原版 % ATK 倍率
    private static final double RATIO_CRYSTALFLY_ERUPTION = 1.00D;
    private static final double RATIO_CRYSTALFLY_BLADE = 1.00D;
    private static final double RATIO_VACUUM_DOT = 0.25D;
    private static final double RATIO_VACUUM_IMPLOSION = 1.50D;
    private static final double RATIO_CLAP = 1.00D;
    private static final double RATIO_METEOR = 1.00D;
    private static final double RATIO_MISSILE = 0.75D;
    private static final double RATIO_TORNADO_CENTER = 0.25D;
    private static final double RATIO_TORNADO_OUTER = 0.75D;
    private static final double RATIO_BURST_DOME = 0.10D;
    private static final double RATIO_BURST_WAVE = 1.00D;

    private final List<HypostasisElement> absorbedOrbElements = new ArrayList<>();
    private final Set<UUID> activeRevivalOrbIds = new HashSet<>();
    private final Set<UUID> countedRevivalOrbs = new HashSet<>();
    private int collectedRevivalOrbsTotal = 0;
    private boolean revivalExhausted = false;
    private int lastSkillId = -1;

    public AnemoHypostasisEntity(EntityType<? extends AnemoHypostasisEntity> type, Level level) {
        super(type, level, HypostasisElement.ANEMO);
    }

    @Override
    public HypostasisElement getElement() {
        return HypostasisElement.ANEMO;
    }

    @Override
    public String getModelName() {
        return "anemo_hypostasis";
    }

    @Override
    public Item getTrophyDropItem() {
        return ModRegistry.HURRICANE_SEED.get();
    }

    // 按 Wiki 原版倍率 × 无相之风配置缩放基数换算为统一技能倍率，最终再乘以实体当前基础攻击力与阶段增幅。
    private double scaledRatio(double wikiRatio) {
        return wikiRatio * GenshinHypostasesConfig.ANEMO_WIKI_DAMAGE_SCALE.get();
    }

    @Override
    protected void selectAndStartNextSkill(LivingEntity target, double distSqr) {
        List<ElementalConstructEntity> fieldOrbs = findActiveWindOrbs(30.0D);
        int pick;
        if (!fieldOrbs.isEmpty() && this.lastSkillId != STATE_ORB_ABSORB_PULSE
                && (fieldOrbs.size() >= 2 || this.skillCursor % 2 == 1)) {
            pick = STATE_ORB_ABSORB_PULSE;
        } else if (distSqr <= 42.0D) {
            // 方案 A 权重分配：优先展示风蝶俯冲、真空坍缩、狂风龙卷与天降风陨，拍掌/风弹作低频兜底
            int[] closePool = {
                    STATE_CRYSTALFLY, STATE_VACUUM_STORM, STATE_TORNADO_SUMMON,
                    STATE_METEORS, STATE_CRYSTALFLY, STATE_CLAP, STATE_MISSILES
            };
            pick = closePool[this.skillCursor % closePool.length];
        } else {
            int[] farPool = {
                    STATE_CRYSTALFLY, STATE_METEORS, STATE_TORNADO_SUMMON,
                    STATE_VACUUM_STORM, STATE_CRYSTALFLY, STATE_MISSILES, STATE_CLAP
            };
            pick = farPool[this.skillCursor % farPool.length];
        }
        this.skillCursor++;
        this.lastSkillId = pick;

        switch (pick) {
            case STATE_CRYSTALFLY -> {
                faceEntitySmooth(target, 180.0F);
                switchState(STATE_CRYSTALFLY, 64, "crystalfly", false, false);
            }
            case STATE_VACUUM_STORM -> {
                if (distSqr > 64.0D) {
                    blinkNearTarget(target, 4.2D);
                }
                faceEntitySmooth(target, 180.0F);
                switchState(STATE_VACUUM_STORM, 78, "vacuum", false, false);
            }
            case STATE_CLAP -> {
                if (distSqr > 36.0D) {
                    blinkNearTarget(target, 3.6D);
                }
                faceEntitySmooth(target, 180.0F);
                switchState(STATE_CLAP, 42, "clap", false, false);
            }
            case STATE_METEORS -> {
                faceEntitySmooth(target, 180.0F);
                switchState(STATE_METEORS, 72, "meteors", false, false);
            }
            case STATE_MISSILES -> {
                faceEntitySmooth(target, 180.0F);
                switchState(STATE_MISSILES, 62, "missiles", false, false);
            }
            case STATE_TORNADO_SUMMON -> {
                teleportToArenaCenter();
                switchState(STATE_TORNADO_SUMMON, 84, "tornadoes", false, false);
            }
            default -> {
                this.absorbedOrbElements.clear();
                if (distSqr > 49.0D) {
                    blinkNearTarget(target, 5.5D);
                }
                switchState(STATE_ORB_ABSORB_PULSE, 68, "vacuum_burst", false, false);
            }
        }
    }

    private void blinkNearTarget(LivingEntity target, double idealDist) {
        Vec3 oldPos = this.position().add(0.0D, 1.2D, 0.0D);
        double ang = Math.atan2(this.getZ() - target.getZ(), this.getX() - target.getX())
                + (this.random.nextDouble() - 0.5D) * 0.7D;
        double tx = target.getX() + Math.cos(ang) * idealDist;
        double tz = target.getZ() + Math.sin(ang) * idealDist;
        double ty = findGroundY(tx, target.getY(), tz);
        HypostasisFxEntity.spawnBlinkTrail(this.level(), HypostasisElement.ANEMO, oldPos, new Vec3(tx, ty + 1.2D, tz));
        this.snapTo(tx, ty, tz, this.getYRot(), 0.0F);
        faceEntitySmooth(target, 180.0F);
        this.playSound(SoundEvents.BREEZE_SLIDE, 1.25F, 1.15F);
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
            HypostasisFxEntity.spawnBlinkTrail(this.level(), HypostasisElement.ANEMO, oldPos, new Vec3(cx, cy + 1.2D, cz));
            this.snapTo(cx, cy, cz, this.getYRot(), 0.0F);
            this.playSound(SoundEvents.ENDERMAN_TELEPORT, 1.15F, 1.3F);
        }
    }

    private List<ElementalConstructEntity> findActiveWindOrbs(double radius) {
        return this.level().getEntitiesOfClass(ElementalConstructEntity.class,
                this.getBoundingBox().inflate(radius),
                e -> e.isAlive() && e.getOwnerId() == this.getId()
                        && e.getConstructType() == ElementalConstructEntity.TYPE_ANEMO_WIND_ORB);
    }

    @Override
    protected void tickActiveSkill(int stateId, int st, @Nullable LivingEntity target) {
        switch (stateId) {
            case STATE_CRYSTALFLY -> tickCrystalfly(st, target);
            case STATE_VACUUM_STORM -> tickVacuumStorm(st, target);
            case STATE_CLAP -> tickClap(st, target);
            case STATE_METEORS -> tickMeteors(st, target);
            case STATE_MISSILES -> tickMissiles(st, target);
            case STATE_TORNADO_SUMMON -> tickTornadoSummon(st, target);
            case STATE_ORB_ABSORB_PULSE -> tickOrbAbsorbPulse(st, target);
            default -> enterCoreExposureWindow();
        }
    }

    // 1. 风蝶俯冲（Crystalfly，64刻 = 3.2s）：
    //    第 18 刻振翅下拍在目标脚下引爆上升风爆（100% ATK 并击飞滞空）；
    //    第 39 刻双翼向前横劈放出巨型月牙风刃与宽幅疾风斩波追击（100% ATK）。
    private void tickCrystalfly(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (target != null && (st < 18 || (st >= 24 && st < 38))) {
            faceEntitySmooth(target, 28.0F);
        }
        if (st == 10) {
            this.playSound(SoundEvents.BREEZE_INHALE, 1.25F, 1.15F);
        } else if (st == 18) {
            Vec3 eruptPos = target != null
                    ? new Vec3(target.getX(), findGroundY(target.getX(), target.getY(), target.getZ()), target.getZ())
                    : this.position().add(getForwardFlat().scale(5.5D));
            this.playSound(SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), 1.4F, 0.95F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.ANEMO, eruptPos.add(0.0D, 1.2D, 0.0D), 2.35F);
            HypostasisFxEntity.spawnUpwardWindField(this.level(), eruptPos, 65);
            double r = 3.6D;
            float dmg = computeSkillDamage(scaledRatio(RATIO_CRYSTALFLY_ERUPTION));
            AABB box = new AABB(eruptPos.x - r, eruptPos.y - 0.8D, eruptPos.z - r,
                    eruptPos.x + r, eruptPos.y + 6.0D, eruptPos.z + r);
            for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, box, this::isValidCombatTarget)) {
                double dx = v.getX() - eruptPos.x;
                double dz = v.getZ() - eruptPos.z;
                if (dx * dx + dz * dz <= r * r) {
                    if (inflictHypostasisDamage(v, this, dmg, 0.24D, -dx, -dz)) {
                        // 命中后将目标吹飞滞空，衔接第二段巨型风刃追击
                        v.setDeltaMovement(v.getDeltaMovement().x * 0.5D, 0.66D, v.getDeltaMovement().z * 0.5D);
                        v.hurtMarked = true;
                        v.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 30, 0, true, false));
                    }
                }
            }
        } else if (st == 39) {
            this.playSound(SoundEvents.BREEZE_SHOOT, 1.5F, 0.80F);
            this.playSound(SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), 1.35F, 1.12F);
            Vec3 flatDir = target != null ? horizontalDirTo(target) : getForwardFlat();
            double bladeMult = scaledRatio(RATIO_CRYSTALFLY_BLADE);
            double gy = findGroundY(this.getX(), this.getY(), this.getZ());
            float mainH = 4.8F;
            float sideH = 4.2F;
            Vec3 mainStart = new Vec3(this.getX(), gy, this.getZ()).add(flatDir.scale(1.6D));
            double aimPitchY = 0.0D;
            if (target != null) {
                // 目标滞空或处于风场高空时，计算风刃墙中心指向目标躯干的三维仰角，使主/侧风刃均能追击空中目标
                Vec3 wallMid = mainStart.add(0.0D, mainH * 0.5D, 0.0D);
                Vec3 targetMid = target.position().add(0.0D, target.getBbHeight() * 0.5D, 0.0D);
                double dy = targetMid.y - wallMid.y;
                double horizDist = Math.max(2.5D, Math.hypot(targetMid.x - wallMid.x, targetMid.z - wallMid.z));
                if (dy > 0.45D || dy < -0.65D) {
                    aimPitchY = Mth.clamp(dy / horizDist, -0.42D, 0.74D);
                }
            }
            // 发射主风刃墙（地面目标贴地横推，空中目标带仰角斜向上追击）
            HypostasisFxEntity.spawnWindBladeWall(this.level(), this,
                    mainStart, new Vec3(flatDir.x, aimPitchY, flatDir.z), 0.86D, 5.4F, mainH, 28, bladeMult);
            if (isEnragedPhase()) {
                for (float degOff : new float[]{-24.0F, 24.0F}) {
                    float rad = degOff * Mth.DEG_TO_RAD;
                    double c = Math.cos(rad);
                    double s = Math.sin(rad);
                    Vec3 sideDir = new Vec3(flatDir.x * c - flatDir.z * s, aimPitchY, flatDir.x * s + flatDir.z * c);
                    HypostasisFxEntity.spawnWindBladeWall(this.level(), this,
                            new Vec3(this.getX(), gy, this.getZ()).add(sideDir.x * 1.6D, 0.0D, sideDir.z * 1.6D),
                            sideDir, 0.80D, 3.8F, sideH, 24, bladeMult * 0.75D);
                }
            }
            double sweepY = target != null ? Mth.clamp(target.getY() - 0.5D, this.getY(), this.getY() + 5.0D) : this.getY();
            dealAreaSkillDamage(new Vec3(this.getX() + flatDir.x * 3.2D, sweepY, this.getZ() + flatDir.z * 3.2D),
                    4.4D, bladeMult, 0.42D);
        } else if (st >= 64) {
            enterCoreExposureWindow();
        }
    }

    // 2. 真空坍缩（Vacuum，78刻 = 3.9s）：
    //    第 8~55 刻外壳张开旋转吸风环并【暴露核心】，强牵引周围玩家且每 12 刻造成 25% ATK 风伤；
    //    第 56 刻合拢锁核，第 60 刻触发 150% ATK 极高威力内爆（穿透短暂无敌帧），同时留上升风场与风晶球。
    private void tickVacuumStorm(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (st == 8) {
            this.entityData.set(CORE_EXPOSED, true);
            this.playSound(SoundEvents.BREEZE_INHALE, 1.45F, 0.82F);
        }
        if (st >= 8 && st <= 55) {
            AABB pullBox = this.getBoundingBox().inflate(15.5D, 5.5D, 15.5D);
            double pullPower = isEnragedPhase() ? 0.175D : 0.145D;
            for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, pullBox, this::isValidCombatTarget)) {
                Vec3 toCenter = this.position().subtract(v.position());
                double dist = Math.hypot(toCenter.x, toCenter.z);
                if (dist > 1.35D && dist <= 15.5D) {
                    Vec3 pull = new Vec3(toCenter.x, 0.0D, toCenter.z).normalize().scale(pullPower);
                    v.setDeltaMovement(v.getDeltaMovement().add(pull));
                    v.hurtMarked = true;
                }
            }
            if (st == 16 || st == 28 || st == 40 || st == 52) {
                dealAreaSkillDamage(this.position(), 7.8D, scaledRatio(RATIO_VACUUM_DOT), 0.10D);
            }
        } else if (st == 56) {
            this.entityData.set(CORE_EXPOSED, false);
            this.playSound(SoundEvents.AMETHYST_BLOCK_HIT, 1.3F, 0.72F);
        } else if (st == 60) {
            double gy = findGroundY(this.getX(), this.getY(), this.getZ());
            this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 1.35F, 1.15F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.ANEMO, this.position().add(0.0D, 1.35D, 0.0D), 3.1F);
            // 还原 Wiki：终结内爆 150% ATK 无法通过短暂冲刺无敌帧免疫
            float implosionDmg = computeSkillDamage(scaledRatio(RATIO_VACUUM_IMPLOSION));
            double r = 8.4D;
            AABB box = new AABB(getX() - r, getY() - 1.5D, getZ() - r, getX() + r, getY() + 4.5D, getZ() + r);
            for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, box, this::isValidCombatTarget)) {
                double dx = v.getX() - getX();
                double dz = v.getZ() - getZ();
                if (dx * dx + dz * dz <= r * r) {
                    inflictElementalHypostasisDamage(v, this, implosionDmg, 0.50D, -dx, -dz, HypostasisElement.ANEMO, true);
                }
            }
            HypostasisFxEntity.spawnExpandingWave(this.level(), this, HypostasisElement.ANEMO,
                    new Vec3(this.getX(), gy, this.getZ()), 14.5F, scaledRatio(RATIO_VACUUM_DOT * 2.0D));
            HypostasisFxEntity.spawnUpwardWindField(this.level(), new Vec3(this.getX(), gy, this.getZ()), 200);
            ElementalConstructEntity.spawnAnemoWindOrb(this.level(), this,
                    new Vec3(this.getX(), gy + 4.0D, this.getZ()), 240, HypostasisElement.ANEMO);
        } else if (st >= 78) {
            this.entityData.set(CORE_EXPOSED, false);
            enterCoreExposureWindow();
        }
    }

    // 3. 拍掌（Clap，42刻 = 2.1s）：
    //    外壳展开放大为巨型风壳墙，第 18 刻极速 90 度向前合掌夹击（100% ATK）。
    private void tickClap(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (target != null && st < 16) {
            faceEntitySmooth(target, 30.0F);
        }
        if (st == 10) {
            this.playSound(SoundEvents.BREEZE_INHALE, 1.2F, 1.05F);
        } else if (st == 18) {
            Vec3 hitCenter = this.position().add(getForwardFlat().scale(2.5D));
            this.playSound(SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), 1.45F, 0.85F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.ANEMO, hitCenter.add(0.0D, 1.35D, 0.0D), 2.3F);
            dealAreaSkillDamage(hitCenter, 4.6D, scaledRatio(RATIO_CLAP), 0.48D);
        } else if (st >= 42) {
            enterCoreExposureWindow();
        }
    }

    // 4. 风陨坠落（Meteors，72刻 = 3.6s）：
    //    第 6~57 刻【全程暴露核心】；分 3 波将外壳抛射上空并连续砸落 3 块真实旋转下坠的 3D 巨型风壳方块（100% ATK × 3），
    //    每块砸地崩碎并自动在陨坑留下一道上升风场；严格还原 Wiki：招式结束后外壳直接闭合，不进入额外露核窗口。
    private void tickMeteors(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (target != null && st < 52) {
            faceEntitySmooth(target, 16.0F);
        }
        if (st == 6) {
            this.entityData.set(CORE_EXPOSED, true);
            this.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.15F, 1.35F);
        }
        if (st == 8 || st == 24 || st == 40) {
            int wave = (st - 8) / 16;
            Vec3 drop = target != null
                    ? new Vec3(target.getX(), findGroundY(target.getX(), target.getY(), target.getZ()), target.getZ())
                    : this.position().add(getForwardFlat().scale(5.0D + wave * 2.5D));
            this.playSound(SoundEvents.BREEZE_SHOOT, 1.25F, 0.9F + wave * 0.1F);
            HypostasisFxEntity.spawnFallingShellMeteor(this.level(), this, HypostasisElement.ANEMO,
                    drop, 3.1F, 2.05F, scaledRatio(RATIO_METEOR), true);
        }
        if (st == 58) {
            this.entityData.set(CORE_EXPOSED, false);
            this.playSound(SoundEvents.AMETHYST_BLOCK_HIT, 1.15F, 0.85F);
        } else if (st >= 72) {
            this.entityData.set(CORE_EXPOSED, false);
            enterGuardCruise(GenshinHypostasesConfig.COMBO_CHAIN_GAP_TICKS.get());
        }
    }

    // 5. 风弹连射（Missiles，62刻 = 3.1s）：
    //    升空排成竖直菱形阵，先后于第 18 / 30 / 42 刻将壳块吸入核心并压缩轰出 3 发高威风爆弹（75% ATK × 3）。
    private void tickMissiles(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (target != null && st < 46) {
            faceEntitySmooth(target, 28.0F);
        }
        if (st == 18 || st == 30 || st == 42) {
            this.playSound(SoundEvents.BREEZE_SHOOT, 1.4F, 1.05F + (st - 18) * 0.01F);
            Vec3 muzzle = this.position().add(0.0D, 2.2D, 0.0D);
            Vec3 dir = target != null
                    ? target.getEyePosition().subtract(muzzle).normalize()
                    : getForwardFlat();
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.ANEMO, muzzle, 1.35F);
            HypostasisFxEntity.spawnProjectile(this.level(), this, HypostasisElement.ANEMO,
                    muzzle, dir.scale(1.22D), target, scaledRatio(RATIO_MISSILE), 1.45F);
        } else if (st >= 62) {
            enterCoreExposureWindow();
        }
    }

    // 6. 狂风龙卷（Tornadoes，84刻 = 4.2s）：
    //    瞬移回场地中央螺旋升空，正下方持续卷起中心龙卷（25% ATK），并依次向八方放出 8 道游走龙卷（75% ATK）。
    //    每道龙卷接触火/水/雷/冰将发生元素转化，结束后在高空留下对应属性元素球与上升风场。
    private void tickTornadoSummon(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (st == 16) {
            double gy = findGroundY(this.getX(), this.getY(), this.getZ());
            this.playSound(SoundEvents.BREEZE_IDLE_AIR, 1.45F, 0.85F);
            HypostasisFxEntity.spawnUpwardWindField(this.level(), new Vec3(this.getX(), gy, this.getZ()), 72);
        }
        if (st >= 20 && st <= 60 && st % 10 == 0) {
            dealAreaSkillDamage(this.position(), 3.9D, scaledRatio(RATIO_TORNADO_CENTER), 0.20D);
        }
        if (st >= 18 && st <= 60 && (st - 18) % 6 == 0) {
            int idx = (st - 18) / 6;
            double ang = (Math.PI * 2.0D * idx) / 8.0D + (this.random.nextDouble() - 0.5D) * 0.25D;
            double sx = this.getX() + Math.cos(ang) * 3.8D;
            double sz = this.getZ() + Math.sin(ang) * 3.8D;
            double sy = findGroundY(sx, this.getY(), sz);
            double driftAng = ang + (idx % 2 == 0 ? 0.45D : -0.45D);
            Vec3 drift = new Vec3(Math.cos(driftAng), 0.0D, Math.sin(driftAng)).scale(0.175D);
            this.playSound(SoundEvents.BREEZE_IDLE_AIR, 1.15F, 0.92F + idx * 0.03F);
            HypostasisFxEntity.spawnMovingTornado(this.level(), this, HypostasisElement.ANEMO,
                    new Vec3(sx, sy, sz), drift, 112, scaledRatio(RATIO_TORNADO_OUTER));
        } else if (st >= 84) {
            enterCoreExposureWindow();
        }
    }

    // 7. 元素脉冲爆发（Vacuum Burst，68刻 = 3.4s）：
    //    高速旋转外壳穹顶（接触 10% ATK），第 14 刻随机吸收场上最多 3 枚元素球，
    //    于第 24 / 38 / 52 刻逐发释放对应被吸收元素属性的全屏冲击波（100% ATK）。
    private void tickOrbAbsorbPulse(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (st >= 12 && st <= 56 && st % 10 == 2) {
            dealAreaSkillDamage(this.position(), 2.9D, scaledRatio(RATIO_BURST_DOME), 0.16D);
        }
        if (st == 14) {
            this.absorbedOrbElements.clear();
            List<ElementalConstructEntity> orbs = findActiveWindOrbs(32.0D);
            for (ElementalConstructEntity orb : orbs) {
                HypostasisElement orbEl = orb.getInfusedElement();
                HypostasisFxEntity.spawnBlinkTrail(this.level(), orbEl, orb.position(), this.position().add(0.0D, 1.4D, 0.0D));
                this.absorbedOrbElements.add(orbEl);
                orb.discard();
                if (this.absorbedOrbElements.size() >= 3) {
                    break;
                }
            }
            if (this.absorbedOrbElements.isEmpty()) {
                this.absorbedOrbElements.add(HypostasisElement.ANEMO);
            }
            this.playSound(SoundEvents.BEACON_POWER_SELECT, 1.3F, 1.35F);
        } else if (st == 24 || st == 38 || st == 52) {
            int pulseIdx = (st - 24) / 14;
            if (pulseIdx < this.absorbedOrbElements.size()) {
                HypostasisElement pulseEl = this.absorbedOrbElements.get(pulseIdx);
                double gy = findGroundY(this.getX(), this.getY(), this.getZ());
                this.playSound(SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), 1.35F, 0.98F + pulseIdx * 0.08F);
                HypostasisFxEntity.spawnBurst(this.level(), pulseEl, this.position().add(0.0D, 1.4D, 0.0D), 2.35F);
                HypostasisFxEntity.spawnExpandingWave(this.level(), this, pulseEl,
                        new Vec3(this.getX(), gy, this.getZ()), 17.5F, scaledRatio(RATIO_BURST_WAVE));
            }
        } else if (st >= 68) {
            enterCoreExposureWindow();
        }
    }

    // ==================== 濒死复苏阶段：风之重塑（Second Wind） ====================

    @Override
    protected boolean canTriggerRevivalPhase() {
        return !this.revivalExhausted;
    }

    @Override
    protected void startRevivalPhase() {
        // 严格对照 Wiki：进入复苏阶段时先瞬移回场地中央并清除场上所有旧有残留元素球
        teleportToArenaCenter();
        for (ElementalConstructEntity oldOrb : findActiveWindOrbs(38.0D)) {
            oldOrb.discard();
        }
        this.activeRevivalOrbIds.clear();

        int remaining = Math.max(1, 4 - this.collectedRevivalOrbsTotal);
        int dur = GenshinHypostasesConfig.REVIVAL_DURATION_TICKS.get();
        switchState(STATE_REVIVAL, dur, "revival_dormant", true, false);
        this.entityData.set(MECHANISM_BAR_RATIO, remaining / 4.0F);
        this.playSound(SoundEvents.BREEZE_INHALE, 1.45F, 1.1F);

        double centerGy = findGroundY(this.getX(), this.getY(), this.getZ());
        HypostasisFxEntity.spawnUpwardWindField(this.level(), new Vec3(this.getX(), centerGy, this.getZ()), dur);

        for (int i = 0; i < remaining; i++) {
            double ang = (Math.PI * 2.0D * i) / remaining + 0.35D;
            double ox = this.getX() + Math.cos(ang) * 7.2D;
            double oz = this.getZ() + Math.sin(ang) * 7.2D;
            double gy = findGroundY(ox, this.getY(), oz);
            HypostasisFxEntity.spawnUpwardWindField(this.level(), new Vec3(ox, gy, oz), dur);
            ElementalConstructEntity orb = ElementalConstructEntity.spawnAnemoWindOrb(
                    this.level(), this, new Vec3(ox, gy + 4.3D, oz), dur + 15, HypostasisElement.ANEMO);
            this.activeRevivalOrbIds.add(orb.getUUID());
        }
    }

    public void onWindOrbCollectedByPlayer(UUID orbUuid) {
        if (!isInRevivalPhase() || !this.activeRevivalOrbIds.remove(orbUuid) || !this.countedRevivalOrbs.add(orbUuid)) {
            return;
        }
        this.collectedRevivalOrbsTotal = Math.min(4, this.collectedRevivalOrbsTotal + 1);
        int left = 4 - this.collectedRevivalOrbsTotal;
        this.entityData.set(MECHANISM_BAR_RATIO, left / 4.0F);
        if (left <= 0) {
            completeRevivalExhaustedLowHp();
        }
    }

    // 还原无相之风独有机制：即便吃光全部 4 枚风晶球，本体仍会以极低血量（10% Max HP）复活一次，但彻底失去复苏能力。
    private void completeRevivalExhaustedLowHp() {
        for (ElementalConstructEntity orb : findActiveWindOrbs(38.0D)) {
            orb.discard();
        }
        this.activeRevivalOrbIds.clear();
        this.revivalExhausted = true;
        this.entityData.set(MECHANISM_BAR_RATIO, -1.0F);
        this.setHealth(Math.max(10.0F, this.getMaxHealth() * 0.10F));
        this.playSound(SoundEvents.AMETHYST_CLUSTER_BREAK, 1.35F, 0.9F);
        HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.ANEMO, this.position().add(0.0D, 1.3D, 0.0D), 2.2F);
        enterCoreExposureWindow(60);
    }

    @Override
    protected void tickRevivalPhase(int stateTick) {
        this.setDeltaMovement(0.0D, 0.0D, 0.0D);
        if (stateTick >= this.stateMaxTicks) {
            List<ElementalConstructEntity> leftOrbs = findActiveWindOrbs(38.0D);
            int surviving = 0;
            for (ElementalConstructEntity orb : leftOrbs) {
                if (this.activeRevivalOrbIds.contains(orb.getUUID())) {
                    surviving++;
                }
                HypostasisFxEntity.spawnBlinkTrail(this.level(), HypostasisElement.ANEMO,
                        orb.position(), this.position().add(0.0D, 1.3D, 0.0D));
                orb.discard();
            }
            this.activeRevivalOrbIds.clear();
            if (surviving <= 0 || this.collectedRevivalOrbsTotal >= 4) {
                completeRevivalExhaustedLowHp();
            } else {
                // 每吸收 1 枚残留复苏风球回复 15% 最大生命值
                float healTarget = Math.max(20.0F, this.getMaxHealth() * (0.15F * surviving));
                this.setHealth(Math.min(this.getMaxHealth(), healTarget));
                this.entityData.set(MECHANISM_BAR_RATIO, -1.0F);
                this.playSound(SoundEvents.BEACON_POWER_SELECT, 1.35F, 1.2F);
                HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.ANEMO, this.position().add(0.0D, 1.3D, 0.0D), 2.4F);
                enterGuardCruise(10);
            }
        }
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        output.putInt("CollectedRevivalOrbsTotal", this.collectedRevivalOrbsTotal);
        output.putBoolean("RevivalExhausted", this.revivalExhausted);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        this.collectedRevivalOrbsTotal = input.getIntOr("CollectedRevivalOrbsTotal", 0);
        this.revivalExhausted = input.getBooleanOr("RevivalExhausted", false);
    }
}
