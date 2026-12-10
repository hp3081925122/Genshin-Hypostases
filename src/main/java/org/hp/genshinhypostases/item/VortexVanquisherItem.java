package org.hp.genshinhypostases.item;

import com.google.common.collect.ImmutableMultimap;
import com.google.common.collect.Multimap;
import java.util.UUID;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tiers;
import net.minecraftforge.common.ForgeMod;
import org.jetbrains.annotations.Nullable;

// 贯虹之槊（1.20.1 Forge）：由无相之岩掉落物玄岩之塔锻造的五星长柄武器，
// 提供高额基础攻击力、额外攻击距离以及护甲与盔甲韧性属性加成。
public final class VortexVanquisherItem extends SwordItem {
    private static final int BASE_ATTACK_DAMAGE_BONUS = 5;
    private static final float BASE_ATTACK_SPEED_MODIFIER = -2.4F;
    private static final double BONUS_ENTITY_REACH = 0.75D;
    private static final double BONUS_ARMOR = 6.0D;
    private static final double BONUS_ARMOR_TOUGHNESS = 4.0D;

    private static final UUID REACH_MODIFIER_UUID = UUID.fromString("e4a7d2c1-8b34-4f6a-9c12-3f7a8b9d0101");
    private static final UUID ARMOR_MODIFIER_UUID = UUID.fromString("f5b8e3d2-9c45-4a7b-8d23-4a8b9c0e0202");
    private static final UUID ARMOR_TOUGHNESS_MODIFIER_UUID = UUID.fromString("a6c9f4e3-0d56-4b8c-9e34-5b9c0d1f0303");

    @Nullable
    private Multimap<Attribute, AttributeModifier> mainHandModifiers;

    public VortexVanquisherItem(Properties properties) {
        super(Tiers.NETHERITE, BASE_ATTACK_DAMAGE_BONUS, BASE_ATTACK_SPEED_MODIFIER, properties);
    }

    // 懒加载缓存主手属性修饰符，补充攻击距离、护甲值与盔甲韧性加成
    @Override
    public Multimap<Attribute, AttributeModifier> getDefaultAttributeModifiers(EquipmentSlot slot) {
        if (slot == EquipmentSlot.MAINHAND) {
            Multimap<Attribute, AttributeModifier> cached = this.mainHandModifiers;
            if (cached == null) {
                ImmutableMultimap.Builder<Attribute, AttributeModifier> builder = ImmutableMultimap.builder();
                builder.putAll(super.getDefaultAttributeModifiers(EquipmentSlot.MAINHAND));
                builder.put(ForgeMod.ENTITY_REACH.get(), new AttributeModifier(
                        REACH_MODIFIER_UUID, "genshin_hypostases:vortex_vanquisher_reach",
                        BONUS_ENTITY_REACH, AttributeModifier.Operation.ADDITION));
                builder.put(Attributes.ARMOR, new AttributeModifier(
                        ARMOR_MODIFIER_UUID, "genshin_hypostases:vortex_vanquisher_armor",
                        BONUS_ARMOR, AttributeModifier.Operation.ADDITION));
                builder.put(Attributes.ARMOR_TOUGHNESS, new AttributeModifier(
                        ARMOR_TOUGHNESS_MODIFIER_UUID, "genshin_hypostases:vortex_vanquisher_toughness",
                        BONUS_ARMOR_TOUGHNESS, AttributeModifier.Operation.ADDITION));
                cached = builder.build();
                this.mainHandModifiers = cached;
            }
            return cached;
        }
        return super.getDefaultAttributeModifiers(slot);
    }
}
