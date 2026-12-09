package org.hp.genshinhypostases.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import org.hp.genshinhypostases.GenshinHypostases;
import org.hp.genshinhypostases.entity.AbstractHypostasisEntity;
import org.hp.genshinhypostases.entity.boss.PyroHypostasisEntity;
import org.hp.genshinhypostases.entity.sub.BasaltPillarEntity;
import org.hp.genshinhypostases.entity.sub.CryoFrostFruitEntity;
import org.hp.genshinhypostases.entity.sub.DendroPithEntity;
import org.hp.genshinhypostases.entity.sub.DendroThornWallEntity;
import org.hp.genshinhypostases.entity.sub.DendroVineSpikeEntity;
import org.hp.genshinhypostases.entity.sub.ElectroPrisonPillarEntity;
import org.hp.genshinhypostases.entity.sub.ElementalConstructEntity;
import org.hp.genshinhypostases.entity.sub.HydroDropletEntity;
import org.hp.genshinhypostases.entity.sub.RevivalPrismEntity;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

// 七大无相与全部机制子实体的 GeckoLib 模型与自发光半透明渲染器集合：
// 支持半透明外壳/水体渲染、_glowmask 自发光层，以及双环元素晶球/双生水滴/三态愈疗草芯的运行时动态贴图切换。
public final class HypostasisGeoRenderers {

    private static ResourceLocation rl(String path) {
        return ResourceLocation.fromNamespaceAndPath(GenshinHypostases.MOD_ID, path);
    }

    // 通用动态模型：支持固定模型/动画路径与按实体状态动态解析贴图
    private static final class DynamicGeoModel<T extends Entity & GeoEntity> extends GeoModel<T> {
        private final ResourceLocation geoLoc;
        private final ResourceLocation animLoc;
        private final Function<T, ResourceLocation> texResolver;

        DynamicGeoModel(String geoName, String animName, Function<T, ResourceLocation> texResolver) {
            this.geoLoc = rl("geo/" + geoName + ".geo.json");
            this.animLoc = rl("animations/" + animName + ".animation.json");
            this.texResolver = texResolver;
        }

        @Override
        public ResourceLocation getModelResource(T animatable) {
            return this.geoLoc;
        }

        @Override
        public ResourceLocation getTextureResource(T animatable) {
            return this.texResolver.apply(animatable);
        }

        @Override
        public ResourceLocation getAnimationResource(T animatable) {
            return this.animLoc;
        }
    }

    // 无挖空自发光叠加层：直接以 entityTranslucentEmissive 全亮叠加 *_glowmask.png，
    // 彻底避免 GeckoLib 默认 AutoGlowingTexture 对底图执行像素挖空导致半透明符文/金边出现透天窟窿与发灰的问题。
    private static final class HypostasisEmissiveLayer<T extends Entity & GeoEntity> extends GeoRenderLayer<T> {
        private static final Map<ResourceLocation, ResourceLocation> GLOW_TEX_CACHE = new ConcurrentHashMap<>();

        HypostasisEmissiveLayer(GeoRenderer<T> renderer) {
            super(renderer);
        }

        private static ResourceLocation resolveGlowTexture(ResourceLocation baseTex) {
            return GLOW_TEX_CACHE.computeIfAbsent(baseTex, loc -> {
                String path = loc.getPath();
                String glowPath = path.endsWith(".png")
                        ? path.substring(0, path.length() - 4) + "_glowmask.png"
                        : path + "_glowmask";
                return ResourceLocation.fromNamespaceAndPath(loc.getNamespace(), glowPath);
            });
        }

        @Override
        public void render(PoseStack poseStack, T animatable, BakedGeoModel bakedModel,
                           @Nullable RenderType renderType, MultiBufferSource bufferSource,
                           @Nullable VertexConsumer buffer, float partialTick, int packedLight, int packedOverlay) {
            if (animatable.isInvisible()) {
                return;
            }
            ResourceLocation glowTex = resolveGlowTexture(getTextureResource(animatable));
            RenderType glowRt = RenderType.entityTranslucentEmissive(glowTex, false);
            VertexConsumer glowVc = bufferSource.getBuffer(glowRt);
            int color = getRenderer().getRenderColor(animatable, partialTick, packedLight).argbInt();
            getRenderer().reRender(bakedModel, poseStack, bufferSource, animatable, glowRt, glowVc,
                    partialTick, LightTexture.FULL_BRIGHT, packedOverlay, color);
        }
    }

    // 七大无相 Boss 通用渲染器（禁用死亡侧翻 90 度、扩大全屏技能视锥剔除包围盒、启用背面剔除与无挖空自发光叠加层）
    public static final class BossRenderer<T extends AbstractHypostasisEntity> extends GeoEntityRenderer<T> {
        public BossRenderer(EntityRendererProvider.Context ctx, String modelId) {
            this(ctx, modelId, e -> rl("textures/entity/" + modelId + ".png"));
        }

