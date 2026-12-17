package org.hp.genshinhypostases.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.CaveVines;
import net.minecraft.world.level.block.SeaPickleBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.hp.genshinhypostases.HypostasisElement;
import org.hp.genshinhypostases.ModRegistry;
import org.hp.genshinhypostases.block.HypostasisAltarBlockEntity;

// 原神七大无相专属战斗场地程序化建筑生成器：
// 支持按区块 BoundingBox 切片零卡顿世界生成，也支持通过指令或祭坛罗盘一键完整建造。
// 严格遵守「内圈 r <= 14.5 纯平镶嵌符文战斗圆盘 + 外圈 r = 15..22 各地标风貌与机制设施 + 底部自适应防悬空锥台地基」。
public final class HypostasisArenaBuilder {
    public static final int HALF_EXTENT = 23;
    public static final int DOWN_EXTENT = 12;
    public static final int UP_EXTENT = 20;

    public static BoundingBox createFullArenaBox(BlockPos center) {
        return new BoundingBox(
                center.getX() - HALF_EXTENT, center.getY() - DOWN_EXTENT, center.getZ() - HALF_EXTENT,
                center.getX() + HALF_EXTENT, center.getY() + UP_EXTENT, center.getZ() + HALF_EXTENT);
    }

    // 指令或建造罗盘在 ServerLevel 一键完整生成整座场地并立即召唤首领
    public static void buildInstantOnServer(ServerLevel level, BlockPos center, HypostasisElement element, boolean summonImmediately) {
        BoundingBox fullBox = createFullArenaBox(center);
        generateArenaSlice(level, center, element, fullBox, level.getRandom(), summonImmediately);
        if (summonImmediately && level.getBlockEntity(center) instanceof HypostasisAltarBlockEntity altar) {
            if (!altar.hasActiveBossNearby(level)) {
                altar.spawnArenaBoss(level);
            }
        }
    }

    // 核心切片建造方法：所有写入严格限制在 sliceBox 内，世界生成绝不跨区块触发级联加载！
    public static void generateArenaSlice(WorldGenLevel level, BlockPos center, HypostasisElement element,
                                          BoundingBox sliceBox, RandomSource random, boolean initialAlreadySpawned) {
        int cx = center.getX();
        int cy = center.getY();
        int cz = center.getZ();

        int minX = Math.max(cx - HALF_EXTENT, sliceBox.minX());
        int maxX = Math.min(cx + HALF_EXTENT, sliceBox.maxX());
        int minZ = Math.max(cz - HALF_EXTENT, sliceBox.minZ());
        int maxZ = Math.min(cz + HALF_EXTENT, sliceBox.maxZ());
        if (minX > maxX || minZ > maxZ) {
            return;
        }

        boolean coastalIsland = (element == HypostasisElement.GEO || element == HypostasisElement.PYRO || element == HypostasisElement.HYDRO);
        BlockPos.MutableBlockPos mpos = new BlockPos.MutableBlockPos();

        // 1. 逐列生成自适应地基、内圈纯平符文祭坛圆盘、外圈水岸/地貌与上方半球净空/石窟穹顶
        for (int wx = minX; wx <= maxX; wx++) {
            for (int wz = minZ; wz <= maxZ; wz++) {
                int dx = wx - cx;
                int dz = wz - cz;
                double r = Math.hypot(dx, dz);
                if (r > HALF_EXTENT + 0.4D) {
                    continue;
                }

                // (a) 上方净空清理或须弥红砂岩天窗地下石窟穹顶
                if (element == HypostasisElement.DENDRO) {
                    buildDendroGrottoColumn(level, sliceBox, mpos, wx, cy, wz, r);
                } else if (r <= 21.5D) {
                    int clearTop = r <= 15.5D ? 18 : Math.max(4, (int) Math.round(18.0D - (r - 15.5D) * 2.2D));
                    for (int dy = 1; dy <= clearTop; dy++) {
                        setIfInSlice(level, sliceBox, mpos.set(wx, cy + dy, wz), Blocks.AIR.defaultBlockState());
                    }
                }

                // (b) 底部自适应锥台防悬空地基
                int maxDepth = Math.max(2, (int) Math.round(DOWN_EXTENT - Math.max(0.0D, r - 14.0D) * 1.1D));
                BlockState foundation = pickFoundationBlock(element, wx, wz);
                for (int depth = 2; depth <= maxDepth; depth++) {
                    int wy = cy - depth;
                    if (!sliceBox.isInside(wx, wy, wz)) {
                        continue;
                    }
                    mpos.set(wx, wy, wz);
                    BlockState existing = level.getBlockState(mpos);
                    if (depth > 4 && existing.isSolid()) {
                        break;
                    }
                    level.setBlock(mpos, foundation, Block.UPDATE_CLIENTS);
                }

                // (c) 核心纯平战斗圆盘 (r <= 14.5)：保证所有冲锋/滚球/贴地波绝对顺畅！
                if (r <= 14.5D) {
                    FloorCell cell = computeRuneDiscCell(element, dx, dz, r);
                    setIfInSlice(level, sliceBox, mpos.set(wx, cy - 1, wz), cell.underBlock);
                    setIfInSlice(level, sliceBox, mpos.set(wx, cy, wz), cell.surfaceBlock);
                } else if (coastalIsland) {
                    // 岩（孤云阁沙洲浅海）、火（神无冢火山浅滩）、水（海祇岛水月珊瑚池）外圈环海地貌
                    buildCoastalOuterColumn(level, sliceBox, mpos, element, wx, cy, wz, r);
                } else {
                    // 雷（誓言岬草甸碎石）、风（望风山地苔草花甸）、冰（雪山覆雪冻土）、草（洞窟苔藓沙土）外圈缓坡过渡
                    buildLandOuterColumn(level, sliceBox, mpos, element, wx, cy, wz, r);
                }
            }
        }

        // 2. 生成各元素标志性地标景观柱、遗迹之烛、孤云阁斜插玄武岩巨枪、珊瑚礁与盘根巨藤（严格位于 r >= 15.0 外圈！）
        switch (element) {
            case ELECTRO -> placeElectroMonuments(level, sliceBox, cx, cy, cz);
            case ANEMO -> placeAnemoMonuments(level, sliceBox, cx, cy, cz);
            case GEO -> placeGeoGuyunSpears(level, sliceBox, cx, cy, cz);
            case CRYO -> placeCryoDragonspineBraziers(level, sliceBox, cx, cy, cz);
            case PYRO -> placePyroVolcanicMonuments(level, sliceBox, cx, cy, cz);
            case HYDRO -> placeHydroWatatsumiCorals(level, sliceBox, cx, cy, cz);
            case DENDRO -> placeDendroCavernRoots(level, sliceBox, cx, cy, cz);
        }

        // 3. 正中心 (cx, cy, cz) 镶嵌无相地脉复苏基座方块并写入对应元素
        if (sliceBox.isInside(cx, cy, cz)) {
            BlockPos altarPos = new BlockPos(cx, cy, cz);
            setIfInSlice(level, sliceBox, altarPos.below(), Blocks.SEA_LANTERN.defaultBlockState());
            level.setBlock(altarPos, ModRegistry.HYPOSTASIS_ALTAR.get().defaultBlockState(), Block.UPDATE_CLIENTS);
            if (level.getBlockEntity(altarPos) instanceof HypostasisAltarBlockEntity altarBe) {
                altarBe.configure(element, initialAlreadySpawned);
            }
        }
    }

