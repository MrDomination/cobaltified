package com.mrdomination80.cobaltified.power;

import com.mrdomination80.cobaltified.entity.CobaltKingEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/**
 * What the Cobalt Beam does to the world (players' beam and the King's laser):
 *  - leaves a short-lived soul-fire trail where it touches the ground,
 *  - keep it on the same 5-block area for 3 seconds and that spot explodes like 1 TNT,
 *  - the King's laser also blasts blocks that mobs are standing next to or hiding behind.
 * Mob griefing off = the King places no fire and breaks no blocks (his explosions still hurt).
 */
public final class BeamEffects {
    public static final int HEAT_TICKS = 60;      // 3 seconds on one spot
    private static final double AREA = 5.0;       // "the same spot" = within 5 blocks of where the heat started
    private static final float TNT_POWER = 4.0f;  // vanilla TNT
    private static final int FIRE_LIFE = 100;     // soul fire burns ~5 s (+ up to 2 s random)
    private static final int MAX_FIRES = 400;

    private record Fire(ServerLevel level, BlockPos pos, long expires) {}
    private static final List<Fire> FIRES = new ArrayList<>();
    private static final class Heat { ServerLevel level; Vec3 anchor; int ticks; long last; boolean warned; }
    private static final Map<UUID, Heat> HEAT = new HashMap<>();
    private static final Random RNG = new Random();

