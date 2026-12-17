package org.hp.genshinhypostases.client;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.constant.DataTickets;
import com.geckolib.constant.dataticket.DataTicket;
import com.geckolib.model.GeoModel;
import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.base.GeoRenderState;
import com.geckolib.renderer.base.GeoRenderer;
import com.geckolib.renderer.base.RenderPassInfo;
import com.geckolib.renderer.layer.GeoRenderLayer;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Util;
import net.minecraft.world.entity.Entity;
import org.hp.genshinhypostases.GenshinHypostases;
import org.hp.genshinhypostases.entity.AbstractHypostasisEntity;
import org.hp.genshinhypostases.entity.boss.PyroHypostasisEntity;
import org.hp.genshinhypostases.entity.sub.BasaltPillarEntity;
import org.hp.genshinhypostases.entity.sub.CryoFrostFruitEntity;
import org.hp.genshinhypostases.entity.sub.DendroPithEntity;
import org.hp.genshinhypostases.entity.sub.DendroVineSpikeEntity;
import org.hp.genshinhypostases.entity.sub.ElectroPrisonPillarEntity;
import org.hp.genshinhypostases.entity.sub.ElementalConstructEntity;
import org.hp.genshinhypostases.entity.sub.HydroDropletEntity;
import org.hp.genshinhypostases.entity.sub.RevivalPrismEntity;
import org.hp.hpslib.render.vfx.HpsVfxRenderTypes;
import org.jetbrains.annotations.Nullable;

// 七大无相与全部机制子实体的 GeckoLib 5.5.2 模型与自发光半透明渲染器集合：
// 支持带背面剔除的半透明外壳/水体渲染、无挖空 _glowmask 自发光叠加层，以及双环元素晶球/双生水滴/三态愈疗草芯的运行时动态贴图切换。
public final class HypostasisGeoRenderers {

    private static final DataTicket<Identifier> DYNAMIC_TEX_TICKET =
            DataTicket.create("genshin_hypostases_dynamic_tex", Identifier.class);
    private static final DataTicket<Float> SPIKE_YAW_TICKET =
            DataTicket.create("genshin_hypostases_spike_yaw", Float.class);
    private static final DataTicket<Float> SPIKE_SCALE_TICKET =
            DataTicket.create("genshin_hypostases_spike_scale", Float.class);

    // 26.1.2 主渲染目标带背面剔除的半透明实体渲染类型，严格对齐 1.21.1 RenderType.entityTranslucentCull 视觉效果
    private static final Function<Identifier, RenderType> ENTITY_TRANSLUCENT_CULL = Util.memoize(texture ->
            RenderType.create(
                    "genshin_hypostases_entity_translucent_cull",
                    RenderSetup.builder(RenderPipelines.ENTITY_TRANSLUCENT_CULL)
                            .withTexture("Sampler0", texture)
                            .useLightmap()
                            .useOverlay()
                            .affectsCrumbling()
                            .sortOnUpload()
                            .setOutline(RenderSetup.OutlineProperty.AFFECTS_OUTLINE)
                            .createRenderSetup()));

    private static Identifier rl(String path) {
        return Identifier.fromNamespaceAndPath(GenshinHypostases.MOD_ID, path);
    }

    // 通用动态模型：使用 GeckoLib 5 规范短资源 ID，并通过 RenderState DataTicket 传递运行时动态贴图
    private static final class DynamicGeoModel<T extends Entity & GeoEntity> extends GeoModel<T> {
        private final Identifier geoLoc;
        private final Identifier animLoc;
        private final Identifier defaultTex;
        private final Function<T, Identifier> texResolver;

        DynamicGeoModel(String geoName, String animName, Identifier defaultTex, Function<T, Identifier> texResolver) {
            this.geoLoc = rl(geoName);
            this.animLoc = rl(animName);
            this.defaultTex = defaultTex;
            this.texResolver = texResolver;
        }

