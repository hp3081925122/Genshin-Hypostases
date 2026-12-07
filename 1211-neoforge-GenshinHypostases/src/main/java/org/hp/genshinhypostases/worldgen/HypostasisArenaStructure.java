package org.hp.genshinhypostases.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import org.hp.genshinhypostases.HypostasisElement;
import org.hp.genshinhypostases.ModRegistry;

// 七大无相专属场地原版世界生成结构（支持自然群系分布与 /locate structure genshin_hypostases:<element>_arena 精准定位）。
public final class HypostasisArenaStructure extends Structure {
    public static final MapCodec<HypostasisArenaStructure> CODEC = RecordCodecBuilder.mapCodec(inst -> inst.group(
            settingsCodec(inst),
            Codec.STRING.fieldOf("element").forGetter(s -> s.element.id)
    ).apply(inst, (settings, elId) -> new HypostasisArenaStructure(settings, parseElementId(elId))));

    private final HypostasisElement element;

    public HypostasisArenaStructure(StructureSettings settings, HypostasisElement element) {
        super(settings);
        this.element = element;
    }

    private static HypostasisElement parseElementId(String id) {
        for (HypostasisElement el : HypostasisElement.values()) {
            if (el.id.equalsIgnoreCase(id)) {
                return el;
            }
        }
        return HypostasisElement.ELECTRO;
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        ChunkPos chunkPos = context.chunkPos();
        int cx = chunkPos.getMiddleBlockX();
        int cz = chunkPos.getMiddleBlockZ();
        int seaLevel = context.chunkGenerator().getSeaLevel();
        int surfaceY = context.chunkGenerator().getFirstOccupiedHeight(
                cx, cz, Heightmap.Types.WORLD_SURFACE_WG, context.heightAccessor(), context.randomState());
        int oceanFloorY = context.chunkGenerator().getFirstOccupiedHeight(
                cx, cz, Heightmap.Types.OCEAN_FLOOR_WG, context.heightAccessor(), context.randomState());

        int targetY;
        if (this.element == HypostasisElement.GEO
                || this.element == HypostasisElement.PYRO
                || this.element == HypostasisElement.HYDRO) {
            // 孤云阁、神无冢海岛、海祇岛水月池：锚定在海平面高度，形成环海浅滩祭坛
            if (surfaceY > seaLevel + 12) {
                return Optional.empty();
            }
            targetY = Math.max(seaLevel, oceanFloorY);
        } else if (this.element == HypostasisElement.DENDRO) {
            // 须弥下风蚀地地下石窟：圆盘下沉至沙漠地表以下 14 格，穹顶天窗正好露出红砂地表采光！
            if (oceanFloorY < seaLevel - 1) {
                return Optional.empty();
            }
            targetY = Math.max(context.heightAccessor().getMinBuildHeight() + 20, surfaceY - 14);
        } else {
            // 誓言岬、望风山地、龙脊雪山：仅在陆地表面生成，过滤掉海洋水体与极端陡崖
            if (oceanFloorY < seaLevel || surfaceY > context.heightAccessor().getMaxBuildHeight() - 28) {
                return Optional.empty();
            }
            int hN = context.chunkGenerator().getFirstOccupiedHeight(cx, cz - 12, Heightmap.Types.WORLD_SURFACE_WG, context.heightAccessor(), context.randomState());
            int hS = context.chunkGenerator().getFirstOccupiedHeight(cx, cz + 12, Heightmap.Types.WORLD_SURFACE_WG, context.heightAccessor(), context.randomState());
            if (Math.abs(hN - hS) > 14) {
                return Optional.empty();
            }
            targetY = surfaceY;
        }

        BlockPos center = new BlockPos(cx, targetY, cz);
        return Optional.of(new GenerationStub(center, builder ->
                builder.addPiece(new HypostasisArenaPiece(center, this.element))));
    }

    @Override
    public StructureType<?> type() {
        return ModRegistry.HYPOSTASIS_ARENA_STRUCTURE.get();
    }
}
