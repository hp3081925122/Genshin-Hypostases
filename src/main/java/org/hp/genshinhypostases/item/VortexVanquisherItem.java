package org.hp.genshinhypostases.item;

import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import org.hp.genshinhypostases.GenshinHypostases;

// 贯虹之槊（26.1.2 NeoForge）：由无相之岩掉落物玄岩之塔锻造的五星长柄武器，
// 提供高额基础攻击力、额外攻击距离以及护甲与盔甲韧性属性加成。
public final class VortexVanquisherItem extends Item {
    private static final float BASE_ATTACK_DAMAGE_BONUS = 5.0F;
    private static final float BASE_ATTACK_SPEED_MODIFIER = -2.4F;
    private static final double BONUS_ENTITY_REACH = 0.75D;
    private static final double BONUS_ARMOR = 6.0D;
    private static final double BONUS_ARMOR_TOUGHNESS = 4.0D;

    private static final Identifier REACH_MODIFIER_ID =
            Identifier.fromNamespaceAndPath(GenshinHypostases.MOD_ID, "vortex_vanquisher_reach");
    private static final Identifier ARMOR_MODIFIER_ID =
            Identifier.fromNamespaceAndPath(GenshinHypostases.MOD_ID, "vortex_vanquisher_armor");
    private static final Identifier ARMOR_TOUGHNESS_MODIFIER_ID =
            Identifier.fromNamespaceAndPath(GenshinHypostases.MOD_ID, "vortex_vanquisher_toughness");

    public VortexVanquisherItem(Properties properties) {
        super(properties);
    }

    // 配置下界合金剑类工具材质、史诗稀有度、防火属性与主手属性修饰符
    public static Properties configureProperties(Properties props) {
        return props.sword(ToolMaterial.NETHERITE, BASE_ATTACK_DAMAGE_BONUS, BASE_ATTACK_SPEED_MODIFIER)
                .rarity(Rarity.EPIC)
                .fireResistant()
                .attributes(createAttributes());
    }

    // 构建贯虹之槊主手属性修饰符
    public static ItemAttributeModifiers createAttributes() {
        return ItemAttributeModifiers.builder()
                .add(Attributes.ATTACK_DAMAGE,
                        new AttributeModifier(Item.BASE_ATTACK_DAMAGE_ID,
                                BASE_ATTACK_DAMAGE_BONUS + ToolMaterial.NETHERITE.attackDamageBonus(),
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
