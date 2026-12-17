package org.hp.genshinhypostases.item;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.hp.genshinhypostases.GenshinHypostases;
import org.hp.genshinhypostases.HypostasisElement;
import org.hp.genshinhypostases.ModRegistry;
import org.hp.genshinhypostases.client.HomaClientHandler;
import org.hp.genshinhypostases.entity.sub.HypostasisFxEntity;

// 护摩之杖（26.1.2 NeoForge）：由无相之火掉落物阴燃之珠锻造的五星长柄武器，
// 还原“无羁的朱赤之蝶”生命加成与压血增伤被动，以及长按右键先横扫再向前穿刺的重击连段与跳跃取消后摇手感。
@EventBusSubscriber(modid = GenshinHypostases.MOD_ID)
public final class StaffOfHomaItem extends Item {
    private static final float BASE_ATTACK_DAMAGE_BONUS = 5.0F;
    private static final float BASE_ATTACK_SPEED_MODIFIER = -2.4F;
    private static final double BONUS_ENTITY_REACH = 0.75D;
    private static final double BONUS_MAX_HEALTH_PERCENT = 0.20D;
    private static final float NORMAL_HP_DAMAGE_RATIO = 0.05F;
    private static final float LOW_HP_EXTRA_DAMAGE_RATIO = 0.12F;
    private static final float LOW_HP_THRESHOLD_RATIO = 0.50F;
    private static final float CHARGED_THRUST_BONUS_HP_RATIO = 0.12F;

    // 长按右键重击节奏参数（先横扫再穿刺，穿刺达保底距离后可跳跃取消后摇）
    public static final int MAX_USE_DURATION_TICKS = 72000;
    public static final int SWEEP_TRIGGER_TICK = 2;
    public static final int THRUST_TRIGGER_TICK = 7;
    private static final int EARLY_RELEASE_SWEEP_COOLDOWN_TICKS = 6;

    public static final int MIN_THRUST_TICKS = 4;
    public static final int THRUST_ACTIVE_TICKS = 7;
    public static final int FULL_COOLDOWN_TICKS = 16;
    public static final int JUMP_CANCEL_COOLDOWN_TICKS = 2;
    public static final double THRUST_SPEED_FAST = 0.88D;
    public static final double THRUST_SPEED_TAPER = 0.72D;
    public static final double JUMP_CANCEL_HOP_Y = 0.28D;

    private static final double SWEEP_RANGE = 3.6D;
    private static final double SWEEP_HALF_ARC_COS = Math.cos(Math.toRadians(70.0D));
    private static final float SWEEP_DAMAGE_MULTIPLIER = 1.0F;

    private static final Identifier REACH_MODIFIER_ID =
            Identifier.fromNamespaceAndPath(GenshinHypostases.MOD_ID, "staff_of_homa_reach");
    private static final Identifier MAX_HEALTH_MODIFIER_ID =
            Identifier.fromNamespaceAndPath(GenshinHypostases.MOD_ID, "staff_of_homa_max_health");

    private static final Map<UUID, PendingSweepRecord> PENDING_SWEEP_HITS = new ConcurrentHashMap<>();
    private static final Map<UUID, ServerThrustState> SERVER_THRUST_STATES = new ConcurrentHashMap<>();

    private record PendingSweepRecord(long gameTime, Set<Integer> hitIds) {
    }

    private static final class ServerThrustState {
        final double dirX;
        final double dirZ;
        final InteractionHand hand;
        final Set<Integer> sweptIds;
        final Set<Integer> thrustHitIds = new HashSet<>();
        final int vfxEntityId;
        Vec3 lastPos;
        int tick;
        boolean jumpCancelQueued;
        boolean durabilitySpent;

