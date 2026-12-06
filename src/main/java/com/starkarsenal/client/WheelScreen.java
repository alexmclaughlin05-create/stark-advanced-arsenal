package com.starkarsenal.client;

import com.starkarsenal.Ability;
import com.starkarsenal.MarvelArms;
import com.starkarsenal.Weapon;
import com.starkarsenal.net.ActionPayload;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

/**
 * Eight-slot radial menu. Weapon wheel: Arsenal weapons on the four main directions,
 * Marvel's own suit weapons between them. Ability wheel: the four abilities.
 * Hold the key, move the mouse toward a slot and release (or click, or press 1-8).
 */
public final class WheelScreen extends Screen {
    private final boolean abilities;
    private int lastHover = -1;
    private int opened;
    // slot -> entry: 0 N, 1 NE, 2 E, 3 SE, 4 S, 5 SW, 6 W, 7 NW
    private static final int[][] OFF = {{0, -84}, {104, -60}, {140, 0}, {104, 60}, {0, 84}, {-104, 60}, {-140, 0}, {-104, -60}};

    public WheelScreen(boolean abilities) {
        super(Component.literal(abilities ? "Ability Wheel" : "Weapon Wheel"));
        this.abilities = abilities;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** Hold-to-show: the wheel stays open only while its key is held; letting go picks the highlighted slot. */
    @Override
    public void tick() {
        super.tick();
        if (opened++ < 3) return;
        var key = abilities ? ClientEvents.ABILITY_WHEEL : ClientEvents.WEAPON_WHEEL;
        long win = Minecraft.getInstance().getWindow().getWindow();
        if (!InputConstants.isKeyDown(win, key.getKey().getValue())) {
            if (lastHover >= 0) choose(lastHover);
            else onClose();
        }
    }

    /** entry kind: 0 arsenal weapon/ability, 1 marvel; returns -1 if the slot is empty. */
    private int entry(int slot) {
        if (slot % 2 == 0) return slot / 2;           // 0,2,4,6 -> entries 0..3
        if (abilities) return -1;
        return slot == 7 ? 3 : (slot - 1) / 2;        // 1,3,5 -> marvel 0..2, 7 -> free hand
    }

    private boolean isMarvel(int slot) {
        return !abilities && slot % 2 == 1;
    }

    private int hover(double mx, double my) {
        double dx = mx - width / 2.0, dy = my - height / 2.0;
        if (Math.sqrt(dx * dx + dy * dy) < 22) return -1;
        double ang = Math.toDegrees(Math.atan2(dx, -dy));   // 0 = up, clockwise
        int slot = (int) Math.round(((ang % 360) + 360) % 360 / 45.0) % 8;
        return entry(slot) < 0 ? -1 : slot;
    }

    private String label(int slot) {
        int e = entry(slot);
        if (isMarvel(slot)) return MarvelArms.LABELS[e];
        return abilities ? Ability.of(e).label : Weapon.of(e).label;
    }

    private int color(int slot) {
        int e = entry(slot);
        if (isMarvel(slot)) return MarvelArms.COLORS[e];
        return abilities ? Ability.of(e).color : Weapon.of(e).color;
    }

    private boolean current(int slot) {
        int e = entry(slot);
        if (isMarvel(slot)) {
            var p = Minecraft.getInstance().player;
            return p != null && MarvelArms.isHolding(p, e);
        }
        return e == (abilities ? ClientState.ability : ClientState.weapon);
    }

    private void choose(int slot) {
        int e = entry(slot);
        if (e < 0) return;
        if (isMarvel(slot)) {
            PacketDistributor.sendToServer(new ActionPayload(4, e, 0, List.of()));
        } else {
            PacketDistributor.sendToServer(new ActionPayload(abilities ? 1 : 0, e, 0, List.of()));
            if (abilities) ClientState.ability = e;
            else ClientState.weapon = e;
        }
        onClose();
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        g.fill(0, 0, width, height, 0x66000810);
        int cx = width / 2, cy = height / 2;
        g.drawCenteredString(font, title, cx, cy - 118, 0xFF35E6FF);
        if (!abilities) g.drawCenteredString(font, "Arsenal weapons N/E/S/W   |   Marvel suit weapons on the corners", cx, cy + 112, 0xFF8899AA);
        int hv = hover(mx, my);
        lastHover = hv;
        for (int i = 0; i < 8; i++) {
            if (entry(i) < 0) continue;
            int bx = cx + OFF[i][0], by = cy + OFF[i][1];
            int c = 0xFF000000 | color(i);
            boolean sel = i == hv, cur = current(i);
            g.fill(bx - 44, by - 16, bx + 44, by + 16, sel ? 0xDD103848 : 0xBB001018);
            g.renderOutline(bx - 44, by - 16, 88, 32, sel ? c : (cur ? 0xFFFFFFFF : (0x88000000 | color(i))));
            g.drawCenteredString(font, label(i), bx, by - 8, c);
            g.drawCenteredString(font, (isMarvel(i) ? "Marvel " : "") + "[" + (i + 1) + "]", bx, by + 3, 0xFF8899AA);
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
        if (key >= 49 && key <= 56) {
            int slot = key - 49;
            if (entry(slot) >= 0) {
                choose(slot);
                return true;
            }
        }
        if (ClientEvents.WEAPON_WHEEL.matches(key, scan) || ClientEvents.ABILITY_WHEEL.matches(key, scan)) {
            onClose();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }
}
