package org.hp.genshinhypostases.entity.sub;

import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.hp.genshinhypostases.HypostasisElement;
import org.hp.genshinhypostases.ModRegistry;
import org.hp.genshinhypostases.entity.AbstractHypostasisEntity;
import org.hp.genshinhypostases.entity.boss.DendroHypostasisEntity;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

// 无相之草 BWIKI 濒亡净化核心机制「愈疗草芯」：
// - STATE_WITHERED (0)：枯萎态（焦褐贴图），需用骨粉/树苗/种子/植物/灭诤草蔓/草共鸣杖激活进入常态；
// - STATE_NORMAL (1)：常态（翠绿贴图），持续向无相之草发射净化光束推进净化进度；
// - STATE_ACTIVATED (2)：活化态（荧光黄绿盛放贴图），在常态下受雷光棱镜/三叉戟/红石/雷元素激化后获得 3 倍净化速度！
public final class DendroPithEntity extends PathfinderMob implements GeoEntity {
    public static final int STATE_WITHERED = 0;
    public static final int STATE_NORMAL = 1;
    public static final int STATE_ACTIVATED = 2;

    private static final RawAnimation ANIM_WITHERED = RawAnimation.begin().thenLoop("animation.dendro_pith.withered");
    private static final RawAnimation ANIM_ACTIVE = RawAnimation.begin().thenLoop("animation.dendro_pith.active");
    private static final RawAnimation ANIM_QUICKEN = RawAnimation.begin().thenLoop("animation.dendro_pith.quicken");

