package org.hp.genshinhypostases.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.hp.genshinhypostases.HypostasisElement;
import org.hp.genshinhypostases.entity.AbstractHypostasisEntity;
import org.hp.genshinhypostases.entity.boss.AnemoHypostasisEntity;
import org.hp.genshinhypostases.entity.boss.DendroHypostasisEntity;
import org.hp.genshinhypostases.entity.boss.ElectroHypostasisEntity;
import org.hp.genshinhypostases.entity.boss.GeoHypostasisEntity;
import org.hp.genshinhypostases.entity.boss.PyroHypostasisEntity;
import org.hp.genshinhypostases.entity.sub.BasaltPillarEntity;
import org.hp.genshinhypostases.entity.sub.DendroPithEntity;
import org.hp.genshinhypostases.entity.sub.ElectroPrisonPillarEntity;
import org.hp.genshinhypostases.entity.sub.ElementalConstructEntity;
import org.hp.genshinhypostases.entity.sub.HypostasisFxEntity;
import org.hp.genshinhypostases.entity.sub.RevivalPrismEntity;
import org.hp.hpslib.camera.HpsCameraShake;
import org.joml.Matrix4f;

// 七大无相世界 3D 特效渲染器（Iris / Oculus 光影完全兼容）：
// 严格在 AFTER_PARTICLES 阶段使用原版 getParticleShader + PARTICLES_TARGET + white.png 绘制三层渐变能量体，
// 避免 entityTranslucentEmissive 在第三方光影下被洗白过曝，并联动 HpsCameraShake 提供距离衰减震屏反馈。
public final class HypostasisWorldVfxRenderer {
    private static final ResourceLocation WHITE_TEX = ResourceLocation.withDefaultNamespace("textures/misc/white.png");

    private static final RenderType PARTICLE_VFX_TYPE = RenderType.create(
            "genshin_hypostases_particle_vfx",
            DefaultVertexFormat.PARTICLE,
            VertexFormat.Mode.QUADS,
            8192,
            false,
            true,
            RenderType.CompositeState.builder()
                    .setShaderState(new RenderStateShard.ShaderStateShard(GameRenderer::getParticleShader))
                    .setTextureState(new RenderStateShard.TextureStateShard(WHITE_TEX, false, false))
                    .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                    .setLightmapState(RenderStateShard.LIGHTMAP)
                    .setCullState(RenderStateShard.NO_CULL)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .setOutputState(RenderStateShard.PARTICLES_TARGET)
                    .createCompositeState(false));

    private static final IntOpenHashSet SHAKEN_FX_IDS = new IntOpenHashSet();
    private static ClientLevel lastShakenLevel;

    public static void renderAll(RenderLevelStageEvent event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            return;
        }
        if (level != lastShakenLevel) {
            SHAKEN_FX_IDS.clear();
            lastShakenLevel = level;
        }

        float pt = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 cam = event.getCamera().getPosition();
        PoseStack poseStack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer vc = buffers.getBuffer(PARTICLE_VFX_TYPE);

        poseStack.pushPose();
        poseStack.translate(-cam.x, -cam.y, -cam.z);
        Matrix4f mat = poseStack.last().pose();

        Map<Integer, List<ElectroPrisonPillarEntity>> electroPillarsByOwner = new HashMap<>();

        for (Entity entity : level.entitiesForRendering()) {
            if (entity.distanceToSqr(cam) > 72.0D * 72.0D) {
                continue;
            }
            if (entity instanceof ElectroHypostasisEntity electro) {
                renderElectroBossVfx(mat, vc, electro, pt);
            } else if (entity instanceof AnemoHypostasisEntity anemo) {
                renderAnemoBossVfx(mat, vc, anemo, pt);
            } else if (entity instanceof GeoHypostasisEntity geo) {
                renderGeoBossVfx(mat, vc, level, geo, pt);
            } else if (entity instanceof PyroHypostasisEntity pyro) {
                renderPyroBossVfx(mat, vc, pyro, pt);
            } else if (entity instanceof DendroHypostasisEntity dendro) {
                renderDendroBossVfx(mat, vc, dendro, pt);
            } else if (entity instanceof RevivalPrismEntity prism) {
                renderRevivalPrismLink(mat, vc, prism, pt);
            } else if (entity instanceof ElectroPrisonPillarEntity ep) {
                electroPillarsByOwner.computeIfAbsent(ep.getOwnerId(), k -> new ArrayList<>()).add(ep);
            } else if (entity instanceof ElementalConstructEntity construct) {
                renderConstructLink(mat, vc, level, construct, pt);
            } else if (entity instanceof DendroPithEntity pith) {
                renderDendroPithBeam(mat, vc, pith, pt);
            } else if (entity instanceof HypostasisFxEntity fx) {
                renderFxEntity(mat, vc, level, fx, pt);
            }
        }

