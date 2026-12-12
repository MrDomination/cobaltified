package com.mrdomination80.cobaltified.power;
import com.mrdomination80.cobaltified.network.CobaltKingPower;
import net.minecraft.world.entity.player.Player;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Answers "is this player the Cobalt King right now?" on either side. */
public class KingState {
    /** Filled by the client from the server's sync packets. */
    public static final Set<UUID> CLIENT = ConcurrentHashMap.newKeySet();

    public static boolean isKing(Player p) {
        return p.level().isClientSide() ? CLIENT.contains(p.getUUID()) : CobaltKingPower.isActive(p.getUUID());
    }
}