    private record FloorCell(BlockState surfaceBlock, BlockState underBlock) {
    }

    // 计算七大无相圆盘地面每一格的几何符文镶嵌方块与底层隐藏光源
    private static FloorCell computeRuneDiscCell(HypostasisElement el, int dx, int dz, double r) {
        int adx = Math.abs(dx);
        int adz = Math.abs(dz);
        boolean onOuterCurb = r >= 13.5D;
        boolean onMidRing = Math.abs(r - 9.5D) <= 0.58D;
        boolean onInnerRing = Math.abs(r - 4.5D) <= 0.55D;
        boolean onOrthoAxis = (adx <= 0 && r >= 2.0D && r <= 13.2D) || (adz <= 0 && r >= 2.0D && r <= 13.2D);
        boolean onDiagAxis = (Math.abs(adx - adz) <= 0 && r >= 2.5D && r <= 13.0D);

        return switch (el) {
            case ELECTRO -> {
                if (onOuterCurb) {
                    yield new FloorCell(Blocks.DEEPSLATE_TILES.defaultBlockState(), Blocks.DEEPSLATE_BRICKS.defaultBlockState());
                }
                if (onInnerRing || onMidRing || onOrthoAxis || (onDiagAxis && r <= 9.6D)) {
                    BlockState glass = ((adx + adz) % 2 == 0 ? Blocks.STAINED_GLASS.purple() : Blocks.STAINED_GLASS.magenta()).defaultBlockState();
                    yield new FloorCell(glass, Blocks.OCHRE_FROGLIGHT.defaultBlockState());
                }
                if (Math.abs(r - 7.0D) <= 0.55D && (adx == 0 || adz == 0 || adx == adz)) {
                    yield new FloorCell(Blocks.AMETHYST_BLOCK.defaultBlockState(), Blocks.DEEPSLATE_BRICKS.defaultBlockState());
                }
                BlockState stone = ((dx * 3 + dz * 5) & 3) == 0 ? Blocks.CRACKED_STONE_BRICKS.defaultBlockState()
                        : (((dx + dz) & 1) == 0 ? Blocks.POLISHED_ANDESITE.defaultBlockState() : Blocks.STONE_BRICKS.defaultBlockState());
                yield new FloorCell(stone, Blocks.STONE_BRICKS.defaultBlockState());
            }
            case ANEMO -> {
                if (onOuterCurb) {
                    yield new FloorCell(Blocks.MOSSY_STONE_BRICKS.defaultBlockState(), Blocks.STONE_BRICKS.defaultBlockState());
                }
                double ang = Math.atan2(dz, dx);
                double spiral = (r * 0.55D - ang * 2.0D) % Math.PI;
                if (spiral < 0) {
                    spiral += Math.PI;
                }
                boolean windSwirl = r >= 2.2D && r <= 12.6D && Math.abs(spiral - 1.5D) < 0.30D;
                if (onInnerRing || onMidRing || windSwirl) {
                    BlockState glass = ((adx + adz) % 2 == 0 ? Blocks.STAINED_GLASS.cyan() : Blocks.STAINED_GLASS.lightBlue()).defaultBlockState();
                    yield new FloorCell(glass, Blocks.SEA_LANTERN.defaultBlockState());
                }
                BlockState stone = r < 7.0D
                        ? (((dx + dz) & 1) == 0 ? Blocks.CALCITE.defaultBlockState() : Blocks.SMOOTH_QUARTZ.defaultBlockState())
                        : (((dx * 5 + dz) & 3) == 0 ? Blocks.MOSSY_STONE_BRICKS.defaultBlockState() : Blocks.STONE_BRICKS.defaultBlockState());
                yield new FloorCell(stone, Blocks.STONE_BRICKS.defaultBlockState());
            }
            case GEO -> {
                if (onOuterCurb) {
                    yield new FloorCell(Blocks.GILDED_BLACKSTONE.defaultBlockState(), Blocks.SMOOTH_BASALT.defaultBlockState());
                }
                // 璃月岩之印：正方框嵌套 45 度斜菱形迷宫金纹
                int manhattan = adx + adz;
                boolean geoDiamond = (manhattan == 5 || manhattan == 10 || manhattan == 14)
                        || (Math.max(adx, adz) == 7 && r <= 10.5D);
                if (geoDiamond || onInnerRing) {
                    BlockState glass = ((adx + adz) % 2 == 0 ? Blocks.STAINED_GLASS.yellow() : Blocks.STAINED_GLASS.orange()).defaultBlockState();
                    yield new FloorCell(glass, Blocks.SHROOMLIGHT.defaultBlockState());
                }
                BlockState stone = ((dx + dz) & 1) == 0 ? Blocks.MUD_BRICKS.defaultBlockState() : Blocks.SMOOTH_SANDSTONE.defaultBlockState();
                yield new FloorCell(stone, Blocks.SANDSTONE.defaultBlockState());
            }
            case CRYO -> {
                if (onOuterCurb) {
                    yield new FloorCell(Blocks.POLISHED_DEEPSLATE.defaultBlockState(), Blocks.DEEPSLATE_BRICKS.defaultBlockState());
                }
                // 雪山八角大雪花冰晶法阵
                boolean chevron = (adx == 2 && adz >= 7 && adz <= 10) || (adz == 2 && adx >= 7 && adx <= 10);
                if (onInnerRing || onOrthoAxis || onDiagAxis || chevron) {
                    BlockState glass = ((adx + adz) % 2 == 0 ? Blocks.STAINED_GLASS.lightBlue() : Blocks.STAINED_GLASS.white()).defaultBlockState();
                    yield new FloorCell(glass, Blocks.SEA_LANTERN.defaultBlockState());
                }
                BlockState iceFloor = r < 8.5D
                        ? (((dx + dz) & 1) == 0 ? Blocks.CALCITE.defaultBlockState() : Blocks.PACKED_ICE.defaultBlockState())
                        : (((dx * 3 + dz) & 2) == 0 ? Blocks.PACKED_ICE.defaultBlockState() : Blocks.DEEPSLATE_TILES.defaultBlockState());
                yield new FloorCell(iceFloor, Blocks.PACKED_ICE.defaultBlockState());
            }
            case PYRO -> {
                if (onOuterCurb) {
                    yield new FloorCell(Blocks.POLISHED_BLACKSTONE.defaultBlockState(), Blocks.BLACKSTONE.defaultBlockState());
                }
                double ang = Math.atan2(dz, dx);
                double flame = (r * 0.52D + ang * 1.5D) % (Math.PI * 2.0D / 3.0D);
                if (flame < 0) {
                    flame += (Math.PI * 2.0D / 3.0D);
                }
                boolean flameVortex = r >= 2.2D && r <= 12.8D && Math.abs(flame - 1.0D) < 0.24D;
                if (onInnerRing || onMidRing || flameVortex) {
                    BlockState glass = (r < 6.5D ? Blocks.STAINED_GLASS.yellow()
                            : (((adx + adz) & 1) == 0 ? Blocks.STAINED_GLASS.orange() : Blocks.STAINED_GLASS.red())).defaultBlockState();
                    yield new FloorCell(glass, Blocks.SHROOMLIGHT.defaultBlockState());
                }
                BlockState basalt = ((dx + dz) & 1) == 0
                        ? Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState()
                        : Blocks.SMOOTH_BASALT.defaultBlockState();
                yield new FloorCell(basalt, Blocks.BLACKSTONE.defaultBlockState());
            }
            case HYDRO -> {
                if (onOuterCurb) {
                    yield new FloorCell(Blocks.DARK_PRISMARINE.defaultBlockState(), Blocks.PRISMARINE_BRICKS.defaultBlockState());
                }
                // 海祇岛水月池水镜涟漪：齐平含水上半砖 + 湛蓝发光涟漪环（行走如履平地且泛起真实水面波光！）
                if (onInnerRing || onMidRing || Math.abs(r - 12.0D) <= 0.52D) {
                    BlockState glass = ((adx + adz) & 1) == 0
                            ? Blocks.STAINED_GLASS.lightBlue().defaultBlockState()
                            : Blocks.STAINED_GLASS.cyan().defaultBlockState();
                    yield new FloorCell(glass, Blocks.SEA_LANTERN.defaultBlockState());
                }
                if ((r > 5.2D && r < 8.8D) && ((adx + adz) & 1) == 0) {
                    BlockState waterSlab = Blocks.PRISMARINE_BRICK_SLAB.defaultBlockState()
                            .setValue(SlabBlock.TYPE, SlabType.TOP)
                            .setValue(SlabBlock.WATERLOGGED, true);
                    yield new FloorCell(waterSlab, Blocks.PRISMARINE_BRICKS.defaultBlockState());
                }
                BlockState stone = ((dx + dz) & 1) == 0 ? Blocks.CALCITE.defaultBlockState() : Blocks.PRISMARINE_BRICKS.defaultBlockState();
                yield new FloorCell(stone, Blocks.PRISMARINE.defaultBlockState());
            }
            case DENDRO -> {
                if (onOuterCurb) {
                    yield new FloorCell(Blocks.MOSSY_STONE_BRICKS.defaultBlockState(), Blocks.MUD_BRICKS.defaultBlockState());
                }
                double ang = Math.atan2(dz, dx);
                double vine = (r * 0.55D - ang * 2.0D) % Math.PI;
                if (vine < 0) {
                    vine += Math.PI;
                }
                boolean floralSpiral = r >= 2.0D && r <= 12.6D && Math.abs(vine - 1.5D) < 0.28D;
                if (onInnerRing || onMidRing || floralSpiral) {
                    BlockState glass = ((adx + adz) & 1) == 0
                            ? Blocks.STAINED_GLASS.lime().defaultBlockState()
                            : Blocks.STAINED_GLASS.green().defaultBlockState();
                    yield new FloorCell(glass, Blocks.VERDANT_FROGLIGHT.defaultBlockState());
                }
                BlockState floor = ((dx * 7 + dz * 3) % 5 == 0)
                        ? Blocks.MOSS_BLOCK.defaultBlockState()
                        : (((dx + dz) & 1) == 0 ? Blocks.MUD_BRICKS.defaultBlockState() : Blocks.MOSSY_STONE_BRICKS.defaultBlockState());
                yield new FloorCell(floor, Blocks.PACKED_MUD.defaultBlockState());
            }
        };
    }

