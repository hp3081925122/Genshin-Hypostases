package org.hp.genshinhypostases.block;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.hp.genshinhypostases.GenshinHypostasesConfig;
import org.hp.genshinhypostases.HypostasisElement;
import org.hp.genshinhypostases.ModRegistry;
import org.hp.genshinhypostases.entity.AbstractHypostasisEntity;
import org.hp.genshinhypostases.entity.sub.HypostasisFxEntity;
import org.hp.genshinhypostases.item.ElementalResonatorItem;
import org.hp.genshinhypostases.item.HypostasisTrophyItem;
import org.jetbrains.annotations.Nullable;

// 无相场地中央「无相地脉复苏基座」方块实体：
// 负责自然场地玩家首次靠近自动唤醒镇守无相，以及击败后冷却/触媒重复召唤刷取突破素材。
public final class HypostasisAltarBlockEntity extends BlockEntity {
    private HypostasisElement element = HypostasisElement.ELECTRO;
    private boolean initialGuardianSpawned = false;
    private long nextRespawnGameTime = 0L;

    public HypostasisAltarBlockEntity(BlockPos pos, BlockState blockState) {
        super(ModRegistry.HYPOSTASIS_ALTAR_BE.get(), pos, blockState);
    }

    public HypostasisElement getElement() {
        return this.element;
    }

    public void configure(HypostasisElement element, boolean initialAlreadySpawned) {
        this.element = element;
        this.initialGuardianSpawned = initialAlreadySpawned;
        setChanged();
        if (this.level != null && !this.level.isClientSide) {
            this.level.sendBlockUpdated(this.worldPosition, getBlockState(), getBlockState(), Block.UPDATE_ALL);
        }
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, HypostasisAltarBlockEntity be) {
        if (!(level instanceof ServerLevel sl) || sl.getGameTime() % 20L != 0L) {
            return;
        }
        if (!be.initialGuardianSpawned && GenshinHypostasesConfig.ARENA_INITIAL_GUARDIAN_SPAWN.get()) {
            Player nearby = sl.getNearestPlayer(pos.getX() + 0.5D, pos.getY() + 1.0D, pos.getZ() + 0.5D, 24.0D,
                    e -> e instanceof Player p && p.isAlive() && !p.isSpectator());
            if (nearby != null) {
                be.initialGuardianSpawned = true;
                be.setChanged();
                if (!be.hasActiveBossNearby(sl)) {
                    be.spawnArenaBoss(sl);
                }
            }
        }
    }

    public boolean hasActiveBossNearby(ServerLevel level) {
        AABB search = new AABB(this.worldPosition).inflate(32.0D, 18.0D, 32.0D);
        List<AbstractHypostasisEntity> list = level.getEntitiesOfClass(AbstractHypostasisEntity.class, search, AbstractHypostasisEntity::isAlive);
        return !list.isEmpty();
    }

    public void tryPlayerSummon(ServerLevel level, Player player, ItemStack held) {
        if (hasActiveBossNearby(level)) {
            player.displayClientMessage(Component.translatable("message.genshin_hypostases.altar_boss_active")
                    .withStyle(this.element.chatColor), true);
            return;
        }

        boolean catalyst = held.is(Items.AMETHYST_SHARD)
                || held.getItem() instanceof ElementalResonatorItem
                || held.getItem() instanceof HypostasisTrophyItem;
        long now = level.getGameTime();
        if (!player.isCreative() && !catalyst && now < this.nextRespawnGameTime) {
            long secLeft = Math.max(1L, (this.nextRespawnGameTime - now + 19L) / 20L);
            player.displayClientMessage(Component.translatable("message.genshin_hypostases.altar_cooldown", secLeft)
                    .withStyle(this.element.chatColor), true);
            return;
        }

        if (!player.getAbilities().instabuild && held.is(Items.AMETHYST_SHARD) && now < this.nextRespawnGameTime) {
            held.shrink(1);
        }

        this.initialGuardianSpawned = true;
        this.nextRespawnGameTime = now + GenshinHypostasesConfig.ARENA_RESPAWN_COOLDOWN_SECONDS.get() * 20L;
        setChanged();

        AbstractHypostasisEntity spawned = spawnArenaBoss(level);
        if (spawned != null) {
            player.displayClientMessage(Component.translatable("message.genshin_hypostases.altar_summoned", spawned.getDisplayName())
                    .withStyle(this.element.chatColor), true);
        }
    }

    @Nullable
    public AbstractHypostasisEntity spawnArenaBoss(ServerLevel level) {
        EntityType<? extends AbstractHypostasisEntity> type = resolveBossType(this.element);
        AbstractHypostasisEntity boss = type.create(level);
        if (boss == null) {
            return null;
        }
        double sx = this.worldPosition.getX() + 0.5D;
        double sy = this.worldPosition.getY() + 1.05D;
        double sz = this.worldPosition.getZ() + 0.5D;
        boss.moveTo(sx, sy, sz, level.random.nextFloat() * 360.0F, 0.0F);
        boss.finalizeSpawn(level, level.getCurrentDifficultyAt(this.worldPosition), MobSpawnType.STRUCTURE, null);
        boss.setPersistenceRequired();
        boss.setArenaHomePos(this.worldPosition.above());
        level.addFreshEntity(boss);

        level.playSound(null, sx, sy, sz, SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 1.4F, 1.1F);
        HypostasisFxEntity.spawnBurst(level, this.element, new Vec3(sx, sy + 1.1D, sz), 2.1F);
        return boss;
    }

    public static EntityType<? extends AbstractHypostasisEntity> resolveBossType(HypostasisElement el) {
        return switch (el) {
            case ELECTRO -> ModRegistry.ELECTRO_HYPOSTASIS.get();
            case ANEMO -> ModRegistry.ANEMO_HYPOSTASIS.get();
            case GEO -> ModRegistry.GEO_HYPOSTASIS.get();
            case CRYO -> ModRegistry.CRYO_HYPOSTASIS.get();
            case PYRO -> ModRegistry.PYRO_HYPOSTASIS.get();
            case HYDRO -> ModRegistry.HYDRO_HYPOSTASIS.get();
            case DENDRO -> ModRegistry.DENDRO_HYPOSTASIS.get();
        };
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("ElementOrd", this.element.ordinal());
        tag.putBoolean("InitialGuardianSpawned", this.initialGuardianSpawned);
        tag.putLong("NextRespawnGameTime", this.nextRespawnGameTime);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        this.element = HypostasisElement.byOrdinal(tag.getInt("ElementOrd"));
        this.initialGuardianSpawned = tag.getBoolean("InitialGuardianSpawned");
        this.nextRespawnGameTime = tag.getLong("NextRespawnGameTime");
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        saveAdditional(tag, registries);
        return tag;
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
