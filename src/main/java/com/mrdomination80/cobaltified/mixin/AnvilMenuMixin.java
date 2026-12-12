package com.mrdomination80.cobaltified.mixin;
import com.mrdomination80.cobaltified.item.CobaltBowItem;
import com.mrdomination80.cobaltified.registry.CobaltItems;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.ItemCombinerMenu;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Power and Flame are built into the Cobalt Bow: no anvil adds them again, not even in creative (which normally allows anything). */
@Mixin(AnvilMenu.class)
public abstract class AnvilMenuMixin extends ItemCombinerMenu {
    @Shadow @Final private DataSlot cost;

    private AnvilMenuMixin() { super(null, 0, (Inventory) null, (ContainerLevelAccess) null, null); }

    @Inject(method = "createResult", at = @At("RETURN"))
    private void cobaltified$noDoublePower(CallbackInfo ci) {
        ItemStack out = this.resultSlots.getItem(0);
        if (!out.is(CobaltItems.COBALT_BOW)) return;
        out = out.copy();
        if (!CobaltBowItem.stripBuiltIn(out)) return;
        // nothing else changed? then there is nothing to buy, and the book isn't wasted
        ItemStack before = this.inputSlots.getItem(0).copy(), after = out.copy();
        CobaltBowItem.stripBuiltIn(before);
        before.remove(DataComponents.REPAIR_COST); after.remove(DataComponents.REPAIR_COST);
        boolean same = ItemStack.matches(before, after);
        this.resultSlots.setItem(0, same ? ItemStack.EMPTY : out);
        if (same) this.cost.set(0);
        this.broadcastChanges();
    }
}
