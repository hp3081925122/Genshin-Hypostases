package org.hp.genshinhypostases.item;

import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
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
import org.hp.genshinhypostases.HypostasisElement;
import org.hp.genshinhypostases.worldgen.HypostasisArenaBuilder;

// 无相秘境构筑罗盘：潜行右键切换七大无相场地主题，普通右键在当前地面一键生成完整专属场地、无相复苏基座并唤醒镇守 Boss。
public final class HypostasisArenaCompassItem extends Item {
    private static final String TAG_ARENA_ELEMENT = "ArenaElement";

    public HypostasisArenaCompassItem(Properties properties) {
        super(properties);
    }

    public static HypostasisElement getSelectedElement(ItemStack stack) {
        CustomData data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY);
        if (data.isEmpty()) {
            return HypostasisElement.ELECTRO;
        }
        return HypostasisElement.byOrdinal(data.copyTag().getIntOr(TAG_ARENA_ELEMENT, HypostasisElement.ELECTRO.ordinal()));
    }

    public static void setSelectedElement(ItemStack stack, HypostasisElement el) {
        CustomData data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY);
        CompoundTag tag = data.copyTag();
        tag.putInt(TAG_ARENA_ELEMENT, el.ordinal());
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
                player.sendOverlayMessage(Component.translatable("message.genshin_hypostases.arena_compass_switched",
                        Component.translatable("arena.genshin_hypostases." + next.id)).withStyle(next.chatColor));
                level.playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.85F, 1.3F);
            }
            return InteractionResult.SUCCESS;
        }

        if (!level.isClientSide() && level instanceof ServerLevel sl) {
            BlockPos center = player.blockPosition().below();
            HypostasisArenaBuilder.buildInstantOnServer(sl, center, current, true);
            // 将建造者安全移至圆盘南侧内边缘面向中心，避免与刚唤醒的 Boss 重叠
            player.teleportTo(center.getX() + 0.5D, center.getY() + 1.05D, center.getZ() + 12.5D);
            player.setYRot(180.0F);
            player.getCooldowns().addCooldown(stack, 60);
            player.sendSystemMessage(Component.translatable("message.genshin_hypostases.arena_built",
                    Component.translatable("arena.genshin_hypostases." + current.id)).withStyle(current.chatColor));
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                Consumer<Component> builder, TooltipFlag tooltipFlag) {
        HypostasisElement el = getSelectedElement(stack);
        builder.accept(Component.translatable("item.genshin_hypostases.hypostasis_arena_compass.current",
                Component.translatable("arena.genshin_hypostases." + el.id)).withStyle(el.chatColor));
        builder.accept(Component.translatable("item.genshin_hypostases.hypostasis_arena_compass.desc"));
    }
}
