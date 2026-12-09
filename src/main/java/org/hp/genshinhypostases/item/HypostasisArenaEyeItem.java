package org.hp.genshinhypostases.item;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.EyeOfEnder;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.hp.genshinhypostases.GenshinHypostases;
import org.hp.genshinhypostases.HypostasisElement;
import org.hp.genshinhypostases.entity.sub.HypostasisFxEntity;
import org.jetbrains.annotations.Nullable;

// 七大无相场地结构定位之眼：右键投出后类似末影之眼飞向最近对应无相的专属场地结构，并伴随元素微粒爆发。
public final class HypostasisArenaEyeItem extends Item {
    private static final int SEARCH_RADIUS_CHUNKS = 100;
    private static final int USE_COOLDOWN_TICKS = 20;

    private final HypostasisElement element;
    private final TagKey<Structure> structureTag;

    public HypostasisArenaEyeItem(HypostasisElement element, Properties properties) {
        super(properties);
        this.element = element;
        this.structureTag = TagKey.create(
                Registries.STRUCTURE,
                new ResourceLocation(GenshinHypostases.MOD_ID, element.id + "_arena"));
    }

    public HypostasisElement getElement() {
        return this.element;
    }

    public TagKey<Structure> getStructureTag() {
        return this.structureTag;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand usedHand) {
        ItemStack stack = player.getItemInHand(usedHand);
        player.startUsingItem(usedHand);
        if (level instanceof ServerLevel serverLevel) {
            BlockPos targetPos = serverLevel.findNearestMapStructure(
                    this.structureTag, player.blockPosition(), SEARCH_RADIUS_CHUNKS, false);
            if (targetPos == null) {
                player.displayClientMessage(
                        Component.translatable("message.genshin_hypostases.arena_eye_not_found",
                                Component.translatable("arena.genshin_hypostases." + this.element.id))
                                .withStyle(this.element.chatColor),
                        true);
                level.playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.7F, 0.55F);
                player.getCooldowns().addCooldown(this, USE_COOLDOWN_TICKS);
                return InteractionResultHolder.consume(stack);
            }

            EyeOfEnder eye = new EyeOfEnder(level, player.getX(), player.getY(0.5D), player.getZ());
            eye.setItem(stack);
            eye.signalTo(targetPos);
            level.gameEvent(GameEvent.PROJECTILE_SHOOT, eye.position(), GameEvent.Context.of(player));
            level.addFreshEntity(eye);

            serverLevel.sendParticles(HypostasisFxEntity.particleFor(this.element),
                    eye.getX(), eye.getY(), eye.getZ(), 14, 0.25D, 0.25D, 0.25D, 0.06D);
            float pitch = Mth.lerp(level.random.nextFloat(), 0.33F, 0.5F);
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.ENDER_EYE_LAUNCH, SoundSource.NEUTRAL, 1.0F, pitch);
            if (!player.getAbilities().instabuild) {
                stack.shrink(1);
            }
            player.awardStat(Stats.ITEM_USED.get(this));
            player.getCooldowns().addCooldown(this, USE_COOLDOWN_TICKS);
            player.swing(usedHand, true);
            return InteractionResultHolder.success(stack);
        }
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
        tooltipComponents.add(Component.translatable("item.genshin_hypostases.arena_eye.desc",
                Component.translatable("arena.genshin_hypostases." + this.element.id))
                .withStyle(this.element.chatColor));
    }
}
