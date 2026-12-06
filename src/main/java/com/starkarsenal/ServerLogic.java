package com.starkarsenal;

import com.starkarsenal.net.ActionPayload;
import com.starkarsenal.net.StatePayload;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.network.chat.Component;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.*;

public final class ServerLogic {
    private ServerLogic() {
    }

    static final class State {
        int weapon, ability;
        final long[] wcd = new long[4], acd = new long[4];
        boolean beam, hover;
        long shieldEnd, overdriveEnd;
        String last = "";
    }

    static final class Missile {
        final UUID owner;
        final int target;
        Vec3 pos, vel;
        int age;

        Missile(UUID owner, int target, Vec3 pos, Vec3 vel) {
            this.owner = owner;
            this.target = target;
            this.pos = pos;
            this.vel = vel;
        }
    }

    private static final Map<UUID, State> STATES = new HashMap<>();
    private static final Map<ServerLevel, List<Missile>> MISSILES = new HashMap<>();

    static State state(ServerPlayer p) {
        return STATES.computeIfAbsent(p.getUUID(), k -> new State());
    }

    @EventBusSubscriber(modid = StarkArsenal.MODID, bus = EventBusSubscriber.Bus.MOD)
    public static final class ModEvents {
        @SubscribeEvent
        public static void register(RegisterPayloadHandlersEvent e) {
            PayloadRegistrar r = e.registrar("1");
            r.playToClient(StatePayload.TYPE, StatePayload.CODEC, (payload, ctx) ->
                    ctx.enqueueWork(() -> com.starkarsenal.client.ClientState.apply(payload.data())));
            r.playToServer(ActionPayload.TYPE, ActionPayload.CODEC, (payload, ctx) ->
                    ctx.enqueueWork(() -> {
                        if (ctx.player() instanceof ServerPlayer sp) handle(sp, payload);
                    }));
        }
    }

    @EventBusSubscriber(modid = StarkArsenal.MODID)
    public static final class GameEvents {
        @SubscribeEvent
        public static void tick(ServerTickEvent.Post e) {
            for (ServerPlayer sp : e.getServer().getPlayerList().getPlayers()) tickPlayer(sp);
            for (var en : MISSILES.entrySet()) tickMissiles(en.getKey(), en.getValue());
        }

        @SubscribeEvent
        public static void logout(PlayerEvent.PlayerLoggedOutEvent e) {
            STATES.remove(e.getEntity().getUUID());
        }

        @SubscribeEvent
        public static void damage(LivingIncomingDamageEvent e) {
            if (!(e.getEntity() instanceof ServerPlayer sp)) return;
            State s = STATES.get(sp.getUUID());
            if (s == null || s.shieldEnd <= sp.level().getGameTime() || !Suit.wearing(sp)) return;
            float amount = e.getAmount();
            float cost = amount * 0.5f;
            if (!Suit.canSpend(sp, cost)) {
                s.shieldEnd = 0; // shield collapses
                return;
            }
            Suit.spend(sp, cost);
            e.setAmount(amount * 0.2f);
            ((ServerLevel) sp.level()).sendParticles(ParticleTypes.ELECTRIC_SPARK,
                    sp.getX(), sp.getY() + 1, sp.getZ(), 12, 0.5, 0.7, 0.5, 0.1);
        }
    }

    // ---------------------------------------------------------------- actions

    static void handle(ServerPlayer sp, ActionPayload a) {
        State s = state(sp);
        switch (a.kind()) {
            case 0 -> s.weapon = Math.floorMod(a.index(), 4);
            case 1 -> s.ability = Math.floorMod(a.index(), 4);
            case 2 -> fire(sp, s, a);
            case 3 -> useAbility(sp, s);
            case 4 -> MarvelArms.equip(sp, a.index());
            default -> {
            }
        }
        sync(sp, s);
    }