        @Override
        public Identifier getModelResource(GeoRenderState renderState) {
            return this.geoLoc;
        }

        @Override
        public Identifier getTextureResource(GeoRenderState renderState) {
            return renderState.getOrDefaultGeckolibData(DYNAMIC_TEX_TICKET, this.defaultTex);
        }

        @Override
        public Identifier getAnimationResource(T animatable) {
            return this.animLoc;
        }

        @Override
        public void addAdditionalStateData(T animatable, @Nullable Object relatedObject, GeoRenderState renderState) {
            renderState.addGeckolibData(DYNAMIC_TEX_TICKET, this.texResolver.apply(animatable));
        }
    }

    // 无挖空自发光叠加层：直接以 entityTranslucentEmissive 全亮叠加 *_glowmask.png，
    // 彻底避免 GeckoLib 默认 AutoGlowingGeoLayer 对底图执行像素挖空导致半透明符文/金边出现透天窟窿与发灰的问题。
    private static final class HypostasisEmissiveLayer<T extends Entity & GeoEntity, R extends EntityRenderState>
            extends GeoRenderLayer<T, Void, R> {
        private static final Map<Identifier, Identifier> GLOW_TEX_CACHE = new ConcurrentHashMap<>();

        HypostasisEmissiveLayer(GeoRenderer<T, Void, R> renderer) {
            super(renderer);
        }

        private static Identifier resolveGlowTexture(Identifier baseTex) {
            return GLOW_TEX_CACHE.computeIfAbsent(baseTex, loc -> {
                String path = loc.getPath();
                String glowPath = path.endsWith(".png")
                        ? path.substring(0, path.length() - 4) + "_glowmask.png"
                        : path + "_glowmask";
                return Identifier.fromNamespaceAndPath(loc.getNamespace(), glowPath);
            });
        }

        @Override
        public void submitRenderTask(RenderPassInfo<R> renderPassInfo, SubmitNodeCollector renderTasks) {
            if (!renderPassInfo.willRender() || renderPassInfo.renderState().isInvisible) {
                return;
            }
            Identifier glowTex = resolveGlowTexture(getTextureResource(renderPassInfo.renderState()));
            RenderType glowRt = HpsVfxRenderTypes.translucentEmissive(glowTex, false);
            int prevLight = renderPassInfo.packedLight();
            renderPassInfo.renderState().addGeckolibData(DataTickets.PACKED_LIGHT, LightCoordsUtil.FULL_BRIGHT);
            this.renderer.submitRenderTasks(renderPassInfo, renderTasks.order(1), glowRt);
            renderPassInfo.renderState().addGeckolibData(DataTickets.PACKED_LIGHT, prevLight);
        }
    }

    // 七大无相 Boss 通用渲染器（禁用死亡侧翻 90 度、扩大全屏技能视锥剔除包围盒、启用背面剔除与无挖空自发光叠加层）
    public static final class BossRenderer<T extends AbstractHypostasisEntity>
            extends GeoEntityRenderer<T, LivingEntityRenderState> {
        public BossRenderer(EntityRendererProvider.Context ctx, String modelId) {
            this(ctx, modelId, rl("textures/entity/" + modelId + ".png"),
                    e -> rl("textures/entity/" + modelId + ".png"));
        }

        public BossRenderer(EntityRendererProvider.Context ctx, String modelId,
                            Identifier defaultTex, Function<T, Identifier> texResolver) {
            super(ctx, new DynamicGeoModel<>(modelId, modelId, defaultTex, texResolver));
            this.shadowRadius = 0.95F;
            this.withRenderLayer(new HypostasisEmissiveLayer<>(this));
        }

        @Override
        public RenderType getRenderType(LivingEntityRenderState renderState, Identifier texture) {
            return ENTITY_TRANSLUCENT_CULL.apply(texture);
        }

        @Override
        protected float getDeathMaxRotation(GeoRenderState renderState) {
            return 0.0F;
        }

        @Override
        public boolean shouldRender(T livingEntity, Frustum camera, double camX, double camY, double camZ, float partialTick) {
            if (super.shouldRender(livingEntity, camera, camX, camY, camZ, partialTick)) {
                return true;
            }
            return camera.isVisible(livingEntity.getBoundingBox().inflate(18.0D));
        }
    }

