package org.hp.genshinhypostases.item;

import com.google.common.collect.ImmutableMultimap;
import com.google.common.collect.Multimap;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.ForgeMod;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.hp.genshinhypostases.GenshinHypostases;
import org.hp.genshinhypostases.HypostasisElement;
import org.hp.genshinhypostases.ModRegistry;
import org.jetbrains.annotations.Nullable;

// 护摩之杖（1.20.1 Forge）：由无相之火掉落物阴燃之珠锻造的五星长柄武器，还原“无羁的朱赤之蝶”生命加成与压血增伤被动。
@Mod.EventBusSubscriber(modid = GenshinHypostases.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class StaffOfHomaItem extends SwordItem {
    private static final int BASE_ATTACK_DAMAGE_BONUS = 5;
    private static final float BASE_ATTACK_SPEED_MODIFIER = -2.4F;
    private static final double BONUS_ENTITY_REACH = 0.75D;
    private static final double BONUS_MAX_HEALTH_PERCENT = 0.20D;
    private static final float NORMAL_HP_DAMAGE_RATIO = 0.05F;
    private static final float LOW_HP_DAMAGE_RATIO = 0.12F;
    private static final float LOW_HP_THRESHOLD_RATIO = 0.50F;

    private static final UUID REACH_MODIFIER_UUID = UUID.fromString("c8c61c2e-5e72-4c9a-9f88-1d4e73b68a01");
    private static final UUID MAX_HEALTH_MODIFIER_UUID = UUID.fromString("d9e42b17-3a15-48e2-b641-92f8a15c4e02");

    @Nullable
    private Multimap<Attribute, AttributeModifier> mainHandModifiers;

    public StaffOfHomaItem(Properties properties) {
        super(Tiers.NETHERITE, BASE_ATTACK_DAMAGE_BONUS, BASE_ATTACK_SPEED_MODIFIER, properties);
    }

    @Override
    public Multimap<Attribute, AttributeModifier> getDefaultAttributeModifiers(EquipmentSlot slot) {
        if (slot == EquipmentSlot.MAINHAND) {
            Multimap<Attribute, AttributeModifier> cached = this.mainHandModifiers;
            if (cached == null) {
                ImmutableMultimap.Builder<Attribute, AttributeModifier> builder = ImmutableMultimap.builder();
                builder.putAll(super.getDefaultAttributeModifiers(EquipmentSlot.MAINHAND));
                builder.put(ForgeMod.ENTITY_REACH.get(), new AttributeModifier(
                        REACH_MODIFIER_UUID, "genshin_hypostases:staff_of_homa_reach",
                        BONUS_ENTITY_REACH, AttributeModifier.Operation.ADDITION));
                builder.put(Attributes.MAX_HEALTH, new AttributeModifier(
                        MAX_HEALTH_MODIFIER_UUID, "genshin_hypostases:staff_of_homa_max_health",
                        BONUS_MAX_HEALTH_PERCENT, AttributeModifier.Operation.MULTIPLY_TOTAL));
                cached = builder.build();
                this.mainHandModifiers = cached;
            }
            return cached;
        }
        return super.getDefaultAttributeModifiers(slot);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
        tooltipComponents.add(Component.translatable("item.genshin_hypostases.staff_of_homa.desc")
                .withStyle(HypostasisElement.PYRO.chatColor));
    }

    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        if (event.getAmount() <= 0.0F || event.getEntity().level().isClientSide) {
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
