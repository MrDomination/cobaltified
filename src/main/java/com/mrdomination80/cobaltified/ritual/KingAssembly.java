package com.mrdomination80.cobaltified.ritual;
import com.mojang.math.Transformation;
import com.mrdomination80.cobaltified.entity.CobaltKingEntity;
import com.mrdomination80.cobaltified.mixin.BlockDisplayAccessor;
import com.mrdomination80.cobaltified.mixin.DisplayAccessor;
import com.mrdomination80.cobaltified.power.CobaltBeam;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Brightness;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.*;

/**
 * The Cobalt King's entrance: the five ritual blocks shatter into tiny bits of themselves
 * (chisel-and-bits size), the bits swirl around the centre in a vortex while winding inward and
 * spinning, and lock together into the exact shape of the King's model, glow and hum... then SNAP, the real King appears.
 * Bits are block display entities. Each one is given a new point on its spiral every few ticks and
 * glides smoothly between them on the client.
 */
public class KingAssembly {
    private static final String PIECE_TAG = "cobaltified_ritual_piece";
    private static final float PX = 2.35f / 32f; // one King-model pixel in blocks (model is 32px tall, King is 2.35 blocks)
    private static final int START_FLY = 3;      // ticks after shattering before the swirl starts
    private static final int FLY = 54;           // ticks of swirling inward
    private static final int KEY = 3;            // a new spiral point every KEY ticks
    private static final int HOLD = 30;          // ticks the glowing silhouette hums before the SNAP
    private static final int SNAP = START_FLY + FLY + HOLD;
    private static final double TURNS = 1;       // extra full turns on the way in (must be whole, or the copy lands facing sideways)
    private static final double RISE = 1.4;      // how high the bits arc up mid-swirl (blocks)

    /** One little piece of the King's real model: where it sits, how big and how it is turned. */
    private record Bit(Vector3f center, Vector3f size, Quaternionf rot) {}
    private static final List<Bit> BITS = loadBits();

    private static List<Bit> loadBits() {
        List<Bit> l = new ArrayList<>();
        try (var in = new java.io.BufferedReader(new java.io.InputStreamReader(
                Objects.requireNonNull(KingAssembly.class.getResourceAsStream("/data/cobaltified/king_bits.txt")), java.nio.charset.StandardCharsets.UTF_8))) {
            for (String line; (line = in.readLine()) != null; ) {
                if (line.isBlank() || line.startsWith("#")) continue;
                String[] p = line.trim().split(" ");
                float[] v = new float[p.length];
                for (int i = 1; i < p.length; i++) v[i] = Float.parseFloat(p[i]);
                l.add(new Bit(new Vector3f(v[1], v[2], v[3]).mul(PX), new Vector3f(v[4], v[5], v[6]).mul(PX), new Quaternionf(v[7], v[8], v[9], v[10])));
            }
        } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
        return l;
    }

    private static class Piece {
        final Display.BlockDisplay d; final Vector3f start, target; final Quaternionf tumble, rest; final Vector3f size;
        final double r0, a0, r1, dA;
        Piece(Display.BlockDisplay d, Vector3f start, Vector3f target, Quaternionf tumble, Quaternionf rest, Vector3f size) {
            this.rest = rest; this.size = size;
            this.d = d; this.start = start; this.target = target; this.tumble = tumble;
            r0 = Math.hypot(start.x, start.z); a0 = Math.atan2(start.z, start.x);
            r1 = Math.hypot(target.x, target.z);
            double a1 = Math.atan2(target.z, target.x);
            double diff = ((a1 - a0) % (Math.PI * 2) + Math.PI * 2) % (Math.PI * 2);   // 0..2pi, always the same way round
            dA = diff + TURNS * Math.PI * 2;
        }
        /** Where this bit is at progress t (0..1) along its spiral, as a display transformation. */
        Transformation at(double t) {
            double e = t * t * (3 - 2 * t);                    // ease in/out
            double a = a0 + dA * e, r = r0 + (r1 - r0) * e;
            double y = start.y + (target.y - start.y) * e + RISE * Math.sin(Math.PI * t);
            Quaternionf rot = new Quaternionf().rotateY((float) ((1 - e) * 9.0))            // spinning, slowing as it lands
                .mul(new Quaternionf(tumble).slerp(rest, (float) e));                      // untumbling into place
            // turn around the bit's own middle, not its corner
            Vector3f pos = new Vector3f((float) (r * Math.cos(a)), (float) y, (float) (r * Math.sin(a))).sub(rot.transform(new Vector3f(size).mul(0.5f)));
            return new Transformation(pos, rot, new Vector3f(size), new Quaternionf());
        }
    }

