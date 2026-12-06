package com.starkarsenal.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;

/** Smooth wheel typeface (Rajdhani, SIL OFL). */
final class WheelFont {
    private static final Style MEDIUM = Style.EMPTY.withFont(ResourceLocation.fromNamespaceAndPath("starkarsenal", "hud"));
    private static final Style BOLD = Style.EMPTY.withFont(ResourceLocation.fromNamespaceAndPath("starkarsenal", "hudb"));

    private WheelFont() {
    }

    static Component c(String s, boolean bold) {
        return Component.literal(s).withStyle(bold ? BOLD : MEDIUM);
    }

    static int w(Font f, String s, boolean bold) {
        return f.width(c(s, bold));
    }

    static void draw(GuiGraphics g, Font f, String s, int x, int y, int color, boolean bold) {
        g.drawString(f, c(s, bold), x, y - 1, color, false);
    }

    static void center(GuiGraphics g, Font f, String s, int cx, int y, int color, boolean bold) {
        draw(g, f, s, cx - w(f, s, bold) / 2, y, color, bold);
    }
}
