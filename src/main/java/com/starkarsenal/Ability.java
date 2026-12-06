package com.starkarsenal;

public enum Ability {
    SHIELD("Energy Shield", 0x4A9BFF, 400, 5f),
    OVERDRIVE("Overdrive", 0xFF6A3D, 600, 10f),
    DASH("Boost Dash", 0x35E6FF, 60, 3f),
    HOVER("Hover Lock", 0x4AF0C8, 20, 0f);

    public final String label;
    public final int color;
    public final int cooldown;
    public final float cost;

    Ability(String label, int color, int cooldown, float cost) {
        this.label = label;
        this.color = color;
        this.cooldown = cooldown;
        this.cost = cost;
    }

    public static Ability of(int i) {
        Ability[] v = values();
        return v[Math.floorMod(i, v.length)];
    }
}