    private static BlockState pickFoundationBlock(HypostasisElement el, int wx, int wz) {
        boolean alt = ((wx + wz) & 1) == 0;
        return switch (el) {
            case ELECTRO -> alt ? Blocks.ANDESITE.defaultBlockState() : Blocks.DEEPSLATE.defaultBlockState();
            case ANEMO -> alt ? Blocks.STONE.defaultBlockState() : Blocks.MOSSY_COBBLESTONE.defaultBlockState();
            case GEO -> alt ? Blocks.SANDSTONE.defaultBlockState() : Blocks.SMOOTH_BASALT.defaultBlockState();
            case CRYO -> alt ? Blocks.DEEPSLATE_BRICKS.defaultBlockState() : Blocks.PACKED_ICE.defaultBlockState();
            case PYRO -> alt ? Blocks.BLACKSTONE.defaultBlockState() : Blocks.SMOOTH_BASALT.defaultBlockState();
            case HYDRO -> alt ? Blocks.PRISMARINE.defaultBlockState() : Blocks.STONE_BRICKS.defaultBlockState();
            case DENDRO -> alt ? Blocks.RED_SANDSTONE.defaultBlockState() : Blocks.TERRACOTTA.defaultBlockState();
        };
    }

    private static void buildCoastalOuterColumn(WorldGenLevel level, BoundingBox sliceBox, BlockPos.MutableBlockPos mpos,
                                                HypostasisElement el, int wx, int cy, int wz, double r) {
        if (r <= 16.0D) {
            // 岛屿边缘滩岸
            BlockState shore = switch (el) {
                case GEO -> Blocks.SAND.defaultBlockState();
                case PYRO -> ((wx + wz) & 1) == 0 ? Blocks.BLACKSTONE.defaultBlockState() : Blocks.MAGMA_BLOCK.defaultBlockState();
                default -> Blocks.PRISMARINE_BRICKS.defaultBlockState();
            };
            setIfInSlice(level, sliceBox, mpos.set(wx, cy - 1, wz), shore);
            setIfInSlice(level, sliceBox, mpos.set(wx, cy, wz), shore);
        } else if (r <= 21.6D) {
            // 环岛天然浅水海域（无相之火玩家可直接舀水或引诱；无相之水养活珊瑚礁；无相之岩呈现孤云阁浅海！）
            BlockState seabed = switch (el) {
                case GEO -> Blocks.SAND.defaultBlockState();
                case PYRO -> Blocks.SMOOTH_BASALT.defaultBlockState();
                default -> ((wx * 3 + wz * 5) % 9 == 0 ? Blocks.SEA_LANTERN : Blocks.SAND).defaultBlockState();
            };
            setIfInSlice(level, sliceBox, mpos.set(wx, cy - 2, wz), seabed);
            setIfInSlice(level, sliceBox, mpos.set(wx, cy - 1, wz), Blocks.WATER.defaultBlockState());
            if (el == HypostasisElement.HYDRO && r >= 20.2D) {
                // 水月池外圈环绕环形遗迹石阶堤岸
                setIfInSlice(level, sliceBox, mpos.set(wx, cy, wz), Blocks.MOSSY_STONE_BRICKS.defaultBlockState());
                setIfInSlice(level, sliceBox, mpos.set(wx, cy + 1, wz), Blocks.STONE_BRICK_SLAB.defaultBlockState());
            } else {
                setIfInSlice(level, sliceBox, mpos.set(wx, cy, wz), Blocks.WATER.defaultBlockState());
            }
        }
    }

