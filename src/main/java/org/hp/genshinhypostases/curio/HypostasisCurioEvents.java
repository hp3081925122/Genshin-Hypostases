package org.hp.genshinhypostases.curio;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.hp.genshinhypostases.GenshinHypostases;

// 无相饰品战斗事件监听：处理草饰品（直接攻击回血 1 点、CD 1 秒）与冰饰品（直接攻击附加缓慢 II 持续 3 秒）。
@Mod.EventBusSubscriber(modid = GenshinHypostases.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class HypostasisCurioEvents {
    private static final String TAG_DENDRO_HEAL_READY_TICK = "genshin_hypostases_dendro_heal_ready";
    private static final long DENDRO_BASE_COOLDOWN_TICKS = 20L;
    private static final int CRYO_SLOWNESS_DURATION_TICKS = 60;
    private static final int CRYO_SLOWNESS_AMPLIFIER = 1;

    @SubscribeEvent
    public static void onLivingDamage(LivingDamageEvent event) {
        if (event.getAmount() <= 0.0F) {
            return;
        }
        LivingEntity target = event.getEntity();
        if (target.level().isClientSide) {
            return;
        }
        DamageSource source = event.getSource();
        if (!(source.getEntity() instanceof Player attacker) || attacker == target) {
            return;
        }
        // 仅响应玩家主动直接攻击（近战或玩家发射的弹射物），排除燃烧/中毒/反伤等间接伤害
        if (source.getDirectEntity() != attacker && !(source.getDirectEntity() instanceof Projectile)) {
            return;
        }

        // 草饰品：直接攻击回复 1 点生命值，基础冷却 1 秒（佩戴雷饰品时同步享 30% 减冷却）
        if (HypostasisCurioHelper.hasQuelledCreeper(attacker)) {
            long now = attacker.level().getGameTime();
            long readyAt = attacker.getPersistentData().getLong(TAG_DENDRO_HEAL_READY_TICK);
            if (now >= readyAt) {
                attacker.heal(1.0F);
                long cd = HypostasisCurioHelper.hasLightningPrism(attacker)
                        ? Math.max(1L, Math.round(DENDRO_BASE_COOLDOWN_TICKS * 0.7D))
                        : DENDRO_BASE_COOLDOWN_TICKS;
                attacker.getPersistentData().putLong(TAG_DENDRO_HEAL_READY_TICK, now + cd);
            }
        }

        // 冰饰品：直接攻击使敌人获得缓慢 II（持续 3 秒）
        if (HypostasisCurioHelper.hasCrystallineBloom(attacker)) {
            target.addEffect(new MobEffectInstance(
                    MobEffects.MOVEMENT_SLOWDOWN, CRYO_SLOWNESS_DURATION_TICKS, CRYO_SLOWNESS_AMPLIFIER));
        }
    }

    private HypostasisCurioEvents() {
    }
}
