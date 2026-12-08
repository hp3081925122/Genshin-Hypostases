package org.hp.genshinhypostases.entity.boss;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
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
import org.hp.genshinhypostases.entity.sub.HydroDropletEntity;
import org.hp.genshinhypostases.entity.sub.HypostasisFxEntity;
import org.jetbrains.annotations.Nullable;

// 无相之水（代号：希 He）：
// 完整还原原神全 7 大海洋拟态招式与复苏机制（全系列攻击力最高、无拍掌招式）：
// 1. 水泡援护（开场必用）：吸水膨胀晃动爆裂（100%），甩出深蓝自爆水滴（炸到本体强制露核）与浅蓝治愈水滴（球可抢回 50% HP）；
// 2. 螺旋水涡：螺旋水蛇柱钻地（33.3%）+ 持续冒出禁锢水泡（66.6%）；
// 3. 海豚跃击：潜地召出一群 3D 抛物线跃水海豚扑击（100%）+ 破水收尾；
// 4. 暴雨漩涡：化作双层旋转水龙卷 + 召唤 3 片持续飘移暴雨云幕降雨区（33.3% DoT）；
// 5. 翻涌巨浪：潜地回中重组为单一巨型水立方，召来多层向心推进 3D 翻涌浪墙（66.6%）+ 中心大水花（100%）；
// 6. 海豚表演：外壳贴地平展成八角圆环舞台，施放期间核心全程暴露，海豚在圆环内外反复跃出钻地（66.6% / 16.6%）；
// 7. 鳐鱼拍浪：展开成巨型海洋鳐鱼猛拍地面（66.6%）+ 正前方直线连续 5 段水柱爆裂（33.3% 遵循连击衰减）。
// 8. 濒死复苏「水滴驰援」：5% 血锁血回中召唤 3 只 2 GU 复苏水滴（每吸收 1 只回约 16.7% HP，已消灭不再刷新，全灭即刻击杀）。
public final class HydroHypostasisEntity extends AbstractHypostasisEntity {
    public static final int STATE_BUBBLE_SUPPORT = 10;
    public static final int STATE_TWISTING_VORTEX = 11;
    public static final int STATE_DOLPHIN_DIVE = 12;
    public static final int STATE_RAINSTORM_MAELSTROM = 13;
    public static final int STATE_ROLLING_WAVES = 14;
    public static final int STATE_DOLPHIN_SHOW = 15;
    public static final int STATE_WAVE_SLAM = 16;

    private static final double MAX_ARENA_RADIUS = 15.0D;

    private boolean openedWithBubbleSupport = false;
    private int bubbleSupportCooldown = 0;
    private int rollingWavesCooldown = 140;
    private int dolphinShowCooldown = 120;
    private int lastSkillId = -1;

    private Vec3 waveSlamDir = new Vec3(0.0D, 0.0D, 1.0D);
    private Vec3 waveSlamOrigin = Vec3.ZERO;
    private final Map<Integer, Integer> waveSlamHitCount = new HashMap<>();

    private int destroyedRevivalDropletsTotal = 0;
    private int mergedDropletsThisCycle = 0;
    private int spawnedDropletsThisCycle = 3;
    private final Set<UUID> countedDestroyedDroplets = new HashSet<>();

    public HydroHypostasisEntity(EntityType<? extends HydroHypostasisEntity> type, Level level) {
        super(type, level, HypostasisElement.HYDRO);
    }

    @Override
    public HypostasisElement getElement() {
        return HypostasisElement.HYDRO;
    }

    @Override
    public String getModelName() {
        return "hydro_hypostasis";
    }

    @Override
    public Item getTrophyDropItem() {
        return ModRegistry.DEW_OF_REPUDIATION.get();
    }

    private double wikiMul(double wikiRatio) {
        return wikiRatio * GenshinHypostasesConfig.HYDRO_WIKI_DAMAGE_SCALE.get();
    }