    // 通用子实体渲染器（启用背面剔除与无挖空自发光叠加层）
    public static class SubEntityRenderer<T extends Entity & GeoEntity>
            extends GeoEntityRenderer<T, EntityRenderState> {
        public SubEntityRenderer(EntityRendererProvider.Context ctx, String geoName, String animName,
                                 Identifier defaultTex, Function<T, Identifier> texResolver, float shadow) {
            super(ctx, new DynamicGeoModel<>(geoName, animName, defaultTex, texResolver));
            this.shadowRadius = shadow;
            this.withRenderLayer(new HypostasisEmissiveLayer<>(this));
        }

        @Override
        public RenderType getRenderType(EntityRenderState renderState, Identifier texture) {
            return ENTITY_TRANSLUCENT_CULL.apply(texture);
        }
    }

    // 无相之火专属动态双态渲染器：燃烧态渲染炽金流火外壳，外焰被水浇灭后实时切换为暗炭火山冷却岩贴图与余烬发光层！
    public static BossRenderer<PyroHypostasisEntity> createPyroBoss(EntityRendererProvider.Context ctx) {
        Identifier ignitedTex = rl("textures/entity/pyro_hypostasis.png");
        Identifier extinguishedTex = rl("textures/entity/pyro_hypostasis_extinguished.png");
        return new BossRenderer<>(ctx, "pyro_hypostasis", ignitedTex,
                e -> e.isIgnited() ? ignitedTex : extinguishedTex);
    }

    public static SubEntityRenderer<RevivalPrismEntity> createRevivalPrism(EntityRendererProvider.Context ctx) {
        Identifier tex = rl("textures/entity/revival_prism.png");
        return new SubEntityRenderer<>(ctx, "revival_prism", "revival_prism", tex, e -> tex, 0.45F);
    }

    public static SubEntityRenderer<ElectroPrisonPillarEntity> createElectroPillar(EntityRendererProvider.Context ctx) {
        Identifier tex = rl("textures/entity/electro_pillar.png");
        return new SubEntityRenderer<>(ctx, "electro_pillar", "electro_pillar", tex, e -> tex, 0.35F);
    }

    public static SubEntityRenderer<BasaltPillarEntity> createBasaltPillar(EntityRendererProvider.Context ctx) {
        Identifier tex = rl("textures/entity/geo_basalt_pillar.png");
        return new SubEntityRenderer<>(ctx, "geo_basalt_pillar", "geo_basalt_pillar", tex, e -> tex, 0.75F);
    }

    public static SubEntityRenderer<CryoFrostFruitEntity> createCryoFrostFruit(EntityRendererProvider.Context ctx) {
        Identifier tex = rl("textures/entity/cryo_frost_fruit.png");
        return new SubEntityRenderer<>(ctx, "cryo_frost_fruit", "cryo_frost_fruit", tex, e -> tex, 0.40F);
    }

    // 双环元素晶核构造体：根据类型动态切换「风晶球 / 炽焰火种 / 共振护盾晶石」三套贴图及各自对应 _glowmask
    public static SubEntityRenderer<ElementalConstructEntity> createElementalConstruct(EntityRendererProvider.Context ctx) {
        Identifier anemoTex = rl("textures/entity/anemo_wind_orb.png");
        Identifier pyroTex = rl("textures/entity/pyro_tinder.png");
        Identifier geoTex = rl("textures/entity/geo_resonance_crystal.png");
        return new SubEntityRenderer<>(ctx, "elemental_orb", "elemental_orb", anemoTex, e -> switch (e.getConstructType()) {
            case ElementalConstructEntity.TYPE_PYRO_TINDER -> pyroTex;
            case ElementalConstructEntity.TYPE_GEO_SHIELD_CRYSTAL -> geoTex;
            default -> anemoTex;
        }, 0.35F);
    }

