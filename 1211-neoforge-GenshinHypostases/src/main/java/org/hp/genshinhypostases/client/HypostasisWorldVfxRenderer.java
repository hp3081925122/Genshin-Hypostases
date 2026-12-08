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
import org.hp.genshinhypostases.GenshinHypostases;
import org.hp.genshinhypostases.HypostasisElement;
import org.hp.genshinhypostases.entity.AbstractHypostasisEntity;
import org.hp.genshinhypostases.entity.boss.AnemoHypostasisEntity;
import org.hp.genshinhypostases.entity.boss.CryoHypostasisEntity;
import org.hp.genshinhypostases.entity.boss.DendroHypostasisEntity;
import org.hp.genshinhypostases.entity.boss.ElectroHypostasisEntity;
import org.hp.genshinhypostases.entity.boss.GeoHypostasisEntity;
import org.hp.genshinhypostases.entity.boss.HydroHypostasisEntity;
import org.hp.genshinhypostases.entity.boss.PyroHypostasisEntity;
import org.hp.genshinhypostases.entity.sub.BasaltPillarEntity;
import org.hp.genshinhypostases.entity.sub.DendroPithEntity;
import org.hp.genshinhypostases.entity.sub.ElectroPrisonPillarEntity;
import org.hp.genshinhypostases.entity.sub.ElementalConstructEntity;
import org.hp.genshinhypostases.entity.sub.HypostasisFxEntity;
import org.hp.genshinhypostases.entity.sub.RevivalPrismEntity;
import org.hp.hpslib.camera.HpsCameraShake;
import org.joml.Matrix4f;
import org.joml.Vector3f;

// 七大无相世界 3D 像素风元素特效渲染器（Iris / Oculus 光影 100% 兼容多 Pass 架构）：
// 在 AFTER_PARTICLES 阶段统一采用原版 getParticleShader + PARTICLES_TARGET + COLOR_WRITE，
// 结合 8 张原生低分辨率 Minecraft 像素风零黑边纹理（全部关闭双线性模糊，强制最近邻锐利像素采样），
// 并为无相之雷高能雷球与高压闪电引入 LIGHTNING_TRANSPARENCY 加法辉光管线，实现昼夜皆清晰炫酷的首领战斗视觉。
public final class HypostasisWorldVfxRenderer {
    private static final ResourceLocation TEX_MAGIC_CIRCLE =
            ResourceLocation.fromNamespaceAndPath(GenshinHypostases.MOD_ID, "textures/vfx/vfx_magic_circle.png");
    private static final ResourceLocation TEX_TELEGRAPH_RING =
            ResourceLocation.fromNamespaceAndPath(GenshinHypostases.MOD_ID, "textures/vfx/vfx_telegraph_ring.png");
    private static final ResourceLocation TEX_SHOCKWAVE =
            ResourceLocation.fromNamespaceAndPath(GenshinHypostases.MOD_ID, "textures/vfx/vfx_shockwave_ring.png");
    private static final ResourceLocation TEX_ENERGY_STREAM =
            ResourceLocation.fromNamespaceAndPath(GenshinHypostases.MOD_ID, "textures/vfx/vfx_energy_stream.png");
    private static final ResourceLocation TEX_HEX_SHIELD =
            ResourceLocation.fromNamespaceAndPath(GenshinHypostases.MOD_ID, "textures/vfx/vfx_hex_shield.png");
    private static final ResourceLocation TEX_BUBBLE_SHELL =
            ResourceLocation.fromNamespaceAndPath(GenshinHypostases.MOD_ID, "textures/vfx/vfx_bubble_shell.png");
    private static final ResourceLocation TEX_PIXEL_SOLIDS =
            ResourceLocation.fromNamespaceAndPath(GenshinHypostases.MOD_ID, "textures/vfx/vfx_pixel_solids.png");
    private static final ResourceLocation TEX_ELECTRO_ORB =
            ResourceLocation.fromNamespaceAndPath(GenshinHypostases.MOD_ID, "textures/vfx/vfx_electro_orb.png");

    // 全部关闭双线性模糊（blur=false），强制最近邻采样，保持 Minecraft 原生硬朗像素颗粒质感
    private static final RenderType RT_MAGIC_CIRCLE = createParticleVfxType("gh_vfx_circle", TEX_MAGIC_CIRCLE, false);
    private static final RenderType RT_TELEGRAPH_RING = createParticleVfxType("gh_vfx_telegraph", TEX_TELEGRAPH_RING, false);
    private static final RenderType RT_SHOCKWAVE = createParticleVfxType("gh_vfx_shockwave", TEX_SHOCKWAVE, false);
    private static final RenderType RT_ENERGY_STREAM = createParticleVfxType("gh_vfx_stream", TEX_ENERGY_STREAM, false);
    private static final RenderType RT_HEX_SHIELD = createParticleVfxType("gh_vfx_hex", TEX_HEX_SHIELD, false);
    private static final RenderType RT_BUBBLE_SHELL = createParticleVfxType("gh_vfx_bubble", TEX_BUBBLE_SHELL, false);
    private static final RenderType RT_PIXEL_SOLIDS = createParticleVfxType("gh_vfx_solids", TEX_PIXEL_SOLIDS, false);
    // 雷球实心电核压底层（常规 Alpha 混合，保证白天亮草地/沙地对比度饱满）
    private static final RenderType RT_ELECTRO_ORB_SOLID = createParticleVfxType("gh_vfx_electro_solid", TEX_ELECTRO_ORB, false);
    // 雷球外晕/沸腾电浆球壳/星芒与高压闪电加法辉光管线（LIGHTNING_TRANSPARENCY，光能叠加越密越炽白）
    private static final RenderType RT_ELECTRO_ORB_ADDITIVE = createAdditiveParticleVfxType("gh_vfx_electro_add", TEX_ELECTRO_ORB, false);
    private static final RenderType RT_LIGHTNING_ADDITIVE = createAdditiveParticleVfxType("gh_vfx_lightning_add", TEX_PIXEL_SOLIDS, false);

    // 64x64 像素雷球 2x2 图集（每格 32x32）编号常量
    private static final int ORB_TILE_CORE = 0;   // (0,0) 深紫-亮白实心像素电核
    private static final int ORB_TILE_HALO = 1;   // (1,0) 霓虹外晕与脉冲电磁环
    private static final int ORB_TILE_SHELL = 2;  // (0,1) 四边无缝 3D 沸腾电浆网纹
    private static final int ORB_TILE_STAR = 3;   // (1,1) 像素四角电磁星芒耀斑

    // 64x64 像素 3D 实体特效图集（4x4 每格 16x16）的行列编号常量
    private static final int T_SHELL_CUBE = 0;       // (0,0) 无相外壳棱块面
    private static final int T_SHELL_BRIGHT = 1;     // (1,0) 无相外壳亮纹面
    private static final int T_GEO_STELE = 2;        // (2,0) 玄岩金纹石碑面
    private static final int T_CRYSTAL_CORE = 3;     // (3,0) 元素结晶八面体
    private static final int T_ICE_SPIKE = 4;        // (0,1) 冰晶锐利尖锥
    private static final int T_DENDRO_VINE = 5;      // (1,1) 荆棘藤蔓刺面
    private static final int T_PYRO_WING = 6;        // (2,1) 炽焰火蝶翅与火舌
    private static final int T_HYDRO_BODY = 7;       // (3,1) 晶莹海豚水体与浪花
    private static final int T_PIXEL_LIGHTNING = 8;  // (0,2) 像素锯齿高压电弧
    private static final int T_BRIGHT_CORE = 9;      // (1,2) 通用亮白微颗粒核

    // 原版方块方向明暗白色乘算基准（用于自带原生 MC 蓝冰调色板的二值透明像素冰刺与蓝冰方柱）
    private static final float[] MC_SHADE_TOP = {1.00F, 1.00F, 1.00F};
    private static final float[] MC_SHADE_NS = {0.93F, 0.95F, 0.98F};
    private static final float[] MC_SHADE_EW = {0.84F, 0.88F, 0.94F};
    private static final float[] CRYO_FACET_LIGHT = {0.76F, 0.94F, 1.00F};
    private static final float[] CRYO_FACET_DEEP = {0.20F, 0.60F, 0.92F};

    private static RenderType createParticleVfxType(String name, ResourceLocation tex, boolean blur) {
        return RenderType.create(
                name,
                DefaultVertexFormat.PARTICLE,
                VertexFormat.Mode.QUADS,
                8192,
                false,
                true,
                RenderType.CompositeState.builder()
                        .setShaderState(new RenderStateShard.ShaderStateShard(GameRenderer::getParticleShader))
                        .setTextureState(new RenderStateShard.TextureStateShard(tex, blur, false))
                        .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                        .setLightmapState(RenderStateShard.LIGHTMAP)
                        .setCullState(RenderStateShard.NO_CULL)
                        .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                        .setOutputState(RenderStateShard.PARTICLES_TARGET)
                        .createCompositeState(false));
    }

    // 加法自发光粒子渲染管线（用于炫酷高能雷球辉光、3D 电浆球壳、电磁星芒与高压闪电链，同样兼容光影）
    private static RenderType createAdditiveParticleVfxType(String name, ResourceLocation tex, boolean blur) {
        return RenderType.create(
                name,
                DefaultVertexFormat.PARTICLE,
                VertexFormat.Mode.QUADS,
                8192,
                false,
                true,
                RenderType.CompositeState.builder()
                        .setShaderState(new RenderStateShard.ShaderStateShard(GameRenderer::getParticleShader))
                        .setTextureState(new RenderStateShard.TextureStateShard(tex, blur, false))
                        .setTransparencyState(RenderStateShard.LIGHTNING_TRANSPARENCY)
                        .setLightmapState(RenderStateShard.LIGHTMAP)
                        .setCullState(RenderStateShard.NO_CULL)
                        .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                        .setOutputState(RenderStateShard.PARTICLES_TARGET)
                        .createCompositeState(false));
    }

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
        Vector3f camLeftF = event.getCamera().getLeftVector();
        Vector3f camUpF = event.getCamera().getUpVector();
        Vector3f camLookF = event.getCamera().getLookVector();
        Vec3 camRight = new Vec3(-camLeftF.x(), -camLeftF.y(), -camLeftF.z());
        Vec3 camUp = new Vec3(camUpF.x(), camUpF.y(), camUpF.z());
        Vec3 camLook = new Vec3(camLookF.x(), camLookF.y(), camLookF.z());

        List<AbstractHypostasisEntity> bosses = new ArrayList<>();
        List<HypostasisFxEntity> fxList = new ArrayList<>();
        List<RevivalPrismEntity> prisms = new ArrayList<>();
        List<ElementalConstructEntity> constructs = new ArrayList<>();
        List<DendroPithEntity> piths = new ArrayList<>();
        Map<Integer, List<ElectroPrisonPillarEntity>> electroPillarsByOwner = new HashMap<>();

        for (Entity entity : level.entitiesForRendering()) {
            if (entity.distanceToSqr(cam) > 76.0D * 76.0D) {
                continue;
            }
            if (entity instanceof AbstractHypostasisEntity boss && boss.isAlive()) {
                bosses.add(boss);
            } else if (entity instanceof HypostasisFxEntity fx) {
                fxList.add(fx);
            } else if (entity instanceof RevivalPrismEntity prism && prism.isAlive()) {
                prisms.add(prism);
            } else if (entity instanceof ElectroPrisonPillarEntity ep && ep.isAlive()) {
                electroPillarsByOwner.computeIfAbsent(ep.getOwnerId(), k -> new ArrayList<>()).add(ep);
            } else if (entity instanceof ElementalConstructEntity c && c.isAlive()) {
                constructs.add(c);
            } else if (entity instanceof DendroPithEntity pith && pith.isAlive()) {
                piths.add(pith);
            }
        }

        if (bosses.isEmpty() && fxList.isEmpty() && prisms.isEmpty()
                && electroPillarsByOwner.isEmpty() && constructs.isEmpty() && piths.isEmpty()) {
            return;
        }

        for (List<ElectroPrisonPillarEntity> group : electroPillarsByOwner.values()) {
            group.sort(Comparator.comparingInt(ElectroPrisonPillarEntity::getPillarIndex));
        }

        // 全局按距相机由远及近排序特效实体，确保多道合围巨浪/冰簇/石碑在无深度写入通道下前后遮挡严丝合缝
        fxList.sort((a, b) -> Double.compare(
                lerpPos(b, pt).distanceToSqr(cam),
                lerpPos(a, pt).distanceToSqr(cam)));

        // 先统一触发一次性距离衰减震屏反馈
        for (HypostasisFxEntity fx : fxList) {
            if (fx.getKind() == HypostasisFxEntity.KIND_BURST && fx.getParam() >= 1.15F) {
                if (SHAKEN_FX_IDS.add(fx.getId())) {
                    HpsCameraShake.shakeAt(fx.position(), 24.0D, Math.min(0.68F, fx.getParam() * 0.24F));
                }
            } else if (fx.getKind() == HypostasisFxEntity.KIND_DELAYED_STRIKE
                    && fx.getAge(pt) >= HypostasisFxEntity.STRIKE_WARN_TICKS) {
                if (SHAKEN_FX_IDS.add(fx.getId())) {
                    HpsCameraShake.shakeAt(fx.position(), 20.0D, 0.32F);
                }
            }
        }

        PoseStack poseStack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();

        poseStack.pushPose();
        poseStack.translate(-cam.x, -cam.y, -cam.z);
        Matrix4f mat = poseStack.last().pose();

        // Pass 1A: 极克制几何阵纹（仅用于无相之雷激光中心与落雷囚笼中心）
        VertexConsumer vcCircle = buffers.getBuffer(RT_MAGIC_CIRCLE);
        renderRestrainedMagicArraysPass(mat, vcCircle, bosses, electroPillarsByOwner, pt);
        buffers.endBatch(RT_MAGIC_CIRCLE);

        // Pass 1B: 原神风极简柔光圆环（地面预警、安全内圈、持续领域、风场与护盾底座）
        VertexConsumer vcTelegraph = buffers.getBuffer(RT_TELEGRAPH_RING);
        renderTelegraphRingsPass(mat, vcTelegraph, bosses, fxList, pt);
        buffers.endBatch(RT_TELEGRAPH_RING);

        // Pass 2: 刀锋羽化冲击波气浪环（扩散波、爆炸激波环、可烧穿缺口荆棘环底圈）
        VertexConsumer vcWave = buffers.getBuffer(RT_SHOCKWAVE);
        renderShockwavesPass(mat, vcWave, bosses, fxList, pt);
        buffers.endBatch(RT_SHOCKWAVE);

        // Pass 3: 等离子无缝流光带（旋转激光、龙卷风带、风压气墙、水浪墙、暴雨幕、弹体拖尾、充能光束）
        VertexConsumer vcStream = buffers.getBuffer(RT_ENERGY_STREAM);
        renderEnergyStreamsPass(mat, vcStream, level, bosses, fxList, prisms, constructs, piths, electroPillarsByOwner, pt);
        buffers.endBatch(RT_ENERGY_STREAM);

        // Pass 4A: 六角结晶能量晶格（仅限无相之岩共振护盾穹顶罩与无相之冰凛冬护盾球）
        VertexConsumer vcHex = buffers.getBuffer(RT_HEX_SHIELD);
        renderHexShieldsPass(mat, vcHex, bosses, fxList, pt);
        buffers.endBatch(RT_HEX_SHIELD);

        // Pass 4B: 光滑通透水膜/日冕球壳（水泡援护、禁锢水泡、治愈水球与核爆新星日冕）
        VertexConsumer vcBubble = buffers.getBuffer(RT_BUBBLE_SHELL);
        renderSmoothBubbleShellsPass(mat, vcBubble, bosses, fxList, pt);
        buffers.endBatch(RT_BUBBLE_SHELL);

        // Pass 5A: 雷球/火球深邃球腔实心压底层（先行压底遮挡尾部拖尾，为内部 3D 立体晶核提供高对比暗底）
        VertexConsumer vcOrbSolid = buffers.getBuffer(RT_ELECTRO_ORB_SOLID);
        renderElectroOrbSolidPass(mat, vcOrbSolid, fxList, camRight, camUp, pt);
        buffers.endBatch(RT_ELECTRO_ORB_SOLID);

        // Pass 5B: 像素风 3D 专属实体几何（含雷球内部高速旋转的 3D 紫晶八面体棱核、冰锥/荆棘/石碑/火蝶/海豚）
        VertexConsumer vcCore = buffers.getBuffer(RT_PIXEL_SOLIDS);
        renderCoresAndSolidsPass(mat, vcCore, bosses, fxList, cam, camLook, pt);
        buffers.endBatch(RT_PIXEL_SOLIDS);

        // Pass 6A: 高能雷球加法辉光层（柔和径向紫电光晕 + 仅前半球菲涅尔游走电浆壳 + 纤细晶核针芒）
        VertexConsumer vcOrbAdd = buffers.getBuffer(RT_ELECTRO_ORB_ADDITIVE);
        renderElectroOrbAdditivePass(mat, vcOrbAdd, fxList, camRight, camUp, camLook, pt);
        buffers.endBatch(RT_ELECTRO_ORB_ADDITIVE);

        // Pass 6B: 全套高压像素闪电加法自发光层（贴合球面弧度的立体游走电蛇 + 雷潮间歇跳弧 + 激光/囚笼/天雷闪电）
        VertexConsumer vcBoltAdd = buffers.getBuffer(RT_LIGHTNING_ADDITIVE);
        renderAdditiveLightningPass(mat, vcBoltAdd, bosses, fxList, prisms, piths, electroPillarsByOwner, camRight, camUp, camLook, pt);
        buffers.endBatch(RT_LIGHTNING_ADDITIVE);