    private static final net.minecraft.tags.TagKey<Block> PALACE_BLOCKS = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.BLOCK, net.minecraft.resources.Identifier.fromNamespaceAndPath("cobaltified", "palace_blocks"));

    private BeamEffects() {}

    /** Called by CobaltBeam every time a weapon beam is fired. blockHit is set when a block stopped the beam. */
    static void onBeam(ServerLevel sl, LivingEntity shooter, Vec3 start, Vec3 end, BlockHitResult blockHit, LivingEntity hitEntity, boolean held) {
        boolean player = shooter instanceof Player;
        boolean grief = player || griefing(sl);
        if (grief) trail(sl, start, end, blockHit, hitEntity);
        if (shooter instanceof CobaltKingEntity && grief && blockHit != null && (!held || sl.getGameTime() % 10 == 0)) breakNearMobs(sl, shooter, blockHit.getBlockPos());
        // a held beam is fired every tick; each single King shot counts as half a second of beam
        heat(sl, shooter, end, held ? 1 : 10, held ? 5 : 80);
    }

    public static boolean griefing(ServerLevel sl) { return sl.getGameRules().get(GameRules.MOB_GRIEFING); }

    // ------------------------------------------------------------------ soul fire trail
    private static void trail(ServerLevel sl, Vec3 start, Vec3 end, BlockHitResult blockHit, LivingEntity hitEntity) {
        int placed = 0;
        if (blockHit != null) {
            BlockPos face = blockHit.getBlockPos().relative(blockHit.getDirection());
            if (placeFire(sl, face) || placeFire(sl, face.below()) || placeFire(sl, blockHit.getBlockPos().above())) placed++;
        } else if (hitEntity != null) {
            if (placeFire(sl, hitEntity.blockPosition())) placed++;
        }
        // where the beam skims within a block of the ground, it scorches a line of fire
        Vec3 dir = start.subtract(end);
        double len = dir.length();
        if (len < 0.01) return;
        dir = dir.scale(1 / len);
        for (double d = 1; d < Math.min(len, 16) && placed < 3; d += 1) {
            BlockPos p = BlockPos.containing(end.add(dir.scale(d)));
            if (placeFire(sl, p) || placeFire(sl, p.below())) placed++;
        }
    }

    private static boolean placeFire(ServerLevel sl, BlockPos pos) {
        if (FIRES.size() >= MAX_FIRES) return false;
        BlockState here = sl.getBlockState(pos);
        if (here.is(Blocks.SOUL_FIRE)) return true; // already burning
        if (!here.isAir()) return false;
        BlockPos below = pos.below();
        if (!sl.getBlockState(below).isFaceSturdy(sl, below, Direction.UP)) return false;
        // skip the on-place check: soul fire normally only survives on soul sand/soil, ours burns out on a timer
        sl.setBlock(pos, Blocks.SOUL_FIRE.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_SKIP_ON_PLACE);
        FIRES.add(new Fire(sl, pos.immutable(), sl.getGameTime() + FIRE_LIFE + RNG.nextInt(40)));
        return true;
    }

    /** Burns the trail out. Runs every server tick. */
    static void tick() {
        Iterator<Fire> it = FIRES.iterator();
        while (it.hasNext()) {
            Fire f = it.next();
            if (f.level.getGameTime() < f.expires) continue;
            if (f.level.isLoaded(f.pos) && f.level.getBlockState(f.pos).is(Blocks.SOUL_FIRE))
                f.level.setBlock(f.pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            it.remove();
        }
        HEAT.values().removeIf(h -> h.level.getGameTime() - h.last > 200);
    }

    // ------------------------------------------------------------------ heat -> explosion
    private static void heat(ServerLevel sl, LivingEntity shooter, Vec3 end, int dt, int maxGap) {
        UUID id = shooter.getUUID();
        long now = sl.getGameTime();
        Heat h = HEAT.get(id);
        if (h == null || h.level != sl || now - h.last > maxGap || h.anchor.distanceTo(end) > AREA) {
            h = new Heat(); h.level = sl; h.anchor = end;
            HEAT.put(id, h);
        }
        h.ticks += dt;
        h.last = now;
        // the spot glows hotter and hotter, then hisses a warning, then blows
        sl.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, end.x, end.y, end.z, 1 + h.ticks / 8, 0.3, 0.3, 0.3, 0.02);
        if (h.ticks >= HEAT_TICKS * 2 / 3 && !h.warned) {
            h.warned = true;
            sl.playSound(null, BlockPos.containing(end), SoundEvents.TNT_PRIMED, SoundSource.HOSTILE, 1.5f, 1.4f);
        }
        if (h.ticks >= HEAT_TICKS) {
            HEAT.remove(id);
            sl.explode(shooter, end.x, end.y, end.z, TNT_POWER,
                shooter instanceof Player ? Level.ExplosionInteraction.TNT : Level.ExplosionInteraction.MOB);
            sl.sendParticles(CobaltBeam.OUTER, end.x, end.y, end.z, 60, 1.2, 1.2, 1.2, 0.0);
        }
    }

    // ------------------------------------------------------------------ the King breaks blocks
    /** The King's laser hit a block with a mob right next to it (behind a wall, in a hole): blast it open. */
    private static void breakNearMobs(ServerLevel sl, LivingEntity king, BlockPos hit) {
        AABB near = new AABB(hit).inflate(3);
        if (sl.getEntitiesOfClass(LivingEntity.class, near, e -> e != king && e.isAlive() && !(e instanceof CobaltKingEntity)).isEmpty()) return;
        int broken = 0;
        if (breakable(sl, hit)) { sl.destroyBlock(hit, true, king); broken++; }
        for (Direction d : Direction.values())
            if (breakable(sl, hit.relative(d)) && RNG.nextFloat() < 0.6f) { sl.destroyBlock(hit.relative(d), true, king); broken++; }
        if (broken > 0) {
            sl.sendParticles(ParticleTypes.EXPLOSION, hit.getX() + 0.5, hit.getY() + 0.5, hit.getZ() + 0.5, 2, 0.4, 0.4, 0.4, 0);
            sl.playSound(null, hit, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 1.0f, 1.3f);
        }
    }

    /** Someone hides under a roof: burn a 3x3 shaft from the surface down to just above their head.
     *  Returns how many blocks were broken. */
    public static int breach(ServerLevel sl, LivingEntity king, LivingEntity target, int maxDepth) {
        int bottom = (int) Math.floor(target.getEyeY()) + 1;
        int broken = 0;
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++) {
                int x = target.getBlockX() + dx, z = target.getBlockZ() + dz;
                int top = sl.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z) - 1;
                for (int y = top; y >= bottom && y > top - maxDepth; y--) {
                    BlockPos p = new BlockPos(x, y, z);
                    if (breakable(sl, p)) { sl.destroyBlock(p, true, king); broken++; }
                }
            }
        if (broken > 0) {
            Vec3 c = new Vec3(target.getX(), bottom + 1, target.getZ());
            sl.sendParticles(ParticleTypes.EXPLOSION_EMITTER, c.x, c.y, c.z, 1, 0, 0, 0, 0);
            sl.sendParticles(CobaltBeam.OUTER, c.x, c.y, c.z, 80, 1.2, 2.0, 1.2, 0.0);
            sl.playSound(null, BlockPos.containing(c), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 2.0f, 0.8f);
        }
        return broken;
    }

    /** Solid enough to matter, not bedrock/obsidian-tier (the Wither's immune list), not fluid. */
    private static boolean breakable(ServerLevel sl, BlockPos p) {
        BlockState s = sl.getBlockState(p);
        if (s.isAir() || !s.getFluidState().isEmpty() || s.is(Blocks.SOUL_FIRE)) return false;
        if (s.is(PALACE_BLOCKS)) return false; // he would never wreck his own palace
        if (s.is(BlockTags.WITHER_IMMUNE) || s.getDestroySpeed(sl, p) < 0) return false;
        return true;
    }
}
