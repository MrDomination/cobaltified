package com.mrdomination80.cobaltified.ritual;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.chunk.LevelChunk;
import java.util.*;

/** Remembers who placed each Diamond, Iron, Gold, Emerald and Netherite Block, so everyone who built a ritual star is credited. Saved with the chunk. */
public final class RitualBlocks {
    private static final AttachmentType<Map<String, String>> PLACERS = AttachmentRegistry.createPersistent(
        Identifier.fromNamespaceAndPath("cobaltified", "ritual_placers"), Codec.unboundedMap(Codec.STRING, Codec.STRING));

    private RitualBlocks() {}
    public static void init() {} // registers the attachment before any world loads

    private static String key(BlockPos p) { return p.getX() + " " + p.getY() + " " + p.getZ(); }
    private static BlockPos pos(String key) { String[] k = key.split(" "); return new BlockPos(Integer.parseInt(k[0]), Integer.parseInt(k[1]), Integer.parseInt(k[2])); }

    public static void placed(ServerLevel sl, BlockPos at, Player by) {
        if (StarRitualHandler.indexOf(sl.getBlockState(at).getBlock()) < 0) return;
        LevelChunk chunk = sl.getChunkAt(at);
        Map<String, String> m = new HashMap<>(chunk.getAttachedOrElse(PLACERS, Map.of()));
        m.keySet().removeIf(k -> StarRitualHandler.indexOf(chunk.getBlockState(pos(k)).getBlock()) < 0); // forget blocks that are gone
        m.put(key(at), by.getUUID().toString());
        chunk.setAttached(PLACERS, Map.copyOf(m));
    }

    /** Who placed the ritual block here, or null if nobody knows. */
    public static UUID placer(ServerLevel sl, BlockPos at) {
        String id = sl.getChunkAt(at).getAttachedOrElse(PLACERS, Map.of()).get(key(at));
        return id == null ? null : UUID.fromString(id);
    }
}
