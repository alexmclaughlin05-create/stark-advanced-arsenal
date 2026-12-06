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

    /** type 0 Arsenal weapon/ability, 1 Marvel suit weapon, 2 suit ability (Marvel Legacy / Integrated Superheroes). */
    private record Item(int type, int idx, SuitPowers.Power power, String label, int color) {
    }

    private final List<Item> items = new java.util.ArrayList<>();

    public WheelScreen(boolean abilities) {
        super(Component.literal(abilities ? "Ability Wheel" : "Weapon Wheel"));
        this.abilities = abilities;
        if (abilities) {
            for (int i = 0; i < 4; i++) items.add(new Item(0, i, null, Ability.of(i).label, Ability.of(i).color));
        } else {
            for (int i = 0; i < 4; i++) items.add(new Item(0, i, null, Weapon.of(i).label, Weapon.of(i).color));
            for (int i = 0; i < 4; i++) items.add(new Item(1, i, null, MarvelArms.LABELS[i], MarvelArms.COLORS[i]));
            for (var p : SuitPowers.list()) items.add(new Item(2, p.slot(), p, p.label(), 0xFFB347));
        }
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

    private int px(int i) {
        double a = Math.toRadians(i * 360.0 / items.size() - 90.0);
        return (int) Math.round(Math.cos(a) * (items.size() > 6 ? 170 : 140));
    }

    private int py(int i) {
        double a = Math.toRadians(i * 360.0 / items.size() - 90.0);
        return (int) Math.round(Math.sin(a) * (items.size() > 6 ? 100 : 84));
    }

    private int hover(double mx, double my) {
        double dx = mx - width / 2.0, dy = my - height / 2.0;
        if (Math.sqrt(dx * dx + dy * dy) < 22 || items.isEmpty()) return -1;
        double ang = Math.toDegrees(Math.atan2(dx, -dy));   // 0 = up, clockwise
        return (int) Math.round(((ang % 360) + 360) % 360 / (360.0 / items.size())) % items.size();
    }

    private boolean current(int i) {
        Item it = items.get(i);
        if (it.type() == 1) {
            var p = Minecraft.getInstance().player;
            return p != null && MarvelArms.isHolding(p, it.idx());
        }
        if (it.type() == 2) return false;
        return it.idx() == (abilities ? ClientState.ability : ClientState.weapon);
    }

    private void choose(int i) {
        if (i < 0 || i >= items.size()) return;
        Item it = items.get(i);
        if (it.type() == 2) {
            SuitPowers.use(it.power());
        } else if (it.type() == 1) {
            PacketDistributor.sendToServer(new ActionPayload(4, it.idx(), 0, List.of()));
        } else {
            PacketDistributor.sendToServer(new ActionPayload(abilities ? 1 : 0, it.idx(), 0, List.of()));
            if (abilities) ClientState.ability = it.idx();
            else ClientState.weapon = it.idx();
        }
        onClose();
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        g.fill(0, 0, width, height, 0x66000810);
        int cx = width / 2, cy = height / 2;
        g.drawCenteredString(font, title, cx, cy - 130, 0xFF35E6FF);
        if (!abilities) g.drawCenteredString(font, "Arsenal weapons  |  Marvel suit weapons  |  Suit abilities (orange)", cx, cy + 126, 0xFF8899AA);
        int hv = hover(mx, my);
        lastHover = hv;
        for (int i = 0; i < items.size(); i++) {
            Item it = items.get(i);
            int bx = cx + px(i), by = cy + py(i);
            int c = 0xFF000000 | it.color();
            boolean sel = i == hv, cur = current(i);
            g.fill(bx - 44, by - 16, bx + 44, by + 16, sel ? 0xDD103848 : 0xBB001018);
            g.renderOutline(bx - 44, by - 16, 88, 32, sel ? c : (cur ? 0xFFFFFFFF : (0x88000000 | it.color())));
            g.drawCenteredString(font, it.label(), bx, by - 8, c);
            g.drawCenteredString(font, (it.type() == 1 ? "Marvel " : "") + (i < 9 ? "[" + (i + 1) + "]" : ""), bx, by + 3, 0xFF8899AA);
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
        if (key >= 49 && key <= 57) {
            int slot = key - 49;
            if (slot < items.size()) {
                choose(slot);
                return true;
            }
        }
        // holding the wheel key sends repeat presses here; closing on them made the wheel flicker, so the
        // release check in tick() is the only thing that closes it
        if (ClientEvents.WEAPON_WHEEL.matches(key, scan) || ClientEvents.ABILITY_WHEEL.matches(key, scan)) {
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }
}
