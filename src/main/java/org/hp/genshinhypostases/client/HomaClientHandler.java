package org.hp.genshinhypostases.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.hp.genshinhypostases.ModRegistry;
import org.hp.genshinhypostases.item.StaffOfHomaItem;
import org.hp.genshinhypostases.network.HypostasisNetwork;
import org.jetbrains.annotations.Nullable;

// 护摩之杖客户端重击控制与专属第一/第三人称动作驱动（26.1.2 NeoForge）：
// 1. 负责本地平滑前冲位移、跳跃键缓冲检测、保底穿刺距离后取消后摇与防空中连跳控制；
// 2. 通过 IClientItemExtensions.applyForgeHandTransform 接管第一人称水平横扫 -> 收枪蓄刺 -> 向前平端穿刺全套手持动作；
// 3. 通过 HumanoidModel 客户端 Mixin 驱动第三人称及联机可见的躯干扭转横扫与压低身位前刺动画。
public final class HomaClientHandler {
    private static final int CANCEL_BLEND_TICKS = 4;
    private static final int EARLY_SWEEP_FOLLOW_TICKS = 5;

    @Nullable
    private static LocalThrustState activeState;
    private static int cancelSnapTicks;
    private static int earlySweepStartTick = -1;
    private static int earlySweepTicks;

    // 联机其他玩家穿刺特效实体存活记录（用于第三人称同步穿刺姿态）
    private static final Map<Integer, RemoteThrustTracker> REMOTE_THRUSTS = new HashMap<>();

    private static final class LocalThrustState {
        final double dirX;
        final double dirZ;
        int tick;
        boolean hadGroundContact;
        boolean prevJumpDown;
        boolean jumpCancelQueued;
        boolean packetSent;

        LocalThrustState(double dirX, double dirZ, boolean onGround, boolean initialJumpDown) {
            this.dirX = dirX;
            this.dirZ = dirZ;
            this.hadGroundContact = onGround;
            this.prevJumpDown = initialJumpDown;
        }
    }

    private static final class RemoteThrustTracker {
        int ticks;
        long lastSeenGameTime;

        RemoteThrustTracker(long gameTime) {
            this.lastSeenGameTime = gameTime;
        }
    }

    public static IClientItemExtensions createClientExtensions() {
        return new IClientItemExtensions() {
            @Override
            public boolean applyForgeHandTransform(PoseStack poseStack, PlayerRenderState playerRenderState, HumanoidArm arm,
                                                   ItemStack itemInHand, float partialTick,
                                                   float equipProcess, float swingProcess) {
                LocalPlayer player = Minecraft.getInstance().player;
                if (player == null) {
                    return false;
                }
                return HomaClientHandler.applyFirstPersonTransform(
                        poseStack, player, arm, itemInHand, partialTick);
            }
        };
    }

