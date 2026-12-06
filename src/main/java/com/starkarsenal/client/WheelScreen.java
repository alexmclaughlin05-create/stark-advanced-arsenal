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
        if (Math.sqrt(dx * dx + dy * dy) < 40 || items.isEmpty()) return -1;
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

    private static int a(int rgb, int al) {
        return (al << 24) | (rgb & 0xFFFFFF);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        g.fill(0, 0, width, height, 0x55000810);
        int cx = width / 2, cy = height / 2;
        int n = items.size();
        int hv = hover(mx, my);
        lastHover = hv;
        float r0 = 70f, r1 = 124f;
        float half = (float) Math.PI / n - 0.03f;
        int cyan = 0x35E6FF;
        HudGfx.begin(g);
        HudGfx.arc(cx, cy, r0 - 10, 0f, (float) (Math.PI * 2), 1.0f, a(cyan, 90), a(cyan, 90));
        HudGfx.arc(cx, cy, r1 + 10, 0f, (float) (Math.PI * 2), 1.0f, a(cyan, 60), a(cyan, 60));
        for (int i = 0; i < n; i++) {
            Item it = items.get(i);
            float th = (float) (i * Math.PI * 2 / n - Math.PI / 2);
            boolean sel = i == hv, cur = current(i);
            int col = it.color();
            HudGfx.sector(cx, cy, r0, r1, th - half, th + half, a(col, sel ? 170 : 44), a(col, sel ? 90 : 14));
            int edge = a(sel ? 0xFFFFFF : col, sel ? 255 : 150);
            HudGfx.arc(cx, cy, r1, th - half, th + half, sel ? 2.0f : 1.2f, edge, edge);
            HudGfx.arc(cx, cy, r0, th - half, th + half, 1.0f, a(col, sel ? 230 : 100), a(col, sel ? 230 : 100));
            float ax = (float) Math.cos(th - half), ay = (float) Math.sin(th - half);
            HudGfx.line(cx + ax * r0, cy + ay * r0, cx + ax * r1, cy + ay * r1, 1.0f, a(col, 110));
            ax = (float) Math.cos(th + half);
            ay = (float) Math.sin(th + half);
            HudGfx.line(cx + ax * r0, cy + ay * r0, cx + ax * r1, cy + ay * r1, 1.0f, a(col, 110));
            if (cur) {
                float tx = cx + (float) Math.cos(th) * (r1 + 10);
                float ty = cy + (float) Math.sin(th) * (r1 + 10);
                HudGfx.line(tx - 3, ty, tx + 3, ty, 2.0f, a(0xFFFFFF, 255));
            }
        }
        HudGfx.end();
        for (int i = 0; i < n; i++) {
            Item it = items.get(i);
            float th = (float) (i * Math.PI * 2 / n - Math.PI / 2);
            boolean sel = i == hv;
            int col = 0xFF000000 | it.color();
            if (i < 9) {
                WheelFont.center(g, font, String.valueOf(i + 1), cx + Math.round((float) Math.cos(th) * (r0 + r1) / 2),
                        cy + Math.round((float) Math.sin(th) * (r0 + r1) / 2) - 4, sel ? 0xFFFFFFFF : col, true);
            }
            int lx = cx + Math.round((float) Math.cos(th) * (r1 + 22));
            int ly = cy + Math.round((float) Math.sin(th) * (r1 + 22)) - 5;
            String lab = (it.type() == 1 ? "Marvel " : "") + it.label();
            int cos100 = Math.round((float) Math.cos(th) * 100);
            int tc = sel ? 0xFFFFFFFF : col;
            if (cos100 > 25) WheelFont.draw(g, font, lab, lx, ly, tc, sel);
            else if (cos100 < -25) WheelFont.draw(g, font, lab, lx - WheelFont.w(font, lab, sel), ly, tc, sel);
            else WheelFont.center(g, font, lab, lx, ly + (Math.sin(th) < 0 ? -4 : 6), tc, sel);
        }
        // centre read-out
        WheelFont.center(g, font, title.getString().toUpperCase(), cx, cy - 12, 0xFF35E6FF, true);
        String sub = hv >= 0 ? items.get(hv).label() : "release to close";
        WheelFont.center(g, font, sub, cx, cy + 2, 0xFFFFFFFF, false);
        if (!abilities) {
            WheelFont.center(g, font, "Arsenal  |  Marvel suit  |  Suit abilities", cx, cy + (int) r1 + 44, 0xFF8899AA, false);
        }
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