    static void fire(ServerPlayer sp, State s, ActionPayload a) {
        if (!Suit.wearing(sp)) {
            s.beam = false;
            return;
        }
        Weapon w = Weapon.of(s.weapon);
        long now = sp.level().getGameTime();
        switch (w) {
            case BEAM -> s.beam = a.phase() == 0 && Suit.canSpend(sp, 1f);
            case ARC_CANNON -> {
                if (a.phase() != 0) return;
                if (!ready(sp, s.wcd[w.ordinal()], now, w.cost)) return;
                Suit.spend(sp, w.cost);
                s.wcd[w.ordinal()] = now + w.cooldown;
                arc(sp);
            }
            case SHOCKWAVE -> {
                if (a.phase() != 0) return;
                if (!ready(sp, s.wcd[w.ordinal()], now, w.cost)) return;
                Suit.spend(sp, w.cost);
                s.wcd[w.ordinal()] = now + w.cooldown;
                shockwave(sp);
            }
            case VOLLEY -> {
                if (a.phase() != 1 || now < s.wcd[w.ordinal()]) return;
                List<Integer> ids = a.targets().size() > 6 ? a.targets().subList(0, 6) : a.targets();
                int n = ids.isEmpty() ? 2 : ids.size();
                float cost = w.cost * n;
                if (!Suit.canSpend(sp, cost)) return;
                Suit.spend(sp, cost);
                s.wcd[w.ordinal()] = now + w.cooldown;
                ServerLevel level = (ServerLevel) sp.level();
                List<Missile> list = MISSILES.computeIfAbsent(level, k -> new ArrayList<>());
                Vec3 look = sp.getLookAngle();
                Vec3 start = sp.getEyePosition().add(look.scale(0.8));
                for (int i = 0; i < n; i++) {
                    int target = ids.isEmpty() ? -1 : ids.get(i);
                    Vec3 spread = new Vec3((sp.getRandom().nextDouble() - .5) * .6,
                            0.35 + sp.getRandom().nextDouble() * .4,
                            (sp.getRandom().nextDouble() - .5) * .6);
                    list.add(new Missile(sp.getUUID(), target, start, look.add(spread).normalize().scale(0.9)));
                }
                level.playSound(null, sp.blockPosition(), SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.PLAYERS, 1.2f, 0.8f);
            }
        }
    }

    /** Checks cooldown and suit energy; tells the player on the action bar when it fails. */
    static boolean ready(ServerPlayer sp, long cdEnd, long now, float cost) {
        if (now < cdEnd) return false; // cooldown is already visible on the HUD
        if (!Suit.canSpend(sp, cost)) {
            sp.displayClientMessage(Component.literal("Suit energy too low"), true);
            return false;
        }
        return true;
    }

