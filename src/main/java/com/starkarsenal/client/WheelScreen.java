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
import java.util.Locale;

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

    /** Up to eight slots use the pack's 45 degree wedges (four slots sit on the cross); more slots use drawn wedges. */
    private boolean textured() {
        return items.size() <= 8;
    }

    private double step() {
        return textured() ? 45.0 : 360.0 / items.size();
    }

    /** Angle of slot i in degrees, 0 = up, clockwise. */
    private double ang(int i) {
        if (!textured()) return i * step();
        return (items.size() == 4 ? i * 2 : i) * 45.0;
    }

    private int hover(double mx, double my) {
        double dx = mx - width / 2.0, dy = my - height / 2.0;
        if (Math.sqrt(dx * dx + dy * dy) < 40 || items.isEmpty()) return -1;
        double a = Math.toDegrees(Math.atan2(dx, -dy));
        double limit = items.size() == 4 ? 45.0 : step() / 2.0;
        int best = -1;
        double bd = 1e9;
        for (int i = 0; i < items.size(); i++) {
            double d = Math.abs(((a - ang(i)) % 360 + 540) % 360 - 180);
            if (d < bd) {
                bd = d;
                best = i;
            }
        }
        return bd <= limit ? best : -1;
    }

    static String iconFor(String n) {
        String l = n.toLowerCase(Locale.ROOT);
        if (l.contains("arc cannon") || l.contains("cannon")) return "laser";
        if (l.contains("volley") || l.contains("missile") || l.contains("rocket")) return "missile";
        if (l.contains("plasma")) return "radiation";
        if (l.contains("shockwave") || l.contains("sonic")) return "shockwave";
        if (l.contains("shield")) return "shield";
        if (l.contains("overdrive") || l.contains("overcharge")) return "overcharge";
        if (l.contains("dash")) return "dash";
        if (l.contains("hover")) return "gravity";
        if (l.contains("repulsor")) return "repulsor";
        if (l.contains("unibeam")) return "unibeam";
        if (l.contains("photon")) return "photon";
        if (l.contains("free hand")) return "free_hand";
        if (l.contains("flame")) return "temperature";
        if (l.contains("stealth") || l.contains("cloak")) return "stealth";
        if (l.contains("fly") || l.contains("flight") || l.contains("boost") || l.contains("thrust")) return "boost";
        if (l.contains("speed")) return "speed";
        if (l.contains("scan")) return "scanner";
        if (l.contains("heal") || l.contains("repair")) return "repair";
        if (l.contains("oxygen") || l.contains("breath")) return "oxygen";
        if (l.contains("time") || l.contains("slow")) return "time";
        if (l.contains("laser") || l.contains("beam")) return "laser";
        return "jarvis";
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
        long now = System.currentTimeMillis();
        int cx = width / 2, cy = height / 2;
        int n = items.size();
        int hv = hover(mx, my);
        lastHover = hv;
        float sc = Math.min(1.25f, Math.max(0.7f, Math.min(width / 960f, height / 540f)));
        float canvas = 280f * sc;
        float r0 = 56f * sc, r1 = 131f * sc;
        float half = (float) Math.PI / n - 0.03f;
        int cyan = 0x48DFFF;
        boolean tx = textured();
        if (!tx) {
            HudGfx.begin(g);
            for (int i = 0; i < n; i++) {
                Item it = items.get(i);
                float th = (float) Math.toRadians(ang(i) - 90.0);
                boolean sel = i == hv;
                int col = it.color();
                HudGfx.sector(cx, cy, r0, r1, th - half, th + half, a(col, sel ? 170 : 44), a(col, sel ? 90 : 14));
                int edge = a(sel ? 0xFFFFFF : col, sel ? 255 : 150);
                HudGfx.arc(cx, cy, r1, th - half, th + half, sel ? 2.0f : 1.2f, edge, edge);
                HudGfx.arc(cx, cy, r0, th - half, th + half, 1.0f, a(col, sel ? 230 : 100), a(col, sel ? 230 : 100));
            }
            HudGfx.end();
        } else {
            for (int i = 0; i < n; i++) {
                Item it = items.get(i);
                boolean sel = i == hv;
                float rot = (float) ang(i);
                HudTex.drawRot(g, "weapon_wheel_slot", cx, cy, canvas, canvas, rot, it.color(), sel ? 0.35f : 0.8f);
                if (sel) HudTex.drawRot(g, "weapon_wheel_selected", cx, cy, canvas, canvas, rot, 0xFFFFFF, 1f);
            }
        }
        // hub, with a slowly turning ring
        HudTex.drawRot(g, "weapon_wheel_hub", cx, cy, canvas, canvas, (now % 40000L) / 40000f * 360f, cyan, 0.9f);
        for (int i = 0; i < n; i++) {
            Item it = items.get(i);
            float th = (float) Math.toRadians(ang(i) - 90.0);
            boolean sel = i == hv, cur = current(i);
            int col = 0xFF000000 | it.color();
            float mid = (r0 + r1) / 2f + 2f;
            float ix = cx + (float) Math.cos(th) * mid, iy = cy + (float) Math.sin(th) * mid;
            float is = 26f * sc;
            HudTex.draw(g, "icon_" + iconFor(it.label()), ix - is / 2f, iy - is / 2f - 3f, is, is,
                    sel ? 0xFFFFFF : it.color(), sel ? 1f : 0.9f);
            if (i < 9) {
                WheelFont.center(g, font, String.valueOf(i + 1), Math.round(ix), Math.round(iy + is / 2f - 2f),
                        sel ? 0xFFFFFFFF : col, true);
            }
            if (cur) {
                float tx2 = cx + (float) Math.cos(th) * (r1 + 9f * sc), ty2 = cy + (float) Math.sin(th) * (r1 + 9f * sc);
                HudTex.draw(g, "icon_check", tx2 - 6f, ty2 - 6f, 12f, 12f, 0xFFFFFF, 1f);
            }
            int lx = cx + Math.round((float) Math.cos(th) * (r1 + 24 * sc));
            int ly = cy + Math.round((float) Math.sin(th) * (r1 + 24 * sc)) - 5;
            String lab = (it.type() == 1 ? "Marvel " : "") + it.label();
            int cos100 = Math.round((float) Math.cos(th) * 100);
            int tc = sel ? 0xFFFFFFFF : col;
            if (cos100 > 25) WheelFont.draw(g, font, lab, lx, ly, tc, sel);
            else if (cos100 < -25) WheelFont.draw(g, font, lab, lx - WheelFont.w(font, lab, sel), ly, tc, sel);
            else WheelFont.center(g, font, lab, lx, ly + (Math.sin(th) < 0 ? -4 : 6), tc, sel);
        }
        // centre read-out
        WheelFont.center(g, font, title.getString().toUpperCase(), cx, cy - 12, 0xFF48DFFF, true);
        String sub = hv >= 0 ? items.get(hv).label() : "release to close";
        WheelFont.center(g, font, sub, cx, cy + 2, 0xFFFFFFFF, false);
        if (!abilities) {
            WheelFont.center(g, font, "Arsenal  |  Marvel suit  |  Suit abilities", cx, cy + (int) (r1 + 48 * sc), 0xFF8899AA, false);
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
