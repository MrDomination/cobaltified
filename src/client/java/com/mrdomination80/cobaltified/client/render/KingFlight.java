package com.mrdomination80.cobaltified.client.render;

import com.mrdomination80.cobaltified.entity.CobaltKingEntity;
import com.mrdomination80.cobaltified.power.KingState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Smoothed flight animation values for everything that looks like the Cobalt King (the boss and transformed
 * players). Updated once per client tick, read (interpolated) when rendering.
 */
public final class KingFlight {
    private static final class Anim { float fly, flyO, glide, glideO, dive, diveO, side, sideO; }
    private static final Map<Integer, Anim> ANIMS = new HashMap<>();

    public static void tick(ClientLevel level) {
        Set<Integer> seen = new HashSet<>();
        for (Entity e : level.entitiesForRendering()) {
            boolean flying;
            if (e instanceof CobaltKingEntity k) flying = k.isKingFlying() && k.isAlive();
            else if (e instanceof Player p && KingState.isKing(p)) flying = isPlayerFlying(p);
            else continue;
            seen.add(e.getId());
            Anim a = ANIMS.computeIfAbsent(e.getId(), i -> new Anim());
            a.flyO = a.fly; a.glideO = a.glide; a.diveO = a.dive; a.sideO = a.side;
            double dx = e.getX() - e.xo, dy = e.getY() - e.yo, dz = e.getZ() - e.zo;
            // split horizontal motion into forward / sideways relative to where he faces
            float yaw = e.getYRot() * Mth.DEG_TO_RAD;
            double fwd = -dx * Mth.sin(yaw) + dz * Mth.cos(yaw), side = dx * Mth.cos(yaw) + dz * Mth.sin(yaw);
            a.fly += ((flying ? 1 : 0) - a.fly) * 0.18f;
            float g = flying ? Math.clamp((float) (fwd - 0.06) / 0.45f, 0f, 1f) : 0;
            a.glide += (g - a.glide) * 0.2f;
            float d = flying && dy < -0.28 ? 1 : 0;
            a.dive += (d - a.dive) * 0.3f;
            float sd = flying ? Math.clamp((float) side / 0.4f, -1f, 1f) : 0;
            a.side += (sd - a.side) * 0.15f;
        }
        ANIMS.keySet().retainAll(seen);
    }

    private static boolean isPlayerFlying(Player p) {
        if (p == Minecraft.getInstance().player) return p.getAbilities().flying;
        // other players' abilities aren't sent to us: airborne King (not gliding or swimming) = flying
        return !p.onGround() && !p.isInWater() && !p.isFallFlying() && !p.isPassenger();
    }

    /** Copies the interpolated flight values into the render state and works out the body tilt. */
    public static void fill(Entity e, CobaltKingRenderState s, float pt) {
        Anim a = ANIMS.get(e.getId());
        if (a == null) { s.fly = s.glide = s.dive = s.flyPitch = s.flyRoll = 0; return; }
        s.fly = Mth.lerp(pt, a.flyO, a.fly);
        s.glide = Mth.lerp(pt, a.glideO, a.glide);
        s.dive = Mth.lerp(pt, a.diveO, a.dive);
        float side = Mth.lerp(pt, a.sideO, a.side);
        s.flyPitch = s.fly * Math.min(75, s.glide * 40 + s.dive * 60); // lean into the flight, nose-down in a dive
        s.flyRoll = s.fly * side * 15;                                   // bank when drifting sideways
    }
}
