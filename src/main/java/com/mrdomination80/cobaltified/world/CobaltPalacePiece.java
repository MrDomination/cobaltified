package com.mrdomination80.cobaltified.world;

import com.mrdomination80.cobaltified.block.ThroneBlock;
import com.mrdomination80.cobaltified.entity.CobaltGuardEntity;
import com.mrdomination80.cobaltified.entity.CobaltKingEntity;
import com.mrdomination80.cobaltified.registry.CobaltBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.AABB;

/**
 * The whole palace as one piece. Coordinates: x 0..46 (left to right), z 0 (front steps) .. 66 (behind the throne),
 * y 0 = floor. StructurePiece turns everything the way the palace faces.
 * In unturned block states local +z is NORTH, so IN (deeper into the palace) is north and OUT (to the gate) is south.
 */
public class CobaltPalacePiece extends StructurePiece {
    public static final int W = 47, L = 67, H = 46;
    private static final int CX = 23;
    private static final Direction IN = Direction.NORTH, OUT = Direction.SOUTH, RIGHT = Direction.EAST, LEFT = Direction.WEST;
    private static final ResourceKey<LootTable> LOOT = ResourceKey.create(Registries.LOOT_TABLE, Identifier.fromNamespaceAndPath("cobaltified", "chests/cobalt_palace"));

    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private final BlockState brick = CobaltBlocks.COBALT_BRICKS.defaultBlockState(), dark = CobaltBlocks.DARK_COBALT_BRICKS.defaultBlockState(),
        polished = CobaltBlocks.POLISHED_COBALT.defaultBlockState(), chiseled = CobaltBlocks.CHISELED_COBALT.defaultBlockState(),
        pillar = CobaltBlocks.COBALT_PILLAR.defaultBlockState(), lamp = CobaltBlocks.COBALT_LAMP.defaultBlockState(),
        slab = CobaltBlocks.COBALT_BRICK_SLAB.defaultBlockState(), darkSlab = CobaltBlocks.DARK_COBALT_BRICK_SLAB.defaultBlockState();

    public CobaltPalacePiece(BlockPos corner, Direction dir) {
        super(CobaltPalace.PIECE, 0, box(corner, dir));
        this.setOrientation(dir);
    }
    public CobaltPalacePiece(CompoundTag tag) { super(CobaltPalace.PIECE, tag); }
    private static BoundingBox box(BlockPos c, Direction dir) {
        boolean z = dir.getAxis() == Direction.Axis.Z;
        return new BoundingBox(c.getX(), c.getY(), c.getZ(), c.getX() + (z ? W : L) - 1, c.getY() + H - 1, c.getZ() + (z ? L : W) - 1);
    }
    @Override protected void addAdditionalSaveData(StructurePieceSerializationContext ctx, CompoundTag tag) {}

