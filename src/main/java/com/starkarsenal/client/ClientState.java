package com.starkarsenal.client;

import java.util.List;

public final class ClientState {
    public static int weapon, ability;
    public static boolean hover;
    public static int shield, overdrive;
    public static final int[] wcd = new int[4], acd = new int[4];
    public static final int[] wcdMax = {20, 160, 10, 100}, acdMax = {400, 600, 60, 20};
    /** Entity ids locked by the Lock-On Volley while the fire key is held. */
    public static final java.util.LinkedHashSet<Integer> locked = new java.util.LinkedHashSet<>();
    public static boolean locking;

    private ClientState() {
    }

    public static void apply(List<Integer> d) {
        if (d.size() < 13) return;
        weapon = d.get(0);
        ability = d.get(1);
        hover = d.get(2) == 1;
        shield = d.get(3);
        overdrive = d.get(4);
        for (int i = 0; i < 4; i++) {
            wcd[i] = d.get(5 + i);
            acd[i] = d.get(9 + i);
        }
    }
}