        // 绘制划地为牢八边形雷电光墙帷幕
        for (List<ElectroPrisonPillarEntity> group : electroPillarsByOwner.values()) {
            if (group.size() >= 2) {
                group.sort(Comparator.comparingInt(ElectroPrisonPillarEntity::getPillarIndex));
                for (int i = 0; i < group.size(); i++) {
                    ElectroPrisonPillarEntity a = group.get(i);
                    ElectroPrisonPillarEntity b = group.get((i + 1) % group.size());
                    Vec3 pa = lerpPos(a, pt);
                    Vec3 pb = lerpPos(b, pt);
                    drawVerticalCurtain(mat, vc, pa, pb, 0.15F, 2.15F, HypostasisElement.ELECTRO.haloRgb, 0.26F);
                    drawBeam(mat, vc, pa.add(0.0D, 1.85D, 0.0D), pb.add(0.0D, 1.85D, 0.0D), 0.08F, HypostasisElement.ELECTRO);
                }
            }
        }

        poseStack.popPose();
        buffers.endBatch(PARTICLE_VFX_TYPE);
    }

    // ==================== 各无相专属世界光效 ====================

    private static void renderElectroBossVfx(Matrix4f mat, VertexConsumer vc, ElectroHypostasisEntity boss, float pt) {
        if (!boss.isFiringRotatingLasers()) {
            return;
        }
        Vec3 center = lerpPos(boss, pt).add(0.0D, 1.15D, 0.0D);
        float baseDeg = boss.getCurrentLaserAngleDegrees(pt);
        drawHorizontalRing(mat, vc, center, 2.50F, 0.14F, HypostasisElement.ELECTRO.midRgb, 0.55F, 28);
        for (int arm = 0; arm < 4; arm++) {
            float rad = (baseDeg + arm * 90.0F) * Mth.DEG_TO_RAD;
            Vec3 dir = new Vec3(-Mth.sin(rad), 0.0D, Mth.cos(rad));
            Vec3 start = center.add(dir.scale(1.85D));
            Vec3 end = center.add(dir.scale(16.0D));
            drawBeam(mat, vc, start, end, 0.26F, HypostasisElement.ELECTRO);
        }
    }

    private static void renderAnemoBossVfx(Matrix4f mat, VertexConsumer vc, AnemoHypostasisEntity boss, float pt) {
        if (boss.getStateId() == AnemoHypostasisEntity.STATE_VACUUM_STORM && boss.getStateTick() >= 12 && boss.getStateTick() <= 68) {
            Vec3 base = lerpPos(boss, pt);
            float spin = (boss.tickCount + pt) * 0.22F;
            for (int ring = 0; ring < 3; ring++) {
                float phase = ((boss.tickCount + pt) * 0.05F + ring * 0.33F) % 1.0F;
                float r = Mth.lerp(1.0F - phase, 1.4F, 11.5F);
                drawHorizontalRing(mat, vc, base.add(0.0D, 0.25D + phase * 1.4D, 0.0D),
                        r, 0.18F, HypostasisElement.ANEMO.midRgb, 0.38F * (1.0F - phase * 0.5F), 28);
            }
            drawHorizontalRing(mat, vc, base.add(0.0D, 1.35D + Mth.sin(spin) * 0.15D, 0.0D),
                    2.1F, 0.15F, HypostasisElement.ANEMO.coreRgb, 0.55F, 24);
        }
    }

    private static void renderGeoBossVfx(Matrix4f mat, VertexConsumer vc, ClientLevel level, GeoHypostasisEntity boss, float pt) {
        if (boss.getStateId() == GeoHypostasisEntity.STATE_HIGH_RESONANCE) {
            Vec3 bossCenter = lerpPos(boss, pt).add(0.0D, 1.2D, 0.0D);
            float pulse = 0.5F + 0.5F * Mth.sin((boss.tickCount + pt) * 0.35F);
            drawHorizontalRing(mat, vc, bossCenter, 1.8F + pulse * 0.6F, 0.16F, HypostasisElement.GEO.coreRgb, 0.62F, 24);
            for (BasaltPillarEntity p : level.getEntitiesOfClass(BasaltPillarEntity.class, boss.getBoundingBox().inflate(24.0D))) {
                if (p.isAlive()) {
                    drawBeam(mat, vc, bossCenter, lerpPos(p, pt).add(0.0D, 2.2D, 0.0D), 0.12F, HypostasisElement.GEO);
                }
            }
        }
    }

    private static void renderPyroBossVfx(Matrix4f mat, VertexConsumer vc, PyroHypostasisEntity boss, float pt) {
        if (boss.isIgnited() && !boss.isInRevivalPhase()) {
            Vec3 c = lerpPos(boss, pt).add(0.0D, 1.25D, 0.0D);
            float t = (boss.tickCount + pt) * 0.12F;
            drawTiltedOrbitRing(mat, vc, c, 1.75F, 0.13F, t, 0.45F, HypostasisElement.PYRO.midRgb, 0.48F);
            drawTiltedOrbitRing(mat, vc, c, 1.65F, 0.10F, -t * 1.2F, -0.52F, HypostasisElement.PYRO.coreRgb, 0.40F);
        }
    }

    private static void renderDendroBossVfx(Matrix4f mat, VertexConsumer vc, DendroHypostasisEntity boss, float pt) {
        float ringR = boss.getContractingRingRadius();
        if (ringR > 0.5F) {
            Vec3 base = lerpPos(boss, pt).add(0.0D, 0.12D, 0.0D);
            drawHorizontalRing(mat, vc, base, ringR, 0.25F, HypostasisElement.DENDRO.midRgb, 0.55F, 36);
            drawHorizontalRing(mat, vc, base.add(0.0D, 1.1D, 0.0D), ringR, 0.14F, HypostasisElement.DENDRO.coreRgb, 0.48F, 36);
            int spikes = 16;
            for (int i = 0; i < spikes; i++) {
                double ang = (Math.PI * 2.0D * i) / spikes + (boss.tickCount + pt) * 0.03D;
                Vec3 p = base.add(Math.cos(ang) * ringR, 0.0D, Math.sin(ang) * ringR);
                drawBeam(mat, vc, p, p.add(0.0D, 1.75D, 0.0D), 0.10F, HypostasisElement.DENDRO);
            }
        }
    }

    private static void renderRevivalPrismLink(Matrix4f mat, VertexConsumer vc, RevivalPrismEntity prism, float pt) {
        ElectroHypostasisEntity owner = prism.resolveOwner();
        if (owner != null && owner.isAlive()) {
            drawBeam(mat, vc, lerpPos(prism, pt).add(0.0D, 0.95D, 0.0D),
                    lerpPos(owner, pt).add(0.0D, 1.15D, 0.0D), 0.11F, HypostasisElement.ELECTRO);
        }
    }

    private static void renderConstructLink(Matrix4f mat, VertexConsumer vc, ClientLevel level, ElementalConstructEntity c, float pt) {
        if (c.getConstructType() == ElementalConstructEntity.TYPE_PYRO_TINDER) {
            Entity owner = level.getEntity(c.getOwnerId());
            if (owner != null && owner.isAlive()) {
                drawBeam(mat, vc, lerpPos(c, pt).add(0.0D, 0.5D, 0.0D),
                        lerpPos(owner, pt).add(0.0D, 1.15D, 0.0D), 0.09F, HypostasisElement.PYRO);
            }
        }
    }

    private static void renderDendroPithBeam(Matrix4f mat, VertexConsumer vc, DendroPithEntity pith, float pt) {
        int st = pith.getPithState();
        if (st <= DendroPithEntity.STATE_WITHERED) {
            return;
        }
        DendroHypostasisEntity owner = pith.resolveOwner();
        if (owner != null && owner.isAlive()) {
            Vec3 from = lerpPos(pith, pt).add(0.0D, 0.95D, 0.0D);
            Vec3 to = lerpPos(owner, pt).add(0.0D, 1.2D, 0.0D);
            drawBeam(mat, vc, from, to, st == DendroPithEntity.STATE_ACTIVATED ? 0.17F : 0.10F, HypostasisElement.DENDRO);
            if (st == DendroPithEntity.STATE_ACTIVATED) {
                drawBeam(mat, vc, from, to, 0.07F, HypostasisElement.ELECTRO);
            }
        }
    }

    // ==================== 10 类通用与专属 HypostasisFxEntity 特效绘制 ====================

    private static void renderFxEntity(Matrix4f mat, VertexConsumer vc, ClientLevel level, HypostasisFxEntity fx, float pt) {
        HypostasisElement el = fx.getElement();
        Vec3 pos = lerpPos(fx, pt);
        float age = fx.getAge(pt);
        float maxLife = Math.max(1, fx.getMaxLife());
        float progress = Mth.clamp(age / maxLife, 0.0F, 1.0F);

        switch (fx.getKind()) {
            case HypostasisFxEntity.KIND_BURST -> {
                if (SHAKEN_FX_IDS.add(fx.getId()) && fx.getParam() >= 1.1F) {
                    HpsCameraShake.shakeAt(pos, 22.0D, Math.min(0.60F, fx.getParam() * 0.22F));
                }
                float r = fx.getParam() * (0.35F + progress * 1.45F);
                float alpha = (1.0F - progress) * 0.72F;
                drawSphereShell(mat, vc, pos, r, el.haloRgb, alpha * 0.45F, 8, 14);
                drawSphereShell(mat, vc, pos, r * 0.65F, el.coreRgb, alpha * 0.85F, 6, 12);
                drawHorizontalRing(mat, vc, pos, r * 1.2F, 0.18F, el.midRgb, alpha, 22);
            }
            case HypostasisFxEntity.KIND_HOMING_SHARD, HypostasisFxEntity.KIND_PLAYER_ELEMENT_BOLT -> {
                Vec3 vel = fx.getDeltaMovement();
                Vec3 tail = vel.lengthSqr() > 1.0E-4D ? pos.subtract(vel.normalize().scale(0.95D)) : pos.add(0.0D, -0.4D, 0.0D);
                drawBeam(mat, vc, tail, pos.add(vel.scale(0.25D)), 0.16F, el);
                drawSphereShell(mat, vc, pos, 0.24F, el.coreRgb, 0.88F, 5, 8);
            }
            case HypostasisFxEntity.KIND_DELAYED_STRIKE -> {
                float radius = fx.getParam();
                if (age < HypostasisFxEntity.STRIKE_WARN_TICKS) {
                    float warnP = age / HypostasisFxEntity.STRIKE_WARN_TICKS;
                    drawHorizontalRing(mat, vc, pos.add(0.0D, 0.06D, 0.0D), radius, 0.16F, el.midRgb, 0.65F, 24);
                    drawHorizontalRing(mat, vc, pos.add(0.0D, 0.07D, 0.0D), radius * warnP, 0.12F, el.coreRgb, 0.75F, 20);
                } else {
                    if (SHAKEN_FX_IDS.add(fx.getId())) {
                        HpsCameraShake.shakeAt(pos, 18.0D, 0.28F);
                    }
                    float strikeFade = 1.0F - Mth.clamp((age - HypostasisFxEntity.STRIKE_WARN_TICKS) / 10.0F, 0.0F, 1.0F);
                    drawBeam(mat, vc, pos, pos.add(0.0D, 9.5D, 0.0D), radius * 0.52F * strikeFade, el);
                    drawHorizontalRing(mat, vc, pos.add(0.0D, 0.10D, 0.0D), radius * 1.1F, 0.24F, el.coreRgb, strikeFade * 0.8F, 24);
                }
            }
            case HypostasisFxEntity.KIND_EXPANDING_WAVE -> {
                float waveP = Mth.clamp(age / HypostasisFxEntity.WAVE_TOTAL_TICKS, 0.0F, 1.0F);
                float curR = Mth.lerp(waveP, 1.2F, fx.getParam());
                float fade = 1.0F - waveP * 0.75F;
                drawCylinderBand(mat, vc, pos.add(0.0D, 0.05D, 0.0D), curR, 0.42F, el.haloRgb, fade * 0.42F, 36);
                drawHorizontalRing(mat, vc, pos.add(0.0D, 0.12D, 0.0D), curR, 0.28F, el.midRgb, fade * 0.78F, 36);
                drawHorizontalRing(mat, vc, pos.add(0.0D, 0.18D, 0.0D), curR, 0.10F, el.coreRgb, fade * 0.92F, 36);
            }
            case HypostasisFxEntity.KIND_UPWARD_WIND_FIELD -> {
                float fade = progress > 0.88F ? (1.0F - progress) / 0.12F : 1.0F;
                float r = fx.getParam();
                drawHorizontalRing(mat, vc, pos.add(0.0D, 0.08D, 0.0D), r, 0.18F, el.midRgb, 0.52F * fade, 24);
                for (int h = 0; h < 5; h++) {
                    float lift = ((age * 0.12F + h * 1.15F) % 5.8F);
                    drawHorizontalRing(mat, vc, pos.add(0.0D, lift, 0.0D),
                            r * (0.72F + 0.15F * Mth.sin(lift)), 0.10F, el.coreRgb, 0.42F * fade * (1.0F - lift / 6.2F), 20);
                }
            }
            case HypostasisFxEntity.KIND_MOVING_TORNADO -> {
                float fade = progress > 0.85F ? (1.0F - progress) / 0.15F : 1.0F;
                for (int layer = 0; layer < 8; layer++) {
                    float y = layer * 0.56F + 0.1F;
                    float r = 0.55F + layer * 0.22F + 0.08F * Mth.sin(age * 0.4F + layer);
                    float[] col = (layer % 2 == 0) ? el.midRgb : el.coreRgb;
                    drawCylinderBand(mat, vc, pos.add(0.0D, y, 0.0D), r, 0.42F, col, 0.36F * fade, 20);
                }
            }
            case HypostasisFxEntity.KIND_GEO_SHIELD_DOME -> {
                float fade = progress > 0.85F ? (1.0F - progress) / 0.15F : 1.0F;
                float r = fx.getParam();
                drawHemisphereDome(mat, vc, pos, r, HypostasisElement.GEO.midRgb, 0.28F * fade, 6, 18);
                drawHorizontalRing(mat, vc, pos.add(0.0D, 0.08D, 0.0D), r, 0.22F, HypostasisElement.GEO.coreRgb, 0.78F * fade, 28);
            }
            case HypostasisFxEntity.KIND_HYDRO_HEAL_ORB -> {
                drawSphereShell(mat, vc, pos, 0.42F, HypostasisElement.HYDRO.coreRgb, 0.85F, 6, 12);
                drawSphereShell(mat, vc, pos, 0.62F, HypostasisElement.HYDRO.midRgb, 0.40F, 6, 12);
            }
            case HypostasisFxEntity.KIND_HYDRO_TRAP_BUBBLE -> {
                float wobble = 0.06F * Mth.sin(age * 0.25F);
                drawSphereShell(mat, vc, pos.add(0.0D, 0.85D + wobble, 0.0D), 0.82F, HypostasisElement.HYDRO.midRgb, 0.34F, 7, 14);
                drawHorizontalRing(mat, vc, pos.add(0.0D, 0.08D, 0.0D), 0.9F, 0.10F, HypostasisElement.HYDRO.coreRgb, 0.55F, 18);
            }
            default -> {
            }
        }
    }

    // ==================== 底层纯顶点几何绘制原语 ====================

    private static Vec3 lerpPos(Entity e, float pt) {
        return new Vec3(
                Mth.lerp(pt, e.xo, e.getX()),
                Mth.lerp(pt, e.yo, e.getY()),
                Mth.lerp(pt, e.zo, e.getZ()));
    }

    private static void putVertex(Matrix4f mat, VertexConsumer vc, float x, float y, float z,
                                  float r, float g, float b, float a) {
        vc.addVertex(mat, x, y, z)
                .setUv(0.5F, 0.5F)
                .setColor(r, g, b, Mth.clamp(a, 0.0F, 1.0F))
                .setLight(LightTexture.FULL_BRIGHT);
    }

    private static void drawQuad(Matrix4f mat, VertexConsumer vc, Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3,
                                 float[] rgb, float alpha) {
        if (alpha <= 0.004F) {
            return;
        }
        putVertex(mat, vc, (float) p0.x, (float) p0.y, (float) p0.z, rgb[0], rgb[1], rgb[2], alpha);
        putVertex(mat, vc, (float) p1.x, (float) p1.y, (float) p1.z, rgb[0], rgb[1], rgb[2], alpha);
        putVertex(mat, vc, (float) p2.x, (float) p2.y, (float) p2.z, rgb[0], rgb[1], rgb[2], alpha);
        putVertex(mat, vc, (float) p3.x, (float) p3.y, (float) p3.z, rgb[0], rgb[1], rgb[2], alpha);
    }

    // 三层渐变交叉光束（外晕 halo -> 中层主体 mid -> 高亮白芯 core）
    private static void drawBeam(Matrix4f mat, VertexConsumer vc, Vec3 start, Vec3 end, float halfWidth, HypostasisElement el) {
        if (halfWidth <= 0.005F) {
            return;
        }
        Vec3 axis = end.subtract(start);
        if (axis.lengthSqr() < 1.0E-5D) {
            return;
        }
        Vec3 dir = axis.normalize();
        Vec3 refUp = Math.abs(dir.y) > 0.92D ? new Vec3(1.0D, 0.0D, 0.0D) : new Vec3(0.0D, 1.0D, 0.0D);
        Vec3 side1 = dir.cross(refUp).normalize();
        Vec3 side2 = dir.cross(side1).normalize();

        drawCrossRibbon(mat, vc, start, end, side1, side2, halfWidth * 1.65F, el.haloRgb, 0.26F);
        drawCrossRibbon(mat, vc, start, end, side1, side2, halfWidth, el.midRgb, 0.58F);
        drawCrossRibbon(mat, vc, start, end, side1, side2, halfWidth * 0.42F, el.coreRgb, 0.90F);
    }

    private static void drawCrossRibbon(Matrix4f mat, VertexConsumer vc, Vec3 start, Vec3 end,
                                        Vec3 side1, Vec3 side2, float hw, float[] rgb, float alpha) {
        Vec3 o1 = side1.scale(hw);
        drawQuad(mat, vc, start.subtract(o1), start.add(o1), end.add(o1), end.subtract(o1), rgb, alpha);
        Vec3 o2 = side2.scale(hw);
        drawQuad(mat, vc, start.subtract(o2), start.add(o2), end.add(o2), end.subtract(o2), rgb, alpha);
    }

    private static void drawVerticalCurtain(Matrix4f mat, VertexConsumer vc, Vec3 a, Vec3 b,
                                            float yMin, float yMax, float[] rgb, float alpha) {
        drawQuad(mat, vc,
                a.add(0.0D, yMin, 0.0D),
                b.add(0.0D, yMin, 0.0D),
                b.add(0.0D, yMax, 0.0D),
                a.add(0.0D, yMax, 0.0D),
                rgb, alpha);
    }

    private static void drawHorizontalRing(Matrix4f mat, VertexConsumer vc, Vec3 center,
                                           float radius, float halfThickness, float[] rgb, float alpha, int segments) {
        float rIn = Math.max(0.02F, radius - halfThickness);
        float rOut = radius + halfThickness;
        for (int i = 0; i < segments; i++) {
            double a0 = (Math.PI * 2.0D * i) / segments;
            double a1 = (Math.PI * 2.0D * (i + 1)) / segments;
            double c0 = Math.cos(a0);
            double s0 = Math.sin(a0);
            double c1 = Math.cos(a1);
            double s1 = Math.sin(a1);
            drawQuad(mat, vc,
                    center.add(c0 * rIn, 0.0D, s0 * rIn),
                    center.add(c0 * rOut, 0.0D, s0 * rOut),
                    center.add(c1 * rOut, 0.0D, s1 * rOut),
                    center.add(c1 * rIn, 0.0D, s1 * rIn),
                    rgb, alpha);
        }
    }

    private static void drawCylinderBand(Matrix4f mat, VertexConsumer vc, Vec3 baseCenter,
                                         float radius, float height, float[] rgb, float alpha, int segments) {
        for (int i = 0; i < segments; i++) {
            double a0 = (Math.PI * 2.0D * i) / segments;
            double a1 = (Math.PI * 2.0D * (i + 1)) / segments;
            Vec3 p0 = baseCenter.add(Math.cos(a0) * radius, 0.0D, Math.sin(a0) * radius);
            Vec3 p1 = baseCenter.add(Math.cos(a1) * radius, 0.0D, Math.sin(a1) * radius);
            drawQuad(mat, vc, p0, p1, p1.add(0.0D, height, 0.0D), p0.add(0.0D, height, 0.0D), rgb, alpha);
        }
    }

    private static void drawTiltedOrbitRing(Matrix4f mat, VertexConsumer vc, Vec3 center,
                                            float radius, float halfWidth, float yawSpin, float tiltRad,
                                            float[] rgb, float alpha) {
        int seg = 22;
        float rIn = Math.max(0.05F, radius - halfWidth);
        float rOut = radius + halfWidth;
        double ct = Math.cos(tiltRad);
        double st = Math.sin(tiltRad);
        double cy = Math.cos(yawSpin);
        double sy = Math.sin(yawSpin);
        for (int i = 0; i < seg; i++) {
            double a0 = (Math.PI * 2.0D * i) / seg;
            double a1 = (Math.PI * 2.0D * (i + 1)) / seg;
            drawQuad(mat, vc,
                    tiltedPoint(center, a0, rIn, ct, st, cy, sy),
                    tiltedPoint(center, a0, rOut, ct, st, cy, sy),
                    tiltedPoint(center, a1, rOut, ct, st, cy, sy),
                    tiltedPoint(center, a1, rIn, ct, st, cy, sy),
                    rgb, alpha);
        }
    }

    private static Vec3 tiltedPoint(Vec3 center, double a, float r, double ct, double st, double cy, double sy) {
        double lx = Math.cos(a) * r;
        double lz = Math.sin(a) * r;
        double ty = lz * st;
        double tz = lz * ct;
        double wx = lx * cy - tz * sy;
        double wz = lx * sy + tz * cy;
        return center.add(wx, ty, wz);
    }

    private static void drawSphereShell(Matrix4f mat, VertexConsumer vc, Vec3 center, float radius,
                                        float[] rgb, float alpha, int latSeg, int lonSeg) {
        for (int i = 0; i < latSeg; i++) {
            double p0 = Math.PI * ((double) i / latSeg - 0.5D);
            double p1 = Math.PI * ((double) (i + 1) / latSeg - 0.5D);
            for (int j = 0; j < lonSeg; j++) {
                double t0 = (Math.PI * 2.0D * j) / lonSeg;
                double t1 = (Math.PI * 2.0D * (j + 1)) / lonSeg;
                drawQuad(mat, vc,
                        spherePt(center, radius, p0, t0),
                        spherePt(center, radius, p0, t1),
                        spherePt(center, radius, p1, t1),
                        spherePt(center, radius, p1, t0),
                        rgb, alpha);
            }
        }
    }

    private static void drawHemisphereDome(Matrix4f mat, VertexConsumer vc, Vec3 baseCenter, float radius,
                                           float[] rgb, float alpha, int latSeg, int lonSeg) {
        for (int i = 0; i < latSeg; i++) {
            double p0 = (Math.PI * 0.5D * i) / latSeg;
            double p1 = (Math.PI * 0.5D * (i + 1)) / latSeg;
            for (int j = 0; j < lonSeg; j++) {
                double t0 = (Math.PI * 2.0D * j) / lonSeg;
                double t1 = (Math.PI * 2.0D * (j + 1)) / lonSeg;
                drawQuad(mat, vc,
                        spherePt(baseCenter, radius, p0, t0),
                        spherePt(baseCenter, radius, p0, t1),
                        spherePt(baseCenter, radius, p1, t1),
                        spherePt(baseCenter, radius, p1, t0),
                        rgb, alpha);
            }
        }
    }

    private static Vec3 spherePt(Vec3 center, float r, double pitch, double theta) {
        double cp = Math.cos(pitch);
        return center.add(Math.cos(theta) * cp * r, Math.sin(pitch) * r, Math.sin(theta) * cp * r);
    }

    private HypostasisWorldVfxRenderer() {
    }
}