    private static void buildLandOuterColumn(WorldGenLevel level, BoundingBox sliceBox, BlockPos.MutableBlockPos mpos,
                                             HypostasisElement el, int wx, int cy, int wz, double r) {
        if (r > 21.8D) {
            return;
        }
        BlockState rim = switch (el) {
            case ELECTRO -> ((wx + wz) % 3 == 0) ? Blocks.TUFF.defaultBlockState() : Blocks.GRASS_BLOCK.defaultBlockState();
            case ANEMO -> ((wx * 3 + wz) % 4 == 0) ? Blocks.MOSS_BLOCK.defaultBlockState() : Blocks.GRASS_BLOCK.defaultBlockState();
            case CRYO -> ((wx + wz) % 3 == 0) ? Blocks.POWDER_SNOW.defaultBlockState() : Blocks.SNOW_BLOCK.defaultBlockState();
            default -> ((wx * 5 + wz) % 4 == 0) ? Blocks.COARSE_DIRT.defaultBlockState() : Blocks.MOSS_BLOCK.defaultBlockState();
        };
        setIfInSlice(level, sliceBox, mpos.set(wx, cy - 1, wz), pickFoundationBlock(el, wx, wz));
        setIfInSlice(level, sliceBox, mpos.set(wx, cy, wz), rim);
        if (el == HypostasisElement.ANEMO && r >= 16.5D && r <= 20.5D && ((wx * 11 + wz * 7) & 7) == 0) {
            BlockState flower = ((wx + wz) & 1) == 0 ? Blocks.OXEYE_DAISY.defaultBlockState() : Blocks.DANDELION.defaultBlockState();
            setIfInSlice(level, sliceBox, mpos.set(wx, cy + 1, wz), flower);
        } else if (el == HypostasisElement.CRYO && r >= 16.5D && ((wx + wz) & 1) == 0) {
            setIfInSlice(level, sliceBox, mpos.set(wx, cy + 1, wz), Blocks.SNOW.defaultBlockState());
        }
    }