        public BossRenderer(EntityRendererProvider.Context ctx, String modelId, Function<T, ResourceLocation> texResolver) {
            super(ctx, new DynamicGeoModel<>(modelId, modelId, texResolver));
            this.shadowRadius = 0.95F;
            this.addRenderLayer(new HypostasisEmissiveLayer<>(this));
        }

        @Override
        public RenderType getRenderType(T animatable, ResourceLocation texture,
                                        @Nullable MultiBufferSource bufferSource, float partialTick) {
            return RenderType.entityTranslucentCull(texture);
        }

        @Override
        protected float getDeathMaxRotation(T animatable) {
            return 0.0F;
        }

        @Override
        public boolean shouldRender(T livingEntity, Frustum camera, double camX, double camY, double camZ) {
            if (super.shouldRender(livingEntity, camera, camX, camY, camZ)) {
                return true;
            }
            return camera.isVisible(livingEntity.getBoundingBox().inflate(18.0D));
        }
    }

    // 通用子实体渲染器（启用背面剔除与无挖空自发光叠加层）
    public static class SubEntityRenderer<T extends Entity & GeoEntity> extends GeoEntityRenderer<T> {
        public SubEntityRenderer(EntityRendererProvider.Context ctx, String geoName, String animName,
                                 Function<T, ResourceLocation> texResolver, float shadow) {
            super(ctx, new DynamicGeoModel<>(geoName, animName, texResolver));
            this.shadowRadius = shadow;
            this.addRenderLayer(new HypostasisEmissiveLayer<>(this));
        }

        @Override
        public RenderType getRenderType(T animatable, ResourceLocation texture,
                                        @Nullable MultiBufferSource bufferSource, float partialTick) {
            return RenderType.entityTranslucentCull(texture);
        }
    }

    // 无相之火专属动态双态渲染器：燃烧态渲染炽金流火外壳，外焰被水浇灭后实时切换为暗炭火山冷却岩贴图与余烬发光层！
    public static BossRenderer<PyroHypostasisEntity> createPyroBoss(EntityRendererProvider.Context ctx) {
        ResourceLocation ignitedTex = rl("textures/entity/pyro_hypostasis.png");
        ResourceLocation extinguishedTex = rl("textures/entity/pyro_hypostasis_extinguished.png");
        return new BossRenderer<>(ctx, "pyro_hypostasis", e -> e.isIgnited() ? ignitedTex : extinguishedTex);
    }

    public static SubEntityRenderer<RevivalPrismEntity> createRevivalPrism(EntityRendererProvider.Context ctx) {
        ResourceLocation tex = rl("textures/entity/revival_prism.png");
        return new SubEntityRenderer<>(ctx, "revival_prism", "revival_prism", e -> tex, 0.45F);
    }

    public static SubEntityRenderer<ElectroPrisonPillarEntity> createElectroPillar(EntityRendererProvider.Context ctx) {
        ResourceLocation tex = rl("textures/entity/electro_pillar.png");
        return new SubEntityRenderer<>(ctx, "electro_pillar", "electro_pillar", e -> tex, 0.35F);
    }

    public static SubEntityRenderer<BasaltPillarEntity> createBasaltPillar(EntityRendererProvider.Context ctx) {
        ResourceLocation tex = rl("textures/entity/geo_basalt_pillar.png");
        return new SubEntityRenderer<>(ctx, "geo_basalt_pillar", "geo_basalt_pillar", e -> tex, 0.75F);
    }

    public static SubEntityRenderer<CryoFrostFruitEntity> createCryoFrostFruit(EntityRendererProvider.Context ctx) {
        ResourceLocation tex = rl("textures/entity/cryo_frost_fruit.png");
        return new SubEntityRenderer<>(ctx, "cryo_frost_fruit", "cryo_frost_fruit", e -> tex, 0.40F);
    }

    // 双环元素晶核构造体：根据类型动态切换「风晶球 / 炽焰火种 / 共振护盾晶石」三套贴图及各自对应 _glowmask
    public static SubEntityRenderer<ElementalConstructEntity> createElementalConstruct(EntityRendererProvider.Context ctx) {
        ResourceLocation anemoTex = rl("textures/entity/anemo_wind_orb.png");
        ResourceLocation pyroTex = rl("textures/entity/pyro_tinder.png");
        ResourceLocation geoTex = rl("textures/entity/geo_resonance_crystal.png");
        return new SubEntityRenderer<>(ctx, "elemental_orb", "elemental_orb", e -> switch (e.getConstructType()) {
            case ElementalConstructEntity.TYPE_PYRO_TINDER -> pyroTex;
            case ElementalConstructEntity.TYPE_GEO_SHIELD_CRYSTAL -> geoTex;
            default -> anemoTex;
        }, 0.35F);
    }

