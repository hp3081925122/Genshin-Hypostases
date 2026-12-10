package org.hp.genshinhypostases;

import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.hp.genshinhypostases.block.HypostasisAltarBlock;
import org.hp.genshinhypostases.block.HypostasisAltarBlockEntity;
import org.hp.genshinhypostases.entity.boss.AnemoHypostasisEntity;
import org.hp.genshinhypostases.entity.boss.CryoHypostasisEntity;
import org.hp.genshinhypostases.entity.boss.DendroHypostasisEntity;
import org.hp.genshinhypostases.entity.boss.ElectroHypostasisEntity;
import org.hp.genshinhypostases.entity.boss.GeoHypostasisEntity;
import org.hp.genshinhypostases.entity.boss.HydroHypostasisEntity;
import org.hp.genshinhypostases.entity.boss.PyroHypostasisEntity;
import org.hp.genshinhypostases.entity.sub.BasaltPillarEntity;
import org.hp.genshinhypostases.entity.sub.CryoFrostFruitEntity;
import org.hp.genshinhypostases.entity.sub.DendroPithEntity;
import org.hp.genshinhypostases.entity.sub.DendroVineSpikeEntity;
import org.hp.genshinhypostases.entity.sub.ElectroPrisonPillarEntity;
import org.hp.genshinhypostases.entity.sub.ElementalConstructEntity;
import org.hp.genshinhypostases.entity.sub.HydroDropletEntity;
import org.hp.genshinhypostases.entity.sub.HypostasisFxEntity;
import org.hp.genshinhypostases.entity.sub.RevivalPrismEntity;
import org.hp.genshinhypostases.item.HypostasisArenaEyeItem;
import org.hp.genshinhypostases.item.HypostasisTrophyItem;
import org.hp.genshinhypostases.item.StaffOfHomaItem;
import org.hp.genshinhypostases.item.VortexVanquisherItem;
import org.hp.genshinhypostases.worldgen.HypostasisArenaPiece;
import org.hp.genshinhypostases.worldgen.HypostasisArenaStructure;

