package org.hp.genshinhypostases.item;

import com.google.common.collect.LinkedHashMultimap;
import com.google.common.collect.Multimap;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import org.hp.genshinhypostases.HypostasisElement;
import org.hp.genshinhypostases.curio.HypostasisCurioHelper;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.type.capability.ICurioItem;

// 七大无相击败后掉落的通用 Curios 饰品（雷光棱镜、飓风之种、玄岩之塔、晶凝之华、阴燃之珠、排异之露、灭诤草蔓）：
// 通过 curios:curio 通用标签可佩戴于任意饰品槽位，同款饰品不可叠加。
public final class HypostasisTrophyItem extends Item implements ICurioItem {
    private static final double PERCENT_BONUS = 0.20D;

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
    public boolean canEquipFromUse(SlotContext slotContext, ItemStack stack) {
        return true;
    }

    @Override
    public boolean canEquip(SlotContext slotContext, ItemStack stack) {
        LivingEntity wearer = slotContext.entity();
        if (wearer == null) {
            return true;
        }
        return !HypostasisCurioHelper.isWearingInOtherSlot(wearer, this, slotContext);
    }

    @Override
    public Multimap<Holder<Attribute>, AttributeModifier> getAttributeModifiers(
            SlotContext slotContext, Identifier id, ItemStack stack) {
        Multimap<Holder<Attribute>, AttributeModifier> modifiers = LinkedHashMultimap.create();
        switch (this.element) {
            case GEO -> modifiers.put(Attributes.ARMOR,
                    new AttributeModifier(id, PERCENT_BONUS, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
            case PYRO -> modifiers.put(Attributes.ATTACK_DAMAGE,
                    new AttributeModifier(id, PERCENT_BONUS, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
            case HYDRO -> modifiers.put(Attributes.MAX_HEALTH,
                    new AttributeModifier(id, PERCENT_BONUS, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
            default -> {
            }
        }
        return modifiers;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                Consumer<Component> builder, TooltipFlag tooltipFlag) {
        // 岩/火/水由 Curios 自动展示属性加成，仅对非属性类机制饰品（草/雷/风/冰）展示一行极简效果说明
        if (this.element == HypostasisElement.ELECTRO
                || this.element == HypostasisElement.ANEMO
                || this.element == HypostasisElement.CRYO
                || this.element == HypostasisElement.DENDRO) {
            builder.accept(Component.translatable(this.descKey).withStyle(this.element.chatColor));
        }
    }
}