    static void useAbility(ServerPlayer sp, State s) {
        if (!Suit.wearing(sp)) return;
        Ability ab = Ability.of(s.ability);
        long now = sp.level().getGameTime();
        if (now < s.acd[ab.ordinal()]) return;
        switch (ab) {
            case SHIELD -> {
                if (!Suit.canSpend(sp, ab.cost)) return;
                Suit.spend(sp, ab.cost);
                s.shieldEnd = now + 200;
                s.acd[ab.ordinal()] = now + ab.cooldown;
                sp.level().playSound(null, sp.blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1f, 1.5f);
            }
            case OVERDRIVE -> {
                if (!Suit.canSpend(sp, ab.cost)) return;
                Suit.spend(sp, ab.cost);
                s.overdriveEnd = now + 300;
                s.acd[ab.ordinal()] = now + ab.cooldown;
                sp.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 300, 1, false, false));
                sp.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 300, 1, false, false));
                sp.addEffect(new MobEffectInstance(MobEffects.DIG_SPEED, 300, 1, false, false));
                sp.level().playSound(null, sp.blockPosition(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 1f, 1.2f);
            }
            case DASH -> {
                if (!Suit.canSpend(sp, ab.cost)) return;
                Suit.spend(sp, ab.cost);
                s.acd[ab.ordinal()] = now + ab.cooldown;
                Vec3 look = sp.getLookAngle();
                sp.setDeltaMovement(look.scale(2.2).add(0, 0.15, 0));
                sp.hurtMarked = true;
                sp.fallDistance = 0;
                ((ServerLevel) sp.level()).sendParticles(ParticleTypes.CLOUD, sp.getX(), sp.getY() + 0.5, sp.getZ(), 20, .3, .3, .3, .05);
                sp.level().playSound(null, sp.blockPosition(), SoundEvents.FIREWORK_ROCKET_LARGE_BLAST, SoundSource.PLAYERS, 1f, 1f);
            }
            case HOVER -> {
                s.acd[ab.ordinal()] = now + ab.cooldown;
                s.hover = !s.hover && Suit.canSpend(sp, 1f);
            }
        }
    }

    // ---------------------------------------------------------------- per tick

    static void tickPlayer(ServerPlayer sp) {
        State s = STATES.get(sp.getUUID());
        if (s == null) return;
        long now = sp.level().getGameTime();
        boolean suit = Suit.wearing(sp);
        if (!suit) {
            if (s.beam || s.hover) {
                s.beam = false;
                s.hover = false;
                sync(sp, s);
            }
            return;
        }
        if (s.beam) {
            if (!Suit.canSpend(sp, 1f)) {
                s.beam = false;
            } else if (now % 2 == 0) {
                Suit.spend(sp, 0.5f);
                Vec3 end = trace(sp, 40, 3f, true, false);
                bolt(sp, end, 0xFF3DDB, false);
            }
        }
        if (s.hover) {
            if (!Suit.canSpend(sp, 1f)) {
                s.hover = false;
            } else {
                Suit.spend(sp, 0.05f);
                sp.fallDistance = 0;
            }
        }
        ambient(sp, s, now);
        if (now % 5 == 0) sync(sp, s);
    }

    static void sync(ServerPlayer sp, State s) {
        long now = sp.level().getGameTime();
        List<Integer> d = new ArrayList<>(13);
        d.add(s.weapon);
        d.add(s.ability);
        d.add(s.hover ? 1 : 0);
        d.add((int) Math.max(0, s.shieldEnd - now));
        d.add((int) Math.max(0, s.overdriveEnd - now));
        for (long c : s.wcd) d.add((int) Math.max(0, c - now));
        for (long c : s.acd) d.add((int) Math.max(0, c - now));
        PacketDistributor.sendToPlayer(sp, new StatePayload(d));
    }

    // ---------------------------------------------------------------- weapons

    /** Hitscan: damages entities along the ray, returns the end point. */
    static Vec3 trace(ServerPlayer sp, double range, float damage, boolean ignite, boolean single) {
        Vec3 start = sp.getEyePosition();
        Vec3 dir = sp.getLookAngle();
        Vec3 end = start.add(dir.scale(range));
        ServerLevel level = (ServerLevel) sp.level();
        var block = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, sp));
        if (block.getType() != HitResult.Type.MISS) end = block.getLocation();
        AABB box = new AABB(start, end).inflate(1.0);
        List<LivingEntity> hit = new ArrayList<>();
        for (LivingEntity le : level.getEntitiesOfClass(LivingEntity.class, box, e -> e != sp && e.isAlive())) {
            if (le.getBoundingBox().inflate(0.3).clip(start, end).isPresent()) hit.add(le);
        }
        hit.sort(Comparator.comparingDouble(e -> e.distanceToSqr(start)));
        for (LivingEntity le : hit) {
            le.hurt(level.damageSources().playerAttack(sp), damage);
            if (ignite) le.igniteForSeconds(3);
            if (single) {
                return le.getBoundingBox().getCenter();
            }
        }
        return end;
    }

    static DustParticleOptions dust(int color, float size) {
        return new DustParticleOptions(
                new org.joml.Vector3f(((color >> 16) & 255) / 255f, ((color >> 8) & 255) / 255f, (color & 255) / 255f), size);
    }

    /** A thick glowing bolt: bright white core, coloured halo, muzzle flash and an impact burst. */
    static void bolt(ServerPlayer sp, Vec3 end, int color, boolean heavy) {
        ServerLevel level = (ServerLevel) sp.level();
        Vec3 look = sp.getLookAngle();
        Vec3 right = look.cross(new Vec3(0, 1, 0)).normalize();
        Vec3 start = sp.getEyePosition().add(0, -0.35, 0).add(right.scale(0.35)).add(look.scale(0.6));
        Vec3 d = end.subtract(start);
        double len = d.length();
        if (len < 0.1) return;
        Vec3 dir = d.normalize();
        double gap = heavy ? 0.3 : 0.55;
        DustParticleOptions halo = dust(color, heavy ? 2.0f : 1.3f);
        DustParticleOptions core = dust(0xFFFFFF, heavy ? 1.2f : 0.8f);
        RandomSource r = level.getRandom();
        for (double t = 0; t < len; t += gap) {
            Vec3 p = start.add(dir.scale(t));
            level.sendParticles(core, p.x, p.y, p.z, 1, 0, 0, 0, 0);
            level.sendParticles(halo, p.x + (r.nextDouble() - .5) * .12, p.y + (r.nextDouble() - .5) * .12,
                    p.z + (r.nextDouble() - .5) * .12, 1, 0, 0, 0, 0);
            if (heavy && r.nextInt(5) == 0) level.sendParticles(ParticleTypes.ELECTRIC_SPARK, p.x, p.y, p.z, 1, .15, .15, .15, 0.02);
        }
        // muzzle flash
        level.sendParticles(ParticleTypes.FLASH, start.x, start.y, start.z, 1, 0, 0, 0, 0);
        level.sendParticles(halo, start.x, start.y, start.z, 10, .15, .15, .15, 0.02);
        // impact burst
        level.sendParticles(ParticleTypes.FLASH, end.x, end.y, end.z, 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, end.x, end.y, end.z, heavy ? 22 : 8, .3, .3, .3, 0.25);
        level.sendParticles(halo, end.x, end.y, end.z, heavy ? 18 : 6, .35, .35, .35, 0.05);
        if (heavy) level.sendParticles(ParticleTypes.EXPLOSION, end.x, end.y, end.z, 1, 0, 0, 0, 0);
    }

    /** Looping visuals while a shield, overdrive or hover is active. */
    static void ambient(ServerPlayer sp, State s, long now) {
        ServerLevel level = (ServerLevel) sp.level();
        RandomSource r = level.getRandom();
        if (s.shieldEnd > now && now % 2 == 0) {
            DustParticleOptions blue = dust(0x4A9BFF, 1.1f);
            for (int i = 0; i < 6; i++) {
                double a = r.nextDouble() * Math.PI * 2, y = r.nextDouble() * 1.9;
                level.sendParticles(blue, sp.getX() + Math.cos(a) * 1.0, sp.getY() + y, sp.getZ() + Math.sin(a) * 1.0, 1, 0, 0, 0, 0);
            }
            if (now % 10 == 0) level.sendParticles(ParticleTypes.ELECTRIC_SPARK, sp.getX(), sp.getY() + 1, sp.getZ(), 4, .9, .8, .9, 0.05);
        }
        if (s.overdriveEnd > now && now % 2 == 0) {
            level.sendParticles(dust(0xFF6A3D, 1.3f), sp.getX(), sp.getY() + 0.1, sp.getZ(), 4, .25, .1, .25, 0.02);
            level.sendParticles(ParticleTypes.FLAME, sp.getX(), sp.getY() + 0.9, sp.getZ(), 2, .35, .5, .35, 0.01);
        }
        if (s.hover && now % 2 == 0) {
            level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, sp.getX(), sp.getY() + 0.05, sp.getZ(), 3, .25, 0.0, .25, 0.01);
            level.sendParticles(dust(0x4AF0C8, 1.0f), sp.getX(), sp.getY() + 0.0, sp.getZ(), 2, .3, 0.0, .3, 0);
        }
    }

    /** Lightning that hits the first target in the crosshair, then jumps to up to three nearby enemies. */
    static void arc(ServerPlayer sp) {
        ServerLevel level = (ServerLevel) sp.level();
        Vec3 from = sp.getEyePosition().add(0, -0.3, 0);
        Vec3 first = trace(sp, 40, 0f, false, true);
        LivingEntity hit = null;
        double best = 1e9;
        Vec3 look = sp.getLookAngle();
        for (LivingEntity le : level.getEntitiesOfClass(LivingEntity.class, new AABB(from, first).inflate(1.2), e -> e != sp && e.isAlive())) {
            if (le.getBoundingBox().inflate(0.4).contains(first) || le.getBoundingBox().getCenter().distanceTo(first) < 1.6) {
                double d = le.distanceToSqr(from);
                if (d < best) { best = d; hit = le; }
            }
        }
        zap(level, from, first);
        sp.level().playSound(null, sp.blockPosition(), SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.PLAYERS, 0.6f, 2f);
        if (hit == null) return;
        float[] dmg = {10f, 7f, 5f, 3f};
        List<LivingEntity> done = new ArrayList<>();
        LivingEntity cur = hit;
        for (int i = 0; i < dmg.length && cur != null; i++) {
            cur.hurt(level.damageSources().playerAttack(sp), dmg[i]);
            done.add(cur);
            LivingEntity next = null;
            double nd = 49;
            for (LivingEntity le : level.getEntitiesOfClass(LivingEntity.class, cur.getBoundingBox().inflate(7), e -> e != sp && e.isAlive())) {
                if (done.contains(le)) continue;
                double d = le.distanceToSqr(cur);
                if (d < nd) { nd = d; next = le; }
            }
            if (next != null) zap(level, cur.getBoundingBox().getCenter(), next.getBoundingBox().getCenter());
            cur = next;
        }
    }

    static void zap(ServerLevel level, Vec3 a, Vec3 b) {
        Vec3 d = b.subtract(a);
        double len = d.length();
        if (len < 0.1) return;
        Vec3 dir = d.normalize();
        RandomSource r = level.getRandom();
        DustParticleOptions blue = dust(0x7AD7FF, 1.4f);
        DustParticleOptions white = dust(0xFFFFFF, 0.9f);
        for (double t = 0; t < len; t += 0.35) {
            Vec3 p = a.add(dir.scale(t)).add((r.nextDouble() - .5) * .35, (r.nextDouble() - .5) * .35, (r.nextDouble() - .5) * .35);
            level.sendParticles(white, p.x, p.y, p.z, 1, 0, 0, 0, 0);
            level.sendParticles(blue, p.x, p.y, p.z, 1, .05, .05, .05, 0);
            if (r.nextInt(4) == 0) level.sendParticles(ParticleTypes.ELECTRIC_SPARK, p.x, p.y, p.z, 1, .1, .1, .1, 0.05);
        }
        level.sendParticles(ParticleTypes.FLASH, b.x, b.y, b.z, 1, 0, 0, 0, 0);
    }

    static void shockwave(ServerPlayer sp) {
        ServerLevel level = (ServerLevel) sp.level();
        Vec3 c = sp.position();
        for (LivingEntity le : level.getEntitiesOfClass(LivingEntity.class, sp.getBoundingBox().inflate(6), e -> e != sp && e.isAlive())) {
            le.hurt(level.damageSources().playerAttack(sp), 8f);
            Vec3 push = le.position().subtract(c).multiply(1, 0, 1);
            if (push.lengthSqr() < 1e-4) push = new Vec3(0, 0, 1);
            push = push.normalize().scale(1.4);
            le.setDeltaMovement(le.getDeltaMovement().add(push.x, 0.5, push.z));
            le.hurtMarked = true;
        }
        for (int i = 0; i < 48; i++) {
            double a = i / 48.0 * Math.PI * 2;
            level.sendParticles(ParticleTypes.END_ROD, c.x + Math.cos(a) * 1.5, c.y + 0.3, c.z + Math.sin(a) * 1.5,
                    0, Math.cos(a), 0.05, Math.sin(a), 0.8);
        }
        level.playSound(null, sp.blockPosition(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.8f, 1.4f);
    }

    // ---------------------------------------------------------------- missiles

    static void tickMissiles(ServerLevel level, List<Missile> list) {
        Iterator<Missile> it = list.iterator();
        while (it.hasNext()) {
            Missile m = it.next();
            m.age++;
            Entity target = m.target >= 0 ? level.getEntity(m.target) : null;
            if (target instanceof LivingEntity le && le.isAlive() && m.age > 4) {
                Vec3 want = le.getBoundingBox().getCenter().subtract(m.pos).normalize().scale(1.5);
                m.vel = m.vel.lerp(want, 0.22);
                double sp = m.vel.length();
                if (sp > 1e-4) m.vel = m.vel.scale(1.5 / sp);
            } else if (m.age > 4) {
                m.vel = m.vel.add(0, -0.01, 0);
            }
            m.pos = m.pos.add(m.vel);
            level.sendParticles(ParticleTypes.FLAME, m.pos.x, m.pos.y, m.pos.z, 2, 0.03, 0.03, 0.03, 0.01);
            level.sendParticles(ParticleTypes.SMOKE, m.pos.x, m.pos.y, m.pos.z, 1, 0.02, 0.02, 0.02, 0.0);
            boolean boom = m.age > 100;
            if (!boom) {
                BlockPos bp = BlockPos.containing(m.pos);
                if (!level.isLoaded(bp)) boom = true;
                else if (!level.getBlockState(bp).getCollisionShape(level, bp).isEmpty()) boom = true;
            }
            if (!boom && target != null && target.getBoundingBox().inflate(0.6).contains(m.pos)) boom = true;
            if (!boom) {
                for (LivingEntity le : level.getEntitiesOfClass(LivingEntity.class, new AABB(m.pos, m.pos).inflate(0.8),
                        e -> e.isAlive() && !e.getUUID().equals(m.owner))) {
                    boom = true;
                    break;
                }
            }
            if (boom) {
                explode(level, m);
                it.remove();
            }
        }
    }

    static void explode(ServerLevel level, Missile m) {
        ServerPlayer owner = level.getServer().getPlayerList().getPlayer(m.owner);
        Vec3 c = m.pos;
        for (LivingEntity le : level.getEntitiesOfClass(LivingEntity.class, new AABB(c, c).inflate(3.5),
                e -> e.isAlive() && !e.getUUID().equals(m.owner))) {
            double f = 1.0 - Math.min(1.0, le.getBoundingBox().getCenter().distanceTo(c) / 3.5);
            float dmg = (float) (6 + 10 * f);
            if (owner != null) le.hurt(level.damageSources().playerAttack(owner), dmg);
            else le.hurt(level.damageSources().generic(), dmg);
        }
        level.sendParticles(ParticleTypes.EXPLOSION, c.x, c.y, c.z, 2, 0.4, 0.4, 0.4, 0);
        level.sendParticles(ParticleTypes.FLAME, c.x, c.y, c.z, 20, 0.6, 0.6, 0.6, 0.05);
        level.playSound(null, BlockPos.containing(c), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 1.2f, 1.1f);
    }
}
