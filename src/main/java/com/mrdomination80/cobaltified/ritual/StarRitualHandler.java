package com.mrdomination80.cobaltified.ritual;
import com.mrdomination80.cobaltified.entity.CobaltKingEntity;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/**
 * Cobalt King summoning ritual.
 * Place a Diamond, Iron, Gold, Emerald and Netherite block on the same layer, all within
 * RADIUS blocks of their middle (roughly a circle/star around an empty spot), then right-click
 * any one of them. Exact spacing does not matter.
 */
public class StarRitualHandler {
    private static final Block[] REQUIRED = { Blocks.DIAMOND_BLOCK, Blocks.IRON_BLOCK, Blocks.GOLD_BLOCK, Blocks.EMERALD_BLOCK, Blocks.NETHERITE_BLOCK };
    private static final String[] NAMES = { "Diamond", "Iron", "Gold", "Emerald", "Netherite" };
    private static final int RADIUS = 4;
    private static final List<ActiveRitual> ACTIVE = new ArrayList<>();

    private static class ActiveRitual {
        final ServerLevel level;
        final BlockPos center;
        final List<BlockPos> blocks;
        final List<Vec3> pts; // in star-drawing order
        final Set<UUID> summoners;
        int tick = 0;
        ActiveRitual(ServerLevel l, BlockPos c, List<BlockPos> b, List<Vec3> p, Set<UUID> s) { summoners = s; level = l; center = c; blocks = b; pts = p; }
    }

    static int indexOf(Block b) {
        for (int i = 0; i < REQUIRED.length; i++) if (REQUIRED[i] == b) return i;
        return -1;
    }

    public static void init() {
        RitualBlocks.init();
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (!(world instanceof ServerLevel sl)) return InteractionResult.PASS;
            if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
            BlockPos clicked = hit.getBlockPos();
            if (indexOf(sl.getBlockState(clicked).getBlock()) < 0) return InteractionResult.PASS;

            // Ignore clicks while a ritual is already running on these blocks
            for (ActiveRitual r : ACTIVE) if (r.level == sl && r.blocks.contains(clicked)) return InteractionResult.SUCCESS;

            // Find the nearest of each required block on the same layer around the clicked block
            BlockPos[] found = new BlockPos[REQUIRED.length];
            for (int dx = -RADIUS * 2; dx <= RADIUS * 2; dx++) {
                for (int dz = -RADIUS * 2; dz <= RADIUS * 2; dz++) {
                    BlockPos p = clicked.offset(dx, 0, dz);
                    int i = indexOf(sl.getBlockState(p).getBlock());
                    if (i < 0) continue;
                    if (found[i] == null || p.distSqr(clicked) < found[i].distSqr(clicked)) found[i] = p;
                }
            }

            List<String> missing = new ArrayList<>();
            for (int i = 0; i < REQUIRED.length; i++) if (found[i] == null) missing.add(NAMES[i]);
            if (!missing.isEmpty()) {
                if (player instanceof ServerPlayer sp) sp.sendSystemMessage(Component.literal("Ritual still needs: " + String.join(", ", missing) + " Block (same layer, close together)").withColor(0xFF5555), true);
                return InteractionResult.PASS;
            }

            // All 5 must fit inside a circle of RADIUS around their middle
            double cx = 0, cz = 0;
            for (BlockPos p : found) { cx += p.getX() + 0.5; cz += p.getZ() + 0.5; }
            cx /= 5; cz /= 5;
            for (BlockPos p : found) {
                double ddx = p.getX() + 0.5 - cx, ddz = p.getZ() + 0.5 - cz;
                if (ddx * ddx + ddz * ddz > (RADIUS + 0.5) * (RADIUS + 0.5)) {
                    if (player instanceof ServerPlayer sp) sp.sendSystemMessage(Component.literal("Ritual blocks are too spread out! Keep them within " + RADIUS + " blocks of the middle.").withColor(0xFF5555), true);
                    return InteractionResult.PASS;
                }
            }

            Set<UUID> summoners = new HashSet<>();
            summoners.add(player.getUUID());
            for (BlockPos p : found) { UUID id = RitualBlocks.placer(sl, p); if (id != null) summoners.add(id); }
            startRitual(sl, BlockPos.containing(cx, clicked.getY(), cz), found, cx, cz, summoners);
            return InteractionResult.SUCCESS;
        });

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            Iterator<ActiveRitual> it = ACTIVE.iterator();
            while (it.hasNext()) {
                ActiveRitual r = it.next();
                r.tick++;
                int seg = (r.tick - 1) / 14;
                double prog = ((r.tick - 1) % 14) / 14.0;
                for (int s = 0; s <= Math.min(seg, 4); s++) {
                    Vec3 a = r.pts.get(s), b = r.pts.get((s + 1) % 5);
                    double maxT = (s < seg) ? 1.0 : prog;
                    for (double t = 0; t <= maxT; t += 0.08) {
                        Vec3 p = a.lerp(b, t);
                        r.level.sendParticles(ParticleTypes.ELECTRIC_SPARK, p.x, p.y, p.z, 2, 0.03, 0.03, 0.03, 0.0);
                        r.level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, p.x, p.y, p.z, 1, 0.02, 0.02, 0.02, 0.0);
                    }
                }
                if (r.tick % 14 == 1 && seg < 5) {
                    r.level.playSound(null, r.center, SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 2.0f, 0.8f + seg * 0.25f);
                }
                if (r.tick >= 75) {
                    finishRitual(r);
                    it.remove();
                }
            }
        });
    }

    private static void startRitual(ServerLevel sl, BlockPos center, BlockPos[] found, double cx, double cz, Set<UUID> summoners) {
        // Sort the 5 blocks by angle around the middle, then connect every second one to draw a star
        List<BlockPos> byAngle = new ArrayList<>(Arrays.asList(found));
        byAngle.sort(Comparator.comparingDouble(p -> Math.atan2(p.getZ() + 0.5 - cz, p.getX() + 0.5 - cx)));
        List<Vec3> pts = new ArrayList<>();
        for (int i : new int[]{0, 2, 4, 1, 3}) {
            BlockPos p = byAngle.get(i);
            pts.add(new Vec3(p.getX() + 0.5, p.getY() + 1.15, p.getZ() + 0.5));
        }
        ACTIVE.add(new ActiveRitual(sl, center, Arrays.asList(found), pts, summoners));
    }

    private static void finishRitual(ActiveRitual r) {
        // If someone broke a block mid-ritual, it fizzles
        for (int i = 0; i < REQUIRED.length; i++) {
            if (!r.level.getBlockState(r.blocks.get(i)).is(REQUIRED[i])) {
                r.level.playSound(null, r.center, SoundEvents.BEACON_DEACTIVATE, SoundSource.HOSTILE, 2.0f, 0.6f);
                return;
            }
        }
        // The blocks shatter, fly to the centre, form the King's silhouette... then SNAP (see KingAssembly)
        KingAssembly.begin(r.level, r.center, r.blocks, r.summoners);
    }
}