    // 无相之水双生水滴：根据职能动态切换浅天蓝「治愈水滴」与深海蓝「爆裂/复苏水滴」贴图
    public static SubEntityRenderer<HydroDropletEntity> createHydroDroplet(EntityRendererProvider.Context ctx) {
        Identifier healTex = rl("textures/entity/hydro_droplet_heal.png");
        Identifier blastTex = rl("textures/entity/hydro_droplet_blast.png");
        return new SubEntityRenderer<>(ctx, "hydro_droplet", "hydro_droplet", healTex,
                e -> e.isLightBlueTexture() ? healTex : blastTex, 0.42F);
    }

    // 无相之草愈疗草芯：根据净化状态动态切换「枯萎焦褐 / 常态翠绿 / 雷激化盛放」三套贴图
    public static SubEntityRenderer<DendroPithEntity> createDendroPith(EntityRendererProvider.Context ctx) {
        Identifier witheredTex = rl("textures/entity/dendro_pith_withered.png");
        Identifier normalTex = rl("textures/entity/dendro_pith_normal.png");
        Identifier activatedTex = rl("textures/entity/dendro_pith_activated.png");
        return new SubEntityRenderer<>(ctx, "dendro_pith", "dendro_pith", witheredTex, e -> switch (e.getPithState()) {
            case DendroPithEntity.STATE_NORMAL -> normalTex;
            case DendroPithEntity.STATE_ACTIVATED -> activatedTex;
            default -> witheredTex;
        }, 0.48F);
    }

    // 无相之草「荆棘地刺」独立模型渲染器：应用随机朝向与体量缩放，并扩大视锥剔除包围盒以完整显示二段爆刺冠
    public static final class DendroVineSpikeRenderer extends SubEntityRenderer<DendroVineSpikeEntity> {
        private static final Identifier TEX = rl("textures/entity/dendro_vine_spike.png");

        public DendroVineSpikeRenderer(EntityRendererProvider.Context ctx) {
            super(ctx, "dendro_vine_spike", "dendro_vine_spike", TEX, e -> TEX, 0.55F);
        }

        @Override
        public void extractRenderState(DendroVineSpikeEntity entity, EntityRenderState renderState, float partialTick) {
            super.extractRenderState(entity, renderState, partialTick);
            renderState.addGeckolibData(SPIKE_YAW_TICKET, entity.getVisualYawDeg());
            renderState.addGeckolibData(SPIKE_SCALE_TICKET, entity.getVisualScale());
        }

        @Override
        public void submit(EntityRenderState renderState, PoseStack poseStack,
                           SubmitNodeCollector collector, CameraRenderState cameraState) {
            poseStack.pushPose();
            float yaw = renderState.getOrDefaultGeckolibData(SPIKE_YAW_TICKET, 0.0F);
            float s = renderState.getOrDefaultGeckolibData(SPIKE_SCALE_TICKET, 1.0F);
            poseStack.rotate(Axis.YP.rotationDegrees(-yaw));
            poseStack.scale(s, s, s);
            super.submit(renderState, poseStack, collector, cameraState);
            poseStack.popPose();
        }

        @Override
        public boolean shouldRender(DendroVineSpikeEntity entity, Frustum camera, double camX, double camY, double camZ, float partialTick) {
            if (super.shouldRender(entity, camera, camX, camY, camZ, partialTick)) {
                return true;
            }
            return camera.isVisible(entity.getBoundingBox().inflate(3.0D));
        }
    }

    public static DendroVineSpikeRenderer createDendroVineSpike(EntityRendererProvider.Context ctx) {
        return new DendroVineSpikeRenderer(ctx);
    }

    private HypostasisGeoRenderers() {
    }
}