    private static class Assembly {
        final ServerLevel level; final BlockPos center; final Vec3 base; final float yaw;
        final List<Piece> pieces = new ArrayList<>();
        int tick = 0;
        final Set<UUID> summoners; // whoever placed a block or started it
        Assembly(ServerLevel l, BlockPos c, float yaw, Set<UUID> summoners) { this.summoners = summoners; level = l; center = c; base = Vec3.atBottomCenterOf(c); this.yaw = yaw; }
    }
    private static final List<Assembly> ACTIVE = new ArrayList<>();

    public static void init() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            Iterator<Assembly> it = ACTIVE.iterator();
            while (it.hasNext()) { Assembly a = it.next(); if (tick(a)) it.remove(); }
        });
        // If the game was closed mid-animation, clean up the leftover bits when they load again
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity.entityTags().contains(PIECE_TAG)) entity.discard();
        });
    }

    /** Starts the entrance. The ritual blocks are consumed here. */
    public static void begin(ServerLevel sl, BlockPos center, List<BlockPos> blocks, Set<UUID> summoners) {
        Vec3 base = Vec3.atBottomCenterOf(center);
        ServerPlayer near = sl.getNearestPlayer(base.x, base.y, base.z, 64, false) instanceof ServerPlayer sp ? sp : null;
        float yaw = near == null ? 0 : (float) Math.toDegrees(Math.atan2(-(near.getX() - base.x), near.getZ() - base.z));
        Assembly a = new Assembly(sl, center, yaw, summoners);

        Quaternionf facing = new Quaternionf().rotateY((float) -Math.toRadians(yaw));   // the copy faces the way he will
        List<Bit> cells = new ArrayList<>(BITS);
        Collections.shuffle(cells, new Random(sl.getRandom().nextLong()));
        int perBlock = (cells.size() + blocks.size() - 1) / blocks.size();

        EntityType<?> displayType = BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.withDefaultNamespace("block_display"));
        int n = 0;
        for (BlockPos pos : blocks) {
            BlockState state = sl.getBlockState(pos);
            sl.destroyBlock(pos, false);                       // break particles + sound, no drops
            for (int k = 0; k < perBlock && n < cells.size(); k++, n++) {
                Bit c = cells.get(n);
                Vector3f target = facing.transform(new Vector3f(c.center));
                Quaternionf rest = new Quaternionf(facing).mul(c.rot);
                Vector3f start = new Vector3f(
                    (float) (pos.getX() + 0.1 + sl.getRandom().nextFloat() * 0.8 - base.x),
                    (float) (pos.getY() + 0.1 + sl.getRandom().nextFloat() * 0.8 - base.y),
                    (float) (pos.getZ() + 0.1 + sl.getRandom().nextFloat() * 0.8 - base.z));
                Quaternionf tumble = new Quaternionf().rotateXYZ(sl.getRandom().nextFloat() * 6.28f, sl.getRandom().nextFloat() * 6.28f, sl.getRandom().nextFloat() * 6.28f);

                if (!(displayType.create(sl, EntitySpawnReason.TRIGGERED) instanceof Display.BlockDisplay d)) continue;
                Piece piece = new Piece(d, start, target, tumble, rest, c.size);
                d.setPos(base);
                ((BlockDisplayAccessor) d).cobaltified$setBlockState(state);
                DisplayAccessor acc = (DisplayAccessor) d;
                acc.cobaltified$setTransformation(piece.at(0));
                acc.cobaltified$setInterpolationDuration(0);
                acc.cobaltified$setInterpolationDelay(0);
                acc.cobaltified$setBrightnessOverride(new Brightness(15, 15));
                sl.addFreshEntity(d);
                d.addTag(PIECE_TAG);                            // tagged after adding, so the cleanup above never hits live bits
                a.pieces.add(piece);
            }
        }
        sl.playSound(null, center, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.HOSTILE, 3.0f, 0.5f);
        ACTIVE.add(a);
    }

    /** Returns true when finished. */
    private static boolean tick(Assembly a) {
        a.tick++;
        ServerLevel sl = a.level;
        Vec3 mid = a.base.add(0, 1.2, 0);
        int f = a.tick - START_FLY;

        if (f >= 0 && f < FLY && f % KEY == 0) {
            // next point on each bit's spiral, reached KEY ticks from now
            double t = Math.min(1.0, (f + KEY) / (double) FLY);
            for (Piece p : a.pieces) {
                DisplayAccessor acc = (DisplayAccessor) p.d;
                acc.cobaltified$setTransformation(p.at(t));
                acc.cobaltified$setInterpolationDuration(KEY);
                p.d.getEntityData().set(DisplayAccessor.cobaltified$startDeltaKey(), 0, true);   // restart the glide now
            }
            if (f == 0) sl.playSound(null, a.center, SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 2.5f, 0.6f);
            if (f % 12 == 0) sl.playSound(null, a.center, SoundEvents.BEACON_AMBIENT, SoundSource.HOSTILE, 2.0f, 0.8f + 0.8f * f / FLY);
        }
        if (f > 0 && f < FLY && f % 2 == 0) {
            // faint cobalt wind swirling round the vortex
            double ang = f * 0.45, rad = 2.6 * (1 - f / (double) FLY) + 0.6;
            for (int s = 0; s < 3; s++) {
                double aa = ang + s * Math.PI * 2 / 3;
                sl.sendParticles(CobaltBeam.CORE, a.base.x + Math.cos(aa) * rad, mid.y - 0.4 + s * 0.4, a.base.z + Math.sin(aa) * rad, 1, 0, 0, 0, 0);
            }
        }
        if (f == FLY) {
            // locked into shape: the silhouette lights up cobalt
            for (Piece p : a.pieces) { p.d.setGlowingTag(true); ((DisplayAccessor) p.d).cobaltified$setGlowColorOverride(0x3FA0FF); }
            sl.playSound(null, a.center, SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 2.5f, 0.7f);
        }
        if (f > FLY && a.tick < SNAP) {
            // humming: sparks crackle round it and a charge sound rises in pitch
            if (a.tick % 2 == 0) sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, mid.x, mid.y, mid.z, 5, 0.45, 1.0, 0.45, 0.05);
            if (a.tick % 6 == 0) {
                float pitch = 0.6f + 1.2f * (f - FLY) / (float) HOLD;
                sl.playSound(null, a.center, SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.HOSTILE, 1.5f, pitch);
            }
        }
        if (a.tick >= SNAP) {
            snap(a);
            return true;
        }
        return false;
    }

    /** SNAP: the bits vanish and the Cobalt King is there. */
    private static void snap(Assembly a) {
        ServerLevel sl = a.level;
        for (Piece p : a.pieces) p.d.discard();
        Vec3 mid = a.base.add(0, 1.2, 0);
        sl.sendParticles(CobaltBeam.OUTER, mid.x, mid.y, mid.z, 120, 0.6, 1.1, 0.6, 0.0);
        sl.sendParticles(CobaltBeam.CORE, mid.x, mid.y, mid.z, 60, 0.4, 1.0, 0.4, 0.0);
        sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, mid.x, mid.y, mid.z, 60, 0.7, 1.2, 0.7, 0.4);
        sl.sendParticles(ParticleTypes.EXPLOSION_EMITTER, mid.x, mid.y, mid.z, 1, 0, 0, 0, 0);
        sl.playSound(null, a.center, SoundEvents.TOTEM_USE, SoundSource.HOSTILE, 2.0f, 0.6f);
        sl.playSound(null, a.center, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.HOSTILE, 3.0f, 0.9f);

        @SuppressWarnings("unchecked")
        EntityType<LightningBolt> boltType = (EntityType<LightningBolt>) BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.withDefaultNamespace("lightning_bolt"));
        LightningBolt bolt = boltType.create(sl, EntitySpawnReason.TRIGGERED);
        if (bolt != null) { bolt.snapTo(a.base); bolt.setVisualOnly(true); sl.addFreshEntity(bolt); }

        CobaltKingEntity king = CobaltKingEntity.TYPE.create(sl, EntitySpawnReason.TRIGGERED);
        if (king != null) {
            king.snapTo(a.base.x, a.base.y, a.base.z, a.yaw, 0);
            king.setYHeadRot(a.yaw);
            king.setYBodyRot(a.yaw);
            king.finalizeSpawn(sl, sl.getCurrentDifficultyAt(a.center), EntitySpawnReason.TRIGGERED, null);
            sl.addFreshEntity(king);
            // everyone who placed one of the five blocks or started the ritual gets the credit, wherever they are by now
            for (UUID id : a.summoners) if (sl.getServer().getPlayerList().getPlayer(id) instanceof ServerPlayer p) com.mrdomination80.cobaltified.network.CobaltKingPower.award(p, "ritual");
        }
    }
}
