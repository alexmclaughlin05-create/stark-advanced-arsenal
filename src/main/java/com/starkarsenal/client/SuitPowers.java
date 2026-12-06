package com.starkarsenal.client;

import com.starkarsenal.StarkArsenal;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/** Reads the Iron Man suit abilities that Marvel Legacy / Integrated Superheroes give you, and fires them for the wheel. */
@EventBusSubscriber(modid = StarkArsenal.MODID, value = Dist.CLIENT)
public final class SuitPowers {
    private static final String LEGACY = "com.stxllarplanes.marvellegacy.";
    private static int releaseIn = -1;
    private static String releaseName;
    private static int releaseSlot;

    private SuitPowers() {
    }

    public record Power(int slot, String name) {
        public String label() {
            StringBuilder sb = new StringBuilder();
            for (String w : name.replace('_', ' ').replace('-', ' ').trim().split("\\s+")) {
                if (w.isEmpty()) continue;
                if (sb.length() > 0) sb.append(' ');
                sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1).toLowerCase(Locale.ROOT));
            }
            return sb.toString();
        }
    }

    private static Class<?> cls(String n) throws ClassNotFoundException {
        try {
            return Class.forName(LEGACY + n, false, Thread.currentThread().getContextClassLoader());
        } catch (Throwable t) {
            return Class.forName(LEGACY + n);
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static List<Power> list() {
        List<Power> out = new ArrayList<>();
        try {
            var p = Minecraft.getInstance().player;
            if (p == null) return out;
            Object sup = cls("init.AttachmentsRegistry").getField("PLAYER_DATA").get(null);
            Object data = p.getData((AttachmentType) ((Supplier) sup).get());
            var gap = data.getClass().getMethod("getActivePower", int.class);
            for (int i = 0; i < 8; i++) {
                Object pw;
                try {
                    pw = gap.invoke(data, i);
                } catch (Throwable t) {
                    break;
                }
                if (pw == null) continue;
                String name = (String) pw.getClass().getMethod("getName").invoke(pw);
                if (name == null || name.isEmpty() || name.equals("none")) continue;
                out.add(new Power(i, name));
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    private static void send(String phase, String name, int slot) {
        try {
            Object pkt = cls("network.packet.PowerHandlerPacket")
                    .getConstructor(String.class, String.class, int.class).newInstance(phase, name, slot);
            PacketDistributor.sendToServer((CustomPacketPayload) pkt);
        } catch (Throwable t) {
            StarkArsenal.LOGGER.warn("Could not trigger suit ability {}: {}", name, t.toString());
        }
    }

    public static void use(Power p) {
        send("press", p.name(), p.slot());
        releaseName = p.name();
        releaseSlot = p.slot();
        releaseIn = 8;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        if (releaseIn >= 0 && --releaseIn < 0) send("release", releaseName, releaseSlot);
    }
}
