package com.starkarsenal.client;

import com.starkarsenal.Ability;
import com.starkarsenal.StarkArsenal;
import com.starkarsenal.Suit;
import com.starkarsenal.Weapon;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

public final class ArsenalHud {
    private static boolean failed;

    private ArsenalHud() {
    }

    static int rgb(int c) {
        return 0xFF000000 | c;
    }

    public static void render(GuiGraphics g, DeltaTracker dt) {
        if (failed) return;
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || mc.options.hideGui || !Suit.wearing(mc.player)) return;
            draw(g, mc);
        } catch (Throwable t) {
            failed = true;
            StarkArsenal.LOGGER.error("Arsenal HUD disabled after error", t);
        }
    }

    static void draw(GuiGraphics g, Minecraft mc) {
        int w = g.guiWidth(), h = g.guiHeight();
        var f = mc.font;
        long ms = net.minecraft.Util.getMillis();
        float pulse = 0.6f + 0.4f * (float) Math.sin(ms * 0.006);
        if (ClientState.shield > 0) edgeGlow(g, w, h, 0x4A9BFF, (int) (70 * pulse));
        if (ClientState.overdrive > 0) edgeGlow(g, w, h, 0xFF6A3D, (int) (60 * pulse));
        // with the scanner HUD (Universal Space Navigation) installed, its weapon panel shows these instead
        if (!net.neoforged.fml.ModList.get().isLoaded("universalspacenav")) {
            int x = w - 150, y = h - 78;
            g.fill(x - 6, y - 6, w - 6, h - 30, 0x99001018);
            g.renderOutline(x - 6, y - 6, 144, h - 30 - (y - 6), 0xAA35E6FF);

            Weapon wp = Weapon.of(ClientState.weapon);
            Ability ab = Ability.of(ClientState.ability);
            row(g, f, x, y, "[R] " + wp.label, wp.color, ClientState.wcd[wp.ordinal()], ClientState.wcdMax[wp.ordinal()]);
            row(g, f, x, y + 28, "[Y] " + ab.label, ab.color, ClientState.acd[ab.ordinal()], ClientState.acdMax[ab.ordinal()]);

            int sx = x;
            if (ClientState.shield > 0) {
                g.drawString(f, "SHIELD " + (ClientState.shield / 20) + "s", sx, y - 18, rgb(0x4A9BFF), false);
                sx += 62;
            }
            if (ClientState.overdrive > 0) {
                g.drawString(f, "OVERDRIVE", sx, y - 18, rgb(0xFF6A3D), false);
                sx += 60;
            }
            if (ClientState.hover) g.drawString(f, "HOVER", sx, y - 18, rgb(0x4AF0C8), false);
        }

        if (ClientState.locking) {
            int n = ClientState.locked.size();
            String s = n == 0 ? "ACQUIRING..." : "LOCKED x" + n;
            int cx = w / 2;
            g.drawCenteredString(f, s, cx, h / 2 + 22, rgb(n == 0 ? 0xFFD24A : 0xFF3D3D));
            int i = 0;
            for (int id : ClientState.locked) {
                var e = mc.level == null ? null : mc.level.getEntity(id);
                if (e != null) g.drawCenteredString(f, e.getName().getString(), cx, h / 2 + 34 + 10 * i++, rgb(0xFF8080));
            }
        }
    }

    static void edgeGlow(GuiGraphics g, int w, int h, int c, int a) {
        int top = (a << 24) | c;
        int none = c;
        g.fillGradient(0, 0, w, 36, top, none);
        g.fillGradient(0, h - 36, w, h, none, top);
    }

    static void row(GuiGraphics g, net.minecraft.client.gui.Font f, int x, int y, String label, int color, int cd, int max) {
        g.drawString(f, label, x, y, rgb(color), false);
        g.fill(x, y + 12, x + 132, y + 18, 0xFF10202A);
        float frac = cd <= 0 ? 1f : 1f - (cd / (float) Math.max(1, max));
        g.fill(x, y + 12, x + (int) (132 * frac), y + 18, cd <= 0 ? rgb(color) : 0xFF556677);
        if (cd > 0) g.drawString(f, String.format("%.1fs", cd / 20f), x + 100, y, 0xFFAAAAAA, false);
    }
}
