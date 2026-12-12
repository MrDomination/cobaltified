package com.mrdomination80.cobaltified.power;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Cobalt teleport, shared by the transformed player and the Cobalt King. */
public class CobaltTeleport {
    public static final double MAX_RANGE = 500.0;

    /** The spot to land on for the block this entity's crosshair points at (within 500 blocks), or null. */
    public static Vec3 aimedSpot(ServerLevel sl, LivingEntity e) {
        Vec3 eye = e.getEyePosition();
        Vec3 end = eye.add(e.getLookAngle().scale(MAX_RANGE));
        BlockHitResult hit = sl.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, e));
        if (hit.getType() != HitResult.Type.BLOCK) return null;
        BlockPos block = hit.getBlockPos();
        // land on top of the block; if a wall was hit, try beside it first
        if (hit.getDirection() != Direction.UP) {
            Vec3 beside = safeSpot(sl, block.relative(hit.getDirection()), e);
            if (beside != null) return beside;
        }
        return safeSpot(sl, block.above(), e);
    }

    /** First position at or above start (up to 4 blocks) where the entity fits without colliding. */
    public static Vec3 safeSpot(ServerLevel sl, BlockPos start, LivingEntity e) {
        for (int dy = 0; dy <= 4; dy++) {
            Vec3 v = Vec3.atBottomCenterOf(start.above(dy));
            AABB box = e.getDimensions(e.getPose()).makeBoundingBox(v);
            if (sl.noCollision(e, box)) return v;
        }
        return null;
    }

    /** A standable spot on the ground 3-5 blocks from target (for the King), or null. */
    public static Vec3 spotNear(ServerLevel sl, LivingEntity mover, LivingEntity target, RandomSource rnd) {
        for (int attempt = 0; attempt < 10; attempt++) {
            double ang = rnd.nextDouble() * Math.PI * 2, r = 3 + rnd.nextDouble() * 2;
            BlockPos base = BlockPos.containing(target.getX() + Math.cos(ang) * r, target.getY(), target.getZ() + Math.sin(ang) * r);
            for (int dy = 3; dy >= -4; dy--) {
                BlockPos p = base.above(dy);
                if (sl.getBlockState(p.below()).getCollisionShape(sl, p.below()).isEmpty()) continue;   // needs ground
                Vec3 v = Vec3.atBottomCenterOf(p);
                if (sl.noCollision(mover, mover.getDimensions(mover.getPose()).makeBoundingBox(v))) return v;
            }
        }
        return null;
    }

    /** Same particles as the Cobalt Beam: blue glow, white core and electric sparks. */
    private static void burst(ServerLevel sl, Vec3 at) {
        sl.sendParticles(CobaltBeam.OUTER, at.x, at.y + 1, at.z, 60, 0.35, 0.9, 0.35, 0.0);
        sl.sendParticles(CobaltBeam.CORE, at.x, at.y + 1, at.z, 30, 0.25, 0.8, 0.25, 0.0);
        sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y + 1, at.z, 25, 0.3, 0.8, 0.3, 0.2);
    }

    public static void teleport(ServerLevel sl, LivingEntity e, Vec3 to, SoundSource src) {
        Vec3 from = e.position();
        burst(sl, from);
        sl.playSound(null, from.x, from.y, from.z, SoundEvents.ENDERMAN_TELEPORT, src, 1.0f, 1.2f);
        e.teleportTo(to.x, to.y, to.z);
        e.resetFallDistance();
        burst(sl, to);
        sl.playSound(null, to.x, to.y, to.z, SoundEvents.ENDERMAN_TELEPORT, src, 1.0f, 1.2f);
    }
}
