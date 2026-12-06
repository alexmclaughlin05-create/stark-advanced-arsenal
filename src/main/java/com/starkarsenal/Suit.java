package com.starkarsenal;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** Detects the Marvel mod's Iron Man family suits and handles their energy. No compile-time dependency on Marvel. */
public final class Suit {
    private static final ResourceLocation ENERGY = ResourceLocation.parse("marvel:energy");

    private Suit() {
    }

    private static boolean isSuit(ItemStack s) {
        if (s.isEmpty()) return false;
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(s.getItem());
        if (!"marvel".equals(id.getNamespace())) return false;
        String p = id.getPath();
        return p.contains("iron_man") || p.contains("war_machine") || p.contains("iron_patriot");
    }

    public static boolean wearing(Player p) {
        return isSuit(p.getItemBySlot(EquipmentSlot.HEAD)) && isSuit(p.getItemBySlot(EquipmentSlot.CHEST));
    }

    @SuppressWarnings("unchecked")
    private static DataComponentType<Float> type() {
        DataComponentType<?> t = BuiltInRegistries.DATA_COMPONENT_TYPE.get(ENERGY);
        return (DataComponentType<Float>) t;
    }

    /** Energy 0-100 of the chestplate, or -1 when it cannot be read (then actions are free). */
    public static float energy(Player p) {
        DataComponentType<Float> t = type();
        if (t == null) return -1f;
        Float f = p.getItemBySlot(EquipmentSlot.CHEST).get(t);
        return f == null ? -1f : f;
    }

    public static boolean canSpend(Player p, float cost) {
        float e = energy(p);
        return e < 0 || e >= cost;
    }

    public static void spend(Player p, float cost) {
        if (cost <= 0) return;
        DataComponentType<Float> t = type();
        if (t == null) return;
        ItemStack chest = p.getItemBySlot(EquipmentSlot.CHEST);
        Float f = chest.get(t);
        if (f == null) return;
        chest.set(t, Math.max(0f, f - cost));
    }
}