        ServerThrustState(double dirX, double dirZ, InteractionHand hand, Set<Integer> sweptIds,
                          int vfxEntityId, Vec3 startPos) {
            this.dirX = dirX;
            this.dirZ = dirZ;
            this.hand = hand;
            this.sweptIds = sweptIds;
            this.vfxEntityId = vfxEntityId;
            this.lastPos = startPos;
        }
    }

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
    public int getUseDuration(ItemStack stack, LivingEntity entity) {
        return MAX_USE_DURATION_TICKS;
    }

    @Override
    public ItemUseAnimation getUseAnimation(ItemStack stack) {
        // 关闭原版三叉戟举枪动作，完全交由专属第一/第三人称水平横扫与平端穿刺动画驱动
        return ItemUseAnimation.NONE;
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand usedHand) {
        ItemStack stack = player.getItemInHand(usedHand);
        if (usedHand != InteractionHand.MAIN_HAND) {
            return InteractionResult.PASS;
        }
        if (player.getCooldowns().isOnCooldown(stack)) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide()) {
            if (HomaClientHandler.isLocalThrustActive(player)) {
                return InteractionResult.PASS;
            }
        } else if (SERVER_THRUST_STATES.containsKey(player.getUUID())) {
            return InteractionResult.PASS;
        }
        player.startUsingItem(usedHand);
        return InteractionResult.CONSUME;
    }

    @Override
    public void onUseTick(Level level, LivingEntity living, ItemStack stack, int remainingUseDuration) {
        if (!(living instanceof Player player)) {
            return;
        }
        InteractionHand hand = player.getUsedItemHand();
        if (hand != InteractionHand.MAIN_HAND || !player.getMainHandItem().is(this)) {
            player.stopUsingItem();
            return;
        }

        int usedTicks = getUseDuration(stack, living) - remainingUseDuration;
        if (usedTicks == SWEEP_TRIGGER_TICK) {
            // 第一段：先向前方扇形横扫一记炽焰横斩（不调用原版竖劈 swing，由自定义横扫动画表现）
            if (level.isClientSide()) {
                HomaClientHandler.notifySweepTriggered(player);
            } else if (player instanceof ServerPlayer serverPlayer) {
                performHorizontalSweep(serverPlayer, stack, hand);
            }
        } else if (usedTicks == THRUST_TRIGGER_TICK) {
            // 第二段：顺势向前高速烈焰穿刺，立即结束蓄力使用态以释放高速冲刺
            player.stopUsingItem();
            player.getCooldowns().addCooldown(stack, FULL_COOLDOWN_TICKS);
            if (level.isClientSide()) {
                HomaClientHandler.startLocalThrust(player);
            } else if (player instanceof ServerPlayer serverPlayer) {
                startServerThrust(serverPlayer, hand);
            }
        }
    }

    @Override
    public boolean releaseUsing(ItemStack stack, Level level, LivingEntity living, int timeCharged) {
        if (!(living instanceof Player player)) {
            return false;
        }
        int usedTicks = getUseDuration(stack, living) - timeCharged;
        if (usedTicks >= SWEEP_TRIGGER_TICK && usedTicks < THRUST_TRIGGER_TICK) {
            // 若玩家在横扫后主动松手未打出穿刺，施加极短冷却防止无限卡首段横扫
            if (!player.getCooldowns().isOnCooldown(stack)) {
                player.getCooldowns().addCooldown(stack, EARLY_RELEASE_SWEEP_COOLDOWN_TICKS);
            }
            if (!level.isClientSide()) {
                PENDING_SWEEP_HITS.remove(player.getUUID());
            }
        }
        return false;
    }

    private void performHorizontalSweep(ServerPlayer player, ItemStack stack, InteractionHand hand) {
        if (!(player.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        float yawDeg = player.getYRot();
        float yawRad = yawDeg * Mth.DEG_TO_RAD;
        double fwdX = -Mth.sin(yawRad);
        double fwdZ = Mth.cos(yawRad);

        // 生成专属 3D 朱赤金焰新月横扫刀光与音效
        HypostasisFxEntity.spawnHomaSweep(serverLevel, player, yawDeg);
        serverLevel.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0F, 1.15F);
        serverLevel.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 0.42F, 1.45F);

        Vec3 origin = player.position();
        AABB searchBox = new AABB(
                origin.x - SWEEP_RANGE, origin.y - 0.6D, origin.z - SWEEP_RANGE,
                origin.x + SWEEP_RANGE, origin.y + 2.4D, origin.z + SWEEP_RANGE);
        List<LivingEntity> candidates = serverLevel.getEntitiesOfClass(LivingEntity.class, searchBox,
                target -> isValidChargedTarget(player, target));

        Set<Integer> hitIds = new HashSet<>();
        boolean hitAny = false;
        DamageSource source = player.damageSources().playerAttack(player);
        for (LivingEntity target : candidates) {
            double dx = target.getX() - origin.x;
            double dz = target.getZ() - origin.z;
            double distSq = dx * dx + dz * dz;
            if (distSq > SWEEP_RANGE * SWEEP_RANGE) {
                continue;
            }
            if (distSq > 0.36D) {
                double invDist = 1.0D / Math.sqrt(distSq);
                double dot = dx * invDist * fwdX + dz * invDist * fwdZ;
                if (dot < SWEEP_HALF_ARC_COS) {
                    continue;
                }
            }

            float damage = computeSweepDamage(serverLevel, player, stack, target, source);
            if (target.hurtServer(serverLevel, source, damage)) {
                hitAny = true;
                hitIds.add(target.getId());
                target.igniteForSeconds(2.0F);
                // 轻度击退，避免把目标推离紧随其后的穿刺路径
                target.knockback(0.16D, -fwdX, -fwdZ, source, damage);
                serverLevel.sendParticles(ParticleTypes.FLAME,
                        target.getX(), target.getY() + target.getBbHeight() * 0.55D, target.getZ(),
                        5, 0.25D, 0.25D, 0.25D, 0.05D);
            }
        }

        if (hitAny) {
            stack.hurtAndBreak(1, player, hand);
        }
        PENDING_SWEEP_HITS.put(player.getUUID(), new PendingSweepRecord(serverLevel.getGameTime(), hitIds));
    }

    private void startServerThrust(ServerPlayer player, InteractionHand hand) {
        if (!(player.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        float yawDeg = player.getYRot();
        float yawRad = yawDeg * Mth.DEG_TO_RAD;
        double dirX = -Mth.sin(yawRad);
        double dirZ = Mth.cos(yawRad);

        PendingSweepRecord pending = PENDING_SWEEP_HITS.remove(player.getUUID());
        Set<Integer> sweptIds = new HashSet<>();
        if (pending != null && serverLevel.getGameTime() - pending.gameTime <= 12L) {
            sweptIds.addAll(pending.hitIds);
        }

        HypostasisFxEntity vfx = HypostasisFxEntity.spawnHomaThrust(serverLevel, player, yawDeg, THRUST_ACTIVE_TICKS + 3);
        int vfxId = vfx != null ? vfx.getId() : -1;

        serverLevel.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.85F, 1.30F);
        serverLevel.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.TRIDENT_RIPTIDE_1.value(), SoundSource.PLAYERS, 0.65F, 1.40F);

        ServerThrustState state = new ServerThrustState(dirX, dirZ, hand, sweptIds, vfxId, player.position());
        SERVER_THRUST_STATES.put(player.getUUID(), state);

        // 启动帧立即执行一次贴身前方穿刺判定，避免与怪贴脸穿刺时漏判
        performThrustPierceHits(player, state);
    }

    public static void requestServerJumpCancel(ServerPlayer player) {
        ServerThrustState state = SERVER_THRUST_STATES.get(player.getUUID());
        if (state == null) {
            return;
        }
        state.jumpCancelQueued = true;
        if (state.tick >= MIN_THRUST_TICKS) {
            executeServerJumpCancel(player, state);
        }
    }

    private static void executeServerJumpCancel(ServerPlayer player, ServerThrustState state) {
        SERVER_THRUST_STATES.remove(player.getUUID(), state);
        ItemStack stack = player.getMainHandItem();
        ItemStack cooldownStack = stack.is(ModRegistry.STAFF_OF_HOMA.get())
                ? stack
                : new ItemStack(ModRegistry.STAFF_OF_HOMA.get());
        player.getCooldowns().removeCooldown(player.getCooldowns().getCooldownGroup(cooldownStack));
        player.getCooldowns().addCooldown(cooldownStack, JUMP_CANCEL_COOLDOWN_TICKS);

        // 缩短穿刺枪芒特效残留寿命，让特效随跳取消干脆收尾
        if (state.vfxEntityId >= 0) {
            Entity vfx = player.level().getEntity(state.vfxEntityId);
            if (vfx instanceof HypostasisFxEntity fx) {
                fx.shortenRemainingLife(2);
            }
        }
        if (player.level() instanceof ServerLevel serverLevel) {
            serverLevel.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.35F, 1.65F);
        }
    }

    private static void performThrustPierceHits(ServerPlayer player, ServerThrustState state) {
        if (!(player.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        ItemStack stack = player.getMainHandItem();
        if (!stack.is(ModRegistry.STAFF_OF_HOMA.get())) {
            return;
        }

        Vec3 from = state.lastPos;
        Vec3 to = player.position();
        Vec3 spearTip = to.add(state.dirX * 1.15D, 0.0D, state.dirZ * 1.15D);
        double minX = Math.min(Math.min(from.x, to.x), spearTip.x) - 0.85D;
        double minY = Math.min(from.y, to.y) - 0.35D;
        double minZ = Math.min(Math.min(from.z, to.z), spearTip.z) - 0.85D;
        double maxX = Math.max(Math.max(from.x, to.x), spearTip.x) + 0.85D;
        double maxY = Math.max(from.y, to.y) + 2.15D;
        double maxZ = Math.max(Math.max(from.z, to.z), spearTip.z) + 0.85D;

        List<LivingEntity> candidates = serverLevel.getEntitiesOfClass(LivingEntity.class,
                new AABB(minX, minY, minZ, maxX, maxY, maxZ),
                target -> isValidChargedTarget(player, target));

        DamageSource source = player.damageSources().playerAttack(player);
        for (LivingEntity target : candidates) {
            if (!state.thrustHitIds.add(target.getId())) {
                continue;
            }
            // 仅对刚才第一段横扫命中的目标清一次无敌帧，确保「横扫 -> 穿刺」两段伤害完整结算
            if (state.sweptIds.remove(target.getId()) && target.damageCooldownTime > 10) {
                target.damageCooldownTime = 0;
            }
            // 重击穿刺基础伤害 = 基础攻击力（含附魔）+ 自身 12% 最大生命值，并通过 playerAttack 自动吃被动增伤
            float damage = computeChargedThrustDamage(serverLevel, player, stack, target, source);
            if (target.hurtServer(serverLevel, source, damage)) {
                target.igniteForSeconds(3.0F);
                target.knockback(0.24D, -state.dirX, -state.dirZ, source, damage);
                serverLevel.sendParticles(ParticleTypes.FLAME,
                        target.getX(), target.getY() + target.getBbHeight() * 0.55D, target.getZ(),
                        10, 0.30D, 0.35D, 0.30D, 0.08D);
                if (!state.durabilitySpent) {
                    state.durabilitySpent = true;
                    stack.hurtAndBreak(1, player, state.hand);
                }
            }
        }
    }

    private static float computeSweepDamage(ServerLevel level, Player player, ItemStack stack,
                                            LivingEntity target, DamageSource source) {
        float baseAttack = (float) Math.max(1.0D, player.getAttributeValue(Attributes.ATTACK_DAMAGE));
        float enchanted = EnchantmentHelper.modifyDamage(level, stack, target, source, baseAttack);
        return Math.max(1.0F, enchanted * SWEEP_DAMAGE_MULTIPLIER);
    }

    private static float computeChargedThrustDamage(ServerLevel level, Player player, ItemStack stack,
                                                    LivingEntity target, DamageSource source) {
        float baseAttack = (float) Math.max(1.0D, player.getAttributeValue(Attributes.ATTACK_DAMAGE));
        float enchanted = EnchantmentHelper.modifyDamage(level, stack, target, source, baseAttack);
        float bonusHpDamage = Math.max(0.0F, player.getMaxHealth()) * CHARGED_THRUST_BONUS_HP_RATIO;
        return Math.max(1.0F, enchanted + bonusHpDamage);
    }

    private static boolean isValidChargedTarget(Player attacker, LivingEntity target) {
        if (target == attacker || !target.isAlive() || target.isSpectator()) {
            return false;
        }
        if (target instanceof ArmorStand stand && stand.isMarker()) {
            return false;
        }
        if (attacker.isAlliedTo(target)) {
            return false;
        }
        if (target instanceof TamableAnimal pet && pet.isOwnedBy(attacker)) {
            return false;
        }
        if (target instanceof Player other && !attacker.canHarmPlayer(other)) {
            return false;
        }
        return true;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                Consumer<Component> builder, TooltipFlag tooltipFlag) {
        builder.accept(Component.translatable("item.genshin_hypostases.staff_of_homa.desc")
                .withStyle(HypostasisElement.PYRO.chatColor));
        builder.accept(Component.translatable("item.genshin_hypostases.staff_of_homa.desc_low_hp")
                .withStyle(HypostasisElement.PYRO.chatColor));
        builder.accept(Component.translatable("item.genshin_hypostases.staff_of_homa.charged")
                .withStyle(ChatFormatting.GRAY));
    }

    @SubscribeEvent
    public static void onPlayerTickPost(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        ServerThrustState state = SERVER_THRUST_STATES.get(player.getUUID());
        if (state == null) {
            return;
        }
        ItemStack mainHand = player.getMainHandItem();
        if (!player.isAlive()
                || player.isPassenger()
                || player.isFallFlying()
                || !mainHand.is(ModRegistry.STAFF_OF_HOMA.get())) {
            SERVER_THRUST_STATES.remove(player.getUUID(), state);
            return;
        }

        state.tick++;
        if (state.tick <= THRUST_ACTIVE_TICKS) {
            player.resetFallDistance();
            performThrustPierceHits(player, state);
            state.lastPos = player.position();
        }

        if (state.jumpCancelQueued && state.tick >= MIN_THRUST_TICKS) {
            executeServerJumpCancel(player, state);
            return;
        }

        if (state.tick >= FULL_COOLDOWN_TICKS
                || (state.tick > THRUST_ACTIVE_TICKS && !player.getCooldowns().isOnCooldown(mainHand))) {
            SERVER_THRUST_STATES.remove(player.getUUID(), state);
        }
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        SERVER_THRUST_STATES.remove(id);
        PENDING_SWEEP_HITS.remove(id);
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        UUID id = event.getEntity().getUUID();
        SERVER_THRUST_STATES.remove(id);
        PENDING_SWEEP_HITS.remove(id);
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof Player player) {
            UUID id = player.getUUID();
            SERVER_THRUST_STATES.remove(id);
            PENDING_SWEEP_HITS.remove(id);
        }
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
        float ratio = NORMAL_HP_DAMAGE_RATIO;
        if (attacker.getHealth() < maxHealth * LOW_HP_THRESHOLD_RATIO) {
            ratio += LOW_HP_EXTRA_DAMAGE_RATIO;
        }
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
