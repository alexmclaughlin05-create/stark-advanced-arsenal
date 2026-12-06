package com.starkarsenal;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/** The Marvel mod's own held suit weapons, so the wheel can pull them into your hand. Index 3 = free hand. */
public final class MarvelArms {
    public static final String[] IDS = {"marvel:repulsor", "marvel:unibeam", "marvel:photon_blast"};
    public static final String[] LABELS = {"Repulsor", "Unibeam", "Photon Blast", "Free Hand"};
    public static final int[] COLORS = {0x9FE8FF, 0xFFE066, 0xFF9F43, 0xAAB7C4};

    private MarvelArms() {
    }

    public static boolean isHolding(net.minecraft.world.entity.player.Player p, int index) {
        if (index < 0 || index >= IDS.length) return false;
        return BuiltInRegistries.ITEM.getKey(p.getMainHandItem().getItem()).toString().equals(IDS[index]);
    }

    public static void equip(ServerPlayer sp, int index) {
        Inventory inv = sp.getInventory();
        if (index == 3) {
            for (int i = 0; i < 9; i++) {
                if (inv.items.get(i).isEmpty()) {
                    select(sp, i);
                    return;
                }
            }
            sp.displayClientMessage(Component.literal("No empty hotbar slot"), true);
            return;
        }
        if (index < 0 || index >= IDS.length) return;
        var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(IDS[index]));
        int found = -1;
        for (int i = 0; i < inv.items.size(); i++) {
            if (inv.items.get(i).is(item)) {
                found = i;
                if (i < 9) break;
            }
        }
        if (found < 0) {
            sp.displayClientMessage(Component.literal("No " + LABELS[index] + " in your inventory"), true);
            return;
        }
        if (found < 9) {
            select(sp, found);
            return;
        }
        int sel = inv.selected;
        ItemStack held = inv.items.get(sel);
        inv.items.set(sel, inv.items.get(found));
        inv.items.set(found, held);
        select(sp, sel);
    }

    private static void select(ServerPlayer sp, int slot) {
        sp.getInventory().selected = slot;
        sp.connection.send(new ClientboundSetCarriedItemPacket(slot));
    }
}