    // 无相之水双生水滴：根据职能动态切换浅天蓝「治愈水滴」与深海蓝「爆裂/复苏水滴」贴图
    public static SubEntityRenderer<HydroDropletEntity> createHydroDroplet(EntityRendererProvider.Context ctx) {
        ResourceLocation healTex = rl("textures/entity/hydro_droplet_heal.png");
        ResourceLocation blastTex = rl("textures/entity/hydro_droplet_blast.png");
        return new SubEntityRenderer<>(ctx, "hydro_droplet", "hydro_droplet",
                e -> e.isLightBlueTexture() ? healTex : blastTex, 0.42F);
    }

    // 无相之草愈疗草芯：根据净化状态动态切换「枯萎焦褐 / 常态翠绿 / 雷激化盛放」三套贴图
    public static SubEntityRenderer<DendroPithEntity> createDendroPith(EntityRendererProvider.Context ctx) {
        ResourceLocation witheredTex = rl("textures/entity/dendro_pith_withered.png");
        ResourceLocation normalTex = rl("textures/entity/dendro_pith_normal.png");
        ResourceLocation activatedTex = rl("textures/entity/dendro_pith_activated.png");
        return new SubEntityRenderer<>(ctx, "dendro_pith", "dendro_pith", e -> switch (e.getPithState()) {
            case DendroPithEntity.STATE_NORMAL -> normalTex;
            case DendroPithEntity.STATE_ACTIVATED -> activatedTex;
            default -> witheredTex;
        }, 0.48F);
    }

    // 无相之草「荆棘地刺」独立模型渲染器：应用随机朝向与体量缩放，并扩大视锥剔除包围盒以完整显示二段爆刺冠
    public static final class DendroVineSpikeRenderer extends SubEntityRenderer<DendroVineSpikeEntity> {
        public DendroVineSpikeRenderer(EntityRendererProvider.Context ctx) {
            super(ctx, "dendro_vine_spike", "dendro_vine_spike",
                    e -> rl("textures/entity/dendro_vine_spike.png"), 0.55F);
        }

        @Override
        public void render(DendroVineSpikeEntity entity, float entityYaw, float partialTick,
                           PoseStack poseStack, MultiBufferSource bufferSource, int packedLight) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(-entity.getVisualYawDeg()));
            float s = entity.getVisualScale();
            poseStack.scale(s, s, s);
            super.render(entity, entityYaw, partialTick, poseStack, bufferSource, packedLight);
            poseStack.popPose();
        }

        @Override
        public boolean shouldRender(DendroVineSpikeEntity entity, Frustum camera, double camX, double camY, double camZ) {
            if (super.shouldRender(entity, camera, camX, camY, camZ)) {
                return true;
            }
            return camera.isVisible(entity.getBoundingBox().inflate(3.0D));
        }
    }

    public static DendroVineSpikeRenderer createDendroVineSpike(EntityRendererProvider.Context ctx) {
        return new DendroVineSpikeRenderer(ctx);
    }

    // 无相之草「荆棘之环」60° 单段弧形荆棘丛渲染器：
    // 精确朝向圆环外侧并随当前收缩半径动态缩放切向弧宽，使 6 段实体自然无缝拼接为完整圆环
    public static final class DendroThornWallRenderer extends SubEntityRenderer<DendroThornWallEntity> {
        private static final float REF_RING_RADIUS = 5.625F;

        public DendroThornWallRenderer(EntityRendererProvider.Context ctx) {
            super(ctx, "dendro_thorn_wall", "dendro_thorn_wall",
                    e -> rl("textures/entity/dendro_thorn_wall.png"), 0.60F);
        }

        @Override
        public void render(DendroThornWallEntity entity, float entityYaw, float partialTick,
                           PoseStack poseStack, MultiBufferSource bufferSource, int packedLight) {
            poseStack.pushPose();
            float deg = entity.getBaseAngleRad() * Mth.RAD_TO_DEG;
            poseStack.mulPose(Axis.YP.rotationDegrees(-deg - 90.0F));
            float r = entity.getRingRadius();
            float scaleX = Mth.clamp(r / REF_RING_RADIUS, 0.50F, 1.50F);
            float scaleZ = Mth.clamp(r / REF_RING_RADIUS, 0.75F, 1.25F);
            poseStack.scale(scaleX, 1.0F, scaleZ);
            super.render(entity, entityYaw, partialTick, poseStack, bufferSource, packedLight);
            poseStack.popPose();
        }

        @Override
        public boolean shouldRender(DendroThornWallEntity entity, Frustum camera, double camX, double camY, double camZ) {
            if (super.shouldRender(entity, camera, camX, camY, camZ)) {
                return true;
            }
            return camera.isVisible(entity.getBoundingBox().inflate(4.5D));
        }
    }

    public static DendroThornWallRenderer createDendroThornWall(EntityRendererProvider.Context ctx) {
        return new DendroThornWallRenderer(ctx);
    }

    private HypostasisGeoRenderers() {
    }
}
