package org.hp.genshinhypostases.item;

import java.util.function.Consumer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.hp.genshinhypostases.HypostasisElement;
import org.hp.genshinhypostases.entity.sub.HypostasisFxEntity;

// 七元素共鸣调试与战斗法杖：潜行右键在七种元素间切换，普通右键发射对应元素能量弹触发破盾、灭火、拆柱与草芯激活/活化。
public final class ElementalResonatorItem extends Item {
    private static final String TAG_ELEMENT = "SelectedElement";

    public ElementalResonatorItem(Properties properties) {
        super(properties);
    }

    public static HypostasisElement getSelectedElement(ItemStack stack) {
        CustomData data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY);
        if (data.isEmpty()) {
            return HypostasisElement.HYDRO;
        }
        return HypostasisElement.byOrdinal(data.copyTag().getIntOr(TAG_ELEMENT, HypostasisElement.HYDRO.ordinal()));
    }

    public static void setSelectedElement(ItemStack stack, HypostasisElement element) {
        CustomData data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY);
        CompoundTag tag = data.copyTag();
        tag.putInt(TAG_ELEMENT, element.ordinal());
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand usedHand) {
        ItemStack stack = player.getItemInHand(usedHand);
        HypostasisElement current = getSelectedElement(stack);
        if (player.isShiftKeyDown()) {
            HypostasisElement next = HypostasisElement.byOrdinal((current.ordinal() + 1) % HypostasisElement.values().length);
            setSelectedElement(stack, next);
            if (!level.isClientSide()) {
                player.sendOverlayMessage(
                        Component.translatable("message.genshin_hypostases.resonator_switched",
                                Component.translatable("element.genshin_hypostases." + next.id))
                                .withStyle(next.chatColor));
                level.playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.8F, 1.35F);
            }
            return InteractionResult.SUCCESS;
        }

        if (!level.isClientSide()) {
            Vec3 start = player.getEyePosition().add(player.getLookAngle().scale(0.6D));
            Vec3 vel = player.getLookAngle().normalize().scale(1.25D);
            HypostasisFxEntity.spawnPlayerElementalBolt(level, player, current, start, vel);
            player.getCooldowns().addCooldown(stack, 8);
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.AMETHYST_CLUSTER_PLACE, SoundSource.PLAYERS, 0.9F, 1.4F);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                Consumer<Component> builder, TooltipFlag tooltipFlag) {
        HypostasisElement el = getSelectedElement(stack);
        builder.accept(Component.translatable("item.genshin_hypostases.elemental_resonator.current",
                Component.translatable("element.genshin_hypostases." + el.id)).withStyle(el.chatColor));
        builder.accept(Component.translatable("item.genshin_hypostases.elemental_resonator.desc"));
    }
}
