package com.starkarsenal.client;

import com.starkarsenal.StarkArsenal;
import com.starkarsenal.net.FxPayload;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Weapon visuals drawn by us instead of vanilla particles: layered additive beams, jagged lightning, shockwave rings,
 * missile trails, fireball blasts and the shield bubble. Everything is camera-facing ribbons / discs so it glows and
 * looks the same from any angle.
 */
@EventBusSubscriber(modid = StarkArsenal.MODID, value = Dist.CLIENT)
public final class ClientFx {
    private static final int BEAM = 0, ARC = 1, SHOCK = 2, BLAST = 3, TRAIL = 4;

    private static final class Fx {
        int type, color, life;
        Vec3 a, b;
        long born, seed;
        float f;
    }

    private static final List<Fx> LIST = new ArrayList<>();

    // per-frame render context
    private static VertexConsumer vc;
    private static Matrix4f mat;
    private static Vec3 cam = Vec3.ZERO;
    private static Vector3f camLeft = new Vector3f(1, 0, 0);
    private static Vector3f camUp = new Vector3f(0, 1, 0);

    private ClientFx() {
    }

    public static void add(FxPayload p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Fx e = new Fx();
        e.type = p.type();
        e.color = p.color();
        e.a = new Vec3(p.ax(), p.ay(), p.az());
        e.b = new Vec3(p.bx(), p.by(), p.bz());
        e.f = p.f();
        e.born = mc.level.getGameTime();
        e.seed = e.born * 31L + (long) (p.ax() * 7 + p.bz() * 13);
        e.life = switch (e.type) {
            case BEAM -> e.f > 0.5f ? 9 : 3;
            case ARC -> 8;
            case SHOCK -> 16;
            case BLAST -> 20;
            default -> 14;
        };
        if (LIST.size() > 600) LIST.remove(0);
        LIST.add(e);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            LIST.clear();
            return;
        }
        long now = mc.level.getGameTime();
        LIST.removeIf(f -> now - f.born > f.life);
    }

    // ------------------------------------------------------------------ primitives

    private static void v(Vec3 p, int rgb, int a) {
        vc.addVertex(mat, (float) (p.x - cam.x), (float) (p.y - cam.y), (float) (p.z - cam.z))
                .setColor((rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255, Mth.clamp(a, 0, 255));
    }

    /** Camera-facing ribbon from p0 to p1 with its own width and alpha at each end. */
    private static void ribbon(Vec3 p0, Vec3 p1, double w0, double w1, int rgb, int a0, int a1) {
        Vec3 d = p1.subtract(p0);
        Vec3 mid = p0.add(p1).scale(0.5).subtract(cam);
        Vec3 side = d.cross(mid);
        double l = side.length();
        if (l < 1.0E-7) return;
        side = side.scale(1.0 / l);
        Vec3 s0 = side.scale(w0 * 0.5);
        Vec3 s1 = side.scale(w1 * 0.5);
        v(p0.add(s0), rgb, a0);
        v(p0.subtract(s0), rgb, a0);
        v(p1.subtract(s1), rgb, a1);
        v(p1.add(s1), rgb, a1);
    }

    /** Soft glow around a bright coloured line with a white-hot core. */
    private static void glowBeam(Vec3 p0, Vec3 p1, double w, int rgb, int alpha) {
        ribbon(p0, p1, w * 4.2, w * 4.2, rgb, (int) (alpha * 0.10), (int) (alpha * 0.10));
        ribbon(p0, p1, w * 2.2, w * 2.2, rgb, (int) (alpha * 0.24), (int) (alpha * 0.24));
        ribbon(p0, p1, w, w, rgb, (int) (alpha * 0.85), (int) (alpha * 0.85));
        ribbon(p0, p1, w * 0.4, w * 0.4, 0xFFFFFF, alpha, alpha);
    }

    /** Camera-facing glowing disc. */
    private static void disc(Vec3 c, double r, int rgb, int aCentre, int aRim) {
        int n = 18;
        for (int i = 0; i < n; i++) {
            double t0 = i * Math.PI * 2 / n;
            double t1 = (i + 1) * Math.PI * 2 / n;
            Vec3 p0 = c.add(dir(t0).scale(r));
            Vec3 p1 = c.add(dir(t1).scale(r));
            v(c, rgb, aCentre);
            v(p0, rgb, aRim);
            v(p1, rgb, aRim);
            v(c, rgb, aCentre);
        }
    }

    private static Vec3 dir(double ang) {
        double cs = Math.cos(ang);
        double sn = Math.sin(ang);
        return new Vec3(camLeft.x * cs + camUp.x * sn, camLeft.y * cs + camUp.y * sn, camLeft.z * cs + camUp.z * sn);
    }

    private static Vec3[] basis(Vec3 d) {
        Vec3 up = Math.abs(d.y) > 0.95 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 u = d.cross(up).normalize();
        Vec3 w = d.cross(u).normalize();
        return new Vec3[] {u, w};
    }

    /** Jagged path from a to b; the same seed gives the same shape. */
    private static List<Vec3> jag(Vec3 a, Vec3 b, double amp, long seed) {
        Vec3 d = b.subtract(a);
        double len = d.length();
        List<Vec3> pts = new ArrayList<>();
        pts.add(a);
        if (len < 0.05) {
            pts.add(b);
            return pts;
        }
        Vec3 dn = d.scale(1.0 / len);
        Vec3[] bs = basis(dn);
        Random r = new Random(seed);
        int n = Math.max(2, (int) (len / 0.55));
        for (int i = 1; i < n; i++) {
            double t = i / (double) n;
            double fall = Math.sin(t * Math.PI);
            Vec3 off = bs[0].scale((r.nextDouble() - 0.5) * 2 * amp * fall).add(bs[1].scale((r.nextDouble() - 0.5) * 2 * amp * fall));
            pts.add(a.add(d.scale(t)).add(off));
        }
        pts.add(b);
        return pts;
    }

    private static void path(List<Vec3> pts, double w, int rgb, int alpha) {
        for (int i = 0; i + 1 < pts.size(); i++) glowBeam(pts.get(i), pts.get(i + 1), w, rgb, alpha);
    }

    private static void starburst(Vec3 c, int n, double len, double w, int rgb, int alpha, long seed) {
        Random r = new Random(seed);
        for (int i = 0; i < n; i++) {
            Vec3 dd = new Vec3(r.nextGaussian(), r.nextGaussian(), r.nextGaussian());
            if (dd.lengthSqr() < 1.0E-6) continue;
            dd = dd.normalize();
            double l = len * (0.5 + r.nextDouble());
            ribbon(c.add(dd.scale(l * 0.15)), c.add(dd.scale(l)), w, w * 0.2, rgb, alpha, 0);
        }
    }

    private static double ease(double p) {
        return 1.0 - (1.0 - p) * (1.0 - p);
    }

    // ------------------------------------------------------------------ effects

    private static void drawBeam(Fx e, double p, double age) {
        double fade = 1.0 - p;
        boolean heavy = e.f > 0.5f;
        double w = (heavy ? 0.42 : 0.26) * (0.55 + 0.45 * fade);
        int alpha = (int) (255 * Math.min(1.0, fade * 1.6));
        glowBeam(e.a, e.b, w, e.color, alpha);
        // two twisting filaments around the beam
        Vec3 d = e.b.subtract(e.a);
        double len = d.length();
        if (len > 0.1) {
            Vec3[] bs = basis(d.normalize());
            int n = Math.max(4, (int) (len / 0.7));
            for (int k = 0; k < 2; k++) {
                Vec3 prev = e.a;
                for (int i = 1; i <= n; i++) {
                    double t = i / (double) n;
                    double ph = t * len * 2.2 + age * 0.9 + k * Math.PI;
                    double amp = (heavy ? 0.4 : 0.26) * Math.sin(t * Math.PI * 0.999 + 0.05);
                    Vec3 pt = e.a.add(d.scale(t)).add(bs[0].scale(Math.cos(ph) * amp)).add(bs[1].scale(Math.sin(ph) * amp));
                    ribbon(prev, pt, w * 0.34, w * 0.34, e.color, (int) (alpha * 0.9), (int) (alpha * 0.9));
                    prev = pt;
                }
            }
        }
        // muzzle flash and impact bloom
        double fl = Math.max(0.0, 1.0 - p * 2.2);
        if (fl > 0) disc(e.a, (heavy ? 0.7 : 0.45) * (0.6 + p), e.color, (int) (230 * fl), 0);
        disc(e.b, (heavy ? 1.5 : 0.9) * (0.5 + ease(p)), e.color, (int) (200 * fade), 0);
        disc(e.b, (heavy ? 0.6 : 0.35), 0xFFFFFF, (int) (255 * fade), 0);
        starburst(e.b, heavy ? 14 : 8, (heavy ? 2.2 : 1.4) * (0.4 + ease(p)), 0.07, e.color, (int) (230 * fade), e.seed);
    }

    private static void drawArc(Fx e, double p, double age) {
        double fade = 1.0 - p;
        int alpha = (int) (255 * Math.min(1.0, fade * 1.7));
        long sd = e.seed + (long) (age / 2.0) * 977L;
        List<Vec3> main = jag(e.a, e.b, 0.32, sd);
        path(main, 0.11, e.color, alpha);
        Random r = new Random(sd * 3 + 1);
        for (int i = 0; i < 3 && main.size() > 3; i++) {
            Vec3 from = main.get(1 + r.nextInt(main.size() - 2));
            Vec3 to = from.add(new Vec3(r.nextGaussian(), r.nextGaussian(), r.nextGaussian()).normalize().scale(1.5 + r.nextDouble() * 1.5));
            path(jag(from, to, 0.18, sd + i * 17L), 0.06, e.color, (int) (alpha * 0.8));
        }
        disc(e.b, 0.9 * (0.6 + p), e.color, (int) (220 * fade), 0);
        disc(e.b, 0.35, 0xFFFFFF, (int) (255 * fade), 0);
        disc(e.a, 0.35, e.color, (int) (150 * fade), 0);
    }

    private static void drawShock(Fx e, double p) {
        double fade = 1.0 - p;
        double r = Math.max(0.2, e.f * ease(p));
        int alpha = (int) (255 * fade);
        Vec3 c = e.a.add(0, 0.12, 0);
        int n = 56;
        double bandW = 0.5 + e.f * 0.08;
        for (int i = 0; i < n; i++) {
            double t0 = i * Math.PI * 2 / n;
            double t1 = (i + 1) * Math.PI * 2 / n;
            Vec3 in0 = c.add(Math.cos(t0) * (r - bandW), 0, Math.sin(t0) * (r - bandW));
            Vec3 out0 = c.add(Math.cos(t0) * r, 0, Math.sin(t0) * r);
            Vec3 in1 = c.add(Math.cos(t1) * (r - bandW), 0, Math.sin(t1) * (r - bandW));
            Vec3 out1 = c.add(Math.cos(t1) * r, 0, Math.sin(t1) * r);
            v(in0, e.color, 0);
            v(out0, e.color, (int) (alpha * 0.9));
            v(out1, e.color, (int) (alpha * 0.9));
            v(in1, e.color, 0);
            // thin hot leading edge
            Vec3 o0 = c.add(Math.cos(t0) * (r + 0.1), 0, Math.sin(t0) * (r + 0.1));
            Vec3 o1 = c.add(Math.cos(t1) * (r + 0.1), 0, Math.sin(t1) * (r + 0.1));
            v(out0, 0xFFFFFF, alpha);
            v(o0, 0xFFFFFF, 0);
            v(o1, 0xFFFFFF, 0);
            v(out1, 0xFFFFFF, alpha);
        }
        // rising dome rings
        for (int k = 1; k <= 3; k++) {
            double ang = k * 0.38;
            double rr = r * Math.cos(ang);
            double hh = r * Math.sin(ang) * 0.55;
            Vec3 prev = null;
            for (int i = 0; i <= 40; i++) {
                double t = i * Math.PI * 2 / 40;
                Vec3 pt = c.add(Math.cos(t) * rr, hh, Math.sin(t) * rr);
                if (prev != null) ribbon(prev, pt, 0.07, 0.07, e.color, (int) (alpha * 0.55), (int) (alpha * 0.55));
                prev = pt;
            }
        }
        // ground streaks
        Random rnd = new Random(e.seed);
        for (int i = 0; i < 28; i++) {
            double t = rnd.nextDouble() * Math.PI * 2;
            double a0 = r * (0.55 + rnd.nextDouble() * 0.3);
            ribbon(c.add(Math.cos(t) * a0, 0.05, Math.sin(t) * a0), c.add(Math.cos(t) * r, 0.05, Math.sin(t) * r), 0.09, 0.02,
                    0xFFFFFF, (int) (alpha * 0.7), 0);
        }
        double fl = Math.max(0.0, 1.0 - p * 3.0);
        if (fl > 0) disc(c.add(0, 0.5, 0), 1.6, e.color, (int) (200 * fl), 0);
    }

    private static void drawBlast(Fx e, double p) {
        double fade = 1.0 - p;
        double s = e.f;
        disc(e.a, s * (0.45 + 0.85 * ease(p)), 0xFF7A1A, (int) (230 * fade), (int) (30 * fade));
        disc(e.a, s * (0.28 + 0.4 * ease(p)), 0xFFD27A, (int) (255 * fade), 0);
        disc(e.a, s * 0.32 * (1.0 - p * 1.5 > 0 ? 1.0 - p * 1.5 : 0), 0xFFFFFF, 255, 0);
        // camera-facing shock ring
        double rr = s * 1.5 * ease(p);
        Vec3 prev = null;
        for (int i = 0; i <= 36; i++) {
            Vec3 pt = e.a.add(dir(i * Math.PI * 2 / 36).scale(rr));
            if (prev != null) ribbon(prev, pt, 0.16 * fade + 0.02, 0.16 * fade + 0.02, 0xFFB060, (int) (220 * fade), (int) (220 * fade));
            prev = pt;
        }
        // debris streaks that arc downward
        Random rnd = new Random(e.seed);
        for (int i = 0; i < 26; i++) {
            Vec3 dd = new Vec3(rnd.nextGaussian(), rnd.nextGaussian() * 0.8 + 0.2, rnd.nextGaussian()).normalize();
            double dist = s * (0.7 + rnd.nextDouble()) * 1.8 * ease(p);
            double d0 = dist * 0.75;
            Vec3 drop = new Vec3(0, -p * p * 1.6, 0);
            ribbon(e.a.add(dd.scale(d0)).add(drop), e.a.add(dd.scale(dist)).add(drop), 0.09, 0.03, rnd.nextBoolean() ? 0xFFC05A : 0xFF5A1A,
                    (int) (255 * fade), 0);
        }
    }

    private static void drawTrail(Fx e, double p) {
        double fade = 1.0 - p;
        ribbon(e.a, e.b, 0.34 * fade + 0.03, 0.05, 0xFF5A1A, (int) (110 * fade), 0);
        ribbon(e.a, e.b, 0.2 * fade + 0.02, 0.03, 0xFFB45A, (int) (200 * fade), 0);
        ribbon(e.a, e.b, 0.07 * fade + 0.01, 0.01, 0xFFFFFF, (int) (255 * fade), 0);
        if (p < 0.12) disc(e.b, 0.42, 0xFFAA55, 220, 0);
    }

    private static void drawShield(Minecraft mc, float pt) {
        var p = mc.player;
        if (p == null || ClientState.shield <= 0) return;
        Vec3 c = p.getPosition(pt).add(0, p.getBbHeight() * 0.5, 0);
        double rad = 1.35;
        double time = (mc.level.getGameTime() + pt);
        double life = Math.min(1.0, ClientState.shield / 20.0);
        int base = (int) (95 * life);
        int rgb = 0x4AB4FF;
        int rings = 9;
        for (int k = 0; k < rings; k++) {
            double ph = -Math.PI / 2 + (k + 0.5) * Math.PI / rings;
            double rr = rad * Math.cos(ph);
            double hh = rad * Math.sin(ph);
            double sweep = Math.exp(-Math.pow((Math.sin(time * 0.07) * 1.4) - hh, 2) * 6.0);
            int a = (int) (base + 150 * sweep * life);
            Vec3 prev = null;
            for (int i = 0; i <= 28; i++) {
                double t = i * Math.PI * 2 / 28 + time * 0.01;
                Vec3 pnt = c.add(Math.cos(t) * rr, hh, Math.sin(t) * rr);
                if (prev != null) ribbon(prev, pnt, 0.035, 0.035, sweep > 0.3 ? 0xBFEAFF : rgb, a, a);
                prev = pnt;
            }
        }
        for (int m = 0; m < 10; m++) {
            double lon = m * Math.PI * 2 / 10 + time * 0.01;
            Vec3 prev = null;
            for (int i = 0; i <= 12; i++) {
                double ph = -Math.PI / 2 + i * Math.PI / 12;
                Vec3 pnt = c.add(Math.cos(lon) * rad * Math.cos(ph), rad * Math.sin(ph), Math.sin(lon) * rad * Math.cos(ph));
                if (prev != null) ribbon(prev, pnt, 0.03, 0.03, rgb, (int) (base * 0.7), (int) (base * 0.7));
                prev = pnt;
            }
        }
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        if (LIST.isEmpty() && ClientState.shield <= 0) return;
        var buf = mc.renderBuffers().bufferSource();
        vc = buf.getBuffer(RenderType.lightning());
        mat = e.getPoseStack().last().pose();
        cam = e.getCamera().getPosition();
        camLeft = e.getCamera().getLeftVector();
        camUp = e.getCamera().getUpVector();
        float pt = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        long now = mc.level.getGameTime();
        for (Fx f : LIST) {
            double age = (now - f.born) + pt;
            double p = Mth.clamp(age / f.life, 0.0, 1.0);
            switch (f.type) {
                case BEAM -> drawBeam(f, p, age);
                case ARC -> drawArc(f, p, age);
                case SHOCK -> drawShock(f, p);
                case BLAST -> drawBlast(f, p);
                default -> drawTrail(f, p);
            }
        }
        drawShield(mc, pt);
        buf.endBatch(RenderType.lightning());
        vc = null;
    }
}