    // 须弥下风蚀地红砂岩天窗地下石窟穹顶与阳光天井构建
    private static void buildDendroGrottoColumn(WorldGenLevel level, BoundingBox sliceBox, BlockPos.MutableBlockPos mpos,
                                               int wx, int cy, int wz, double r) {
        for (int dy = 1; dy <= 19; dy++) {
            // 抛物线拱形穹顶半径：底部 r=21.5 向上收拢，顶部 dy=17..19 留出 r=7.5 的阳光采光天井！
            double domeInnerR = 20.5D - (dy * dy) * 0.042D;
            double domeOuterR = domeInnerR + 2.4D;
            if (r < domeInnerR || (dy >= 16 && r <= 7.8D)) {
                setIfInSlice(level, sliceBox, mpos.set(wx, cy + dy, wz), Blocks.AIR.defaultBlockState());
            } else if (r <= domeOuterR && r <= 22.8D) {
                BlockState layerRock = switch (dy % 5) {
                    case 0 -> Blocks.SMOOTH_RED_SANDSTONE.defaultBlockState();
                    case 1 -> Blocks.TERRACOTTA.defaultBlockState();
                    case 2 -> Blocks.DYED_TERRACOTTA.orange().defaultBlockState();
                    case 3 -> Blocks.RED_SANDSTONE.defaultBlockState();
                    default -> Blocks.DYED_TERRACOTTA.brown().defaultBlockState();
                };
                setIfInSlice(level, sliceBox, mpos.set(wx, cy + dy, wz), layerRock);
            }
        }
    }

