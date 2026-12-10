package org.hp.genshinhypostases.client;

import net.minecraft.client.renderer.entity.NoopRenderer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.hp.genshinhypostases.GenshinHypostases;
import org.hp.genshinhypostases.ModRegistry;

// 客户端渲染管线、实体渲染器注册与 3D 世界特效渲染阶段分发（26.1.2 NeoForge 自动总线路由）。
@EventBusSubscriber(modid = GenshinHypostases.MOD_ID, value = Dist.CLIENT)
public final class HypostasisClientEvents {

    @SubscribeEvent
    public static void onRegisterClientExtensions(RegisterClientExtensionsEvent event) {
        event.registerItem(HomaClientHandler.createClientExtensions(), ModRegistry.STAFF_OF_HOMA.get());
    }

    @SubscribeEvent
    public static void onRegisterPipelines(RegisterRenderPipelinesEvent event) {
        HypostasisWorldVfxRenderer.registerPipelines(event);
    }

    @SubscribeEvent
    public static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModRegistry.ELECTRO_HYPOSTASIS.get(),
                ctx -> new HypostasisGeoRenderers.BossRenderer<>(ctx, "electro_hypostasis"));
        event.registerEntityRenderer(ModRegistry.ANEMO_HYPOSTASIS.get(),
                ctx -> new HypostasisGeoRenderers.BossRenderer<>(ctx, "anemo_hypostasis"));
        event.registerEntityRenderer(ModRegistry.GEO_HYPOSTASIS.get(),
                ctx -> new HypostasisGeoRenderers.BossRenderer<>(ctx, "geo_hypostasis"));
        event.registerEntityRenderer(ModRegistry.CRYO_HYPOSTASIS.get(),
                ctx -> new HypostasisGeoRenderers.BossRenderer<>(ctx, "cryo_hypostasis"));
        event.registerEntityRenderer(ModRegistry.PYRO_HYPOSTASIS.get(),
                HypostasisGeoRenderers::createPyroBoss);
        event.registerEntityRenderer(ModRegistry.HYDRO_HYPOSTASIS.get(),
                ctx -> new HypostasisGeoRenderers.BossRenderer<>(ctx, "hydro_hypostasis"));
        event.registerEntityRenderer(ModRegistry.DENDRO_HYPOSTASIS.get(),
                ctx -> new HypostasisGeoRenderers.BossRenderer<>(ctx, "dendro_hypostasis"));

        event.registerEntityRenderer(ModRegistry.REVIVAL_PRISM.get(), HypostasisGeoRenderers::createRevivalPrism);
        event.registerEntityRenderer(ModRegistry.ELECTRO_PILLAR.get(), HypostasisGeoRenderers::createElectroPillar);
        event.registerEntityRenderer(ModRegistry.GEO_BASALT_PILLAR.get(), HypostasisGeoRenderers::createBasaltPillar);
        event.registerEntityRenderer(ModRegistry.ELEMENTAL_CONSTRUCT.get(), HypostasisGeoRenderers::createElementalConstruct);
        event.registerEntityRenderer(ModRegistry.CRYO_FROST_FRUIT.get(), HypostasisGeoRenderers::createCryoFrostFruit);
        event.registerEntityRenderer(ModRegistry.HYDRO_DROPLET.get(), HypostasisGeoRenderers::createHydroDroplet);
        event.registerEntityRenderer(ModRegistry.DENDRO_PITH.get(), HypostasisGeoRenderers::createDendroPith);
        event.registerEntityRenderer(ModRegistry.DENDRO_VINE_SPIKE.get(), HypostasisGeoRenderers::createDendroVineSpike);
        event.registerEntityRenderer(ModRegistry.HYPOSTASIS_FX.get(), NoopRenderer::new);
    }

    @SubscribeEvent
    public static void onRenderAfterTranslucentParticles(RenderLevelStageEvent.AfterTranslucentParticles event) {
        HypostasisWorldVfxRenderer.renderAll(event);
    }

    @SubscribeEvent
    public static void onMovementInputUpdate(MovementInputUpdateEvent event) {
        HomaClientHandler.onMovementInput(event);
    }

    @SubscribeEvent
    public static void onClientPlayerTickPre(PlayerTickEvent.Pre event) {
        if (event.getEntity().level().isClientSide()) {
            HomaClientHandler.onClientPlayerTickPre(event);
        }
    }

    @SubscribeEvent
    public static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        HomaClientHandler.clear();
    }

    private HypostasisClientEvents() {
    }
}
