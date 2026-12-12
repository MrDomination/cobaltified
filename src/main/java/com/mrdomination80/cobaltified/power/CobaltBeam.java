package com.mrdomination80.cobaltified.power;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Thin, solid-looking cobalt laser beam (a blue outer glow with a bright core), shared by players and the boss. */
public class CobaltBeam {
    public static final DustParticleOptions OUTER = new DustParticleOptions(0x2A6BFF, 0.75f);
    public static final DustParticleOptions CORE = new DustParticleOptions(0xD8F2FF, 0.4f);
    private static final double STEP = 0.15;
    private static final int LIFE = 3; // ticks the beam stays visible

    private static class Beam {
        final ServerLevel level; final Vec3 a, b; int life = LIFE;
        Beam(ServerLevel l, Vec3 a, Vec3 b) { level = l; this.a = a; this.b = b; }
    }
    private static final List<Beam> BEAMS = new ArrayList<>();

    public static void init() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            BeamEffects.tick();
            Iterator<Beam> it = BEAMS.iterator();
            while (it.hasNext()) {
                Beam beam = it.next();
                draw(beam);
                if (--beam.life <= 0) it.remove();
            }
        });
    }

    private static void draw(Beam beam) {
        double len = beam.a.distanceTo(beam.b);
        int n = Math.max(1, (int) (len / STEP));
        for (int i = 0; i <= n; i++) {
            Vec3 p = beam.a.lerp(beam.b, i / (double) n);
            beam.level.sendParticles(OUTER, p.x, p.y, p.z, 1, 0, 0, 0, 0);
            if (i % 2 == 0) beam.level.sendParticles(CORE, p.x, p.y, p.z, 1, 0, 0, 0, 0);
        }
    }

    /** Just the look of a beam between two points: no damage, no fire, no heat. */
    public static void drawLine(ServerLevel sl, Vec3 a, Vec3 b, int life) {
        Beam beam = new Beam(sl, a, b);
        beam.life = life;
        draw(beam);
        if (life > 1) BEAMS.add(beam);
    }

    /** Fires a beam that stops at the first block or living entity it touches. Returns the entity hit, or null. */
    public static LivingEntity fire(ServerLevel sl, LivingEntity shooter, Vec3 start, Vec3 dir, double range, float damage, DamageSource source) {
        return fire(sl, shooter, start, dir, range, damage, source, LIFE);
    }

    /** life = ticks the beam stays visible; damage 0 = visual only. */
    public static LivingEntity fire(ServerLevel sl, LivingEntity shooter, Vec3 start, Vec3 dir, double range, float damage, DamageSource source, int life) {
        dir = dir.normalize();
        Vec3 end = start.add(dir.scale(range));
        BlockHitResult bh = sl.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, shooter));
        boolean blocked = bh.getType() != HitResult.Type.MISS;
        if (blocked) end = bh.getLocation();

        LivingEntity hit = null;
        double best = Double.MAX_VALUE;
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, new AABB(start, end).inflate(1.0), e -> e != shooter && e.isAlive() && !e.isSpectator())) {
            Optional<Vec3> c = e.getBoundingBox().inflate(0.3).clip(start, end);
            if (c.isPresent()) {
                double d = start.distanceToSqr(c.get());
                if (d < best) { best = d; hit = e; }
            }
        }
        if (hit != null) {
            end = start.add(dir.scale(Math.sqrt(best)));
            if (damage > 0) hit.hurtServer(sl, source, damage);
        }
        Beam beam = new Beam(sl, start, end);
        beam.life = life;
        draw(beam);
        if (life > 1) BEAMS.add(beam);
        sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, end.x, end.y, end.z, life > 1 ? 14 : 3, 0.2, 0.2, 0.2, 0.15);
        // soul-fire trail, same-spot heat explosion, the King blasting cover
        BeamEffects.onBeam(sl, shooter, start, end, hit == null && blocked ? bh : null, hit, life == 1);
        return hit;
    }

    /** Where a hand is: left or right side, about shoulder-to-hand height, slightly in front.
     *  Players use their head yaw (so it matches first person); mobs use their body yaw. */
    public static Vec3 hand(LivingEntity e, boolean left) {
        float yawDeg = e instanceof net.minecraft.world.entity.player.Player ? e.getYRot() : e.yBodyRot;
        double yaw = Math.toRadians(yawDeg);
        Vec3 fwd = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
        Vec3 right = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));
        return e.position().add(0, e.getBbHeight() * 0.72, 0)
            .add(right.scale(left ? -0.38 : 0.38))
            .add(fwd.scale(0.35));
    }

    /** Point in the middle of the chest, slightly in front, where beams come out. */
    public static Vec3 chest(LivingEntity e) {
        return e.position().add(0, e.getBbHeight() * 0.62, 0).add(e.getLookAngle().scale(0.4));
    }
}