    public static void notifySweepTriggered(Player player) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.player == player) {
            earlySweepStartTick = player.tickCount;
            earlySweepTicks = EARLY_SWEEP_FOLLOW_TICKS;
        }
    }

    public static void markRemoteThrustActive(int playerId, long gameTime) {
        RemoteThrustTracker tracker = REMOTE_THRUSTS.get(playerId);
        if (tracker == null || gameTime - tracker.lastSeenGameTime > 4L) {
            REMOTE_THRUSTS.put(playerId, new RemoteThrustTracker(gameTime));
        } else if (gameTime > tracker.lastSeenGameTime) {
            tracker.ticks += (int) (gameTime - tracker.lastSeenGameTime);
            tracker.lastSeenGameTime = gameTime;
        }
    }

    public static void startLocalThrust(Player player) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.player != player) {
            return;
        }
        float yawRad = player.getYRot() * Mth.DEG_TO_RAD;
        double dirX = -Mth.sin(yawRad);
        double dirZ = Mth.cos(yawRad);
        boolean jumpDown = mc.options.keyJump.isDown();
        activeState = new LocalThrustState(dirX, dirZ, player.onGround(), jumpDown);
        earlySweepTicks = 0;
        cancelSnapTicks = 0;
    }

    public static boolean isLocalThrustActive(Player player) {
        Minecraft mc = Minecraft.getInstance();
        return activeState != null && mc.player == player;
    }

    public static void onMovementInput(MovementInputUpdateEvent event) {
        LocalThrustState state = activeState;
        if (state == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || event.getEntity() != mc.player) {
            return;
        }

        ClientInput clientInput = event.getInput();
        Input keys = clientInput.keyPresses;
        boolean jumpDown = keys.jump() || mc.options.keyJump.isDown();
        if (jumpDown && !state.prevJumpDown) {
            state.jumpCancelQueued = true;
            if (!state.packetSent) {
                state.packetSent = true;
                HypostasisNetwork.sendHomaJumpCancel();
            }
        }
        state.prevJumpDown = jumpDown;

        // 穿刺阶段锁定移动方向并抑制未达保底距离前的过早起跳
        if (state.tick < StaffOfHomaItem.THRUST_ACTIVE_TICKS) {
            clientInput.keyPresses = new Input(false, false, false, false, false, keys.shift(), false);
        } else if (state.jumpCancelQueued) {
            // 取消帧由统一短跳速度接管，避免与原版跳跃叠加过高
            clientInput.keyPresses = new Input(
                    keys.forward(), keys.backward(), keys.left(), keys.right(),
                    false, keys.shift(), keys.sprint());
        }
    }

    public static void onClientPlayerTickPre(PlayerTickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer localPlayer = mc.player;
        if (localPlayer == null || event.getEntity() != localPlayer) {
            return;
        }

        ItemStack mainHand = localPlayer.getMainHandItem();
        if (cancelSnapTicks > 0) {
            cancelSnapTicks--;
        }
        if (earlySweepTicks > 0 && (!localPlayer.isUsingItem() || !mainHand.is(ModRegistry.STAFF_OF_HOMA.get()))) {
            earlySweepTicks--;
        }
        if (!REMOTE_THRUSTS.isEmpty()) {
            long now = localPlayer.level().getGameTime();
            Iterator<Map.Entry<Integer, RemoteThrustTracker>> it = REMOTE_THRUSTS.entrySet().iterator();
            while (it.hasNext()) {
                if (now - it.next().getValue().lastSeenGameTime > 3L) {
                    it.remove();
                }
            }
        }

        LocalThrustState state = activeState;
        if (state == null) {
            return;
        }

        if (!localPlayer.isAlive()
                || localPlayer.isPassenger()
                || localPlayer.isFallFlying()
                || !mainHand.is(ModRegistry.STAFF_OF_HOMA.get())) {
            activeState = null;
            return;
        }

        state.tick++;
        if (localPlayer.onGround()) {
            state.hadGroundContact = true;
        }

        // 已完成保底穿刺距离且玩家按过跳跃键：立刻中止穿刺后摇、收住前冲惯性并开放下一次重击
        if (state.jumpCancelQueued && state.tick > StaffOfHomaItem.MIN_THRUST_TICKS) {
            Vec3 cur = localPlayer.getDeltaMovement();
            double hopY = state.hadGroundContact
                    ? StaffOfHomaItem.JUMP_CANCEL_HOP_Y
                    : Math.max(cur.y, 0.04D);
            localPlayer.setDeltaMovement(state.dirX * 0.14D, hopY, state.dirZ * 0.14D);
            localPlayer.getCooldowns().removeCooldown(localPlayer.getCooldowns().getCooldownGroup(mainHand));
            localPlayer.getCooldowns().addCooldown(mainHand, StaffOfHomaItem.JUMP_CANCEL_COOLDOWN_TICKS);
            activeState = null;
            cancelSnapTicks = CANCEL_BLEND_TICKS;
            return;
        }

        if (state.tick <= StaffOfHomaItem.THRUST_ACTIVE_TICKS) {
            double speed = state.tick <= 5
                    ? StaffOfHomaItem.THRUST_SPEED_FAST
                    : StaffOfHomaItem.THRUST_SPEED_TAPER;
            double curVy = localPlayer.getDeltaMovement().y;
            double vy = localPlayer.onGround() ? 0.0D : Math.max(curVy, -0.05D);
            localPlayer.setDeltaMovement(state.dirX * speed, vy, state.dirZ * speed);
            localPlayer.resetFallDistance();
            return;
        }

        // 未跳跃取消则进入穿刺后摇减速期，直到物品冷却或后摇结束
        if (state.tick <= StaffOfHomaItem.THRUST_ACTIVE_TICKS + 4) {
            Vec3 cur = localPlayer.getDeltaMovement();
            localPlayer.setDeltaMovement(cur.x * 0.45D, cur.y, cur.z * 0.45D);
        }
        if (state.tick >= StaffOfHomaItem.FULL_COOLDOWN_TICKS
                || !localPlayer.getCooldowns().isOnCooldown(mainHand)) {
            activeState = null;
        }
    }

    // ==================== 第一人称专属长枪横扫与向前穿刺手持动画 ====================

    private static boolean applyFirstPersonTransform(PoseStack poseStack, LocalPlayer player, HumanoidArm arm,
                                                     ItemStack itemInHand, float partialTick) {
        if (arm != player.getMainArm() || !itemInHand.is(ModRegistry.STAFF_OF_HOMA.get())) {
            return false;
        }
        int side = (arm == HumanoidArm.RIGHT) ? 1 : -1;

        if (player.isUsingItem() && player.getUsedItemHand() == InteractionHand.MAIN_HAND) {
            float elapsed = (StaffOfHomaItem.MAX_USE_DURATION_TICKS - player.getUseItemRemainingTicks()) + partialTick;
            applyFirstPersonSweepAndCoil(poseStack, side, elapsed);
            return true;
        }

        if (earlySweepTicks > 0 && earlySweepStartTick >= 0) {
            float sweepElapsed = (player.tickCount - earlySweepStartTick) + StaffOfHomaItem.SWEEP_TRIGGER_TICK + partialTick;
            if (sweepElapsed < 5.5F) {
                applyFirstPersonSweepAndCoil(poseStack, side, Math.min(5.0F, sweepElapsed));
                return true;
            }
            float blend = Mth.clamp((earlySweepTicks - partialTick) / 2.5F, 0.0F, 1.0F);
            applyFirstPersonPose(poseStack, side,
                    Mth.lerp(blend, 0.56F, -0.42F),
                    Mth.lerp(blend, -0.52F, -0.44F),
                    Mth.lerp(blend, -0.72F, -0.66F),
                    74.0F * blend, -70.0F * blend, 20.0F * blend);
            return true;
        }

        LocalThrustState state = activeState;
        if (state != null) {
            float t = Math.max(0.0F, state.tick - 1.0F + partialTick);
            if (t <= StaffOfHomaItem.THRUST_ACTIVE_TICKS) {
                float jab = easeOutCubic(Mth.clamp(t / 1.4F, 0.0F, 1.0F));
                float vibeX = t > 1.2F ? Mth.sin(t * 4.6F) * 0.012F : 0.0F;
                float vibeY = t > 1.2F ? Mth.cos(t * 5.2F) * 0.010F : 0.0F;
                float tx = Mth.lerp(jab, 0.34F, 0.22F) + vibeX;
                float ty = Mth.lerp(jab, -0.38F, -0.36F) + vibeY;
                float tz = Mth.lerp(jab, -0.46F, -1.08F);
                float yaw = Mth.lerp(jab, 8.0F, 4.0F);
                float pitch = Mth.lerp(jab, -65.0F, -66.0F);
                float roll = 4.0F + (t > 1.2F ? Mth.sin(t * 1.6F) * 8.0F : 0.0F);
                applyFirstPersonPose(poseStack, side, tx, ty, tz, yaw, pitch, roll);
            } else {
                float rec = smoothStep(Mth.clamp((t - StaffOfHomaItem.THRUST_ACTIVE_TICKS) / 6.0F, 0.0F, 1.0F));
                applyFirstPersonPose(poseStack, side,
                        Mth.lerp(rec, 0.22F, 0.56F),
                        Mth.lerp(rec, -0.36F, -0.52F),
                        Mth.lerp(rec, -1.08F, -0.72F),
                        Mth.lerp(rec, 4.0F, 0.0F),
                        Mth.lerp(rec, -66.0F, 0.0F),
                        Mth.lerp(rec, 4.0F, 0.0F));
            }
            return true;
        }

        if (cancelSnapTicks > 0) {
            float blend = smoothStep(Mth.clamp((cancelSnapTicks - partialTick) / CANCEL_BLEND_TICKS, 0.0F, 1.0F));
            applyFirstPersonPose(poseStack, side,
                    Mth.lerp(blend, 0.56F, 0.26F),
                    Mth.lerp(blend, -0.52F, -0.38F),
                    Mth.lerp(blend, -0.72F, -0.96F),
                    4.0F * blend, -56.0F * blend, 4.0F * blend);
            return true;
        }

        return false;
    }

    private static void applyFirstPersonSweepAndCoil(PoseStack poseStack, int side, float elapsed) {
        if (elapsed < 1.8F) {
            float u = easeOutQuad(Mth.clamp(elapsed / 1.8F, 0.0F, 1.0F));
            applyFirstPersonPose(poseStack, side,
                    Mth.lerp(u, 0.56F, 0.76F),
                    Mth.lerp(u, -0.52F, -0.44F),
                    Mth.lerp(u, -0.72F, -0.66F),
                    Mth.lerp(u, 0.0F, -58.0F),
                    Mth.lerp(u, 0.0F, -60.0F),
                    Mth.lerp(u, 0.0F, -14.0F));
        } else if (elapsed < 5.0F) {
            float s = easeOutCubic(Mth.clamp((elapsed - 1.8F) / 3.2F, 0.0F, 1.0F));
            float arcSin = Mth.sin(s * Mth.PI);
            float tx = Mth.lerp(s, 0.76F, -0.42F);
            float ty = -0.44F + arcSin * 0.08F;
            float tz = -0.66F - arcSin * 0.28F;
            float yaw = Mth.lerp(s, -58.0F, 74.0F);
            float pitch = Mth.lerp(s, -60.0F, -70.0F);
            float roll = Mth.lerp(s, -14.0F, 20.0F);
            applyFirstPersonPose(poseStack, side, tx, ty, tz, yaw, pitch, roll);
        } else {
            float u = smoothStep(Mth.clamp((elapsed - 5.0F) / 2.0F, 0.0F, 1.0F));
            applyFirstPersonPose(poseStack, side,
                    Mth.lerp(u, -0.42F, 0.34F),
                    Mth.lerp(u, -0.44F, -0.38F),
                    Mth.lerp(u, -0.66F, -0.46F),
                    Mth.lerp(u, 74.0F, 8.0F),
                    Mth.lerp(u, -70.0F, -65.0F),
                    Mth.lerp(u, 20.0F, 4.0F));
        }
    }

    private static void applyFirstPersonPose(PoseStack poseStack, int side,
                                             float tx, float ty, float tz,
                                             float yawDeg, float pitchDeg, float rollDeg) {
        poseStack.translate(tx * side, ty, tz);
        poseStack.rotate(Axis.YP.rotationDegrees(yawDeg * side));
        poseStack.rotate(Axis.XP.rotationDegrees(pitchDeg));
        poseStack.rotate(Axis.ZP.rotationDegrees(rollDeg * side));
    }

    // ==================== 第三人称与联机可见手臂/躯干横扫与前刺动画 ====================

    public static void applyThirdPersonPose(HumanoidModel<?> model, Player player, float partialTick) {
        if (!player.getMainHandItem().is(ModRegistry.STAFF_OF_HOMA.get())) {
            return;
        }
        boolean rightMain = player.getMainArm() == HumanoidArm.RIGHT;
        float side = rightMain ? 1.0F : -1.0F;
        ModelPart mainArm = rightMain ? model.rightArm : model.leftArm;
        ModelPart offArm = rightMain ? model.leftArm : model.rightArm;

        if (player.isUsingItem() && player.getUsedItemHand() == InteractionHand.MAIN_HAND) {
            float elapsed = (StaffOfHomaItem.MAX_USE_DURATION_TICKS - player.getUseItemRemainingTicks()) + partialTick;
            applyThirdPersonSweepAndCoil(model, mainArm, offArm, side, elapsed);
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == player) {
            if (earlySweepTicks > 0 && earlySweepStartTick >= 0) {
                float sweepElapsed = (player.tickCount - earlySweepStartTick) + StaffOfHomaItem.SWEEP_TRIGGER_TICK + partialTick;
                if (sweepElapsed < 5.5F) {
                    applyThirdPersonSweepAndCoil(model, mainArm, offArm, side, Math.min(5.0F, sweepElapsed));
                    return;
                }
            }
            LocalThrustState state = activeState;
            if (state != null) {
                float t = Math.max(0.0F, state.tick - 1.0F + partialTick);
                applyThirdPersonThrust(model, mainArm, offArm, side, t);
                return;
            }
        }

        RemoteThrustTracker remote = REMOTE_THRUSTS.get(player.getId());
        if (remote != null) {
            applyThirdPersonThrust(model, mainArm, offArm, side, remote.ticks + partialTick);
        }
    }

    private static void applyThirdPersonSweepAndCoil(HumanoidModel<?> model, ModelPart mainArm, ModelPart offArm,
                                                     float side, float elapsed) {
        if (elapsed < 1.8F) {
            float u = easeOutQuad(Mth.clamp(elapsed / 1.8F, 0.0F, 1.0F));
            model.body.yRot = Mth.lerp(u, model.body.yRot, 0.42F * side);
            mainArm.xRot = Mth.lerp(u, mainArm.xRot, -0.28F);
            mainArm.yRot = Mth.lerp(u, mainArm.yRot, 1.15F * side);
            mainArm.zRot = Mth.lerp(u, mainArm.zRot, 0.28F * side);
            offArm.xRot = Mth.lerp(u, offArm.xRot, -0.68F);
            offArm.yRot = Mth.lerp(u, offArm.yRot, -0.45F * side);
        } else if (elapsed < 5.0F) {
            float s = easeOutCubic(Mth.clamp((elapsed - 1.8F) / 3.2F, 0.0F, 1.0F));
            model.body.yRot = Mth.lerp(s, 0.42F, -0.54F) * side;
            mainArm.xRot = -0.32F - Mth.sin(s * Mth.PI) * 0.12F;
            mainArm.yRot = Mth.lerp(s, 1.15F, -1.12F) * side;
            mainArm.zRot = Mth.lerp(s, 0.28F, -0.24F) * side;
            offArm.xRot = -0.78F;
            offArm.yRot = Mth.lerp(s, -0.45F, 0.35F) * side;
        } else {
            float u = smoothStep(Mth.clamp((elapsed - 5.0F) / 2.0F, 0.0F, 1.0F));
            model.body.yRot = Mth.lerp(u, -0.54F, 0.20F) * side;
            mainArm.xRot = Mth.lerp(u, -0.32F, -0.14F);
            mainArm.yRot = Mth.lerp(u, -1.12F, 0.14F) * side;
            mainArm.zRot = Mth.lerp(u, -0.24F, 0.06F) * side;
            offArm.xRot = Mth.lerp(u, -0.78F, -0.48F);
            offArm.yRot = Mth.lerp(u, 0.35F, -0.32F) * side;
        }
    }

    private static void applyThirdPersonThrust(HumanoidModel<?> model, ModelPart mainArm, ModelPart offArm,
                                               float side, float t) {
        if (t <= StaffOfHomaItem.THRUST_ACTIVE_TICKS) {
            float jab = easeOutCubic(Mth.clamp(t / 1.4F, 0.0F, 1.0F));
            model.body.xRot = Math.max(model.body.xRot, 0.24F * jab);
            model.body.yRot = -0.18F * side * jab;
            mainArm.xRot = -0.22F;
            mainArm.yRot = -0.04F * side;
            mainArm.zRot = 0.05F * side;
            offArm.xRot = Mth.lerp(jab, -0.48F, 0.58F);
            offArm.yRot = 0.0F;
            offArm.zRot = -0.28F * side;
        } else {
            float rec = smoothStep(Mth.clamp((t - StaffOfHomaItem.THRUST_ACTIVE_TICKS) / 6.0F, 0.0F, 1.0F));
            float w = 1.0F - rec;
            model.body.xRot = Mth.lerp(w, model.body.xRot, 0.24F);
            model.body.yRot = Mth.lerp(w, model.body.yRot, -0.18F * side);
            mainArm.xRot = Mth.lerp(w, mainArm.xRot, -0.22F);
            mainArm.yRot = Mth.lerp(w, mainArm.yRot, -0.04F * side);
            mainArm.zRot = Mth.lerp(w, mainArm.zRot, 0.05F * side);
            offArm.xRot = Mth.lerp(w, offArm.xRot, 0.58F);
            offArm.zRot = Mth.lerp(w, offArm.zRot, -0.28F * side);
        }
    }

    private static float easeOutQuad(float t) {
        return 1.0F - (1.0F - t) * (1.0F - t);
    }

    private static float easeOutCubic(float t) {
        float inv = 1.0F - t;
        return 1.0F - inv * inv * inv;
    }

    private static float smoothStep(float t) {
        return t * t * (3.0F - 2.0F * t);
    }

    public static void clear() {
        activeState = null;
        cancelSnapTicks = 0;
        earlySweepTicks = 0;
        earlySweepStartTick = -1;
        REMOTE_THRUSTS.clear();
    }

    private HomaClientHandler() {
    }
}
