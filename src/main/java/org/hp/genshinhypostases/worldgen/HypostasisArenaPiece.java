package org.hp.genshinhypostases.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import org.hp.genshinhypostases.HypostasisElement;
import org.hp.genshinhypostases.ModRegistry;

// 无相战斗场地世界生成结构切片组件（StructurePiece）：在每个区块生成阶段只写入属于当前 chunkBox 范围内的方块。
public final class HypostasisArenaPiece extends StructurePiece {
    private final BlockPos center;
    private final HypostasisElement element;

    public HypostasisArenaPiece(BlockPos center, HypostasisElement element) {
        super(ModRegistry.HYPOSTASIS_ARENA_PIECE.get(), 0, HypostasisArenaBuilder.createFullArenaBox(center));
        this.center = center;
        this.element = element;
    }

    public HypostasisArenaPiece(StructurePieceSerializationContext context, CompoundTag tag) {
        super(ModRegistry.HYPOSTASIS_ARENA_PIECE.get(), tag);
        this.center = new BlockPos(tag.getIntOr("CenterX", 0), tag.getIntOr("CenterY", 64), tag.getIntOr("CenterZ", 0));
        this.element = HypostasisElement.byOrdinal(tag.getIntOr("ElementOrd", 0));
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        tag.putInt("CenterX", this.center.getX());
        tag.putInt("CenterY", this.center.getY());
        tag.putInt("CenterZ", this.center.getZ());
        tag.putInt("ElementOrd", this.element.ordinal());
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structureManager, ChunkGenerator generator,
                            RandomSource random, BoundingBox chunkBox, ChunkPos chunkPos, BlockPos pos) {
        HypostasisArenaBuilder.generateArenaSlice(level, this.center, this.element, chunkBox, random, false);
    }
}
