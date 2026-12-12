package com.mrdomination80.cobaltified.mixin;
import com.mrdomination80.cobaltified.ritual.RitualBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tells the ritual who placed its blocks. */
@Mixin(Block.class)
public abstract class BlockMixin {
    @Inject(method = "setPlacedBy", at = @At("HEAD"))
    private void cobaltified$ritualPlacer(Level level, BlockPos pos, BlockState state, LivingEntity by, ItemStack stack, CallbackInfo ci) {
        if (level instanceof ServerLevel sl && by instanceof Player p) RitualBlocks.placed(sl, pos, p);
    }
}
