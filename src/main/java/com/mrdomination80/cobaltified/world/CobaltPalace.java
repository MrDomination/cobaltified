package com.mrdomination80.cobaltified.world;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;

import java.util.Optional;

/**
 * The Cobalt Palace: as rare as a woodland mansion, only in snowy and cold land biomes.
 * Where it may appear is data (data/cobaltified/worldgen/structure + structure_set); this class picks level ground
 * and CobaltPalacePiece builds it.
 */
public class CobaltPalace extends Structure {
    public static final MapCodec<CobaltPalace> CODEC = simpleCodec(CobaltPalace::new);
    private static final Identifier ID = Identifier.fromNamespaceAndPath("cobaltified", "cobalt_palace");
    public static final StructureType<CobaltPalace> TYPE = Registry.register(BuiltInRegistries.STRUCTURE_TYPE, ID, () -> CODEC);
    public static final StructurePieceType PIECE = Registry.register(BuiltInRegistries.STRUCTURE_PIECE, ID, (StructurePieceType) (ctx, tag) -> new CobaltPalacePiece(tag));

    public CobaltPalace(StructureSettings s) { super(s); }
    public static void init() {}

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext ctx) {
        Direction dir = Direction.Plane.HORIZONTAL.getRandomDirection(ctx.random());
        boolean alongZ = dir.getAxis() == Direction.Axis.Z;
        int w = alongZ ? CobaltPalacePiece.W : CobaltPalacePiece.L, l = alongZ ? CobaltPalacePiece.L : CobaltPalacePiece.W;
        int cx = ctx.chunkPos().getMiddleBlockX(), cz = ctx.chunkPos().getMiddleBlockZ();
        // sample the ground in a 5x5 grid over the whole footprint: no lakes, no cliffs
        int min = Integer.MAX_VALUE, max = Integer.MIN_VALUE, sum = 0;
        for (int i = 0; i < 5; i++) for (int j = 0; j < 5; j++) {
            int h = ctx.chunkGenerator().getFirstOccupiedHeight(cx + (i - 2) * w / 4, cz + (j - 2) * l / 4, Heightmap.Types.WORLD_SURFACE_WG, ctx.heightAccessor(), ctx.randomState());
            min = Math.min(min, h); max = Math.max(max, h); sum += h;
        }
        if (min < ctx.chunkGenerator().getSeaLevel() || max - min > 16) return Optional.empty();
        int y = sum / 25;
        BlockPos corner = new BlockPos(cx - w / 2, y, cz - l / 2);
        return Optional.of(new GenerationStub(new BlockPos(cx, y, cz), b -> b.addPiece(new CobaltPalacePiece(corner, dir))));
    }

    @Override public StructureType<?> type() { return TYPE; }
}
