package com.example.autohit;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

public class AutoHitClient implements ClientModInitializer {
    private static final double AIM_RANGE = 4.0;   // дистанция захвата, блоки
    private static final double AIM_FOV = 30.0;    // угол от прицела, градусы
    private static final double AIM_SPEED = 6.0;   // макс. градусов за тик

    private boolean enabled = false;
    private boolean aimEnabled = false;
    private boolean autoMode = false;

    private static final double AUTO_RANGE = 3.0;  // чтобы цель доставалась ударом
    private static final double AUTO_SPEED = 25.0; // градусов за тик в авторежиме

    @Override
    public void onInitializeClient() {
        KeyMapping toggle = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.autohit.toggle", InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_R, KeyMapping.Category.MISC));

        KeyMapping aimToggle = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.autohit.aim", InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_G, KeyMapping.Category.MISC));

        KeyMapping autoToggle = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.autohit.auto", InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_V, KeyMapping.Category.MISC));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (autoToggle.consumeClick()) {
                autoMode = !autoMode;
                if (client.player != null) {
                    client.player.sendOverlayMessage(
                            Component.literal("Полный авто: " + (autoMode ? "ВКЛ" : "ВЫКЛ")));
                }
            }
            while (aimToggle.consumeClick()) {
                aimEnabled = !aimEnabled;
                if (client.player != null) {
                    client.player.sendOverlayMessage(
                            Component.literal("Доводка: " + (aimEnabled ? "ВКЛ" : "ВЫКЛ")));
                }
            }
            if (aimEnabled || autoMode) assistAim(client);
            while (toggle.consumeClick()) {
                enabled = !enabled;
                if (client.player != null) {
                    client.player.sendOverlayMessage(
                            Component.literal("AutoHit: " + (enabled ? "ВКЛ" : "ВЫКЛ")));
                }
            }
            if (enabled || autoMode) tryAttack(client);
        });
    }

    private void assistAim(Minecraft client) {
        if (client.player == null || client.level == null || client.screen != null) return;
        if (client.player.isSpectator()) return;

        Vec3 eye = client.player.getEyePosition();
        double limit = autoMode ? 1000.0 : AIM_FOV; // авто: цель с любой стороны
        double range = autoMode ? AUTO_RANGE : AIM_RANGE;
        double best = limit;
        double bestYaw = 0, bestPitch = 0;

        // выбираем цель, ближайшую к прицелу
        for (Entity e : client.level.entitiesForRendering()) {
            if (e == client.player || !(e instanceof LivingEntity target)) continue;
            if (target instanceof ArmorStand || !target.isAlive() || target.isInvisible()) continue;
            if (target instanceof TamableAnimal pet && pet.isTame()) continue;
            Vec3 d = target.getBoundingBox().getCenter().subtract(eye);
            if (d.length() > range || !client.player.hasLineOfSight(target)) continue;

            double yaw = Math.toDegrees(Math.atan2(d.z, d.x)) - 90.0;
            double pitch = -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z)));
            double dYaw = Mth.wrapDegrees(yaw - client.player.getYRot());
            double dPitch = pitch - client.player.getXRot();
            double angle = Math.hypot(dYaw, dPitch);
            if (angle < best) {
                best = angle;
                bestYaw = dYaw;
                bestPitch = dPitch;
            }
        }
        if (best >= limit || best < 1.0) return;

        double k = Math.min(1.0, (autoMode ? AUTO_SPEED : AIM_SPEED) / best);
        // turn() умножает значения на 0.15, поэтому делим
        client.player.turn(bestYaw * k / 0.15, bestPitch * k / 0.15);
    }

    private void tryAttack(Minecraft client) {
        if (client.player == null || client.gameMode == null || client.screen != null) return;
        // не бьём, пока едим, натягиваем лук или держим щит
        if (client.player.isSpectator() || client.player.isUsingItem()) return;

        // hitResult уже учитывает дальность удара и стены
        if (!(client.hitResult instanceof EntityHitResult hit)) return;
        if (!(hit.getEntity() instanceof LivingEntity target)) return;
        if (target instanceof ArmorStand || !target.isAlive()) return;

        // ждём полной перезарядки, чтобы урон был максимальным
        if (client.player.getAttackStrengthScale(0.0f) < 1.0f) return;

        client.gameMode.attack(client.player, target);
        client.player.swing(InteractionHand.MAIN_HAND);
    }
}
