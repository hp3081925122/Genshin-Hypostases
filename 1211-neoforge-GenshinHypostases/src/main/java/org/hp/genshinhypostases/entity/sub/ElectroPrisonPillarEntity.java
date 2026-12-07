package org.hp.genshinhypostases.entity.sub;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import org.hp.genshinhypostases.entity.AbstractHypostasisEntity;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

// 无相之雷「划地为牢」八方创生雷柱子实体。
public final class ElectroPrisonPillarEntity extends Entity implements GeoEntity {
    private static final RawAnimation ANIM_SEQ = RawAnimation.begin()
            .thenPlay("animation.electro_pillar.emerge")
            .thenLoop("animation.electro_pillar.idle");

    private static final EntityDataAccessor<Integer> OWNER_ID =
            SynchedEntityData.defineId(ElectroPrisonPillarEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> PILLAR_INDEX =
            SynchedEntityData.defineId(ElectroPrisonPillarEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> MAX_LIFE =
            SynchedEntityData.defineId(ElectroPrisonPillarEntity.class, EntityDataSerializers.INT);

    private final AnimatableInstanceCache animCache = GeckoLibUtil.createInstanceCache(this);

    public ElectroPrisonPillarEntity(EntityType<? extends ElectroPrisonPillarEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(OWNER_ID, -1);
        builder.define(PILLAR_INDEX, 0);
        builder.define(MAX_LIFE, 100);
    }

    public void setup(int ownerId, int index, int lifeTicks) {
        this.entityData.set(OWNER_ID, ownerId);
        this.entityData.set(PILLAR_INDEX, index);
        this.entityData.set(MAX_LIFE, lifeTicks);
    }

    public int getOwnerId() {
        return this.entityData.get(OWNER_ID);
    }

    public int getPillarIndex() {
        return this.entityData.get(PILLAR_INDEX);
    }

    @Override
    public void tick() {
        super.tick();
        if (this.tickCount == 7 && !this.level().isClientSide) {
            this.playSound(SoundEvents.ANVIL_LAND, 0.55F, 0.75F);
        }
        if (!this.level().isClientSide) {
            Entity owner = this.level().getEntity(getOwnerId());
            if (this.tickCount >= this.entityData.get(MAX_LIFE) || !(owner instanceof AbstractHypostasisEntity b) || !b.isAlive()) {
                this.discard();
            }
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag compound) {
        this.entityData.set(OWNER_ID, compound.getInt("OwnerId"));
        this.entityData.set(PILLAR_INDEX, compound.getInt("PillarIndex"));
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag compound) {
        compound.putInt("OwnerId", getOwnerId());
        compound.putInt("PillarIndex", getPillarIndex());
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "main", 0, s -> s.setAndContinue(ANIM_SEQ)));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.animCache;
    }
}
