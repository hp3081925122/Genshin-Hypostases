package org.hp.genshinhypostases.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.hp.genshinhypostases.ModRegistry;
import org.hp.genshinhypostases.entity.sub.HypostasisFxEntity;
import org.jetbrains.annotations.Nullable;

// 无相场地中央「无相地脉复苏基座」方块：齐平镶嵌在七大无相圆盘祭坛正中心，支持玩家右键反复唤醒对应无相 Boss。
public final class HypostasisAltarBlock extends BaseEntityBlock {
    public static final MapCodec<HypostasisAltarBlock> CODEC = simpleCodec(HypostasisAltarBlock::new);

    public HypostasisAltarBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new HypostasisAltarBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> blockEntityType) {
        if (level.isClientSide) {
            return null;
        }
        return createTickerHelper(blockEntityType, ModRegistry.HYPOSTASIS_ALTAR_BE.get(), HypostasisAltarBlockEntity::serverTick);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hitResult) {
        if (!level.isClientSide && level instanceof ServerLevel sl
                && level.getBlockEntity(pos) instanceof HypostasisAltarBlockEntity altar) {
            altar.tryPlayerSummon(sl, player, stack);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hitResult) {
        if (!level.isClientSide && level instanceof ServerLevel sl
                && level.getBlockEntity(pos) instanceof HypostasisAltarBlockEntity altar) {
            altar.tryPlayerSummon(sl, player, ItemStack.EMPTY);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (random.nextInt(2) != 0) {
            return;
        }
        ParticleOptions particle = ParticleTypes.END_ROD;
        if (level.getBlockEntity(pos) instanceof HypostasisAltarBlockEntity altar) {
            particle = switch (altar.getElement()) {
                case ELECTRO -> ParticleTypes.PORTAL;
                case ANEMO -> HypostasisFxEntity.ANEMO_WIND_DUST;
                case GEO -> HypostasisFxEntity.GEO_GOLD_DUST;
                case CRYO -> ParticleTypes.SNOWFLAKE;
                case PYRO -> ParticleTypes.FLAME;
                case HYDRO -> ParticleTypes.SPLASH;
                case DENDRO -> ParticleTypes.HAPPY_VILLAGER;
            };
        }
        double px = pos.getX() + 0.2D + random.nextDouble() * 0.6D;
        double py = pos.getY() + 1.05D + random.nextDouble() * 0.35D;
        double pz = pos.getZ() + 0.2D + random.nextDouble() * 0.6D;
        level.addParticle(particle, px, py, pz, 0.0D, 0.03D, 0.0D);
        if (random.nextInt(3) == 0) {
            level.addParticle(ParticleTypes.END_ROD, pos.getX() + 0.5D, pos.getY() + 1.15D, pos.getZ() + 0.5D,
                    (random.nextDouble() - 0.5D) * 0.03D, 0.04D, (random.nextDouble() - 0.5D) * 0.03D);
        }
    }
}
