package org.hp.genshinhypostases.entity.boss;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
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
import org.hp.genshinhypostases.entity.sub.BasaltPillarEntity;
import org.hp.genshinhypostases.entity.sub.ElementalConstructEntity;
import org.hp.genshinhypostases.entity.sub.HypostasisFxEntity;
import org.jetbrains.annotations.Nullable;

// 无相之岩（代号：基末尔 Gimel）：完整还原原神 8 大标准招式、精确 % ATK 倍率、玄岩柱战术循环与 1:1 动画对拍。
// 招式清单：玄岩之柱（开场必用，大三角形 4 根 24 GU 岩柱，4 柱全毁地面出招 5 次后重招）、岩弹齐射（菱形阵 25% 岩伤，柱顶可远程击核，命中岩柱削韧）、
// 岩印镇压（石碑甲板 100% 岩伤破印岩柱）、柱顶震波（100% 不可闪避单发震波）、地脉共振（全柱 100% 不可闪避脉冲 + 3 GU 护盾晶石）、
// 重锤砸地（仅地面，150% 重锤 + 前方 3 道 50% 岩波）、拍掌（仅地面，100% 巨墙合掌）、陨石岩雨（仅地面，25% 碎石雨 + 75% 巨石块）、
// 复苏阶段「大地复苏」（5% 血回中召 3 根 8 GU 复苏柱，15 秒内每留 1/2/3 根回 15%/35%/50% 血，复活立刻接玄岩之柱）。
public final class GeoHypostasisEntity extends AbstractHypostasisEntity {
    public static final int STATE_PILLAR_GATLING = 10;
    public static final int STATE_ROCK_HAMMER = 11;
    public static final int STATE_SHOCKWAVE = 12;
    public static final int STATE_HIGH_RESONANCE = 13;
    public static final int STATE_SUMMON_PILLARS = 14;
    public static final int STATE_STONE_SEAL = 15;
    public static final int STATE_CLAP = 16;
    public static final int STATE_RAIN_OF_ROCKS = 17;

    // 严格对照《无相系列全招式与动画设计参考》无相之岩原版 % ATK 倍率与玄岩柱护盾基准
    private static final double RATIO_STONE_PELLET = 0.25D;
    private static final double RATIO_STONE_SEAL = 1.00D;
    private static final double RATIO_SHOCKWAVE = 1.00D;
    private static final double RATIO_TREMORS = 1.00D;
    private static final double RATIO_HAMMER_BODY = 1.50D;
    private static final double RATIO_HAMMER_WAVE = 0.50D;
    private static final double RATIO_CLAP = 1.00D;
    private static final double RATIO_RAIN_PEBBLE = 0.25D;
    private static final double RATIO_RAIN_BOULDER = 0.75D;

    // 战斗玄岩柱 24 GU（72 耐久）与复苏岩柱 8 GU（24 耐久），严格保持 3:1 破柱强度比例
    private static final float COMBAT_PILLAR_DURABILITY = 72.0F;
    private static final float REVIVAL_PILLAR_DURABILITY = 24.0F;
    private static final int GROUND_SKILLS_BEFORE_RESUMMON = 5;

    private int perchedPillarId = -1;
    private boolean forceSummonPillarsNext = true;
    private int groundSkillsSincePillarsCleared = 0;
    private int destroyedRevivalPillarsTotal = 0;
    private final Set<UUID> countedRevivalPillars = new HashSet<>();

    public GeoHypostasisEntity(EntityType<? extends GeoHypostasisEntity> type, Level level) {
        super(type, level, HypostasisElement.GEO);
    }

    @Override
    public HypostasisElement getElement() {
        return HypostasisElement.GEO;
    }

    @Override
    public String getModelName() {
        return "geo_hypostasis";
    }

    @Override
    public Item getTrophyDropItem() {
        return ModRegistry.BASALT_PILLAR.get();
    }

    // 按 Wiki 原版倍率 × 无相之岩配置倍率缩放系数换算为统一技能倍率，最终再乘以实体当前基础攻击力与阶段增幅。
    private double scaledRatio(double wikiRatio) {
        return wikiRatio * GenshinHypostasesConfig.GEO_WIKI_DAMAGE_SCALE.get();
    }