        poseStack.popPose();
    }

    // ==================== Pass 1A: 极克制几何阵纹（仅限雷激光核心与落雷囚笼中心） ====================

    private static void renderRestrainedMagicArraysPass(Matrix4f mat, VertexConsumer vc,
                                                        List<AbstractHypostasisEntity> bosses,
                                                        Map<Integer, List<ElectroPrisonPillarEntity>> pillarGroups,
                                                        float pt) {
        for (AbstractHypostasisEntity boss : bosses) {
            if (boss instanceof ElectroHypostasisEntity electro && electro.isFiringRotatingLasers()) {
                Vec3 corePos = lerpPos(boss, pt).add(0.0D, 1.15D, 0.0D);
                float laserRad = electro.getCurrentLaserAngleDegrees(pt) * Mth.DEG_TO_RAD;
                drawMagicCircleQuad(mat, vc, corePos, 2.55F, -laserRad, HypostasisElement.ELECTRO.coreRgb, 0.56F);
            }
        }
        // 划地为牢中心淡雅雷阵（降低不透明度避免遮挡地面走位视野）
        for (List<ElectroPrisonPillarEntity> group : pillarGroups.values()) {
            if (group.size() >= 4) {
                Vec3 sum = Vec3.ZERO;
                for (ElectroPrisonPillarEntity p : group) {
                    sum = sum.add(lerpPos(p, pt));
                }
                Vec3 center = sum.scale(1.0D / group.size()).add(0.0D, 0.06D, 0.0D);
                float spin = (group.getFirst().tickCount + pt) * 0.025F;
                drawMagicCircleQuad(mat, vc, center, 8.0F, spin, HypostasisElement.ELECTRO.midRgb, 0.42F);
            }
        }
    }

    // ==================== Pass 1B: 原神风极简柔和地面预警环与机制区域圆环 ====================

    private static void renderTelegraphRingsPass(Matrix4f mat, VertexConsumer vc,
                                                 List<AbstractHypostasisEntity> bosses,
                                                 List<HypostasisFxEntity> fxList,
                                                 float pt) {
        for (AbstractHypostasisEntity boss : bosses) {
            Vec3 base = lerpPos(boss, pt).add(0.0D, 0.06D, 0.0D);
            float t = (boss.tickCount + pt) * 0.045F;

            // 仅在真正有范围/安全区战术意义的特定大招上绘制极简圆环，普通出招与狂暴不再堆脚底大法阵！
            if (boss instanceof GeoHypostasisEntity geo && geo.getStateId() == GeoHypostasisEntity.STATE_HIGH_RESONANCE) {
                float pulse = 0.5F + 0.5F * Mth.sin((boss.tickCount + pt) * 0.32F);
                drawMagicCircleQuad(mat, vc, base, 7.6F + pulse * 1.2F, t, HypostasisElement.GEO.midRgb, 0.65F);
            } else if (boss instanceof CryoHypostasisEntity cryo && cryo.getStateId() == CryoHypostasisEntity.STATE_PLUNGING_SHARDS) {
                // 冰棱骤雨安全内圈圆环提示
                drawMagicCircleQuad(mat, vc, base, 4.15F, t, HypostasisElement.CRYO.coreRgb, 0.68F);
            } else if (boss instanceof CryoHypostasisEntity cryo && cryo.getStateId() == CryoHypostasisEntity.STATE_CRYSTALLINE_SKIRT) {
                float pulse = 0.5F + 0.5F * Mth.sin((boss.tickCount + pt) * 0.36F);
                drawMagicCircleQuad(mat, vc, base, 3.6F + pulse * 1.0F, -t, HypostasisElement.CRYO.midRgb, 0.62F);
            } else if (boss instanceof PyroHypostasisEntity pyro && pyro.getStateId() == PyroHypostasisEntity.STATE_NUKE
                    && pyro.getStateTick() < 52) {
                // 核爆新星全场地极简外框预警圆 + 收缩倒计时内环
                float p = Mth.clamp((pyro.getStateTick() + pt) / 52.0F, 0.0F, 1.0F);
                drawMagicCircleQuad(mat, vc, base, 16.0F, 0.0F, HypostasisElement.PYRO.midRgb, 0.55F + 0.25F * p);
                drawMagicCircleQuad(mat, vc, base.add(0.0D, 0.04D, 0.0D),
                        Mth.lerp(p, 16.0F, 1.8F), 0.0F, HypostasisElement.PYRO.coreRgb, 0.85F);
            } else if (boss instanceof PyroHypostasisEntity pyro && pyro.getStateId() == PyroHypostasisEntity.STATE_MOLTEN_PILLARS) {
                // 熔火之柱近身安全内圈提示
                drawMagicCircleQuad(mat, vc, base, 4.6F, t, HypostasisElement.PYRO.coreRgb, 0.58F);
            } else if (boss instanceof HydroHypostasisEntity hydro && hydro.getStateId() == HydroHypostasisEntity.STATE_DOLPHIN_SHOW) {
                // 海豚表演贴地水域圆环舞台
                drawMagicCircleQuad(mat, vc, base, 5.2F, t, HypostasisElement.HYDRO.coreRgb, 0.68F);
            } else if (boss instanceof HydroHypostasisEntity hydro && hydro.getStateId() == HydroHypostasisEntity.STATE_ROLLING_WAVES) {
                float pulse = 0.5F + 0.5F * Mth.sin((boss.tickCount + pt) * 0.32F);
                drawMagicCircleQuad(mat, vc, base, 4.8F + pulse * 1.1F, -t, HypostasisElement.HYDRO.midRgb, 0.64F);
            }
        }

        for (HypostasisFxEntity fx : fxList) {
            HypostasisElement el = fx.getElement();
            Vec3 pos = lerpPos(fx, pt);
            float age = fx.getAge(pt);
            float maxLife = Math.max(1, fx.getMaxLife());
            float progress = Mth.clamp(age / maxLife, 0.0F, 1.0F);

            switch (fx.getKind()) {
                case HypostasisFxEntity.KIND_DELAYED_STRIKE -> {
                    float radius = fx.getParam() * 1.08F;
                    if (age < HypostasisFxEntity.STRIKE_WARN_TICKS) {
                        float warnP = age / HypostasisFxEntity.STRIKE_WARN_TICKS;
                        drawMagicCircleQuad(mat, vc, pos.add(0.0D, 0.05D, 0.0D), radius, 0.0F, el.midRgb, 0.72F);
                        drawMagicCircleQuad(mat, vc, pos.add(0.0D, 0.07D, 0.0D),
                                radius * (1.10F - warnP * 0.82F), 0.0F, el.coreRgb, 0.88F);
                    } else {
                        float fade = 1.0F - Mth.clamp((age - HypostasisFxEntity.STRIKE_WARN_TICKS) / 11.0F, 0.0F, 1.0F);
                        drawMagicCircleQuad(mat, vc, pos.add(0.0D, 0.06D, 0.0D), radius * 1.25F, 0.0F, el.midRgb, fade * 0.80F);
                    }
                }
                case HypostasisFxEntity.KIND_CRYO_ICE_SPIKE -> {
                    float radius = fx.getParam() * 1.05F;
                    if (age < HypostasisFxEntity.CRYO_SPIKE_WARN_TICKS) {
                        float warnP = age / HypostasisFxEntity.CRYO_SPIKE_WARN_TICKS;
                        // 外圈采用高饱和深冰川蓝稳住草地/雪地对比度，内圈冰青蓝快速收缩锁定
                        drawMagicCircleQuad(mat, vc, pos.add(0.0D, 0.05D, 0.0D), radius, 0.0F, CRYO_FACET_DEEP, 0.80F);
                        drawMagicCircleQuad(mat, vc, pos.add(0.0D, 0.065D, 0.0D),
                                radius * (1.05F - warnP * 0.72F), age * 0.08F, el.midRgb, 0.90F);
                        drawMagicCircleQuad(mat, vc, pos.add(0.0D, 0.08D, 0.0D),
                                radius * (0.46F - warnP * 0.24F), -age * 0.12F, el.coreRgb, 0.72F * warnP);
                    } else {
                        float fade = 1.0F - Mth.clamp((age - HypostasisFxEntity.CRYO_SPIKE_WARN_TICKS) / 16.0F, 0.0F, 1.0F);
                        drawMagicCircleQuad(mat, vc, pos.add(0.0D, 0.05D, 0.0D), radius * 1.08F, 0.0F, el.midRgb, fade * 0.74F);
                        drawMagicCircleQuad(mat, vc, pos.add(0.0D, 0.065D, 0.0D), radius * 0.64F, 0.0F, CRYO_FACET_LIGHT, fade * 0.58F);
                    }
                }
                case HypostasisFxEntity.KIND_FALLING_SHELL_METEOR -> {
                    float radius = fx.getParam() * 1.06F;
                    if (age < HypostasisFxEntity.METEOR_FALL_TICKS) {
                        float warnP = age / HypostasisFxEntity.METEOR_FALL_TICKS;
                        drawMagicCircleQuad(mat, vc, pos.add(0.0D, 0.05D, 0.0D), radius, 0.0F, el.midRgb, 0.72F);
                        drawMagicCircleQuad(mat, vc, pos.add(0.0D, 0.07D, 0.0D),
                                radius * (1.10F - warnP * 0.82F), 0.0F, el.coreRgb, 0.88F);
                    } else {
                        float fade = 1.0F - Mth.clamp((age - HypostasisFxEntity.METEOR_FALL_TICKS) / 10.0F, 0.0F, 1.0F);
                        drawMagicCircleQuad(mat, vc, pos.add(0.0D, 0.06D, 0.0D), radius * (1.02F + (1.0F - fade) * 0.28F),
                                0.0F, el.coreRgb, fade * 0.68F);
                    }
                }
                case HypostasisFxEntity.KIND_GEO_STONE_STELE -> {
                    float radius = fx.getParam() * 1.08F;
                    if (age < HypostasisFxEntity.STELE_WARN_TICKS) {
                        float warnP = age / HypostasisFxEntity.STELE_WARN_TICKS;
                        drawMagicCircleQuad(mat, vc, pos.add(0.0D, 0.05D, 0.0D), radius, 0.0F, el.midRgb, 0.72F);
                        drawMagicCircleQuad(mat, vc, pos.add(0.0D, 0.07D, 0.0D),
                                radius * (1.08F - warnP * 0.76F), 0.0F, el.coreRgb, 0.86F);
                    } else {
                        float fade = 1.0F - Mth.clamp((age - HypostasisFxEntity.STELE_WARN_TICKS) / 22.0F, 0.0F, 1.0F);
                        drawMagicCircleQuad(mat, vc, pos.add(0.0D, 0.05D, 0.0D), radius * 1.12F, 0.0F, el.midRgb, fade * 0.52F);
                    }
                }
                case HypostasisFxEntity.KIND_HAZARD_ZONE -> {
                    float fade = progress > 0.85F ? (1.0F - progress) / 0.15F : Math.min(1.0F, age / 6.0F);
                    float pulse = 0.90F + 0.10F * Mth.sin(age * 0.30F);
                    drawMagicCircleQuad(mat, vc, pos.add(0.0D, 0.05D, 0.0D), fx.getParam() * 1.04F, 0.0F, el.midRgb, 0.62F * fade * pulse);
                }
                case HypostasisFxEntity.KIND_UPWARD_WIND_FIELD -> {
                    float fade = progress > 0.88F ? (1.0F - progress) / 0.12F : 1.0F;
                    drawMagicCircleQuad(mat, vc, pos.add(0.0D, 0.06D, 0.0D), fx.getParam() * 1.10F, age * 0.10F, el.midRgb, 0.68F * fade);
                }
                case HypostasisFxEntity.KIND_GEO_SHIELD_DOME -> {
                    float fade = progress > 0.85F ? (1.0F - progress) / 0.15F : 1.0F;
                    drawMagicCircleQuad(mat, vc, pos.add(0.0D, 0.06D, 0.0D), fx.getParam() * 1.04F, 0.0F, HypostasisElement.GEO.midRgb, 0.78F * fade);
                }
                case HypostasisFxEntity.KIND_MOVING_TORNADO -> {
                    float fade = progress > 0.85F ? (1.0F - progress) / 0.15F : 1.0F;
                    drawMagicCircleQuad(mat, vc, pos.add(0.0D, 0.06D, 0.0D), 1.95F, age * 0.25F, el.midRgb, 0.66F * fade);
                }
                case HypostasisFxEntity.KIND_HYDRO_RAINSTORM -> {
                    float fade = progress > 0.85F ? (1.0F - progress) / 0.15F : Math.min(1.0F, age / 6.0F);
                    float pulse = 0.92F + 0.08F * Mth.sin(age * 0.36F);
                    drawMagicCircleQuad(mat, vc, pos.add(0.0D, 0.06D, 0.0D), fx.getParam() * 1.03F, age * 0.06F,
                            HypostasisElement.HYDRO.midRgb, 0.72F * fade * pulse);
                    // 地面动态扩展的双重雨滴涟漪环
                    float rip1 = (age * 0.085F) % 1.0F;
                    float rip2 = (age * 0.085F + 0.5F) % 1.0F;
                    drawMagicCircleQuad(mat, vc, pos.add(0.0D, 0.08D, 0.0D), fx.getParam() * (0.20F + rip1 * 0.78F), 0.0F,
                            HypostasisElement.HYDRO.coreRgb, 0.55F * (1.0F - rip1) * fade);
                    drawMagicCircleQuad(mat, vc, pos.add(0.0D, 0.09D, 0.0D), fx.getParam() * (0.20F + rip2 * 0.78F), 0.0F,
                            HypostasisElement.HYDRO.coreRgb, 0.55F * (1.0F - rip2) * fade);
                }
                case HypostasisFxEntity.KIND_DENDRO_VINE_SPIKE -> {
                    float r = fx.getParam();
                    if (age < HypostasisFxEntity.VINE_SPIKE_WARN_TICKS) {
                        float warnP = age / HypostasisFxEntity.VINE_SPIKE_WARN_TICKS;
                        drawMagicCircleQuad(mat, vc, pos.add(0.0D, 0.05D, 0.0D), r * 1.08F, 0.0F, el.midRgb, 0.76F);
                        drawMagicCircleQuad(mat, vc, pos.add(0.0D, 0.07D, 0.0D), r * (1.10F - warnP * 0.74F), 0.0F, el.coreRgb, 0.88F);
                    } else if (age < HypostasisFxEntity.VINE_SPIKE_SECOND_TICKS) {
                        float p2 = (age - HypostasisFxEntity.VINE_SPIKE_WARN_TICKS) / (float) (HypostasisFxEntity.VINE_SPIKE_SECOND_TICKS - HypostasisFxEntity.VINE_SPIKE_WARN_TICKS);
                        drawMagicCircleQuad(mat, vc, pos.add(0.0D, 0.05D, 0.0D), r + p2 * 0.90F, 0.0F, el.midRgb, 0.62F + 0.24F * p2);
                    } else {
                        float fade = 1.0F - Mth.clamp((age - HypostasisFxEntity.VINE_SPIKE_SECOND_TICKS) / 14.0F, 0.0F, 1.0F);
                        drawMagicCircleQuad(mat, vc, pos.add(0.0D, 0.06D, 0.0D), (r + 0.90F) * 1.12F, 0.0F, el.midRgb, 0.72F * fade);
                    }
                }
                default -> {
                }
            }
        }
    }

    // ==================== Pass 2: 刀锋羽化冲击波气浪环 ====================

    private static void renderShockwavesPass(Matrix4f mat, VertexConsumer vc,
                                             List<AbstractHypostasisEntity> bosses,
                                             List<HypostasisFxEntity> fxList,
                                             float pt) {
        for (AbstractHypostasisEntity boss : bosses) {
            if (boss instanceof AnemoHypostasisEntity anemo
                    && anemo.getStateId() == AnemoHypostasisEntity.STATE_VACUUM_STORM
                    && anemo.getStateTick() >= 8 && anemo.getStateTick() <= 58) {
                Vec3 base = lerpPos(anemo, pt);
                for (int ring = 0; ring < 3; ring++) {
                    float phase = ((anemo.tickCount + pt) * 0.065F + ring * 0.33F) % 1.0F;
                    float r = Mth.lerp(1.0F - phase, 1.3F, 13.0F);
                    drawShockwaveQuad(mat, vc, base.add(0.0D, 0.18D + phase * 1.3D, 0.0D),
                            r, phase * 4.0F, HypostasisElement.ANEMO.midRgb, 0.58F * (1.0F - phase * 0.45F));
                }
            } else if (boss instanceof DendroHypostasisEntity dendro && dendro.getContractingRingRadius() > 0.5F) {
                // 荆棘囚环地面收缩光圈：仅在未烧开缺口的扇区渲染，被火烧穿后真实断开！
                if (dendro.getBurnedGapAngle() < -100.0F) {
                    float r = dendro.getContractingRingRadius();
                    Vec3 base = lerpPos(dendro, pt).add(0.0D, 0.12D, 0.0D);
                    drawShockwaveQuad(mat, vc, base, r * 1.05F, -(dendro.tickCount + pt) * 0.06F, HypostasisElement.DENDRO.midRgb, 0.66F);
                }
            }
        }

        for (HypostasisFxEntity fx : fxList) {
            HypostasisElement el = fx.getElement();
            Vec3 pos = lerpPos(fx, pt);
            float age = fx.getAge(pt);
            float maxLife = Math.max(1, fx.getMaxLife());
            float progress = Mth.clamp(age / maxLife, 0.0F, 1.0F);

            switch (fx.getKind()) {
                case HypostasisFxEntity.KIND_EXPANDING_WAVE -> {
                    float waveP = Mth.clamp(age / HypostasisFxEntity.WAVE_TOTAL_TICKS, 0.0F, 1.0F);
                    float curR = Mth.lerp(waveP, 1.3F, fx.getParam() * 1.06F);
                    float fade = (1.0F - waveP * 0.72F);
                    drawShockwaveQuad(mat, vc, pos.add(0.0D, 0.10D, 0.0D), curR, age * 0.06F, el.midRgb, fade * 0.88F);
                    drawShockwaveQuad(mat, vc, pos.add(0.0D, 0.18D, 0.0D), curR * 0.96F, -age * 0.09F, el.coreRgb, fade * 0.75F);
                }
                case HypostasisFxEntity.KIND_BURST -> {
                    // 精简清爽爆破冲击环：主水平气浪环 + 轻微淡雅倾角闪环（去除 3 层叠加发糊感）
                    float ease = 1.0F - (1.0F - progress) * (1.0F - progress);
                    float r = fx.getParam() * (0.48F + ease * 1.55F);
                    float alpha = (1.0F - progress) * 0.78F;
                    drawShockwaveQuad(mat, vc, pos, r, age * 0.12F, el.midRgb, alpha);
                    drawTiltedShockwaveQuad(mat, vc, pos, r * 0.82F, age * 0.16F, 0.55F, el.coreRgb, alpha * 0.52F);
                }
                case HypostasisFxEntity.KIND_DELAYED_STRIKE -> {
                    if (age >= HypostasisFxEntity.STRIKE_WARN_TICKS) {
                        float p = Mth.clamp((age - HypostasisFxEntity.STRIKE_WARN_TICKS) / 11.0F, 0.0F, 1.0F);
                        float fade = 1.0F - p;
                        // 主冲击波使用高饱和元素中色，内圈叠一道细亮核心波，避免落点环惨白发灰
                        drawShockwaveQuad(mat, vc, pos.add(0.0D, 0.12D, 0.0D),
                                fx.getParam() * (0.78F + p * 1.08F), age * 0.12F, el.midRgb, fade * 0.92F);
                        drawShockwaveQuad(mat, vc, pos.add(0.0D, 0.16D, 0.0D),
                                fx.getParam() * (0.58F + p * 0.86F), -age * 0.15F, el.coreRgb, fade * 0.65F);
                    }
                }
                case HypostasisFxEntity.KIND_CRYO_ICE_SPIKE -> {
                    // 破土瞬间爆发双层冰霜冲击气浪环，强化冰簇炸裂破冰的力量感
                    if (age >= HypostasisFxEntity.CRYO_SPIKE_WARN_TICKS) {
                        float p = Mth.clamp((age - HypostasisFxEntity.CRYO_SPIKE_WARN_TICKS) / 9.5F, 0.0F, 1.0F);
                        if (p < 1.0F) {
                            float ease = 1.0F - (1.0F - p) * (1.0F - p);
                            float fade = 1.0F - p;
                            drawShockwaveQuad(mat, vc, pos.add(0.0D, 0.10D, 0.0D),
                                    fx.getParam() * (0.48F + ease * 0.82F), age * 0.10F, el.midRgb, fade * 0.86F);
                            drawShockwaveQuad(mat, vc, pos.add(0.0D, 0.15D, 0.0D),
                                    fx.getParam() * (0.34F + ease * 0.62F), -age * 0.14F, CRYO_FACET_LIGHT, fade * 0.64F);
                        }
                    }
                }
                default -> {
                }
            }
        }
    }

    // ==================== Pass 3: 等离子流动光束、3D 新月剑气刀光与双螺旋流光带 ====================

    private static void renderEnergyStreamsPass(Matrix4f mat, VertexConsumer vc, ClientLevel level,
                                                List<AbstractHypostasisEntity> bosses,
                                                List<HypostasisFxEntity> fxList,
                                                List<RevivalPrismEntity> prisms,
                                                List<ElementalConstructEntity> constructs,
                                                List<DendroPithEntity> piths,
                                                Map<Integer, List<ElectroPrisonPillarEntity>> pillarGroups,
                                                float pt) {
        for (AbstractHypostasisEntity boss : bosses) {
            Vec3 c = lerpPos(boss, pt).add(0.0D, 1.22D, 0.0D);
            float t = boss.tickCount + pt;

            if (boss instanceof ElectroHypostasisEntity electro && electro.isFiringRotatingLasers()) {
                Vec3 origin = lerpPos(electro, pt).add(0.0D, 1.15D, 0.0D);
                float baseDeg = electro.getCurrentLaserAngleDegrees(pt);
                float uScroll = -t * 0.16F;
                for (int arm = 0; arm < 4; arm++) {
                    float rad = (baseDeg + arm * 90.0F) * Mth.DEG_TO_RAD;
                    Vec3 dir = new Vec3(-Mth.sin(rad), 0.0D, Mth.cos(rad));
                    Vec3 start = origin.add(dir.scale(1.75D));
                    Vec3 end = origin.add(dir.scale(16.0D));
                    drawFlowingBeam(mat, vc, start, end, 0.44F, uScroll, HypostasisElement.ELECTRO);
                }
            } else if (boss instanceof GeoHypostasisEntity geo && (geo.getStateId() == GeoHypostasisEntity.STATE_HIGH_RESONANCE
                    || geo.getStateId() == GeoHypostasisEntity.STATE_SHOCKWAVE
                    || geo.isInRevivalPhase())) {
                for (BasaltPillarEntity p : level.getEntitiesOfClass(BasaltPillarEntity.class, geo.getBoundingBox().inflate(24.0D))) {
                    if (p.isAlive() && p.isRevivalPillar() == geo.isInRevivalPhase()) {
                        Vec3 pillarTop = lerpPos(p, pt).add(0.0D, 2.25D, 0.0D);
                        if (geo.isInRevivalPhase()) {
                            drawFlowingBeam(mat, vc, pillarTop, c, 0.26F, -t * 0.14F, HypostasisElement.GEO);
                        } else {
                            drawFlowingBeam(mat, vc, c, pillarTop, 0.24F, -t * 0.12F, HypostasisElement.GEO);
                        }
                    }
                }
            } else if (boss instanceof CryoHypostasisEntity cryo && cryo.getStateId() == CryoHypostasisEntity.STATE_FROST_WHEEL
                    && cryo.getStateTick() >= 8 && cryo.getStateTick() <= 66) {
                // 冰轮华尔兹高速翻滚时的竖直寒冰轮刃极光环
                drawTiltedStreamOrbit(mat, vc, c.add(0.0D, 0.25D, 0.0D), 2.15F, 0.34F,
                        -t * 0.42F, 1.48F, -t * 0.18F, HypostasisElement.CRYO.coreRgb, 0.86F);
                drawTiltedStreamOrbit(mat, vc, c.add(0.0D, 0.25D, 0.0D), 1.85F, 0.22F,
                        -t * 0.48F, 1.48F, -t * 0.20F, HypostasisElement.CRYO.midRgb, 0.72F);
            } else if (boss instanceof PyroHypostasisEntity pyro && pyro.getStateId() == PyroHypostasisEntity.STATE_NUKE
                    && pyro.getStateTick() < 52) {
                // 核爆新星向心汇聚的高能等离子烈焰流带
                float p = Mth.clamp((pyro.getStateTick() + pt) / 52.0F, 0.0F, 1.0F);
                float r = Mth.lerp(p, 5.2F, 1.6F);
                for (int s = 0; s < 3; s++) {
                    float phase = t * 0.28F + (float) (Math.PI * 2.0D * s / 3.0D);
                    drawHelicalStreamRibbon(mat, vc, lerpPos(pyro, pt).add(0.0D, 0.2D, 0.0D),
                            r, r * 0.45F, 3.6F, 1.6F, phase, 0.36F, -t * 0.16F,
                            s == 0 ? HypostasisElement.PYRO.coreRgb : HypostasisElement.PYRO.midRgb, 0.88F, 22);
                }
            } else if (boss instanceof PyroHypostasisEntity pyro && pyro.getStateId() == PyroHypostasisEntity.STATE_FIRE_BALL
                    && pyro.getStateTick() >= 14 && pyro.getStateTick() <= 58) {
                // 烈焰滚球高速翻滚时的竖直炽焰轮环流光
                drawTiltedStreamOrbit(mat, vc, c.add(0.0D, 0.20D, 0.0D), 2.35F, 0.40F,
                        -t * 0.45F, 1.48F, -t * 0.20F, HypostasisElement.PYRO.coreRgb, 0.90F);
                drawTiltedStreamOrbit(mat, vc, c.add(0.0D, 0.20D, 0.0D), 2.10F, 0.30F,
                        -t * 0.50F, 1.48F, -t * 0.22F, HypostasisElement.PYRO.midRgb, 0.80F);
            } else if (boss instanceof PyroHypostasisEntity pyro && pyro.isIgnited() && !pyro.isInRevivalPhase()) {
                // 燃素态保留克制跃动火焰流带，取代原先的科幻蜂巢球壳
                drawTiltedStreamOrbit(mat, vc, c, 1.62F, 0.22F, t * 0.15F, 0.42F, -t * 0.10F, HypostasisElement.PYRO.midRgb, 0.68F);
                drawTiltedStreamOrbit(mat, vc, c, 1.50F, 0.16F, -t * 0.18F, -0.48F, -t * 0.12F, HypostasisElement.PYRO.coreRgb, 0.62F);
            } else if (boss instanceof HydroHypostasisEntity hydro && hydro.getStateId() == HydroHypostasisEntity.STATE_RAINSTORM_MAELSTROM
                    && hydro.getStateTick() >= 10 && hydro.getStateTick() <= 74) {
                // 暴雨漩涡中心高速旋升的双螺旋水龙卷流光柱
                Vec3 base = lerpPos(hydro, pt).add(0.0D, 0.15D, 0.0D);
                for (int s = 0; s < 3; s++) {
                    float phase = t * 0.34F + (float) (Math.PI * 2.0D * s / 3.0D);
                    drawHelicalStreamRibbon(mat, vc, base, 0.95F, 2.95F, 5.4F, 2.2F, phase, 0.44F, -t * 0.16F,
                            s == 0 ? HypostasisElement.HYDRO.coreRgb : HypostasisElement.HYDRO.midRgb, 0.82F, 24);
                }
            } else if (boss instanceof DendroHypostasisEntity dendro && dendro.getContractingRingRadius() > 0.5F) {
                // 荆棘囚环贴地灵脉底环（去除原先横穿藤墙半腰的灰白塑料光带，仅保留贴地柔和翠绿根脉光圈，烧穿缺口同步断开）
                float ringR = dendro.getContractingRingRadius();
                Vec3 base = lerpPos(dendro, pt).add(0.0D, 0.06D, 0.0D);
                drawGappedRingRibbon(mat, vc, base, ringR, 0.08F, 0.12F, -t * 0.06F, dendro, HypostasisElement.DENDRO.midRgb, 0.58F, 36);
            }
        }

        // 落雷囚笼八边形流动雷电光幕与顶梁等离子束（仅连接索引相邻且均存活的雷柱，击碎柱子后真实呈现逃生缺口）
        for (List<ElectroPrisonPillarEntity> group : pillarGroups.values()) {
            if (group.size() >= 2) {
                ElectroPrisonPillarEntity[] slots = new ElectroPrisonPillarEntity[8];
                for (ElectroPrisonPillarEntity p : group) {
                    int idx = p.getPillarIndex();
                    if (idx >= 0 && idx < 8) {
                        slots[idx] = p;
                    }
                }
                float uScroll = -(group.getFirst().tickCount + pt) * 0.09F;
                for (int i = 0; i < 8; i++) {
                    ElectroPrisonPillarEntity a = slots[i];
                    ElectroPrisonPillarEntity b = slots[(i + 1) & 7];
                    if (a != null && b != null) {
                        Vec3 pa = lerpPos(a, pt);
                        Vec3 pb = lerpPos(b, pt);
                        drawFlowingCurtain(mat, vc, pa, pb, 0.20F, 2.20F, uScroll, HypostasisElement.ELECTRO.midRgb, 0.48F);
                        drawFlowingBeam(mat, vc, pa.add(0.0D, 1.95D, 0.0D), pb.add(0.0D, 1.95D, 0.0D), 0.18F, uScroll * 1.5F, HypostasisElement.ELECTRO);
                    }
                }
            }
        }

        for (RevivalPrismEntity prism : prisms) {
            ElectroHypostasisEntity owner = prism.resolveOwner();
            if (owner != null && owner.isAlive()) {
                drawFlowingBeam(mat, vc, lerpPos(prism, pt).add(0.0D, 0.95D, 0.0D),
                        lerpPos(owner, pt).add(0.0D, 1.15D, 0.0D), 0.24F, -(prism.tickCount + pt) * 0.14F, HypostasisElement.ELECTRO);
            }
        }

        for (ElementalConstructEntity con : constructs) {
            if (con.getConstructType() == ElementalConstructEntity.TYPE_PYRO_TINDER) {
                Entity owner = level.getEntity(con.getOwnerId());
                if (owner != null && owner.isAlive()) {
                    drawFlowingBeam(mat, vc, lerpPos(con, pt).add(0.0D, 0.5D, 0.0D),
                            lerpPos(owner, pt).add(0.0D, 1.15D, 0.0D), 0.22F, -(con.tickCount + pt) * 0.12F, HypostasisElement.PYRO);
                }
            } else if (con.getConstructType() == ElementalConstructEntity.TYPE_ANEMO_WIND_ORB) {
                HypostasisElement orbEl = con.getInfusedElement();
                float ot = con.tickCount + pt;
                Vec3 op = lerpPos(con, pt).add(0.0D, 0.45D, 0.0D);
                float ringAlpha = orbEl == HypostasisElement.ANEMO ? 0.52F : 0.85F;
                drawTiltedStreamOrbit(mat, vc, op, 0.72F, 0.14F, ot * 0.18F, 0.45F, -ot * 0.08F, orbEl.coreRgb, ringAlpha);
                if (orbEl != HypostasisElement.ANEMO) {
                    drawTiltedStreamOrbit(mat, vc, op, 0.86F, 0.16F, -ot * 0.20F, -0.50F, -ot * 0.10F, orbEl.midRgb, 0.78F);
                }
            }
        }

        for (DendroPithEntity pith : piths) {
            if (pith.getPithState() > DendroPithEntity.STATE_WITHERED) {
                DendroHypostasisEntity owner = pith.resolveOwner();
                if (owner != null && owner.isAlive()) {
                    float w = pith.getPithState() == DendroPithEntity.STATE_ACTIVATED ? 0.34F : 0.20F;
                    drawFlowingBeam(mat, vc, lerpPos(pith, pt).add(0.0D, 0.95D, 0.0D),
                            lerpPos(owner, pt).add(0.0D, 1.2D, 0.0D), w, -(pith.tickCount + pt) * 0.15F, HypostasisElement.DENDRO);
                }
            }
        }

        // 绘制全部特效实体的流光层（3D 新月剑气弧、双螺旋龙卷风、通天天罚光柱、折跃闪现光束、弹体长拖尾）
        for (HypostasisFxEntity fx : fxList) {
            HypostasisElement el = fx.getElement();
            Vec3 pos = lerpPos(fx, pt);
            float age = fx.getAge(pt);
            float maxLife = Math.max(1, fx.getMaxLife());
            float progress = Mth.clamp(age / maxLife, 0.0F, 1.0F);

            switch (fx.getKind()) {
                case HypostasisFxEntity.KIND_BLINK_TRAIL -> {
                    // 仅雷/风/岩闪现保留轻盈短瞬元素流光轨，火/水/冰/草潜地重组不再拉违和长光柱
                    if (el == HypostasisElement.ELECTRO || el == HypostasisElement.ANEMO || el == HypostasisElement.GEO) {
                        Vec3 end = new Vec3(fx.getAuxA(), fx.getAuxB(), fx.getAuxC());
                        float fade = 1.0F - progress;
                        drawFlowingBeamWithAlpha(mat, vc, pos, end, 0.24F * fade, -age * 0.22F, el, fade * 0.75F);
                    }
                }
                case HypostasisFxEntity.KIND_HOMING_SHARD, HypostasisFxEntity.KIND_PLAYER_ELEMENT_BOLT -> {
                    Vec3 vel = fx.getDeltaMovement();
                    float sc = Math.max(0.85F, fx.getParam());
                    Vec3 dir = vel.lengthSqr() > 1.0E-4D ? vel.normalize() : new Vec3(0.0D, 1.0D, 0.0D);
                    Vec3 tail = pos.subtract(dir.scale(2.05D * sc));
                    // 像素追踪冰矛改用尾随翻滚的 3D 小蓝冰方块颗粒，仅保留极短促轻薄寒雾尾迹以突出纯正像素轮廓
                    if (el == HypostasisElement.CRYO) {
                        drawTaperedStreamTrail(mat, vc, pos.subtract(dir.scale(1.45D * sc)),
                                pos.subtract(dir.scale(0.65D * sc)), 0.14F * sc, -age * 0.18F, el);
                    } else {
                        boolean sphericalOrb = (el == HypostasisElement.ELECTRO || el == HypostasisElement.PYRO);
                        Vec3 head = sphericalOrb ? pos.subtract(dir.scale(0.16D * sc)) : pos.add(dir.scale(0.35D * sc));
                        float trailWidth = (el == HypostasisElement.ELECTRO ? 0.26F : 0.34F) * sc;
                        drawTaperedStreamTrail(mat, vc, tail, head, trailWidth, -age * 0.20F, el);
                    }
                    if (el == HypostasisElement.ELECTRO) {
                        // 仅保留一道紧贴球体赤道外缘的纤细斜倾紫电环，避免双层宽带糊白球心
                        drawTiltedStreamOrbit(mat, vc, pos, 0.39F * sc, 0.034F * sc,
                                age * 0.36F + fx.getId() * 0.5F, 0.64F, -age * 0.22F, el.midRgb, 0.58F);
                    }
                }
                case HypostasisFxEntity.KIND_ELECTRO_CUBE_WAVE -> {
                    // 雷潮波纹 12 颗向外奔涌的雷球：每颗身后拉出短促径向紫电尾迹，增强向外扩散冲势
                    float waveP = Mth.clamp(age / HypostasisFxEntity.CUBE_WAVE_TOTAL_TICKS, 0.0F, 1.0F);
                    float curR = Mth.lerp(waveP, 1.4F, fx.getParam());
                    float fade = waveP > 0.80F ? (1.0F - waveP) / 0.20F : Math.min(1.0F, age / 2.5F);
                    int count = Math.max(6, Math.round(fx.getAuxA()));
                    float rotBase = fx.getAuxB();
                    for (int i = 0; i < count; i++) {
                        Vec3 orbPos = computeElectroWaveOrbPos(pos, curR, waveP, rotBase, i, count);
                        double ang = rotBase + (Math.PI * 2.0D * i) / count;
                        Vec3 radialDir = new Vec3(Math.cos(ang), 0.0D, Math.sin(ang));
                        Vec3 wakeTail = orbPos.subtract(radialDir.scale(0.95D)).add(0.0D, -0.10D, 0.0D);
                        Vec3 wakeHead = orbPos.subtract(radialDir.scale(0.18D));
                        drawTaperedStreamTrail(mat, vc, wakeTail, wakeHead, 0.22F * fade, -age * 0.24F - i * 0.2F, el);
                    }
                }
                case HypostasisFxEntity.KIND_DELAYED_STRIKE -> {
                    if (age >= HypostasisFxEntity.STRIKE_WARN_TICKS) {
                        float strikeFade = 1.0F - Mth.clamp((age - HypostasisFxEntity.STRIKE_WARN_TICKS) / 11.0F, 0.0F, 1.0F);
                        drawFlowingBeamWithAlpha(mat, vc, pos, pos.add(0.0D, 11.5D, 0.0D),
                                fx.getParam() * 0.32F * strikeFade, -age * 0.25F, el, strikeFade * 0.80F);
                    }
                }
                case HypostasisFxEntity.KIND_MOVING_TORNADO -> {
                    float fade = progress > 0.85F ? (1.0F - progress) / 0.15F : Math.min(1.0F, age / 5.0F);
                    for (int s = 0; s < 3; s++) {
                        float phase = age * 0.36F + (float) (Math.PI * 2.0D * s / 3.0D);
                        float[] col = (s == 0) ? el.coreRgb : el.midRgb;
                        drawHelicalStreamRibbon(mat, vc, pos.add(0.0D, 0.1D, 0.0D),
                                0.65F, 2.45F, 5.2F, 2.2F, phase, 0.48F, -age * 0.14F, col, 0.80F * fade, 26);
                    }
                }
                case HypostasisFxEntity.KIND_UPWARD_WIND_FIELD -> {
                    // 4 条双半径交错螺旋上升气流带，告别双丝弹簧感
                    float fade = progress > 0.88F ? (1.0F - progress) / 0.12F : 1.0F;
                    float r = fx.getParam();
                    for (int s = 0; s < 4; s++) {
                        boolean inner = (s >= 2);
                        float phase = age * (inner ? 0.28F : 0.18F) + (float) (Math.PI * (s % 2) + (inner ? 0.85D : 0.0D));
                        float rb = inner ? r * 0.56F : r * 0.96F;
                        float rt = inner ? r * 0.42F : r * 0.82F;
                        drawHelicalStreamRibbon(mat, vc, pos.add(0.0D, 0.1D, 0.0D),
                                rb, rt, 5.8F, inner ? 2.1F : 1.6F, phase, inner ? 0.26F : 0.36F,
                                -age * 0.12F, inner ? el.coreRgb : el.midRgb, (inner ? 0.68F : 0.64F) * fade, 24);
                    }
                }
                case HypostasisFxEntity.KIND_EXPANDING_WAVE -> {
                    float waveP = Mth.clamp(age / HypostasisFxEntity.WAVE_TOTAL_TICKS, 0.0F, 1.0F);
                    float curR = Mth.lerp(waveP, 1.2F, fx.getParam());
                    float fade = 1.0F - waveP * 0.75F;
                    drawHelicalStreamRibbon(mat, vc, pos.add(0.0D, 0.06D, 0.0D),
                            curR, curR * 0.96F, 0.62F, 1.0F, age * 0.05F, 0.32F, -age * 0.12F, el.midRgb, fade * 0.72F, 36);
                }
                case HypostasisFxEntity.KIND_WIND_BLADE_WALL -> {
                    // 无相之风「风蝶俯冲」二段：高耸前凸的 5 层立体像素疾风风暴墙 + 底部双旋风涡环
                    float fade = progress > 0.80F ? (1.0F - progress) / 0.20F : Math.min(1.0F, age / 3.0F);
                    float yawDeg = fx.getAuxA();
                    float width = Math.max(4.4F, fx.getAuxB());
                    float height = Math.max(3.8F, fx.getAuxC());
                    drawWindGustWall(mat, vc, pos, yawDeg, width, height, age, fade);
                    drawTiltedStreamOrbit(mat, vc, pos.add(0.0D, 0.26D, 0.0D), width * 0.42F, 0.28F,
                            age * 0.34F, 0.14F, -age * 0.16F, HypostasisElement.ANEMO.midRgb, 0.76F * fade);
                    drawTiltedStreamOrbit(mat, vc, pos.add(0.0D, 0.55D, 0.0D), width * 0.28F, 0.22F,
                            -age * 0.40F, -0.18F, -age * 0.18F, HypostasisElement.ANEMO.coreRgb, 0.72F * fade);
                }
                case HypostasisFxEntity.KIND_FALLING_SHELL_METEOR -> {
                    // 高空下坠风陨/岩陨/熔火之柱：拉长彗星尾焰 + 环绕底部的双层破风/烈焰激波气环
                    if (age < HypostasisFxEntity.METEOR_FALL_TICKS) {
                        float fallP = Mth.clamp(age / HypostasisFxEntity.METEOR_FALL_TICKS, 0.0F, 1.0F);
                        float cubeHalf = Math.max(0.55F, fx.getAuxA() * 0.5F);
                        double yCur = Mth.lerp(fallP * fallP, 18.0D, cubeHalf);
                        Vec3 meteorPos = pos.add(0.0D, yCur, 0.0D);
                        drawFlowingBeamWithAlpha(mat, vc, meteorPos.add(0.0D, 6.8D, 0.0D), meteorPos.add(0.0D, -0.2D, 0.0D),
                                cubeHalf * 0.78F, -age * 0.34F, el, 0.86F);
                        drawTiltedStreamOrbit(mat, vc, meteorPos.add(0.0D, -cubeHalf * 0.35D, 0.0D),
                                cubeHalf * 1.75F, 0.32F, age * 0.42F, 0.12F, -age * 0.22F, el.midRgb, 0.82F);
                        drawTiltedStreamOrbit(mat, vc, meteorPos.add(0.0D, cubeHalf * 0.45D, 0.0D),
                                cubeHalf * 1.32F, 0.22F, -age * 0.50F, -0.14F, -age * 0.24F, el.coreRgb, 0.78F);
                    }
                }
                case HypostasisFxEntity.KIND_HYDRO_DOLPHIN -> {
                    // 跃水海豚尾迹流光水帘
                    Vec3 vel = fx.getDeltaMovement();
                    float sc = Math.max(0.75F, fx.getParam());
                    Vec3 dir = vel.lengthSqr() > 1.0E-4D ? vel.normalize() : new Vec3(0.0D, 1.0D, 0.0D);
                    drawTaperedStreamTrail(mat, vc, pos.subtract(dir.scale(2.4D * sc)), pos.add(dir.scale(0.35D * sc)),
                            0.42F * sc, -age * 0.24F, HypostasisElement.HYDRO);
                }
                case HypostasisFxEntity.KIND_DENDRO_THROW_CUBE -> {
                    Vec3 vel = fx.getDeltaMovement();
                    Vec3 dir = vel.lengthSqr() > 1.0E-4D ? vel.normalize() : new Vec3(0.0D, 1.0D, 0.0D);
                    drawTaperedStreamTrail(mat, vc, pos.subtract(dir.scale(2.1D)), pos.add(dir.scale(0.25D)),
                            0.36F, -age * 0.22F, HypostasisElement.DENDRO);
                }
                case HypostasisFxEntity.KIND_HYDRO_RAINSTORM -> {
                    // 暴雨漩涡重构：顶部 3 层立体盘旋乌云涡斗 + 22 段错落高速斜落像素雨箭（彻底消灭“蓝鸟笼”直棍！）
                    float fade = progress > 0.85F ? (1.0F - progress) / 0.15F : Math.min(1.0F, age / 6.0F);
                    float r = fx.getParam();
                    Vec3 cloudCenter = pos.add(0.0D, 5.9D, 0.0D);
                    drawTiltedStreamOrbit(mat, vc, cloudCenter.add(0.0D, 0.35D, 0.0D), r * 1.02F, 0.56F, age * 0.20F, 0.06F, -age * 0.12F,
                            HypostasisElement.HYDRO.haloRgb, 0.86F * fade);
                    drawTiltedStreamOrbit(mat, vc, cloudCenter, r * 0.78F, 0.48F, -age * 0.26F, -0.05F, -age * 0.15F,
                            HypostasisElement.HYDRO.midRgb, 0.84F * fade);
                    drawTiltedStreamOrbit(mat, vc, cloudCenter.add(0.0D, -0.45D, 0.0D), r * 0.46F, 0.34F, age * 0.34F, 0.08F, -age * 0.18F,
                            HypostasisElement.HYDRO.coreRgb, 0.76F * fade);
                    for (int k = 0; k < 22; k++) {
                        // 每条雨箭按独立相位从云底高速倾泻至地面，带 18° 斜风倾角与头尾渐隐
                        float cycle = (age * 0.115F + ((k * 0.373F) % 1.0F)) % 1.0F;
                        float dropFade = Mth.sin(cycle * Mth.PI);
                        double ang = fx.getAuxA() + k * 2.39996D + age * 0.025D;
                        double rr = r * (0.16D + ((k * 29) % 17) / 17.0D * 0.80D);
                        double yHead = 5.45D - cycle * 5.25D;
                        double streakLen = 1.45D + (k % 3) * 0.32D;
                        Vec3 head = pos.add(Math.cos(ang) * rr + cycle * 0.95D, yHead, Math.sin(ang) * rr - cycle * 0.55D);
                        Vec3 tail = head.add(-0.28D, streakLen, 0.16D);
                        drawFlowingBeamWithAlpha(mat, vc, tail, head, 0.068F, -age * 0.55F + k * 0.27F,
                                HypostasisElement.HYDRO, 0.78F * fade * dropFade);
                    }
                }
                default -> {
                }
            }
        }
    }

    // ==================== Pass 4A: 六角结晶护盾力场（仅限岩护盾穹顶罩与冰凛冬护盾） ====================

    private static void renderHexShieldsPass(Matrix4f mat, VertexConsumer vc,
                                             List<AbstractHypostasisEntity> bosses,
                                             List<HypostasisFxEntity> fxList,
                                             float pt) {
        for (AbstractHypostasisEntity boss : bosses) {
            if (boss instanceof CryoHypostasisEntity cryo && cryo.isInRevivalPhase()) {
                Vec3 c = lerpPos(cryo, pt).add(0.0D, 1.25D, 0.0D);
                drawTexturedSphereShell(mat, vc, c, 2.05F, (cryo.tickCount + pt) * 0.02F,
                        HypostasisElement.CRYO.coreRgb, 0.48F, 10, 18, 2.0F);
            }
        }

        for (HypostasisFxEntity fx : fxList) {
            if (fx.getKind() == HypostasisFxEntity.KIND_GEO_SHIELD_DOME) {
                Vec3 pos = lerpPos(fx, pt);
                float age = fx.getAge(pt);
                float progress = Mth.clamp(age / Math.max(1, fx.getMaxLife()), 0.0F, 1.0F);
                float fade = progress > 0.85F ? (1.0F - progress) / 0.15F : Math.min(1.0F, age / 5.0F);
                drawTexturedHemisphereDome(mat, vc, pos, fx.getParam(), age * 0.015F,
                        HypostasisElement.GEO.coreRgb, 0.62F * fade, 8, 20, 3.0F);
            }
        }
    }

    // ==================== Pass 4B: 光滑通透水膜球与核爆平滑日冕（零科幻蜂巢网格） ====================

    private static void renderSmoothBubbleShellsPass(Matrix4f mat, VertexConsumer vc,
                                                     List<AbstractHypostasisEntity> bosses,
                                                     List<HypostasisFxEntity> fxList,
                                                     float pt) {
        for (AbstractHypostasisEntity boss : bosses) {
            if (boss instanceof PyroHypostasisEntity pyro && pyro.getStateId() == PyroHypostasisEntity.STATE_NUKE
                    && pyro.getStateTick() < 52) {
                float p = Mth.clamp((pyro.getStateTick() + pt) / 52.0F, 0.0F, 1.0F);
                float r = Mth.lerp(p, 1.65F, 3.55F) + Mth.sin((pyro.tickCount + pt) * 1.1F) * 0.12F * p;
                Vec3 c = lerpPos(pyro, pt).add(0.0D, 1.85D, 0.0D);
                drawTexturedSphereShell(mat, vc, c, r, (pyro.tickCount + pt) * 0.05F,
                        HypostasisElement.PYRO.coreRgb, 0.36F + 0.34F * p, 10, 18, 1.5F);
            } else if (boss instanceof HydroHypostasisEntity hydro && hydro.getStateId() == HydroHypostasisEntity.STATE_BUBBLE_SUPPORT
                    && hydro.getStateTick() < 24) {
                float p = Mth.clamp((hydro.getStateTick() + pt) / 24.0F, 0.0F, 1.0F);
                float wobble = Mth.sin((hydro.tickCount + pt) * 0.85F) * 0.16F * p;
                Vec3 c = lerpPos(hydro, pt).add(0.0D, 1.65D, 0.0D);
                drawTexturedSphereShell(mat, vc, c, Mth.lerp(p, 1.65F, 3.25F) + wobble,
                        (hydro.tickCount + pt) * 0.03F, HypostasisElement.HYDRO.coreRgb, 0.54F, 10, 18, 1.4F);
            }
        }

        for (HypostasisFxEntity fx : fxList) {
            Vec3 pos = lerpPos(fx, pt);
            float age = fx.getAge(pt);
            switch (fx.getKind()) {
                case HypostasisFxEntity.KIND_HYDRO_TRAP_BUBBLE -> {
                    // 双层晶莹蔚蓝像素禁锢水泡（外层浓郁蔚蓝保白天辨识度 + 内层反向旋动高光水膜）
                    float wobble = 0.07F * Mth.sin(age * 0.25F);
                    Vec3 bc = pos.add(0.0D, 0.96D + wobble, 0.0D);
                    drawTexturedSphereShell(mat, vc, bc, 0.96F, age * 0.022F,
                            HypostasisElement.HYDRO.midRgb, 0.84F, 8, 16, 1.3F);
                    drawTexturedSphereShell(mat, vc, bc, 0.78F, -age * 0.030F,
                            HypostasisElement.HYDRO.coreRgb, 0.58F, 7, 14, 1.1F);
                }
                case HypostasisFxEntity.KIND_HYDRO_HEAL_ORB -> {
                    drawTexturedSphereShell(mat, vc, pos, 0.58F, age * 0.032F,
                            HypostasisElement.HYDRO.midRgb, 0.86F, 7, 14, 1.1F);
                    drawTexturedSphereShell(mat, vc, pos, 0.42F, -age * 0.040F,
                            HypostasisElement.HYDRO.coreRgb, 0.66F, 6, 12, 1.0F);
                }
                default -> {
                }
            }
        }
    }

    // ==================== Pass 5: 像素风 3D 专属实体几何（冰锥、荆棘、石碑、陨块、火蝶、海豚） ====================

    private static void renderCoresAndSolidsPass(Matrix4f mat, VertexConsumer vc,
                                                 List<AbstractHypostasisEntity> bosses,
                                                 List<HypostasisFxEntity> fxList,
                                                 Vec3 camPos,
                                                 Vec3 camLook,
                                                 float pt) {
        for (AbstractHypostasisEntity boss : bosses) {
            if (boss instanceof CryoHypostasisEntity cryo && cryo.getStateId() == CryoHypostasisEntity.STATE_PLUNGING_SHARDS
                    && cryo.getStateTick() >= 8 && cryo.getStateTick() <= 60) {
                // 冰棱骤雨期间环绕本体的 8 株纯正 MC 像素风冰障（倾斜 3D 蓝冰方柱底座 + 二值透明阶梯像素冰笋尖冠）
                Vec3 base = lerpPos(cryo, pt);
                float stAge = cryo.getStateTick() + pt;
                float emerge = Mth.clamp((stAge - 8.0F) / 4.5F, 0.0F, 1.0F);
                float retract = stAge > 55.0F ? Mth.clamp((60.5F - stAge) / 5.5F, 0.0F, 1.0F) : 1.0F;
                float hPop = (1.0F - (1.0F - emerge) * (1.0F - emerge)) * retract;
                float spin = (cryo.tickCount + pt) * 0.09F;
                for (int k = 0; k < 8; k++) {
                    double ang = spin + (Math.PI * 2.0D * k) / 8.0D;
                    double ox = Math.cos(ang);
                    double oz = Math.sin(ang);
                    Vec3 sp = base.add(ox * 3.85D, -0.05D, oz * 3.85D);
                    Vec3 axisEnd = sp.add(ox * 0.84D * hPop, 2.10D * hPop, oz * 0.84D * hPop);
                    drawOrientedIceCuboid(mat, vc, sp, sp.lerp(axisEnd, 0.48D), 0.22F * hPop, (float) ang, camPos, retract);
                    drawCrossedPixelSpire(mat, vc, sp.lerp(axisEnd, 0.14D), axisEnd, 0.48F * hPop, (float) ang + 0.35F, false, retract);
                }
            } else if (boss instanceof DendroHypostasisEntity dendro && dendro.getContractingRingRadius() > 0.5F) {
                // 荆棘囚环：纯 3D 立体双层麻花交织古藤横梁 + 18 株三段弓曲 3D 刺藤柱 + 3D 荧光三棱棘刺晶牙（彻底淘汰粗黑边 2D 仙人掌立牌！）
                drawDendroThornRing3D(mat, vc, dendro, lerpPos(dendro, pt), dendro.getContractingRingRadius(), dendro.tickCount + pt, camPos);
            }
        }

        for (HypostasisFxEntity fx : fxList) {
            HypostasisElement el = fx.getElement();
            Vec3 pos = lerpPos(fx, pt);
            float age = fx.getAge(pt);
            float maxLife = Math.max(1, fx.getMaxLife());
            float progress = Mth.clamp(age / maxLife, 0.0F, 1.0F);

            switch (fx.getKind()) {
                case HypostasisFxEntity.KIND_HOMING_SHARD, HypostasisFxEntity.KIND_PLAYER_ELEMENT_BOLT -> {
                    float sc = Math.max(0.85F, fx.getParam());
                    if (el == HypostasisElement.ELECTRO) {
                        // 无相之雷追踪雷球/玩家雷弹：内嵌原版末影水晶式对角斜立高速自旋的 3D 像素紫晶方块核
                        float pulse = 0.95F + 0.08F * Mth.sin(age * 0.80F + fx.getId());
                        float orbR = 0.34F * sc * pulse;
                        drawEndCrystalCube(mat, vc, pos, orbR * 0.44F, orbR * 0.56F, age * 0.34F + fx.getId(), camPos, el.midRgb, 0.92F);
                        drawEndCrystalCube(mat, vc, pos, orbR * 0.24F, orbR * 0.32F, -age * 0.48F, camPos, el.coreRgb, 0.98F);
                        break;
                    }
                    if (fx.getKind() == HypostasisFxEntity.KIND_HOMING_SHARD) {
                        if (el == HypostasisElement.CRYO) {
                            // 无相之冰「追踪冰刺」：纯正原版箭矢/三叉戟式十字正交 32x16 二值像素画冰棱飞矛 + 3D 蓝冰方条脊核 + 尾随翻滚小冰方块
                            Vec3 vel = fx.getDeltaMovement();
                            Vec3 dir = vel.lengthSqr() > 1.0E-4D ? vel.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
                            float roll = age * 0.16F + fx.getId() * 0.7F;
                            drawMcPixelFlyingIceLance(mat, vc, pos, dir, sc, roll, age, fx.getId(), camPos, 1.0F);
                        } else if (el == HypostasisElement.GEO) {
                            // 无相之岩：翻滚的錾制玄岩方块
                            draw3DCubePrism(mat, vc, pos, 0.34F * sc, age * 0.26F, age * 0.36F, camPos, el.midRgb, el.coreRgb, 0.96F);
                        } else if (el == HypostasisElement.ANEMO) {
                            // 无相之风：末影水晶式旋转青碧风晶方块核 + 四向二值像素疾风青羽翼刃
                            drawEndCrystalCube(mat, vc, pos, 0.24F * sc, 0.24F * sc, age * 0.45F, camPos, el.coreRgb, 0.96F);
                            for (int w = 0; w < 4; w++) {
                                double wa = age * 0.32D + w * (Math.PI * 0.5D);
                                Vec3 wRoot = pos.add(Math.cos(wa) * 0.12D * sc, 0.0D, Math.sin(wa) * 0.12D * sc);
                                Vec3 wTip = pos.add(Math.cos(wa) * 0.62D * sc, 0.0D, Math.sin(wa) * 0.62D * sc);
                                drawCrossedDirectedPixelSprite(mat, vc, wRoot, wTip, 0.24F * sc, 0.2F,
                                        0.625F, 0.25F, 0.75F, 0.50F, 1.0F);
                            }
                        } else if (el == HypostasisElement.PYRO) {
                            // 无相之火熔岩火球：内嵌末影水晶式旋转炽金方块核 + 视角自适应后掠二值像素火舌
                            Vec3 vel = fx.getDeltaMovement();
                            Vec3 dir = vel.lengthSqr() > 1.0E-4D ? vel.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
                            float sideVis = Mth.clamp(1.15F + (float) dir.dot(camLook), 0.15F, 1.0F);
                            drawCrossedVerticalPixelSprite(mat, vc, pos.subtract(dir.scale(0.18D * sc)),
                                    pos.subtract(dir.scale(1.02D * sc)), 0.38F * sc, age * 0.25F,
                                    0.75F, 0.00F, 0.875F, 0.25F, sideVis);
                            drawEndCrystalCube(mat, vc, pos, 0.16F * sc, 0.20F * sc, age * 0.36F, camPos, el.coreRgb, 0.96F);
                        } else if (el == HypostasisElement.HYDRO) {
                            // 无相之水：二段阶梯 3D 碧水长方柱飞弹 + 尾部二值像素飞沫冠
                            Vec3 vel = fx.getDeltaMovement();
                            Vec3 dir = vel.lengthSqr() > 1.0E-4D ? vel.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
                            drawOrientedColoredCuboid(mat, vc, pos.subtract(dir.scale(0.45D * sc)), pos.add(dir.scale(0.35D * sc)),
                                    0.18F * sc, age * 0.24F, T_HYDRO_BODY, camPos, el.midRgb, 0.94F);
                            drawOrientedColoredCuboid(mat, vc, pos.add(dir.scale(0.28D * sc)), pos.add(dir.scale(0.70D * sc)),
                                    0.11F * sc, age * 0.24F + 0.785F, T_HYDRO_BODY, camPos, el.coreRgb, 0.98F);
                            drawCrossedVerticalPixelSprite(mat, vc, pos.subtract(dir.scale(0.35D * sc)),
                                    pos.subtract(dir.scale(0.95D * sc)), 0.34F * sc, age * 0.20F,
                                    0.875F, 0.00F, 1.00F, 0.25F, 1.0F);
                        } else if (el == HypostasisElement.DENDRO) {
                            // 无相之草「泥淖飞球」：纯 3D 翻滚苍翠古藤孢子方块核 + 6 枚破壳刺出的 3D 荧光三棱棘刺角 + 环绕孢子小方块（零黑边贴纸！）
                            drawFullColorUvCube(mat, vc, pos, 0.24F * sc, age * 0.32F, new Vec3(0.35D, 0.90D, 0.25D).normalize(),
                                    0.8765F, 0.503F, 0.9985F, 0.747F, camPos, 0.98F);
                            for (int spk = 0; spk < 6; spk++) {
                                double a = age * 0.26D + spk * (Math.PI / 3.0D);
                                Vec3 sDir = new Vec3(Math.cos(a), (spk % 2 == 0 ? 0.48D : -0.48D), Math.sin(a)).normalize();
                                drawFullColorPyramidPoint(mat, vc, pos.add(sDir.scale(0.10D * sc)), pos.add(sDir.scale(0.58D * sc)),
                                        0.13F * sc, (float) a, 0.5015F, 0.753F, 0.6235F, 0.997F, camPos, 0.98F);
                            }
                            for (int sp = 0; sp < 2; sp++) {
                                double oa = -age * 0.42D + sp * Math.PI;
                                Vec3 orb = pos.add(Math.cos(oa) * 0.52D * sc, Math.sin(age * 0.3D + sp) * 0.18D * sc, Math.sin(oa) * 0.52D * sc);
                                drawFullColorUvCube(mat, vc, orb, 0.065F * sc, (float) oa, new Vec3(0.0D, 1.0D, 0.0D),
                                        0.505F, 0.756F, 0.565F, 0.860F, camPos, 0.92F);
                            }
                        } else {
                            drawEndCrystalCube(mat, vc, pos, 0.22F * sc, 0.34F * sc, age * 0.25F, camPos, el.midRgb, 0.88F);
                            drawEndCrystalCube(mat, vc, pos, 0.13F * sc, 0.20F * sc, -age * 0.30F, camPos, el.coreRgb, 0.96F);
                        }
                    } else {
                        drawEndCrystalCube(mat, vc, pos, 0.22F * sc, 0.34F * sc, age * 0.25F, camPos, el.midRgb, 0.88F);
                        drawEndCrystalCube(mat, vc, pos, 0.13F * sc, 0.20F * sc, -age * 0.30F, camPos, el.coreRgb, 0.96F);
                    }
                }
                case HypostasisFxEntity.KIND_ELECTRO_CUBE_WAVE -> {
                    // 雷潮波纹 12 颗跃动雷球：每颗深紫球腔内部包裹一枚末影水晶式翻滚的 3D 像素雷晶方块核
                    float waveP = Mth.clamp(age / HypostasisFxEntity.CUBE_WAVE_TOTAL_TICKS, 0.0F, 1.0F);
                    float curR = Mth.lerp(waveP, 1.4F, fx.getParam());
                    float fade = waveP > 0.80F ? (1.0F - waveP) / 0.20F : Math.min(1.0F, age / 2.5F);
                    int count = Math.max(6, Math.round(fx.getAuxA()));
                    float rotBase = fx.getAuxB();
                    for (int i = 0; i < count; i++) {
                        Vec3 orbPos = computeElectroWaveOrbPos(pos, curR, waveP, rotBase, i, count);
                        float pulse = 0.94F + 0.08F * Mth.sin(age * 0.65F + i);
                        float orbR = 0.44F * pulse;
                        drawEndCrystalCube(mat, vc, orbPos, orbR * 0.42F, orbR * 0.52F,
                                age * 0.36F + i * 0.85F, camPos, el.midRgb, 0.90F * fade);
                        drawEndCrystalCube(mat, vc, orbPos, orbR * 0.22F, orbR * 0.28F,
                                -age * 0.50F - i * 0.6F, camPos, el.coreRgb, 0.96F * fade);
                    }
                }
                case HypostasisFxEntity.KIND_FALLING_SHELL_METEOR -> {
                    // 无相之风「风陨坠落」/ 无相之岩「陨石岩雨」/ 无相之火「熔火之柱」：带背面剔除的 3D 錾制巨型方块
                    float cubeHalf = Math.max(0.55F, fx.getAuxA() * 0.5F);
                    float baseYaw = fx.getAuxB();
                    if (age < HypostasisFxEntity.METEOR_FALL_TICKS) {
                        float fallP = Mth.clamp(age / HypostasisFxEntity.METEOR_FALL_TICKS, 0.0F, 1.0F);
                        double yCur = Mth.lerp(fallP * fallP, 18.0D, cubeHalf);
                        Vec3 meteorPos = pos.add(0.0D, yCur, 0.0D);
                        draw3DCubePrism(mat, vc, meteorPos, cubeHalf, baseYaw + age * 0.24F, age * 0.32F,
                                camPos, el.midRgb, el.coreRgb, 0.98F);
                    } else {
                        // 砸地碎裂飞溅的 6 块 3D 崩解方块碎屑
                        float postP = Mth.clamp((age - HypostasisFxEntity.METEOR_FALL_TICKS) / 10.0F, 0.0F, 1.0F);
                        float fade = 1.0F - postP;
                        for (int k = 0; k < 6; k++) {
                            double ang = baseYaw + (Math.PI * 2.0D * k) / 6.0D;
                            double dist = 0.6D + postP * fx.getParam() * 1.15D;
                            double fy = 0.35D + Math.sin(postP * Math.PI) * 1.65D;
                            Vec3 fragPos = pos.add(Math.cos(ang) * dist, fy, Math.sin(ang) * dist);
                            draw3DCubePrism(mat, vc, fragPos, cubeHalf * 0.38F * (0.45F + 0.55F * fade),
                                    (float) ang + postP * 4.0F, postP * 5.0F, camPos, el.midRgb, el.coreRgb, 0.94F * fade);
                        }
                    }
                }
                case HypostasisFxEntity.KIND_GEO_STONE_STELE -> {
                    // 无相之岩「岩印镇压」/「重锤线性岩波」：三阶錾制玄岩石碑方柱 + 悬浮旋转岩晶顶块 + 崩裂岩石小方块
                    float hScale = Math.max(0.65F, fx.getAuxA());
                    float baseYaw = fx.getAuxB();
                    if (age < HypostasisFxEntity.STELE_WARN_TICKS) {
                        float pre = Mth.clamp(age / HypostasisFxEntity.STELE_WARN_TICKS, 0.0F, 1.0F);
                        drawGeoStoneSteleMonolith(mat, vc, pos, hScale * (0.16F + pre * 0.18F), baseYaw, age, camPos, el, 0.78F * pre);
                    } else {
                        float postAge = age - HypostasisFxEntity.STELE_WARN_TICKS;
                        float pop = Mth.clamp(postAge / 3.2F, 0.0F, 1.0F);
                        float popEase = 1.0F - (1.0F - pop) * (1.0F - pop);
                        float fade = postAge > 14.0F ? (1.0F - Mth.clamp((postAge - 14.0F) / 8.0F, 0.0F, 1.0F)) : 1.0F;
                        drawGeoStoneSteleMonolith(mat, vc, pos, hScale * popEase, baseYaw, age, camPos, el, fade);
                        if (postAge > 14.0F) {
                            float shP = Mth.clamp((postAge - 14.0F) / 8.0F, 0.0F, 1.0F);
                            float shFade = 1.0F - shP;
                            for (int s = 0; s < 4; s++) {
                                double sa = baseYaw + s * (Math.PI * 0.5D) + 0.4D;
                                Vec3 chip = pos.add(Math.cos(sa) * (0.55D + shP * 1.15D) * hScale,
                                        (0.65D + Math.sin(shP * Math.PI) * 0.85D) * hScale,
                                        Math.sin(sa) * (0.55D + shP * 1.15D) * hScale);
                                draw3DCubePrism(mat, vc, chip, 0.18F * hScale * (0.5F + 0.5F * shFade),
                                        (float) sa + shP * 3.0F, shP * 4.0F, camPos, el.midRgb, el.coreRgb, 0.94F * shFade);
                            }
                        }
                    }
                }
                case HypostasisFxEntity.KIND_CRYO_ICE_SPIKE -> {
                    float hScale = Math.max(0.65F, fx.getAuxA());
                    float baseYaw = fx.getAuxB();
                    if (age < HypostasisFxEntity.CRYO_SPIKE_WARN_TICKS) {
                        // 预警期：地面冒出蓄势颤动的 3D 蓝冰小方块与像素冰晶尖芽
                        float pre = Mth.clamp(age / HypostasisFxEntity.CRYO_SPIKE_WARN_TICKS, 0.0F, 1.0F);
                        float budEase = pre * pre;
                        Vec3 root = pos.add(0.0D, -0.06D, 0.0D);
                        drawOrientedIceCuboid(mat, vc, root, pos.add(0.0D, (0.18F + 0.34F * budEase) * hScale, 0.0D),
                                0.20F * hScale, baseYaw, camPos, 0.65F + 0.35F * pre);
                        drawCrossedPixelSpire(mat, vc, root, pos.add(0.0D, (0.32F + 0.68F * budEase) * hScale, 0.0D),
                                0.34F * hScale, baseYaw + 0.4F, false, 0.55F + 0.45F * pre);
                    } else {
                        float postAge = age - HypostasisFxEntity.CRYO_SPIKE_WARN_TICKS;
                        // 凌厉破冰穿刺弹性曲线：前 2.6 刻极速冲顶至 1.08x 过冲，随后顿挫回稳至 1.0x
                        float popScale;
                        if (postAge < 2.6F) {
                            float t = postAge / 2.6F;
                            popScale = (1.0F - (1.0F - t) * (1.0F - t)) * 1.08F;
                        } else if (postAge < 5.2F) {
                            popScale = Mth.lerp((postAge - 2.6F) / 2.6F, 1.08F, 1.00F);
                        } else {
                            popScale = 1.00F;
                        }
                        float fade = postAge > 11.0F ? (1.0F - Mth.clamp((postAge - 11.0F) / 5.0F, 0.0F, 1.0F)) : 1.0F;
                        drawMcPixelIceSpikeCluster(mat, vc, pos, hScale * popScale, baseYaw, camPos, fade);

                        // 终结崩碎阶段：按纯正 MC 方块语法炸裂飞溅出 6 块翻滚的 3D 蓝冰小方块！
                        if (postAge > 10.0F) {
                            float shP = Mth.clamp((postAge - 10.0F) / 6.0F, 0.0F, 1.0F);
                            float shFade = 1.0F - shP;
                            for (int s = 0; s < 6; s++) {
                                double sa = baseYaw + s * 1.0472D + 0.35D;
                                double dist = (0.40D + shP * 1.35D) * hScale;
                                double sy = (0.65D + Math.sin(shP * Math.PI) * 0.95D - shP * 0.35D) * hScale;
                                Vec3 cubeCenter = pos.add(Math.cos(sa) * dist, sy, Math.sin(sa) * dist);
                                float cubeHalf = 0.14F * hScale * (0.50F + 0.50F * shFade);
                                double tilt = 0.35D + shP * 2.2D;
                                Vec3 halfAxis = new Vec3(Math.cos(sa) * Math.sin(tilt), Math.cos(tilt), Math.sin(sa) * Math.sin(tilt)).scale(cubeHalf);
                                drawOrientedIceCuboid(mat, vc, cubeCenter.subtract(halfAxis), cubeCenter.add(halfAxis),
                                        cubeHalf, (float) sa + shP * 3.2F, camPos, shFade);
                            }
                        }
                    }
                }
                case HypostasisFxEntity.KIND_PYRO_BUTTERFLY -> {
                    // 无相之火「熔火三连」三段专属：3D 方块蝶身 + 二值透明描边像素火蝶双翅 + 尾随火星小方块
                    float fade = progress > 0.82F ? (1.0F - progress) / 0.18F : Math.min(1.0F, age / 4.0F);
                    drawPyroButterfly3D(mat, vc, pos, Math.max(0.55F, fx.getParam()), fx.getAuxA(),
                            age * 0.88F + fx.getAuxB(), age, camPos, el, fade);
                }
                case HypostasisFxEntity.KIND_HYDRO_DOLPHIN -> {
                    // 无相之水「海豚跃击 / 海豚表演」专属：原版 DolphinModel 7 长方体方块像素海豚 + 飞溅水珠小方块
                    float fade = progress > 0.90F ? (1.0F - progress) / 0.10F : Math.min(1.0F, age / 2.5F);
                    drawHydroDolphin3D(mat, vc, pos, fx.getDeltaMovement(), Math.max(0.75F, fx.getParam()), age, camPos, fade);
                }
                case HypostasisFxEntity.KIND_HYDRO_WAVE_WALL -> {
                    // 翻涌巨浪立体前卷像素海啸（全彩水平无缝原版水流 + 前卷纯白像素泡沫浪舌 + 3D 飞溅水珠小方块）
                    float fade = progress > 0.82F ? (1.0F - progress) / 0.18F : Math.min(1.0F, age / 4.0F);
                    float w = Math.max(4.6F, fx.getAuxB());
                    float h = Math.max(2.6F, fx.getAuxC());
                    drawRollingHydroWaveWall(mat, vc, pos, fx.getAuxA(), w, h, age, camPos, fade);
                }
                case HypostasisFxEntity.KIND_DENDRO_VINE_SPIKE -> {
                    // 无相之草「荆棘地刺」：体素深褐古木草脉树墩 + 16x32 二值像素翡翠尖塔 + 第 34 刻 32x16 斜向荆棘利刃冠与荧光孢子方块
                    drawDendroVineSpike3D(mat, vc, pos, Math.max(0.8F, fx.getAuxA()), fx.getAuxB(), age, camPos);
                }
                case HypostasisFxEntity.KIND_DENDRO_THROW_CUBE -> {
                    // 无相之草净化阶段投掷的翻滚 3D 苍翠老藤外壳立方块 + 四角微露荧光棘刺芽
                    float sc = Math.max(0.45F, fx.getParam());
                    drawFullColorUvCube(mat, vc, pos, sc, fx.getAuxA() + age * 0.30F,
                            new Vec3(Math.sin(age * 0.22D) * 0.4D, 1.0D, Math.cos(age * 0.22D) * 0.4D).normalize(),
                            0.8765F, 0.503F, 0.9985F, 0.747F, camPos, 0.98F);
                }
                case HypostasisFxEntity.KIND_HAZARD_ZONE -> {
                    if (el == HypostasisElement.DENDRO) {
                        // 泥淖飞球落地「腐蚀草渍领域」专属 3D 细节：破土呼吸的 5 簇迷你古藤棘芽 + 飘升荧光孢子小方块
                        float fade = progress > 0.85F ? (1.0F - progress) / 0.15F : Math.min(1.0F, age / 6.0F);
                        float zoneR = Math.max(1.2F, fx.getParam());
                        for (int b = 0; b < 5; b++) {
                            double ba = b * 1.2566D + fx.getId() * 0.7D;
                            double br = zoneR * (0.28D + (b % 3) * 0.24D);
                            float grow = (0.75F + 0.25F * Mth.sin(age * 0.24F + b * 1.3F)) * fade;
                            Vec3 bp = pos.add(Math.cos(ba) * br, -0.03D, Math.sin(ba) * br);
                            Vec3 bt = bp.add(Math.cos(ba) * 0.16D * grow, 0.44D * grow, Math.sin(ba) * 0.16D * grow);
                            drawFullColorOrientedBox(mat, vc, bp, bp.lerp(bt, 0.55D), 0.095F * grow, (float) ba,
                                    0.8765F, 0.503F, 0.9985F, 0.747F, camPos, fade * 0.94F);
                            drawFullColorPyramidPoint(mat, vc, bp.lerp(bt, 0.35D), bt, 0.115F * grow, (float) ba,
                                    0.5015F, 0.753F, 0.6235F, 0.997F, camPos, fade * 0.96F);
                        }
                        for (int sp = 0; sp < 3; sp++) {
                            float cyc = ((age * 0.045F + sp * 0.33F) % 1.0F);
                            double sa = sp * 2.094D + age * 0.05D + fx.getId();
                            Vec3 spPos = pos.add(Math.cos(sa) * zoneR * 0.52D, 0.15D + cyc * 1.05D, Math.sin(sa) * zoneR * 0.52D);
                            drawFullColorUvCube(mat, vc, spPos, 0.058F * (1.0F - cyc * 0.45F), age * 0.25F + sp,
                                    new Vec3(0.0D, 1.0D, 0.0D), 0.505F, 0.756F, 0.565F, 0.860F, camPos, fade * (1.0F - cyc) * 0.92F);
                        }
                    }
                }
                case HypostasisFxEntity.KIND_DELAYED_STRIKE -> {
                    if (age >= HypostasisFxEntity.STRIKE_WARN_TICKS && el != HypostasisElement.ELECTRO) {
                        float fade = 1.0F - Mth.clamp((age - HypostasisFxEntity.STRIKE_WARN_TICKS) / 11.0F, 0.0F, 1.0F);
                        // 岩崩/激流：地面冲天爆发阶梯元素方柱簇！（雷天罚走 Pass 6B 加法闪电层）
                        drawOrientedColoredCuboid(mat, vc, pos, pos.add(0.0D, 2.25D * fade, 0.0D),
                                fx.getParam() * 0.24F * fade, age * 0.15F, T_CRYSTAL_CORE, camPos, el.midRgb, fade * 0.94F);
                        drawEndCrystalCube(mat, vc, pos.add(0.0D, 2.35D * fade, 0.0D),
                                fx.getParam() * 0.22F * fade, fx.getParam() * 0.28F * fade, -age * 0.25F, camPos, el.coreRgb, fade * 0.96F);
                    }
                }
                case HypostasisFxEntity.KIND_BURST -> {
                    // 岩/冰/草元素爆破：飞溅带背面剔除的 3D 錾制元素小方块碎屑
                    float fade = (1.0F - progress);
                    float r = fx.getParam() * (0.30F + progress * 1.20F);
                    if (el == HypostasisElement.GEO || el == HypostasisElement.CRYO || el == HypostasisElement.DENDRO) {
                        for (int i = 0; i < 5; i++) {
                            double theta = i * 1.2566D + fx.getId();
                            double dist = r * (0.45D + 0.55D * progress);
                            double fy = Math.sin(progress * Math.PI) * 0.65D * fx.getParam();
                            Vec3 chip = pos.add(Math.cos(theta) * dist, fy, Math.sin(theta) * dist);
                            if (el == HypostasisElement.CRYO) {
                                float ch = 0.14F * fx.getParam() * fade;
                                drawOrientedIceCuboid(mat, vc, chip.add(0.0D, -ch, 0.0D), chip.add(0.0D, ch, 0.0D),
                                        ch, (float) theta + age * 0.25F, camPos, fade * 0.95F);
                            } else {
                                draw3DCubePrism(mat, vc, chip, 0.14F * fx.getParam() * fade,
                                        (float) theta + age * 0.25F, age * 0.32F, camPos, el.midRgb, el.coreRgb, fade * 0.94F);
                            }
                        }
                    }
                }
                default -> {
                }
            }
        }
    }

    // ==================== Pass 5A: 高能雷球与炽焰火球深邃球腔压底层（常规 Alpha，零准星框零偏摆） ====================

    private static void renderElectroOrbSolidPass(Matrix4f mat, VertexConsumer vc,
                                                  List<HypostasisFxEntity> fxList,
                                                  Vec3 camRight, Vec3 camUp, float pt) {
        for (HypostasisFxEntity fx : fxList) {
            HypostasisElement el = fx.getElement();
            Vec3 pos = lerpPos(fx, pt);
            float age = fx.getAge(pt);
            int kind = fx.getKind();
            if (el == HypostasisElement.ELECTRO && kind == HypostasisFxEntity.KIND_ELECTRO_CUBE_WAVE) {
                float waveP = Mth.clamp(age / HypostasisFxEntity.CUBE_WAVE_TOTAL_TICKS, 0.0F, 1.0F);
                float curR = Mth.lerp(waveP, 1.4F, fx.getParam());
                float fade = waveP > 0.80F ? (1.0F - waveP) / 0.20F : Math.min(1.0F, age / 2.5F);
                int count = Math.max(6, Math.round(fx.getAuxA()));
                float rotBase = fx.getAuxB();
                for (int i = 0; i < count; i++) {
                    Vec3 orbPos = computeElectroWaveOrbPos(pos, curR, waveP, rotBase, i, count);
                    float pulse = 0.94F + 0.08F * Mth.sin(age * 0.65F + i);
                    float orbR = 0.44F * pulse;
                    // ORB_TILE_CORE 球体像素占 32x32 格半径 77.2%，乘 1.26 使视觉球径与 3D 球壳 1:1 严丝合缝对齐
                    drawOrbBillboardQuad(mat, vc, orbPos, orbR * 1.26F, 0.0F, camRight, camUp,
                            ORB_TILE_CORE, el.haloRgb, 0.94F * fade);
                }
            } else if ((el == HypostasisElement.ELECTRO || el == HypostasisElement.PYRO)
                    && (kind == HypostasisFxEntity.KIND_HOMING_SHARD || kind == HypostasisFxEntity.KIND_PLAYER_ELEMENT_BOLT)) {
                // 仅绘制纯粹不旋转的深邃暗紫/暗熔岩球体腔底，彻底去除原先半透明层发灰的准星外圈
                float sc = Math.max(0.85F, fx.getParam());
                float pulse = 0.95F + 0.08F * Mth.sin(age * 0.80F + fx.getId());
                float orbR = (el == HypostasisElement.PYRO ? 0.38F : 0.34F) * sc * pulse;
                drawOrbBillboardQuad(mat, vc, pos, orbR * 1.26F, 0.0F, camRight, camUp,
                        ORB_TILE_CORE, el.haloRgb, 0.94F);
            }
        }
    }

    // ==================== Pass 6B: 高能雷球/火球/熔火柱/元素爆破加法辉光层 ====================

    private static void renderElectroOrbAdditivePass(Matrix4f mat, VertexConsumer vc,
                                                     List<HypostasisFxEntity> fxList,
                                                     Vec3 camRight, Vec3 camUp, Vec3 camLook, float pt) {
        for (HypostasisFxEntity fx : fxList) {
            HypostasisElement el = fx.getElement();
            Vec3 pos = lerpPos(fx, pt);
            float age = fx.getAge(pt);
            float progress = Mth.clamp(age / Math.max(1, fx.getMaxLife()), 0.0F, 1.0F);
            int kind = fx.getKind();
            if (el == HypostasisElement.ELECTRO && kind == HypostasisFxEntity.KIND_ELECTRO_CUBE_WAVE) {
                float waveP = Mth.clamp(age / HypostasisFxEntity.CUBE_WAVE_TOTAL_TICKS, 0.0F, 1.0F);
                float curR = Mth.lerp(waveP, 1.4F, fx.getParam());
                float fade = waveP > 0.80F ? (1.0F - waveP) / 0.20F : Math.min(1.0F, age / 2.5F);
                int count = Math.max(6, Math.round(fx.getAuxA()));
                float rotBase = fx.getAuxB();
                for (int i = 0; i < count; i++) {
                    Vec3 orbPos = computeElectroWaveOrbPos(pos, curR, waveP, rotBase, i, count);
                    float pulse = 0.94F + 0.08F * Mth.sin(age * 0.65F + i);
                    float orbR = 0.44F * pulse;
                    drawElectroOrbAdditiveLayers(mat, vc, orbPos, orbR, age, i * 1.15F, fade, camRight, camUp, camLook, el);
                }
            } else if ((el == HypostasisElement.ELECTRO || el == HypostasisElement.PYRO)
                    && (kind == HypostasisFxEntity.KIND_HOMING_SHARD || kind == HypostasisFxEntity.KIND_PLAYER_ELEMENT_BOLT)) {
                float sc = Math.max(0.85F, fx.getParam());
                float pulse = 0.95F + 0.08F * Mth.sin(age * 0.80F + fx.getId());
                float orbR = (el == HypostasisElement.PYRO ? 0.38F : 0.34F) * sc * pulse;
                drawElectroOrbAdditiveLayers(mat, vc, pos, orbR, age, fx.getId() * 0.7F, 1.0F, camRight, camUp, camLook, el);
            } else if (kind == HypostasisFxEntity.KIND_FALLING_SHELL_METEOR && el == HypostasisElement.PYRO
                    && age < HypostasisFxEntity.METEOR_FALL_TICKS) {
                // 熔火之柱下坠时叠加炽烈日冕加法火晕与核心星芒，告别孤单橙箱子
                float fallP = Mth.clamp(age / HypostasisFxEntity.METEOR_FALL_TICKS, 0.0F, 1.0F);
                float cubeHalf = Math.max(0.55F, fx.getAuxA() * 0.5F);
                double yCur = Mth.lerp(fallP * fallP, 18.0D, cubeHalf);
                Vec3 meteorPos = pos.add(0.0D, yCur, 0.0D);
                drawOrbBillboardQuad(mat, vc, meteorPos.add(camLook.scale(0.3D)), cubeHalf * 2.45F,
                        -age * 0.25F, camRight, camUp, ORB_TILE_HALO, el.midRgb, 0.82F);
                drawOrbBillboardQuad(mat, vc, meteorPos.subtract(camLook.scale(cubeHalf * 0.75D)), cubeHalf * 1.65F,
                        age * 0.20F, camRight, camUp, ORB_TILE_STAR, el.coreRgb, 0.88F);
            } else if (kind == HypostasisFxEntity.KIND_HYDRO_HEAL_ORB) {
                // 治愈水球叠加灵动碧蓝高光星芒
                drawOrbBillboardQuad(mat, vc, pos.subtract(camLook.scale(0.25D)), 0.72F,
                        age * 0.14F, camRight, camUp, ORB_TILE_STAR, el.coreRgb, 0.76F);
            } else if (el == HypostasisElement.CRYO && kind == HypostasisFxEntity.KIND_HOMING_SHARD) {
                // 追踪冰矛肩部清冽寒芒微闪光
                float sc = Math.max(0.85F, fx.getParam());
                drawOrbBillboardQuad(mat, vc, pos.subtract(camLook.scale(0.18D)), 0.36F * sc,
                        age * 0.18F + fx.getId(), camRight, camUp, ORB_TILE_STAR, el.midRgb, 0.36F);
            } else if (kind == HypostasisFxEntity.KIND_CRYO_ICE_SPIKE) {
                // 地面破土冰刺爆发初瞬的清脆寒冰折光闪耀
                float hScale = Math.max(0.65F, fx.getAuxA());
                if (age >= HypostasisFxEntity.CRYO_SPIKE_WARN_TICKS) {
                    float postAge = age - HypostasisFxEntity.CRYO_SPIKE_WARN_TICKS;
                    if (postAge < 7.5F) {
                        float flash = 1.0F - postAge / 7.5F;
                        Vec3 glintPos = pos.add(0.0D, 1.05D * hScale, 0.0D).subtract(camLook.scale(0.32D));
                        drawOrbBillboardQuad(mat, vc, glintPos, (0.72F + (1.0F - flash) * 0.45F) * hScale,
                                postAge * 0.15F + fx.getId(), camRight, camUp, ORB_TILE_STAR, el.coreRgb, 0.56F * flash);
                        drawOrbBillboardQuad(mat, vc, pos.add(0.0D, 0.55D * hScale, 0.0D).add(camLook.scale(0.15D)),
                                1.15F * hScale, 0.0F, camRight, camUp, ORB_TILE_HALO, el.midRgb, 0.34F * flash);
                    }
                }
            } else if (kind == HypostasisFxEntity.KIND_BURST
                    && (el == HypostasisElement.HYDRO || el == HypostasisElement.ANEMO || el == HypostasisElement.PYRO)) {
                // 水/风/火元素爆破改为清爽加法瞬闪星芒 + 脉冲扩散光晕（取代生硬八面体）
                float fade = (1.0F - progress) * (1.0F - progress * 0.45F);
                float sc = fx.getParam() * (0.55F + progress * 1.10F);
                drawOrbBillboardQuad(mat, vc, pos.add(camLook.scale(0.15D)), sc * 1.15F,
                        age * 0.22F + fx.getId(), camRight, camUp, ORB_TILE_HALO, el.midRgb, 0.68F * fade);
                drawOrbBillboardQuad(mat, vc, pos.subtract(camLook.scale(0.15D)), sc * 1.35F,
                        -age * 0.18F, camRight, camUp, ORB_TILE_STAR, el.coreRgb, 0.92F * fade);
            }
        }
    }

    // 单颗雷球/火球的 3 层清爽加法发光组件（柔和径向紫电雾晕 + 仅前半球菲涅尔游走电浆壳 + 晶核针芒微高光）
    private static void drawElectroOrbAdditiveLayers(Matrix4f mat, VertexConsumer vc, Vec3 center,
                                                     float orbR, float age, float phase, float fade,
                                                     Vec3 camRight, Vec3 camUp, Vec3 camLook,
                                                     HypostasisElement el) {
        if (fade <= 0.01F) {
            return;
        }
        // 1) 纯净柔和径向电离空气外晕（固定朝向不乱晃，球心留空不烧白内部棱晶）
        Vec3 haloPos = center.add(camLook.scale(orbR * 0.20D));
        drawOrbBillboardQuad(mat, vc, haloPos, orbR * 1.62F, 0.0F, camRight, camUp,
                ORB_TILE_HALO, el.haloRgb, 0.38F * fade);
        // 2) 单层仅渲染前半球的 3D 菲涅尔游走电浆弧壳（严格收束于深紫球腔半径 0.97 内，杜绝电弧飘出球外发灰）
        drawElectroPlasmaSphereFront(mat, vc, center, orbR * 0.97F, age * 0.24F + phase, 0.52F,
                camLook, el.midRgb, 0.44F * fade, 6, 12);
        // 3) 晶核中心小巧纤细的四角针芒点睛闪光
        Vec3 starPos = center.subtract(camLook.scale(orbR * 0.22D));
        float starScale = orbR * (0.56F + 0.10F * Mth.sin(age * 0.85F + phase));
        drawOrbBillboardQuad(mat, vc, starPos, starScale, age * 0.12F + phase * 0.25F, camRight, camUp,
                ORB_TILE_STAR, el.coreRgb, 0.34F * fade);
    }

    // ==================== Pass 6B: 全套高压像素闪电加法自发光层 ====================

    private static void renderAdditiveLightningPass(Matrix4f mat, VertexConsumer vc,
                                                    List<AbstractHypostasisEntity> bosses,
                                                    List<HypostasisFxEntity> fxList,
                                                    List<RevivalPrismEntity> prisms,
                                                    List<DendroPithEntity> piths,
                                                    Map<Integer, List<ElectroPrisonPillarEntity>> pillarGroups,
                                                    Vec3 camRight, Vec3 camUp, Vec3 camLook,
                                                    float pt) {
        HypostasisElement electro = HypostasisElement.ELECTRO;
        for (AbstractHypostasisEntity boss : bosses) {
            if (boss instanceof ElectroHypostasisEntity electroBoss) {
                Vec3 c = lerpPos(boss, pt).add(0.0D, 1.25D, 0.0D);
                int boltStep = boss.tickCount / 2;
                if (electroBoss.isFiringRotatingLasers()) {
                    Vec3 origin = lerpPos(electroBoss, pt).add(0.0D, 1.15D, 0.0D);
                    float baseDeg = electroBoss.getCurrentLaserAngleDegrees(pt);
                    for (int arm = 0; arm < 4; arm++) {
                        float rad = (baseDeg + arm * 90.0F) * Mth.DEG_TO_RAD;
                        Vec3 dir = new Vec3(-Mth.sin(rad), 0.0D, Mth.cos(rad));
                        drawJaggedLightning(mat, vc, origin.add(dir.scale(1.8D)), origin.add(dir.scale(16.0D)),
                                0.45F, boltStep * 31 + arm * 17 + boss.getId(), 10, 0.068F, electro, 0.96F);
                    }
                }
                if (electroBoss.isEnragedPhase() && !electroBoss.isInRevivalPhase()) {
                    int arcs = electroBoss.isOverdrivePhase() ? 5 : 3;
                    for (int k = 0; k < arcs; k++) {
                        double a1 = ((boltStep * 1.7D) + k * 2.1D);
                        double a2 = a1 + 1.6D;
                        Vec3 p1 = c.add(Math.cos(a1) * 1.1D, (k % 2 == 0 ? 0.7D : -0.6D), Math.sin(a1) * 1.1D);
                        Vec3 p2 = c.add(Math.cos(a2) * 1.6D, (k % 2 == 0 ? -0.7D : 0.8D), Math.sin(a2) * 1.6D);
                        drawJaggedLightning(mat, vc, p1, p2, 0.35F, boltStep * 19 + k * 7, 6, 0.048F, electro, 0.92F);
                    }
                }
            }
        }

        // 落雷囚笼相邻存活雷柱顶端跳动高压闪电弧（破柱后缺口自动断开）
        for (List<ElectroPrisonPillarEntity> group : pillarGroups.values()) {
            if (group.size() >= 2) {
                ElectroPrisonPillarEntity[] slots = new ElectroPrisonPillarEntity[8];
                for (ElectroPrisonPillarEntity p : group) {
                    int idx = p.getPillarIndex();
                    if (idx >= 0 && idx < 8) {
                        slots[idx] = p;
                    }
                }
                int boltStep = group.getFirst().tickCount / 2;
                for (int i = 0; i < 8; i++) {
                    ElectroPrisonPillarEntity a = slots[i];
                    ElectroPrisonPillarEntity b = slots[(i + 1) & 7];
                    if (a != null && b != null) {
                        Vec3 pa = lerpPos(a, pt).add(0.0D, 2.05D, 0.0D);
                        Vec3 pb = lerpPos(b, pt).add(0.0D, 2.05D, 0.0D);
                        drawJaggedLightning(mat, vc, pa, pb, 0.32F, boltStep * 23 + i * 13, 7, 0.055F, electro, 0.94F);
                    }
                }
            }
        }

        for (RevivalPrismEntity prism : prisms) {
            ElectroHypostasisEntity owner = prism.resolveOwner();
            if (owner != null && owner.isAlive()) {
                drawJaggedLightning(mat, vc, lerpPos(prism, pt).add(0.0D, 0.95D, 0.0D),
                        lerpPos(owner, pt).add(0.0D, 1.15D, 0.0D),
                        0.38F, (prism.tickCount / 2) * 29 + prism.getId(), 8, 0.058F, electro, 0.94F);
            }
        }

        for (DendroPithEntity pith : piths) {
            if (pith.getPithState() == DendroPithEntity.STATE_ACTIVATED) {
                DendroHypostasisEntity owner = pith.resolveOwner();
                if (owner != null && owner.isAlive()) {
                    drawJaggedLightning(mat, vc, lerpPos(pith, pt).add(0.0D, 0.95D, 0.0D),
                            lerpPos(owner, pt).add(0.0D, 1.2D, 0.0D),
                            0.30F, (pith.tickCount / 2) * 17 + pith.getId(), 7, 0.048F, electro, 0.90F);
                }
            }
        }

        for (HypostasisFxEntity fx : fxList) {
            HypostasisElement el = fx.getElement();
            if (el != electro) {
                continue;
            }
            Vec3 pos = lerpPos(fx, pt);
            float age = fx.getAge(pt);
            float maxLife = Math.max(1, fx.getMaxLife());
            float progress = Mth.clamp(age / maxLife, 0.0F, 1.0F);
            int boltStep = fx.tickCount / 2;

            switch (fx.getKind()) {
                case HypostasisFxEntity.KIND_ELECTRO_CUBE_WAVE -> {
                    // 雷潮波纹 12 颗跃动雷球：每颗贴合球面游走 2 道弧形电蛇；相邻球仅在外缘间歇跳动跨接电火花（告别死板十二边形白线圈）
                    float waveP = Mth.clamp(age / HypostasisFxEntity.CUBE_WAVE_TOTAL_TICKS, 0.0F, 1.0F);
                    float curR = Mth.lerp(waveP, 1.4F, fx.getParam());
                    float fade = waveP > 0.80F ? (1.0F - waveP) / 0.20F : Math.min(1.0F, age / 2.5F);
                    int count = Math.max(6, Math.round(fx.getAuxA()));
                    float rotBase = fx.getAuxB();
                    Vec3[] centers = new Vec3[count];
                    for (int i = 0; i < count; i++) {
                        centers[i] = computeElectroWaveOrbPos(pos, curR, waveP, rotBase, i, count);
                        drawElectroOrbSurfaceArcs(mat, vc, centers[i], 0.44F, boltStep,
                                fx.getId() * 31 + i * 17, 2, fade, camRight, camUp, camLook);
                    }
                    for (int i = 0; i < count; i++) {
                        // 仅约 1/2 间隙交错间歇放电，且电弧起止于两球外侧边缘而非捅入球心
                        if (((i * 5 + boltStep) % 2) != 0) {
                            continue;
                        }
                        Vec3 cA = centers[i];
                        Vec3 cB = centers[(i + 1) % count];
                        Vec3 span = cB.subtract(cA);
                        double dist = span.length();
                        if (dist > 1.05D) {
                            Vec3 dirAB = span.scale(1.0D / dist);
                            Vec3 rimA = cA.add(dirAB.scale(0.42D));
                            Vec3 rimB = cB.subtract(dirAB.scale(0.42D));
                            drawJaggedLightning(mat, vc, rimA, rimB,
                                    0.20F, boltStep * 29 + i * 13 + fx.getId(),
                                    5, 0.036F * fade, electro, 0.68F * fade);
                        }
                    }
                }
                case HypostasisFxEntity.KIND_HOMING_SHARD, HypostasisFxEntity.KIND_PLAYER_ELEMENT_BOLT -> {
                    float sc = Math.max(0.85F, fx.getParam());
                    drawElectroOrbSurfaceArcs(mat, vc, pos, 0.34F * sc, boltStep,
                            fx.getId() * 23, 2, 1.0F, camRight, camUp, camLook);
                }
                case HypostasisFxEntity.KIND_BLINK_TRAIL -> {
                    Vec3 end = new Vec3(fx.getAuxA(), fx.getAuxB(), fx.getAuxC());
                    float fade = 1.0F - progress;
                    drawJaggedLightning(mat, vc, pos, end, 0.45F, boltStep * 37 + fx.getId(), 8, 0.062F * fade, electro, fade);
                }
                case HypostasisFxEntity.KIND_DELAYED_STRIKE -> {
                    if (age >= HypostasisFxEntity.STRIKE_WARN_TICKS) {
                        float fade = 1.0F - Mth.clamp((age - HypostasisFxEntity.STRIKE_WARN_TICKS) / 11.0F, 0.0F, 1.0F);
                        drawJaggedLightning(mat, vc, pos.add(0.0D, 12.5D, 0.0D), pos,
                                0.75F, boltStep * 41 + fx.getId(), 12, 0.115F * fade, electro, fade);
                        drawJaggedLightning(mat, vc, pos.add(0.4D, 11.0D, -0.3D), pos,
                                0.60F, boltStep * 53 + fx.getId(), 10, 0.068F * fade, electro, fade * 0.88F);
                    }
                }
                case HypostasisFxEntity.KIND_BURST -> {
                    float fade = 1.0F - progress;
                    float r = fx.getParam() * (0.30F + progress * 1.20F);
                    for (int i = 0; i < 4; i++) {
                        double theta = i * (Math.PI * 0.5D) + fx.getId() * 0.7D;
                        Vec3 dir = new Vec3(Math.cos(theta), ((i % 2 == 0) ? 0.35D : -0.20D), Math.sin(theta)).normalize();
                        drawJaggedLightning(mat, vc, pos, pos.add(dir.scale(r * 0.95D)),
                                0.22F, boltStep * 19 + i * 11 + fx.getId(), 5, 0.042F * fade, electro, fade * 0.92F);
                    }
                }
                default -> {
                }
            }
        }
    }

    // 统一计算雷潮波纹单颗跃动高能雷球的世界坐标（确保 Pass 3 / 6A / 6B / 6C 严丝合缝同帧对齐）
    private static Vec3 computeElectroWaveOrbPos(Vec3 origin, float curR, float waveP, float rotBase, int i, int count) {
        double ang = rotBase + (Math.PI * 2.0D * i) / count;
        double hopY = 0.55D + Math.abs(Math.sin(waveP * Math.PI * 4.0D + i * 0.55D)) * 1.10D;
        return origin.add(Math.cos(ang) * curR, hopY, Math.sin(ang) * curR);
    }

    // 绘制始终面向摄像机并支持绕视线轴自旋的 2x2 像素雷球图集 Billboard
    private static void drawOrbBillboardQuad(Matrix4f mat, VertexConsumer vc, Vec3 center, float radius,
                                             float rollRad, Vec3 camRight, Vec3 camUp,
                                             int tileId, float[] rgb, float alpha) {
        if (alpha <= 0.004F || radius <= 0.005F) {
            return;
        }
        double cr = Math.cos(rollRad);
        double sr = Math.sin(rollRad);
        Vec3 rVec = camRight.scale(cr * radius).add(camUp.scale(sr * radius));
        Vec3 uVec = camUp.scale(cr * radius).subtract(camRight.scale(sr * radius));
        Vec3 p0 = center.subtract(rVec).add(uVec);
        Vec3 p1 = center.add(rVec).add(uVec);
        Vec3 p2 = center.add(rVec).subtract(uVec);
        Vec3 p3 = center.subtract(rVec).subtract(uVec);

        int col = tileId & 1;
        int row = tileId >> 1;
        float eps = 0.003F;
        float u0 = col * 0.5F + eps;
        float v0 = row * 0.5F + eps;
        float u1 = (col + 1) * 0.5F - eps;
        float v1 = (row + 1) * 0.5F - eps;
        drawUvQuad(mat, vc, p0, p1, p2, p3, u0, v0, u1, v1, rgb, alpha);
    }

    // 绘制仅面向摄像机前半球的 3D 菲涅尔游走电浆弧壳（剔除后半球避免双面网纹乱麻交错，球心自动降权保晶核清晰）
    private static void drawElectroPlasmaSphereFront(Matrix4f mat, VertexConsumer vc, Vec3 center, float radius,
                                                     float spinRad, float tiltRad, Vec3 camLook,
                                                     float[] rgb, float alpha, int latSeg, int lonSeg) {
        if (alpha <= 0.004F || radius <= 0.01F) {
            return;
        }
        double ct = Math.cos(tiltRad);
        double st = Math.sin(tiltRad);
        float eps = 0.003F;
        float tileU0 = eps;
        float tileU1 = 0.5F - eps;
        float tileV0 = 0.5F + eps;
        float tileV1 = 1.0F - eps;

        for (int i = 0; i < latSeg; i++) {
            double p0 = Math.PI * ((double) i / latSeg - 0.5D);
            double p1 = Math.PI * ((double) (i + 1) / latSeg - 0.5D);
            float v0 = Mth.lerp((float) i / latSeg, tileV0, tileV1);
            float v1 = Mth.lerp((float) (i + 1) / latSeg, tileV0, tileV1);
            for (int j = 0; j < lonSeg; j++) {
                double t0 = spinRad + (Math.PI * 2.0D * j) / lonSeg;
                double t1 = spinRad + (Math.PI * 2.0D * (j + 1)) / lonSeg;
                Vec3 q0 = tiltedSpherePt(center, radius, p0, t0, ct, st);
                Vec3 q1 = tiltedSpherePt(center, radius, p0, t1, ct, st);
                Vec3 q2 = tiltedSpherePt(center, radius, p1, t1, ct, st);
                Vec3 q3 = tiltedSpherePt(center, radius, p1, t0, ct, st);

                // 计算面片外法向与视线夹角：剔除背向摄像机的后半球面片，并对边缘施加菲涅尔增强
                Vec3 normal = q0.add(q2).scale(0.5D).subtract(center);
                double nLen = normal.length();
                if (nLen < 1.0E-5D) {
                    continue;
                }
                double facing = -normal.dot(camLook) / nLen;
                if (facing < -0.05D) {
                    continue;
                }
                float rimWeight = 0.30F + 0.70F * (1.0F - (float) Math.min(1.0D, Math.max(0.0D, facing)) * 0.72F);

                float seg0 = (float) ((j * 2) % lonSeg) / lonSeg;
                float seg1 = seg0 + 2.0F / lonSeg;
                if (seg1 > 1.001F) {
                    seg0 = 0.0F;
                    seg1 = 2.0F / lonSeg;
                }
                float u0 = Mth.lerp(seg0, tileU0, tileU1);
                float u1 = Mth.lerp(seg1, tileU0, tileU1);
                drawUvQuad(mat, vc, q0, q1, q2, q3, u0, v0, u1, v1, rgb, alpha * rimWeight);
            }
        }
    }

    private static Vec3 tiltedSpherePt(Vec3 center, float r, double pitch, double theta, double ct, double st) {
        double cp = Math.cos(pitch);
        double lx = Math.cos(theta) * cp * r;
        double ly = Math.sin(pitch) * r;
        double lz = Math.sin(theta) * cp * r;
        double ry = ly * ct - lz * st;
        double rz = ly * st + lz * ct;
        return center.add(lx, ry, rz);
    }

    // 在单颗雷球朝向玩家的前侧弧面上生成紧贴球面曲率蜿蜒跳动的 3D 锯齿电蛇（不刺出硬胡须、不扎堆糊球心）
    private static void drawElectroOrbSurfaceArcs(Matrix4f mat, VertexConsumer vc, Vec3 center,
                                                  float radius, int boltStep, int seedBase, int arcCount, float fade,
                                                  Vec3 camRight, Vec3 camUp, Vec3 camLook) {
        if (fade <= 0.02F) {
            return;
        }
        HypostasisElement electro = HypostasisElement.ELECTRO;
        Vec3 front = camLook.scale(-1.0D);
        int segs = 5;
        for (int k = 0; k < arcCount; k++) {
            int s = boltStep * 37 + seedBase + k * 29;
            // 沿球体外缘弧带（仰角 0.12..0.85 rad）环绕游走，避开正中心晶核轴线
            double phiStart = hashSigned(s) * Math.PI + k * Math.PI;
            double phiSpan = (1.18D + Math.abs(hashSigned(s + 11)) * 0.55D) * ((k & 1) == 0 ? 1.0D : -1.0D);
            double elevStart = 0.14D + Math.abs(hashSigned(s + 23)) * 0.62D;
            double elevEnd = 0.14D + Math.abs(hashSigned(s + 37)) * 0.62D;

            Vec3 prev = null;
            for (int i = 0; i <= segs; i++) {
                float t = (float) i / segs;
                double phi = phiStart + phiSpan * t;
                double elev = Mth.lerp(t, elevStart, elevEnd);
                if (i > 0 && i < segs) {
                    phi += hashSigned(s * 53 + i * 19) * 0.18D;
                    elev = Mth.clamp(elev + hashSigned(s * 71 + i * 31) * 0.22D, 0.05D, 0.95D);
                }
                double ce = Math.cos(elev);
                double se = Math.sin(elev);
                Vec3 unitDir = camRight.scale(Math.cos(phi) * ce)
                        .add(camUp.scale(Math.sin(phi) * ce))
                        .add(front.scale(se));
                // 紧贴深紫压底球腔边缘内侧（0.88..0.98R）蜿蜒游走，借暗紫球底衬出高饱和紫白电蛇，绝不悬空外飘
                float shellR = radius * (0.88F + (i > 0 && i < segs ? Math.abs(hashSigned(s + i * 43)) * 0.10F : 0.03F));
                Vec3 cur = center.add(unitDir.scale(shellR));
                if (prev != null) {
                    float taper = 0.70F + 0.30F * Mth.sin(t * Mth.PI);
                    drawSolidCrossRay(mat, vc, prev, cur, 0.042F * fade * taper, electro.midRgb, 0.64F * fade);
                    drawSolidCrossRay(mat, vc, prev, cur, 0.011F * fade * taper, electro.coreRgb, 0.76F * fade);
                }
                prev = cur;
            }
        }
    }

    // ==================== 底层纹理与立体几何绘制原语 ====================

    private static Vec3 lerpPos(Entity e, float pt) {
        return new Vec3(
                Mth.lerp(pt, e.xo, e.getX()),
                Mth.lerp(pt, e.yo, e.getY()),
                Mth.lerp(pt, e.zo, e.getZ()));
    }

    private static void putUvVertex(Matrix4f mat, VertexConsumer vc, Vec3 p, float u, float v,
                                    float[] rgb, float alpha) {
        vc.addVertex(mat, (float) p.x, (float) p.y, (float) p.z)
                .setUv(u, v)
                .setColor(rgb[0], rgb[1], rgb[2], Mth.clamp(alpha, 0.0F, 1.0F))
                .setLight(LightTexture.FULL_BRIGHT);
    }

    private static void drawUvQuad(Matrix4f mat, VertexConsumer vc, Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3,
                                   float u0, float v0, float u1, float v1, float[] rgb, float alpha) {
        if (alpha <= 0.004F) {
            return;
        }
        putUvVertex(mat, vc, p0, u0, v0, rgb, alpha);
        putUvVertex(mat, vc, p1, u1, v0, rgb, alpha);
        putUvVertex(mat, vc, p2, u1, v1, rgb, alpha);
        putUvVertex(mat, vc, p3, u0, v1, rgb, alpha);
    }

    // 采样 128x64 像素实体图集左半区的单个 16x16 矩形面（8 列 x 4 行，微内缩防最近邻采样串格渗边）
    private static void drawTileQuad(Matrix4f mat, VertexConsumer vc, Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3,
                                     int tileId, float[] rgb, float alpha) {
        if (alpha <= 0.004F) {
            return;
        }
        int col = tileId & 3;
        int row = tileId >> 2;
        float epsU = 0.0015F;
        float epsV = 0.003F;
        float u0 = col * 0.125F + epsU;
        float v0 = row * 0.25F + epsV;
        float u1 = (col + 1) * 0.125F - epsU;
        float v1 = (row + 1) * 0.25F - epsV;
        putUvVertex(mat, vc, p0, u0, v0, rgb, alpha);
        putUvVertex(mat, vc, p1, u1, v0, rgb, alpha);
        putUvVertex(mat, vc, p2, u1, v1, rgb, alpha);
        putUvVertex(mat, vc, p3, u0, v1, rgb, alpha);
    }

    private static void drawMagicCircleQuad(Matrix4f mat, VertexConsumer vc, Vec3 center, float radius,
                                            float yawRad, float[] rgb, float alpha) {
        double c = Math.cos(yawRad) * radius;
        double s = Math.sin(yawRad) * radius;
        Vec3 p0 = center.add(-c + s, 0.0D, -s - c);
        Vec3 p1 = center.add(c + s, 0.0D, s - c);
        Vec3 p2 = center.add(c - s, 0.0D, s + c);
        Vec3 p3 = center.add(-c - s, 0.0D, -s + c);
        drawUvQuad(mat, vc, p0, p1, p2, p3, 0.0F, 0.0F, 1.0F, 1.0F, rgb, alpha);
    }

    private static void drawShockwaveQuad(Matrix4f mat, VertexConsumer vc, Vec3 center, float radius,
                                          float yawRad, float[] rgb, float alpha) {
        drawMagicCircleQuad(mat, vc, center, radius, yawRad, rgb, alpha);
    }

    private static void drawTiltedShockwaveQuad(Matrix4f mat, VertexConsumer vc, Vec3 center, float radius,
                                                float yawRad, float tiltRad, float[] rgb, float alpha) {
        double ct = Math.cos(tiltRad);
        double st = Math.sin(tiltRad);
        double cy = Math.cos(yawRad);
        double sy = Math.sin(yawRad);
        Vec3 p0 = tiltedPt(center, -radius, -radius, ct, st, cy, sy);
        Vec3 p1 = tiltedPt(center, radius, -radius, ct, st, cy, sy);
        Vec3 p2 = tiltedPt(center, radius, radius, ct, st, cy, sy);
        Vec3 p3 = tiltedPt(center, -radius, radius, ct, st, cy, sy);
        drawUvQuad(mat, vc, p0, p1, p2, p3, 0.0F, 0.0F, 1.0F, 1.0F, rgb, alpha);
    }

    private static Vec3 tiltedPt(Vec3 center, double lx, double lz, double ct, double st, double cy, double sy) {
        double ty = lz * st;
        double tz = lz * ct;
        return center.add(lx * cy - tz * sy, ty, lx * sy + tz * cy);
    }

    // 无相之风「风蝶二段」专属：贴地横推的 5 层高耸前拱立体像素疾风风暴墙（无横扫刀光弧）
    private static void drawWindGustWall(Matrix4f mat, VertexConsumer vc, Vec3 center,
                                         float yawDeg, float width, float height, float age, float alpha) {
        if (alpha <= 0.01F) {
            return;
        }
        float yawRad = (yawDeg + 90.0F) * Mth.DEG_TO_RAD;
        Vec3 fwd = new Vec3(Math.cos(yawRad), 0.0D, Math.sin(yawRad));
        Vec3 right = new Vec3(-fwd.z, 0.0D, fwd.x);
        int segs = 12;
        float halfW = width * 0.52F;
        for (int band = 0; band < 5; band++) {
            float yFrac = 0.14F + band * 0.20F;
            float yCenter = height * yFrac;
            float bandHalfH = height * (band == 2 ? 0.28F : 0.20F);
            // 中上层顺势前倾，塑造迎面扑来的立体狂风弧墙
            float fwdLean = (band - 1.5F) * 0.22F;
            float uBase = -age * (0.20F + band * 0.045F) * ((band % 2 == 0) ? 1.0F : -1.0F);
            float[] col = (band == 2 || band == 4) ? HypostasisElement.ANEMO.coreRgb : HypostasisElement.ANEMO.midRgb;
            float bandAlpha = alpha * (band == 2 ? 0.92F : 0.78F);
            for (int i = 0; i < segs; i++) {
                float t0 = (float) i / segs * 2.0F - 1.0F;
                float t1 = (float) (i + 1) / segs * 2.0F - 1.0F;
                float arch0 = (1.0F - t0 * t0) * 1.15F + fwdLean;
                float arch1 = (1.0F - t1 * t1) * 1.15F + fwdLean;
                Vec3 c0 = center.add(right.scale(t0 * halfW)).add(fwd.scale(arch0)).add(0.0D, yCenter, 0.0D);
                Vec3 c1 = center.add(right.scale(t1 * halfW)).add(fwd.scale(arch1)).add(0.0D, yCenter, 0.0D);
                Vec3 up = new Vec3(0.0D, bandHalfH, 0.0D);
                float u0 = uBase + (float) i / segs * 2.4F;
                float u1 = uBase + (float) (i + 1) / segs * 2.4F;
                drawUvQuad(mat, vc, c0.subtract(up), c1.subtract(up), c1.add(up), c0.add(up), u0, 0.0F, u1, 1.0F, col, bandAlpha);
            }
        }
    }

    // 无缝等离子流动光束（双层交叉丝带：外层柔光元素色 + 内层高能白芯）
    private static void drawFlowingBeam(Matrix4f mat, VertexConsumer vc, Vec3 start, Vec3 end,
                                        float halfWidth, float uScroll, HypostasisElement el) {
        drawFlowingBeamWithAlpha(mat, vc, start, end, halfWidth, uScroll, el, 1.0F);
    }

    private static void drawFlowingBeamWithAlpha(Matrix4f mat, VertexConsumer vc, Vec3 start, Vec3 end,
                                                 float halfWidth, float uScroll, HypostasisElement el, float alphaMul) {
        if (halfWidth <= 0.005F || alphaMul <= 0.005F) {
            return;
        }
        Vec3 axis = end.subtract(start);
        double len = axis.length();
        if (len < 1.0E-4D) {
            return;
        }
        Vec3 dir = axis.scale(1.0D / len);
        Vec3 refUp = Math.abs(dir.y) > 0.92D ? new Vec3(1.0D, 0.0D, 0.0D) : new Vec3(0.0D, 1.0D, 0.0D);
        Vec3 side1 = dir.cross(refUp).normalize();
        Vec3 side2 = dir.cross(side1).normalize();
        float uSpan = (float) (len * 0.38D);

        drawStreamCross(mat, vc, start, end, side1, side2, halfWidth * 1.45F, uScroll, uScroll + uSpan, el.midRgb, 0.80F * alphaMul);
        drawStreamCross(mat, vc, start, end, side1, side2, halfWidth * 0.62F, uScroll * 1.3F, uScroll * 1.3F + uSpan, el.coreRgb, 0.96F * alphaMul);
    }

    private static void drawStreamCross(Matrix4f mat, VertexConsumer vc, Vec3 start, Vec3 end,
                                        Vec3 side1, Vec3 side2, float hw, float u0, float u1, float[] rgb, float alpha) {
        Vec3 o1 = side1.scale(hw);
        drawUvQuad(mat, vc, start.subtract(o1), end.subtract(o1), end.add(o1), start.add(o1), u0, 0.0F, u1, 1.0F, rgb, alpha);
        Vec3 o2 = side2.scale(hw);
        drawUvQuad(mat, vc, start.subtract(o2), end.subtract(o2), end.add(o2), start.add(o2), u0, 0.0F, u1, 1.0F, rgb, alpha);
    }

    // 弹幕锥形流光长尾迹（头部饱满、尾部平滑收尖至 0）
    private static void drawTaperedStreamTrail(Matrix4f mat, VertexConsumer vc, Vec3 tail, Vec3 head,
                                               float headHalfWidth, float uScroll, HypostasisElement el) {
        Vec3 axis = head.subtract(tail);
        double len = axis.length();
        if (len < 1.0E-4D) {
            return;
        }
        Vec3 dir = axis.scale(1.0D / len);
        Vec3 refUp = Math.abs(dir.y) > 0.92D ? new Vec3(1.0D, 0.0D, 0.0D) : new Vec3(0.0D, 1.0D, 0.0D);
        Vec3 s1 = dir.cross(refUp).normalize();
        Vec3 s2 = dir.cross(s1).normalize();

        Vec3 h1 = s1.scale(headHalfWidth);
        Vec3 h2 = s2.scale(headHalfWidth);
        drawUvQuad(mat, vc, tail, head.subtract(h1), head.add(h1), tail, uScroll, 0.0F, uScroll + 1.2F, 1.0F, el.midRgb, 0.85F);
        drawUvQuad(mat, vc, tail, head.subtract(h2), head.add(h2), tail, uScroll, 0.0F, uScroll + 1.2F, 1.0F, el.coreRgb, 0.92F);
    }

    private static void drawFlowingCurtain(Matrix4f mat, VertexConsumer vc, Vec3 a, Vec3 b,
                                           float yMin, float yMax, float uScroll, float[] rgb, float alpha) {
        drawUvQuad(mat, vc,
                a.add(0.0D, yMin, 0.0D),
                b.add(0.0D, yMin, 0.0D),
                b.add(0.0D, yMax, 0.0D),
                a.add(0.0D, yMax, 0.0D),
                uScroll, 0.0F, uScroll + 2.0F, 1.0F, rgb, alpha);
    }

    private static void drawTiltedStreamOrbit(Matrix4f mat, VertexConsumer vc, Vec3 center, float radius,
                                              float halfWidth, float yawSpin, float tiltRad, float uScroll,
                                              float[] rgb, float alpha) {
        int seg = 24;
        double ct = Math.cos(tiltRad);
        double st = Math.sin(tiltRad);
        double cy = Math.cos(yawSpin);
        double sy = Math.sin(yawSpin);
        float rIn = Math.max(0.05F, radius - halfWidth);
        float rOut = radius + halfWidth;
        for (int i = 0; i < seg; i++) {
            double a0 = (Math.PI * 2.0D * i) / seg;
            double a1 = (Math.PI * 2.0D * (i + 1)) / seg;
            Vec3 p0In = tiltedPt(center, Math.cos(a0) * rIn, Math.sin(a0) * rIn, ct, st, cy, sy);
            Vec3 p1In = tiltedPt(center, Math.cos(a1) * rIn, Math.sin(a1) * rIn, ct, st, cy, sy);
            Vec3 p1Out = tiltedPt(center, Math.cos(a1) * rOut, Math.sin(a1) * rOut, ct, st, cy, sy);
            Vec3 p0Out = tiltedPt(center, Math.cos(a0) * rOut, Math.sin(a0) * rOut, ct, st, cy, sy);
            float u0 = uScroll + (float) i / seg * 3.0F;
            float u1 = uScroll + (float) (i + 1) / seg * 3.0F;
            drawUvQuad(mat, vc, p0In, p1In, p1Out, p0Out, u0, 0.0F, u1, 1.0F, rgb, alpha);
        }
    }

    // 3D 螺旋扭转上升等离子风带/能量丝带
    private static void drawHelicalStreamRibbon(Matrix4f mat, VertexConsumer vc, Vec3 base,
                                                float bottomR, float topR, float height, float turns,
                                                float phaseRad, float halfWidth, float uScroll,
                                                float[] rgb, float alpha, int segments) {
        for (int i = 0; i < segments; i++) {
            float t0 = (float) i / segments;
            float t1 = (float) (i + 1) / segments;
            float r0 = Mth.lerp(t0, bottomR, topR);
            float r1 = Mth.lerp(t1, bottomR, topR);
            double a0 = phaseRad + t0 * Math.PI * 2.0D * turns;
            double a1 = phaseRad + t1 * Math.PI * 2.0D * turns;

            float taper0 = Mth.sin(t0 * Mth.PI) * 0.65F + 0.35F;
            float taper1 = Mth.sin(t1 * Mth.PI) * 0.65F + 0.35F;
            float hw0 = halfWidth * taper0;
            float hw1 = halfWidth * taper1;

            Vec3 c0 = base.add(Math.cos(a0) * r0, t0 * height, Math.sin(a0) * r0);
            Vec3 c1 = base.add(Math.cos(a1) * r1, t1 * height, Math.sin(a1) * r1);
            Vec3 up0 = new Vec3(Math.cos(a0) * 0.25D, 1.0D, Math.sin(a0) * 0.25D).scale(hw0);
            Vec3 up1 = new Vec3(Math.cos(a1) * 0.25D, 1.0D, Math.sin(a1) * 0.25D).scale(hw1);

            float u0 = uScroll + t0 * 3.0F;
            float u1 = uScroll + t1 * 3.0F;
            drawUvQuad(mat, vc, c0.subtract(up0), c1.subtract(up1), c1.add(up1), c0.add(up0),
                    u0, 0.0F, u1, 1.0F, rgb, alpha);
        }
    }

    // 带燃烧缺口判定的荆棘囚环水平流光带：被火烧穿的 ±32° 扇区真实断开，方便玩家一眼辨识逃生缺口！
    private static void drawGappedRingRibbon(Matrix4f mat, VertexConsumer vc, Vec3 base,
                                             float radius, float yHeight, float halfHeight, float uScroll,
                                             DendroHypostasisEntity dendro, float[] rgb, float alpha, int segments) {
        for (int i = 0; i < segments; i++) {
            double a0 = (Math.PI * 2.0D * i) / segments;
            double a1 = (Math.PI * 2.0D * (i + 1)) / segments;
            double mid = (a0 + a1) * 0.5D;
            if (dendro.isAngleInBurnedGap(mid)) {
                continue;
            }
            Vec3 p0 = base.add(Math.cos(a0) * radius, yHeight, Math.sin(a0) * radius);
            Vec3 p1 = base.add(Math.cos(a1) * radius, yHeight, Math.sin(a1) * radius);
            Vec3 up = new Vec3(0.0D, halfHeight, 0.0D);
            float u0 = uScroll + (float) i / segments * 4.0F;
            float u1 = uScroll + (float) (i + 1) / segments * 4.0F;
            drawUvQuad(mat, vc, p0.subtract(up), p1.subtract(up), p1.add(up), p0.add(up), u0, 0.0F, u1, 1.0F, rgb, alpha);
        }
    }

    private static void drawTexturedSphereShell(Matrix4f mat, VertexConsumer vc, Vec3 center, float radius,
                                                float uvShift, float[] rgb, float alpha,
                                                int latSeg, int lonSeg, float tileScale) {
        for (int i = 0; i < latSeg; i++) {
            double p0 = Math.PI * ((double) i / latSeg - 0.5D);
            double p1 = Math.PI * ((double) (i + 1) / latSeg - 0.5D);
            float v0 = (float) i / latSeg * tileScale + uvShift;
            float v1 = (float) (i + 1) / latSeg * tileScale + uvShift;
            for (int j = 0; j < lonSeg; j++) {
                double t0 = (Math.PI * 2.0D * j) / lonSeg;
                double t1 = (Math.PI * 2.0D * (j + 1)) / lonSeg;
                float u0 = (float) j / lonSeg * tileScale * 2.0F + uvShift;
                float u1 = (float) (j + 1) / lonSeg * tileScale * 2.0F + uvShift;
                drawUvQuad(mat, vc,
                        spherePt(center, radius, p0, t0),
                        spherePt(center, radius, p0, t1),
                        spherePt(center, radius, p1, t1),
                        spherePt(center, radius, p1, t0),
                        u0, v0, u1, v1, rgb, alpha);
            }
        }
    }

    private static void drawTexturedHemisphereDome(Matrix4f mat, VertexConsumer vc, Vec3 baseCenter, float radius,
                                                   float uvShift, float[] rgb, float alpha,
                                                   int latSeg, int lonSeg, float tileScale) {
        for (int i = 0; i < latSeg; i++) {
            double p0 = (Math.PI * 0.5D * i) / latSeg;
            double p1 = (Math.PI * 0.5D * (i + 1)) / latSeg;
            float v0 = (float) i / latSeg * tileScale;
            float v1 = (float) (i + 1) / latSeg * tileScale;
            for (int j = 0; j < lonSeg; j++) {
                double t0 = (Math.PI * 2.0D * j) / lonSeg;
                double t1 = (Math.PI * 2.0D * (j + 1)) / lonSeg;
                float u0 = (float) j / lonSeg * tileScale * 2.5F + uvShift;
                float u1 = (float) (j + 1) / lonSeg * tileScale * 2.5F + uvShift;
                // 越靠近护盾底部边缘菲涅尔亮度越高
                float rimBoost = 1.0F - (float) i / (latSeg * 1.45F);
                drawUvQuad(mat, vc,
                        spherePt(baseCenter, radius, p0, t0),
                        spherePt(baseCenter, radius, p0, t1),
                        spherePt(baseCenter, radius, p1, t1),
                        spherePt(baseCenter, radius, p1, t0),
                        u0, v0, u1, v1, rgb, alpha * rimBoost);
            }
        }
    }

    private static Vec3 spherePt(Vec3 center, float r, double pitch, double theta) {
        double cp = Math.cos(pitch);
        return center.add(Math.cos(theta) * cp * r, Math.sin(pitch) * r, Math.sin(theta) * cp * r);
    }

    // 3D 高频分叉锯齿闪电链（确定性帧间跳动种子 + 中段支流分叉电弧）
    private static void drawJaggedLightning(Matrix4f mat, VertexConsumer vc, Vec3 start, Vec3 end,
                                            float jitterAmp, int seed, int segments, float halfWidth,
                                            HypostasisElement el, float alpha) {
        if (halfWidth <= 0.003F || alpha <= 0.01F) {
            return;
        }
        Vec3 axis = end.subtract(start);
        if (axis.lengthSqr() < 1.0E-4D) {
            return;
        }
        Vec3 dir = axis.normalize();
        Vec3 refUp = Math.abs(dir.y) > 0.92D ? new Vec3(1.0D, 0.0D, 0.0D) : new Vec3(0.0D, 1.0D, 0.0D);
        Vec3 n1 = dir.cross(refUp).normalize();
        Vec3 n2 = dir.cross(n1).normalize();

        Vec3 prev = start;
        for (int i = 1; i <= segments; i++) {
            float t = (float) i / segments;
            Vec3 cur = start.add(axis.scale(t));
            if (i < segments) {
                float env = Mth.sin(t * Mth.PI) * jitterAmp;
                float j1 = hashSigned(seed * 73 + i * 19) * env;
                float j2 = hashSigned(seed * 97 + i * 37) * env;
                cur = cur.add(n1.scale(j1)).add(n2.scale(j2));
            }
            drawSolidCrossRay(mat, vc, prev, cur, halfWidth * 2.55F, el.midRgb, alpha * 0.62F);
            drawSolidCrossRay(mat, vc, prev, cur, halfWidth * 0.48F, el.coreRgb, alpha * 0.78F);

            // 在第 1/3 和 2/3 节点处伸出锐利的分叉小支流电蛇！
            if (segments >= 7 && (i == segments / 3 || i == (segments * 2) / 3)) {
                Vec3 forkEnd = cur.add(axis.scale(0.18D))
                        .add(n1.scale(hashSigned(seed + i * 59) * jitterAmp * 1.35F))
                        .add(n2.scale(hashSigned(seed + i * 83) * jitterAmp * 1.35F));
                drawSolidCrossRay(mat, vc, cur, forkEnd, halfWidth * 1.1F, el.midRgb, alpha * 0.45F);
                drawSolidCrossRay(mat, vc, cur, forkEnd, halfWidth * 0.45F, el.coreRgb, alpha * 0.85F);
            }
            prev = cur;
        }
    }

    private static float hashSigned(int x) {
        int h = x * 374761393;
        h = (h ^ (h >> 13)) * 1274126177;
        h = h ^ (h >> 16);
        return ((h & 0xFFFF) / 32767.5F) - 1.0F;
    }

    private static void drawSolidCrossRay(Matrix4f mat, VertexConsumer vc, Vec3 start, Vec3 end,
                                          float hw, float[] rgb, float alpha) {
        Vec3 axis = end.subtract(start);
        if (axis.lengthSqr() < 1.0E-6D) {
            return;
        }
        Vec3 dir = axis.normalize();
        Vec3 refUp = Math.abs(dir.y) > 0.92D ? new Vec3(1.0D, 0.0D, 0.0D) : new Vec3(0.0D, 1.0D, 0.0D);
        // 像素闪电格子含上下透明留白边距，适度放宽包络半宽保持清晰电弧厚度
        float visualHw = hw * 1.65F;
        Vec3 s1 = dir.cross(refUp).normalize().scale(visualHw);
        Vec3 s2 = dir.cross(s1).normalize().scale(visualHw);
        drawTileQuad(mat, vc, start.subtract(s1), end.subtract(s1), end.add(s1), start.add(s1), T_PIXEL_LIGHTNING, rgb, alpha);
        drawTileQuad(mat, vc, start.subtract(s2), end.subtract(s2), end.add(s2), start.add(s2), T_PIXEL_LIGHTNING, rgb, alpha);
    }

    // 原版末影水晶（EndCrystal）风格：对角斜立（45° 滚转 + 35.26° 俯仰）的 6 面矩形像素晶核方块（彻底淘汰非 MC 的三角八面体锥）
    private static void drawEndCrystalCube(Matrix4f mat, VertexConsumer vc, Vec3 center,
                                           float halfRadius, float halfHeight, float spinRad,
                                           Vec3 camPos, float[] rgb, float alpha) {
        if (alpha <= 0.01F || halfRadius <= 0.005F) {
            return;
        }
        // 先绕 X 旋转 45°，再绕 Z 旋转 35.264° 使立方体对角顶点竖直朝上，最后按横向/纵向半径缩放并绕 Y 轴自旋
        double c45 = 0.70710678D;
        double ct = 0.81649658D; // cos(35.264°)
        double st = 0.57735027D; // sin(35.264°)
        double cy = Math.cos(spinRad);
        double sy = Math.sin(spinRad);
        // 立方体顶点到中心距离为 sqrt(3)，归一化使顶底尖点精确对应 halfHeight、赤道包络对应 halfRadius
        double xyScale = halfRadius * 0.72D;
        double yScale = halfHeight * 0.58D;

        Vec3[] v = new Vec3[8];
        int idx = 0;
        for (int sx : new int[]{-1, 1}) {
            for (int sySign : new int[]{-1, 1}) {
                for (int sz : new int[]{-1, 1}) {
                    double y1 = sySign * c45 - sz * c45;
                    double z1 = sySign * c45 + sz * c45;
                    double x2 = sx * ct - y1 * st;
                    double y2 = sx * st + y1 * ct;
                    double rx = (x2 * cy + z1 * sy) * xyScale;
                    double rz = (-x2 * sy + z1 * cy) * xyScale;
                    v[idx++] = center.add(rx, y2 * yScale, rz);
                }
            }
        }
        int[][] faces = {
                {0, 1, 3, 2}, {4, 6, 7, 5},
                {0, 4, 5, 1}, {2, 3, 7, 6},
                {0, 2, 6, 4}, {1, 5, 7, 3}
        };
        float[] faceShades = {0.92F, 0.92F, 0.82F, 1.00F, 0.86F, 0.96F};
        for (int f = 0; f < 6; f++) {
            Vec3 p0 = v[faces[f][0]];
            Vec3 p1 = v[faces[f][1]];
            Vec3 p2 = v[faces[f][2]];
            Vec3 p3 = v[faces[f][3]];
            Vec3 outHint = p0.add(p2).scale(0.5D).subtract(center);
            Vec3 outNormal = computeOutwardTriNormal(p0, p1, p2, outHint);
            if (isPerspectiveFrontFace(p0, p1, p2, outNormal, camPos)) {
                float sh = faceShades[f];
                float[] shaded = {rgb[0] * sh, rgb[1] * sh, rgb[2] * sh};
                drawTileQuad(mat, vc, p0, p1, p2, p3, T_CRYSTAL_CORE, shaded, alpha);
            }
        }
    }

    // 通用染色 3D 矩形长方柱（支持任意图集方块面材质 + 精确透视背面剔除 + 原版方块三轴明暗）
    private static void drawOrientedColoredCuboid(Matrix4f mat, VertexConsumer vc, Vec3 base, Vec3 tip,
                                                  float halfWidth, float rollRad, int tileId,
                                                  Vec3 camPos, float[] baseRgb, float alpha) {
        drawOrientedRectBox(mat, vc, base, tip, halfWidth, halfWidth, rollRad, null, tileId, camPos, baseRgb, alpha);
    }

    // 支持独立宽/高矩形截面的 Blockbench 6 面长方体原语（用于原版方块海豚躯干/扁平尾鳍/胸鳍、石碑台座、火蝶躯干等）
    private static void drawOrientedRectBox(Matrix4f mat, VertexConsumer vc, Vec3 base, Vec3 tip,
                                            float halfW, float halfH, float rollRad, Vec3 explicitUp,
                                            int tileId, Vec3 camPos, float[] baseRgb, float alpha) {
        if (alpha <= 0.01F || halfW <= 0.004F || halfH <= 0.004F) {
            return;
        }
        Vec3 axis = tip.subtract(base);
        double lenSqr = axis.lengthSqr();
        if (lenSqr < 1.0E-6D) {
            return;
        }
        Vec3 dir = axis.scale(1.0D / Math.sqrt(lenSqr));
        Vec3 ref = (explicitUp != null && Math.abs(dir.dot(explicitUp)) < 0.94D)
                ? explicitUp
                : (Math.abs(dir.y) > 0.92D ? new Vec3(1.0D, 0.0D, 0.0D) : new Vec3(0.0D, 1.0D, 0.0D));
        Vec3 u0 = dir.cross(ref).normalize();
        Vec3 v0 = u0.cross(dir).normalize();
        double cr = Math.cos(rollRad);
        double sr = Math.sin(rollRad);
        Vec3 u = u0.scale(cr * halfW).add(v0.scale(sr * halfW));
        Vec3 v = v0.scale(cr * halfH).subtract(u0.scale(sr * halfH));

        Vec3 b0 = base.subtract(u).subtract(v);
        Vec3 b1 = base.add(u).subtract(v);
        Vec3 b2 = base.add(u).add(v);
        Vec3 b3 = base.subtract(u).add(v);
        Vec3 t0 = tip.subtract(u).subtract(v);
        Vec3 t1 = tip.add(u).subtract(v);
        Vec3 t2 = tip.add(u).add(v);
        Vec3 t3 = tip.subtract(u).add(v);

        Vec3 center = base.add(tip).scale(0.5D);
        float[] topCol = baseRgb;
        float[] nsCol = {baseRgb[0] * 0.91F, baseRgb[1] * 0.92F, baseRgb[2] * 0.94F};
        float[] ewCol = {baseRgb[0] * 0.80F, baseRgb[1] * 0.82F, baseRgb[2] * 0.86F};

        emitColoredBoxFaceIfFront(mat, vc, t3, t2, b2, b3, center, camPos, tileId, topCol, alpha);
        emitColoredBoxFaceIfFront(mat, vc, t1, t0, b0, b1, center, camPos, tileId, ewCol, alpha);
        emitColoredBoxFaceIfFront(mat, vc, t2, t1, b1, b2, center, camPos, tileId, nsCol, alpha);
        emitColoredBoxFaceIfFront(mat, vc, t0, t3, b3, b0, center, camPos, tileId, nsCol, alpha);
        emitColoredBoxFaceIfFront(mat, vc, t0, t1, t2, t3, center, camPos, tileId, topCol, alpha);
        emitColoredBoxFaceIfFront(mat, vc, b3, b2, b1, b0, center, camPos, tileId, ewCol, alpha);
    }

    private static void emitColoredBoxFaceIfFront(Matrix4f mat, VertexConsumer vc,
                                                  Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3,
                                                  Vec3 boxCenter, Vec3 camPos, int tileId, float[] rgb, float alpha) {
        Vec3 outHint = p0.add(p2).scale(0.5D).subtract(boxCenter);
        Vec3 outNormal = computeOutwardTriNormal(p0, p1, p2, outHint);
        if (isPerspectiveFrontFace(p0, p1, p2, outNormal, camPos)) {
            drawTileQuad(mat, vc, p0, p1, p2, p3, tileId, rgb, alpha);
        }
    }

    // 竖向十字正交（X-Cross）二值透明原生像素立面通用原语（顶对齐 vMin，底对齐 vMax）
    private static void drawCrossedVerticalPixelSprite(Matrix4f mat, VertexConsumer vc, Vec3 base, Vec3 tip,
                                                       float halfWidth, float rollRad,
                                                       float uMinRaw, float vMinRaw, float uMaxRaw, float vMaxRaw,
                                                       float alpha) {
        if (alpha <= 0.01F || halfWidth <= 0.005F) {
            return;
        }
        Vec3 axis = tip.subtract(base);
        double lenSqr = axis.lengthSqr();
        if (lenSqr < 1.0E-6D) {
            return;
        }
        Vec3 dir = axis.scale(1.0D / Math.sqrt(lenSqr));
        Vec3 ref = Math.abs(dir.y) > 0.92D ? new Vec3(1.0D, 0.0D, 0.0D) : new Vec3(0.0D, 1.0D, 0.0D);
        Vec3 u0 = dir.cross(ref).normalize();
        Vec3 v0 = dir.cross(u0).normalize();
        double cr = Math.cos(rollRad);
        double sr = Math.sin(rollRad);
        Vec3 s1 = u0.scale(cr * halfWidth).add(v0.scale(sr * halfWidth));
        Vec3 s2 = v0.scale(cr * halfWidth).subtract(u0.scale(sr * halfWidth));

        float epsU = 0.0015F;
        float epsV = 0.003F;
        float uMin = uMinRaw + epsU;
        float uMax = uMaxRaw - epsU;
        float vMin = vMinRaw + epsV;
        float vMax = vMaxRaw - epsV;

        drawUvQuad(mat, vc, tip.subtract(s1), tip.add(s1), base.add(s1), base.subtract(s1),
                uMin, vMin, uMax, vMax, MC_SHADE_TOP, alpha);
        drawUvQuad(mat, vc, tip.subtract(s2), tip.add(s2), base.add(s2), base.subtract(s2),
                uMin, vMin, uMax, vMax, MC_SHADE_NS, alpha);
    }

    // 横向轴对齐十字正交（+-Cross）二值透明原生像素刺刃/飞矛通用原语（root 对应 uMin，tip 对应 uMax）
    private static void drawCrossedDirectedPixelSprite(Matrix4f mat, VertexConsumer vc, Vec3 root, Vec3 tip,
                                                       float halfHeight, float rollRad,
                                                       float uRootRaw, float vTopRaw, float uTipRaw, float vBotRaw,
                                                       float alpha) {
        if (alpha <= 0.01F || halfHeight <= 0.005F) {
            return;
        }
        Vec3 axis = tip.subtract(root);
        double lenSqr = axis.lengthSqr();
        if (lenSqr < 1.0E-6D) {
            return;
        }
        Vec3 dir = axis.scale(1.0D / Math.sqrt(lenSqr));
        Vec3 ref = Math.abs(dir.y) > 0.92D ? new Vec3(1.0D, 0.0D, 0.0D) : new Vec3(0.0D, 1.0D, 0.0D);
        Vec3 u0 = dir.cross(ref).normalize();
        Vec3 v0 = dir.cross(u0).normalize();
        double cr = Math.cos(rollRad);
        double sr = Math.sin(rollRad);
        Vec3 s1 = u0.scale(cr * halfHeight).add(v0.scale(sr * halfHeight));
        Vec3 s2 = v0.scale(cr * halfHeight).subtract(u0.scale(sr * halfHeight));

        float epsU = 0.0015F;
        float epsV = 0.003F;
        float uTail = uRootRaw + epsU;
        float uTip = uTipRaw - epsU;
        float vTop = vTopRaw + epsV;
        float vBot = vBotRaw - epsV;

        putUvVertex(mat, vc, root.add(s1), uTail, vTop, MC_SHADE_TOP, alpha);
        putUvVertex(mat, vc, tip.add(s1), uTip, vTop, MC_SHADE_TOP, alpha);
        putUvVertex(mat, vc, tip.subtract(s1), uTip, vBot, MC_SHADE_TOP, alpha);
        putUvVertex(mat, vc, root.subtract(s1), uTail, vBot, MC_SHADE_TOP, alpha);

        putUvVertex(mat, vc, root.add(s2), uTail, vTop, MC_SHADE_NS, alpha);
        putUvVertex(mat, vc, tip.add(s2), uTip, vTop, MC_SHADE_NS, alpha);
        putUvVertex(mat, vc, tip.subtract(s2), uTip, vBot, MC_SHADE_NS, alpha);
        putUvVertex(mat, vc, root.subtract(s2), uTail, vBot, MC_SHADE_NS, alpha);
    }

    // ==================== 无相之冰纯正《我的世界》方块长方柱 + 二值像素镂空立面原语 ====================

    // Blockbench 风格 3D 定向蓝冰长方体方柱/小冰块（全 6 面正交矩形方块面 + 精确透视正面剔除 + 原版方块三阶方向明暗）
    private static void drawOrientedIceCuboid(Matrix4f mat, VertexConsumer vc, Vec3 base, Vec3 tip,
                                              float halfWidth, float rollRad, Vec3 camPos, float alpha) {
        if (alpha <= 0.01F || halfWidth <= 0.005F) {
            return;
        }
        Vec3 axis = tip.subtract(base);
        double lenSqr = axis.lengthSqr();
        if (lenSqr < 1.0E-6D) {
            return;
        }
        Vec3 dir = axis.scale(1.0D / Math.sqrt(lenSqr));
        Vec3 ref = Math.abs(dir.y) > 0.92D ? new Vec3(1.0D, 0.0D, 0.0D) : new Vec3(0.0D, 1.0D, 0.0D);
        Vec3 u0 = dir.cross(ref).normalize();
        Vec3 v0 = dir.cross(u0).normalize();
        double cr = Math.cos(rollRad);
        double sr = Math.sin(rollRad);
        Vec3 u = u0.scale(cr * halfWidth).add(v0.scale(sr * halfWidth));
        Vec3 v = v0.scale(cr * halfWidth).subtract(u0.scale(sr * halfWidth));

        // 底面 4 顶点 b0..b3 与顶面 4 顶点 t0..t3
        Vec3 b0 = base.subtract(u).subtract(v);
        Vec3 b1 = base.add(u).subtract(v);
        Vec3 b2 = base.add(u).add(v);
        Vec3 b3 = base.subtract(u).add(v);
        Vec3 t0 = tip.subtract(u).subtract(v);
        Vec3 t1 = tip.add(u).subtract(v);
        Vec3 t2 = tip.add(u).add(v);
        Vec3 t3 = tip.subtract(u).add(v);

        Vec3 center = base.add(tip).scale(0.5D);
        // 4 个正交长方侧面 + 顶底端盖面，仅渲染面向相机的正面（零内部穿模，100% 实心原版蓝冰方块感）
        emitIceBoxFaceIfFront(mat, vc, t0, t1, b1, b0, center, camPos, MC_SHADE_NS, alpha);
        emitIceBoxFaceIfFront(mat, vc, t1, t2, b2, b1, center, camPos, MC_SHADE_EW, alpha);
        emitIceBoxFaceIfFront(mat, vc, t2, t3, b3, b2, center, camPos, MC_SHADE_NS, alpha);
        emitIceBoxFaceIfFront(mat, vc, t3, t0, b0, b3, center, camPos, MC_SHADE_EW, alpha);
        emitIceBoxFaceIfFront(mat, vc, t3, t2, t1, t0, center, camPos, MC_SHADE_TOP, alpha);
        emitIceBoxFaceIfFront(mat, vc, b0, b1, b2, b3, center, camPos, MC_SHADE_EW, alpha);
    }

    private static void emitIceBoxFaceIfFront(Matrix4f mat, VertexConsumer vc,
                                              Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3,
                                              Vec3 boxCenter, Vec3 camPos, float[] shadeRgb, float alpha) {
        Vec3 faceCenter = p0.add(p2).scale(0.5D);
        Vec3 outHint = faceCenter.subtract(boxCenter);
        Vec3 outNormal = computeOutwardTriNormal(p0, p1, p2, outHint);
        if (isPerspectiveFrontFace(p0, p1, p2, outNormal, camPos)) {
            drawTileQuad(mat, vc, p0, p1, p2, p3, T_ICE_SPIKE, shadeRgb, alpha);
        }
    }

    // 原版紫水晶簇 / 滴水石锥式十字正交（X-Cross）16x32 二值透明（0/255）原生像素画冰笋/冰晶簇立面（适配 128x64 图集 UV）
    private static void drawCrossedPixelSpire(Matrix4f mat, VertexConsumer vc, Vec3 base, Vec3 tip,
                                              float halfWidth, float rollRad, boolean sideClusterVariant, float alpha) {
        float uMin = sideClusterVariant ? 0.375F : 0.25F;
        float uMax = sideClusterVariant ? 0.50F : 0.375F;
        drawCrossedVerticalPixelSprite(mat, vc, base, tip, halfWidth, rollRad, uMin, 0.50F, uMax, 1.00F, alpha);
    }

    // 原版箭矢 / 三叉戟式十字正交 32x16 二值像素画「追踪冰棱飞矛」+ 3D 蓝冰方条脊核 + 尾随翻滚小蓝冰方块颗粒
    private static void drawMcPixelFlyingIceLance(Matrix4f mat, VertexConsumer vc, Vec3 pos, Vec3 dir,
                                                  float scale, float rollRad, float age, int entitySeed,
                                                  Vec3 camPos, float alpha) {
        Vec3 tail = pos.subtract(dir.scale(1.05D * scale));
        Vec3 tip = pos.add(dir.scale(1.05D * scale));
        float halfH = 0.525F * scale;

        Vec3 ref = Math.abs(dir.y) > 0.92D ? new Vec3(1.0D, 0.0D, 0.0D) : new Vec3(0.0D, 1.0D, 0.0D);
        Vec3 u0 = dir.cross(ref).normalize();
        Vec3 v0 = dir.cross(u0).normalize();

        // 1) 尾随翻滚的 3 粒纯正 MC 3D 蓝冰小方块残影颗粒
        for (int p = 2; p >= 0; p--) {
            double backDist = (1.12D + p * 0.42D + ((age * 0.12D + p * 0.33D) % 0.38D)) * scale;
            double ang = age * 0.28D + p * 2.1D + entitySeed;
            Vec3 lateral = u0.scale(Math.cos(ang) * 0.14D * scale).add(v0.scale(Math.sin(ang) * 0.14D * scale));
            Vec3 cubePos = pos.subtract(dir.scale(backDist)).add(lateral);
            float cubeHalf = (0.092F - p * 0.018F) * scale;
            Vec3 cubeAxis = new Vec3(Math.sin(ang) * 0.4D, 0.92D, Math.cos(ang) * 0.4D).normalize().scale(cubeHalf);
            drawOrientedIceCuboid(mat, vc, cubePos.subtract(cubeAxis), cubePos.add(cubeAxis),
                    cubeHalf, (float) ang, camPos, alpha * (0.92F - p * 0.18F));
        }

        // 2) 中轴嵌入一根扎实的 3D 蓝冰长方条脊核
        drawOrientedIceCuboid(mat, vc, pos.subtract(dir.scale(0.62D * scale)), pos.add(dir.scale(0.68D * scale)),
                0.095F * scale, rollRad + 0.785F, camPos, alpha);

        // 3) 十字正交双平面渲染 128x64 图集左下 32x16 二值透明像素飞矛贴图（u: 0.0..0.25, v: 0.75..1.0）
        drawCrossedDirectedPixelSprite(mat, vc, tail, tip, halfH, rollRad, 0.00F, 0.75F, 0.25F, 1.00F, alpha);
    }

    // 无相之冰纯正 MC 方块+像素风「破土寒冰晶簇」：
    // 由底层破冰翻起的 3D 蓝冰小方块、中下段倾斜阶梯 3D 蓝冰长方柱，以及顶端 1:2 等像素比例的十字二值像素冰笋/锯齿冰簇组成，
    // 按到相机的真实距离由远及近画家排序，兼具原版方块厚重感与滴水石锥/紫水晶簇的纯正像素阶梯轮廓！
    private static void drawMcPixelIceSpikeCluster(Matrix4f mat, VertexConsumer vc, Vec3 groundPos,
                                                   float scale, float yawRad, Vec3 camPos, float alpha) {
        if (scale <= 0.02F || alpha <= 0.01F) {
            return;
        }
        // 共 9 个组件：0..3 为底座翻起蓝冰小方块，4..7 为四方错落斜插的「蓝冰方柱+锯齿像素侧簇」，8 为中央「二段阶梯蓝冰方柱+主像素冰笋」
        int total = 9;
        Vec3[] bases = new Vec3[total];
        Vec3[] tips = new Vec3[total];
        float[] widths = new float[total];
        float[] rolls = new float[total];
        int[] kinds = new int[total]; // 0=纯3D蓝冰方块, 1=方柱+侧簇像素片, 2=中央二段方柱+主冰笋像素片
        double[] depths = new double[total];
        int idx = 0;

        // 1) 底座四周 4 块破土斜翻的 3D 蓝冰小方块（原版 blue_ice 碎块质感）
        for (int b = 0; b < 4; b++) {
            double ba = yawRad + b * (Math.PI * 0.5D) + 0.65D;
            double bx = Math.cos(ba);
            double bz = Math.sin(ba);
            bases[idx] = groundPos.add(bx * 0.52D * scale, -0.06D, bz * 0.52D * scale);
            tips[idx] = bases[idx].add(bx * 0.42D * scale, 0.52D * scale, bz * 0.42D * scale);
            widths[idx] = 0.23F * scale;
            rolls[idx] = (float) ba + 0.35F;
            kinds[idx] = 0;
            idx++;
        }

        // 2) 4 株高低倾角错落斜插的次级「3D 蓝冰方柱 + 16x32 双叉锯齿像素冰簇」
        float[] subHeights = {2.16F, 1.64F, 1.96F, 1.52F};
        float[] subSpreads = {0.78F, 0.88F, 0.82F, 0.92F};
        double[] subAngles = {0.05D, 1.48D, 3.05D, 4.62D};
        for (int i = 0; i < 4; i++) {
            double ang = yawRad + subAngles[i];
            double ox = Math.cos(ang);
            double oz = Math.sin(ang);
            bases[idx] = groundPos.add(ox * 0.26D * scale, -0.06D, oz * 0.26D * scale);
            tips[idx] = bases[idx].add(ox * subSpreads[i] * scale, subHeights[i] * scale, oz * subSpreads[i] * scale);
            widths[idx] = (0.42F + (i % 2 == 0 ? 0.06F : 0.0F)) * scale;
            rolls[idx] = (float) ang + 0.25F;
            kinds[idx] = 1;
            idx++;
        }

        // 3) 中央昂扬主冰晶柱（二段阶梯 3D 蓝冰方柱底座 + 顶部高耸 16x32 主像素冰笋冠）
        bases[idx] = groundPos.add(0.0D, -0.08D, 0.0D);
        tips[idx] = groundPos.add(Math.cos(yawRad) * 0.14D * scale, 3.32D * scale, Math.sin(yawRad) * 0.14D * scale);
        widths[idx] = 0.72F * scale;
        rolls[idx] = yawRad + 0.20F;
        kinds[idx] = 2;

        int[] order = new int[total];
        for (int i = 0; i < total; i++) {
            order[i] = i;
            depths[i] = bases[i].lerp(tips[i], 0.35D).distanceToSqr(camPos);
        }
        for (int i = 1; i < total; i++) {
            int key = order[i];
            double kd = depths[key];
            int j = i - 1;
            while (j >= 0 && depths[order[j]] < kd) {
                order[j + 1] = order[j];
                j--;
            }
            order[j + 1] = key;
        }

        for (int i = 0; i < total; i++) {
            int k = order[i];
            if (kinds[k] == 0) {
                drawOrientedIceCuboid(mat, vc, bases[k], tips[k], widths[k], rolls[k], camPos, alpha);
            } else if (kinds[k] == 1) {
                drawOrientedIceCuboid(mat, vc, bases[k], bases[k].lerp(tips[k], 0.46D), widths[k] * 0.44F, rolls[k], camPos, alpha);
                drawCrossedPixelSpire(mat, vc, bases[k].lerp(tips[k], 0.10D), tips[k], widths[k], rolls[k] + 0.4F, true, alpha);
            } else {
                // 中央一阶厚蓝冰方柱 + 二阶收窄蓝冰方芯 + 顶端 16x32 二值像素主冰笋（严格 1:2 正方形像素比例）
                drawOrientedIceCuboid(mat, vc, bases[k], bases[k].lerp(tips[k], 0.36D), widths[k] * 0.46F, rolls[k], camPos, alpha);
                drawOrientedIceCuboid(mat, vc, bases[k].lerp(tips[k], 0.32D), bases[k].lerp(tips[k], 0.62D), widths[k] * 0.28F, rolls[k] + 0.35F, camPos, alpha);
                drawCrossedPixelSpire(mat, vc, bases[k].lerp(tips[k], 0.14D), tips[k], widths[k], rolls[k] + 0.35F, false, alpha);
            }
        }
    }

    private static boolean isPerspectiveFrontFace(Vec3 p0, Vec3 p1, Vec3 p2, Vec3 outNormal, Vec3 camPos) {
        double cx = (p0.x + p1.x + p2.x) * (1.0D / 3.0D);
        double cy = (p0.y + p1.y + p2.y) * (1.0D / 3.0D);
        double cz = (p0.z + p1.z + p2.z) * (1.0D / 3.0D);
        return outNormal.x * (camPos.x - cx) + outNormal.y * (camPos.y - cy) + outNormal.z * (camPos.z - cz) > 0.0D;
    }

    private static Vec3 computeOutwardTriNormal(Vec3 p0, Vec3 p1, Vec3 p2, Vec3 outwardHint) {
        Vec3 n = p1.subtract(p0).cross(p2.subtract(p0));
        double len = n.length();
        if (len < 1.0E-6D) {
            double hLen = outwardHint.length();
            return hLen < 1.0E-6D ? new Vec3(0.0D, 1.0D, 0.0D) : outwardHint.scale(1.0D / hLen);
        }
        n = n.scale(1.0D / len);
        return n.dot(outwardHint) < 0.0D ? n.scale(-1.0D) : n;
    }

    // 带精确透视背面剔除与原版方块三轴方向明暗的旋转 3D 錾制元素立方块
    private static void draw3DCubePrism(Matrix4f mat, VertexConsumer vc, Vec3 center, float halfSize,
                                        float yawRad, float pitchRad, Vec3 camPos,
                                        float[] outerRgb, float[] edgeRgb, float alpha) {
        if (alpha <= 0.01F || halfSize <= 0.01F) {
            return;
        }
        double cy = Math.cos(yawRad);
        double sy = Math.sin(yawRad);
        double cp = Math.cos(pitchRad);
        double sp = Math.sin(pitchRad);
        Vec3[] v = new Vec3[8];
        int idx = 0;
        for (int sx : new int[]{-1, 1}) {
            for (int sySign : new int[]{-1, 1}) {
                for (int sz : new int[]{-1, 1}) {
                    double x0 = sx * halfSize;
                    double y0 = sySign * halfSize;
                    double z0 = sz * halfSize;
                    double y1 = y0 * cp - z0 * sp;
                    double z1 = y0 * sp + z0 * cp;
                    double x2 = x0 * cy + z1 * sy;
                    double z2 = -x0 * sy + z1 * cy;
                    v[idx++] = center.add(x2, y1, z2);
                }
            }
        }
        int[][] faces = {
                {0, 1, 3, 2}, {4, 6, 7, 5},
                {0, 4, 5, 1}, {2, 3, 7, 6},
                {0, 2, 6, 4}, {1, 5, 7, 3}
        };
        float[] axisShades = {0.82F, 0.88F, 0.78F, 1.00F, 0.92F, 0.94F};
        for (int f = 0; f < faces.length; f++) {
            Vec3 p0 = v[faces[f][0]];
            Vec3 p1 = v[faces[f][1]];
            Vec3 p2 = v[faces[f][2]];
            Vec3 p3 = v[faces[f][3]];
            Vec3 outHint = p0.add(p2).scale(0.5D).subtract(center);
            Vec3 outNormal = computeOutwardTriNormal(p0, p1, p2, outHint);
            if (isPerspectiveFrontFace(p0, p1, p2, outNormal, camPos)) {
                boolean isBrightFace = (f == 2 || f == 3);
                float[] base = isBrightFace ? edgeRgb : outerRgb;
                float sh = axisShades[f];
                float[] shaded = {base[0] * sh, base[1] * sh, base[2] * sh};
                int tileId = isBrightFace ? T_SHELL_BRIGHT : T_SHELL_CUBE;
                drawTileQuad(mat, vc, p0, p1, p2, p3, tileId, shaded, alpha);
            }
        }
    }

    // 无相之岩专属：纯正 MC 阶梯方块建筑风「金纹錾制玄岩石碑」（厚重玄武岩底座方台 + 镌刻岩印主碑方柱 + 阶梯檐冠 + 悬浮旋转岩晶方块 + 4 块崩裂岩石方块）
    private static void drawGeoStoneSteleMonolith(Matrix4f mat, VertexConsumer vc, Vec3 groundPos,
                                                  float scale, float yawRad, float age,
                                                  Vec3 camPos, HypostasisElement el, float alpha) {
        if (scale <= 0.02F || alpha <= 0.01F) {
            return;
        }
        // 将四周 4 块崩裂岩石方块与中央石碑主体按距相机远近排序，杜绝无深度写入下的前后遮挡错位
        Vec3[] rockCenters = new Vec3[5];
        double[] depths = new double[5];
        int[] order = new int[5];
        for (int k = 0; k < 4; k++) {
            double a = yawRad + k * (Math.PI * 0.5D) + 0.45D;
            rockCenters[k] = groundPos.add(Math.cos(a) * 0.88D * scale, 0.26D * scale, Math.sin(a) * 0.88D * scale);
        }
        rockCenters[4] = groundPos.add(0.0D, 1.6D * scale, 0.0D);
        for (int i = 0; i < 5; i++) {
            order[i] = i;
            depths[i] = rockCenters[i].distanceToSqr(camPos);
        }
        for (int i = 1; i < 5; i++) {
            int key = order[i];
            double kd = depths[key];
            int j = i - 1;
            while (j >= 0 && depths[order[j]] < kd) {
                order[j + 1] = order[j];
                j--;
            }
            order[j + 1] = key;
        }

        for (int idx = 0; idx < 5; idx++) {
            int k = order[idx];
            if (k < 4) {
                double a = yawRad + k * (Math.PI * 0.5D) + 0.45D;
                draw3DCubePrism(mat, vc, rockCenters[k], 0.28F * scale, (float) a, 0.38F + k * 0.2F,
                        camPos, el.midRgb, el.coreRgb, alpha * 0.94F);
            } else {
                // 1) 宽厚錾制黑石基座方台（近似 1:1 扎实方块比例）
                drawOrientedColoredCuboid(mat, vc, groundPos.add(0.0D, -0.05D, 0.0D),
                        groundPos.add(0.0D, 0.82D * scale, 0.0D), 0.56F * scale, yawRad,
                        T_GEO_STELE, camPos, el.midRgb, alpha * 0.96F);
                // 2) 上下两块严格 1:1 正方形像素比例叠砌的镌刻金纹岩印主碑块（宽 0.88 x 高 0.88 x 2，绝不纵向拉伸像素！）
                drawOrientedColoredCuboid(mat, vc, groundPos.add(0.0D, 0.80D * scale, 0.0D),
                        groundPos.add(0.0D, 1.68D * scale, 0.0D), 0.44F * scale, yawRad,
                        T_GEO_STELE, camPos, el.midRgb, alpha * 0.98F);
                drawOrientedColoredCuboid(mat, vc, groundPos.add(0.0D, 1.66D * scale, 0.0D),
                        groundPos.add(0.0D, 2.54D * scale, 0.0D), 0.44F * scale, yawRad,
                        T_GEO_STELE, camPos, el.midRgb, alpha * 0.98F);
                // 3) 顶部外挑錾制金檐方冠 + 发光信标芯台
                drawOrientedColoredCuboid(mat, vc, groundPos.add(0.0D, 2.52D * scale, 0.0D),
                        groundPos.add(0.0D, 2.98D * scale, 0.0D), 0.52F * scale, yawRad,
                        T_SHELL_CUBE, camPos, el.midRgb, alpha * 0.96F);
                drawOrientedColoredCuboid(mat, vc, groundPos.add(0.0D, 2.96D * scale, 0.0D),
                        groundPos.add(0.0D, 3.30D * scale, 0.0D), 0.30F * scale, yawRad,
                        T_SHELL_BRIGHT, camPos, el.coreRgb, alpha * 0.98F);
                // 4) 碑顶悬浮自旋的末影水晶式琥珀岩晶方块
                drawEndCrystalCube(mat, vc, groundPos.add(0.0D, 3.82D * scale, 0.0D),
                        0.34F * scale, 0.38F * scale, yawRad + age * 0.16F, camPos, el.coreRgb, alpha * 0.98F);
            }
        }
    }

    // 无相之火专属：纯正 MC 像素风振翅炽焰火蝶（3D 炽亮方块蝶躯 + 远近排序 1px 炭红描边二值像素火蝶双翅 + 尾随火星小方块）
    private static void drawPyroButterfly3D(Matrix4f mat, VertexConsumer vc, Vec3 center, float scale,
                                            float yawDeg, float flapPhase, float age,
                                            Vec3 camPos, HypostasisElement el, float alpha) {
        if (alpha <= 0.01F || scale <= 0.02F) {
            return;
        }
        float yawRad = (yawDeg + 90.0F) * Mth.DEG_TO_RAD;
        Vec3 fwd = new Vec3(Math.cos(yawRad), 0.0D, Math.sin(yawRad));
        Vec3 right = new Vec3(-fwd.z, 0.0D, fwd.x);
        Vec3 up = new Vec3(0.0D, 1.0D, 0.0D);

        // 尾随飘散的 2 粒迷你 3D 火星小方块
        for (int p = 1; p >= 0; p--) {
            double back = (0.58D + p * 0.34D) * scale;
            Vec3 sp = center.subtract(fwd.scale(back)).add(
                    right.scale(Math.sin(age * 0.45D + p * 2.0D) * 0.14D * scale))
                    .add(0.0D, Math.cos(age * 0.5D + p) * 0.10D * scale, 0.0D);
            draw3DCubePrism(mat, vc, sp, (0.065F - p * 0.015F) * scale, age * 0.35F + p, age * 0.42F,
                    camPos, el.midRgb, el.coreRgb, alpha * (0.86F - p * 0.22F));
        }

        float flapRad = Mth.sin(flapPhase) * 0.76F;
        double cf = Math.cos(flapRad);
        double sf = Math.sin(flapRad);

        // 按左右双翅距相机远近决定：远侧翅 -> 3D 方块蝶身 -> 近侧翅
        Vec3 leftProbe = center.add(right.scale(-0.45D * cf * scale));
        Vec3 rightProbe = center.add(right.scale(0.45D * cf * scale));
        int farSide = leftProbe.distanceToSqr(camPos) >= rightProbe.distanceToSqr(camPos) ? -1 : 1;
        int nearSide = -farSide;

        drawPyroButterflyWingPair(mat, vc, center, fwd, right, up, farSide, cf, sf, scale, MC_SHADE_NS, alpha);

        // 3D 炽金像素长方体蝶身 + 头部小方晶块
        drawOrientedRectBox(mat, vc, center.subtract(fwd.scale(0.42D * scale)), center.add(fwd.scale(0.32D * scale)),
                0.075F * scale, 0.075F * scale, 0.0F, up, T_BRIGHT_CORE, camPos, el.coreRgb, alpha);
        drawOrientedRectBox(mat, vc, center.add(fwd.scale(0.30D * scale)), center.add(fwd.scale(0.46D * scale)),
                0.092F * scale, 0.092F * scale, 0.0F, up, T_SHELL_BRIGHT, camPos, el.coreRgb, alpha);

        drawPyroButterflyWingPair(mat, vc, center, fwd, right, up, nearSide, cf, sf, scale, MC_SHADE_TOP, alpha);
    }

    private static void drawPyroButterflyWingPair(Matrix4f mat, VertexConsumer vc, Vec3 center,
                                                  Vec3 fwd, Vec3 right, Vec3 up, int side,
                                                  double cf, double sf, float scale, float[] shade, float alpha) {
        Vec3 wingAxis = right.scale(side * cf).add(up.scale(sf));
        // 上前翅（宽阔凤蝶扇形比例，保持 1:1 正方形像素颗粒感与 1px 炭红描边）
        Vec3 fBase1 = center.add(fwd.scale(0.42D * scale));
        Vec3 fBase2 = center.subtract(fwd.scale(0.14D * scale));
        Vec3 fTip1 = center.add(fwd.scale(0.68D * scale)).add(wingAxis.scale(0.88D * scale));
        Vec3 fTip2 = center.subtract(fwd.scale(0.16D * scale)).add(wingAxis.scale(0.82D * scale));
        drawTileQuad(mat, vc, fBase1, fTip1, fTip2, fBase2, T_PYRO_WING, shade, alpha);

        // 下后翅（与前翅自然叠接的饱满后翼）
        Vec3 hBase1 = center.subtract(fwd.scale(0.06D * scale));
        Vec3 hBase2 = center.subtract(fwd.scale(0.46D * scale));
        Vec3 hTip1 = center.subtract(fwd.scale(0.10D * scale)).add(wingAxis.scale(0.64D * scale));
        Vec3 hTip2 = center.subtract(fwd.scale(0.66D * scale)).add(wingAxis.scale(0.54D * scale));
        drawTileQuad(mat, vc, hBase1, hTip1, hTip2, hBase2, T_PYRO_WING, shade, alpha);
    }

    // 无相之水专属：100% 还原《我的世界》原版 DolphinModel 的 7 长方体方块像素海豚 + 尾随飞溅水珠小方块（彻底消灭低模纸飞机三角锥！）
    private static void drawHydroDolphin3D(Matrix4f mat, VertexConsumer vc, Vec3 center, Vec3 vel,
                                           float scale, float age, Vec3 camPos, float alpha) {
        if (alpha <= 0.01F || scale <= 0.02F) {
            return;
        }
        Vec3 fwd = vel.lengthSqr() > 1.0E-5D ? vel.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
        Vec3 worldUp = Math.abs(fwd.y) > 0.92D ? new Vec3(1.0D, 0.0D, 0.0D) : new Vec3(0.0D, 1.0D, 0.0D);
        Vec3 right = fwd.cross(worldUp).normalize();
        Vec3 up = right.cross(fwd).normalize();

        float[] bodyBlue = {0.38F, 0.78F, 1.00F};
        float[] snoutAqua = {0.52F, 0.86F, 1.00F};
        float[] tailBlue = {0.32F, 0.72F, 0.98F};
        float[] finAqua = {0.62F, 0.90F, 1.00F};
        float[] finDeep = {0.22F, 0.64F, 0.96F};

        // 尾随飞溅的 3 粒 3D 像素水珠小方块
        for (int p = 2; p >= 0; p--) {
            Vec3 dropPos = center.subtract(fwd.scale((1.65D + p * 0.42D) * scale))
                    .add(right.scale(Math.sin(age * 0.5D + p * 1.9D) * 0.24D * scale))
                    .add(up.scale(Math.cos(age * 0.4D + p) * 0.16D * scale));
            float dh = (0.095F - p * 0.018F) * scale;
            drawOrientedRectBox(mat, vc, dropPos.subtract(up.scale(dh)), dropPos.add(up.scale(dh)),
                    dh, dh, age * 0.3F + p, up, T_HYDRO_BODY, camPos, finAqua, alpha * (0.88F - p * 0.18F));
        }

        // 构建原版海豚 7 个 Blockbench 矩形长方体部件并按距相机远近排序绘制：
        // 0=前突方吻(snout), 1=主头躯干(body), 2=微垂尾柄(tailStock), 3=水平宽扁尾鳍(tailFluke), 4=竖立背鳍(dorsalFin), 5/6=左右胸鳍(flippers)
        Vec3[] bStarts = new Vec3[7];
        Vec3[] bEnds = new Vec3[7];
        float[] bHalfW = new float[7];
        float[] bHalfH = new float[7];
        float[][] bCols = new float[7][];

        // 0: 原版海豚标志性前突扁方吻部（与水蓝躯干色相统一，杜绝灰白石块感）
        bStarts[0] = center.add(fwd.scale(0.66D * scale)).subtract(up.scale(0.10D * scale));
        bEnds[0] = center.add(fwd.scale(1.10D * scale)).subtract(up.scale(0.10D * scale));
        bHalfW[0] = 0.115F * scale;
        bHalfH[0] = 0.075F * scale;
        bCols[0] = snoutAqua;

        // 1: 修长矫健长方体主头胸躯干
        bStarts[1] = center.subtract(fwd.scale(0.46D * scale));
        bEnds[1] = center.add(fwd.scale(0.70D * scale));
        bHalfW[1] = 0.25F * scale;
        bHalfH[1] = 0.22F * scale;
        bCols[1] = bodyBlue;

        // 2: 随摆尾动态微摆的长方体尾柄
        float tailSway = Mth.sin(age * 0.55F) * 0.12F;
        Vec3 tailEnd = center.subtract(fwd.scale(1.26D * scale)).add(up.scale((tailSway - 0.07D) * scale));
        bStarts[2] = center.subtract(fwd.scale(0.42D * scale));
        bEnds[2] = tailEnd;
        bHalfW[2] = 0.16F * scale;
        bHalfH[2] = 0.14F * scale;
        bCols[2] = tailBlue;

        // 3: 宽扁水平长方形尾鳍板
        bStarts[3] = tailEnd.add(fwd.scale(0.08D * scale));
        bEnds[3] = tailEnd.subtract(fwd.scale(0.28D * scale)).add(up.scale(tailSway * 0.4D * scale));
        bHalfW[3] = 0.54F * scale;
        bHalfH[3] = 0.045F * scale;
        bCols[3] = finAqua;

        // 4: 背部后倾长方形背鳍
        bStarts[4] = center.add(fwd.scale(0.06D * scale)).add(up.scale(0.18D * scale));
        bEnds[4] = center.subtract(fwd.scale(0.28D * scale)).add(up.scale(0.62D * scale));
        bHalfW[4] = 0.045F * scale;
        bHalfH[4] = 0.15F * scale;
        bCols[4] = finDeep;

        // 5 & 6: 左右外展长方形胸鳍
        for (int sIdx = 0; sIdx < 2; sIdx++) {
            int side = (sIdx == 0) ? -1 : 1;
            int slot = 5 + sIdx;
            bStarts[slot] = center.add(fwd.scale(0.24D * scale)).add(right.scale(side * 0.20D * scale)).subtract(up.scale(0.09D * scale));
            bEnds[slot] = center.subtract(fwd.scale(0.14D * scale)).add(right.scale(side * 0.68D * scale)).subtract(up.scale(0.26D * scale));
            bHalfW[slot] = 0.13F * scale;
            bHalfH[slot] = 0.042F * scale;
            bCols[slot] = finDeep;
        }

        int[] order = new int[7];
        double[] depths = new double[7];
        for (int i = 0; i < 7; i++) {
            order[i] = i;
            depths[i] = bStarts[i].add(bEnds[i]).scale(0.5D).distanceToSqr(camPos);
        }
        for (int i = 1; i < 7; i++) {
            int key = order[i];
            double kd = depths[key];
            int j = i - 1;
            while (j >= 0 && depths[order[j]] < kd) {
                order[j + 1] = order[j];
                j--;
            }
            order[j + 1] = key;
        }
        for (int i = 0; i < 7; i++) {
            int k = order[i];
            drawOrientedRectBox(mat, vc, bStarts[k], bEnds[k], bHalfW[k], bHalfH[k],
                    0.0F, up, T_HYDRO_BODY, camPos, bCols[k], alpha * 0.96F);
        }
    }

    // 无相之水「翻涌巨浪」全彩立体前卷《我的世界》像素海浪（彻底淘汰灰色水泥浪顶与黑框小皇冠贴纸！）
    // 含：厚实立体后坡浪背 + 前壁内凹原版水流墙 + 向前翻卷下垂的二值纯白泡沫锯齿浪舌 + 贴地前冲泡沫脚 + 10 粒飞溅 3D 水珠小方块
    private static void drawRollingHydroWaveWall(Matrix4f mat, VertexConsumer vc, Vec3 center,
                                                 float yawDeg, float width, float height,
                                                 float age, Vec3 camPos, float alpha) {
        if (alpha <= 0.01F) {
            return;
        }
        float yawRad = (yawDeg + 90.0F) * Mth.DEG_TO_RAD;
        Vec3 fwd = new Vec3(Math.cos(yawRad), 0.0D, Math.sin(yawRad));
        Vec3 right = new Vec3(-fwd.z, 0.0D, fwd.x);
        Vec3 up = new Vec3(0.0D, 1.0D, 0.0D);
        int segs = 8;
        float halfW = width * 0.5F;

        // 全彩无缝海浪 3 格精确 UV 范围（1:1 正方形像素密度、非对称无缝平铺，彻底消除葫芦重复纹与水泥灰）
        float uFoam0 = 0.5015F, uFoam1 = 0.6235F;
        float uMid0 = 0.6265F, uMid1 = 0.7485F;
        float uDeep0 = 0.7515F, uDeep1 = 0.8735F;
        float vTop = 0.503F, vBot = 0.747F;
        float[] backShade = {0.86F, 0.90F, 0.96F};

        boolean camInFront = camPos.subtract(center).dot(fwd) >= -0.15D;

        for (int pass = 0; pass < 2; pass++) {
            boolean drawBack = camInFront ? (pass == 0) : (pass == 1);
            for (int i = 0; i < segs; i++) {
                float t0 = (float) i / segs * 2.0F - 1.0F;
                float t1 = (float) (i + 1) / segs * 2.0F - 1.0F;
                // 左右两翼柔和收低接地，中央澎湃隆起，前卷浪舌集中在高耸浪峰区（curlEnv = c^1.7）
                float c0 = Math.max(0.0F, Mth.cos(t0 * Mth.HALF_PI));
                float c1 = Math.max(0.0F, Mth.cos(t1 * Mth.HALF_PI));
                float env0 = 0.14F + 0.86F * (float) Math.pow(c0, 0.78D);
                float env1 = 0.14F + 0.86F * (float) Math.pow(c1, 0.78D);
                float curl0 = (float) Math.pow(c0, 1.55D);
                float curl1 = (float) Math.pow(c1, 1.55D);
                float bob0 = 0.06F * Mth.sin(age * 0.45F + i * 1.15F) * env0;
                float bob1 = 0.06F * Mth.sin(age * 0.45F + (i + 1) * 1.15F) * env1;
                float h0 = height * env0 + bob0;
                float h1 = height * env1 + bob1;

                float arch0 = (1.0F - t0 * t0) * 0.95F;
                float arch1 = (1.0F - t1 * t1) * 0.95F;
                Vec3 b0 = center.add(right.scale(t0 * halfW)).add(fwd.scale(arch0));
                Vec3 b1 = center.add(right.scale(t1 * halfW)).add(fwd.scale(arch1));

                Vec3 peak0 = b0.add(0.0D, h0 * 0.95D, 0.0D).add(fwd.scale(0.82D * env0));
                Vec3 peak1 = b1.add(0.0D, h1 * 0.95D, 0.0D).add(fwd.scale(0.82D * env1));

                if (drawBack) {
                    // 立体后坡浪背（两段式饱满斜坡，让海浪从侧面与背后看拥有真实厚重水体体积）
                    Vec3 tail0 = b0.subtract(fwd.scale(1.08D * env0)).add(0.0D, 0.02D, 0.0D);
                    Vec3 tail1 = b1.subtract(fwd.scale(1.08D * env1)).add(0.0D, 0.02D, 0.0D);
                    Vec3 bMid0 = b0.subtract(fwd.scale(0.14D * env0)).add(0.0D, h0 * 0.54D, 0.0D);
                    Vec3 bMid1 = b1.subtract(fwd.scale(0.14D * env1)).add(0.0D, h1 * 0.54D, 0.0D);

                    drawUvQuad(mat, vc, bMid0, bMid1, tail1, tail0, uDeep0, vTop, uDeep1, vBot, backShade, alpha * 0.94F);
                    drawUvQuad(mat, vc, peak0, peak1, bMid1, bMid0, uMid0, vTop, uMid1, vBot, backShade, alpha * 0.96F);
                } else {
                    // 前壁内凹水墙 + 贴地前冲白沫浪脚 + 中央高浪峰向前翻卷下垂的纯白像素泡沫锯齿浪舌
                    Vec3 foot0 = b0.add(fwd.scale(0.24D * env0)).add(0.0D, 0.02D, 0.0D);
                    Vec3 foot1 = b1.add(fwd.scale(0.24D * env1)).add(0.0D, 0.02D, 0.0D);
                    Vec3 foamFoot0 = b0.add(fwd.scale(0.24D * env0 + 0.52D * curl0)).add(0.0D, 0.035D, 0.0D);
                    Vec3 foamFoot1 = b1.add(fwd.scale(0.24D * env1 + 0.52D * curl1)).add(0.0D, 0.035D, 0.0D);
                    Vec3 belly0 = b0.add(fwd.scale(0.36D * env0)).add(0.0D, h0 * 0.44D, 0.0D);
                    Vec3 belly1 = b1.add(fwd.scale(0.36D * env1)).add(0.0D, h1 * 0.44D, 0.0D);
                    Vec3 curlLip0 = peak0.add(fwd.scale(0.58D * curl0)).add(0.0D, -0.02D * h0, 0.0D);
                    Vec3 curlLip1 = peak1.add(fwd.scale(0.58D * curl1)).add(0.0D, -0.02D * h1, 0.0D);
                    Vec3 curlTip0 = curlLip0.add(fwd.scale(0.24D * curl0)).add(0.0D, -0.28D * h0 * curl0, 0.0D);
                    Vec3 curlTip1 = curlLip1.add(fwd.scale(0.24D * curl1)).add(0.0D, -0.28D * h1 * curl1, 0.0D);

                    if (curl0 > 0.05F || curl1 > 0.05F) {
                        drawUvQuad(mat, vc, foamFoot0, foamFoot1, foot1, foot0, uFoam0, vTop, uFoam1, vBot, MC_SHADE_TOP, alpha * 0.92F);
                    }
                    drawUvQuad(mat, vc, belly0, belly1, foot1, foot0, uDeep0, vTop, uDeep1, vBot, MC_SHADE_TOP, alpha * 0.95F);
                    drawUvQuad(mat, vc, peak0, peak1, belly1, belly0, uMid0, vTop, uMid1, vBot, MC_SHADE_TOP, alpha * 0.97F);
                    if (curl0 > 0.04F || curl1 > 0.04F) {
                        drawUvQuad(mat, vc, curlLip0, curlLip1, peak1, peak0, uFoam0, 0.565F, uFoam1, vBot, MC_SHADE_TOP, alpha * 0.99F);
                        drawUvQuad(mat, vc, curlTip0, curlTip1, curlLip1, curlLip0, uFoam0, vTop, uFoam1, 0.645F, MC_SHADE_TOP, alpha);
                    }
                }
            }
        }

        // 沿翻卷浪冠前方飞溅跳动的 10 粒全彩 3D 像素小水珠与白沫小方块（零黑框、零灰斑，纯正原版水花粒子质感）
        for (int k = 0; k < 10; k++) {
            float t = ((k + 0.5F) / 10.0F) * 1.76F - 0.88F;
            float env = 0.25F + 0.75F * Mth.cos(t * Mth.HALF_PI);
            float arch = (1.0F - t * t) * 0.95F;
            float phase = age * 0.38F + k * 1.37F;
            float cyc = phase - Mth.floor(phase);
            double leapFwd = (1.55D + cyc * 0.85D) * env;
            double leapY = (height * (0.78D - cyc * cyc * 0.52D) + Math.sin(cyc * Math.PI) * 0.36D) * env;
            Vec3 dropPos = center.add(right.scale(t * halfW)).add(fwd.scale(arch + leapFwd)).add(0.0D, Math.max(0.14D, leapY), 0.0D);
            float sz = (0.078F + (k % 3) * 0.022F) * (1.05F - 0.35F * cyc);
            boolean isFoamDrop = (k % 2 == 0);
            float du0 = isFoamDrop ? 0.520F : 0.645F;
            float du1 = isFoamDrop ? 0.580F : 0.705F;
            float dv0 = isFoamDrop ? 0.545F : 0.540F;
            float dv1 = isFoamDrop ? 0.635F : 0.660F;
            drawFullColorUvCube(mat, vc, dropPos, sz, age * 0.32F + k, up, du0, dv0, du1, dv1, camPos, alpha * (1.0F - 0.35F * cyc));
        }
    }

    // 全彩无灰度染色的 6 面背面剔除 3D 小像素方块（用于海浪飞溅白沫珠与碧水珠）
    private static void drawFullColorUvCube(Matrix4f mat, VertexConsumer vc, Vec3 center, float half,
                                            float rollRad, Vec3 upRef,
                                            float u0, float v0, float u1, float v1,
                                            Vec3 camPos, float alpha) {
        if (alpha <= 0.01F || half <= 0.004F) {
            return;
        }
        Vec3 base = center.subtract(upRef.scale(half));
        Vec3 tip = center.add(upRef.scale(half));
        Vec3 ref = Math.abs(upRef.y) > 0.92D ? new Vec3(1.0D, 0.0D, 0.0D) : new Vec3(0.0D, 1.0D, 0.0D);
        Vec3 a0 = upRef.cross(ref).normalize();
        Vec3 b0 = a0.cross(upRef).normalize();
        double cr = Math.cos(rollRad);
        double sr = Math.sin(rollRad);
        Vec3 u = a0.scale(cr * half).add(b0.scale(sr * half));
        Vec3 v = b0.scale(cr * half).subtract(a0.scale(sr * half));

        Vec3 p00 = base.subtract(u).subtract(v);
        Vec3 p10 = base.add(u).subtract(v);
        Vec3 p11 = base.add(u).add(v);
        Vec3 p01 = base.subtract(u).add(v);
        Vec3 q00 = tip.subtract(u).subtract(v);
        Vec3 q10 = tip.add(u).subtract(v);
        Vec3 q11 = tip.add(u).add(v);
        Vec3 q01 = tip.subtract(u).add(v);

        Vec3[][] faces = {
                {q01, q11, p11, p01}, {q10, q00, p00, p10},
                {q11, q10, p10, p11}, {q00, q01, p01, p00},
                {q00, q10, q11, q01}, {p01, p11, p10, p00}
        };
        float[][] shades = {MC_SHADE_TOP, MC_SHADE_EW, MC_SHADE_NS, MC_SHADE_NS, MC_SHADE_TOP, MC_SHADE_EW};
        for (int f = 0; f < 6; f++) {
            Vec3 f0 = faces[f][0], f1 = faces[f][1], f2 = faces[f][2], f3 = faces[f][3];
            Vec3 outNormal = computeOutwardTriNormal(f0, f1, f2, f0.add(f2).scale(0.5D).subtract(center));
            if (isPerspectiveFrontFace(f0, f1, f2, outNormal, camPos)) {
                drawUvQuad(mat, vc, f0, f1, f2, f3, u0, v0, u1, v1, shades[f], alpha);
            }
        }
    }

    // 全彩无染色 6 面定向长方体藤节/木枝原语（tip 对齐 v0，base 对齐 v1，带精确透视背面剔除与原版方块三阶方向明暗）
    private static void drawFullColorOrientedBox(Matrix4f mat, VertexConsumer vc, Vec3 base, Vec3 tip,
                                                 float halfW, float rollRad,
                                                 float u0, float v0, float u1, float v1,
                                                 Vec3 camPos, float alpha) {
        if (alpha <= 0.01F || halfW <= 0.004F) {
            return;
        }
        Vec3 axis = tip.subtract(base);
        double lenSqr = axis.lengthSqr();
        if (lenSqr < 1.0E-6D) {
            return;
        }
        Vec3 dir = axis.scale(1.0D / Math.sqrt(lenSqr));
        Vec3 ref = Math.abs(dir.y) > 0.92D ? new Vec3(1.0D, 0.0D, 0.0D) : new Vec3(0.0D, 1.0D, 0.0D);
        Vec3 a0 = dir.cross(ref).normalize();
        Vec3 b0 = a0.cross(dir).normalize();
        double cr = Math.cos(rollRad);
        double sr = Math.sin(rollRad);
        Vec3 u = a0.scale(cr * halfW).add(b0.scale(sr * halfW));
        Vec3 v = b0.scale(cr * halfW).subtract(a0.scale(sr * halfW));

        Vec3 b00 = base.subtract(u).subtract(v);
        Vec3 b10 = base.add(u).subtract(v);
        Vec3 b11 = base.add(u).add(v);
        Vec3 b01 = base.subtract(u).add(v);
        Vec3 t00 = tip.subtract(u).subtract(v);
        Vec3 t10 = tip.add(u).subtract(v);
        Vec3 t11 = tip.add(u).add(v);
        Vec3 t01 = tip.subtract(u).add(v);

        Vec3 center = base.add(tip).scale(0.5D);
        Vec3[][] faces = {
                {t01, t11, b11, b01}, {t10, t00, b00, b10},
                {t11, t10, b10, b11}, {t00, t01, b01, b00},
                {t00, t10, t11, t01}, {b01, b11, b10, b00}
        };
        float[][] shades = {MC_SHADE_TOP, MC_SHADE_EW, MC_SHADE_NS, MC_SHADE_NS, MC_SHADE_TOP, MC_SHADE_EW};
        for (int f = 0; f < 6; f++) {
            Vec3 f0 = faces[f][0], f1 = faces[f][1], f2 = faces[f][2], f3 = faces[f][3];
            Vec3 outNormal = computeOutwardTriNormal(f0, f1, f2, f0.add(f2).scale(0.5D).subtract(center));
            if (isPerspectiveFrontFace(f0, f1, f2, outNormal, camPos)) {
                drawUvQuad(mat, vc, f0, f1, f2, f3, u0, v0, u1, v1, shades[f], alpha);
            }
        }
    }

    // 全彩对角斜立 3D 三棱金字塔棘刺晶牙原语：体对角锐利尖点精确落在 tipPos（对齐左上荧光刺芒 u0,v0），根部落在 rootPos（零平头、零 2D 纸片！）
    private static void drawFullColorPyramidPoint(Matrix4f mat, VertexConsumer vc, Vec3 rootPos, Vec3 tipPos,
                                                  float halfRadius, float rollRad,
                                                  float u0, float v0, float u1, float v1,
                                                  Vec3 camPos, float alpha) {
        if (alpha <= 0.01F || halfRadius <= 0.004F) {
            return;
        }
        Vec3 axis = tipPos.subtract(rootPos);
        double len = axis.length();
        if (len < 1.0E-5D) {
            return;
        }
        Vec3 dir = axis.scale(1.0D / len);
        Vec3 ref = Math.abs(dir.y) > 0.92D ? new Vec3(1.0D, 0.0D, 0.0D) : new Vec3(0.0D, 1.0D, 0.0D);
        Vec3 a0 = dir.cross(ref).normalize();
        Vec3 b0 = dir.cross(a0).normalize();
        double cr = Math.cos(rollRad);
        double sr = Math.sin(rollRad);
        Vec3 e1 = a0.scale(cr).add(b0.scale(sr));
        Vec3 e2 = b0.scale(cr).subtract(a0.scale(sr));

        Vec3 mid = rootPos.add(tipPos).scale(0.5D);
        double c45 = 0.70710678D;
        double ct = 0.81649658D;
        double st = 0.57735027D;
        double radScale = halfRadius * 0.70710678D;
        double axScale = (len * 0.5D) / 1.7320508D;

        Vec3[] v = new Vec3[8];
        int idx = 0;
        for (int sx : new int[]{-1, 1}) {
            for (int sy : new int[]{-1, 1}) {
                for (int sz : new int[]{-1, 1}) {
                    double y1 = (sy - sz) * c45;
                    double z1 = (sy + sz) * c45;
                    double x2 = sx * ct - y1 * st;
                    double y2 = sx * st + y1 * ct;
                    v[idx++] = mid.add(e1.scale(x2 * radScale))
                            .add(e2.scale(z1 * radScale))
                            .add(dir.scale(y2 * axScale));
                }
            }
        }
        // 前 3 面汇聚于尖顶 v[7]（p0 对齐左上荧光亮尖 u0,v0），后 3 面汇聚于根部 v[0]（p2 对齐右下深苔根 u1,v1，严格环形凸四边形防交叉）
        int[][] faces = {
                {7, 5, 4, 6}, {7, 6, 2, 3}, {7, 3, 1, 5},
                {5, 4, 0, 1}, {6, 2, 0, 4}, {3, 1, 0, 2}
        };
        float[][] shades = {
                MC_SHADE_TOP, MC_SHADE_NS, {0.95F, 0.97F, 0.94F},
                MC_SHADE_NS, MC_SHADE_EW, {0.84F, 0.87F, 0.84F}
        };
        for (int f = 0; f < 6; f++) {
            Vec3 p0 = v[faces[f][0]], p1 = v[faces[f][1]], p2 = v[faces[f][2]], p3 = v[faces[f][3]];
            Vec3 outNormal = computeOutwardTriNormal(p0, p1, p2, p0.add(p2).scale(0.5D).subtract(mid));
            if (isPerspectiveFrontFace(p0, p1, p2, outNormal, camPos)) {
                drawUvQuad(mat, vc, p0, p1, p2, p3, u0, v0, u1, v1, shades[f], alpha);
            }
        }
    }

    // 无相之草「荆棘囚环」专属：纯 3D 双层麻花交织古藤横梁 + 18 株三段向内弓曲 3D 刺藤柱 + 3D 荧光三棱棘刺晶牙（按相机距离由远及近排序）
    private static void drawDendroThornRing3D(Matrix4f mat, VertexConsumer vc, DendroHypostasisEntity dendro,
                                              Vec3 base, float r, float tAge, Vec3 camPos) {
        final int n = 18;
        final float uBark0 = 0.8765F, uBark1 = 0.9985F, vBark0 = 0.503F, vBark1 = 0.747F;
        final float uThorn0 = 0.5015F, uThorn1 = 0.6235F, vThorn0 = 0.753F, vThorn1 = 0.997F;

        boolean[] alive = new boolean[n];
        for (int k = 0; k < n; k++) {
            double ang = (Math.PI * 2.0D * k) / n;
            alive[k] = !dendro.isAngleInBurnedGap(ang);
        }

        // 收集两类 3D 单元（0..n-1 为主刺藤桩，n..2n-1 为相邻两桩间的双层交织横藤段），统一按距相机远近排序！
        int[] items = new int[n * 2];
        double[] depths = new double[n * 2];
        int count = 0;
        for (int k = 0; k < n; k++) {
            if (alive[k]) {
                double ang = (Math.PI * 2.0D * k) / n;
                Vec3 c = base.add(Math.cos(ang) * r, 1.0D, Math.sin(ang) * r);
                items[count] = k;
                depths[count] = c.distanceToSqr(camPos);
                count++;
            }
            int next = (k + 1) % n;
            if (alive[k] && alive[next]) {
                double midAng = (Math.PI * 2.0D * (k + 0.5D)) / n;
                Vec3 mc = base.add(Math.cos(midAng) * r, 0.95D, Math.sin(midAng) * r);
                items[count] = n + k;
                depths[count] = mc.distanceToSqr(camPos);
                count++;
            }
        }
        for (int i = 1; i < count; i++) {
            int key = items[i];
            double kd = depths[i];
            int j = i - 1;
            while (j >= 0 && depths[j] < kd) {
                items[j + 1] = items[j];
                depths[j + 1] = depths[j];
                j--;
            }
            items[j + 1] = key;
            depths[j + 1] = kd;
        }

        float breathe = Mth.sin(tAge * 0.18F) * 0.10F;
        for (int idx = 0; idx < count; idx++) {
            int id = items[idx];
            if (id >= n) {
                // 相邻两株之间的上下双层波浪麻花交织 3D 横藤梁 + 横藤外挑 3D 荧光棘刺牙
                int k0 = id - n;
                int k1 = (k0 + 1) % n;
                double a0 = (Math.PI * 2.0D * k0) / n;
                double a1 = (Math.PI * 2.0D * k1) / n;
                boolean odd = (k0 & 1) == 1;

                double rLow0 = r + (odd ? 0.13D : -0.11D);
                double rLow1 = r + (odd ? -0.11D : 0.13D);
                double yLow0 = odd ? 0.52D : 0.84D;
                double yLow1 = odd ? 0.84D : 0.52D;
                Vec3 lowA = base.add(Math.cos(a0) * rLow0, yLow0, Math.sin(a0) * rLow0);
                Vec3 lowB = base.add(Math.cos(a1) * rLow1, yLow1, Math.sin(a1) * rLow1);
                drawFullColorOrientedBox(mat, vc, lowA, lowB, 0.125F, 0.35F, uBark0, vBark0, uBark1, vBark1, camPos, 0.98F);

                double rHigh0 = r + (odd ? -0.14D : 0.10D);
                double rHigh1 = r + (odd ? 0.10D : -0.14D);
                double yHigh0 = odd ? 1.46D : 1.12D;
                double yHigh1 = odd ? 1.12D : 1.46D;
                Vec3 highA = base.add(Math.cos(a0) * rHigh0, yHigh0, Math.sin(a0) * rHigh0);
                Vec3 highB = base.add(Math.cos(a1) * rHigh1, yHigh1, Math.sin(a1) * rHigh1);
                drawFullColorOrientedBox(mat, vc, highA, highB, 0.110F, 0.75F, uBark0, vBark0, uBark1, vBark1, camPos, 0.98F);

                // 横藤中段向外斜刺出 1 枚 3D 荧光荆棘尖牙
                double midA = (Math.PI * 2.0D * (k0 + 0.5D)) / n;
                Vec3 railMid = (odd ? highA.add(highB) : lowA.add(lowB)).scale(0.5D);
                Vec3 outTip = railMid.add(Math.cos(midA) * 0.44D, odd ? 0.22D : -0.14D, Math.sin(midA) * 0.44D);
                drawFullColorPyramidPoint(mat, vc, railMid.subtract(new Vec3(Math.cos(midA) * 0.10D, 0.0D, Math.sin(midA) * 0.10D)),
                        outTip, 0.13F, (float) midA, uThorn0, vThorn0, uThorn1, vThorn1, camPos, 0.98F);
            } else {
                // 单株三段向内弯曲拱卫的 3D 古藤刺柱 + 顶端 3D 荧光尖冠 + 3 枚脊背/内侧 3D 棘刺牙
                int k = id;
                double ang = (Math.PI * 2.0D * k) / n;
                double ox = Math.cos(ang);
                double oz = Math.sin(ang);
                double tx = -oz;
                double tz = ox;
                float tall = (k % 2 == 0) ? 2.34F : 1.98F;
                float lean = ((k % 3) - 1) * 0.14F;

                Vec3 p0 = base.add(ox * (r + 0.16D), -0.06D, oz * (r + 0.16D));
                Vec3 p1 = base.add(ox * (r + 0.02D) + tx * lean * 0.5D, 0.78D, oz * (r + 0.02D) + tz * lean * 0.5D);
                Vec3 p2 = base.add(ox * (r - 0.22D - breathe * 0.4D) + tx * lean, 1.54D, oz * (r - 0.22D - breathe * 0.4D) + tz * lean);
                Vec3 p3 = base.add(ox * (r - 0.56D - breathe) + tx * lean * 0.7D, tall, oz * (r - 0.56D - breathe) + tz * lean * 0.7D);
                Vec3 crownTip = p3.add(-ox * 0.34D, 0.46D, -oz * 0.34D);

                drawFullColorOrientedBox(mat, vc, p0, p1.add(0.0D, 0.06D, 0.0D), 0.21F, (float) ang, uBark0, vBark0, uBark1, vBark1, camPos, 0.99F);
                drawFullColorOrientedBox(mat, vc, p1, p2.add(0.0D, 0.05D, 0.0D), 0.165F, (float) ang + 0.4F, uBark0, vBark0, uBark1, vBark1, camPos, 0.99F);
                drawFullColorOrientedBox(mat, vc, p2, p3, 0.125F, (float) ang + 0.8F, uBark0, vBark0, uBark1, vBark1, camPos, 0.99F);

                // 柱顶对角斜立 3D 荧光荆棘尖刺冠
                drawFullColorPyramidPoint(mat, vc, p2.lerp(p3, 0.68D), crownTip, 0.19F, (float) ang + 0.3F,
                        uThorn0, vThorn0, uThorn1, vThorn1, camPos, 1.0F);

                // 外脊上下 2 枚斜挑 3D 荧光荆棘刺牙 + 内腹 1 枚倒钩 3D 刺牙
                drawFullColorPyramidPoint(mat, vc, p1.subtract(ox * 0.08D, 0.08D, oz * 0.08D),
                        p1.add(ox * 0.48D, 0.26D, oz * 0.48D), 0.15F, (float) ang, uThorn0, vThorn0, uThorn1, vThorn1, camPos, 0.99F);
                drawFullColorPyramidPoint(mat, vc, p2.subtract(ox * 0.06D, 0.06D, oz * 0.06D),
                        p2.add(ox * 0.42D, 0.28D, oz * 0.42D), 0.135F, (float) ang + 0.5F, uThorn0, vThorn0, uThorn1, vThorn1, camPos, 0.99F);
                drawFullColorPyramidPoint(mat, vc, p1.lerp(p2, 0.55D).add(ox * 0.06D, 0.0D, oz * 0.06D),
                        p1.lerp(p2, 0.55D).add(-ox * 0.44D, 0.18D, -oz * 0.44D), 0.13F, (float) ang + 1.0F, uThorn0, vThorn0, uThorn1, vThorn1, camPos, 0.99F);
            }
        }

        // 在被火烧开的逃生缺口两侧立起焦断矮藤桩 + 无黑框原版篝火像素火舌 + 飘升 3D 火星小方块
        float gap = dendro.getBurnedGapAngle();
        if (gap > -100.0F) {
            float flick = 0.92F + 0.18F * Mth.sin(tAge * 0.7F);
            for (double edgeAng : new double[]{gap - 0.56D, gap + 0.56D}) {
                Vec3 ep = base.add(Math.cos(edgeAng) * r, -0.04D, Math.sin(edgeAng) * r);
                drawFullColorOrientedBox(mat, vc, ep, ep.add(0.0D, 0.55D, 0.0D), 0.20F, (float) edgeAng,
                        uBark0, vBark0, uBark1, vBark1, camPos, 0.96F);
                drawCrossedVerticalPixelSprite(mat, vc, ep.add(0.0D, 0.32D, 0.0D), ep.add(0.0D, 1.52D * flick, 0.0D),
                        0.56F, (float) edgeAng + tAge * 0.05F, 0.75F, 0.00F, 0.875F, 0.25F, 0.96F);
                for (int sp = 0; sp < 2; sp++) {
                    double cyc = ((tAge * 0.07D + sp * 0.5D) % 0.75D);
                    Vec3 sparkPos = ep.add(Math.sin(tAge * 0.35D + sp * 2.1D) * 0.20D, 1.15D + cyc, Math.cos(tAge * 0.35D + sp * 2.1D) * 0.20D);
                    draw3DCubePrism(mat, vc, sparkPos, 0.085F, tAge * 0.35F + sp, tAge * 0.45F, camPos,
                            HypostasisElement.PYRO.midRgb, HypostasisElement.PYRO.coreRgb, 0.94F);
                }
            }
        }
    }

    // 无相之草「荆棘地刺」纯正 MC 像素风重构：
    // 1) 底座：深褐古木树墩（带发光翠绿草脉）+ 四向阶梯体素树根块（按相机远近排序，像素 1:1 零拉伸）；
    // 2) 一段破土：16x32 阶梯二值像素翡翠缠藤主尖塔 + 3 枚斜立伴生小荆棘；
    // 3) 二段爆刺（第 34 刻）：6 枚 32x16 锐利像素荆棘刃以 38°~50° 斜向上绽放成刺冠 + 4 枚内层晶芽 + 6 粒翻飞荧光孢子小方块。
    private static void drawDendroVineSpike3D(Matrix4f mat, VertexConsumer vc, Vec3 groundPos,
                                              float scale, float yawRad, float age, Vec3 camPos) {
        // 128x64 图集专属草元素像素槽位 UV
        final float uBarkSap0 = 0.6265F, uBarkSap1 = 0.7485F, vBarkSap0 = 0.753F, vBarkSap1 = 0.997F;
        final float uBarkRoot0 = 0.8765F, uBarkRoot1 = 0.9985F, vBarkRoot0 = 0.753F, vBarkRoot1 = 0.997F;
        final float uSpore0 = 0.7515F, uSpore1 = 0.8735F, vSpore0 = 0.753F, vSpore1 = 0.997F;
        final float uMain0 = 0.500F, uMain1 = 0.625F, vMain0 = 0.000F, vMain1 = 0.500F;
        final float uBud0 = 0.625F, uBud1 = 0.750F, vBud0 = 0.000F, vBud1 = 0.250F;
        final float uBlade0 = 0.750F, uBlade1 = 1.000F, vBlade0 = 0.250F, vBlade1 = 0.500F;

        if (age < HypostasisFxEntity.VINE_SPIKE_WARN_TICKS) {
            // 预警阶段：破土蓄势的体素深木草脉树桩 + 破壳探头的 16x16 翡翠尖芽
            float pre = Mth.clamp(age / HypostasisFxEntity.VINE_SPIKE_WARN_TICKS, 0.0F, 1.0F);
            float ease = pre * pre;
            Vec3 rootBase = groundPos.add(0.0D, -0.05D, 0.0D);
            drawFullColorOrientedBox(mat, vc, rootBase, groundPos.add(0.0D, (0.16F + 0.24F * ease) * scale, 0.0D),
                    0.34F * scale, yawRad, uBarkSap0, vBarkSap0, uBarkSap1, vBarkSap1, camPos, 0.78F + 0.22F * pre);
            drawCrossedVerticalPixelSprite(mat, vc, groundPos.add(0.0D, 0.08D * scale, 0.0D),
                    groundPos.add(0.0D, (0.34F + 0.68F * ease) * scale, 0.0D),
                    0.34F * scale, yawRad + 0.4F, uBud0, vBud0, uBud1, vBud1, 0.68F + 0.32F * pre);
            return;
        }

        float postFirst = age - HypostasisFxEntity.VINE_SPIKE_WARN_TICKS;
        // 破土弹性过冲曲线（2.8 刻冲顶至 1.08x，随后回稳至 1.00x）
        float popScale;
        if (postFirst < 2.8F) {
            float t = postFirst / 2.8F;
            popScale = (1.0F - (1.0F - t) * (1.0F - t)) * 1.08F;
        } else if (postFirst < 5.5F) {
            popScale = Mth.lerp((postFirst - 2.8F) / 2.7F, 1.08F, 1.00F);
        } else {
            popScale = 1.00F;
        }
        float fade = age > 41.0F ? (1.0F - Mth.clamp((age - 41.0F) / 7.0F, 0.0F, 1.0F)) : 1.0F;
        if (fade <= 0.01F) {
            return;
        }

        // 1) 体素古木底座（1 块中心发光草脉木墩 + 4 组阶梯外扩树根块），按距相机由远及近绘制避免半透明穿插
        final int stumpParts = 9;
        Vec3[] bStarts = new Vec3[stumpParts];
        Vec3[] bEnds = new Vec3[stumpParts];
        float[] bHalfs = new float[stumpParts];
        float[] bRolls = new float[stumpParts];
        boolean[] bSap = new boolean[stumpParts];
        double[] bDists = new double[stumpParts];
        int[] bOrder = new int[stumpParts];

        bStarts[0] = groundPos.add(0.0D, -0.05D, 0.0D);
        bEnds[0] = groundPos.add(0.0D, 0.62D * popScale * scale, 0.0D);
        bHalfs[0] = 0.38F * scale;
        bRolls[0] = yawRad;
        bSap[0] = true;

        for (int rIdx = 0; rIdx < 4; rIdx++) {
            double ra = yawRad + rIdx * Mth.HALF_PI;
            double ox = Math.cos(ra);
            double oz = Math.sin(ra);
            // 中阶主树根块
            int mId = 1 + rIdx * 2;
            bStarts[mId] = groundPos.add(ox * 0.42D * scale, -0.05D, oz * 0.42D * scale);
            bEnds[mId] = groundPos.add(ox * 0.42D * scale, (0.34D + (rIdx % 2) * 0.08D) * popScale * scale, oz * 0.42D * scale);
            bHalfs[mId] = 0.21F * scale;
            bRolls[mId] = (float) ra;
            bSap[mId] = (rIdx % 2 == 0);
            // 外阶贴地小根爪
            int tId = 2 + rIdx * 2;
            bStarts[tId] = groundPos.add(ox * 0.68D * scale, -0.05D, oz * 0.68D * scale);
            bEnds[tId] = groundPos.add(ox * 0.68D * scale, 0.17D * popScale * scale, oz * 0.68D * scale);
            bHalfs[tId] = 0.14F * scale;
            bRolls[tId] = (float) ra;
            bSap[tId] = false;
        }

        for (int i = 0; i < stumpParts; i++) {
            bOrder[i] = i;
            bDists[i] = bStarts[i].lerp(bEnds[i], 0.5D).distanceToSqr(camPos);
        }
        for (int i = 1; i < stumpParts; i++) {
            int key = bOrder[i];
            double kd = bDists[key];
            int j = i - 1;
            while (j >= 0 && bDists[bOrder[j]] < kd) {
                bOrder[j + 1] = bOrder[j];
                j--;
            }
            bOrder[j + 1] = key;
        }
        for (int i = 0; i < stumpParts; i++) {
            int k = bOrder[i];
            if (bSap[k]) {
                drawFullColorOrientedBox(mat, vc, bStarts[k], bEnds[k], bHalfs[k], bRolls[k],
                        uBarkSap0, vBarkSap0, uBarkSap1, vBarkSap1, camPos, fade);
            } else {
                drawFullColorOrientedBox(mat, vc, bStarts[k], bEnds[k], bHalfs[k], bRolls[k],
                        uBarkRoot0, vBarkRoot0, uBarkRoot1, vBarkRoot1, camPos, fade);
            }
        }

        // 2) 中央 16x32 二值像素翡翠缠藤主尖塔（精确 2:1 高宽比，还原滴水石锥式阶梯像素质感）
        Vec3 spireBase = groundPos.add(0.0D, 0.42D * popScale * scale, 0.0D);
        Vec3 spireTip = groundPos.add(0.0D, 2.92D * popScale * scale, 0.0D);
        drawCrossedVerticalPixelSprite(mat, vc, spireBase, spireTip, 0.62F * scale, yawRad + 0.35F,
                uMain0, vMain0, uMain1, vMain1, fade);

        // 3) 一段伴生 3 枚斜立小荆棘尖刺（外倾约 28° 簇拥主塔，自然贴合参考造型）
        for (int sIdx = 0; sIdx < 3; sIdx++) {
            double sa = yawRad + sIdx * 2.0944D + 0.45D;
            Vec3 sRoot = groundPos.add(Math.cos(sa) * 0.24D * scale, 0.40D * popScale * scale, Math.sin(sa) * 0.24D * scale);
            Vec3 sTip = sRoot.add(Math.cos(sa) * 0.62D * popScale * scale, 1.18D * popScale * scale, Math.sin(sa) * 0.62D * popScale * scale);
            drawCrossedDirectedPixelSprite(mat, vc, sRoot, sTip, 0.32F * scale, (float) sa,
                    uBlade0, vBlade0, uBlade1, vBlade1, fade);
        }

        // 4) 第 34 刻次级爆刺盛放：6 枚 32x16 锐利像素荆棘利刃以 38°~50° 斜向上怒放成荆棘冠 + 内层晶芽 + 飘飞荧光孢子小方块！
        if (age >= HypostasisFxEntity.VINE_SPIKE_SECOND_TICKS) {
            float postSec = age - HypostasisFxEntity.VINE_SPIKE_SECOND_TICKS;
            float secPop;
            if (postSec < 2.6F) {
                float t = postSec / 2.6F;
                secPop = (1.0F - (1.0F - t) * (1.0F - t)) * 1.10F;
            } else if (postSec < 5.0F) {
                secPop = Mth.lerp((postSec - 2.6F) / 2.4F, 1.10F, 1.00F);
            } else {
                secPop = 1.00F;
            }

            // 外圈 6 枚高低错落、斜向上 38°~50° 刺出的锋利像素荆棘刃
            for (int k = 0; k < 6; k++) {
                double a = yawRad + k * 1.0472D + 0.52D;
                boolean tallBlade = (k % 2 == 0);
                double reachH = (tallBlade ? 1.56D : 1.82D) * secPop * scale;
                double reachY = (tallBlade ? 1.88D : 1.42D) * secPop * scale;
                Vec3 bRoot = groundPos.add(Math.cos(a) * 0.18D * scale, 0.44D * scale, Math.sin(a) * 0.18D * scale);
                Vec3 bTip = bRoot.add(Math.cos(a) * reachH, reachY, Math.sin(a) * reachH);
                drawCrossedDirectedPixelSprite(mat, vc, bRoot, bTip, (tallBlade ? 0.46F : 0.42F) * scale,
                        (float) a + 0.35F, uBlade0, vBlade0, uBlade1, vBlade1, fade);
            }

            // 内圈 4 枚环绕树墩斜立的 16x16 翡翠晶芽，增强冠部层次感
            for (int c = 0; c < 4; c++) {
                double ca = yawRad + c * Mth.HALF_PI + 0.7854D;
                Vec3 cRoot = groundPos.add(Math.cos(ca) * 0.22D * scale, 0.48D * scale, Math.sin(ca) * 0.22D * scale);
                Vec3 cTip = cRoot.add(Math.cos(ca) * 0.38D * secPop * scale, 0.88D * secPop * scale, Math.sin(ca) * 0.38D * secPop * scale);
                drawCrossedVerticalPixelSprite(mat, vc, cRoot, cTip, 0.32F * scale, (float) ca,
                        uBud0, vBud0, uBud1, vBud1, fade);
            }

            // 6 粒随爆刺飞溅并缓缓上升的发光翠绿 3D 像素孢子小方块
            float burstP = Mth.clamp(postSec / 13.0F, 0.0F, 1.0F);
            float cubeAlpha = fade * (1.0F - burstP * 0.72F);
            Vec3 upAxis = new Vec3(0.0D, 1.0D, 0.0D);
            for (int p = 0; p < 6; p++) {
                double pa = yawRad + p * 1.0472D + 0.22D + burstP * 0.35D;
                double pr = (0.65D + burstP * 1.25D + (p % 2) * 0.24D) * scale;
                double py = (0.85D + (p % 3) * 0.48D + burstP * 1.15D) * scale;
                Vec3 cPos = groundPos.add(Math.cos(pa) * pr, py, Math.sin(pa) * pr);
                float cHalf = (0.085F + (p % 2) * 0.024F) * scale * (1.0F - burstP * 0.35F);
                drawFullColorUvCube(mat, vc, cPos, cHalf, age * 0.28F + p, upAxis,
                        uSpore0, vSpore0, uSpore1, vSpore1, camPos, cubeAlpha);
            }
        }
    }

    private HypostasisWorldVfxRenderer() {
    }
}
