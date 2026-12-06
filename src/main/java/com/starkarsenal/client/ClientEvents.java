package com.starkarsenal.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.starkarsenal.Ability;
import com.starkarsenal.StarkArsenal;
import com.starkarsenal.Suit;
import com.starkarsenal.Weapon;
import com.starkarsenal.net.ActionPayload;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

public final class ClientEvents {
    static final String CATEGORY = "key.categories.starkarsenal";
    public static final KeyMapping WEAPON_WHEEL = new KeyMapping("key.starkarsenal.weapon_wheel",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_V, CATEGORY);
    public static final KeyMapping ABILITY_WHEEL = new KeyMapping("key.starkarsenal.ability_wheel",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_B, CATEGORY);
    public static final KeyMapping FIRE = new KeyMapping("key.starkarsenal.fire",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, CATEGORY);
    public static final KeyMapping ABILITY = new KeyMapping("key.starkarsenal.ability",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_C, CATEGORY);

    private ClientEvents() {
    }

    @EventBusSubscriber(modid = StarkArsenal.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModBus {
        @SubscribeEvent
        public static void keys(RegisterKeyMappingsEvent e) {
            e.register(WEAPON_WHEEL);
            e.register(ABILITY_WHEEL);
            e.register(FIRE);
            e.register(ABILITY);
        }

        @SubscribeEvent
        public static void layers(RegisterGuiLayersEvent e) {
            e.registerAboveAll(ResourceLocation.fromNamespaceAndPath(StarkArsenal.MODID, "hud"), ArsenalHud::render);
        }
    }

    private static boolean fireDown;

    @EventBusSubscriber(modid = StarkArsenal.MODID, value = Dist.CLIENT)
    public static final class GameBus {
        @SubscribeEvent
        public static void tick(ClientTickEvent.Post e) {
            Minecraft mc = Minecraft.getInstance();
            LocalPlayer p = mc.player;
            if (p == null) return;
            boolean suit = Suit.wearing(p);

            while (WEAPON_WHEEL.consumeClick()) if (suit && mc.screen == null) mc.setScreen(new WheelScreen(false));
            while (ABILITY_WHEEL.consumeClick()) if (suit && mc.screen == null) mc.setScreen(new WheelScreen(true));
            while (ABILITY.consumeClick()) {
                if (suit && mc.screen == null) PacketDistributor.sendToServer(new ActionPayload(3, 0, 0, List.of()));
            }

            // fire key (held)
            boolean down = suit && mc.screen == null && FIRE.isDown();
            Weapon w = Weapon.of(ClientState.weapon);
            if (down && !fireDown) {
                ClientState.locked.clear();
                ClientState.locking = w == Weapon.VOLLEY;
                if (w != Weapon.VOLLEY) PacketDistributor.sendToServer(new ActionPayload(2, 0, 0, List.of()));
            }
            if (down && w == Weapon.VOLLEY) collectTargets(p);
            if (!down && fireDown) {
                if (w == Weapon.VOLLEY) {
                    PacketDistributor.sendToServer(new ActionPayload(2, 0, 1, new ArrayList<>(ClientState.locked)));
                } else {
                    PacketDistributor.sendToServer(new ActionPayload(2, 0, 1, List.of()));
                }
                ClientState.locked.clear();
                ClientState.locking = false;
            }
            fireDown = down;

            // hover lock: hold altitude
            if (suit && ClientState.hover && !p.onGround() && !p.getAbilities().flying) {
                Vec3 v = p.getDeltaMovement();
                double y = 0;
                if (mc.options.keyJump.isDown()) y = 0.25;
                else if (mc.options.keyShift.isDown()) y = -0.25;
                p.setDeltaMovement(v.x * 0.9, y, v.z * 0.9);
            }
        }
    }

    /** Collects living entities near the crosshair (within ~14 degrees, 48 blocks, line of sight). */
    static void collectTargets(LocalPlayer p) {
        Vec3 eye = p.getEyePosition();
        Vec3 look = p.getLookAngle();
        double cos = Math.cos(Math.toRadians(14));
        for (LivingEntity le : p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(48),
                e -> e != p && e.isAlive() && !e.isInvisible())) {
            Vec3 to = le.getBoundingBox().getCenter().subtract(eye);
            double d = to.length();
            if (d < 2 || d > 48) continue;
            if (to.normalize().dot(look) < cos) continue;
            if (!p.hasLineOfSight(le)) continue;
            if (ClientState.locked.size() < 6) ClientState.locked.add(le.getId());
        }
        ClientState.locked.removeIf(id -> {
            var en = p.level().getEntity(id);
            return en == null || !en.isAlive() || en.distanceTo(p) > 52;
        });
    }
}
