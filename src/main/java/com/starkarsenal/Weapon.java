package com.starkarsenal;

public enum Weapon {
    REPULSOR("Repulsor Burst", 0x35E6FF, 20, 2f),
    VOLLEY("Lock-On Volley", 0xFF6A3D, 160, 3f),
    BEAM("Plasma Beam", 0xFF3DDB, 10, 0f),
    SHOCKWAVE("Shockwave Pulse", 0xFFD24A, 100, 6f);

    public final String label;
    public final int color;
    public final int cooldown;
    public final float cost;

    Weapon(String label, int color, int cooldown, float cost) {
        this.label = label;
        this.color = color;
        this.cooldown = cooldown;
        this.cost = cost;
    }

    public static Weapon of(int i) {
        Weapon[] v = values();
        return v[Math.floorMod(i, v.length)];
    }
}
