package org.hp.genshinhypostases.item;

import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.TooltipDisplay;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import org.hp.genshinhypostases.GenshinHypostases;
import org.hp.genshinhypostases.HypostasisElement;
import org.hp.genshinhypostases.ModRegistry;

// 护摩之杖（26.1.2 NeoForge）：由无相之火掉落物阴燃之珠锻造的五星长柄武器，还原“无羁的朱赤之蝶”生命加成与压血增伤被动。
@EventBusSubscriber(modid = GenshinHypostases.MOD_ID)
public final class StaffOfHomaItem extends Item {
    private static final float BASE_ATTACK_DAMAGE_BONUS = 5.0F;
    private static final float BASE_ATTACK_SPEED_MODIFIER = -2.4F;
    private static final double BONUS_ENTITY_REACH = 0.75D;
    private static final double BONUS_MAX_HEALTH_PERCENT = 0.20D;
    private static final float NORMAL_HP_DAMAGE_RATIO = 0.05F;
    private static final float LOW_HP_DAMAGE_RATIO = 0.12F;
    private static final float LOW_HP_THRESHOLD_RATIO = 0.50F;

    private static final Identifier REACH_MODIFIER_ID =
            Identifier.fromNamespaceAndPath(GenshinHypostases.MOD_ID, "staff_of_homa_reach");
    private static final Identifier MAX_HEALTH_MODIFIER_ID =
            Identifier.fromNamespaceAndPath(GenshinHypostases.MOD_ID, "staff_of_homa_max_health");

    public StaffOfHomaItem(Properties properties) {
        super(properties);
    }

    public static Properties configureProperties(Properties props) {
        return props.sword(ToolMaterial.NETHERITE, BASE_ATTACK_DAMAGE_BONUS, BASE_ATTACK_SPEED_MODIFIER)
                .rarity(Rarity.EPIC)
                .fireResistant()
                .attributes(createAttributes());
    }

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
                .add(Attributes.MAX_HEALTH,
                        new AttributeModifier(MAX_HEALTH_MODIFIER_ID,
                                BONUS_MAX_HEALTH_PERCENT,
                                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL),
                        EquipmentSlotGroup.MAINHAND)
                .build();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                Consumer<Component> builder, TooltipFlag tooltipFlag) {
        builder.accept(Component.translatable("item.genshin_hypostases.staff_of_homa.desc")
                .withStyle(HypostasisElement.PYRO.chatColor));
    }

    @SubscribeEvent
    public static void onLivingIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getAmount() <= 0.0F || event.getEntity().level().isClientSide()) {
            return;
        }
        DamageSource source = event.getSource();
        if (!(source.getEntity() instanceof LivingEntity attacker) || attacker == event.getEntity()) {
            return;
        }
        // 仅在主手持握护摩之杖发动直接近战攻击时触发被动附加伤害
        if (source.getDirectEntity() != attacker || !attacker.getMainHandItem().is(ModRegistry.STAFF_OF_HOMA.get())) {
            return;
        }
        float maxHealth = attacker.getMaxHealth();
        if (maxHealth <= 0.0F) {
            return;
        }
        float ratio = attacker.getHealth() < maxHealth * LOW_HP_THRESHOLD_RATIO
                ? LOW_HP_DAMAGE_RATIO
                : NORMAL_HP_DAMAGE_RATIO;
        float strengthScale = 1.0F;
        if (attacker instanceof Player) {
            double baseAttack = attacker.getAttributeValue(Attributes.ATTACK_DAMAGE);
            if (baseAttack > 0.0D) {
                strengthScale = Math.min(1.0F, Math.max(0.2F, event.getAmount() / (float) baseAttack));
            }
        }
        event.setAmount(event.getAmount() + maxHealth * ratio * strengthScale);
    }
}