// 统一注册七大无相 Boss、8 类机制子实体与特效实体、7 枚刷怪蛋、7 件官方突破战利品与创造模式物品栏。
public final class ModRegistry {
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.ENTITY_TYPE, GenshinHypostases.MOD_ID);
    public static final DeferredRegister.Blocks BLOCKS =
            DeferredRegister.createBlocks(GenshinHypostases.MOD_ID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, GenshinHypostases.MOD_ID);
    public static final DeferredRegister.Items ITEMS =
            DeferredRegister.createItems(GenshinHypostases.MOD_ID);
    public static final DeferredRegister<CreativeModeTab> CREATIVE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, GenshinHypostases.MOD_ID);
    public static final DeferredRegister<StructureType<?>> STRUCTURE_TYPES =
            DeferredRegister.create(Registries.STRUCTURE_TYPE, GenshinHypostases.MOD_ID);
    public static final DeferredRegister<StructurePieceType> STRUCTURE_PIECES =
            DeferredRegister.create(Registries.STRUCTURE_PIECE, GenshinHypostases.MOD_ID);

    // ==================== 场地中心祭坛基座与世界生成结构 ====================

    public static final DeferredBlock<Block> HYPOSTASIS_ALTAR = BLOCKS.register("hypostasis_altar",
            () -> new HypostasisAltarBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_PURPLE)
                    .strength(30.0F, 1200.0F)
                    .sound(SoundType.DEEPSLATE_TILES)
                    .lightLevel(s -> 13)));

    public static final DeferredItem<Item> HYPOSTASIS_ALTAR_ITEM = ITEMS.register("hypostasis_altar",
            () -> new BlockItem(HYPOSTASIS_ALTAR.get(), new Item.Properties().rarity(Rarity.EPIC)));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<HypostasisAltarBlockEntity>> HYPOSTASIS_ALTAR_BE =
            BLOCK_ENTITIES.register("hypostasis_altar",
                    () -> BlockEntityType.Builder.of(HypostasisAltarBlockEntity::new, HYPOSTASIS_ALTAR.get()).build(null));

    public static final DeferredHolder<StructureType<?>, StructureType<HypostasisArenaStructure>> HYPOSTASIS_ARENA_STRUCTURE =
            STRUCTURE_TYPES.register("hypostasis_arena", () -> () -> HypostasisArenaStructure.CODEC);

    public static final DeferredHolder<StructurePieceType, StructurePieceType> HYPOSTASIS_ARENA_PIECE =
            STRUCTURE_PIECES.register("hypostasis_arena_piece", () -> HypostasisArenaPiece::new);

    // ==================== 七大无相 Boss 实体 ====================

    public static final DeferredHolder<EntityType<?>, EntityType<ElectroHypostasisEntity>> ELECTRO_HYPOSTASIS =
            registerBoss("electro_hypostasis", ElectroHypostasisEntity::new, true);
    public static final DeferredHolder<EntityType<?>, EntityType<AnemoHypostasisEntity>> ANEMO_HYPOSTASIS =
            registerBoss("anemo_hypostasis", AnemoHypostasisEntity::new, false);
    public static final DeferredHolder<EntityType<?>, EntityType<GeoHypostasisEntity>> GEO_HYPOSTASIS =
            registerBoss("geo_hypostasis", GeoHypostasisEntity::new, true);
    public static final DeferredHolder<EntityType<?>, EntityType<CryoHypostasisEntity>> CRYO_HYPOSTASIS =
            registerBoss("cryo_hypostasis", CryoHypostasisEntity::new, false);
    public static final DeferredHolder<EntityType<?>, EntityType<PyroHypostasisEntity>> PYRO_HYPOSTASIS =
            registerBoss("pyro_hypostasis", PyroHypostasisEntity::new, true);
    public static final DeferredHolder<EntityType<?>, EntityType<HydroHypostasisEntity>> HYDRO_HYPOSTASIS =
            registerBoss("hydro_hypostasis", HydroHypostasisEntity::new, false);
    public static final DeferredHolder<EntityType<?>, EntityType<DendroHypostasisEntity>> DENDRO_HYPOSTASIS =
            registerBoss("dendro_hypostasis", DendroHypostasisEntity::new, false);

    // ==================== 战场召唤物、复苏构造体与特效实体 ====================

    public static final DeferredHolder<EntityType<?>, EntityType<RevivalPrismEntity>> REVIVAL_PRISM =
            registerMisc("revival_prism", RevivalPrismEntity::new, 1.05F, 1.85F, true);
    public static final DeferredHolder<EntityType<?>, EntityType<ElectroPrisonPillarEntity>> ELECTRO_PILLAR =
            registerMisc("electro_pillar", ElectroPrisonPillarEntity::new, 0.85F, 2.45F, true);
    public static final DeferredHolder<EntityType<?>, EntityType<BasaltPillarEntity>> GEO_BASALT_PILLAR =
            registerMisc("geo_basalt_pillar", BasaltPillarEntity::new, 1.45F, 2.75F, true);
    public static final DeferredHolder<EntityType<?>, EntityType<ElementalConstructEntity>> ELEMENTAL_CONSTRUCT =
            registerMisc("elemental_construct", ElementalConstructEntity::new, 0.95F, 1.15F, true);
    public static final DeferredHolder<EntityType<?>, EntityType<CryoFrostFruitEntity>> CRYO_FROST_FRUIT =
            registerMisc("cryo_frost_fruit", CryoFrostFruitEntity::new, 0.95F, 0.95F, false);
    public static final DeferredHolder<EntityType<?>, EntityType<HydroDropletEntity>> HYDRO_DROPLET =
            registerMisc("hydro_droplet", HydroDropletEntity::new, 0.85F, 0.90F, true);
    public static final DeferredHolder<EntityType<?>, EntityType<DendroPithEntity>> DENDRO_PITH =
            registerMisc("dendro_pith", DendroPithEntity::new, 1.05F, 1.35F, false);
    public static final DeferredHolder<EntityType<?>, EntityType<DendroVineSpikeEntity>> DENDRO_VINE_SPIKE =
            registerMisc("dendro_vine_spike", DendroVineSpikeEntity::new, 1.35F, 2.65F, false);
    public static final DeferredHolder<EntityType<?>, EntityType<HypostasisFxEntity>> HYPOSTASIS_FX =
            registerMisc("hypostasis_fx", HypostasisFxEntity::new, 0.60F, 0.60F, true);

    // ==================== 刷怪蛋 ====================

    public static final DeferredItem<Item> ELECTRO_HYPOSTASIS_SPAWN_EGG = ITEMS.register("electro_hypostasis_spawn_egg",
            () -> new DeferredSpawnEggItem(ELECTRO_HYPOSTASIS, HypostasisElement.ELECTRO.eggPrimaryColor, HypostasisElement.ELECTRO.eggSecondaryColor, new Item.Properties()));
    public static final DeferredItem<Item> ANEMO_HYPOSTASIS_SPAWN_EGG = ITEMS.register("anemo_hypostasis_spawn_egg",
            () -> new DeferredSpawnEggItem(ANEMO_HYPOSTASIS, HypostasisElement.ANEMO.eggPrimaryColor, HypostasisElement.ANEMO.eggSecondaryColor, new Item.Properties()));
    public static final DeferredItem<Item> GEO_HYPOSTASIS_SPAWN_EGG = ITEMS.register("geo_hypostasis_spawn_egg",
            () -> new DeferredSpawnEggItem(GEO_HYPOSTASIS, HypostasisElement.GEO.eggPrimaryColor, HypostasisElement.GEO.eggSecondaryColor, new Item.Properties()));
    public static final DeferredItem<Item> CRYO_HYPOSTASIS_SPAWN_EGG = ITEMS.register("cryo_hypostasis_spawn_egg",
            () -> new DeferredSpawnEggItem(CRYO_HYPOSTASIS, HypostasisElement.CRYO.eggPrimaryColor, HypostasisElement.CRYO.eggSecondaryColor, new Item.Properties()));
    public static final DeferredItem<Item> PYRO_HYPOSTASIS_SPAWN_EGG = ITEMS.register("pyro_hypostasis_spawn_egg",
            () -> new DeferredSpawnEggItem(PYRO_HYPOSTASIS, HypostasisElement.PYRO.eggPrimaryColor, HypostasisElement.PYRO.eggSecondaryColor, new Item.Properties()));
    public static final DeferredItem<Item> HYDRO_HYPOSTASIS_SPAWN_EGG = ITEMS.register("hydro_hypostasis_spawn_egg",
            () -> new DeferredSpawnEggItem(HYDRO_HYPOSTASIS, HypostasisElement.HYDRO.eggPrimaryColor, HypostasisElement.HYDRO.eggSecondaryColor, new Item.Properties()));
    public static final DeferredItem<Item> DENDRO_HYPOSTASIS_SPAWN_EGG = ITEMS.register("dendro_hypostasis_spawn_egg",
            () -> new DeferredSpawnEggItem(DENDRO_HYPOSTASIS, HypostasisElement.DENDRO.eggPrimaryColor, HypostasisElement.DENDRO.eggSecondaryColor, new Item.Properties()));

    // ==================== 七大无相突破战利品与场地寻迹之眼 ====================

    public static final DeferredItem<Item> LIGHTNING_PRISM = registerTrophy("lightning_prism", HypostasisElement.ELECTRO);
    public static final DeferredItem<Item> HURRICANE_SEED = registerTrophy("hurricane_seed", HypostasisElement.ANEMO);
    public static final DeferredItem<Item> BASALT_PILLAR = registerTrophy("basalt_pillar", HypostasisElement.GEO);
    public static final DeferredItem<Item> CRYSTALLINE_BLOOM = registerTrophy("crystalline_bloom", HypostasisElement.CRYO);
    public static final DeferredItem<Item> SMOLDERING_PEARL = registerTrophy("smoldering_pearl", HypostasisElement.PYRO);
    public static final DeferredItem<Item> DEW_OF_REPUDIATION = registerTrophy("dew_of_repudiation", HypostasisElement.HYDRO);
    public static final DeferredItem<Item> QUELLED_CREEPER = registerTrophy("quelled_creeper", HypostasisElement.DENDRO);

    public static final DeferredItem<Item> ELECTRO_ARENA_EYE = registerArenaEye("electro_arena_eye", HypostasisElement.ELECTRO);
    public static final DeferredItem<Item> ANEMO_ARENA_EYE = registerArenaEye("anemo_arena_eye", HypostasisElement.ANEMO);
    public static final DeferredItem<Item> GEO_ARENA_EYE = registerArenaEye("geo_arena_eye", HypostasisElement.GEO);
    public static final DeferredItem<Item> CRYO_ARENA_EYE = registerArenaEye("cryo_arena_eye", HypostasisElement.CRYO);
    public static final DeferredItem<Item> PYRO_ARENA_EYE = registerArenaEye("pyro_arena_eye", HypostasisElement.PYRO);
    public static final DeferredItem<Item> HYDRO_ARENA_EYE = registerArenaEye("hydro_arena_eye", HypostasisElement.HYDRO);
    public static final DeferredItem<Item> DENDRO_ARENA_EYE = registerArenaEye("dendro_arena_eye", HypostasisElement.DENDRO);

    public static final DeferredItem<Item> STAFF_OF_HOMA = ITEMS.register("staff_of_homa",
            () -> new StaffOfHomaItem(new Item.Properties()
                    .rarity(Rarity.EPIC)
                    .fireResistant()
                    .attributes(StaffOfHomaItem.createAttributes())));

    public static final DeferredItem<Item> VORTEX_VANQUISHER = ITEMS.register("vortex_vanquisher",
            () -> new VortexVanquisherItem(new Item.Properties()
                    .rarity(Rarity.EPIC)
                    .fireResistant()
                    .attributes(VortexVanquisherItem.createAttributes())));

    // ==================== 创造模式物品栏 ====================

    public static final Supplier<CreativeModeTab> MAIN_TAB = CREATIVE_TABS.register("main",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.genshin_hypostases.main"))
                    .icon(() -> new ItemStack(LIGHTNING_PRISM.get()))
                    .displayItems((params, output) -> {
                        output.accept(ELECTRO_HYPOSTASIS_SPAWN_EGG.get());
                        output.accept(ANEMO_HYPOSTASIS_SPAWN_EGG.get());
                        output.accept(GEO_HYPOSTASIS_SPAWN_EGG.get());
                        output.accept(CRYO_HYPOSTASIS_SPAWN_EGG.get());
                        output.accept(PYRO_HYPOSTASIS_SPAWN_EGG.get());
                        output.accept(HYDRO_HYPOSTASIS_SPAWN_EGG.get());
                        output.accept(DENDRO_HYPOSTASIS_SPAWN_EGG.get());
                        output.accept(ELECTRO_ARENA_EYE.get());
                        output.accept(ANEMO_ARENA_EYE.get());
                        output.accept(GEO_ARENA_EYE.get());
                        output.accept(CRYO_ARENA_EYE.get());
                        output.accept(PYRO_ARENA_EYE.get());
                        output.accept(HYDRO_ARENA_EYE.get());
                        output.accept(DENDRO_ARENA_EYE.get());
                        output.accept(HYPOSTASIS_ALTAR_ITEM.get());
                        output.accept(LIGHTNING_PRISM.get());
                        output.accept(HURRICANE_SEED.get());
                        output.accept(BASALT_PILLAR.get());
                        output.accept(CRYSTALLINE_BLOOM.get());
                        output.accept(SMOLDERING_PEARL.get());
                        output.accept(DEW_OF_REPUDIATION.get());
                        output.accept(QUELLED_CREEPER.get());
                        output.accept(STAFF_OF_HOMA.get());
                        output.accept(VORTEX_VANQUISHER.get());
                    })
                    .build());

    private static <T extends Entity> DeferredHolder<EntityType<?>, EntityType<T>> registerBoss(
            String id, EntityType.EntityFactory<T> factory, boolean fireImmune) {
        return ENTITIES.register(id, () -> {
            EntityType.Builder<T> b = EntityType.Builder.of(factory, MobCategory.MONSTER)
                    .sized(1.85F, 2.35F)
                    .clientTrackingRange(10)
                    .updateInterval(1);
            if (fireImmune) {
                b.fireImmune();
            }
            return b.build(id);
        });
    }

    private static <T extends Entity> DeferredHolder<EntityType<?>, EntityType<T>> registerMisc(
            String id, EntityType.EntityFactory<T> factory, float w, float h, boolean fireImmune) {
        return ENTITIES.register(id, () -> {
            EntityType.Builder<T> b = EntityType.Builder.of(factory, MobCategory.MISC)
                    .sized(w, h)
                    .clientTrackingRange(10)
                    .updateInterval(1);
            if (fireImmune) {
                b.fireImmune();
            }
            return b.build(id);
        });
    }

    private static DeferredItem<Item> registerTrophy(String id, HypostasisElement element) {
        return ITEMS.register(id, () -> new HypostasisTrophyItem(
                element,
                "item.genshin_hypostases." + id + ".desc",
                new Item.Properties().stacksTo(1).rarity(Rarity.EPIC).fireResistant()));
    }

    private static DeferredItem<Item> registerArenaEye(String id, HypostasisElement element) {
        return ITEMS.register(id, () -> new HypostasisArenaEyeItem(
                element,
                new Item.Properties().rarity(Rarity.UNCOMMON)));
    }

    public static void register(IEventBus modEventBus) {
        BLOCKS.register(modEventBus);
        BLOCK_ENTITIES.register(modEventBus);
        ENTITIES.register(modEventBus);
        ITEMS.register(modEventBus);
        CREATIVE_TABS.register(modEventBus);
        STRUCTURE_TYPES.register(modEventBus);
        STRUCTURE_PIECES.register(modEventBus);
    }

    private ModRegistry() {
    }
}
