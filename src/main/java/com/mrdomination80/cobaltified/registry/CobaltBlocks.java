package com.mrdomination80.cobaltified.registry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DropExperienceBlock;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import java.util.function.Function;

public class CobaltBlocks {
    public static final Block COBALT_ORE = reg("cobalt_ore", p -> new DropExperienceBlock(UniformInt.of(4, 8), p), BlockBehaviour.Properties.of().strength(4.5f, 6.0f).requiresCorrectToolForDrops().sound(BlockSoundSets.STONE));
    public static final Block DEEPSLATE_COBALT_ORE = reg("deepslate_cobalt_ore", p -> new DropExperienceBlock(UniformInt.of(5, 10), p), BlockBehaviour.Properties.of().strength(6.0f, 6.0f).requiresCorrectToolForDrops().sound(BlockSoundSets.DEEPSLATE));
    public static final Block RAW_COBALT_BLOCK = reg("raw_cobalt_block", Block::new, BlockBehaviour.Properties.of().strength(6.5f, 8.0f).requiresCorrectToolForDrops().sound(BlockSoundSets.METAL));
    public static final Block COBALT_BLOCK = reg("cobalt_block", Block::new, BlockBehaviour.Properties.of().strength(7.0f, 12.0f).requiresCorrectToolForDrops().sound(BlockSoundSets.METAL));

    // ---- Cobalt Palace: decorative blocks, far too tough for the King to break ----
    private static BlockBehaviour.Properties brick() { return BlockBehaviour.Properties.of().strength(4.0f, 1200.0f).requiresCorrectToolForDrops().sound(BlockSoundSets.DEEPSLATE_BRICKS); }
    public static final Block COBALT_BRICKS = reg("cobalt_bricks", Block::new, brick());
    public static final Block COBALT_BRICK_STAIRS = reg("cobalt_brick_stairs", p -> new net.minecraft.world.level.block.StairBlock(COBALT_BRICKS.defaultBlockState(), p), brick());
    public static final Block COBALT_BRICK_SLAB = reg("cobalt_brick_slab", net.minecraft.world.level.block.SlabBlock::new, brick());
    public static final Block COBALT_BRICK_WALL = reg("cobalt_brick_wall", net.minecraft.world.level.block.WallBlock::new, brick());
    public static final Block DARK_COBALT_BRICKS = reg("dark_cobalt_bricks", Block::new, brick());
    public static final Block DARK_COBALT_BRICK_STAIRS = reg("dark_cobalt_brick_stairs", p -> new net.minecraft.world.level.block.StairBlock(DARK_COBALT_BRICKS.defaultBlockState(), p), brick());
    public static final Block DARK_COBALT_BRICK_SLAB = reg("dark_cobalt_brick_slab", net.minecraft.world.level.block.SlabBlock::new, brick());
    public static final Block DARK_COBALT_BRICK_WALL = reg("dark_cobalt_brick_wall", net.minecraft.world.level.block.WallBlock::new, brick());
    public static final Block POLISHED_COBALT = reg("polished_cobalt", Block::new, brick());
    public static final Block CHISELED_COBALT = reg("chiseled_cobalt", Block::new, brick());
    public static final Block COBALT_PILLAR = reg("cobalt_pillar", net.minecraft.world.level.block.RotatedPillarBlock::new, brick());
    public static final Block COBALT_LAMP = reg("cobalt_lamp", Block::new, brick().lightLevel(s -> 15).sound(BlockSoundSets.GLASS));
    public static final Block COBALT_THRONE = reg("cobalt_throne", com.mrdomination80.cobaltified.block.ThroneBlock::new,
        BlockBehaviour.Properties.of().strength(40.0f, 1200.0f).requiresCorrectToolForDrops().sound(BlockSoundSets.NETHERITE_BLOCK).noOcclusion().lightLevel(s -> 7)
            .isSuffocating((s, l, p) -> false).isViewBlocking((s, l, p, box) -> false).pushReaction(net.minecraft.world.level.material.PushReaction.IMMOVEABLE));

    private static Block reg(String name, Function<BlockBehaviour.Properties, Block> fn, BlockBehaviour.Properties props) {
        Identifier id = Identifier.fromNamespaceAndPath("cobaltified", name);
        Block b = Registry.register(BuiltInRegistries.BLOCK, id, fn.apply(props.setId(ResourceKey.create(Registries.BLOCK, id))));
        Registry.register(BuiltInRegistries.ITEM, id, new BlockItem(b, new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id))));
        return b;
    }
    public static void init() {}
}