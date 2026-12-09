package org.hp.genshinhypostases.item;

import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import org.hp.genshinhypostases.HypostasisElement;

// 七大无相击败后掉落的官方突破战利品（雷光棱镜、飓风之种、玄岩之塔、晶凝之华、阴燃之珠、排异之露、灭诤草蔓）：
// 右键可激发对应元素赐福，同时可直接用于触发其他无相的元素破盾、灭火与草芯净化反应。
public final class HypostasisTrophyItem extends Item {
    private final HypostasisElement element;
    private final String descKey;

    public HypostasisTrophyItem(HypostasisElement element, String descKey, Properties properties) {
        super(properties);
        this.element = element;
        this.descKey = descKey;
    }

    public HypostasisElement getElement() {
        return this.element;
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand usedHand) {
        ItemStack stack = player.getItemInHand(usedHand);
        if (!level.isClientSide()) {
            switch (this.element) {
                case ELECTRO -> {
                    player.addEffect(new MobEffectInstance(MobEffects.SPEED, 220, 1));
                    player.addEffect(new MobEffectInstance(MobEffects.HASTE, 220, 1));
                }
                case ANEMO -> {
                    // 飓风之种原地掀起上升气流托举并赋予缓降
                    player.setDeltaMovement(player.getDeltaMovement().x, 1.05D, player.getDeltaMovement().z);
                    player.hurtMarked = true;
                    player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 160, 0));
                }
                case GEO -> {
                    player.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 300, 1));
                    player.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 240, 0));
                }
                case CRYO -> {
                    player.clearFire();
                    player.addEffect(new MobEffectInstance(MobEffects.STRENGTH, 220, 0));
                }
                case PYRO -> {
                    player.setTicksFrozen(0);
                    player.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 300, 0));
                    player.addEffect(new MobEffectInstance(MobEffects.STRENGTH, 200, 0));
                }
                case HYDRO -> {
                    player.clearFire();
                    player.heal(6.0F);
                    player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 160, 1));
                }
                case DENDRO -> {
                    player.removeEffect(MobEffects.POISON);
                    player.removeEffect(MobEffects.WITHER);
                    player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 200, 0));
                }
            }
            player.getCooldowns().addCooldown(stack, 240);
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.15F, 1.3F);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                Consumer<Component> builder, TooltipFlag tooltipFlag) {
        builder.accept(Component.translatable(this.descKey).withStyle(this.element.chatColor));
    }
}