    @Override
    protected boolean shouldApproachTargetInCruise() {
        return resolvePerchedPillar() == null;
    }

    @Nullable
    private BasaltPillarEntity resolvePerchedPillar() {
        if (this.perchedPillarId < 0) {
            return null;
        }
        Entity e = this.level().getEntity(this.perchedPillarId);
        return (e instanceof BasaltPillarEntity p && p.isAlive() && !p.isRevivalPillar()) ? p : null;
    }

    private List<BasaltPillarEntity> findArenaPillars(boolean revivalOnly) {
        return this.level().getEntitiesOfClass(BasaltPillarEntity.class,
                this.getBoundingBox().inflate(30.0D),
                p -> p.isAlive() && p.resolveOwner() == this && p.isRevivalPillar() == revivalOnly);
    }

    private void clearPerch() {
        this.perchedPillarId = -1;
        this.setNoGravity(false);
    }

    private void perchOnPillar(BasaltPillarEntity pillar) {
        Vec3 old = this.position().add(0.0D, 1.15D, 0.0D);
        this.perchedPillarId = pillar.getId();
        this.setNoGravity(true);
        this.setDeltaMovement(Vec3.ZERO);
        this.moveTo(pillar.getX(), pillar.getY() + 2.78D, pillar.getZ(), this.getYRot(), 0.0F);
        HypostasisFxEntity.spawnBlinkTrail(this.level(), HypostasisElement.GEO, old, this.position().add(0.0D, 1.15D, 0.0D));
        this.playSound(SoundEvents.AMETHYST_BLOCK_RESONATE, 1.2F, 0.88F);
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
            HypostasisFxEntity.spawnBlinkTrail(this.level(), HypostasisElement.GEO, oldPos, new Vec3(cx, cy + 1.2D, cz));
            this.moveTo(cx, cy, cz, this.getYRot(), 0.0F);
            this.playSound(SoundEvents.ENDERMAN_TELEPORT, 1.15F, 0.95F);
        }
    }

    private void blinkNearTarget(LivingEntity target, double idealDist) {
        Vec3 old = this.position().add(0.0D, 1.15D, 0.0D);
        clearPerch();
        Vec3 offset = horizontalDirTo(target).scale(-idealDist);
        double tx = target.getX() + offset.x;
        double tz = target.getZ() + offset.z;
        double ty = findGroundY(tx, target.getY(), tz);
        this.moveTo(tx, ty, tz, this.getYRot(), 0.0F);
        faceEntitySmooth(target, 180.0F);
        HypostasisFxEntity.spawnBlinkTrail(this.level(), HypostasisElement.GEO, old, this.position().add(0.0D, 1.15D, 0.0D));
        this.playSound(SoundEvents.ENDERMAN_TELEPORT, 1.15F, 0.9F);
    }

    @Override
    public void tick() {
        if (!this.level().isClientSide && !isInRevivalPhase()) {
            BasaltPillarEntity perched = resolvePerchedPillar();
            int sid = getStateId();
            boolean isGroundOnlyState = sid == STATE_ROCK_HAMMER || sid == STATE_CLAP
                    || sid == STATE_RAIN_OF_ROCKS || sid == STATE_SUMMON_PILLARS || sid == STATE_CORE_EXPOSE;
            if (perched != null && !isGroundOnlyState) {
                this.setNoGravity(true);
                this.setDeltaMovement(Vec3.ZERO);
                this.setPos(perched.getX(), perched.getY() + 2.78D, perched.getZ());
            } else if (this.perchedPillarId >= 0 && perched == null) {
                clearPerch();
            }
        }
        super.tick();
    }

    // 玩家拆毁玄岩柱触发主动破招或复苏结算
    public void onBasaltPillarCollapsed(BasaltPillarEntity pillar) {
        if (pillar.isRevivalPillar()) {
            if (isInRevivalPhase() && this.countedRevivalPillars.add(pillar.getUUID())) {
                this.destroyedRevivalPillarsTotal = Math.min(3, this.destroyedRevivalPillarsTotal + 1);
                int left = 3 - this.destroyedRevivalPillarsTotal;
                this.entityData.set(MECHANISM_BAR_RATIO, left / 3.0F);
                if (left <= 0) {
                    finishPermanentDefeat();
                }
            }
            return;
        }

        if (pillar.getId() == this.perchedPillarId && !isInRevivalPhase()) {
            for (BasaltPillarEntity other : findArenaPillars(false)) {
                other.setResonating(false);
            }
            clearPerch();
            double gy = findGroundY(pillar.getX(), pillar.getY(), pillar.getZ());
            this.setPos(pillar.getX(), gy, pillar.getZ());
            this.playSound(SoundEvents.ANVIL_LAND, 1.3F, 0.72F);
            broadcastHintToPlayers(Component.translatable("message.genshin_hypostases.geo_pillar_knockdown")
                    .withStyle(HypostasisElement.GEO.chatColor));
            // 拆毁全部 4 柱后重置地面 5 招计数器
            if (findArenaPillars(false).size() <= 1) {
                this.groundSkillsSincePillarsCleared = 0;
            }
            enterCoreExposureWindow(115);
        }
    }

    @Override
    protected void selectAndStartNextSkill(LivingEntity target, double distSqr) {
        List<BasaltPillarEntity> activePillars = findArenaPillars(false);

        // 开场必用 / 复活后立刻用 / 4 柱全毁且地面已出招 5 次后重招玄岩之柱
        if (activePillars.isEmpty() && (this.forceSummonPillarsNext || this.groundSkillsSincePillarsCleared >= GROUND_SKILLS_BEFORE_RESUMMON)) {
            this.forceSummonPillarsNext = false;
            this.groundSkillsSincePillarsCleared = 0;
            clearPerch();
            teleportToArenaCenter();
            switchState(STATE_SUMMON_PILLARS, 48, "summon_pillars", false, false);
            return;
        }

        int pick;
        if (!activePillars.isEmpty()) {
            // 有玄岩柱在场时，在各柱顶间瞬移切换并施放柱顶招式
            BasaltPillarEntity curPerch = resolvePerchedPillar();
            if (curPerch == null) {
                perchOnPillar(activePillars.get(this.random.nextInt(activePillars.size())));
            } else if (activePillars.size() > 1 && this.random.nextFloat() < 0.55F) {
                List<BasaltPillarEntity> others = new ArrayList<>();
                for (BasaltPillarEntity p : activePillars) {
                    if (p.getId() != curPerch.getId()) {
                        others.add(p);
                    }
                }
                if (!others.isEmpty()) {
                    perchOnPillar(others.get(this.random.nextInt(others.size())));
                }
            }
            int[] pillarPool = {
                    STATE_PILLAR_GATLING, STATE_STONE_SEAL, STATE_SHOCKWAVE,
                    STATE_HIGH_RESONANCE, STATE_PILLAR_GATLING, STATE_STONE_SEAL
            };
            pick = pillarPool[this.skillCursor % pillarPool.length];
        } else {
            // 4 根玄岩柱全部被毁后的纯地面连招（5 招后重新召唤玄岩之柱）
            clearPerch();
            this.groundSkillsSincePillarsCleared++;
            int[] groundPool = distSqr <= 42.0D
                    ? new int[]{STATE_ROCK_HAMMER, STATE_RAIN_OF_ROCKS, STATE_STONE_SEAL, STATE_ROCK_HAMMER, STATE_CLAP}
                    : new int[]{STATE_RAIN_OF_ROCKS, STATE_ROCK_HAMMER, STATE_STONE_SEAL, STATE_PILLAR_GATLING, STATE_CLAP};
            pick = groundPool[this.skillCursor % groundPool.length];
        }
        this.skillCursor++;

        switch (pick) {
            case STATE_PILLAR_GATLING -> {
                faceEntitySmooth(target, 180.0F);
                switchState(STATE_PILLAR_GATLING, 64, "stone_pellets", false, false);
            }
            case STATE_STONE_SEAL -> {
                faceEntitySmooth(target, 180.0F);
                switchState(STATE_STONE_SEAL, 52, "stone_seal", false, false);
            }
            case STATE_SHOCKWAVE -> {
                BasaltPillarEntity perched = resolvePerchedPillar();
                if (perched != null) {
                    perched.setResonating(true);
                }
                switchState(STATE_SHOCKWAVE, 46, "shockwave", false, false);
            }
            case STATE_HIGH_RESONANCE -> {
                for (BasaltPillarEntity p : activePillars) {
                    p.setResonating(true);
                }
                switchState(STATE_HIGH_RESONANCE, 98, "high_resonance", false, false);
            }
            case STATE_ROCK_HAMMER -> {
                faceEntitySmooth(target, 180.0F);
                switchState(STATE_ROCK_HAMMER, 52, "hammerfall", false, false);
            }
            case STATE_CLAP -> {
                if (distSqr > 36.0D) {
                    blinkNearTarget(target, 3.4D);
                }
                faceEntitySmooth(target, 180.0F);
                switchState(STATE_CLAP, 48, "clap", false, false);
            }
            default -> {
                faceEntitySmooth(target, 180.0F);
                switchState(STATE_RAIN_OF_ROCKS, 70, "rain_of_rocks", false, false);
            }
        }
    }

    @Override
    protected void tickActiveSkill(int stateId, int st, @Nullable LivingEntity target) {
        switch (stateId) {
            case STATE_SUMMON_PILLARS -> tickSummonPillars(st);
            case STATE_PILLAR_GATLING -> tickStonePellets(st, target);
            case STATE_STONE_SEAL -> tickStoneSeal(st, target);
            case STATE_SHOCKWAVE -> tickShockwave(st);
            case STATE_HIGH_RESONANCE -> tickHighResonance(st, target);
            case STATE_ROCK_HAMMER -> tickHammerfall(st, target);
            case STATE_CLAP -> tickClap(st, target);
            case STATE_RAIN_OF_ROCKS -> tickRainOfRocks(st, target);
            default -> enterCoreExposureWindow();
        }
    }

    // 1. 玄岩之柱（Summon Pillars，48刻 = 2.4s）：
    //    第 18 刻压地升起大三角形 + 中心共 4 根 24 GU 玄岩柱，第 36 刻瞬移栖息至首根岩柱柱顶。
    private void tickSummonPillars(int st) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (st == 18) {
            double cx = this.arenaHomePos != null ? this.arenaHomePos.getX() + 0.5D : this.getX();
            double cz = this.arenaHomePos != null ? this.arenaHomePos.getZ() + 0.5D : this.getZ();
            double refY = this.arenaHomePos != null ? this.arenaHomePos.getY() : this.getY();
            this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 1.25F, 0.75F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.GEO, new Vec3(cx, refY + 1.0D, cz), 2.5F);
            double[][] offsets = {
                    {0.0D, 0.0D},
                    {0.0D, -8.2D},
                    {7.2D, 4.6D},
                    {-7.2D, 4.6D}
            };
            for (double[] off : offsets) {
                double px = cx + off[0];
                double pz = cz + off[1];
                double py = findGroundY(px, refY, pz);
                BasaltPillarEntity p = new BasaltPillarEntity(ModRegistry.GEO_BASALT_PILLAR.get(), this.level());
                p.moveTo(px, py, pz, 0.0F, 0.0F);
                p.bindOwner(this, false, COMBAT_PILLAR_DURABILITY);
                this.level().addFreshEntity(p);
                HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.GEO, new Vec3(px, py + 0.8D, pz), 1.4F);
            }
        } else if (st == 36) {
            List<BasaltPillarEntity> pillars = findArenaPillars(false);
            if (!pillars.isEmpty()) {
                perchOnPillar(pillars.getFirst());
            }
        } else if (st >= 48) {
            enterGuardCruise(10);
        }
    }

    // 2. 岩弹齐射（Stone Pellets，64刻 = 3.2s）：
    //    竖直菱形阵连续发射 25% ATK 岩弹（每 4 刻齐射）；柱顶施放期间核心可被远程命中；命中玄岩柱时削减柱体耐久。
    private void tickStonePellets(int st, @Nullable LivingEntity target) {
        if (target != null) {
            faceEntitySmooth(target, 30.0F);
        }
        boolean perched = resolvePerchedPillar() != null;
        if (st == 10 && perched) {
            this.entityData.set(CORE_EXPOSED, true);
        }
        if (st >= 12 && st <= 52 && st % 4 == 0 && target != null) {
            this.playSound(SoundEvents.STONE_BREAK, 1.0F, 1.32F);
            Vec3 side = getForwardFlat().cross(new Vec3(0.0D, 1.0D, 0.0D)).normalize();
            int[] lanes = isEnragedPhase() ? new int[]{-1, 1} : new int[]{((st / 4) % 2 == 0) ? -1 : 1};
            for (int lane : lanes) {
                Vec3 muzzle = this.position().add(side.scale(lane * 0.82D)).add(0.0D, 1.55D, 0.0D);
                Vec3 lead = target.getEyePosition().add(target.getDeltaMovement().scale(3.5D));
                Vec3 aim = lead.subtract(muzzle).normalize().scale(1.22D);
                HypostasisFxEntity.spawnProjectile(this.level(), this, HypostasisElement.GEO,
                        muzzle, aim, null, scaledRatio(RATIO_STONE_PELLET), 1.05F);
            }
        } else if (st == 54) {
            this.entityData.set(CORE_EXPOSED, false);
        } else if (st >= 64) {
            this.entityData.set(CORE_EXPOSED, false);
            if (perched) {
                enterGuardCruise(12);
            } else {
                enterCoreExposureWindow();
            }
        }
    }

    // 3. 岩印镇压（Stone Seal，52刻 = 2.6s）：
    //    变形为巨型水平石碑甲板，第 12 刻在玩家脚下刻出古岩法阵，第 24 刻破土顶出 3D 金纹巨型石碑岩柱（100% ATK）。
    private void tickStoneSeal(int st, @Nullable LivingEntity target) {
        if (target != null && st < 20) {
            faceEntitySmooth(target, 24.0F);
        }
        if (st == 12 && target != null) {
            double gy = findGroundY(target.getX(), target.getY(), target.getZ());
            this.playSound(SoundEvents.AMETHYST_BLOCK_RESONATE, 1.3F, 0.78F);
            HypostasisFxEntity.spawnGeoStoneStele(this.level(), this,
                    new Vec3(target.getX(), gy, target.getZ()), 3.1F, 1.18F, scaledRatio(RATIO_STONE_SEAL));
        } else if (st == 24) {
            this.playSound(SoundEvents.DEEPSLATE_BREAK, 1.35F, 0.72F);
        } else if (st >= 52) {
            if (resolvePerchedPillar() != null) {
                enterGuardCruise(12);
            } else {
                enterCoreExposureWindow();
            }
        }
    }

    // 4. 柱顶震波（Shockwave，46刻 = 2.3s）：
    //    柱顶蓄力注入脚下玄岩柱，第 20 刻向外爆发单发 100% ATK 无法闪避的环形震荡波。
    private void tickShockwave(int st) {
        if (st == 10) {
            this.playSound(SoundEvents.BEACON_POWER_SELECT, 1.2F, 0.85F);
        } else if (st == 20) {
            BasaltPillarEntity perched = resolvePerchedPillar();
            Vec3 origin = perched != null ? perched.position() : this.position();
            double gy = findGroundY(origin.x, origin.y, origin.z);
            this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 1.3F, 0.82F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.GEO, new Vec3(origin.x, gy + 0.8D, origin.z), 2.5F);
            HypostasisFxEntity.spawnExpandingWave(this.level(), this, HypostasisElement.GEO,
                    new Vec3(origin.x, gy, origin.z), 12.5F, scaledRatio(RATIO_SHOCKWAVE * 0.5D));
            float dmg = computeSkillDamage(scaledRatio(RATIO_SHOCKWAVE));
            double r = 11.5D;
            AABB box = new AABB(origin.x - r, gy - 1.5D, origin.z - r, origin.x + r, gy + 4.0D, origin.z + r);
            for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, box, this::isValidCombatTarget)) {
                double dx = v.getX() - origin.x;
                double dz = v.getZ() - origin.z;
                if (dx * dx + dz * dz <= r * r && !HypostasisFxEntity.isProtectedByGeoShieldDome(this.level(), v)) {
                    inflictElementalHypostasisDamage(v, this, dmg, 0.44D, -dx, -dz, HypostasisElement.GEO, true);
                }
            }
        } else if (st >= 46) {
            for (BasaltPillarEntity p : findArenaPillars(false)) {
                p.setResonating(false);
            }
            enterGuardCruise(12);
        }
    }

    // 5. 地脉共振（Tremors / High Resonance，98刻 = 4.9s）：
    //    螺旋升空并持续灌注全场所有现存玄岩柱；第 8 刻在栖息柱旁生成 1 枚浓缩岩能量块（击碎展开保护力场）；
    //    第 44 / 64 / 84 刻所有岩柱同步脉冲 100% ATK 无法闪避的全场震荡波（仅护盾穹顶内免疫）。
    private void tickHighResonance(int st, @Nullable LivingEntity target) {
        if (st == 8) {
            BasaltPillarEntity host = resolvePerchedPillar();
            Vec3 crystalPos = host != null
                    ? host.position().add(2.0D, 1.0D, 0.0D)
                    : this.position().add(3.2D, 1.0D, 0.0D);
            ElementalConstructEntity.spawnGeoShieldCrystal(this.level(), this, crystalPos, 105);
            this.playSound(SoundEvents.BEACON_ACTIVATE, 1.4F, 0.8F);
            broadcastHintToPlayers(Component.translatable("message.genshin_hypostases.geo_high_resonance_warn")
                    .withStyle(HypostasisElement.GEO.chatColor));
        } else if (st == 44 || st == 64 || st == 84) {
            this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 1.35F, 0.75F);
            List<BasaltPillarEntity> pillars = findArenaPillars(false);
            for (BasaltPillarEntity p : pillars) {
                HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.GEO, p.position().add(0.0D, 0.9D, 0.0D), 2.2F);
                HypostasisFxEntity.spawnExpandingWave(this.level(), this, HypostasisElement.GEO,
                        p.position(), 13.5F, scaledRatio(RATIO_TREMORS * 0.45D));
            }
            double gy = findGroundY(this.getX(), this.getY(), this.getZ());
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.GEO, this.position().add(0.0D, 1.2D, 0.0D), 2.8F);
            HypostasisFxEntity.spawnExpandingWave(this.level(), this, HypostasisElement.GEO,
                    new Vec3(this.getX(), gy, this.getZ()), 17.5F, scaledRatio(RATIO_TREMORS * 0.45D));

            float dmg = computeSkillDamage(scaledRatio(RATIO_TREMORS));
            AABB arena = this.getBoundingBox().inflate(18.5D, 6.0D, 18.5D);
            for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, arena, this::isValidCombatTarget)) {
                if (HypostasisFxEntity.isProtectedByGeoShieldDome(this.level(), v)) {
                    this.level().playSound(null, v.getX(), v.getY(), v.getZ(),
                            SoundEvents.SHIELD_BLOCK, this.getSoundSource(), 1.1F, 1.25F);
                    continue;
                }
                inflictElementalHypostasisDamage(v, this, dmg, 0.46D,
                        this.getX() - v.getX(), this.getZ() - v.getZ(), HypostasisElement.GEO, true);
            }
        } else if (st >= 98) {
            for (BasaltPillarEntity p : findArenaPillars(false)) {
                p.setResonating(false);
            }
            enterGuardCruise(14);
        }
    }

    // 6. 重锤砸地（Hammerfall，仅地面，52刻 = 2.6s）：
    //    第 5 刻瞬移至玩家身旁高举 5 格宽巨型玄岩战锤，第 22 刻猛砸地面（150% ATK）并向前扇形放出 3 条线性岩波（各 50% ATK）。
    private void tickHammerfall(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (st == 5 && target != null) {
            blinkNearTarget(target, 3.0D);
        } else if (st >= 6 && st < 20 && target != null) {
            faceEntitySmooth(target, 20.0F);
        } else if (st == 22) {
            Vec3 slamPos = this.position().add(getForwardFlat().scale(2.5D));
            double gy = findGroundY(slamPos.x, slamPos.y, slamPos.z);
            this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 1.35F, 0.80F);
            this.playSound(SoundEvents.ANVIL_LAND, 1.35F, 0.72F);
            HypostasisFxEntity.spawnSlashArc(this.level(), HypostasisElement.GEO,
                    this.position().add(0.0D, 1.7D, 0.0D), 4.8F, this.getYRot(), 80.0F, 135.0F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.GEO, new Vec3(slamPos.x, gy + 0.7D, slamPos.z), 2.8F);
            dealAreaSkillDamage(slamPos, 5.0D, scaledRatio(RATIO_HAMMER_BODY), 0.52D);

            // 前方扇形 3 条线性岩波（每条 3 段递进破土 3D 金纹石碑岩柱，各 50% ATK）
            float baseYaw = this.getYRot();
            double waveMult = scaledRatio(RATIO_HAMMER_WAVE);
            for (int lane = -1; lane <= 1; lane++) {
                float rad = (baseYaw + lane * 22.0F) * Mth.DEG_TO_RAD;
                Vec3 dir = new Vec3(-Mth.sin(rad), 0.0D, Mth.cos(rad));
                for (int step = 1; step <= 3; step++) {
                    Vec3 ep = this.position().add(dir.scale(3.6D + step * 3.2D));
                    double egy = findGroundY(ep.x, gy, ep.z);
                    HypostasisFxEntity.spawnGeoStoneStele(this.level(), this,
                            new Vec3(ep.x, egy, ep.z), 2.1F, 0.78F + step * 0.12F, waveMult);
                }
            }
        } else if (st >= 52) {
            enterCoreExposureWindow();
        }
    }

    // 7. 拍掌（Clap，仅地面，48刻 = 2.4s）：
    //    沉重下沉并放大拼成巨型玄岩山门，蓄力缓慢重钝，第 24 刻轰然 90 度合掌碾压前方区域（100% ATK）。
    private void tickClap(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (target != null && st < 20) {
            faceEntitySmooth(target, 22.0F);
        }
        if (st == 14) {
            this.playSound(SoundEvents.STONE_PLACE, 1.35F, 0.68F);
        } else if (st == 24) {
            Vec3 hitCenter = this.position().add(getForwardFlat().scale(2.6D));
            this.playSound(SoundEvents.ANVIL_LAND, 1.45F, 0.72F);
            this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 1.15F, 0.85F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.GEO, hitCenter.add(0.0D, 1.35D, 0.0D), 2.55F);
            dealAreaSkillDamage(hitCenter, 4.8D, scaledRatio(RATIO_CLAP), 0.52D);
        } else if (st >= 48) {
            enterCoreExposureWindow();
        }
    }

    // 8. 陨石岩雨（Rain of Rocks，仅地面，70刻 = 3.5s）：
    //    分 3 轮（第 16 / 32 / 48 刻）在目标及周围多区域落下持续碎石弹雨（25% ATK DoT）并从高空砸落旋转 3D 特大巨岩块（75% ATK）。
    private void tickRainOfRocks(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y, 0.0D);
        if (target != null && st < 52) {
            faceEntitySmooth(target, 18.0F);
        }
        if (st == 16 || st == 32 || st == 48) {
            this.playSound(SoundEvents.DEEPSLATE_BREAK, 1.35F, 0.72F);
            Vec3 anchor = target != null ? target.position() : this.position().add(getForwardFlat().scale(6.0D));
            for (int k = 0; k < 3; k++) {
                double dist = k == 0 ? 0.5D : (3.2D + this.random.nextDouble() * 3.8D);
                double ang = this.random.nextDouble() * Math.PI * 2.0D;
                double rx = anchor.x + Math.cos(ang) * dist;
                double rz = anchor.z + Math.sin(ang) * dist;
                double ry = findGroundY(rx, anchor.y, rz);
                Vec3 zonePos = new Vec3(rx, ry, rz);
                HypostasisFxEntity.spawnHazardZone(this.level(), this, HypostasisElement.GEO,
                        zonePos, 2.35F, 45, scaledRatio(RATIO_RAIN_PEBBLE));
                HypostasisFxEntity.spawnFallingShellMeteor(this.level(), this, HypostasisElement.GEO,
                        zonePos, 2.45F, 1.55F, scaledRatio(RATIO_RAIN_BOULDER), false);
            }
        } else if (st >= 70) {
            enterCoreExposureWindow();
        }
    }

    // ==================== 濒死复苏阶段：大地复苏（Terra Resurgence） ====================

    @Override
    protected boolean canTriggerRevivalPhase() {
        return this.destroyedRevivalPillarsTotal < 3;
    }

    @Override
    protected void startRevivalPhase() {
        for (BasaltPillarEntity p : findArenaPillars(false)) {
            p.discard();
        }
        clearPerch();
        teleportToArenaCenter();
        double gy = findGroundY(this.getX(), this.getY(), this.getZ());
        this.setPos(this.getX(), gy, this.getZ());

        int remaining = Math.max(1, 3 - this.destroyedRevivalPillarsTotal);
        int dur = GenshinHypostasesConfig.REVIVAL_DURATION_TICKS.get();
        switchState(STATE_REVIVAL, dur, "revival_dormant", true, false);
        this.entityData.set(MECHANISM_BAR_RATIO, remaining / 3.0F);
        this.playSound(SoundEvents.BEACON_ACTIVATE, 1.35F, 0.78F);
        broadcastHintToPlayers(Component.translatable("message.genshin_hypostases.geo_revival_start")
                .withStyle(HypostasisElement.GEO.chatColor));

        for (int i = 0; i < remaining; i++) {
            double ang = (Math.PI * 2.0D * i) / remaining;
            double px = this.getX() + Math.cos(ang) * 5.2D;
            double pz = this.getZ() + Math.sin(ang) * 5.2D;
            double py = findGroundY(px, gy, pz);
            BasaltPillarEntity rp = new BasaltPillarEntity(ModRegistry.GEO_BASALT_PILLAR.get(), this.level());
            rp.moveTo(px, py, pz, 0.0F, 0.0F);
            rp.bindOwner(this, true, REVIVAL_PILLAR_DURABILITY);
            this.level().addFreshEntity(rp);
        }
    }

    @Override
    protected void tickRevivalPhase(int stateTick) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y * 0.5D, 0.0D);
        if (stateTick >= this.stateMaxTicks) {
            List<BasaltPillarEntity> surviving = findArenaPillars(true);
            int count = surviving.size();
            for (BasaltPillarEntity p : surviving) {
                HypostasisFxEntity.spawnBlinkTrail(this.level(), HypostasisElement.GEO,
                        p.position().add(0.0D, 1.5D, 0.0D), this.position().add(0.0D, 1.2D, 0.0D));
                p.discard();
            }
            if (count <= 0 || this.destroyedRevivalPillarsTotal >= 3) {
                finishPermanentDefeat();
            } else {
                // 严格还原 Wiki：吸收 1 / 2 / 3 根复苏柱分别回复 15% / 35% / 50% 最大生命值，复活后立刻接玄岩之柱
                float healRatio = switch (count) {
                    case 1 -> 0.15F;
                    case 2 -> 0.35F;
                    default -> 0.50F;
                };
                this.setHealth(Math.max(20.0F, this.getMaxHealth() * healRatio));
                this.entityData.set(MECHANISM_BAR_RATIO, -1.0F);
                this.forceSummonPillarsNext = true;
                this.groundSkillsSincePillarsCleared = 0;
                this.playSound(SoundEvents.BEACON_POWER_SELECT, 1.35F, 1.0F);
                HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.GEO, this.position().add(0.0D, 1.2D, 0.0D), 2.4F);
                enterGuardCruise(8);
            }
        }
    }

    @Override
    public void addAdditionalSaveData(CompoundTag compound) {
        super.addAdditionalSaveData(compound);
        compound.putInt("DestroyedRevivalPillarsTotal", this.destroyedRevivalPillarsTotal);
        compound.putInt("GroundSkillsSincePillarsCleared", this.groundSkillsSincePillarsCleared);
        compound.putBoolean("ForceSummonPillarsNext", this.forceSummonPillarsNext);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag compound) {
        super.readAdditionalSaveData(compound);
        this.destroyedRevivalPillarsTotal = compound.getInt("DestroyedRevivalPillarsTotal");
        this.groundSkillsSincePillarsCleared = compound.getInt("GroundSkillsSincePillarsCleared");
        if (compound.contains("ForceSummonPillarsNext")) {
            this.forceSummonPillarsNext = compound.getBoolean("ForceSummonPillarsNext");
        }
    }
}
