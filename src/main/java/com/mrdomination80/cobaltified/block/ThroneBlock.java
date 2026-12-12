package com.mrdomination80.cobaltified.block;

import com.mrdomination80.cobaltified.entity.CobaltKingEntity;
import com.mrdomination80.cobaltified.entity.SeatEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The Cobalt King's throne, two blocks tall. Needs a netherite (or cobalt) pickaxe.
 * Sit on it once and it crowns you: a free transformation, then the throne shatters.
 * Wax it with a honeycomb and it is just a very nice chair, until an axe scrapes the wax off again.
 */
public class ThroneBlock extends Block {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING; // the way the sitter looks
    public static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;
    public static final BooleanProperty WAXED = BooleanProperty.create("waxed");
    private static final VoxelShape SEAT = Block.box(0, 0, 0, 16, 12, 16);

    public ThroneBlock(BlockBehaviour.Properties p) {
        super(p);
        this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(HALF, DoubleBlockHalf.LOWER).setValue(WAXED, false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, HALF, WAXED); }

    /** The seat part of a throne, whichever half was clicked. */
    public static BlockPos base(BlockState s, BlockPos pos) { return s.getValue(HALF) == DoubleBlockHalf.UPPER ? pos.below() : pos; }

    // ---------------------------------------------------------------- shape
    private static VoxelShape back(Direction facing) {
        return switch (facing) { // the backrest is behind the sitter
            case SOUTH -> Block.box(0, 0, 0, 16, 16, 3);
            case EAST -> Block.box(0, 0, 0, 3, 16, 16);
            case WEST -> Block.box(13, 0, 0, 16, 16, 16);
            default -> Block.box(0, 0, 13, 16, 16, 16);
        };
    }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
        return s.getValue(HALF) == DoubleBlockHalf.LOWER ? Shapes.or(SEAT, back(s.getValue(FACING))) : back(s.getValue(FACING));
    }
    @Override protected boolean isPathfindable(BlockState s, PathComputationType t) { return false; }

    // ---------------------------------------------------------------- two halves
    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockPos above = ctx.getClickedPos().above();
        if (!ctx.getLevel().isInsideBuildHeight(above) || !ctx.getLevel().getBlockState(above).canBeReplaced(ctx)) return null;
        return this.defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }
    @Override public void setPlacedBy(Level l, BlockPos pos, BlockState s, LivingEntity by, ItemStack stack) {
        l.setBlock(pos.above(), s.setValue(HALF, DoubleBlockHalf.UPPER), 3);
    }
    @Override protected BlockState updateShape(BlockState s, LevelReader l, ScheduledTickAccess t, BlockPos pos, Direction dir, BlockPos np, BlockState ns, RandomSource r) {
        boolean lower = s.getValue(HALF) == DoubleBlockHalf.LOWER;
        if (dir == (lower ? Direction.UP : Direction.DOWN) && (!ns.is(this) || ns.getValue(HALF) == s.getValue(HALF))) return Blocks.AIR.defaultBlockState();
        return super.updateShape(s, l, t, pos, dir, np, ns, r);
    }
    @Override public BlockState playerWillDestroy(Level l, BlockPos pos, BlockState s, Player p) {
        // the throne item comes from the bottom half: mining the top gives it too, but only with the right pickaxe
        if (!l.isClientSide() && s.getValue(HALF) == DoubleBlockHalf.UPPER) {
            BlockPos below = pos.below();
            BlockState bottom = l.getBlockState(below);
            if (bottom.is(this)) {
                if (!p.isCreative() && p.getMainHandItem().isCorrectToolForDrops(s)) Block.dropResources(bottom, l, below, null, p, p.getMainHandItem());
                l.setBlock(below, Blocks.AIR.defaultBlockState(), 35);
            }
        }
        return super.playerWillDestroy(l, pos, s, p);
    }
    @Override protected BlockState rotate(BlockState s, Rotation r) { return s.setValue(FACING, r.rotate(s.getValue(FACING))); }
    @Override protected BlockState mirror(BlockState s, Mirror m) { return s.setValue(FACING, m.mirror(s.getValue(FACING))); }

    // ---------------------------------------------------------------- waxing and sitting
    private static boolean kingAsleepOn(Level l, BlockPos base) {
        return !l.getEntitiesOfClass(CobaltKingEntity.class, new AABB(base).inflate(0.5), CobaltKingEntity::isNapping).isEmpty();
    }

    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState s, Level l, BlockPos pos, Player p, InteractionHand hand, BlockHitResult hit) {
        boolean waxed = s.getValue(WAXED);
        boolean axe = stack.is(net.minecraft.tags.ItemTags.AXES) || stack.is(com.mrdomination80.cobaltified.registry.CobaltItems.COBALT_AXE);
        if (waxed ? !axe : !stack.is(Items.HONEYCOMB)) return InteractionResult.TRY_WITH_EMPTY_HAND;
        BlockPos base = base(s, pos);
        if (l instanceof ServerLevel sl) {
            if (kingAsleepOn(l, base)) return InteractionResult.CONSUME;
            for (BlockPos q : new BlockPos[]{base, base.above()}) {
                BlockState qs = sl.getBlockState(q);
                if (qs.is(this)) sl.setBlock(q, qs.setValue(WAXED, !waxed), 3);
                sl.sendParticles(waxed ? net.minecraft.core.particles.ParticleTypes.WAX_OFF : net.minecraft.core.particles.ParticleTypes.WAX_ON, q.getX() + 0.5, q.getY() + 0.5, q.getZ() + 0.5, 14, 0.6, 0.5, 0.6, 1.0);
            }
            if (waxed) { // scraped clean: it can crown someone again
                sl.playSound(null, base, SoundEvents.AXE_WAX_OFF.value(), SoundSource.BLOCKS, 1.0f, 1.0f);
                stack.hurtAndBreak(1, p, hand);
            } else {
                sl.playSound(null, base, SoundEvents.HONEYCOMB_WAX_ON, SoundSource.BLOCKS, 1.0f, 1.0f);
                stack.consume(1, p);
            }
        }
        return InteractionResult.SUCCESS;
    }

    @Override protected InteractionResult useWithoutItem(BlockState s, Level l, BlockPos pos, Player p, BlockHitResult hit) {
        if (!(l instanceof ServerLevel sl) || !(p instanceof ServerPlayer sp)) return InteractionResult.SUCCESS;
        BlockPos base = base(s, pos);
        if (p.isPassenger() || p.isSecondaryUseActive()) return InteractionResult.PASS;
        if (kingAsleepOn(l, base)) { sp.sendOverlayMessage(Component.literal("The King is sleeping here...").withColor(0x3898FF)); return InteractionResult.CONSUME; }
        if (!l.getEntitiesOfClass(SeatEntity.class, new AABB(base).inflate(0.2)).isEmpty()) return InteractionResult.CONSUME; // taken
        SeatEntity.sit(sl, base, sl.getBlockState(base), sp);
        return InteractionResult.SUCCESS;
    }
}
