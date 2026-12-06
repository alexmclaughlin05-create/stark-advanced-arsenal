package com.starkarsenal.client;

import com.starkarsenal.Ability;
import com.starkarsenal.Weapon;
import com.starkarsenal.net.ActionPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

/** Four-slot radial menu: up, right, down, left. Move the mouse toward a slot and click (or press 1-4). */
public final class WheelScreen extends Screen {
    private final boolean abilities;

    public WheelScreen(boolean abilities) {
        super(Component.literal(abilities ? "Ability Wheel" : "Weapon Wheel"));
        this.abilities = abilities;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private int hover(double mx, double my) {
        double dx = mx - width / 2.0, dy = my - height / 2.0;
        if (Math.sqrt(dx * dx + dy * dy) < 18) return -1;
        if (Math.abs(dx) > Math.abs(dy)) return dx > 0 ? 1 : 3;
        return dy < 0 ? 0 : 2;
    }

    private String label(int i) {
        return abilities ? Ability.of(i).label : Weapon.of(i).label;
    }

    private int color(int i) {
        return abilities ? Ability.of(i).color : Weapon.of(i).color;
    }

    private int current() {
        return abilities ? ClientState.ability : ClientState.weapon;
    }

    private void choose(int i) {
        PacketDistributor.sendToServer(new ActionPayload(abilities ? 1 : 0, i, 0, List.of()));
        if (abilities) ClientState.ability = i;
        else ClientState.weapon = i;
        onClose();
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        g.fill(0, 0, width, height, 0x66000810);
        int cx = width / 2, cy = height / 2;
        g.drawCenteredString(font, title, cx, cy - 92, 0xFF35E6FF);
        int hv = hover(mx, my);
        int[][] off = {{0, -56}, {96, 0}, {0, 56}, {-96, 0}};
        for (int i = 0; i < 4; i++) {
            int bx = cx + off[i][0], by = cy + off[i][1];
            int c = 0xFF000000 | color(i);
            boolean sel = i == hv, cur = i == current();
            g.fill(bx - 46, by - 16, bx + 46, by + 16, sel ? 0xDD103848 : 0xBB001018);
            g.renderOutline(bx - 46, by - 16, 92, 32, sel ? c : (cur ? 0xFFFFFFFF : (0x88000000 | color(i))));
            g.drawCenteredString(font, label(i), bx, by - 8, c);
            g.drawCenteredString(font, "[" + (i + 1) + "]", bx, by + 3, 0xFF8899AA);
        }
        g.fill(cx - 3, cy - 3, cx + 3, cy + 3, 0xFF35E6FF);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int hv = hover(mx, my);
        if (hv >= 0) {
            choose(hv);
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key >= 49 && key <= 52) {
            choose(key - 49);
            return true;
        }
        if (ClientEvents.WEAPON_WHEEL.matches(key, scan) || ClientEvents.ABILITY_WHEEL.matches(key, scan)) {
            onClose();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }
}
