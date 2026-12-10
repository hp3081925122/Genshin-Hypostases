package org.hp.genshinhypostases.item;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import org.hp.genshinhypostases.GenshinHypostases;

// 贯虹之槊（1.21.1 NeoForge）：由无相之岩掉落物玄岩之塔锻造的五星长柄武器，
// 提供高额基础攻击力、额外攻击距离以及护甲与盔甲韧性属性加成。
public final class VortexVanquisherItem extends SwordItem {
    private static final double BASE_ATTACK_DAMAGE_BONUS = 5.0D;
    private static final double BASE_ATTACK_SPEED_MODIFIER = -2.4D;
    private static final double BONUS_ENTITY_REACH = 0.75D;
    private static final double BONUS_ARMOR = 6.0D;
    private static final double BONUS_ARMOR_TOUGHNESS = 4.0D;

    private static final ResourceLocation REACH_MODIFIER_ID =
            ResourceLocation.fromNamespaceAndPath(GenshinHypostases.MOD_ID, "vortex_vanquisher_reach");
    private static final ResourceLocation ARMOR_MODIFIER_ID =
            ResourceLocation.fromNamespaceAndPath(GenshinHypostases.MOD_ID, "vortex_vanquisher_armor");
    private static final ResourceLocation ARMOR_TOUGHNESS_MODIFIER_ID =
            ResourceLocation.fromNamespaceAndPath(GenshinHypostases.MOD_ID, "vortex_vanquisher_toughness");

    public VortexVanquisherItem(Properties properties) {
        super(Tiers.NETHERITE, properties);
    }

    // 构建贯虹之槊主手属性修饰符
    public static ItemAttributeModifiers createAttributes() {
        return ItemAttributeModifiers.builder()
                .add(Attributes.ATTACK_DAMAGE,
                        new AttributeModifier(Item.BASE_ATTACK_DAMAGE_ID,
                                BASE_ATTACK_DAMAGE_BONUS + Tiers.NETHERITE.getAttackDamageBonus(),
                                AttributeModifier.Operation.ADD_VALUE),
                        EquipmentSlotGroup.MAINHAND)
                .add(Attributes.ATTACK_SPEED,
                        new AttributeModifier(Item.BASE_ATTACK_SPEED_ID,
                                BASE_ATTACK_SPEED_MODIFIER,
                                AttributeModifier.Operation.ADD_VALUE),
                        EquipmentSlotGroup.MAINHAND)
                .add(Attributes.ENTITY_INTERACTION_RANGE,
                        new AttributeModifier(REACH_MODIFIER_ID,
                                BONUS_ENTITY_REACH,
                                AttributeModifier.Operation.ADD_VALUE),
                        EquipmentSlotGroup.MAINHAND)
                .add(Attributes.ARMOR,
                        new AttributeModifier(ARMOR_MODIFIER_ID,
                                BONUS_ARMOR,
                                AttributeModifier.Operation.ADD_VALUE),
                        EquipmentSlotGroup.MAINHAND)
                .add(Attributes.ARMOR_TOUGHNESS,
                        new AttributeModifier(ARMOR_TOUGHNESS_MODIFIER_ID,
                                BONUS_ARMOR_TOUGHNESS,
                                AttributeModifier.Operation.ADD_VALUE),
                        EquipmentSlotGroup.MAINHAND)
                .build();
    }
}
