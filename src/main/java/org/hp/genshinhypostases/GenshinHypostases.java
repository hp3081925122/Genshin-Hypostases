package org.hp.genshinhypostases;

import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.hp.genshinhypostases.entity.AbstractHypostasisEntity;
import org.hp.genshinhypostases.entity.sub.BasaltPillarEntity;
import org.hp.genshinhypostases.entity.sub.CryoFrostFruitEntity;
import org.hp.genshinhypostases.entity.sub.DendroPithEntity;
import org.hp.genshinhypostases.entity.sub.ElectroPrisonPillarEntity;
import org.hp.genshinhypostases.entity.sub.ElementalConstructEntity;
import org.hp.genshinhypostases.entity.sub.HydroDropletEntity;
import org.hp.genshinhypostases.entity.sub.RevivalPrismEntity;
import org.hp.genshinhypostases.network.HypostasisNetwork;

// 原神无相系列整合模组（1.20.1 Forge）主入口：完成配置、注册表与全部生物属性初始化。
@Mod(GenshinHypostases.MOD_ID)
public final class GenshinHypostases {
    public static final String MOD_ID = "genshin_hypostases";

    public GenshinHypostases() {
        IEventBus modEventBus = FMLJavaModLoadingContext.get().getModEventBus();
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, GenshinHypostasesConfig.SPEC);
        ModRegistry.register(modEventBus);
        HypostasisNetwork.register();
        modEventBus.addListener(GenshinHypostases::onEntityAttributeCreation);
    }

    private static void onEntityAttributeCreation(EntityAttributeCreationEvent event) {
        event.put(ModRegistry.ELECTRO_HYPOSTASIS.get(), AbstractHypostasisEntity.createBaseHypostasisAttributes().build());
        event.put(ModRegistry.ANEMO_HYPOSTASIS.get(), AbstractHypostasisEntity.createBaseHypostasisAttributes().build());
        event.put(ModRegistry.GEO_HYPOSTASIS.get(), AbstractHypostasisEntity.createBaseHypostasisAttributes().build());
        event.put(ModRegistry.CRYO_HYPOSTASIS.get(), AbstractHypostasisEntity.createBaseHypostasisAttributes().build());
        event.put(ModRegistry.PYRO_HYPOSTASIS.get(), AbstractHypostasisEntity.createBaseHypostasisAttributes().build());
        event.put(ModRegistry.HYDRO_HYPOSTASIS.get(), AbstractHypostasisEntity.createBaseHypostasisAttributes().build());
        event.put(ModRegistry.DENDRO_HYPOSTASIS.get(), AbstractHypostasisEntity.createBaseHypostasisAttributes().build());

        event.put(ModRegistry.REVIVAL_PRISM.get(), RevivalPrismEntity.createAttributes().build());
        event.put(ModRegistry.ELECTRO_PILLAR.get(), ElectroPrisonPillarEntity.createAttributes().build());
        event.put(ModRegistry.GEO_BASALT_PILLAR.get(), BasaltPillarEntity.createAttributes().build());
        event.put(ModRegistry.ELEMENTAL_CONSTRUCT.get(), ElementalConstructEntity.createAttributes().build());
        event.put(ModRegistry.CRYO_FROST_FRUIT.get(), CryoFrostFruitEntity.createAttributes().build());
        event.put(ModRegistry.HYDRO_DROPLET.get(), HydroDropletEntity.createAttributes().build());
        event.put(ModRegistry.DENDRO_PITH.get(), DendroPithEntity.createAttributes().build());
    }
}