    // ==================== 七大场地标志性外圈纪念碑与机制设施 ====================

    // 1. 无相之雷 · 誓言岬：8 根残破古石柱 + 两侧斜倾誓言岬灰岩峭壁 + 野生电气紫晶簇
    private static void placeElectroMonuments(WorldGenLevel level, BoundingBox sliceBox, int cx, int cy, int cz) {
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 8; i++) {
            double ang = (Math.PI * 2.0D * i) / 8.0D + 0.2D;
            int px = cx + Mth.floor(Math.cos(ang) * 15.8D);
            int pz = cz + Mth.floor(Math.sin(ang) * 15.8D);
            int h = 3 + (i % 3) * 2;
            for (int y = 1; y <= h; y++) {
                BlockState st = (y == h) ? Blocks.CHISELED_STONE_BRICKS.defaultBlockState()
                        : (y % 2 == 0 ? Blocks.STONE_BRICKS.defaultBlockState() : Blocks.CRACKED_STONE_BRICKS.defaultBlockState());
                setIfInSlice(level, sliceBox, mp.set(px, cy + y, pz), st);
            }
            if (i % 2 == 0) {
                setIfInSlice(level, sliceBox, mp.set(px, cy + 1, pz + (pz >= cz ? -1 : 1)), Blocks.BUDDING_AMETHYST.defaultBlockState());
                setIfInSlice(level, sliceBox, mp.set(px, cy + 2, pz + (pz >= cz ? -1 : 1)),
                        Blocks.AMETHYST_CLUSTER.defaultBlockState().setValue(AmethystClusterBlock.FACING, Direction.UP));
            }
        }
        // 誓言岬标志性斜倾灰岩海角悬崖岩块
        for (int side : new int[]{-1, 1}) {
            for (int h = 1; h <= 8; h++) {
                int rx = cx + side * (17 + h / 2);
                int rz = cz - 4 + h / 2;
                for (int ox = -1; ox <= 1; ox++) {
                    for (int oz = -1; oz <= 1; oz++) {
                        setIfInSlice(level, sliceBox, mp.set(rx + ox, cy + h, rz + oz),
                                (h % 2 == 0 ? Blocks.ANDESITE : Blocks.TUFF).defaultBlockState());
                    }
                }
            }
        }
    }

    // 2. 无相之风 · 望风山地：8 座蒙德古典石英凹槽断柱与残破石拱梁
    private static void placeAnemoMonuments(WorldGenLevel level, BoundingBox sliceBox, int cx, int cy, int cz) {
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 8; i++) {
            double ang = (Math.PI * 2.0D * i) / 8.0D;
            int px = cx + (int) Math.round(Math.cos(ang) * 15.8D);
            int pz = cz + (int) Math.round(Math.sin(ang) * 15.8D);
            int h = (i % 2 == 0) ? 6 : 4;
            setIfInSlice(level, sliceBox, mp.set(px, cy + 1, pz), Blocks.MOSSY_STONE_BRICKS.defaultBlockState());
            for (int y = 2; y <= h; y++) {
                setIfInSlice(level, sliceBox, mp.set(px, cy + y, pz), Blocks.QUARTZ_PILLAR.defaultBlockState());
            }
            setIfInSlice(level, sliceBox, mp.set(px, cy + h + 1, pz), Blocks.SMOOTH_QUARTZ_SLAB.defaultBlockState());
        }
    }

    // 3. 无相之岩 · 孤云阁：6 根从外圈浅海斜插向天空的巨型六棱玄武岩岩枪 + 石珀金晶矿簇
    private static void placeGeoGuyunSpears(WorldGenLevel level, BoundingBox sliceBox, int cx, int cy, int cz) {
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 6; i++) {
            double ang = (Math.PI * 2.0D * i) / 6.0D + 0.35D;
            double dirX = Math.cos(ang);
            double dirZ = Math.sin(ang);
            int totalH = 11 + (i % 2) * 3;
            for (int y = -1; y <= totalH; y++) {
                double lean = 17.2D + y * 0.34D;
                int sx = cx + Mth.floor(dirX * lean);
                int sz = cz + Mth.floor(dirZ * lean);
                int radius = y < 4 ? 1 : 0;
                for (int ox = -radius; ox <= radius; ox++) {
                    for (int oz = -radius; oz <= radius; oz++) {
                        if (Math.abs(ox) + Math.abs(oz) <= 1 || y < 2) {
                            BlockState rock = (y == totalH || (y + i) % 4 == 0)
                                    ? Blocks.BLACKSTONE.defaultBlockState()
                                    : Blocks.SMOOTH_BASALT.defaultBlockState();
                            setIfInSlice(level, sliceBox, mp.set(sx + ox, cy + y, sz + oz), rock);
                        }
                    }
                }
            }
            // 岩枪根部生长发光璃月石珀（粗金块 + 菌光体）
            int gx = cx + Mth.floor(dirX * 15.6D);
            int gz = cz + Mth.floor(dirZ * 15.6D);
            setIfInSlice(level, sliceBox, mp.set(gx, cy + 1, gz), Blocks.RAW_GOLD_BLOCK.defaultBlockState());
            setIfInSlice(level, sliceBox, mp.set(gx, cy + 2, gz), Blocks.STAINED_GLASS.yellow().defaultBlockState());
        }
    }

    // 4. 无相之冰 · 龙脊雪山：4 座常燃防雪「遗迹之烛」取暖火盆柱（靠近可消退严寒！）+ 4 段芬德尼尔覆雪断墙
    private static void placeCryoDragonspineBraziers(WorldGenLevel level, BoundingBox sliceBox, int cx, int cy, int cz) {
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        // 4 座对角线「遗迹之烛」取暖机关柱（使用精确整数对称偏移，避免浮点向下取整导致左右偏差 1 格）
        int[][] diagDirs = {{1, 1}, {-1, 1}, {-1, -1}, {1, -1}};
        for (int[] d : diagDirs) {
            int bx = cx + d[0] * 11;
            int bz = cz + d[1] * 11;
            setIfInSlice(level, sliceBox, mp.set(bx, cy + 1, bz), Blocks.CHISELED_DEEPSLATE.defaultBlockState());
            setIfInSlice(level, sliceBox, mp.set(bx, cy + 2, bz),
                    Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, true).setValue(CampfireBlock.SIGNAL_FIRE, false));
            // 顶部镂空石檐遮挡风雪保证篝火永不熄灭
            setIfInSlice(level, sliceBox, mp.set(bx, cy + 4, bz), Blocks.DEEPSLATE_TILE_SLAB.defaultBlockState());
        }
        // 4 段正方向芬德尼尔古国覆雪深板岩残垣（使用精确整数方向向量，彻底避免 cos(3π/2)=-1.8e-16 经 floor 变为 -1 导致墙体歪斜 45°）
        int[][] cardinalDirs = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};
        for (int[] d : cardinalDirs) {
            int wx = cx + d[0] * 18;
            int wz = cz + d[1] * 18;
            int tx = -d[1];
            int tz = d[0];
            for (int s = -3; s <= 3; s++) {
                int h = 5 - Math.abs(s);
                for (int y = 1; y <= h; y++) {
                    setIfInSlice(level, sliceBox, mp.set(wx + tx * s, cy + y, wz + tz * s),
                            (y == h ? Blocks.SNOW_BLOCK : Blocks.DEEPSLATE_BRICKS).defaultBlockState());
                }
            }
        }
    }

    // 5. 无相之火 · 神无冢孤岛：4 座黑石烈焰火炬碑 + 外圈焦黑火山熔岩礁石
    private static void placePyroVolcanicMonuments(WorldGenLevel level, BoundingBox sliceBox, int cx, int cy, int cz) {
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        int[][] diagDirs = {{1, 1}, {-1, 1}, {-1, -1}, {1, -1}};
        for (int[] d : diagDirs) {
            int px = cx + d[0] * 11;
            int pz = cz + d[1] * 11;
            setIfInSlice(level, sliceBox, mp.set(px, cy + 1, pz), Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState());
            setIfInSlice(level, sliceBox, mp.set(px, cy + 2, pz), Blocks.CHISELED_POLISHED_BLACKSTONE.defaultBlockState());
            setIfInSlice(level, sliceBox, mp.set(px, cy + 3, pz), Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, true));
        }
        for (int i = 0; i < 6; i++) {
            double ang = (Math.PI * 2.0D * i) / 6.0D;
            int rx = cx + (int) Math.round(Math.cos(ang) * 15.6D);
            int rz = cz + (int) Math.round(Math.sin(ang) * 15.6D);
            setIfInSlice(level, sliceBox, mp.set(rx, cy + 1, rz), Blocks.BLACKSTONE.defaultBlockState());
            setIfInSlice(level, sliceBox, mp.set(rx, cy + 2, rz), Blocks.SMOOTH_BASALT.defaultBlockState());
        }
    }

    // 6. 无相之水 · 海祇岛水月池：6 座海晶灯断柱 + 浸润在环岛浅池中的鲜活粉蓝珊瑚簇
    private static void placeHydroWatatsumiCorals(WorldGenLevel level, BoundingBox sliceBox, int cx, int cy, int cz) {
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        BlockState[] corals = {
                Blocks.BRAIN_CORAL_BLOCK.defaultBlockState(),
                Blocks.TUBE_CORAL_BLOCK.defaultBlockState(),
                Blocks.BUBBLE_CORAL_BLOCK.defaultBlockState(),
        };
        for (int i = 0; i < 6; i++) {
            double ang = (Math.PI * 2.0D * i) / 6.0D;
            int px = cx + (int) Math.round(Math.cos(ang) * 20.5D);
            int pz = cz + (int) Math.round(Math.sin(ang) * 20.5D);
            int h = 3 + (i % 2) * 2;
            for (int y = 1; y <= h; y++) {
                setIfInSlice(level, sliceBox, mp.set(px, cy + y, pz), Blocks.MOSSY_STONE_BRICKS.defaultBlockState());
            }
            setIfInSlice(level, sliceBox, mp.set(px, cy + h + 1, pz), Blocks.SEA_LANTERN.defaultBlockState());

            // 浅水环池内的海祇岛粉蓝珊瑚礁簇与发光海泡菜（全浸于水层 cy-1..cy，四邻皆水永远鲜活不枯死！）
            double cAng = ang + 0.52D;
            int rx = cx + Mth.floor(Math.cos(cAng) * 18.0D);
            int rz = cz + Mth.floor(Math.sin(cAng) * 18.0D);
            BlockState coral = corals[i % corals.length];
            BlockState subCoral = corals[(i + 1) % corals.length];
            setIfInSlice(level, sliceBox, mp.set(rx, cy - 1, rz), coral);
            setIfInSlice(level, sliceBox, mp.set(rx, cy, rz),
                    Blocks.SEA_PICKLE.defaultBlockState()
                            .setValue(SeaPickleBlock.PICKLES, 3)
                            .setValue(SeaPickleBlock.WATERLOGGED, true));
            setIfInSlice(level, sliceBox, mp.set(rx + 1, cy - 1, rz), subCoral);
            setIfInSlice(level, sliceBox, mp.set(rx - 1, cy - 1, rz), coral);
            setIfInSlice(level, sliceBox, mp.set(rx, cy - 1, rz + 1), subCoral);
        }
    }

    // 7. 无相之草 · 须弥下风蚀地石窟：6 束攀援穹顶的巨型古树盘根 + 垂落发光浆果藤蔓
    private static void placeDendroCavernRoots(WorldGenLevel level, BoundingBox sliceBox, int cx, int cy, int cz) {
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 6; i++) {
            double ang = (Math.PI * 2.0D * i) / 6.0D + 0.25D;
            double dx = Math.cos(ang);
            double dz = Math.sin(ang);
            for (int y = 1; y <= 13; y++) {
                double rad = 18.5D - y * 0.28D;
                int rx = cx + Mth.floor(dx * rad);
                int rz = cz + Mth.floor(dz * rad);
                BlockState root = (y % 3 == 0) ? Blocks.JUNGLE_WOOD.defaultBlockState() : Blocks.MANGROVE_ROOTS.defaultBlockState();
                setIfInSlice(level, sliceBox, mp.set(rx, cy + y, rz), root);
            }
            // 穹顶垂落的发光洞穴藤蔓
            int vx = cx + Mth.floor(dx * 13.5D);
            int vz = cz + Mth.floor(dz * 13.5D);
            setIfInSlice(level, sliceBox, mp.set(vx, cy + 15, vz), Blocks.MOSS_BLOCK.defaultBlockState());
            setIfInSlice(level, sliceBox, mp.set(vx, cy + 14, vz), Blocks.CAVE_VINES_PLANT.defaultBlockState());
            setIfInSlice(level, sliceBox, mp.set(vx, cy + 13, vz),
                    Blocks.CAVE_VINES.defaultBlockState().setValue(CaveVines.BERRIES, true));
        }
    }

    private static void setIfInSlice(WorldGenLevel level, BoundingBox sliceBox, BlockPos pos, BlockState state) {
        if (sliceBox.isInside(pos)) {
            level.setBlock(pos, state, Block.UPDATE_CLIENTS);
        }
    }

    private HypostasisArenaBuilder() {
    }
}
