package com.mrdomination80.cobaltified;
import com.mrdomination80.cobaltified.entity.CobaltKingEntity;
import com.mrdomination80.cobaltified.network.CobaltKingPower;
import com.mrdomination80.cobaltified.registry.CobaltBlocks;
import com.mrdomination80.cobaltified.registry.CobaltItems;
import com.mrdomination80.cobaltified.ritual.StarRitualHandler;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceCondition;

public class CobaltifiedMod implements ModInitializer {
    @Override
    public void onInitialize() {
        CobaltBlocks.init();
        CobaltItems.init();
        CobaltKingEntity.init();
        com.mrdomination80.cobaltified.entity.CobaltGuardEntity.init();
        com.mrdomination80.cobaltified.entity.SeatEntity.init();
        com.mrdomination80.cobaltified.world.CobaltPalace.init();
        StarRitualHandler.init();
        CobaltKingPower.init();
        com.mrdomination80.cobaltified.power.CobaltBeam.init();
        com.mrdomination80.cobaltified.ritual.KingAssembly.init();

        ServerChunkEvents.CHUNK_GENERATE.register((level, chunk) -> {
            if (!level.dimension().equals(net.minecraft.world.level.Level.OVERWORLD)) return;
            if (level.getRandom().nextInt(14) != 0) return;
            int x = chunk.getPos().getMinBlockX() + level.getRandom().nextInt(16);
            int z = chunk.getPos().getMinBlockZ() + level.getRandom().nextInt(16);
            int y = -60 + level.getRandom().nextInt(76);
            BlockPos pos = new BlockPos(x, y, z);
            BlockState st = chunk.getBlockState(pos);
            if (st.is(Blocks.STONE)) chunk.setBlockState(pos, CobaltBlocks.COBALT_ORE.defaultBlockState(), 0);
            else if (st.is(Blocks.DEEPSLATE) && level.getRandom().nextInt(5) == 0) chunk.setBlockState(pos, CobaltBlocks.DEEPSLATE_COBALT_ORE.defaultBlockState(), 0);
        });

        LootTableEvents.MODIFY.register((key, tableBuilder, source, registries) -> {
            if (key.identifier().getPath().contains("bastion")) {
                tableBuilder.withPool(LootPool.lootPool()
                    .when(LootItemRandomChanceCondition.randomChance(0.04f).build())
                    .add(LootItem.lootTableItem(CobaltItems.COBALT_UPGRADE)));
            }
        });
    }
}