    private List<HydroDropletEntity> findArenaDroplets(boolean revivalOnly) {
        return this.level().getEntitiesOfClass(HydroDropletEntity.class,
                this.getBoundingBox().inflate(30.0D),
                d -> d.isAlive() && d.resolveOwner() == this && (d.getRole() == HydroDropletEntity.ROLE_REVIVAL) == revivalOnly);
    }

    @Override
    public void tick() {
        if (!this.level().isClientSide && this.isAlive()) {
            if (this.bubbleSupportCooldown > 0) {
                this.bubbleSupportCooldown--;
            }
            if (this.rollingWavesCooldown > 0) {
                this.rollingWavesCooldown--;
            }
            if (this.dolphinShowCooldown > 0) {
                this.dolphinShowCooldown--;
            }
        }
        super.tick();
    }

    // 爆裂水滴在无相之水本体附近炸裂时触发：强制震散外壳并立即进入长核心暴露易伤！
    public void onBlasterDropletHitBoss() {
        if (this.level().isClientSide || isInRevivalPhase() || isCoreExposed()) {
            return;
        }
        this.playSound(SoundEvents.GLASS_BREAK, 1.25F, 0.85F);
        HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.HYDRO, this.position().add(0.0D, 1.35D, 0.0D), 2.3F);
        broadcastHintToPlayers(Component.translatable("message.genshin_hypostases.hydro_blaster_stun")
                .withStyle(HypostasisElement.HYDRO.chatColor));
        enterCoreExposureWindow(96);
    }

    @Override
    protected void selectAndStartNextSkill(LivingEntity target, double distSqr) {
        // 严格还原原神：开场必用「水泡援护」；后续若场上援助水滴不足 2 只且冷却就绪时补招
        List<HydroDropletEntity> helpers = findArenaDroplets(false);
        if (!this.openedWithBubbleSupport) {
            this.openedWithBubbleSupport = true;
            this.bubbleSupportCooldown = 260;
            this.lastSkillId = STATE_BUBBLE_SUPPORT;
            switchState(STATE_BUBBLE_SUPPORT, 52, "bubble_support", false, false);
            return;
        }
        if (helpers.size() < 2 && this.bubbleSupportCooldown <= 0 && this.lastSkillId != STATE_BUBBLE_SUPPORT) {
            this.bubbleSupportCooldown = 280;
            this.lastSkillId = STATE_BUBBLE_SUPPORT;
            switchState(STATE_BUBBLE_SUPPORT, 52, "bubble_support", false, false);
            return;
        }

        // 高辨识度大型海态招式按冷却优先穿插
        if (this.rollingWavesCooldown <= 0 && this.lastSkillId != STATE_ROLLING_WAVES && this.random.nextFloat() < 0.34F) {
            this.rollingWavesCooldown = 260;
            this.lastSkillId = STATE_ROLLING_WAVES;
            switchState(STATE_ROLLING_WAVES, 88, "rolling_waves", false, false);
            return;
        }
        if (this.dolphinShowCooldown <= 0 && this.lastSkillId != STATE_DOLPHIN_SHOW && this.random.nextFloat() < 0.34F) {
            this.dolphinShowCooldown = 240;
            this.lastSkillId = STATE_DOLPHIN_SHOW;
            switchState(STATE_DOLPHIN_SHOW, 92, "dolphin_show", false, true);
            return;
        }

        int[] pool = {STATE_WAVE_SLAM, STATE_DOLPHIN_DIVE, STATE_TWISTING_VORTEX, STATE_RAINSTORM_MAELSTROM};
        int pick = pool[this.skillCursor % pool.length];
        this.skillCursor++;
        if (pick == this.lastSkillId) {
            pick = pool[this.skillCursor % pool.length];
            this.skillCursor++;
        }
        this.lastSkillId = pick;

        switch (pick) {
            case STATE_WAVE_SLAM -> {
                if (distSqr > 100.0D) {
                    performElementalBlinkTowards(target, 6.0D);
                }
                faceEntitySmooth(target, 180.0F);
                this.waveSlamDir = horizontalDirTo(target);
                this.waveSlamOrigin = this.position();
                this.waveSlamHitCount.clear();
                switchState(STATE_WAVE_SLAM, 56, "wave_slam", false, false);
            }
            case STATE_DOLPHIN_DIVE -> switchState(STATE_DOLPHIN_DIVE, 64, "dolphin_dive", false, false);
            case STATE_TWISTING_VORTEX -> switchState(STATE_TWISTING_VORTEX, 72, "twisting_vortex", false, false);
            default -> switchState(STATE_RAINSTORM_MAELSTROM, 84, "rainstorm_maelstrom", false, false);
        }
    }

    @Override
    protected void tickActiveSkill(int stateId, int st, @Nullable LivingEntity target) {
        switch (stateId) {
            case STATE_BUBBLE_SUPPORT -> tickBubbleSupport(st);
            case STATE_TWISTING_VORTEX -> tickTwistingVortex(st, target);
            case STATE_DOLPHIN_DIVE -> tickDolphinDive(st, target);
            case STATE_RAINSTORM_MAELSTROM -> tickRainstormMaelstrom(st, target);
            case STATE_ROLLING_WAVES -> tickRollingWaves(st);
            case STATE_DOLPHIN_SHOW -> tickDolphinShow(st, target);
            case STATE_WAVE_SLAM -> tickWaveSlam(st, target);
            default -> enterCoreExposureWindow();
        }
    }

    // ==================== 招式 1：水泡援护（气泡炸裂 100% + 补招双生水滴） ====================
    private void tickBubbleSupport(int st) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y * 0.5D, 0.0D);
        if (st == 6) {
            this.playSound(SoundEvents.BUBBLE_COLUMN_UPWARDS_AMBIENT, 1.35F, 0.92F);
        } else if (st == 24) {
            this.playSound(SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, 1.55F, 0.85F);
            this.playSound(SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 1.35F, 1.0F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.HYDRO, this.position().add(0.0D, 1.5D, 0.0D), 2.6F);
            dealAreaSkillDamage(this.position(), 5.0D, wikiMul(1.00D), 0.44D);

            // 检查场上是否已存在治愈/爆裂水滴：已有 1 只则只补招另 1 只，无则一次甩出双生两只！
            List<HydroDropletEntity> existing = findArenaDroplets(false);
            boolean hasHealer = existing.stream().anyMatch(d -> d.getRole() == HydroDropletEntity.ROLE_HEALER);
            boolean hasBlaster = existing.stream().anyMatch(d -> d.getRole() == HydroDropletEntity.ROLE_BLASTER);
            double baseAng = this.random.nextDouble() * Math.PI * 2.0D;
            if (!hasHealer) {
                spawnHelperDroplet(HydroDropletEntity.ROLE_HEALER, baseAng);
            }
            if (!hasBlaster) {
                spawnHelperDroplet(HydroDropletEntity.ROLE_BLASTER, baseAng + Math.PI);
            }
        } else if (st >= 52) {
            enterCoreExposureWindow();
        }
    }

    private void spawnHelperDroplet(int role, double ang) {
        Vec3 pos = clampToArena(new Vec3(this.getX() + Math.cos(ang) * 5.2D, this.getY(), this.getZ() + Math.sin(ang) * 5.2D));
        double gy = findGroundY(pos.x, this.getY(), pos.z);
        HydroDropletEntity drop = new HydroDropletEntity(ModRegistry.HYDRO_DROPLET.get(), this.level());
        drop.moveTo(pos.x, gy, pos.z, 0.0F, 0.0F);
        drop.setup(this, role);
        this.level().addFreshEntity(drop);
        HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.HYDRO, new Vec3(pos.x, gy + 0.55D, pos.z), 1.15F);
    }

    // ==================== 招式 2：螺旋水涡（潜地撞击 33.3% + 禁锢水泡 66.6%） ====================
    private void tickTwistingVortex(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y * 0.5D, 0.0D);
        if (st == 10) {
            this.playSound(SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_AMBIENT, 1.4F, 1.1F);
        } else if (st == 26) {
            double gy = findGroundY(this.getX(), this.getY(), this.getZ());
            this.playSound(SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 1.4F, 0.85F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.HYDRO, new Vec3(this.getX(), gy + 0.7D, this.getZ()), 2.1F);
            HypostasisFxEntity.spawnExpandingWave(this.level(), this, HypostasisElement.HYDRO,
                    new Vec3(this.getX(), gy, this.getZ()), 7.2F, wikiMul(0.333D));
            dealAreaSkillDamage(this.position(), 4.5D, wikiMul(0.333D), 0.36D);
        } else if (st == 30 || st == 40 || st == 50) {
            this.playSound(SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, 1.25F, 1.15F);
            Vec3 anchor = target != null ? target.position() : this.position();
            for (int i = 0; i < 2; i++) {
                double ang = this.random.nextDouble() * Math.PI * 2.0D;
                double rad = (i == 0) ? (1.8D + this.random.nextDouble() * 1.8D) : (3.2D + this.random.nextDouble() * 2.6D);
                Vec3 bp = clampToArena(new Vec3(anchor.x + Math.cos(ang) * rad, anchor.y, anchor.z + Math.sin(ang) * rad));
                double gy = findGroundY(bp.x, anchor.y, bp.z);
                HypostasisFxEntity.spawnHydroTrapBubble(this.level(), this, new Vec3(bp.x, gy, bp.z), 90, wikiMul(0.666D));
            }
        } else if (st >= 72) {
            enterCoreExposureWindow();
        }
    }

    // ==================== 招式 3：海豚跃击（3D 抛物跃水海豚群扑击 100% + 本体破水收尾） ====================
    private void tickDolphinDive(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y * 0.5D, 0.0D);
        if (target != null && st < 12) {
            faceEntitySmooth(target, 32.0F);
        }
        if (st == 11) {
            this.playSound(SoundEvents.DOLPHIN_SPLASH, 1.4F, 0.92F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.HYDRO, this.position().add(0.0D, 0.7D, 0.0D), 1.8F);
        } else if (st == 16 || st == 26 || st == 36) {
            Vec3 aim = target != null ? target.position() : this.position().add(getForwardFlat().scale(5.5D));
            int podSize = isEnragedPhase() ? 3 : 2;
            for (int i = 0; i < podSize; i++) {
                double ang = this.random.nextDouble() * Math.PI * 2.0D;
                double dist = 5.0D + this.random.nextDouble() * 2.8D;
                Vec3 start = clampToArena(new Vec3(aim.x + Math.cos(ang) * dist, aim.y, aim.z + Math.sin(ang) * dist));
                Vec3 end = clampToArena(new Vec3(aim.x - Math.cos(ang) * (dist * 0.85D), aim.y, aim.z - Math.sin(ang) * (dist * 0.85D)));
                double sy = findGroundY(start.x, aim.y, start.z);
                double ey = findGroundY(end.x, aim.y, end.z);
                HypostasisFxEntity.spawnHydroDolphin(this.level(), this,
                        new Vec3(start.x, sy + 0.15D, start.z),
                        new Vec3(end.x, ey + 0.15D, end.z),
                        3.8F + (i % 2) * 0.8F, 22, 1.15F, wikiMul(1.00D), 0.0D);
            }
        } else if (st == 48 && target != null) {
            // 潜行至玩家侧前方破水跃出
            Vec3 offset = horizontalDirTo(target).scale(-3.8D);
            Vec3 dest = clampToArena(target.position().add(offset));
            double gy = findGroundY(dest.x, target.getY(), dest.z);
            this.moveTo(dest.x, gy, dest.z, this.getYRot(), 0.0F);
            faceEntitySmooth(target, 180.0F);
        } else if (st == 56) {
            double gy = findGroundY(this.getX(), this.getY(), this.getZ());
            this.playSound(SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 1.45F, 0.90F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.HYDRO, new Vec3(this.getX(), gy + 0.9D, this.getZ()), 2.3F);
            dealAreaSkillDamage(this.position(), 4.5D, wikiMul(1.00D), 0.44D);
        } else if (st >= 64) {
            enterCoreExposureWindow();
        }
    }

    // ==================== 招式 4：暴雨漩涡（旋转水龙卷 + 3 片持续飘移暴雨降雨区 33.3% DoT） ====================
    private void tickRainstormMaelstrom(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y * 0.5D, 0.0D);
        if (st == 14) {
            this.playSound(SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_AMBIENT, 1.5F, 0.85F);
            Vec3 anchor = target != null ? target.position() : this.position().add(getForwardFlat().scale(5.0D));
            for (int i = 0; i < 3; i++) {
                double ang = (Math.PI * 2.0D * i) / 3.0D + this.random.nextDouble() * 0.6D;
                Vec3 p = (i == 0 && target != null)
                        ? clampToArena(anchor)
                        : clampToArena(this.position().add(Math.cos(ang) * 7.2D, 0.0D, Math.sin(ang) * 7.2D));
                double gy = findGroundY(p.x, this.getY(), p.z);
                Vec3 drift = new Vec3(-Math.sin(ang), 0.0D, Math.cos(ang)).scale(0.055D);
                HypostasisFxEntity.spawnHydroRainstorm(this.level(), this,
                        new Vec3(p.x, gy, p.z), drift, 3.55F, 68, wikiMul(0.333D));
            }
        } else if (st >= 18 && st <= 70 && st % 12 == 0) {
            // 中心旋转水龙卷近身范围水伤（33.3% DoT）
            dealAreaSkillDamage(this.position(), 3.4D, wikiMul(0.333D), 0.25D);
        } else if (st >= 84) {
            enterCoreExposureWindow();
        }
    }

    // ==================== 招式 5：翻涌巨浪（场中单一巨型水立方 + 多层向心 3D 浪墙 66.6% + 中心巨溅 100%） ====================
    private void tickRollingWaves(int st) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y * 0.5D, 0.0D);
        if (st == 10) {
            // 潜地退回场地中心重组单一巨型水立方
            if (this.arenaHomePos != null) {
                Vec3 old = this.position().add(0.0D, 0.9D, 0.0D);
                double cx = this.arenaHomePos.getX() + 0.5D;
                double cz = this.arenaHomePos.getZ() + 0.5D;
                double cy = findGroundY(cx, this.arenaHomePos.getY(), cz);
                this.moveTo(cx, cy, cz, this.getYRot(), 0.0F);
                HypostasisFxEntity.spawnBlinkTrail(this.level(), HypostasisElement.HYDRO, old, this.position().add(0.0D, 0.9D, 0.0D));
            }
            this.playSound(SoundEvents.DOLPHIN_SPLASH, 1.35F, 0.85F);
        } else if (st == 20 || st == 38 || st == 56) {
            this.playSound(SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 1.45F, 0.80F);
            double rotOffset = (st == 38) ? (Math.PI * 0.25D) : (st == 56 ? 0.35D : 0.0D);
            double gyCenter = findGroundY(this.getX(), this.getY(), this.getZ());
            for (int k = 0; k < 4; k++) {
                double ang = rotOffset + (Math.PI * 0.5D * k);
                double sx = this.getX() + Math.cos(ang) * 13.0D;
                double sz = this.getZ() + Math.sin(ang) * 13.0D;
                double sy = findGroundY(sx, gyCenter, sz);
                Vec3 inward = new Vec3(-Math.cos(ang), 0.0D, -Math.sin(ang));
                HypostasisFxEntity.spawnHydroWaveWall(this.level(), this,
                        new Vec3(sx, sy, sz), inward, 0.42D, 7.2F, 2.55F, 28, wikiMul(0.666D));
            }
        } else if (st == 74) {
            // 合围碰撞后的中心大水花溅射收尾（100% ATK 水伤）
            double gy = findGroundY(this.getX(), this.getY(), this.getZ());
            this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 1.35F, 0.92F);
            this.playSound(SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 1.6F, 0.78F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.HYDRO, new Vec3(this.getX(), gy + 1.4D, this.getZ()), 3.2F);
            HypostasisFxEntity.spawnExpandingWave(this.level(), this, HypostasisElement.HYDRO,
                    new Vec3(this.getX(), gy, this.getZ()), 11.5F, wikiMul(0.666D));
            dealAreaSkillDamage(this.position(), 6.2D, wikiMul(1.00D), 0.48D);
        } else if (st >= 88) {
            enterCoreExposureWindow();
        }
    }

    // ==================== 招式 6：海豚表演（施放期间核心全程暴露！圆环 66.6% + 海豚跃出 66.6% / 落地 16.6%） ====================
    private void tickDolphinShow(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y * 0.5D, 0.0D);
        if (st == 12) {
            // 外壳贴地平展圆环展开冲击（66.6% 水伤）
            double gy = findGroundY(this.getX(), this.getY(), this.getZ());
            this.playSound(SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 1.3F, 1.12F);
            HypostasisFxEntity.spawnExpandingWave(this.level(), this, HypostasisElement.HYDRO,
                    new Vec3(this.getX(), gy, this.getZ()), 6.2F, wikiMul(0.666D));
            dealAreaSkillDamage(this.position(), 5.6D, wikiMul(0.666D), 0.36D);
        } else if (st == 18 || st == 32 || st == 46 || st == 60 || st == 72) {
            // 海豚群在圆环内外反复抛物跃出钻地（跃击 66.6%，落地水花 16.6%）
            double baseAng = (st * 0.23D) + (target != null
                    ? Math.atan2(target.getZ() - this.getZ(), target.getX() - this.getX())
                    : 0.0D);
            for (int pair = 0; pair < 2; pair++) {
                double ang = baseAng + pair * Math.PI + (this.random.nextDouble() - 0.5D) * 0.5D;
                boolean outToIn = ((st + pair) % 2 == 0);
                double rStart = outToIn ? 9.5D : 2.6D;
                double rEnd = outToIn ? 2.6D : 9.8D;
                Vec3 sPos = clampToArena(new Vec3(this.getX() + Math.cos(ang) * rStart, this.getY(), this.getZ() + Math.sin(ang) * rStart));
                Vec3 ePos = clampToArena(new Vec3(this.getX() + Math.cos(ang + 0.55D) * rEnd, this.getY(), this.getZ() + Math.sin(ang + 0.55D) * rEnd));
                double sy = findGroundY(sPos.x, this.getY(), sPos.z);
                double ey = findGroundY(ePos.x, this.getY(), ePos.z);
                HypostasisFxEntity.spawnHydroDolphin(this.level(), this,
                        new Vec3(sPos.x, sy + 0.15D, sPos.z),
                        new Vec3(ePos.x, ey + 0.15D, ePos.z),
                        3.6F, 20, 0.96F, wikiMul(0.666D), wikiMul(0.166D));
            }
        } else if (st == 82) {
            this.entityData.set(CORE_EXPOSED, false);
        } else if (st >= 92) {
            enterCoreExposureWindow(56);
        }
    }

    // ==================== 招式 7：鳐鱼拍浪（初拍 66.6% + 正前方直线 5 段水爆 33.3% 含伤害序列衰减） ====================
    private void tickWaveSlam(int st, @Nullable LivingEntity target) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y * 0.5D, 0.0D);
        if (target != null && st < 17) {
            faceEntitySmooth(target, 30.0F);
            this.waveSlamDir = horizontalDirTo(target);
            this.waveSlamOrigin = this.position();
        }
        if (st == 21) {
            // 巨型鳐鱼猛拍地面（66.6% 水伤）
            Vec3 slamCenter = this.waveSlamOrigin.add(this.waveSlamDir.scale(2.8D));
            double gy = findGroundY(slamCenter.x, this.getY(), slamCenter.z);
            this.playSound(SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 1.55F, 0.80F);
            HypostasisFxEntity.spawnSlashArc(this.level(), HypostasisElement.HYDRO,
                    slamCenter.add(0.0D, 1.0D, 0.0D), 5.2F, this.getYRot(), 10.0F, 165.0F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.HYDRO,
                    new Vec3(slamCenter.x, gy + 0.9D, slamCenter.z), 2.3F);
            dealAreaSkillDamage(slamCenter, 4.8D, wikiMul(0.666D), 0.44D);
        } else if (st == 23 || st == 26 || st == 29 || st == 32 || st == 35) {
            // 正前方直线 5 段连续喷发水柱爆裂（33.3% / 段，同一目标连续命中按 1.0 → 0.7 → 0.45 → 0.30 衰减）
            int idx = (st - 23) / 3;
            double dist = 3.5D + idx * 2.75D;
            Vec3 p = this.waveSlamOrigin.add(this.waveSlamDir.scale(dist));
            double gy = findGroundY(p.x, this.getY(), p.z);
            Vec3 geyserPos = new Vec3(p.x, gy, p.z);
            this.playSound(SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 1.25F, 1.05F + idx * 0.05F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.HYDRO, geyserPos.add(0.0D, 1.35D, 0.0D), 1.85F);
            HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.HYDRO, geyserPos.add(0.0D, 0.25D, 0.0D), 1.45F);

            double r = 2.65D;
            AABB box = new AABB(geyserPos.x - r, geyserPos.y - 0.8D, geyserPos.z - r,
                    geyserPos.x + r, geyserPos.y + 4.2D, geyserPos.z + r);
            for (LivingEntity v : this.level().getEntitiesOfClass(LivingEntity.class, box, this::isValidCombatTarget)) {
                double dx = v.getX() - geyserPos.x;
                double dz = v.getZ() - geyserPos.z;
                if (dx * dx + dz * dz <= r * r && !HypostasisFxEntity.isProtectedByGeoShieldDome(this.level(), v)) {
                    int prior = this.waveSlamHitCount.getOrDefault(v.getId(), 0);
                    this.waveSlamHitCount.put(v.getId(), prior + 1);
                    double decay = prior == 0 ? 1.0D : (prior == 1 ? 0.70D : (prior == 2 ? 0.45D : 0.30D));
                    float dmg = computeSkillDamage(wikiMul(0.333D) * decay);
                    inflictElementalHypostasisDamage(v, this, dmg, 0.34D, -this.waveSlamDir.x, -this.waveSlamDir.z,
                            HypostasisElement.HYDRO, false);
                }
            }
        } else if (st >= 56) {
            enterCoreExposureWindow();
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

    // ==================== 濒死复苏阶段：水滴驰援（3 只 2 GU 复苏水滴，每只回约 16.7% HP，已毁不再刷新） ====================

    @Override
    protected boolean canTriggerRevivalPhase() {
        return this.destroyedRevivalDropletsTotal < 3;
    }

    @Override
    protected void startRevivalPhase() {
        for (HydroDropletEntity helper : findArenaDroplets(false)) {
            helper.discard();
        }
        // 潜地瞬移回场地中央
        if (this.arenaHomePos != null) {
            Vec3 old = this.position().add(0.0D, 1.0D, 0.0D);
            double cx = this.arenaHomePos.getX() + 0.5D;
            double cz = this.arenaHomePos.getZ() + 0.5D;
            double cy = findGroundY(cx, this.arenaHomePos.getY(), cz);
            this.moveTo(cx, cy, cz, this.getYRot(), 0.0F);
            HypostasisFxEntity.spawnBlinkTrail(this.level(), HypostasisElement.HYDRO, old, this.position().add(0.0D, 1.0D, 0.0D));
        }

        int remaining = Math.max(1, 3 - this.destroyedRevivalDropletsTotal);
        this.spawnedDropletsThisCycle = remaining;
        this.mergedDropletsThisCycle = 0;

        int dur = GenshinHypostasesConfig.REVIVAL_DURATION_TICKS.get() + 40;
        switchState(STATE_REVIVAL, dur, "revival_dormant", true, false);
        this.entityData.set(MECHANISM_BAR_RATIO, remaining / 3.0F);
        this.playSound(SoundEvents.BEACON_ACTIVATE, 1.35F, 1.15F);
        broadcastHintToPlayers(Component.translatable("message.genshin_hypostases.hydro_revival_start")
                .withStyle(HypostasisElement.HYDRO.chatColor));

        for (int i = 0; i < remaining; i++) {
            double ang = (Math.PI * 2.0D * i) / remaining + 0.35D;
            Vec3 spawnPos = clampToArena(new Vec3(this.getX() + Math.cos(ang) * 11.2D, this.getY(), this.getZ() + Math.sin(ang) * 11.2D));
            double dy = findGroundY(spawnPos.x, this.getY(), spawnPos.z);
            HydroDropletEntity drop = new HydroDropletEntity(ModRegistry.HYDRO_DROPLET.get(), this.level());
            drop.moveTo(spawnPos.x, dy, spawnPos.z, 0.0F, 0.0F);
            drop.setup(this, HydroDropletEntity.ROLE_REVIVAL);
            this.level().addFreshEntity(drop);
        }
    }

    public void onRevivalDropletDestroyed(UUID dropletUuid) {
        if (!isInRevivalPhase() || !this.countedDestroyedDroplets.add(dropletUuid)) {
            return;
        }
        this.destroyedRevivalDropletsTotal = Math.min(3, this.destroyedRevivalDropletsTotal + 1);
        int left = 3 - this.destroyedRevivalDropletsTotal;
        this.entityData.set(MECHANISM_BAR_RATIO, left / 3.0F);
        checkRevivalResolution();
    }

    public void onRevivalDropletMerged() {
        if (!isInRevivalPhase()) {
            return;
        }
        this.mergedDropletsThisCycle++;
        this.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.3F, 1.0F);
        HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.HYDRO, this.position().add(0.0D, 1.2D, 0.0D), 1.65F);
        checkRevivalResolution();
    }

    private void checkRevivalResolution() {
        List<HydroDropletEntity> activeRevival = findArenaDroplets(true);
        if (activeRevival.isEmpty()) {
            if (this.mergedDropletsThisCycle > 0) {
                completeHydroRevival(this.mergedDropletsThisCycle);
            } else {
                finishPermanentDefeat();
            }
        }
    }

    private void completeHydroRevival(int mergedCount) {
        // 每吸收 1 只回复 1/6（约 16.7%）最大生命，3 只全吸约 50%
        float ratio = Math.min(0.50F, mergedCount / 6.0F);
        this.setHealth(Math.max(this.getMaxHealth() * 0.05F, this.getMaxHealth() * ratio));
        this.entityData.set(MECHANISM_BAR_RATIO, -1.0F);
        this.playSound(SoundEvents.BEACON_POWER_SELECT, 1.3F, 1.15F);
        enterGuardCruise(10);
    }

    @Override
    protected void tickRevivalPhase(int stateTick) {
        this.setDeltaMovement(0.0D, this.getDeltaMovement().y * 0.5D, 0.0D);
        if (stateTick % 12 == 0) {
            checkRevivalResolution();
        }
        if (stateTick >= this.stateMaxTicks) {
            List<HydroDropletEntity> remaining = findArenaDroplets(true);
            int surviving = remaining.size() + this.mergedDropletsThisCycle;
            for (HydroDropletEntity d : remaining) {
                d.discard();
            }
            if (surviving <= 0 || this.destroyedRevivalDropletsTotal >= 3) {
                finishPermanentDefeat();
            } else {
                completeHydroRevival(Math.min(this.spawnedDropletsThisCycle, surviving));
            }
        }
    }

    @Override
    public void addAdditionalSaveData(CompoundTag compound) {
        super.addAdditionalSaveData(compound);
        compound.putInt("DestroyedRevivalDropletsTotal", this.destroyedRevivalDropletsTotal);
        compound.putBoolean("OpenedWithBubbleSupport", this.openedWithBubbleSupport);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag compound) {
        super.readAdditionalSaveData(compound);
        this.destroyedRevivalDropletsTotal = compound.getInt("DestroyedRevivalDropletsTotal");
        this.openedWithBubbleSupport = compound.getBoolean("OpenedWithBubbleSupport");
    }
}