    private static final EntityDataAccessor<Integer> OWNER_ID =
            SynchedEntityData.defineId(DendroPithEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> PITH_STATE =
            SynchedEntityData.defineId(DendroPithEntity.class, EntityDataSerializers.INT);

    private final AnimatableInstanceCache animCache = GeckoLibUtil.createInstanceCache(this);

    public DendroPithEntity(EntityType<? extends DendroPithEntity> type, Level level) {
        super(type, level);
        this.xpReward = 0;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 40.0D)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0D);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(OWNER_ID, -1);
        builder.define(PITH_STATE, STATE_WITHERED);
    }

    public void bindOwner(DendroHypostasisEntity owner) {
        this.entityData.set(OWNER_ID, owner.getId());
        this.entityData.set(PITH_STATE, STATE_WITHERED);
        refreshLabel();
    }

    public int getPithState() {
        return this.entityData.get(PITH_STATE);
    }

    @Nullable
    public DendroHypostasisEntity resolveOwner() {
        Entity e = this.level().getEntity(this.entityData.get(OWNER_ID));
        return e instanceof DendroHypostasisEntity d ? d : null;
    }

    @Override
    public void tick() {
        super.tick();
        this.setDeltaMovement(Vec3.ZERO);
        if (this.level().isClientSide) {
            return;
        }
        DendroHypostasisEntity owner = resolveOwner();
        if (owner == null || !owner.isAlive() || !owner.isInRevivalPhase()) {
            this.discard();
            return;
        }
        int st = getPithState();
        if (st > STATE_WITHERED && this.tickCount % 10 == 0) {
            // 严格按原神精确速率：常态每秒 2.167%（每半秒 0.010835），雷活化态每秒 6.667%（每半秒 0.033335）
            float gain = st == STATE_ACTIVATED ? 0.033335F : 0.010835F;
            owner.addPurificationProgress(gain);
        }
    }

    // 净化阶段无相之草投掷的外壳方块砸中草芯时调用：强制打回枯焦态！
    public void scorchByBossCube() {
        if (this.level().isClientSide || getPithState() == STATE_WITHERED) {
            return;
        }
        this.entityData.set(PITH_STATE, STATE_WITHERED);
        this.playSound(SoundEvents.FIRE_EXTINGUISH, 1.15F, 0.80F);
        HypostasisFxEntity.spawnBurst(this.level(), HypostasisElement.DENDRO, this.position().add(0.0D, 0.8D, 0.0D), 1.25F);
        refreshLabel();
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        ItemStack s = player.getItemInHand(hand);
        boolean isDendroItem = s.is(Items.BONE_MEAL) || s.is(Items.WHEAT_SEEDS) || s.is(Items.OAK_SAPLING)
                || s.is(Items.MOSS_BLOCK) || s.is(Items.VINE) || s.is(ModRegistry.QUELLED_CREEPER.get());
        boolean isElectroItem = s.is(Items.REDSTONE) || s.is(Items.REDSTONE_BLOCK) || s.is(Items.LIGHTNING_ROD)
                || s.is(Items.TRIDENT) || s.is(ModRegistry.LIGHTNING_PRISM.get());

        if (isDendroItem && getPithState() == STATE_WITHERED) {
            if (!this.level().isClientSide) {
                if (!player.getAbilities().instabuild && s.is(Items.BONE_MEAL)) {
                    s.shrink(1);
                }
                upgradeState(STATE_NORMAL);
            }
            return InteractionResult.sidedSuccess(this.level().isClientSide);
        }
        if (isElectroItem && getPithState() == STATE_NORMAL) {
            if (!this.level().isClientSide) {
                upgradeState(STATE_ACTIVATED);
            }
            return InteractionResult.sidedSuccess(this.level().isClientSide);
        }
        if (!this.level().isClientSide && hand == InteractionHand.MAIN_HAND && player instanceof ServerPlayer sp) {
            sendStateHint(sp, getPithState());
        }
        return super.mobInteract(player, hand);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (this.level().isClientSide) {
            return true;
        }
        HypostasisElement el = AbstractHypostasisEntity.detectIncomingElement(this.level(), source);
        int cur = getPithState();
        if (el == HypostasisElement.PYRO && cur > STATE_WITHERED) {
            // 还原 BWIKI：已激活的愈疗草芯若被火烧会重新枯萎！
            this.entityData.set(PITH_STATE, STATE_WITHERED);
            this.playSound(SoundEvents.FIRE_EXTINGUISH, 1.0F, 0.85F);
            refreshLabel();
            return true;
        }
        if (el == HypostasisElement.DENDRO && cur == STATE_WITHERED) {
            upgradeState(STATE_NORMAL);
            return true;
        }
        if (el == HypostasisElement.ELECTRO && cur == STATE_NORMAL) {
            upgradeState(STATE_ACTIVATED);
            return true;
        }
        if (source.getEntity() instanceof ServerPlayer sp) {
            sendStateHint(sp, cur);
        }
        return false;
    }

    // 仅在枯萎态与常态提示下一步激活/激化操作，已激化完成时不再弹出提示
    private void sendStateHint(ServerPlayer sp, int state) {
        if (state == STATE_WITHERED) {
            AbstractHypostasisEntity.sendThrottledCombatHint(sp, "message.genshin_hypostases.dendro_pith_withered_hint",
                    HypostasisElement.DENDRO.chatColor);
        } else if (state == STATE_NORMAL) {
            AbstractHypostasisEntity.sendThrottledCombatHint(sp, "message.genshin_hypostases.dendro_pith_quicken_hint",
                    HypostasisElement.ELECTRO.chatColor);
        }
    }

    private void upgradeState(int targetState) {
        this.entityData.set(PITH_STATE, targetState);
        this.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.25F, targetState == STATE_ACTIVATED ? 1.55F : 1.15F);
        HypostasisFxEntity.spawnBurst(this.level(),
                targetState == STATE_ACTIVATED ? HypostasisElement.ELECTRO : HypostasisElement.DENDRO,
                this.position().add(0.0D, 0.7D, 0.0D), 1.1F);
        refreshLabel();
    }

    private void refreshLabel() {
        String key = switch (getPithState()) {
            case STATE_NORMAL -> "entity.genshin_hypostases.dendro_pith.normal";
            case STATE_ACTIVATED -> "entity.genshin_hypostases.dendro_pith.activated";
            default -> "entity.genshin_hypostases.dendro_pith.withered";
        };
        this.setCustomName(Component.translatable(key).withStyle(HypostasisElement.DENDRO.chatColor));
        this.setCustomNameVisible(false);
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "main", 4, state -> state.setAndContinue(
                switch (getPithState()) {
                    case STATE_ACTIVATED -> ANIM_QUICKEN;
                    case STATE_NORMAL -> ANIM_ACTIVE;
                    default -> ANIM_WITHERED;
                })));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.animCache;
    }
}