    // ------------------------------------------------------------------ drawing tools
    private WorldGenLevel lvl; private BoundingBox clip;
    private void set(int x, int y, int z, BlockState s) { this.placeBlock(lvl, s, x, y, z, clip); }
    private void fill(int x0, int y0, int z0, int x1, int y1, int z1, BlockState s) {
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) set(x, y, z, s);
    }
    /** The same block on the left and the mirrored right side. */
    private void pair(int x, int y, int z, BlockState s) { set(x, y, z, s); set(W - 1 - x, y, z, s); }
    private static BlockState v(String id) { return BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(id)).defaultBlockState(); }
    private static BlockState facing(BlockState s, Direction d) { return s.setValue(BlockStateProperties.HORIZONTAL_FACING, d); }
    private BlockState stair(boolean darkOne, Direction up, boolean top) {
        return facing((darkOne ? CobaltBlocks.DARK_COBALT_BRICK_STAIRS : CobaltBlocks.COBALT_BRICK_STAIRS).defaultBlockState(), up).setValue(BlockStateProperties.HALF, top ? Half.TOP : Half.BOTTOM);
    }
    private static BlockState topSlab(BlockState s) { return s.setValue(BlockStateProperties.SLAB_TYPE, SlabType.TOP); }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager sm, ChunkGenerator gen, RandomSource random, BoundingBox chunkBox, ChunkPos cp, BlockPos pivot) {
        lvl = level; clip = chunkBox;
        foundation();
        body();
        towers();
        entranceHall();
        throneHall();
        wings(random);
        front();
        inhabitants(random);
        lvl = null; clip = null;
    }

    // ------------------------------------------------------------------ the building
    private void foundation() {
        for (int x = 0; x < W; x++) for (int z = 0; z < L; z++) {
            boolean main = x >= 5 && x <= 41 && z >= 9 && z <= 60, porch = x >= 15 && x <= 31 && z >= 1 && z < 9, tower = inTower(x, z) <= 4.6;
            if (!main && !porch && !tower) continue;
            for (int y = 1; y < H; y++) if (main || porch && y < 20 || y < 30) set(x, y, z, AIR);
            set(x, 0, z, dark);
            this.fillColumnDown(lvl, dark, x, -1, z, clip);
        }
    }
    private static double inTower(int x, int z) {
        double d = 99;
        for (int tx : new int[]{5, 41}) for (int tz : new int[]{9, 60}) d = Math.min(d, Math.hypot(x - tx, z - tz));
        return d;
    }

    /** Outer walls, inner walls, floors and roofs. */
    private void body() {
        // outer walls: dark base, light bricks, a polished band between the storeys, pilasters every 6 blocks
        for (int y = 1; y <= 13; y++) for (int i = 0; i < 2; i++) {
            BlockState s = y <= 2 ? dark : y == 6 || y == 13 ? polished : brick;
            for (int z = 9; z <= 60; z++) { int x = i == 0 ? 5 : 41; set(x, y, z, (z - 9) % 6 == 0 ? (y == 6 || y == 13 ? chiseled : pillar) : s); }
            for (int x = 5; x <= 41; x++) { int z = i == 0 ? 9 : 60; set(x, y, z, (x - 5) % 6 == 0 && (x < 12 || x > 34) ? (y == 6 || y == 13 ? chiseled : pillar) : s); }
        }
        // windows of the wings, two storeys
        BlockState glass = v("light_blue_stained_glass"), deep = v("blue_stained_glass");
        for (int z = 11; z <= 58; z++) if ((z - 9) % 6 == 2 || (z - 9) % 6 == 4 || (z - 9) % 6 == 3)
            for (int y : new int[]{3, 4, 9, 10, 11}) pair(5, y, z, (z - 9) % 6 == 3 ? glass : deep);
        // the halls' own walls rise above the wings
        for (int z = 9; z <= 60; z++) for (int y = 1; y <= (z < 31 ? 12 : 18); y++) {
            BlockState s = (z - 9) % 6 == 0 ? pillar : y == 1 ? dark : y == 13 ? polished : brick;
            pair(12, y, z, s);
        }
        for (int x = 12; x <= 34; x++) {
            for (int y = 1; y <= 18; y++) { set(x, y, 31, y <= 2 ? dark : y == 13 ? polished : brick); set(x, y, 60, y <= 2 ? dark : brick); }
            for (int y = 10; y <= 12; y++) set(x, y, 9, brick);
        }
        // clerestory: the throne hall's windows look out over the wing roofs
        for (int z = 33; z <= 58; z++) if ((z - 9) % 6 != 0 && (z - 9) % 6 != 5 && (z - 9) % 6 != 1) for (int y = 14; y <= 16; y++) pair(12, y, z, y == 16 ? glass : deep);
        // gabled roofs
        roof(9, 30, 13);
        roof(31, 60, 19);
        // wing roofs with battlements
        for (int z = 9; z <= 60; z++) {
            for (int x = 6; x <= 11; x++) pair(x, 13, z, dark);
            pair(5, 14, z, z % 2 == 0 ? brick : slab);
        }
        for (int x = 5; x <= 12; x++) { pair(x, 14, 9, x % 2 == 0 ? brick : slab); pair(x, 14, 60, x % 2 == 0 ? brick : slab); }
    }

    /** A steep dark gable over x 12..34 with a lit ridge. */
    private void roof(int z0, int z1, int y0) {
        for (int z = z0; z <= z1; z++) {
            for (int x = 12; x <= 34; x++) set(x, y0, z, dark);                                     // flat ceiling
            for (int i = 0; i <= 10; i++) {
                boolean end = z == z0 || z == z1;
                set(11 + i, y0 + i, z, stair(true, RIGHT, false)); set(35 - i, y0 + i, z, stair(true, LEFT, false));
                set(12 + i, y0 + i, z, dark); set(34 - i, y0 + i, z, dark);
                if (end) for (int x = 13 + i; x <= 33 - i; x++) set(x, y0 + i, z, i % 3 == 1 ? polished : brick);   // gable wall
            }
            set(22, y0 + 11, z, darkSlab); set(24, y0 + 11, z, darkSlab);
            set(CX, y0 + 11, z, z % 4 == 1 ? chiseled : dark);
            set(CX, y0 + 12, z, z % 4 == 1 ? lamp : darkSlab);
        }
        for (int z : new int[]{z0, z1}) { // round window in the gable and a finial
            for (int x = -2; x <= 2; x++) for (int y = -2; y <= 2; y++) if (x * x + y * y <= 5) set(CX + x, y0 + 4 + y, z, x == 0 && y == 0 ? lamp : v("cyan_stained_glass"));
            fill(CX, y0 + 12, z, CX, y0 + 13, z, pillar); set(CX, y0 + 14, z, v("blue_ice"));
        }
    }

    private void towers() {
        for (int tx : new int[]{5, 41}) for (int tz : new int[]{9, 60}) {
            for (int dx = -5; dx <= 5; dx++) for (int dz = -5; dz <= 5; dz++) {
                int x = tx + dx, z = tz + dz; double d = Math.hypot(dx, dz);
                boolean insideWings = x >= 6 && x <= 40 && z >= 10 && z <= 59;
                if (d <= 4.6) {
                    boolean ring = d > 3.6;
                    for (int y = insideWings ? 13 : 1; y <= 22; y++) {
                        if (!ring && y != 13 && y != 22) { set(x, y, z, insideWings || y > 13 ? AIR : brick); continue; }
                        boolean window = y >= 16 && y <= 18 && (dx == 0 || dz == 0);
                        set(x, y, z, window ? v("light_blue_stained_glass") : y <= 2 ? dark : y % 7 == 6 ? polished : (dx == 0 || dz == 0) ? pillar : brick);
                    }
                }
                if (d <= 5.3 && d > 3.6) { set(x, 22, z, polished); set(x, 23, z, (dx + dz & 1) == 0 ? brick : slab); }
                // pointed spire
                for (int i = 0; i <= 12; i++) { double r = 4.4 * (1 - i / 12.5); if (d <= r && d > r - 1.5) set(x, 24 + i, z, i % 4 == 3 ? polished : dark); }
            }
            set(tx, 21, tz, lamp);
            fill(tx, 36, tz, tx, 38, tz, pillar); set(tx, 39, tz, lamp); set(tx, 40, tz, v("blue_ice"));
        }
    }

    private void checker(int x0, int z0, int x1, int z1) {
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) set(x, 0, z, (x + z & 1) == 0 ? polished : dark);
    }
    /** Blue carpet runner with cyan edges along the middle. */
    private void carpet(int z0, int z1) {
        for (int z = z0; z <= z1; z++) for (int x = 21; x <= 25; x++) set(x, 1, z, v(x == 21 || x == 25 ? "cyan_carpet" : "blue_carpet"));
    }
    private void column(int x, int z, int top) {
        set(x, 1, z, chiseled); fill(x, 2, z, x, top - 1, z, pillar); set(x, 4, z, lamp); set(x, top, z, chiseled);
        for (Direction d : new Direction[]{IN, OUT, LEFT, RIGHT}) set(x + d.getStepX(), top, z - d.getStepZ(), stair(false, d.getOpposite(), true));
    }
    private void chandelier(int x, int y, int z) {
        set(x, y, z, v("iron_chain")); set(x, y - 1, z, lamp);
        for (Direction d : new Direction[]{IN, OUT, LEFT, RIGHT}) { set(x + d.getStepX(), y - 1, z - d.getStepZ(), topSlab(slab)); set(x + d.getStepX(), y - 2, z - d.getStepZ(), v("soul_lantern").setValue(BlockStateProperties.HANGING, true)); }
    }

    private void entranceHall() {
        checker(13, 10, 33, 30);
        fill(13, 12, 10, 33, 12, 30, polished);
        fill(21, 1, 9, 25, 6, 9, AIR);                                         // the gate
        for (int x = 20; x <= 26; x++) set(x, 7, 9, chiseled);
        set(21, 6, 9, stair(false, LEFT, true)); set(25, 6, 9, stair(false, RIGHT, true));
        for (int y = 1; y <= 6; y++) pair(20, y, 9, pillar);
        carpet(9, 31);
        for (int z : new int[]{13, 19, 25}) { pairColumn(16, z, 11); chandelier(CX, 11, z + 3 > 28 ? 27 : z + 3); }
        // hanging drapes between the columns
        for (int z : new int[]{16, 22, 28}) for (int y = 4; y <= 9; y++) for (int dz = -1; dz <= 1; dz++)
            if (y > 4 || dz == 0) pair(13, y, z + dz, dz == 0 ? (y == 7 ? v("white_wool") : v("cyan_wool")) : v("blue_wool"));
        // doorways into both wings
        for (int z = 12; z <= 13; z++) for (int y = 1; y <= 3; y++) pair(12, y, z, AIR);
        for (int z = 11; z <= 14; z++) pair(12, 4, z, chiseled);
    }
    private void pairColumn(int x, int z, int top) { column(x, z, top); column(W - 1 - x, z, top); }

    private void throneHall() {
        checker(13, 32, 33, 59);
        fill(13, 18, 32, 33, 18, 59, polished);
        for (int z = 35; z <= 56; z += 7) for (int x : new int[]{17, CX, 29}) { set(x, 18, z, lamp); }
        // the great arch from the entrance hall
        fill(20, 1, 31, 26, 8, 31, AIR);
        for (int x = 19; x <= 27; x++) set(x, 9, 31, chiseled);
        for (int y = 1; y <= 8; y++) pair(19, y, 31, pillar);
        set(20, 8, 31, stair(false, LEFT, true)); set(26, 8, 31, stair(false, RIGHT, true));
        carpet(32, 50);
        for (int z : new int[]{34, 39, 44, 49}) pairColumn(14, z, 17);
        // crown emblems on the side walls
        for (int z : new int[]{36, 41, 46, 51}) for (int y = 5; y <= 10; y++) for (int dz = 0; dz <= 1; dz++) pair(13, y, z + dz, v(y == 8 ? "white_wool" : y == 5 || y == 10 ? "blue_wool" : "cyan_wool"));
        // the dais: two steps up to the throne
        fill(17, 1, 52, 29, 1, 59, polished);
        for (int x = 17; x <= 29; x++) set(x, 1, 51, stair(false, IN, false));
        fill(19, 2, 54, 27, 2, 59, dark);
        for (int x = 19; x <= 27; x++) set(x, 2, 53, stair(true, IN, false));
        for (int z = 54; z <= 57; z++) for (int x = 22; x <= 24; x++) set(x, 3, z, v("blue_carpet"));
        pair(18, 2, 54, chiseled); pair(18, 3, 54, v("soul_lantern")); pair(20, 3, 58, pillar); pair(20, 4, 58, pillar); pair(20, 5, 58, lamp);
        BlockState throne = CobaltBlocks.COBALT_THRONE.defaultBlockState().setValue(ThroneBlock.FACING, OUT);
        set(CX, 3, 57, throne); set(CX, 4, 57, throne.setValue(ThroneBlock.HALF, DoubleBlockHalf.UPPER));
        // the great window behind him: a crown of light
        for (int x = -6; x <= 6; x++) for (int y = 0; y <= 10; y++) {
            boolean frame = Math.abs(x) == 6 || y == 0 || y == 10;
            boolean crown = y >= 3 && y <= 4 && Math.abs(x) <= 4 || y >= 5 && y <= 7 && (Math.abs(x) == 4 || x == 0 || Math.abs(x) == 2 && y == 5) || y == 8 && x == 0;
            set(CX + x, 6 + y, 60, frame ? chiseled : crown ? v("white_stained_glass") : v((x + y & 1) == 0 ? "blue_stained_glass" : "light_blue_stained_glass"));
        }
    }

    // ------------------------------------------------------------------ side wings: four rooms a side, two storeys
    private void wings(RandomSource random) {
        for (int x = 6; x <= 11; x++) for (int z = 10; z <= 59; z++) { pair(x, 0, z, polished); pair(x, 6, z, brick); pair(x, 12, z, dark); }
        for (int z : new int[]{22, 35, 47}) for (int x = 6; x <= 11; x++) for (int y = 1; y <= 11; y++) {
            if (y == 6) continue;
            boolean door = (x == 8 || x == 9) && (y <= 3 || y >= 7 && y <= 9);
            pair(x, y, z, door ? AIR : y == 4 || y == 10 ? polished : brick);
        }
        for (int z : new int[]{16, 28, 41, 53}) { pair(8, 6, z, lamp); pair(8, 12, z, lamp); }
        // staircase in the last room
        for (int i = 0; i < 6; i++) { pair(6, 1 + i, 50 + i, stair(false, IN, false)); pair(7, 1 + i, 50 + i, stair(false, IN, false)); for (int y = 1; y <= i; y++) { pair(6, y, 50 + i, brick); pair(7, y, 50 + i, brick); } }
        for (int z = 50; z <= 54; z++) { pair(6, 6, z, AIR); pair(7, 6, z, AIR); }
        int R = W - 1;
        // left ground floor: guard room, barracks, barracks, stairwell
        set(6, 1, 18, v("anvil")); set(6, 1, 19, v("smithing_table")); set(6, 1, 20, v("grindstone").setValue(BlockStateProperties.ATTACH_FACE, AttachFace.FLOOR)); chest(random, 11, 1, 20, LEFT);
        for (int z : new int[]{24, 27, 30, 33, 37, 40, 43}) { bed(6, 1, z, RIGHT); if (z % 2 == 0) set(6, 1, z + 1, v("barrel")); }
        chest(random, 11, 1, 25, LEFT); chest(random, 11, 1, 44, LEFT);
        // right ground floor: library, banquet, banquet
        for (int z = 17; z <= 21; z++) for (int y = 1; y <= 3; y++) set(R - 6, y, z, v("bookshelf"));
        for (int z = 24; z <= 34; z += 2) for (int y = 1; y <= 4; y++) set(R - 6, y, z, v("bookshelf"));
        set(R - 10, 1, 19, v("enchanting_table")); set(R - 11, 1, 29, facing(v("lectern"), RIGHT)); chest(random, R - 11, 1, 33, RIGHT);
        for (int z = 38; z <= 44; z++) { set(R - 8, 1, z, topSlab(slab)); set(R - 9, 1, z, topSlab(slab)); set(R - 7, 1, z, stair(true, RIGHT, false)); set(R - 10, 1, z, stair(true, LEFT, false)); }
        set(R - 8, 2, 39, v("soul_lantern")); set(R - 9, 2, 43, v("soul_lantern")); set(R - 8, 2, 41, v("cake"));
        // upstairs: armoury, treasury (left), chambers, trophy room (right)
        for (int z = 12; z <= 20; z += 4) { pair(6, 7, z, v("iron_bars")); pair(6, 8, z, chiseled); pair(6, 7, z + 1, v("barrel")); }
        chest(random, 11, 7, 18, LEFT); chest(random, R - 11, 7, 18, RIGHT);
        // treasury: gold and lapis only. No cobalt to loot here: cobalt has to be earned from the King
        BlockState gold = v("gold_block"), lapis = v("lapis_block");
        set(6, 7, 25, gold); set(6, 7, 26, lapis); set(6, 8, 26, gold); set(6, 7, 27, gold); set(6, 7, 31, lapis); set(6, 7, 32, lapis); set(6, 8, 32, gold);
        chest(random, 6, 7, 29, RIGHT); chest(random, 11, 7, 33, LEFT); chest(random, 11, 7, 24, LEFT);
        bed(R - 7, 7, 26, RIGHT); set(R - 6, 7, 25, v("bookshelf")); set(R - 6, 7, 28, v("bookshelf")); chest(random, R - 11, 7, 32, RIGHT);
        for (int z : new int[]{38, 41, 44}) { pair(6, 7, z, chiseled); pair(6, 8, z, z == 41 ? v("lapis_block") : v("blue_ice")); }
        chest(random, 11, 7, 45, LEFT);
        for (int z : new int[]{13, 19, 28, 41}) for (int x = 7; x <= 10; x++) pair(x, 7, z, v("blue_carpet"));
    }
    private void bed(int x, int y, int z, Direction head) {
        BlockState b = facing(v("blue_bed"), head);
        // head points away from the foot; RIGHT = +x
        int dx = head.getStepX();
        set(x, y, z, b.setValue(BlockStateProperties.BED_PART, BedPart.FOOT)); set(x + dx, y, z, b.setValue(BlockStateProperties.BED_PART, BedPart.HEAD));
    }
    private void chest(RandomSource r, int x, int y, int z, Direction front) {
        BlockPos p = this.getWorldPos(x, y, z).immutable();
        if (!clip.isInside(p) || lvl.getBlockState(p).is(Blocks.CHEST)) return;
        set(x, y, z, facing(v("chest"), front));
        net.minecraft.world.RandomizableContainer.setBlockEntityLootTable(lvl, r, p, LOOT);
    }

    private void front() {
        // porch: steps, four columns and a canopy
        for (int x = 15; x <= 31; x++) for (int z = 1; z <= 8; z++) set(x, 0, z, z == 1 ? stair(false, IN, false) : x >= 21 && x <= 25 ? polished : brick);
        for (int x : new int[]{17, 20}) pairColumn(x, 4, 7);
        fill(15, 8, 2, 31, 8, 8, polished);
        for (int x = 15; x <= 31; x++) { set(x, 8, 1, stair(false, IN, true)); set(x, 9, 2, x % 2 == 0 ? brick : slab); }
        for (int z = 2; z <= 8; z++) pair(15, 9, z, z % 2 == 0 ? brick : slab);
        set(CX, 8, 4, lamp); set(CX, 8, 7, lamp);
        for (int z = 2; z <= 8; z++) for (int x = 22; x <= 24; x++) set(x, 1, z, v("blue_carpet"));
    }

    // ------------------------------------------------------------------ who lives here
    /** Where a guard stands and which way he faces; more than one spot = the round he walks. */
    private record Duty(Direction face, boolean archer, int[]... spots) {}
    private static Duty post(Direction face, int x, int y, int z) { return new Duty(face, false, new int[]{x, y, z}); }
    private static Duty archer(Direction face, int x, int y, int z) { return new Duty(face, true, new int[]{x, y, z}); }
    private static final Duty[] GUARDS = {
        post(OUT, 20, 1, 7), post(OUT, 26, 1, 7),                                  // either side of the gate
        post(RIGHT, 19, 1, 16), post(LEFT, 27, 1, 16), post(RIGHT, 19, 1, 22), post(LEFT, 27, 1, 22), // honour guard along the carpet
        post(OUT, 18, 1, 30), post(OUT, 28, 1, 30),                                // the arch to the throne hall
        new Duty(IN, false, new int[]{8, 1, 12}, new int[]{8, 1, 25}, new int[]{8, 1, 38}, new int[]{8, 1, 46}),        // rounds through the wings
        new Duty(IN, false, new int[]{37, 1, 46}, new int[]{37, 1, 34}, new int[]{37, 1, 23}, new int[]{37, 1, 12}),
        post(LEFT, 10, 1, 29), post(RIGHT, 36, 1, 27),                             // barracks and library
        post(IN, 9, 7, 16), post(IN, 37, 7, 16), post(LEFT, 10, 7, 29), post(OUT, 37, 7, 43),          // armouries, treasury, trophies
        archer(OUT, 19, 9, 3), archer(OUT, 27, 9, 3),                              // rooftops: over the gate, and two along each wing
        archer(LEFT, 6, 14, 20), archer(RIGHT, 40, 14, 20), archer(LEFT, 6, 14, 46), archer(RIGHT, 40, 14, 46)};

    private AABB worldBox(int x0, int y0, int z0, int x1, int y1, int z1) {
        BlockPos a = this.getWorldPos(x0, y0, z0).immutable(), b = this.getWorldPos(x1, y1, z1).immutable();
        return new AABB(Math.min(a.getX(), b.getX()), a.getY(), Math.min(a.getZ(), b.getZ()), Math.max(a.getX(), b.getX()) + 1, b.getY() + 1, Math.max(a.getZ(), b.getZ()) + 1);
    }

    private <T extends Mob> T spawn(EntityType<T> type, int x, int y, int z) {
        BlockPos p = this.getWorldPos(x, y, z).immutable();
        if (!clip.isInside(p)) return null;
        T e = type.create(lvl.getLevel(), EntitySpawnReason.STRUCTURE);
        if (e == null) return null;
        e.snapTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, 0, 0);
        e.finalizeSpawn(lvl, lvl.getCurrentDifficultyAt(p), EntitySpawnReason.STRUCTURE, null);
        return e;
    }

    /** The turn that looks from one local spot toward another. */
    private float yawTo(int[] from, int x, int z) {
        BlockPos a = this.getWorldPos(from[0], from[1], from[2]).immutable(), b = this.getWorldPos(x, from[1], z).immutable();
        return (float) Math.toDegrees(Math.atan2(-(b.getX() - a.getX()), b.getZ() - a.getZ()));
    }

    private void inhabitants(RandomSource random) {
        for (Duty g : GUARDS) {
            int[] s = g.spots[0];
            CobaltGuardEntity e = spawn(CobaltGuardEntity.TYPE, s[0], s[1], s[2]);
            if (e == null) continue;
            java.util.List<BlockPos> route = new java.util.ArrayList<>();
            for (int[] q : g.spots) route.add(this.getWorldPos(q[0], q[1], q[2]).immutable());
            if (g.archer) e.makeArcher();
            e.setDuty(route, yawTo(s, s[0] + g.face.getStepX(), s[2] - g.face.getStepZ())); // local +z is north here
            lvl.addFreshEntityWithPassengers(e);
        }
        CobaltKingEntity king = spawn(CobaltKingEntity.TYPE, CX, 3, 57);
        if (king == null) return;
        BlockPos throne = this.getWorldPos(CX, 3, 57).immutable();
        float yaw = yawTo(new int[]{CX, 3, 57}, CX, 50);
        king.setHome(worldBox(5, 0, 9, 41, H - 1, 60), worldBox(13, 1, 32, 33, 17, 59), throne, yaw);
        lvl.addFreshEntityWithPassengers(king);
    }
}
